<?php
namespace Tests\Unit\TonKho;

use App\Services\TonKho\TonKhoCoDau;
use PHPUnit\Framework\Attributes\DataProvider;
use PHPUnit\Framework\TestCase;

/** Đối chiếu từng quy tắc với DG_TonKhoBTP_v02/Database/Kho/TonKho/TonKhoCoDau.cs. Chỉ dùng SQLite trong bộ nhớ. */
final class TonKhoCoDauTest extends TestCase
{
    public static function bangKhoaLot(): array
    {
        return [
            ['A-123/x', '123'], [' A-B-77/9 ', '77'], ['A-/x', 'A-/x'], ['/x', '/x'], ['ABC', 'ABC'],
            ['X-1/Y-123/Z', '1'], ["\tX-5/1\r\n", '5'], ['-5/1', '5'], [null, ''], ["\u{00A0}ABC", "\u{00A0}ABC"],
            ['E7-264772/4-01-00', '264772'],
        ];
    }

    #[DataProvider('bangKhoaLot')]
    public function test_khoa_lot_php_va_sql_khop_csharp(?string $maBin, string $mongDoi): void
    {
        $this->assertSame($mongDoi, TonKhoCoDau::layKhoaLot($maBin));
        $pdo = new \PDO('sqlite::memory:');
        $pdo->exec('CREATE TABLE TTThanhPham(id INTEGER PRIMARY KEY, MaBin TEXT)');
        $pdo->prepare('INSERT INTO TTThanhPham(id,MaBin) VALUES(1,?)')->execute([$maBin]);
        $this->assertSame($mongDoi, $pdo->query('SELECT '.TonKhoCoDau::KHOA_LOT_SQL.' FROM TTThanhPham tp')->fetchColumn());
    }
    /** NhomTonChanSql của C# (TonKhoCoDau.cs dòng 102–131), dán nguyên văn; chỉ đổi @SanPhamId thành :SanPhamId. */
    private static function nhomTonChanSqlCsharp(): string
    {
        return "
SELECT g.SanPhamId, g.Lot, g.ChieuDai,
       SUM(g.SoCuon), SUM(g.DaLay), SUM(g.DaChuyenLe), SUM(g.SoReel), MAX(g.ThuongAm)
FROM (
    SELECT tp.DanhSachSP_ID AS SanPhamId,
           ".TonKhoCoDau::KHOA_LOT_SQL." AS Lot,
           COALESCE(cd.ChieuDai_1cuon,0) AS ChieuDai,
           COALESCE(cd.SoCuon,0) AS SoCuon,
           COALESCE(ls.SoLuong,0) AS DaLay,
           CASE WHEN cd.SoCuon>0 THEN COALESCE(re.SoReel,0) ELSE 0 END AS SoReel,
           CASE WHEN cd.SoCuon>0 THEN COALESCE(re.DaChuyenLe,0) ELSE 0 END AS DaChuyenLe,
           CASE WHEN COALESCE(cd.SoCuon,0)<0 AND nk.LoaiNhapKho<>'KIEM_KE' THEN 1 ELSE 0 END AS ThuongAm
    FROM TTCuonDay cd
    JOIN TTNhapKhoTP nk ON nk.id=cd.ThongTinNhapKho_ID
    JOIN TTThanhPham tp ON tp.id=nk.TTThanhPham_ID
    LEFT JOIN (SELECT TTCuonDay_ID, SUM(SoLuong) AS SoLuong
               FROM LichSuLayCuon GROUP BY TTCuonDay_ID) ls ON ls.TTCuonDay_ID=cd.id
    LEFT JOIN (SELECT cl.TTCuonDay_ID, cl.TTThanhPham_ID, COUNT(*) AS SoReel,
                      SUM(CASE WHEN h.TonCuonLe_ID IS NOT NULL THEN 1 ELSE 0 END) AS DaChuyenLe
               FROM TonCuonLe cl
               LEFT JOIN (SELECT DISTINCT TonCuonLe_ID FROM LichSuCat WHERE LoaiNguon='CUON_CHAN') h
                      ON h.TonCuonLe_ID=cl.id
               GROUP BY cl.TTCuonDay_ID, cl.TTThanhPham_ID) re
           -- Cùng quy ước BC_TonKho_DB.ConvertedReelCountSql: reel phải trỏ đúng nguồn VÀ đúng TTThanhPham của nguồn.
           ON re.TTCuonDay_ID=cd.id AND re.TTThanhPham_ID=tp.id
    WHERE tp.NhapKho=1 AND tp.Temp=0 AND cd.SoDau IS NULL AND cd.SoCuoi IS NULL
      AND (:SanPhamId IS NULL OR tp.DanhSachSP_ID=:SanPhamId)
) g
GROUP BY g.SanPhamId, g.Lot, g.ChieuDai
ORDER BY g.SanPhamId, g.ChieuDai, g.Lot;";
    }

