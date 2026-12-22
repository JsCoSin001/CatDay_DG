<?php
namespace Tests\Feature\KiemKe;

use App\Models\User;
use Illuminate\Support\Facades\DB;
use Tests\Support\B4Fixture as F;
use Tests\Support\B4TestCase;

/** Backend kiểm kê cho Android (spec mục 7.5). Chỉ chạy trên SQLite :memory: với dữ liệu giả của B4Fixture. */
final class KiemKeTest extends B4TestCase
{
    protected function setUp(): void
    {
        parent::setUp();
        $db = DB::connection()->getPdo();
        // ConfigApp chép nguyên văn bản sao dữ liệu thật; UX_KK_Active chép nguyên văn Migration_KiemKe_Duyet_20261219.sql.
        $db->exec("CREATE TABLE \"ConfigApp\" (\n\t\"id\"\tINTEGER NOT NULL,\n\t\"Ten\"\tTEXT UNIQUE,\n\t\"GiaTri\"\tTEXT,\n\tPRIMARY KEY(\"id\")\n)");
        $db->exec("INSERT INTO ConfigApp(Ten,GiaTri) VALUES('KiemKeKho','true')");
        $db->exec("CREATE UNIQUE INDEX UX_KK_Active ON KiemKeKho((1)) WHERE TrangThai IN ('DANG_KIEM_KE','DA_XAC_NHAN')");
        $db->exec("INSERT INTO KiemKeKho(id,MaDot,NgayKiemKe,TrangThai,NguoiTao_ID,NguoiTao) VALUES(1,'KK-2026-12-22','2026-12-22','DANG_KIEM_KE',900004,'b4_qa_admin')");
    }

    private function nguoi(int $id): void { $this->actingAs(User::findOrFail($id)); }
    private function co(string $giaTri): void { DB::update("UPDATE ConfigApp SET GiaTri=? WHERE Ten='KiemKeKho'", [$giaTri]); }
    private function dot(string $trangThai): void { DB::update('UPDATE KiemKeKho SET TrangThai=? WHERE id=1', [$trangThai]); }
    private function quet(string $qr, bool $tungTem = true, int $dot = 1)
    { return $this->postJson('/api/kiem-ke/quet', ['dot_id' => $dot, 'qr' => $qr, 'quet_tung_tem' => $tungTem]); }
    private function dong(): array
    { return DB::table('KiemKeKhoChiTiet')->orderBy('id')->get()->map(fn($r) => (array) $r)->all(); }

    // ── Việc 21: điều kiện ghi, trạng thái ──

    public function test_trang_thai_co_dot(): void
    {
        $this->getJson('/api/kiem-ke/trang-thai')->assertOk()->assertHeader('Cache-Control', 'no-store, private')
            ->assertJsonPath('co_kiem_ke', true)->assertJsonPath('dot.id', 1)->assertJsonPath('dot.ma_dot', 'KK-2026-12-22')
            ->assertJsonPath('cua_toi.so_dong', 0)->assertJsonPath('cua_toi.so_lan', 0);
    }

    public function test_trang_thai_co_tat(): void
    {
        $this->co(' False ');
        $this->getJson('/api/kiem-ke/trang-thai')->assertOk()->assertJsonPath('co_kiem_ke', false)->assertJsonPath('dot', null);
        $this->co('true');
        $this->dot('DA_XAC_NHAN');
        $this->getJson('/api/kiem-ke/trang-thai')->assertOk()->assertJsonPath('co_kiem_ke', false)->assertJsonPath('dot', null);
    }

    public function test_khong_vai_tro_bi_cam(): void
    {
        DB::delete('DELETE FROM user_roles WHERE user_id=?', [F::ID]);
        $this->getJson('/api/kiem-ke/dong-cua-toi')->assertStatus(403)->assertJsonPath('error_code', 'KIEM_KE_FORBIDDEN');
        $this->quet('B4_LOT_A')->assertStatus(403)->assertJsonPath('error_code', 'KIEM_KE_FORBIDDEN');
        $this->nguoi(900003); // Worker_WH được kiểm kê
        $this->getJson('/api/kiem-ke/trang-thai')->assertOk();
    }

    public function test_ghi_khi_co_tat_hoac_dot_khac_bi_tu_choi(): void
    {
        $this->co('false');
        $this->quet('cuontp;B4TEST;500;T1')->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DOT_DONG')
            ->assertJsonPath('message', 'Đợt kiểm kê đã được duyệt hoặc đã đóng. Lần quét vừa rồi không được lưu.');
        $this->co('true');
        $this->quet('cuontp;B4TEST;500;T1', true, 2)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DOT_DONG');
        $this->dot('DA_DUYET');
        $this->quet('cuontp;B4TEST;500;T1')->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DOT_DONG');
        $this->assertSame([], $this->dong());
    }

    public function test_co_true_hoa_khoang_trang_van_ghi(): void
    {
        $this->co(" TRUE \t");
        $this->quet('cuontp;B4TEST;500;T1')->assertOk()->assertJsonPath('ket_qua', 'DA_GHI');
        $this->assertCount(1, $this->dong());
    }

