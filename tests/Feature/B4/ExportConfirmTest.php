<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
use Illuminate\Support\Facades\DB;
use App\Models\User;
final class ExportConfirmTest extends B4TestCase
{
    public function test_confirms_only_one_history_and_rejects_replay():void
    {
        $body=$this->resolvePayload();$before=(array)DB::table('LichSuCat')->where('id',F::ID)->first();
        $this->postJson('/api/b4/confirm',$body)->assertOk()->assertJsonPath('item.exported',true)->assertJsonPath('item.exported_by','b4_qa_wh1');
        $after=(array)DB::table('LichSuCat')->where('id',F::ID)->first();$this->assertNull($after['GhiChuXuatKho']);
        foreach(['FlgXuatKho','NguoiXacNhanXuat','ThoiGianXuatKho','GhiChuXuatKho'] as $k)unset($before[$k],$after[$k]);$this->assertSame($before,$after);
        $this->actingAs(User::findOrFail(F::OTHER))->postJson('/api/b4/confirm',$body)->assertStatus(409)->assertJsonPath('error_code','EXPORT_ALREADY_DONE')->assertJsonPath('write_outcome','NOT_COMMITTED');
        $this->assertSame('b4_qa_wh1',DB::table('LichSuCat')->where('id',F::ID)->value('NguoiXacNhanXuat'));
        $this->assertSame(0,(int)DB::table('LichSuLayCuon')->where('id',F::ID)->value('FlgXuatKho'));
    }
    public function test_stale_and_bad_note_do_not_write():void
    {
        $b=$this->resolvePayload();$this->postJson('/api/b4/confirm',$b+['note'=>str_repeat('đ',501)])->assertStatus(422)->assertJsonPath('error_code','EXPORT_NOTE_NOT_ALLOWED');
        $this->postJson('/api/b4/confirm',$b+['note'=>['bad']])->assertStatus(422);
        DB::table('KeHoach')->where('id',F::ID)->update(['NguoiNhan'=>'New']);$this->postJson('/api/b4/confirm',$b)->assertStatus(409)->assertJsonPath('error_code','EXPORT_STALE');
        $this->assertSame(0,(int)DB::table('LichSuCat')->where('id',F::ID)->value('FlgXuatKho'));
    }
    public function test_failed_update_does_not_leave_metadata():void
    {
        $b=$this->resolvePayload();DB::unprepared("CREATE TRIGGER fail_b4 BEFORE UPDATE OF FlgXuatKho ON LichSuCat BEGIN SELECT RAISE(ABORT,'QA failure'); END");
        $this->postJson('/api/b4/confirm',$b)->assertStatus(500)->assertJsonMissingPath('write_outcome');
        $r=DB::table('LichSuCat')->where('id',F::ID)->first();$this->assertSame(0,(int)$r->FlgXuatKho);$this->assertNull($r->NguoiXacNhanXuat);$this->assertNull($r->ThoiGianXuatKho);$this->assertNull($r->GhiChuXuatKho);
    }
    public function test_lech_chieu_dai_phai_xac_nhan():void
    {
        DB::table('KeHoachCatChiTiet')->where('id',F::ID)->update(['ChieuDaiCanCat'=>180]);
        $b=$this->resolvePayload();
        $this->postJson('/api/b4/confirm',$b)->assertStatus(409)->assertJsonPath('error_code','EXPORT_LENGTH_CONFIRM_REQUIRED')
            ->assertJsonPath('message','Chiều dài thực tế khác kế hoạch. Cần xác nhận trước khi xuất.')->assertJsonPath('write_outcome','NOT_COMMITTED');
        $this->postJson('/api/b4/confirm',$b+['length_diff_acknowledged'=>false])->assertStatus(409)->assertJsonPath('error_code','EXPORT_LENGTH_CONFIRM_REQUIRED');
        $this->assertSame(0,(int)DB::table('LichSuCat')->where('id',F::ID)->value('FlgXuatKho'));
        $this->postJson('/api/b4/confirm',$b+['length_diff_acknowledged'=>true])->assertOk()->assertJsonPath('item.exported',true);
        $this->assertSame(1,(int)DB::table('LichSuCat')->where('id',F::ID)->value('FlgXuatKho'));
    }
    // AD03: C# xác nhận rồi hủy sau khi Android đã quét thì phải quét lại.
    public function test_csharp_xac_nhan_roi_huy_sau_khi_quet_thi_stale():void
    {
        $b=$this->resolvePayload();
        DB::table('LichSuCat')->where('id',F::ID)->update(['FlgXuatKho'=>1,'NguoiXacNhanXuat'=>'cs','ThoiGianXuatKho'=>'2026-12-22T00:00:00Z']);
        DB::table('LichSuCat')->where('id',F::ID)->update(['FlgXuatKho'=>0,'NguoiXacNhanXuat'=>null,'ThoiGianXuatKho'=>null]);
        $this->postJson('/api/b4/confirm',$b)->assertStatus(409)->assertJsonPath('error_code','EXPORT_STALE')->assertJsonPath('write_outcome','NOT_COMMITTED');
        $this->assertSame(0,(int)DB::table('LichSuCat')->where('id',F::ID)->value('FlgXuatKho'));
    }
    public function test_sua_revision_gui_len_thi_stale():void
    {
        $b=$this->resolvePayload();$b['revision']=$b['revision']+7;
        $this->postJson('/api/b4/confirm',$b)->assertStatus(409)->assertJsonPath('error_code','EXPORT_STALE');
        $b['revision']=-1;
        $this->postJson('/api/b4/confirm',$b)->assertStatus(422);
        $this->assertSame(0,(int)DB::table('LichSuCat')->where('id',F::ID)->value('FlgXuatKho'));
    }
    // Ghi chú xuất kho luôn NULL (bản bàn giao mục 6).
    public function test_ghi_chu_xuat_luon_null():void
    {
        $this->postJson('/api/b4/confirm',$this->resolvePayload())->assertOk();
        $this->assertNull(DB::table('LichSuCat')->where('id',F::ID)->value('GhiChuXuatKho'));
        $this->postJson('/api/b4/confirm',$this->resolvePayload(F::LAST_QR)+['note'=>"   \t"])->assertOk();
        $this->assertNull(DB::table('LichSuCat')->where('id',900002)->value('GhiChuXuatKho'));
        $this->postJson('/api/b4/confirm',$this->resolvePayload(F::WHOLE_QR)+['note'=>null])->assertOk();
        $this->assertNull(DB::table('LichSuLayCuon')->where('id',F::ID)->value('GhiChuXuatKho'));
    }
    public function test_ghi_chu_co_chu_bi_tu_choi():void
    {
        $this->postJson('/api/b4/confirm',$this->resolvePayload()+['note'=>'Giao đợt 1'])->assertStatus(422)
            ->assertJsonPath('error_code','EXPORT_NOTE_NOT_ALLOWED')->assertJsonPath('message','Không còn nhập ghi chú khi xuất kho.')->assertJsonPath('write_outcome','NOT_COMMITTED');
        $this->assertSame(0,(int)DB::table('LichSuCat')->where('id',F::ID)->value('FlgXuatKho'));
    }
}