    private \PDO $db;

    protected function setUp(): void
    {
        $this->db = new \PDO('sqlite::memory:');
        $this->db->setAttribute(\PDO::ATTR_ERRMODE, \PDO::ERRMODE_EXCEPTION);
        foreach ([
            'CREATE TABLE TTThanhPham(id INTEGER PRIMARY KEY, DanhSachSP_ID INTEGER, MaBin TEXT, NhapKho INTEGER DEFAULT 1, Temp INTEGER DEFAULT 0)',
            "CREATE TABLE TTNhapKhoTP(id INTEGER PRIMARY KEY, TTThanhPham_ID INTEGER, NgayNhapKho TEXT, DateInsert TEXT, LoaiNhapKho TEXT NOT NULL DEFAULT 'SAN_XUAT')",
            'CREATE TABLE TTCuonDay(id INTEGER PRIMARY KEY, SoCuon INTEGER, ChieuDai_1cuon INTEGER, SoDau INTEGER, SoCuoi INTEGER, ThongTinNhapKho_ID INTEGER, Ngay TEXT, DateInsert TEXT)',
            'CREATE TABLE LichSuLayCuon(id INTEGER PRIMARY KEY, TTCuonDay_ID INTEGER, SoLuong INTEGER)',
            'CREATE TABLE TonCuonLe(id INTEGER PRIMARY KEY, TTThanhPham_ID INTEGER, TTCuonDay_ID INTEGER)',
            'CREATE TABLE LichSuCat(id INTEGER PRIMARY KEY, TonCuonLe_ID INTEGER, LoaiNguon TEXT)',
        ] as $sql) $this->db->exec($sql);
    }

    /** Thêm một nguồn chẵn; trả [TTThanhPham_ID, TTCuonDay_ID]. */
    private function nguon(int $sp, string $maBin, int $chieuDai, ?int $soCuon, string $loai = 'SAN_XUAT', string $ngay = '2026-01-01', int $nhapKho = 1, int $temp = 0, ?int $soDau = null, ?int $soCuoi = null): array
    {
        $this->db->prepare('INSERT INTO TTThanhPham(DanhSachSP_ID,MaBin,NhapKho,Temp) VALUES(?,?,?,?)')->execute([$sp, $maBin, $nhapKho, $temp]);
        $tp = (int)$this->db->lastInsertId();
        $this->db->prepare('INSERT INTO TTNhapKhoTP(TTThanhPham_ID,NgayNhapKho,LoaiNhapKho) VALUES(?,?,?)')->execute([$tp, $ngay, $loai]);
        $nk = (int)$this->db->lastInsertId();
        $this->db->prepare('INSERT INTO TTCuonDay(SoCuon,ChieuDai_1cuon,SoDau,SoCuoi,ThongTinNhapKho_ID) VALUES(?,?,?,?,?)')->execute([$soCuon, $chieuDai, $soDau, $soCuoi, $nk]);
        return [$tp, (int)$this->db->lastInsertId()];
    }

    private function lay(int $cd, int $soLuong): void
    {
        $this->db->prepare('INSERT INTO LichSuLayCuon(TTCuonDay_ID,SoLuong) VALUES(?,?)')->execute([$cd, $soLuong]);
    }

    /** Thêm một reel lẻ liên kết nguồn, kèm $soLichSu dòng lịch sử cắt từ cuộn chẵn. */
    private function reel(array $nguon, int $soLichSu): void
    {
        $this->db->prepare('INSERT INTO TonCuonLe(TTThanhPham_ID,TTCuonDay_ID) VALUES(?,?)')->execute([$nguon[0], $nguon[1]]);
        $id = (int)$this->db->lastInsertId();
        for ($i = 0; $i < $soLichSu; $i++) $this->db->prepare("INSERT INTO LichSuCat(TonCuonLe_ID,LoaiNguon) VALUES(?,'CUON_CHAN')")->execute([$id]);
    }