    public function test_yeu_cau_sai_bi_tu_choi(): void
    {
        $this->postJson('/api/kiem-ke/quet', ['dot_id' => '1', 'qr' => 'x', 'quet_tung_tem' => true])->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_YEU_CAU_SAI');
        $this->postJson('/api/kiem-ke/quet', ['dot_id' => 1, 'qr' => 'x', 'quet_tung_tem' => 1])->assertStatus(422);
        $this->postJson('/api/kiem-ke/quet', ['dot_id' => 1, 'qr' => 'x', 'quet_tung_tem' => true, 'them' => 1])->assertStatus(422);
        $this->postJson('/api/kiem-ke/quet', ['dot_id' => 1, 'qr' => '   ', 'quet_tung_tem' => true])->assertStatus(422);
    }

    // ── Việc 22: quét và ghi tự động ──

    private function temCua(array $r): array { return json_decode($r['QrDaQuetJson'], true, 512, JSON_THROW_ON_ERROR); }

    public function test_quet_tung_tem_ba_tem(): void
    {
        foreach (['T1', 'T2', 'T3'] as $t)
            $this->quet('cuontp;B4TEST;500;' . $t)->assertOk()->assertJsonPath('ket_qua', 'DA_GHI')->assertJsonPath('muc', 'ok');
        $d = $this->dong();
        $this->assertCount(1, $d);
        $r = $d[0];
        $this->assertSame(['CUON_CHAN', 'CHAN:900001:B4TEST:500', 900001, 900001, 'B4TEST', 'E9-B4TEST/1-01-00', 500, 3, 'DA_KIEM', 'CHO_DUYET', 900001, 'b4_qa_wh1'],
            [$r['LoaiDoiTuong'], $r['KhoaDoiTuong'], $r['DanhSachSP_ID'], $r['TTThanhPham_ID'], $r['Lot'], $r['MaBin'], $r['QuyCach'], $r['SoLuongThucTe'], $r['TrangThaiKiemDem'], $r['TrangThaiApDung'], $r['NguoiKiemKe_ID'], $r['NguoiKiemKe']]);
        $this->assertNull($r['CachKiemDem']);
        $this->assertNull($r['GhiChu']);
        $this->assertSame(0, $r['PhienBan']);
        $this->assertMatchesRegularExpression('/^\[\{"Qr":"cuontp;B4TEST;500;T1","NguoiKiemKe_ID":900001,"NguoiKiemKe":"b4_qa_wh1","ThoiGian":"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z"\},\{"Qr":"cuontp;B4TEST;500;T2",/', $r['QrDaQuetJson']);
        $j = $this->temCua($r);
        $this->assertSame($j[2]['ThoiGian'], $r['ThoiGianKiemKe']);
    }

    public function test_quet_lai_cung_tem(): void
    {
        foreach (['T1', 'T2', 'T3'] as $t) $this->quet('cuontp;B4TEST;500;' . $t)->assertOk();
        $this->quet(' cuontp;B4TEST;500;T2 ')->assertOk()->assertJsonPath('ket_qua', 'DA_QUET')->assertJsonPath('muc', 'canh');
        $this->nguoi(900002);
        $r = $this->quet('cuontp;B4TEST;500;T2')->assertOk()->assertJsonPath('ket_qua', 'NGUOI_KHAC_DA_QUET')->assertJsonPath('muc', 'canh')->json();
        $this->assertStringContainsString('b4_qa_wh1', $r['thong_bao']);
        $this->assertSame(3, $this->dong()[0]['SoLuongThucTe']);
        $this->quet('cuontp;B4TEST;500;T4')->assertOk()->assertJsonPath('ket_qua', 'DA_GHI');
        $r = $this->dong()[0];
        $this->assertSame([4, 900002, 'b4_qa_wh2'], [$r['SoLuongThucTe'], $r['NguoiKiemKe_ID'], $r['NguoiKiemKe']]);
    }

    public function test_kien_lay_nguyen(): void
    {
        $this->quet(F::WHOLE_QR)->assertOk()->assertJsonPath('ket_qua', 'DA_GHI')->assertJsonPath('muc', 'ok');
        $r = $this->dong()[0];
        $this->assertSame(['CHO_XUAT_CHAN', 'CXC:900001', 900001, 1, null, null], [$r['LoaiDoiTuong'], $r['KhoaDoiTuong'], $r['LichSuLayCuon_ID'], $r['SoLuongThucTe'], $r['DanhSachSP_ID'], $r['Lot']]);
        $this->assertSame(F::WHOLE_QR, $this->temCua($r)[0]['Qr']);
        $this->quet(F::WHOLE_QR)->assertOk()->assertJsonPath('ket_qua', 'DA_QUET');
    }

    public function test_kien_da_xuat_ghi_bat_thuong(): void
    {
        DB::update("UPDATE LichSuLayCuon SET FlgXuatKho=1,NguoiXacNhanXuat='qa',ThoiGianXuatKho='2026-12-21T00:00:00Z' WHERE id=900001");
        $this->quet(F::WHOLE_QR)->assertOk()->assertJsonPath('ket_qua', 'DA_GHI')->assertJsonPath('muc', 'canh')
            ->assertJsonPath('thong_bao', 'Đã ghi dòng bất thường, không cộng vào tồn.');
        $r = $this->dong()[0];
        $this->assertSame(['CHO_XUAT_CHAN', 'CXC:900001', 900001, null], [$r['LoaiDoiTuong'], $r['KhoaDoiTuong'], $r['LichSuLayCuon_ID'], $r['SoLuongThucTe']]);
    }

