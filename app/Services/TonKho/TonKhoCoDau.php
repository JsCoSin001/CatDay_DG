<?php
namespace App\Services\TonKho;

/**
 * Tồn cuộn chẵn có dấu, chép từ DG_TonKhoBTP_v02/Database/Kho/TonKho/TonKhoCoDau.cs (C#).
 * Tồn nhóm (sản phẩm + Lot + quy cách):
 *   R = SUM(TTCuonDay.SoCuon có dấu) − SUM(LichSuLayCuon.SoLuong) − COUNT(DISTINCT TonCuonLe chuyển từ CUON_CHAN).
 * Không lọc SoCuon > 0, không kẹp 0 từng nguồn. Nhóm mâu thuẫn chuyển lẻ không công bố số tồn.
 * Lớp chỉ đọc, chạy trên PDO của giao dịch đang mở; không tự mở giao dịch.
 */
final class TonKhoCoDau
{
    // Mã Bin đã cắt khoảng trắng (space, tab, CR, LF) ở hai đầu; NULL coi là chuỗi rỗng.
    private const MA_BIN_DA_CAT_SQL = "trim(COALESCE(tp.MaBin,''),' '||char(9)||char(10)||char(13))";
    // Đoạn trước dấu '/' đầu tiên.
    private const TIEN_TO_LOT_SQL = "substr(".self::MA_BIN_DA_CAT_SQL.",1,instr(".self::MA_BIN_DA_CAT_SQL.",'/')-1)";
    // Đoạn sau dấu '-' cuối cùng của tiền tố (SQLite không có tìm ngược: rtrim bỏ mọi ký tự khác '-' ở đuôi).
    private const DUOI_SAU_GACH_SQL = "substr(".self::TIEN_TO_LOT_SQL.",length(rtrim(".self::TIEN_TO_LOT_SQL
        .",replace(".self::TIEN_TO_LOT_SQL.",'-','')))+1)";

    /** Khóa Lot trên cột tp.MaBin; cùng kết quả với layKhoaLot(). */
    public const KHOA_LOT_SQL = "(CASE WHEN instr(".self::MA_BIN_DA_CAT_SQL.",'/')>1 AND instr(".self::TIEN_TO_LOT_SQL
        .",'-')>0 AND ".self::DUOI_SAU_GACH_SQL."<>'' THEN ".self::DUOI_SAU_GACH_SQL." ELSE ".self::MA_BIN_DA_CAT_SQL." END)";

    /** Khóa Lot tính bằng PHP, cùng quy tắc với KHOA_LOT_SQL (null → chuỗi rỗng). Chỉ cắt space, tab, LF, CR. */
    public static function layKhoaLot(?string $maBin): string
    {
        $ma = trim($maBin ?? '', " \t\n\r");
        $dauCheo = strpos($ma, '/');
        if ($dauCheo !== false && $dauCheo > 0) {
            $tienTo = substr($ma, 0, $dauCheo);
            $dauGach = strrpos($tienTo, '-');
            if ($dauGach !== false && $dauGach < strlen($tienTo) - 1) return substr($tienTo, $dauGach + 1);
        }
        return $ma;
    }
    /**
     * Từng nguồn chẵn: phần SELECT bên trong NhomTonChanSql của C# (TonKhoCoDau.cs dòng 105–131), giữ nguyên nối và điều kiện,
     * thêm cột định danh nguồn và thứ tự FIFO mà B3 đang dùng. Tham số :SanPhamId (NULL = mọi sản phẩm).
     */
    public const NGUON_TON_CHAN_SQL = "
    SELECT tp.DanhSachSP_ID AS SanPhamId,
           ".self::KHOA_LOT_SQL." AS Lot,
           COALESCE(cd.ChieuDai_1cuon,0) AS ChieuDai,
           COALESCE(cd.SoCuon,0) AS SoCuon,
           COALESCE(ls.SoLuong,0) AS DaLay,
           CASE WHEN cd.SoCuon>0 THEN COALESCE(re.SoReel,0) ELSE 0 END AS SoReel,
           CASE WHEN cd.SoCuon>0 THEN COALESCE(re.DaChuyenLe,0) ELSE 0 END AS DaChuyenLe,
           CASE WHEN COALESCE(cd.SoCuon,0)<0 AND nk.LoaiNhapKho<>'KIEM_KE' THEN 1 ELSE 0 END AS ThuongAm,
           cd.id AS TTCuonDay_ID, tp.id AS TTThanhPham_ID, tp.MaBin AS MaBin,
           COALESCE(NULLIF(nk.NgayNhapKho,''),NULLIF(nk.DateInsert,''),NULLIF(cd.Ngay,''),NULLIF(cd.DateInsert,''),'9999-12-31') AS ThuTuFifo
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
    ORDER BY ThuTuFifo, cd.id";