    public function test_nhap_49_lay_4_con_45(): void
    {
        $n = $this->nguon(1, 'E7-L1/1', 500, 49);
        $this->lay($n[1], 4);
        $nhom = TonKhoCoDau::docNhomTonChan($this->db, 1);
        $this->assertCount(1, $nhom);
        $this->assertSame(45, $nhom[0]['Ton']);
        $this->assertSame('L1', $nhom[0]['Lot']);
        $this->assertSame(45, TonKhoCoDau::tinhPoolTheoQuyCach($nhom)['1|500']['ThucTe']);
    }

    public function test_mau_thuan_chuyen_le_khong_cong_bo(): void
    {
        $n = $this->nguon(1, 'E7-L1/1', 500, 49);
        $this->lay($n[1], 10);
        for ($i = 0; $i < 5; $i++) $this->reel($n, 1);
        $this->reel($n, 0);
        $nhom = TonKhoCoDau::docNhomTonChan($this->db, 1);
        $this->assertTrue($nhom[0]['MauThuan']);
        $this->assertNull($nhom[0]['Ton']);
        $pool = TonKhoCoDau::tinhPoolTheoQuyCach($nhom)['1|500'];
        $this->assertTrue($pool['CoMauThuan']);
        $this->assertSame(0, $pool['ThucTe']);
        $this->assertStringContainsString('6 reel liên kết nguồn chẵn nhưng 5 reel', $pool['CanhBao'][0]);
        $this->assertSame(['ThucTe' => 0, 'DatTruoc' => 15, 'KhaDung' => 0, 'Thieu' => 15], TonKhoCoDau::tinhKhaDung(0, 15, true));
    }

    public function test_hai_lot_cung_500m_cong_vao_pool(): void
    {
        $this->nguon(1, 'E7-A/1', 500, 3);
        $this->nguon(1, 'E7-B/1', 500, 2);
        $nhom = TonKhoCoDau::docNhomTonChan($this->db, 1);
        $this->assertCount(2, $nhom);
        $this->assertSame(5, TonKhoCoDau::tinhPoolTheoQuyCach($nhom)['1|500']['ThucTe']);
        $this->nguon(1, 'E7-C/1', 300, 1);
        $pool = TonKhoCoDau::tinhPoolTheoSanPham(TonKhoCoDau::docNhomTonChan($this->db, 1))[1];
        $this->assertSame(6, $pool['ThucTe']);
        $this->assertNull($pool['ChieuDai']);
    }

    public function test_kha_dung_va_thieu(): void
    {
        $this->assertSame(['ThucTe' => 70, 'DatTruoc' => 80, 'KhaDung' => 0, 'Thieu' => 10], TonKhoCoDau::tinhKhaDung(70, 80));
        $this->assertSame(15, TonKhoCoDau::tinhKhaDung(0, 15)['Thieu']);
        $this->assertSame(['ThucTe' => -5, 'DatTruoc' => 0, 'KhaDung' => 0, 'Thieu' => 0], TonKhoCoDau::tinhKhaDung(-5, 0));
        $this->assertSame(['ThucTe' => 100, 'DatTruoc' => 30, 'KhaDung' => 70, 'Thieu' => 0], TonKhoCoDau::tinhKhaDung(100, 30));
    }

    public function test_phieu_kiem_ke_am_khong_canh_bao_nguon_thuong_am(): void
    {
        $this->nguon(1, 'E7-L1/1', 500, 10);
        $this->nguon(1, 'E7-L1/2', 500, -3, 'KIEM_KE');
        $nhom = TonKhoCoDau::docNhomTonChan($this->db, 1);
        $this->assertSame(7, $nhom[0]['Ton']);
        $this->assertFalse($nhom[0]['CoNguonThuongAm']);
        $this->nguon(1, 'E7-L1/3', 500, -2);
        $nhom = TonKhoCoDau::docNhomTonChan($this->db, 1);
        $this->assertTrue($nhom[0]['CoNguonThuongAm']);
        $pool = TonKhoCoDau::tinhPoolTheoQuyCach($nhom)['1|500'];
        $this->assertStringContainsString('có nguồn nhập thường số cuộn âm', implode(' ', $pool['CanhBao']));
    }