    public function test_doan_da_xuat_ghi_bat_thuong(): void
    {
        DB::update("UPDATE LichSuCat SET FlgXuatKho=1,NguoiXacNhanXuat='qa',ThoiGianXuatKho='2026-12-21T00:00:00Z' WHERE id=900001");
        $this->quet(F::PART_QR)->assertOk()->assertJsonPath('ket_qua', 'DA_GHI')->assertJsonPath('muc', 'canh');
        $r = $this->dong()[0];
        $this->assertSame(['CHO_XUAT_LE', 'CXL:900001', 900001, null], [$r['LoaiDoiTuong'], $r['KhoaDoiTuong'], $r['LichSuCat_ID'], $r['ChieuDaiThucTe']]);
    }

    public function test_quet_can_nhap(): void
    {
        $this->quet(F::PART_QR)->assertOk()->assertJsonPath('ket_qua', 'CAN_NHAP')->assertJsonPath('man', 'CHO_XUAT_LE')
            ->assertJsonPath('doi_tuong.he_thong', ['so_dau' => 500, 'so_cuoi' => 300, 'chieu_dai' => 200])->assertJsonPath('doi_tuong.san_pham.ma', 'B4.TEST')->assertJsonPath('dong', null);
        $this->quet('B4_LOT_A')->assertOk()->assertJsonPath('man', 'CUON_LE')->assertJsonPath('doi_tuong.he_thong', ['so_dau' => 0, 'so_cuoi' => 300, 'chieu_dai' => 300]);
        $this->quet('cuontp;B4TEST;500;X', false)->assertOk()->assertJsonPath('man', 'CUON_CHAN_SO_LUONG')
            ->assertJsonPath('doi_tuong.he_thong.so_luong', 0)->assertJsonPath('doi_tuong.quy_cach', 500)->assertJsonPath('doi_tuong.lot', 'B4TEST');
        $this->quet('ZZZ')->assertOk()->assertJsonPath('man', 'KHONG_TIM_THAY')->assertJsonPath('doi_tuong.he_thong', null);
        $this->quet('cuontp;KHONGCO;500;1')->assertOk()->assertJsonPath('man', 'KHONG_TIM_THAY');
        $this->assertSame([], $this->dong());
    }

    public function test_ma_bin_che_do_tung_tem_bi_tu_choi(): void
    {
        $this->quet('E9-B4TEST/1-01-00')->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_MA_KHONG_RIENG');
        $this->quet('cuontp;B4TEST;500')->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_MA_KHONG_RIENG');
        $this->quet('cuontp;B4TEST;500; ')->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_MA_KHONG_RIENG');
        $this->quet('E9-B4TEST/1-01-00', false)->assertOk()->assertJsonPath('man', 'CUON_CHAN_SO_LUONG')->assertJsonPath('doi_tuong.khoa', 'CHAN:900001:B4TEST:500');
        $this->assertSame([], $this->dong());
    }

    public function test_ma_nhieu_san_pham_bi_tu_choi(): void
    {
        DB::insert("INSERT INTO DanhSachMaSP(id,Ma,Ten,DonVi,KieuSP) VALUES(900002,'B4.OTHER','QA Other','m','TP')");
        DB::insert("INSERT INTO TTThanhPham(id,DanhSachSP_ID,MaBin,NhapKho,Temp) VALUES(900009,900002,'E8-B4TEST/9-01-00',1,0)");
        DB::insert("INSERT INTO TTNhapKhoTP(id,TTThanhPham_ID,TenSP,TongChieuDai,GhiChu,NguoiLam) VALUES(900009,900009,'QA Other',500,'','qa')");
        DB::insert('INSERT INTO TTCuonDay(id,SoCuon,ChieuDai_1cuon,SoDau,SoCuoi,ThongTinNhapKho_ID) VALUES(900009,1,500,NULL,NULL,900009)');
        $this->quet('cuontp;B4TEST;500;T1')->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_MA_NHIEU_NHOM');
        $this->assertSame([], $this->dong());
    }

    public function test_tem_xuat_lech_lich_su_bi_tu_choi(): void
    {
        $this->quet(str_replace(';200;500;300;', ';210;500;290;', F::PART_QR))->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_TEM_LECH');
        $this->quet('xuat;v1;le;abc')->assertOk()->assertJsonPath('man', 'KHONG_TIM_THAY');
    }

    public function test_khoa_chan_dung_khoa_lot_sql(): void
    {
        // KHOA_LOT_SQL('X-LOTQ /1') = 'LOTQ ' còn layKhoaLot('LOTQ ') = 'LOTQ': khóa phải dùng Lot từ SQL, không chuẩn hóa lần hai.
        DB::insert("INSERT INTO TTThanhPham(id,DanhSachSP_ID,MaBin,NhapKho,Temp) VALUES(900010,900001,'X-LOTQ /1',1,0)");
        DB::insert("INSERT INTO TTNhapKhoTP(id,TTThanhPham_ID,TenSP,TongChieuDai,GhiChu,NguoiLam) VALUES(900010,900010,'QA Cable',300,'','qa')");
        DB::insert('INSERT INTO TTCuonDay(id,SoCuon,ChieuDai_1cuon,SoDau,SoCuoi,ThongTinNhapKho_ID) VALUES(900010,2,300,NULL,NULL,900010)');
        $this->quet('X-LOTQ /1', false)->assertOk()->assertJsonPath('man', 'CUON_CHAN_SO_LUONG')
            ->assertJsonPath('doi_tuong.khoa', 'CHAN:900001:LOTQ :300')->assertJsonPath('doi_tuong.lot', 'LOTQ ')->assertJsonPath('doi_tuong.he_thong.so_luong', 2);
    }