    /**
     * Đọc từng nguồn chẵn, xếp FIFO (ngày nhập rồi TTCuonDay_ID).
     * Mỗi phần tử: TTCuonDay_ID, TTThanhPham_ID, MaBin, SanPhamId, Lot, ChieuDai, SoCuon, DaLay, SoReel, DaChuyenLe,
     * ThuongAm (bool), ThuTuFifo, ConLai = SoCuon − DaLay − DaChuyenLe (có thể âm).
     */
    public static function docNguonTonChan(\PDO $db, ?int $sanPhamId): array
    {
        $q = $db->prepare(self::NGUON_TON_CHAN_SQL);
        $q->bindValue(':SanPhamId', $sanPhamId, $sanPhamId === null ? \PDO::PARAM_NULL : \PDO::PARAM_INT);
        $q->execute();
        $ketQua = [];
        foreach ($q->fetchAll(\PDO::FETCH_ASSOC) as $r) {
            $n = [
                'TTCuonDay_ID' => (int)$r['TTCuonDay_ID'], 'TTThanhPham_ID' => (int)$r['TTThanhPham_ID'], 'MaBin' => $r['MaBin'],
                'SanPhamId' => (int)$r['SanPhamId'], 'Lot' => (string)($r['Lot'] ?? ''), 'ChieuDai' => (int)$r['ChieuDai'],
                'SoCuon' => (int)$r['SoCuon'], 'DaLay' => (int)$r['DaLay'], 'SoReel' => (int)$r['SoReel'], 'DaChuyenLe' => (int)$r['DaChuyenLe'],
                'ThuongAm' => (int)$r['ThuongAm'] !== 0, 'ThuTuFifo' => (string)$r['ThuTuFifo'],
            ];
            $n['ConLai'] = $n['SoCuon'] - $n['DaLay'] - $n['DaChuyenLe'];
            $ketQua[] = $n;
        }
        return $ketQua;
    }

    /**
     * Tồn chẵn theo nhóm sản phẩm + Lot + quy cách, xếp SanPhamId, ChieuDai, Lot như C#.
     * Mỗi phần tử: SanPhamId, Lot, ChieuDai, Nhap, DaLay, DaChuyenLe, SoReelLienKet, CoNguonThuongAm,
     * MauThuan (SoReelLienKet ≠ DaChuyenLe), Ton (null khi mâu thuẫn, ngược lại Nhap − DaLay − DaChuyenLe).
     */
    public static function docNhomTonChan(\PDO $db, ?int $sanPhamId): array
    {
        return self::gomNhom(self::docNguonTonChan($db, $sanPhamId));
    }