    public function test_nhom_am_danh_dau_va_canh_bao(): void
    {
        $n = $this->nguon(1, 'E7-L1/1', 500, 1);
        $this->lay($n[1], 3);
        $nhom = TonKhoCoDau::docNhomTonChan($this->db, 1);
        $this->assertSame(-2, $nhom[0]['Ton']);
        $pool = TonKhoCoDau::tinhPoolTheoQuyCach($nhom)['1|500'];
        $this->assertTrue($pool['CoNhomAm']);
        $this->assertSame(-2, $pool['ThucTe']);
        $this->assertStringContainsString('tồn thô âm (-2 cuộn)', $pool['CanhBao'][0]);
    }

    public function test_mot_reel_hai_lich_su_chi_tinh_mot_lan(): void
    {
        $n = $this->nguon(1, 'E7-L1/1', 500, 5);
        $this->reel($n, 2);
        $nhom = TonKhoCoDau::docNhomTonChan($this->db, 1);
        $this->assertSame(1, $nhom[0]['DaChuyenLe']);
        $this->assertSame(1, $nhom[0]['SoReelLienKet']);
        $this->assertSame(4, $nhom[0]['Ton']);
    }

    public function test_loai_nguon_khong_hop_le(): void
    {
        $this->nguon(1, 'E7-L1/1', 500, 5, soDau: 0, soCuoi: 500);
        $this->nguon(1, 'E7-L2/1', 500, 5, nhapKho: 0);
        $this->nguon(1, 'E7-L3/1', 500, 5, temp: 1);
        $this->assertSame([], TonKhoCoDau::docNhomTonChan($this->db, 1));
        $this->assertSame([], TonKhoCoDau::docNguonTonChan($this->db, null));
    }

    public function test_tong_nguon_bang_sql_csharp(): void
    {
        $a = $this->nguon(1, 'E7-L1/1', 500, 49);
        $this->lay($a[1], 10);
        for ($i = 0; $i < 5; $i++) $this->reel($a, 1);
        $this->reel($a, 0);
        $b = $this->nguon(1, ' E7-L2/1 ', 500, 10);
        $this->nguon(1, 'E7-L2/2', 500, -3, 'KIEM_KE');
        $this->reel($b, 2);
        $this->nguon(1, 'E7-L2/3', 500, -2);
        $c = $this->nguon(2, 'PLAIN', 300, 1);
        $this->lay($c[1], 3);
        $this->nguon(2, 'E8-X/1', 0, null);
        foreach ([null, 1, 2] as $sp) {
            $q = $this->db->prepare(self::nhomTonChanSqlCsharp());
            $q->execute([':SanPhamId' => $sp]);
            $csharp = $q->fetchAll(\PDO::FETCH_NUM);
            $php = TonKhoCoDau::docNhomTonChan($this->db, $sp);
            $this->assertCount(count($csharp), $php);
            foreach ($csharp as $i => $r) {
                $this->assertSame(
                    [(int)$r[0], (string)$r[1], (int)$r[2], (int)$r[3], (int)$r[4], (int)$r[5], (int)$r[6], (int)$r[7] !== 0],
                    [$php[$i]['SanPhamId'], $php[$i]['Lot'], $php[$i]['ChieuDai'], $php[$i]['Nhap'], $php[$i]['DaLay'], $php[$i]['DaChuyenLe'], $php[$i]['SoReelLienKet'], $php[$i]['CoNguonThuongAm']]
                );
            }
        }
    }

    public function test_con_lai_tung_nguon_va_thu_tu_fifo(): void
    {
        $muon = $this->nguon(1, 'E7-L1/1', 500, 3, ngay: '2026-02-01');
        $som = $this->nguon(1, 'E7-L1/2', 500, 2, ngay: '2026-01-01');
        $this->lay($muon[1], 1);
        $nguon = TonKhoCoDau::docNguonTonChan($this->db, 1);
        $this->assertSame([$som[1], $muon[1]], array_column($nguon, 'TTCuonDay_ID'));
        $this->assertSame([2, 2], array_column($nguon, 'ConLai'));
        $this->assertSame('L1', $nguon[0]['Lot']);
        $this->assertSame('E7-L1/2', $nguon[0]['MaBin']);
    }