    public function test_chi_doi_bang_kiem_ke(): void
    {
        $bam = function (): string {
            $out = [];
            foreach (DB::select("SELECT name FROM sqlite_master WHERE type='table' AND name NOT IN ('KiemKeKhoChiTiet','sessions') ORDER BY name") as $t)
                $out[$t->name] = DB::table($t->name)->get()->map(fn($r) => (array) $r)->all();
            return hash('sha256', json_encode($out));
        };
        $truoc = $bam();
        foreach (['cuontp;B4TEST;500;T1', F::WHOLE_QR, 'B4_LOT_A', F::PART_QR, 'ZZZ'] as $qr) $this->quet($qr)->assertOk();
        $this->assertSame($truoc, $bam());
        $this->assertCount(2, $this->dong());
    }

    // ── Việc 23: các màn nhập ──

    private const LAN1 = '11111111-1111-4111-8111-111111111111';
    private const LAN2 = '22222222-2222-4222-8222-222222222222';
    private const LAN3 = '33333333-3333-4333-8333-333333333333';

    private function soLuong(string $qr, int $so, string $maLan)
    { return $this->postJson('/api/kiem-ke/cuon-chan-so-luong', ['dot_id' => 1, 'qr' => $qr, 'so_luong' => $so, 'ma_lan' => $maLan]); }
    private function le(string $duong, string $qr, $dau, $cuoi, $dai, array $them = [])
    { return $this->postJson('/api/kiem-ke/' . $duong, ['dot_id' => 1, 'qr' => $qr, 'so_dau' => $dau, 'so_cuoi' => $cuoi, 'chieu_dai' => $dai] + $them); }

    public function test_nhap_so_luong_cong_don(): void
    {
        $this->soLuong('cuontp;B4TEST;500;X', 300, self::LAN1)->assertOk()->assertJsonPath('ket_qua', 'DA_GHI')->assertJsonPath('dong.so_luong_thuc_te', 300);
        $this->soLuong('cuontp;B4TEST;500;X', 400, self::LAN2)->assertOk()->assertJsonPath('dong.so_luong_thuc_te', 700)->assertJsonPath('dong.che_do', 'SO_LUONG');
        $this->soLuong('cuontp;B4TEST;500;X', 300, self::LAN1)->assertOk()->assertJsonPath('ket_qua', 'DA_GHI')->assertJsonPath('dong.so_luong_thuc_te', 700);
        $this->nguoi(900002);
        $this->soLuong('cuontp;B4TEST;500;Y', 50, self::LAN3)->assertOk()->assertJsonPath('dong.so_luong_thuc_te', 750)->assertJsonPath('dong.cua_toi.so_luong', 50);
        $r = $this->dong()[0];
        $this->assertSame(['CHAN:900001:B4TEST:500', 750, '[]', 900002], [$r['KhoaDoiTuong'], $r['SoLuongThucTe'], $r['QrDaQuetJson'], $r['NguoiKiemKe_ID']]);
        $g = json_decode($r['GhiChu'], true);
        $this->assertSame([self::LAN1, 300, 900001, 'b4_qa_wh1'], [$g[0]['MaLan'], $g[0]['SoLuong'], $g[0]['NguoiKiemKe_ID'], $g[0]['NguoiKiemKe']]);
        $this->assertCount(3, $g);
        $this->assertMatchesRegularExpression('/^\[\{"MaLan":"11111111-1111-4111-8111-111111111111","SoLuong":300,"NguoiKiemKe_ID":900001,"NguoiKiemKe":"b4_qa_wh1","ThoiGian":"[0-9T:.\-]+Z","Qr":"cuontp;B4TEST;500;X"\},/', $r['GhiChu']);
        $this->soLuong('cuontp;B4TEST;500;X', 2147483647, '44444444-4444-4444-8444-444444444444')->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_SO_SAI');
        $this->soLuong('B4_LOT_A', 1, '44444444-4444-4444-8444-444444444444')->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_LOAI_DOI');
    }

    public function test_sai_che_do_nhom(): void
    {
        $this->quet('cuontp;B4TEST;500;T1')->assertOk();
        $this->soLuong('cuontp;B4TEST;500;X', 3, self::LAN1)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_SAI_CHE_DO');
        $this->quet('cuontp;B4TEST;500;X', false)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_SAI_CHE_DO');
        DB::delete('DELETE FROM KiemKeKhoChiTiet');
        $this->soLuong('cuontp;B4TEST;500;X', 3, self::LAN1)->assertOk();
        $this->quet('cuontp;B4TEST;500;T1')->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_SAI_CHE_DO');
        $this->quet('cuontp;B4TEST;500;X', false)->assertOk()->assertJsonPath('man', 'CUON_CHAN_SO_LUONG')->assertJsonPath('dong.so_luong_thuc_te', 3);
    }

    public function test_ma_bin_lam_tem_dai_dien(): void
    {
        $this->soLuong('E9-B4TEST/1-01-00', 5, self::LAN1)->assertOk();
        $this->soLuong('cuontp;B4TEST;500', 2, self::LAN2)->assertOk()->assertJsonPath('dong.so_luong_thuc_te', 7);
        $this->assertCount(1, $this->dong());
        $this->assertSame('CHAN:900001:B4TEST:500', $this->dong()[0]['KhoaDoiTuong']);
    }

