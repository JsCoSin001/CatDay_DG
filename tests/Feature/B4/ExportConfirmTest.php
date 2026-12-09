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
        $this->postJson('/api/b4/confirm',$body+['note'=>'  Giao đợt 1  '])->assertOk()->assertJsonPath('item.exported',true)->assertJsonPath('item.exported_by','b4_qa_wh1');
        $after=(array)DB::table('LichSuCat')->where('id',F::ID)->first();$this->assertSame('Giao đợt 1',$after['GhiChuXuatKho']);
        foreach(['FlgXuatKho','NguoiXacNhanXuat','ThoiGianXuatKho','GhiChuXuatKho'] as $k)unset($before[$k],$after[$k]);$this->assertSame($before,$after);
        $this->actingAs(User::findOrFail(F::OTHER))->postJson('/api/b4/confirm',$body+['note'=>'new'])->assertStatus(409)->assertJsonPath('error_code','EXPORT_ALREADY_DONE')->assertJsonPath('write_outcome','NOT_COMMITTED');
        $this->assertSame('Giao đợt 1',DB::table('LichSuCat')->where('id',F::ID)->value('GhiChuXuatKho'));
        $this->assertSame(0,(int)DB::table('LichSuLayCuon')->where('id',F::ID)->value('FlgXuatKho'));
    }
    public function test_stale_and_bad_note_do_not_write():void
    {
        $b=$this->resolvePayload();$this->postJson('/api/b4/confirm',$b+['note'=>str_repeat('đ',501)])->assertStatus(422)->assertJsonPath('error_code','EXPORT_NOTE_INVALID');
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
}