    /** Gom danh sách nguồn (docNguonTonChan) thành nhóm. */
    public static function gomNhom(array $nguon): array
    {
        $nhom = [];
        foreach ($nguon as $n) {
            $khoa = $n['SanPhamId']."\0".$n['Lot']."\0".$n['ChieuDai'];
            $nhom[$khoa] ??= ['SanPhamId' => $n['SanPhamId'], 'Lot' => $n['Lot'], 'ChieuDai' => $n['ChieuDai'],
                'Nhap' => 0, 'DaLay' => 0, 'DaChuyenLe' => 0, 'SoReelLienKet' => 0, 'CoNguonThuongAm' => false];
            $g = &$nhom[$khoa];
            $g['Nhap'] += $n['SoCuon']; $g['DaLay'] += $n['DaLay']; $g['DaChuyenLe'] += $n['DaChuyenLe'];
            $g['SoReelLienKet'] += $n['SoReel']; $g['CoNguonThuongAm'] = $g['CoNguonThuongAm'] || $n['ThuongAm'];
            unset($g);
        }
        $ketQua = array_values($nhom);
        usort($ketQua, fn($a, $b) => [$a['SanPhamId'], $a['ChieuDai']] <=> [$b['SanPhamId'], $b['ChieuDai']] ?: strcmp($a['Lot'], $b['Lot']));
        foreach ($ketQua as &$g) {
            $g['MauThuan'] = $g['SoReelLienKet'] !== $g['DaChuyenLe'];
            $g['Ton'] = $g['MauThuan'] ? null : $g['Nhap'] - $g['DaLay'] - $g['DaChuyenLe'];
        }
        unset($g);
        return $ketQua;
    }

    /** Pool theo sản phẩm + quy cách, khóa "SanPhamId|ChieuDai": tổng có dấu của các nhóm Lot. */
    public static function tinhPoolTheoQuyCach(array $nhom): array
    {
        $ketQua = [];
        foreach ($nhom as $n) {
            $khoa = $n['SanPhamId'].'|'.$n['ChieuDai'];
            $ketQua[$khoa] ??= self::poolRong($n['SanPhamId'], $n['ChieuDai']);
            self::congNhom($ketQua[$khoa], $n);
        }
        return $ketQua;
    }

    /** Pool theo sản phẩm (mọi quy cách), khóa SanPhamId; ChieuDai = null. */
    public static function tinhPoolTheoSanPham(array $nhom): array
    {
        $ketQua = [];
        foreach ($nhom as $n) {
            $ketQua[$n['SanPhamId']] ??= self::poolRong($n['SanPhamId'], null);
            self::congNhom($ketQua[$n['SanPhamId']], $n);
        }
        return $ketQua;
    }

    /** Pool chưa có nhóm nào: ThucTe 0, không cảnh báo. */
    public static function poolRong(int $sanPhamId, ?int $chieuDai): array
    {
        return ['SanPhamId' => $sanPhamId, 'ChieuDai' => $chieuDai, 'ThucTe' => 0, 'CoMauThuan' => false, 'CoNhomAm' => false, 'CanhBao' => []];
    }

    // Chép CongNhom (C# dòng 200–224), chữ cảnh báo giữ nguyên.
    private static function congNhom(array &$pool, array $n): void
    {
        $tenNhom = sprintf('Lot %s quy cách %d m', $n['Lot'], $n['ChieuDai']);
        if ($n['Ton'] === null) {
            $pool['CoMauThuan'] = true;
            $pool['CanhBao'][] = sprintf('%s: mâu thuẫn chuyển lẻ (%d reel liên kết nguồn chẵn nhưng %d reel có lịch sử cắt từ cuộn chẵn), không công bố số tồn.',
                $tenNhom, $n['SoReelLienKet'], $n['DaChuyenLe']);
        } else {
            $pool['ThucTe'] += $n['Ton'];
            if ($n['Ton'] < 0) {
                $pool['CoNhomAm'] = true;
                $pool['CanhBao'][] = sprintf('%s: tồn thô âm (%d cuộn).', $tenNhom, $n['Ton']);
            }
        }
        if ($n['CoNguonThuongAm']) $pool['CanhBao'][] = $tenNhom.': có nguồn nhập thường số cuộn âm (không phải phiếu kiểm kê).';
    }

    /**
     * Khả dụng = max(0, thực tế − đặt trước). Thiếu = max(0, đặt trước − max(0, thực tế)).
     * Pool mâu thuẫn không công bố số tồn: khả dụng 0, thiếu = đặt trước.
     */
    public static function tinhKhaDung(int $thucTe, int $datTruoc, bool $coMauThuan = false): array
    {
        $khaDung = max(0, $thucTe - $datTruoc);
        $thieu = max(0, $datTruoc - max(0, $thucTe));
        if ($coMauThuan) return ['ThucTe' => $thucTe, 'DatTruoc' => $datTruoc, 'KhaDung' => 0, 'Thieu' => max(0, $datTruoc)];
        return ['ThucTe' => $thucTe, 'DatTruoc' => $datTruoc, 'KhaDung' => $khaDung, 'Thieu' => $thieu];
    }