    public function test_luu_cuon_le(): void
    {
        $this->le('cuon-le', 'B4_LOT_A', 1000, 1700, 700)->assertOk()->assertJsonPath('ket_qua', 'DA_GHI')->assertJsonPath('dong.loai', 'CUON_LE');
        $r = $this->dong()[0];
        $this->assertSame(['LE:900001', 900001, 1000, 1700, 700, null, null], [$r['KhoaDoiTuong'], $r['TonCuonLe_ID'], $r['SoDauThucTe'], $r['SoCuoiThucTe'], $r['ChieuDaiThucTe'], $r['SoLuongThucTe'], $r['HeSoChieu']]);
        $this->le('cuon-le', 'B4_LOT_A', 1700, 1100, 600)->assertOk();
        $r = $this->dong()[0];
        $this->assertSame([1700, 1100, 600], [$r['SoDauThucTe'], $r['SoCuoiThucTe'], $r['ChieuDaiThucTe']]);
        $this->assertCount(1, $this->temCua($r));
        $this->assertNull($r['MaCuon']);
        $this->quet('B4_LOT_A')->assertOk()->assertJsonPath('ket_qua', 'CAN_NHAP')->assertJsonPath('man', 'CUON_LE')->assertJsonPath('dong.so_cuoi', 1100);
    }

