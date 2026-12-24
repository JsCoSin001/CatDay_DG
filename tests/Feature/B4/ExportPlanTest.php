<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
final class ExportPlanTest extends B4TestCase
{
    public function test_counts_executed_not_planned_and_keeps_summary():void
    {
        $this->getJson('/api/b4/plans?q=B4_QA_')->assertOk()->assertJsonCount(1,'plans')->assertJsonPath('plans.0.pending_count',3);
        foreach([F::WHOLE_QR,F::PART_QR,F::LAST_QR] as $qr)$this->postJson('/api/b4/confirm',$this->resolvePayload($qr))->assertOk();
        $this->getJson('/api/b4/plans?q=B4_QA_')->assertOk()->assertJsonCount(0,'plans');
        $this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertOk()->assertJsonPath('summary.executed_count',3)->assertJsonPath('summary.exported_count',3)->assertJsonPath('summary.pending_count',0);
    }
    // Từ khóa All lấy toàn bộ kế hoạch chờ xuất; từ khóa khác vẫn tối đa 100 (người dùng chốt 24/12).
    public function test_all_lay_toan_bo_tu_khoa_khac_van_toi_da_100():void
    {
        $db=\Illuminate\Support\Facades\DB::connection()->getPdo();
        $cat=(array)\Illuminate\Support\Facades\DB::table('LichSuCat')->where('id',900001)->first();
        for($i=1;$i<=104;$i++){
            $id=910000+$i;
            $db->exec("INSERT INTO KeHoach(id,MaKeHoach,NgayKeHoach,NguoiNhan,TrangThai,Users_id) VALUES($id,'NHIEU_$id','2026-12-08','QA','ACTIVE',900003)");
            $db->exec("INSERT INTO KeHoachHang(id,KeHoach_ID,DanhSachMaSP_ID) VALUES($id,$id,900001)");
            $db->exec("INSERT INTO KeHoachCatNhom(id,KeHoachHang_ID,TonCuonLe_ID) VALUES($id,$id,900001)");
            $db->exec("INSERT INTO KeHoachCatChiTiet(id,KeHoachCatNhom_ID,ChieuDaiCanCat) VALUES($id,$id,200)");
            \Illuminate\Support\Facades\DB::table('LichSuCat')->insert(['id'=>$id,'KeHoachCatChiTiet_ID'=>$id,'GhiChu'=>'__B3_OP__:qa-nhieu-'.$id]+$cat);
        }
        foreach(['','NHIEU_'] as $q)$this->getJson('/api/b4/plans?q='.$q)->assertOk()->assertJsonCount(100,'plans');
        // 104 kế hoạch thêm và B4_QA_01 trong dữ liệu mẫu.
        foreach(['all','ALL','%20All%20'] as $q)$this->getJson('/api/b4/plans?q='.$q)->assertOk()->assertJsonCount(105,'plans');
    }
    // AD05: tiến độ có mẫu số theo sản phẩm.
    public function test_tom_tat_co_mau_so_theo_san_pham():void
    {
        $s=$this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertOk()->json('summary');
        $this->assertSame(4,$s['planned_count']);
        $this->assertCount(1,$s['products']);
        $this->assertSame(F::ID,$s['products'][0]['product_id']);
        $this->assertSame(['planned'=>1,'executed'=>1,'exported'=>0,'missing'=>0],$s['products'][0]['whole']);
        $this->assertSame(['planned'=>3,'executed'=>2,'exported'=>0,'missing'=>0],$s['products'][0]['cut']);
        $this->assertSame([3,0,3],[$s['executed_count'],$s['exported_count'],$s['pending_count']]);
        $this->postJson('/api/b4/confirm',$this->resolvePayload())->assertOk();
        $this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertOk()->assertJsonPath('summary.products.0.cut.exported',1)->assertJsonPath('summary.products.0.whole.exported',0);
    }
    // Đợt 4: kiện thiếu sau kiểm kê (spec 7.4). Fixture: lấy nguyên LichSuLayCuon 900001, đoạn cắt LichSuCat 900001 và 900002.
    private function kiemKe(string $trangThai,array $dong):void
    {
        $db=\Illuminate\Support\Facades\DB::connection()->getPdo();
        $id=1+(int)$db->query('SELECT COALESCE(MAX(id),0) FROM KiemKeKho')->fetchColumn();
        $db->prepare("INSERT INTO KiemKeKho(id,MaDot,NgayKiemKe,TrangThai,ThoiGianDuyet,NguoiTao_ID,NguoiTao) VALUES(?,?,'2026-12-20',?,?,900004,'b4_qa_admin')")
            ->execute([$id,'KK_QA_'.$id,$trangThai,$trangThai==='DANG_KIEM_KE'?null:'2026-12-20T10:00:00.000Z']);
        foreach($dong as $i=>[$loai,$lichSuId,$apDung,$soLuong]) {
            $db->prepare('INSERT INTO KiemKeKhoChiTiet(KiemKeKho_ID,LoaiDoiTuong,KhoaDoiTuong,LichSuCat_ID,LichSuLayCuon_ID,TrangThaiApDung,TrangThaiKiemDem,SoLuongThucTe) VALUES(?,?,?,?,?,?,?,?)')
                ->execute([$id,$loai==='le'?'CHO_XUAT_LE':'CHO_XUAT_CHAN','K'.$i,$loai==='le'?$lichSuId:null,$loai==='chan'?$lichSuId:null,$apDung,$apDung==='LOI_TON_0'?'CHUA_KIEM':'DA_KIEM',$soLuong]);
        }
    }
    private function tomTat():array{return $this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertOk()->json('summary');}
    private function bonSo(array $s):array{return [$s['executed_count'],$s['exported_count'],$s['pending_count'],$s['missing_count']];}
    public function test_kien_thieu_khong_tinh_cho_xuat():void
    {
        $this->kiemKe('DA_DUYET',[['le',900001,'LOI_TON_0',null]]);
        $s=$this->tomTat();
        $this->assertSame([3,0,2,1],$this->bonSo($s));
        $this->assertSame(1,$s['products'][0]['cut']['missing']);
        $this->assertSame(0,$s['products'][0]['whole']['missing']);
    }
    public function test_kien_thieu_da_xuat_het_thieu():void
    {
        $this->kiemKe('DA_DUYET',[['le',900001,'LOI_TON_0',null]]);
        $this->postJson('/api/b4/confirm',$this->resolvePayload(F::PART_QR))->assertOk();
        $this->assertSame([3,1,2,0],$this->bonSo($this->tomTat()));
    }
    public function test_ke_hoach_chi_con_kien_thieu_van_trong_danh_sach():void
    {
        $this->kiemKe('DA_DUYET_CO_LOI',[['chan',900001,'DA_AP_DUNG',0],['le',900001,'LOI_TON_0',null],['le',900002,'LOI_TON_0',null]]);
        $this->getJson('/api/b4/plans?q=B4_QA_')->assertOk()->assertJsonCount(1,'plans')
            ->assertJsonPath('plans.0.pending_count',0)->assertJsonPath('plans.0.missing_count',3);
    }
    public function test_dot_chua_duyet_khong_tinh_thieu():void
    {
        $this->kiemKe('DANG_KIEM_KE',[['le',900001,'LOI_TON_0',null]]);
        $this->assertSame([3,0,3,0],$this->bonSo($this->tomTat()));
    }
}