    // Kết quả kiểm kê hiệu lực của kiện chờ xuất: chép nguyên văn C# dòng 243–266 (DieuKienHieuLucSql, LaThieuHieuLucSql,
    // GiaTriHieuLucLayCuonSql, GiaTriHieuLucCatSql), chỉ đổi CRLF thành LF. Biểu thức tương quan với bí danh ls (LichSuLayCuon
    // hoặc LichSuCat) và cd (TTCuonDay của kiện lấy nguyên). NULL = không có kết quả hiệu lực.
    private const DIEU_KIEN_HIEU_LUC_SQL = "kk.TrangThai IN ('DA_DUYET','DA_DUYET_CO_LOI')
                 AND h.TrangThaiApDung IN ('DA_AP_DUNG','LOI_TON_0')
               ORDER BY kk.ThoiGianDuyet DESC, kk.id DESC, h.id DESC LIMIT 1";
    private const LA_THIEU_HIEU_LUC_SQL = "hl.TrangThaiApDung='LOI_TON_0' OR hl.TrangThaiKiemDem='MAC_DINH_0'";

    public const GIA_TRI_HIEU_LUC_LAY_CUON_SQL = "(SELECT CASE WHEN ".self::LA_THIEU_HIEU_LUC_SQL."
            THEN 0 ELSE hl.SoLuongThucTe*COALESCE(cd.ChieuDai_1cuon,0) END
            FROM KiemKeKhoChiTiet hl
            WHERE hl.id=(SELECT h.id FROM KiemKeKhoChiTiet h JOIN KiemKeKho kk ON kk.id=h.KiemKeKho_ID
               WHERE h.LoaiDoiTuong='CHO_XUAT_CHAN' AND h.LichSuLayCuon_ID=ls.id
                 AND ".self::DIEU_KIEN_HIEU_LUC_SQL."))";

    public const GIA_TRI_HIEU_LUC_CAT_SQL = "(SELECT CASE WHEN ".self::LA_THIEU_HIEU_LUC_SQL."
            THEN 0 ELSE hl.ChieuDaiThucTe END
            FROM KiemKeKhoChiTiet hl
            WHERE hl.id=(SELECT h.id FROM KiemKeKhoChiTiet h JOIN KiemKeKho kk ON kk.id=h.KiemKeKho_ID
               WHERE h.LoaiDoiTuong='CHO_XUAT_LE' AND h.LichSuCat_ID=ls.id
                 AND ".self::DIEU_KIEN_HIEU_LUC_SQL."))";

    /**
     * Kiện chờ xuất có kết quả kiểm kê hiệu lực bằng 0 (KetQuaKiemKeHieuLuc.LaThieu của C#).
     * $loai: 'chan' (LichSuLayCuon) hoặc 'le' (LichSuCat). Không có kết quả hiệu lực → false.
     */
    public static function laThieuSauKiemKe(\PDO $db, string $loai, int $lichSuId): bool
    {
        $sql = match ($loai) {
            'chan' => 'SELECT '.self::GIA_TRI_HIEU_LUC_LAY_CUON_SQL.' FROM LichSuLayCuon ls LEFT JOIN TTCuonDay cd ON cd.id=ls.TTCuonDay_ID WHERE ls.id=?',
            'le' => 'SELECT '.self::GIA_TRI_HIEU_LUC_CAT_SQL.' FROM LichSuCat ls WHERE ls.id=?',
            default => throw new \InvalidArgumentException('Loại lịch sử không hợp lệ: '.$loai),
        };
        $q = $db->prepare($sql);
        $q->execute([$lichSuId]);
        $giaTri = $q->fetchColumn();
        return $giaTri !== false && $giaTri !== null && (float) $giaTri == 0.0;
    }
}