    public function test_so_sai_bi_tu_choi(): void
    {
        $this->le('cuon-le', 'B4_LOT_A', 500, 500, 0)->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_SO_SAI');
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 200)->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_SO_SAI');
        $this->le('cuon-le', 'B4_LOT_A', -1, 300, 301)->assertStatus(422);
        $this->le('cuon-le', 'B4_LOT_A', 0, 1.5, 1.5)->assertStatus(422);
        $this->le('cuon-le', 'B4_LOT_A', '0', 300, 300)->assertStatus(422);
        $this->assertSame([], $this->dong());
    }

    public function test_luu_cho_xuat_le_chieu_dai_va_moc(): void
    {
        $this->le('cho-xuat-le', F::PART_QR, 300, 100, 200)->assertOk()->assertJsonPath('dong.loai', 'CHO_XUAT_LE');
        $r = $this->dong()[0];
        $this->assertSame(['CXL:900001', 900001, 200, 300, 100, null], [$r['KhoaDoiTuong'], $r['LichSuCat_ID'], $r['ChieuDaiThucTe'], $r['SoDauThucTe'], $r['SoCuoiThucTe'], $r['SoLuongThucTe']]);
        $this->le('cho-xuat-le', 'B4_LOT_A', 300, 100, 200)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_LOAI_DOI');
        DB::update("UPDATE LichSuCat SET FlgXuatKho=1,NguoiXacNhanXuat='qa',ThoiGianXuatKho='2026-12-21T00:00:00Z' WHERE id=900002");
        $this->le('cho-xuat-le', F::LAST_QR, 200, 0, 200)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_LOAI_DOI');
    }

    public function test_cuon_le_moi_va_chua_dinh_danh(): void
    {
        $this->le('cuon-le-moi', 'ZZZ', 0, 250, 250, ['san_pham_id' => 900001])->assertOk()->assertJsonPath('dong.bat_thuong', true);
        $r = $this->dong()[0];
        $this->assertSame(['CUON_LE', 'QR:ZZZ', 900001, null, null, null, 0, 250, 250], [$r['LoaiDoiTuong'], $r['KhoaDoiTuong'], $r['DanhSachSP_ID'], $r['TonCuonLe_ID'], $r['MaCuon'], $r['MaBin'], $r['SoDauThucTe'], $r['SoCuoiThucTe'], $r['ChieuDaiThucTe']]);
        $this->quet('ZZZ')->assertOk()->assertJsonPath('ket_qua', 'CAN_NHAP')->assertJsonPath('man', 'KHONG_TIM_THAY')->assertJsonPath('dong.loai', 'CUON_LE')->assertJsonPath('dong.san_pham.id', 900001);
        $this->postJson('/api/kiem-ke/chua-dinh-danh', ['dot_id' => 1, 'qr' => 'ZZZ'])->assertOk()->assertJsonPath('dong.loai', 'CHUA_DINH_DANH');
        $r = $this->dong()[0];
        $this->assertSame(['CHUA_DINH_DANH', 'QR:ZZZ', null, null, null, null], [$r['LoaiDoiTuong'], $r['KhoaDoiTuong'], $r['DanhSachSP_ID'], $r['SoDauThucTe'], $r['SoCuoiThucTe'], $r['ChieuDaiThucTe']]);
        $this->assertCount(1, $this->dong());
        $this->le('cuon-le-moi', 'YYY', 0, 250, 250, ['san_pham_id' => 999999])->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_SAN_PHAM_SAI');
        $this->postJson('/api/kiem-ke/chua-dinh-danh', ['dot_id' => 1, 'qr' => 'B4_LOT_A'])->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_LOAI_DOI');
    }

    public function test_dong_nguoi_khac_khong_ghi_de(): void
    {
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 300)->assertOk();
        $this->nguoi(900002);
        $this->le('cuon-le', 'B4_LOT_A', 0, 200, 200)->assertOk()->assertJsonPath('ket_qua', 'NGUOI_KHAC_DA_QUET');
        $this->quet('B4_LOT_A')->assertOk()->assertJsonPath('ket_qua', 'NGUOI_KHAC_DA_QUET');
        $this->le('cuon-le', 'B4_LOT_A;khac', 0, 200, 200)->assertOk()->assertJsonPath('ket_qua', 'NGUOI_KHAC_DA_QUET');
        $this->assertSame(300, $this->dong()[0]['SoCuoiThucTe']);
    }

    public function test_dot_duyet_giua_chung(): void
    {
        $this->quet('B4_LOT_A')->assertOk()->assertJsonPath('ket_qua', 'CAN_NHAP');
        $this->dot('DA_DUYET');
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 300)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DOT_DONG');
        $this->assertSame([], $this->dong());
    }

    public function test_ghi_chu_hong_khong_ghi_de(): void
    {
        $this->soLuong('cuontp;B4TEST;500;X', 3, self::LAN1)->assertOk();
        DB::update("UPDATE KiemKeKhoChiTiet SET GhiChu='abc'");
        $this->soLuong('cuontp;B4TEST;500;X', 3, self::LAN2)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DU_LIEU_HONG');
        DB::update("UPDATE KiemKeKhoChiTiet SET GhiChu=NULL, QrDaQuetJson='{'");
        $this->quet('B4_LOT_A')->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DU_LIEU_HONG');
        $this->assertSame('{', $this->dong()[0]['QrDaQuetJson']);
    }

    public function test_tim_san_pham(): void
    {
        $this->getJson('/api/kiem-ke/san-pham?q=B4.')->assertOk()->assertJsonCount(1, 'san_pham')->assertJsonPath('san_pham.0', ['id' => 900001, 'ma' => 'B4.TEST', 'ten' => 'QA Cable']);
        $this->getJson('/api/kiem-ke/san-pham?q=cable')->assertOk()->assertJsonCount(1, 'san_pham');
        $this->getJson('/api/kiem-ke/san-pham?q=%25')->assertOk()->assertJsonCount(0, 'san_pham');
        $this->getJson('/api/kiem-ke/san-pham?q=')->assertStatus(422);
    }

    // ── Việc 24: dòng của tôi và Xoá KK ──

    private function xoa(int $id, array $theo)
    { return $this->postJson('/api/kiem-ke/xoa', ['dot_id' => 1, 'chi_tiet_id' => $id] + $theo); }

    public function test_dong_cua_toi_loc(): void
    {
        $this->quet('cuontp;B4TEST;500;T1')->assertOk();
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 300)->assertOk();
        $this->quet(F::WHOLE_QR)->assertOk();
        $this->postJson('/api/kiem-ke/chua-dinh-danh', ['dot_id' => 1, 'qr' => 'ZZZ'])->assertOk();
        $this->nguoi(900002);
        $this->quet('cuontp;B4TEST;500;T2')->assertOk();
        $this->le('cho-xuat-le', F::PART_QR, 500, 300, 200)->assertOk();
        $this->getJson('/api/kiem-ke/dong-cua-toi?loc=tat_ca')->assertOk()->assertJsonCount(2, 'dong');
        $this->nguoi(F::ID);
        $this->getJson('/api/kiem-ke/dong-cua-toi?loc=tat_ca')->assertOk()->assertJsonCount(4, 'dong')
            ->assertJsonPath('dong.0.cua_toi.so_tem', 1)->assertJsonPath('dong.0.so_luong_thuc_te', 2);
        foreach (['chan' => 'CUON_CHAN', 'le' => 'CUON_LE', 'cho_xuat' => 'CHO_XUAT_CHAN', 'bat_thuong' => 'CHUA_DINH_DANH'] as $loc => $loai)
            $this->getJson('/api/kiem-ke/dong-cua-toi?loc=' . $loc)->assertOk()->assertJsonCount(1, 'dong')->assertJsonPath('dong.0.loai', $loai);
        $this->getJson('/api/kiem-ke/dong-cua-toi?loc=khac')->assertStatus(422);
        $this->getJson('/api/kiem-ke/trang-thai')->assertOk()->assertJsonPath('cua_toi.so_dong', 4)->assertJsonPath('cua_toi.so_lan', 4);
    }

    public function test_chi_tiet_chi_du_lieu_cua_toi(): void
    {
        $this->quet('cuontp;B4TEST;500;T1')->assertOk();
        $this->nguoi(900002);
        $this->quet('cuontp;B4TEST;500;T2')->assertOk();
        $id = $this->dong()[0]['id'];
        $this->getJson('/api/kiem-ke/dong/' . $id)->assertOk()->assertJsonCount(1, 'tem')->assertJsonPath('tem.0.qr', 'cuontp;B4TEST;500;T2')->assertJsonPath('lan_nhap', []);
        DB::delete('DELETE FROM KiemKeKhoChiTiet');
        $this->soLuong('cuontp;B4TEST;500;X', 300, self::LAN1)->assertOk();
        $this->soLuong('cuontp;B4TEST;500;X', 400, self::LAN2)->assertOk();
        $this->nguoi(F::ID);
        $this->soLuong('cuontp;B4TEST;500;X', 5, self::LAN3)->assertOk();
        $id = $this->dong()[0]['id'];
        $this->getJson('/api/kiem-ke/dong/' . $id)->assertOk()->assertJsonCount(1, 'lan_nhap')->assertJsonPath('lan_nhap.0.ma_lan', self::LAN3)->assertJsonPath('lan_nhap.0.xoa_duoc', true);
        $this->nguoi(900002);
        $this->getJson('/api/kiem-ke/dong/' . $id)->assertOk()->assertJsonCount(2, 'lan_nhap')
            ->assertJsonPath('lan_nhap.0.xoa_duoc', false)->assertJsonPath('lan_nhap.1.xoa_duoc', true)->assertJsonPath('dong.so_luong_thuc_te', 705);
        $this->getJson('/api/kiem-ke/dong/999')->assertStatus(404)->assertJsonPath('error_code', 'KIEM_KE_KHONG_THAY_DONG');
    }

    public function test_xoa_tem_va_xoa_dong(): void
    {
        foreach (['T1', 'T2', 'T3'] as $t) $this->quet('cuontp;B4TEST;500;' . $t)->assertOk();
        $id = $this->dong()[0]['id'];
        $this->xoa($id, ['qr' => 'cuontp;B4TEST;500;T2'])->assertOk()->assertJsonPath('ket_qua', 'DA_XOA')->assertJsonPath('dong.so_luong_thuc_te', 2);
        $this->assertSame(['cuontp;B4TEST;500;T1', 'cuontp;B4TEST;500;T3'], array_column($this->temCua($this->dong()[0]), 'Qr'));
        $this->xoa($id, ['qr' => 'cuontp;B4TEST;500;T2'])->assertOk()->assertJsonPath('ket_qua', 'DA_XOA_TRUOC');
        $this->xoa($id, ['qr' => 'cuontp;B4TEST;500;T1'])->assertOk();
        $this->xoa($id, ['qr' => 'cuontp;B4TEST;500;T3'])->assertOk()->assertJsonPath('ket_qua', 'DA_XOA')->assertJsonPath('dong', null);
        $this->assertSame([], $this->dong());
        $this->xoa($id, ['qr' => 'cuontp;B4TEST;500;T3'])->assertOk()->assertJsonPath('ket_qua', 'DA_XOA_TRUOC');
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 300)->assertOk();
        $this->xoa($this->dong()[0]['id'], ['qr' => 'B4_LOT_A'])->assertOk()->assertJsonPath('dong', null);
        $this->assertSame([], $this->dong());
        $this->xoa(1, ['qr' => 'x', 'ma_lan' => self::LAN1])->assertStatus(422);
        $this->xoa(1, [])->assertStatus(422);
    }

    public function test_xoa_lan_nhap_gan_nhat(): void
    {
        $this->soLuong('cuontp;B4TEST;500;X', 300, self::LAN1)->assertOk();
        $gio1 = $this->dong()[0]['ThoiGianKiemKe'];
        usleep(2000);
        $this->soLuong('cuontp;B4TEST;500;X', 400, self::LAN2)->assertOk();
        $id = $this->dong()[0]['id'];
        $this->xoa($id, ['ma_lan' => self::LAN1])->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_CHI_XOA_LAN_CUOI');
        $this->xoa($id, ['ma_lan' => self::LAN2])->assertOk()->assertJsonPath('dong.so_luong_thuc_te', 300);
        $r = $this->dong()[0];
        $this->assertSame([300, $gio1, 900001], [$r['SoLuongThucTe'], $r['ThoiGianKiemKe'], $r['NguoiKiemKe_ID']]);
        $this->xoa($id, ['ma_lan' => self::LAN2])->assertOk()->assertJsonPath('ket_qua', 'DA_XOA_TRUOC');
        $this->xoa($id, ['ma_lan' => self::LAN1])->assertOk()->assertJsonPath('dong', null);
        $this->assertSame([], $this->dong());
    }

    public function test_khong_xoa_cua_nguoi_khac(): void
    {
        $this->quet('cuontp;B4TEST;500;T1')->assertOk();
        $this->soLuong('cuontp;B4TEST;500', 0 + 1, self::LAN1)->assertStatus(409);
        $this->nguoi(900002);
        $id = $this->dong()[0]['id'];
        $this->xoa($id, ['qr' => 'cuontp;B4TEST;500;T1'])->assertStatus(403)->assertJsonPath('error_code', 'KIEM_KE_KHONG_PHAI_CUA_BAN');
        $this->assertSame(1, $this->dong()[0]['SoLuongThucTe']);
    }

    public function test_xoa_khi_dot_dong(): void
    {
        $this->quet('cuontp;B4TEST;500;T1')->assertOk();
        $this->dot('DA_DUYET');
        $this->xoa($this->dong()[0]['id'], ['qr' => 'cuontp;B4TEST;500;T1'])->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DOT_DONG');
        $this->assertCount(1, $this->dong());
    }

    // ── Sửa sau rà cuối ──

    public function test_man_luu_khong_ghi_de_du_lieu_sua_tay(): void
    {
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 300)->assertOk();
        DB::update("UPDATE KiemKeKhoChiTiet SET GhiChu='ghi tay: cuon uot'");
        $this->le('cuon-le', 'B4_LOT_A', 0, 200, 200)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DU_LIEU_HONG');
        DB::update("UPDATE KiemKeKhoChiTiet SET GhiChu=NULL, QrDaQuetJson='{\"Qr\":\"B4_LOT_A\"}'");
        $this->le('cuon-le', 'B4_LOT_A', 0, 200, 200)->assertStatus(409)->assertJsonPath('error_code', 'KIEM_KE_DU_LIEU_HONG');
        $this->assertSame([300, '{"Qr":"B4_LOT_A"}'], [$this->dong()[0]['SoCuoiThucTe'], $this->dong()[0]['QrDaQuetJson']]);
    }

    public function test_san_pham_kiem_lai_trong_giao_dich(): void
    {
        // Sản phẩm bị xoá trước khi ghi: báo lỗi nghiệp vụ, không phải lỗi 500.
        DB::statement('PRAGMA foreign_keys=OFF');
        DB::delete('DELETE FROM DanhSachMaSP WHERE id=900001');
        $this->le('cuon-le-moi', 'ZZZ', 0, 250, 250, ['san_pham_id' => 900001])->assertStatus(422)->assertJsonPath('error_code', 'KIEM_KE_SAN_PHAM_SAI');
        $this->assertSame([], $this->dong());
    }

    // ── Đợt 6: máy chủ trả đủ dữ liệu cho giao diện đã duyệt ──

    public function test_trang_thai_khong_vai_tro(): void
    {
        DB::delete('DELETE FROM user_roles WHERE user_id=?', [F::ID]);
        $this->getJson('/api/kiem-ke/trang-thai')->assertOk()->assertJsonPath('co_kiem_ke', true)->assertJsonPath('co_quyen', false)
            ->assertJsonPath('dot.ma_dot', 'KK-2026-12-22')->assertJsonPath('cua_toi', null);
        $this->quet('B4_LOT_A')->assertStatus(403);
        $this->nguoi(900002);
        $this->getJson('/api/kiem-ke/trang-thai')->assertOk()->assertJsonPath('co_quyen', true);
    }

    public function test_nguoi_khac_co_gio(): void
    {
        $this->quet('cuontp;B4TEST;500;T1')->assertOk();
        $gio = $this->temCua($this->dong()[0])[0]['ThoiGian'];
        $this->nguoi(900002);
        $this->quet('cuontp;B4TEST;500;T1')->assertOk()->assertJsonPath('ket_qua', 'NGUOI_KHAC_DA_QUET')->assertJsonPath('nguoi', 'b4_qa_wh1')->assertJsonPath('thoi_gian', $gio);
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 300)->assertOk();
        $gio = $this->dong()[1]['ThoiGianKiemKe'];
        $this->nguoi(F::ID);
        $this->le('cuon-le', 'B4_LOT_A', 0, 200, 200)->assertOk()->assertJsonPath('ket_qua', 'NGUOI_KHAC_DA_QUET')->assertJsonPath('thoi_gian', $gio);
    }

    public function test_cho_xuat_co_ke_hoach_va_xuat(): void
    {
        $this->quet(F::PART_QR)->assertOk()->assertJsonPath('doi_tuong.ke_hoach', 'B4_QA_01')->assertJsonPath('doi_tuong.xuat_boi', null);
        $this->quet(F::WHOLE_QR)->assertOk()->assertJsonPath('dong.ke_hoach', 'B4_QA_01');
        DB::update("UPDATE LichSuCat SET FlgXuatKho=1,NguoiXacNhanXuat='qa',ThoiGianXuatKho='2026-12-21T00:00:00Z' WHERE id=900002");
        $this->quet(F::LAST_QR)->assertOk()->assertJsonPath('muc', 'canh')->assertJsonPath('doi_tuong.xuat_boi', 'qa')
            ->assertJsonPath('doi_tuong.xuat_luc', '2026-12-21T00:00:00Z')->assertJsonPath('dong.ke_hoach', 'B4_QA_01');
        $this->quet('B4_LOT_A')->assertOk()->assertJsonPath('doi_tuong.ke_hoach', null);
    }

    public function test_nhap_so_luong_nhan_0(): void
    {
        $this->soLuong('cuontp;B4TEST;500;X', 0, self::LAN1)->assertOk()->assertJsonPath('dong.so_luong_thuc_te', 0);
        $this->assertSame([0, 'DA_KIEM'], [$this->dong()[0]['SoLuongThucTe'], $this->dong()[0]['TrangThaiKiemDem']]);
    }

    public function test_dong_du_cho_giao_dien(): void
    {
        $this->quet('B4_LOT_A')->assertOk()->assertJsonPath('doi_tuong.ma_cuon', 'B4_LOT_A');
        $this->le('cuon-le', 'B4_LOT_A', 0, 300, 300)->assertOk()->assertJsonPath('dong.ma_cuon', 'B4_LOT_A');
        $this->quet(F::WHOLE_QR)->assertOk()->assertJsonPath('doi_tuong.quy_cach', 500)->assertJsonPath('dong.quy_cach', 500)->assertJsonPath('dong.ma_cuon', null);
        // Màn 8 hiện "Mốc 500 → 220 · giảm" nên chờ xuất lẻ lưu cả mốc đã nhập (C# chỉ đọc ChieuDaiThucTe).
        $this->le('cho-xuat-le', F::PART_QR, 500, 220, 280)->assertOk()->assertJsonPath('dong.so_dau', 500)->assertJsonPath('dong.so_cuoi', 220)->assertJsonPath('dong.chieu_dai', 280);
        $this->soLuong('cuontp;B4TEST;500;X', 3, self::LAN1)->assertOk()->assertJsonPath('dong.cua_toi.so_lan_nhap', 1);
        $id = $this->soLuong('cuontp;B4TEST;500;Y', 2, self::LAN2)->assertOk()->assertJsonPath('dong.cua_toi.so_lan_nhap', 2)->json('dong.id');
        // Màn 9: "Lúc 12:00 · tem cuontp;…" — mỗi lần nhập giữ tem đại diện đã quét.
        $this->getJson('/api/kiem-ke/dong/' . $id)->assertOk()->assertJsonPath('lan_nhap.0.qr', 'cuontp;B4TEST;500;X')->assertJsonPath('lan_nhap.1.qr', 'cuontp;B4TEST;500;Y');
    }
}