    /** GiaTriHieuLucLayCuonSql và GiaTriHieuLucCatSql của C# (TonKhoCoDau.cs dòng 243–266) sau khi ghép hằng, dán nguyên văn (CRLF thành LF). */
    public function test_sql_hieu_luc_khop_nguyen_van_csharp(): void
    {
        $dieuKien = "kk.TrangThai IN ('DA_DUYET','DA_DUYET_CO_LOI')
                 AND h.TrangThaiApDung IN ('DA_AP_DUNG','LOI_TON_0')
               ORDER BY kk.ThoiGianDuyet DESC, kk.id DESC, h.id DESC LIMIT 1";
        $laThieu = "hl.TrangThaiApDung='LOI_TON_0' OR hl.TrangThaiKiemDem='MAC_DINH_0'";
        $layCuon = "(SELECT CASE WHEN ".$laThieu."
            THEN 0 ELSE hl.SoLuongThucTe*COALESCE(cd.ChieuDai_1cuon,0) END
            FROM KiemKeKhoChiTiet hl
            WHERE hl.id=(SELECT h.id FROM KiemKeKhoChiTiet h JOIN KiemKeKho kk ON kk.id=h.KiemKeKho_ID
               WHERE h.LoaiDoiTuong='CHO_XUAT_CHAN' AND h.LichSuLayCuon_ID=ls.id
                 AND ".$dieuKien."))";
        $cat = "(SELECT CASE WHEN ".$laThieu."
            THEN 0 ELSE hl.ChieuDaiThucTe END
            FROM KiemKeKhoChiTiet hl
            WHERE hl.id=(SELECT h.id FROM KiemKeKhoChiTiet h JOIN KiemKeKho kk ON kk.id=h.KiemKeKho_ID
               WHERE h.LoaiDoiTuong='CHO_XUAT_LE' AND h.LichSuCat_ID=ls.id
                 AND ".$dieuKien."))";
        $this->assertSame($layCuon, TonKhoCoDau::GIA_TRI_HIEU_LUC_LAY_CUON_SQL);
        $this->assertSame($cat, TonKhoCoDau::GIA_TRI_HIEU_LUC_CAT_SQL);
    }

    /**
     * Đợt: [id, TrangThai, ThoiGianDuyet]. Dòng: [id, đợt, ApDung, KiemDem, SoLuongThucTe, ChieuDaiThucTe].
     * Dòng trỏ tới kiện đang xét ($loai, $lichSuId). LichSuLayCuon 1 → TTCuonDay 500 m; 2 → ChieuDai_1cuon NULL.
     */
    public static function bangKienThieu(): array
    {
        $duyet = [[1, 'DA_DUYET', '2026-12-20T10:00:00.000Z']];
        return [
            'cắt LOI_TON_0' => ['le', 1, $duyet, [[1, 1, 'LOI_TON_0', 'CHUA_KIEM', null, null]], true],
            'cắt MAC_DINH_0' => ['le', 1, $duyet, [[1, 1, 'DA_AP_DUNG', 'MAC_DINH_0', null, null]], true],
            'cắt đếm 140 m' => ['le', 1, $duyet, [[1, 1, 'DA_AP_DUNG', 'DA_KIEM', null, 140]], false],
            'cắt đếm 0 m' => ['le', 1, $duyet, [[1, 1, 'DA_AP_DUNG', 'DA_KIEM', null, 0]], true],
            'lấy nguyên 0 cuộn' => ['chan', 1, $duyet, [[1, 1, 'DA_AP_DUNG', 'DA_KIEM', 0, null]], true],
            'lấy nguyên 1 cuộn 500 m' => ['chan', 1, $duyet, [[1, 1, 'DA_AP_DUNG', 'DA_KIEM', 1, null]], false],
            'lấy nguyên 1 cuộn, chiều dài NULL' => ['chan', 2, $duyet, [[1, 1, 'DA_AP_DUNG', 'DA_KIEM', 1, null]], true],
            'đợt đang kiểm' => ['le', 1, [[1, 'DANG_KIEM_KE', null]], [[1, 1, 'LOI_TON_0', 'CHUA_KIEM', null, null]], false],
            'dòng chờ duyệt' => ['le', 1, $duyet, [[1, 1, 'CHO_DUYET', 'MAC_DINH_0', null, null]], false],
            'đợt sau kiểm lại được' => ['le', 1, [[1, 'DA_DUYET', '2026-12-20T10:00:00.000Z'], [2, 'DA_DUYET_CO_LOI', '2026-12-21T10:00:00.000Z']],
                [[1, 1, 'LOI_TON_0', 'CHUA_KIEM', null, null], [2, 2, 'DA_AP_DUNG', 'DA_KIEM', null, 100]], false],
            'đợt sau ghi 0' => ['le', 1, [[1, 'DA_DUYET', '2026-12-21T10:00:00.000Z'], [2, 'DA_DUYET', '2026-12-20T10:00:00.000Z']],
                [[1, 1, 'LOI_TON_0', 'CHUA_KIEM', null, null], [2, 2, 'DA_AP_DUNG', 'DA_KIEM', null, 100]], true],
            'cùng giờ duyệt, đợt id lớn ghi 0' => ['le', 1, [[1, 'DA_DUYET', '2026-12-20T10:00:00.000Z'], [2, 'DA_DUYET', '2026-12-20T10:00:00.000Z']],
                [[1, 1, 'DA_AP_DUNG', 'DA_KIEM', null, 100], [2, 2, 'LOI_TON_0', 'CHUA_KIEM', null, null]], true],
            'không có dòng kiểm kê' => ['le', 1, $duyet, [], false],
            'áp dụng mà số thực tế NULL' => ['chan', 1, $duyet, [[1, 1, 'DA_AP_DUNG', 'DA_KIEM', null, null]], false],
        ];
    }

    #[DataProvider('bangKienThieu')]
    public function test_la_thieu_sau_kiem_ke(string $loai, int $lichSuId, array $dot, array $dong, bool $mongDoi): void
    {
        $pdo = new \PDO('sqlite::memory:');
        $pdo->exec(\Tests\Support\B4Fixture::KIEM_KE_DDL);
        $pdo->exec('CREATE TABLE LichSuCat(id INTEGER PRIMARY KEY); CREATE TABLE LichSuLayCuon(id INTEGER PRIMARY KEY, TTCuonDay_ID INTEGER);
            CREATE TABLE TTCuonDay(id INTEGER PRIMARY KEY, ChieuDai_1cuon INTEGER);
            INSERT INTO LichSuCat VALUES(1); INSERT INTO TTCuonDay VALUES(1,500),(2,NULL); INSERT INTO LichSuLayCuon VALUES(1,1),(2,2);');
        foreach ($dot as [$id, $trangThai, $duyet]) {
            $pdo->prepare("INSERT INTO KiemKeKho(id,MaDot,NgayKiemKe,TrangThai,ThoiGianDuyet,NguoiTao_ID,NguoiTao) VALUES(?,?,'2026-12-20',?,?,1,'qa')")
                ->execute([$id, 'KK'.$id, $trangThai, $duyet]);
        }
        foreach ($dong as [$id, $dotId, $apDung, $kiemDem, $soLuong, $chieuDai]) {
            $pdo->prepare('INSERT INTO KiemKeKhoChiTiet(id,KiemKeKho_ID,LoaiDoiTuong,KhoaDoiTuong,LichSuCat_ID,LichSuLayCuon_ID,TrangThaiApDung,TrangThaiKiemDem,SoLuongThucTe,ChieuDaiThucTe) VALUES(?,?,?,?,?,?,?,?,?,?)')
                ->execute([$id, $dotId, $loai === 'le' ? 'CHO_XUAT_LE' : 'CHO_XUAT_CHAN', 'K'.$id, $loai === 'le' ? $lichSuId : null,
                    $loai === 'chan' ? $lichSuId : null, $apDung, $kiemDem, $soLuong, $chieuDai]);
        }
        $this->assertSame($mongDoi, TonKhoCoDau::laThieuSauKiemKe($pdo, $loai, $lichSuId));
    }

    public function test_la_thieu_loai_sai_bao_loi(): void
    {
        $this->expectException(\InvalidArgumentException::class);
        TonKhoCoDau::laThieuSauKiemKe(new \PDO('sqlite::memory:'), 'khac', 1);
    }
}
