<?php
namespace App\Services\KiemKe;

use App\Repositories\B3\InventoryRepository;
use App\Repositories\KiemKe\KiemKeRepository;
use App\Services\B3\QrResolver;
use App\Services\B4\ExportQrCodec;
use App\Services\TonKho\TonKhoCoDau;
use App\Support\B3\B3Exception;
use App\Support\B3\B3Transaction;
use Illuminate\Support\Facades\DB;

/**
 * Android ghi số thực tế vào KiemKeKhoChiTiet của đợt C# đang mở (spec mục 7.5, handoff 21/12 mục 7).
 * Mỗi lần ghi: một giao dịch BEGIN IMMEDIATE, kiểm lại quyền, cờ, đợt và QR bên trong giao dịch.
 */
final class KiemKeService
{
    private const SO_LON_NHAT = 2147483647;
    private const JSON = JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_THROW_ON_ERROR;

    public function __construct(private KiemKeRepository $repo, private B3Transaction $tx,
        private QrResolver $qr, private InventoryRepository $inventory, private ExportQrCodec $codec) {}

    private static function loi(string $ma, string $noiDung, int $http = 409): never { throw B3Exception::make($ma, $noiDung, $http); }

    // ── Quyền, cờ, đợt ──

    private function nguoi(int $userId): string
    {
        return $this->repo->nguoiKiemKe($userId) ?? self::loi('KIEM_KE_FORBIDDEN', 'Không có quyền kiểm kê.', 403);
    }

    /** Chạy $viec trong một giao dịch ghi sau khi kiểm lại quyền, cờ và đợt (KK-02). */
    private function ghi(int $userId, int $dotId, callable $viec): array
    {
        DB::connection()->getPdo()->exec('PRAGMA foreign_keys = ON');
        return $this->tx->run(function () use ($userId, $dotId, $viec) {
            $ten = $this->nguoi($userId);
            $dot = $this->repo->coBat() ? $this->repo->dotDangKiem() : null;
            if (!$dot || (int) $dot['id'] !== $dotId)
                self::loi('KIEM_KE_DOT_DONG', 'Đợt kiểm kê đã được duyệt hoặc đã đóng. Lần quét vừa rồi không được lưu.');
            return $viec(['id' => $userId, 'ten' => $ten, 'dot' => $dotId, 'gio' => $this->repo->bayGio()]);
        });
    }

    /** Mọi người đăng nhập xem được (Android ẩn ba ô nghiệp vụ khi cờ bật); số của tôi chỉ khi có quyền kiểm kê. */
    public function trangThai(int $userId): array
    {
        $coQuyen = $this->repo->nguoiKiemKe($userId) !== null;
        $dot = $this->repo->coBat() ? $this->repo->dotDangKiem() : null;
        $soDong = 0; $soLan = 0;
        if ($dot && $coQuyen) foreach ($this->repo->dongCuaDot((int) $dot['id']) as $r) {
            $n = $this->cuaToi($r, $userId);
            if ($n) { $soDong++; $soLan += $n; }
        }
        return ['co_kiem_ke' => $dot !== null, 'co_quyen' => $coQuyen,
            'dot' => $dot ? ['id' => (int) $dot['id'], 'ma_dot' => $dot['MaDot'], 'bat_dau' => $dot['ThoiGianBatDau']] : null,
            'cua_toi' => $coQuyen ? ['so_dong' => $soDong, 'so_lan' => $soLan] : null];
    }

    // ── Đọc JSON của dòng ──

    private static function hong(): never
    { self::loi('KIEM_KE_DU_LIEU_HONG', 'Dữ liệu một dòng kiểm kê của đợt không đúng định dạng. Cần kiểm tra trên máy tính.'); }

    /** QrDaQuetJson: mảng phần tử {Qr, NguoiKiemKe_ID, NguoiKiemKe, ThoiGian} (KK-03). */
    private static function tem(array $r): array
    {
        try { $a = json_decode((string) $r['QrDaQuetJson'], true, 16, JSON_THROW_ON_ERROR); } catch (\JsonException) { self::hong(); }
        if (!is_array($a) || !array_is_list($a)) self::hong();
        foreach ($a as $e) if (!is_array($e) || !is_string($e['Qr'] ?? null)) self::hong();
        return $a;
    }

    /** GhiChu của nhóm chẵn nhập số lượng: mảng lần nhập {MaLan, SoLuong, NguoiKiemKe_ID, NguoiKiemKe, ThoiGian, Qr (tem đại diện, từ đợt 6)}. */
    private static function lanNhap(array $r): array
    {
        if ($r['GhiChu'] === null || $r['GhiChu'] === '') return [];
        try { $a = json_decode((string) $r['GhiChu'], true, 16, JSON_THROW_ON_ERROR); } catch (\JsonException) { self::hong(); }
        if (!is_array($a) || !array_is_list($a)) self::hong();
        foreach ($a as $e) if (!is_array($e) || !is_string($e['MaLan'] ?? null) || !is_int($e['SoLuong'] ?? null)) self::hong();
        return $a;
    }

    private static function cuaMinh(array $e, int $userId): bool { return (int) ($e['NguoiKiemKe_ID'] ?? 0) === $userId; }

    /** Số tem + số lần nhập của tôi trong dòng (0 = dòng không có dữ liệu của tôi). */
    private function cuaToi(array $r, int $userId): int
    {
        $n = 0;
        foreach ([...self::tem($r), ...self::lanNhap($r)] as $e) if (self::cuaMinh($e, $userId)) $n++;
        return $n;
    }

    private static function phanTu(string $qr, array $c): array
    { return ['Qr' => $qr, 'NguoiKiemKe_ID' => $c['id'], 'NguoiKiemKe' => $c['ten'], 'ThoiGian' => $c['gio']]; }

    /** Người và giờ của phần tử/lần nhập mới nhất còn lại (ThoiGian ISO-8601 UTC so được theo chuỗi). */
    private static function nguoiGanNhat(array $tem, array $lan): array
    {
        $moi = null;
        foreach ([...$tem, ...$lan] as $e) if ($moi === null || strcmp((string) ($e['ThoiGian'] ?? ''), (string) ($moi['ThoiGian'] ?? '')) >= 0) $moi = $e;
        return ['NguoiKiemKe_ID' => $moi['NguoiKiemKe_ID'] ?? null, 'NguoiKiemKe' => $moi['NguoiKiemKe'] ?? null, 'ThoiGianKiemKe' => $moi['ThoiGian'] ?? null];
    }

    // ── Phân giải QR (handoff 7.4, spec 7.5) ──

    private static function khongThay(string $qr): array
    { return ['loai' => 'KHONG_TIM_THAY', 'khoa' => 'QR:' . $qr, 'cot' => [], 'san_pham' => null, 'he_thong' => null, 'da_xuat' => false]; }

    private function sanPham(?int $id): ?array
    {
        if ($id === null) return null;
        $r = $this->repo->rows('SELECT id, Ma, Ten FROM DanhSachMaSP WHERE id=?', [$id])[0] ?? null;
        return $r ? ['id' => (int) $r['id'], 'ma' => (string) $r['Ma'], 'ten' => (string) $r['Ten']] : null;
    }

    private function phanGiai(string $qr, bool $tungTem): array
    {
        // 1. Đoạn chờ xuất lẻ: tem xuat;v1;le phải khớp 6 trường với lịch sử cắt.
        if (strcasecmp(trim(explode(';', $qr)[0]), 'xuat') === 0) {
            try { $p = $this->codec->parse($qr); } catch (B3Exception) { return self::khongThay($qr); }
            $r = $this->repo->rows('SELECT ls.id, ls.ChieuDaiCat, ls.SoDauCat, ls.SoCuoiCat, ls.FlgXuatKho, ls.NguoiXacNhanXuat, ls.ThoiGianXuatKho, ls.TonCuonLe_ID, sp.id sp_id, sp.Ma, k.MaKeHoach,
                    ' . TonKhoCoDau::GIA_TRI_HIEU_LUC_CAT_SQL . ' hieu_luc
                FROM LichSuCat ls LEFT JOIN TonCuonLe cl ON cl.id=ls.TonCuonLe_ID LEFT JOIN TTThanhPham tp ON tp.id=cl.TTThanhPham_ID
                LEFT JOIN DanhSachMaSP sp ON sp.id=tp.DanhSachSP_ID LEFT JOIN KeHoachCatChiTiet d ON d.id=ls.KeHoachCatChiTiet_ID
                LEFT JOIN KeHoachCatNhom n ON n.id=d.KeHoachCatNhom_ID LEFT JOIN KeHoachHang h ON h.id=n.KeHoachHang_ID LEFT JOIN KeHoach k ON k.id=h.KeHoach_ID
                WHERE ls.id=?', [$p['history_id']])[0] ?? null;
            if (!$r) return self::khongThay($qr);
            if ([$p['product_code'], $p['length_m'], $p['start_marker'], $p['end_marker'], $p['source_id'], $p['plan_code']]
                !== [$r['Ma'], (int) $r['ChieuDaiCat'], (int) $r['SoDauCat'], (int) $r['SoCuoiCat'], (int) $r['TonCuonLe_ID'], $r['MaKeHoach']])
                self::loi('KIEM_KE_TEM_LECH', 'Thông tin trên tem không khớp lịch sử cắt. Kiểm tra và thay tem.');
            return ['loai' => 'CHO_XUAT_LE', 'khoa' => 'CXL:' . $r['id'], 'cot' => ['LichSuCat_ID' => (int) $r['id']],
                'san_pham' => $this->sanPham($r['sp_id'] === null ? null : (int) $r['sp_id']), 'da_xuat' => (int) $r['FlgXuatKho'] === 1,
                'ke_hoach' => $r['MaKeHoach'], 'xuat_boi' => $r['NguoiXacNhanXuat'], 'xuat_luc' => $r['ThoiGianXuatKho'],
                'he_thong' => ['so_dau' => (int) $r['SoDauCat'], 'so_cuoi' => (int) $r['SoCuoiCat'],
                    'chieu_dai' => $r['hieu_luc'] === null ? (int) $r['ChieuDaiCat'] : (int) $r['hieu_luc']]];
        }
        // 2. Cuộn lẻ: MaCuon chính xác theo quy tắc tra mã của B3, mọi trạng thái (kể cả HET).
        try { $maCuon = $this->qr->partialLookupKey($qr); } catch (B3Exception) { return self::khongThay($qr); }
        if ($cl = $this->inventory->partialByExactCode($maCuon))
            return ['loai' => 'CUON_LE', 'khoa' => 'LE:' . $cl['id'], 'cot' => ['TonCuonLe_ID' => (int) $cl['id']],
                'san_pham' => $this->sanPham((int) $cl['product_id']), 'da_xuat' => false, 'ma_cuon' => $cl['MaCuon'],
                'he_thong' => ['so_dau' => (int) $cl['SoDau'], 'so_cuoi' => (int) $cl['SoCuoi'], 'chieu_dai' => abs((int) $cl['SoCuoi'] - (int) $cl['SoDau'])]];
        // 3. Kiện lấy nguyên đã ghi trong B3QrSuDung.
        $su = $this->repo->rows('SELECT TrangThai, LichSuLayCuon_ID FROM B3QrSuDung WHERE RawQr=? COLLATE BINARY', [$qr])[0] ?? null;
        if (($su['TrangThai'] ?? null) === 'DA_CHUYEN_LE')
            self::loi('KIEM_KE_CHUYEN_LE_THIEU_LIEN_KET', 'Cuộn này đã chuyển lẻ nhưng không tìm thấy cuộn lẻ tương ứng. Cần kiểm tra trên máy tính.');
        if (($su['TrangThai'] ?? null) === 'DA_LAY_NGUYEN') {
            $r = $this->repo->rows('SELECT ls.id, ls.SoLuong, ls.FlgXuatKho, ls.NguoiXacNhanXuat, ls.ThoiGianXuatKho, k.MaKeHoach, cd.ChieuDai_1cuon, tp.DanhSachSP_ID, ' . TonKhoCoDau::GIA_TRI_HIEU_LUC_LAY_CUON_SQL . ' hieu_luc
                FROM LichSuLayCuon ls LEFT JOIN KeHoachHang h ON h.id=ls.KeHoachHang_ID LEFT JOIN KeHoach k ON k.id=h.KeHoach_ID LEFT JOIN TTCuonDay cd ON cd.id=ls.TTCuonDay_ID LEFT JOIN TTNhapKhoTP nk ON nk.id=cd.ThongTinNhapKho_ID
                LEFT JOIN TTThanhPham tp ON tp.id=nk.TTThanhPham_ID WHERE ls.id=?', [(int) $su['LichSuLayCuon_ID']])[0] ?? null;
            if (!$r) return self::khongThay($qr);
            // Như C#: hiệu lực (mét) đổi về kiện theo quy cách; không có hiệu lực thì số kiện của lịch sử.
            $qc = (int) ($r['ChieuDai_1cuon'] ?? 0);
            $kien = $r['hieu_luc'] === null ? (int) $r['SoLuong'] : ($qc > 0 ? intdiv((int) $r['hieu_luc'], $qc) : 0);
            return ['loai' => 'CHO_XUAT_CHAN', 'khoa' => 'CXC:' . $r['id'], 'cot' => ['LichSuLayCuon_ID' => (int) $r['id']],
                'san_pham' => $this->sanPham($r['DanhSachSP_ID'] === null ? null : (int) $r['DanhSachSP_ID']), 'quy_cach' => $qc,
                'da_xuat' => (int) $r['FlgXuatKho'] === 1, 'ke_hoach' => $r['MaKeHoach'], 'xuat_boi' => $r['NguoiXacNhanXuat'], 'xuat_luc' => $r['ThoiGianXuatKho'],
                'he_thong' => ['so_luong' => $kien]];
        }
        // 4–5. Nhóm cuộn chẵn: tem cuontp (mã = khóa Lot, đúng quy cách) hoặc mã Bin thuần.
        if (str_contains($qr, ';')) {
            try { $p = $this->qr->parse($qr); } catch (B3Exception) { return self::khongThay($qr); }
            $khop = array_values(array_filter($this->inventory->fullMaBinsByCode($p['ma_bin']), fn($x) => (int) $x['standard_length'] === $p['chieu_dai_1cuon']));
            $nhom = array_values(array_unique(array_map(fn($x) => $x['product_id'] . "\0" . $x['lot'], $khop)));
            $temRieng = trim(explode(';', $qr)[3] ?? '') !== '';
        } else {
            $khop = $this->repo->rows('SELECT DISTINCT tp.DanhSachSP_ID product_id, ' . TonKhoCoDau::KHOA_LOT_SQL . ' lot, cd.ChieuDai_1cuon standard_length
                FROM TTThanhPham tp JOIN TTNhapKhoTP nk ON nk.TTThanhPham_ID=tp.id JOIN TTCuonDay cd ON cd.ThongTinNhapKho_ID=nk.id
                WHERE tp.MaBin=? AND tp.NhapKho=1 AND tp.Temp=0 AND cd.SoDau IS NULL AND cd.SoCuoi IS NULL', [$qr]);
            $nhom = array_values(array_unique(array_map(fn($x) => $x['product_id'] . "\0" . $x['lot'] . "\0" . $x['standard_length'], $khop)));
            $temRieng = false;
        }
        if (!$khop) return self::khongThay($qr);
        if (count($nhom) !== 1) self::loi('KIEM_KE_MA_NHIEU_NHOM', 'Mã này khớp nhiều sản phẩm hoặc nhiều nhóm cuộn chẵn. Cần kiểm tra trên máy tính.');
        if ($tungTem && !$temRieng)
            self::loi('KIEM_KE_MA_KHONG_RIENG', 'Mã này không phân biệt từng cuộn. Bỏ tích "Quét từng tem" để nhập số lượng, hoặc quét tem riêng của cuộn.', 422);
        $sp = (int) $khop[0]['product_id']; $lot = (string) $khop[0]['lot']; $qc = (int) $khop[0]['standard_length'];
        // TTThanhPham nhỏ nhất của nhóm và MaBin của nó, như NhomChanTpSql của C#.
        $tp = $this->repo->rows('SELECT t.id, t.MaBin FROM TTThanhPham t WHERE t.id=(SELECT MIN(tp.id) FROM TTCuonDay cd
                JOIN TTNhapKhoTP nk ON nk.id=cd.ThongTinNhapKho_ID JOIN TTThanhPham tp ON tp.id=nk.TTThanhPham_ID
                WHERE tp.NhapKho=1 AND tp.Temp=0 AND cd.SoDau IS NULL AND cd.SoCuoi IS NULL
                  AND tp.DanhSachSP_ID=? AND ' . TonKhoCoDau::KHOA_LOT_SQL . '=? AND COALESCE(cd.ChieuDai_1cuon,0)=CAST(? AS INTEGER))', [$sp, $lot, $qc])[0];
        $ton = null;
        foreach (TonKhoCoDau::docNhomTonChan(DB::connection()->getPdo(), $sp) as $g) if ($g['Lot'] === $lot && $g['ChieuDai'] === $qc) $ton = $g['Ton'];
        return ['loai' => 'CUON_CHAN', 'khoa' => sprintf('CHAN:%d:%s:%d', $sp, $lot, $qc), 'lot' => $lot, 'quy_cach' => $qc,
            'cot' => ['DanhSachSP_ID' => $sp, 'TTThanhPham_ID' => (int) $tp['id'], 'Lot' => $lot, 'MaBin' => $tp['MaBin'], 'QuyCach' => $qc],
            'san_pham' => $this->sanPham($sp), 'da_xuat' => false, 'he_thong' => ['so_luong' => $ton]];
    }

    private static function doiTuong(array $d): array
    {
        return ['loai' => $d['loai'], 'khoa' => $d['khoa'], 'san_pham' => $d['san_pham'], 'lot' => $d['lot'] ?? null,
            'quy_cach' => $d['quy_cach'] ?? null, 'ma_cuon' => $d['ma_cuon'] ?? null, 'da_xuat' => $d['da_xuat'], 'ke_hoach' => $d['ke_hoach'] ?? null,
            'xuat_boi' => $d['xuat_boi'] ?? null, 'xuat_luc' => $d['xuat_luc'] ?? null, 'he_thong' => $d['he_thong']];
    }

    // ── Trình bày một dòng ──

    private function bayDong(array $r, int $userId): array
    {
        $tem = self::tem($r); $lan = self::lanNhap($r);
        $temToi = array_values(array_filter($tem, fn($e) => self::cuaMinh($e, $userId)));
        $lanToi = array_values(array_filter($lan, fn($e) => self::cuaMinh($e, $userId)));
        $ls = null;
        if ($r['LichSuLayCuon_ID'] !== null) $ls = $this->repo->rows('SELECT ls.FlgXuatKho, k.MaKeHoach, cd.ChieuDai_1cuon FROM LichSuLayCuon ls LEFT JOIN KeHoachHang h ON h.id=ls.KeHoachHang_ID
            LEFT JOIN KeHoach k ON k.id=h.KeHoach_ID LEFT JOIN TTCuonDay cd ON cd.id=ls.TTCuonDay_ID WHERE ls.id=?', [$r['LichSuLayCuon_ID']])[0] ?? null;
        if ($r['LichSuCat_ID'] !== null) $ls = $this->repo->rows('SELECT ls.FlgXuatKho, k.MaKeHoach FROM LichSuCat ls LEFT JOIN KeHoachCatChiTiet d ON d.id=ls.KeHoachCatChiTiet_ID
            LEFT JOIN KeHoachCatNhom n ON n.id=d.KeHoachCatNhom_ID LEFT JOIN KeHoachHang h ON h.id=n.KeHoachHang_ID LEFT JOIN KeHoach k ON k.id=h.KeHoach_ID WHERE ls.id=?', [$r['LichSuCat_ID']])[0] ?? null;
        $daXuat = (int) ($ls['FlgXuatKho'] ?? 0) === 1;
        $spId = $r['DanhSachSP_ID']; $maCuon = null;
        if ($r['TonCuonLe_ID'] !== null) {
            $cl = $this->repo->rows('SELECT cl.MaCuon, tp.DanhSachSP_ID FROM TonCuonLe cl LEFT JOIN TTThanhPham tp ON tp.id=cl.TTThanhPham_ID WHERE cl.id=?', [$r['TonCuonLe_ID']])[0] ?? null;
            $maCuon = $cl['MaCuon'] ?? null;
            $spId ??= $cl['DanhSachSP_ID'] ?? null;
        }
        $ganNhat = self::nguoiGanNhat($temToi, $lanToi);
        return ['id' => (int) $r['id'], 'loai' => $r['LoaiDoiTuong'], 'khoa' => $r['KhoaDoiTuong'],
            'san_pham' => $this->sanPham($spId === null ? null : (int) $spId), 'lot' => $r['Lot'], 'quy_cach' => $r['QuyCach'] ?? (isset($ls['ChieuDai_1cuon']) ? (int) $ls['ChieuDai_1cuon'] : null), 'ma_cuon' => $maCuon,
            'che_do' => $r['LoaiDoiTuong'] !== 'CUON_CHAN' ? null : ($lan ? 'SO_LUONG' : 'TUNG_TEM'),
            'so_luong_thuc_te' => $r['SoLuongThucTe'], 'so_dau' => $r['SoDauThucTe'], 'so_cuoi' => $r['SoCuoiThucTe'], 'chieu_dai' => $r['ChieuDaiThucTe'],
            'bat_thuong' => $r['LoaiDoiTuong'] === 'CHUA_DINH_DANH' || ($r['LoaiDoiTuong'] === 'CUON_LE' && $r['TonCuonLe_ID'] === null) || $daXuat,
            'da_xuat' => $daXuat, 'ke_hoach' => $ls['MaKeHoach'] ?? null, 'qr' => $tem[0]['Qr'] ?? null,
            'cua_toi' => ['so_tem' => count($temToi), 'so_luong' => array_sum(array_column($lanToi, 'SoLuong')), 'so_lan_nhap' => count($lanToi), 'thoi_gian' => $ganNhat['ThoiGianKiemKe']]];
    }

    private static function nguoiKhac(string $ten, ?string $gio): array
    { return ['ket_qua' => 'NGUOI_KHAC_DA_QUET', 'muc' => 'canh', 'thong_bao' => 'Cuộn này đã được ' . $ten . ' quét.', 'nguoi' => $ten, 'thoi_gian' => $gio]; }

    /** Dòng đã có QR này ở khóa khác (KK-04) thì không ghi thêm dòng thứ hai cho cùng tem. */
    private function kiemQr(array $c, string $qr, array $d): ?array
    {
        $dong = $this->repo->dongTheoQr($c['dot'], $qr);
        if (!$dong) return null;
        foreach (self::tem($dong) as $e) if ($e['Qr'] === $qr && !self::cuaMinh($e, $c['id'])) return ['khac' => (string) ($e['NguoiKiemKe'] ?? ''), 'gio' => $e['ThoiGian'] ?? null];
        if ($dong['KhoaDoiTuong'] !== $d['khoa'])
            self::loi('KIEM_KE_QR_O_DONG_KHAC', 'Tem này đã được ghi ở một dòng khác của đợt. Xoá dòng cũ rồi quét lại.');
        return ['dong' => $dong];
    }

    private function cotGhi(array $c, array $tem, array $lan, array $them): array
    {
        return $them + ['QrDaQuetJson' => json_encode($tem, self::JSON), 'GhiChu' => $lan ? json_encode($lan, self::JSON) : null,
            'TrangThaiKiemDem' => 'DA_KIEM'] + self::nguoiGanNhat($tem, $lan);
    }

    /** Thêm hoặc cập nhật dòng theo (đợt, khóa) — handoff 7.3. */
    private function luu(array $c, array $d, ?array $dong, array $cot): array
    {
        if ($dong) { $this->repo->suaDong((int) $dong['id'], $cot); $id = (int) $dong['id']; }
        else $id = $this->repo->themDong(['KiemKeKho_ID' => $c['dot'], 'LoaiDoiTuong' => $d['loai'], 'KhoaDoiTuong' => $d['khoa']] + $d['cot'] + $cot);
        return $this->bayDong($this->repo->dongTheoId($c['dot'], $id), $c['id']);
    }

    private static function saiCheDo(bool $dangTungTem): never
    {
        self::loi('KIEM_KE_SAI_CHE_DO', $dangTungTem
            ? 'Nhóm này đang được quét từng tem trong đợt. Tích "Quét từng tem" để tiếp tục.'
            : 'Nhóm này đang được nhập số lượng trong đợt. Bỏ tích "Quét từng tem" để tiếp tục.');
    }

    // ── Quét ──

    public function quet(int $userId, int $dotId, string $qr, bool $tungTem): array
    {
        return $this->ghi($userId, $dotId, function (array $c) use ($qr, $tungTem) {
            $d = $this->phanGiai($qr, $tungTem);
            $k = $this->kiemQr($c, $qr, $d);
            if (isset($k['khac'])) return self::nguoiKhac($k['khac'], $k['gio']);
            $dong = $this->repo->dongTheoKhoa($c['dot'], $d['khoa']);
            $tuDong = ($d['loai'] === 'CUON_CHAN' && $tungTem) || $d['loai'] === 'CHO_XUAT_CHAN' || ($d['loai'] === 'CHO_XUAT_LE' && $d['da_xuat']);
            if ($tuDong) {
                if ($k) return ['ket_qua' => 'DA_QUET', 'muc' => 'canh', 'thong_bao' => 'Bạn đã quét tem này, không tính thêm.', 'dong' => $this->bayDong($k['dong'], $c['id'])];
                $tem = $dong ? self::tem($dong) : []; $lan = $dong ? self::lanNhap($dong) : [];
                if ($d['loai'] !== 'CUON_CHAN' && $dong) {
                    // Cùng kiện/đoạn đã ghi bằng chuỗi QR khác.
                    if ((int) $dong['NguoiKiemKe_ID'] !== $c['id']) return self::nguoiKhac((string) $dong['NguoiKiemKe'], $dong['ThoiGianKiemKe']);
                    return ['ket_qua' => 'DA_QUET', 'muc' => 'canh', 'thong_bao' => 'Bạn đã quét kiện này, không tính thêm.', 'dong' => $this->bayDong($dong, $c['id'])];
                }
                if ($lan) self::saiCheDo(false);
                $tem[] = self::phanTu($qr, $c);
                $so = match (true) { $d['da_xuat'] => [], $d['loai'] === 'CUON_CHAN' => ['SoLuongThucTe' => count($tem)], default => ['SoLuongThucTe' => 1] };
                $ket = $this->luu($c, $d, $dong, $this->cotGhi($c, $tem, [], $so));
                return ($d['da_xuat']
                    ? ['ket_qua' => 'DA_GHI', 'muc' => 'canh', 'thong_bao' => 'Đã ghi dòng bất thường, không cộng vào tồn.', 'dong' => $ket]
                    : ['ket_qua' => 'DA_GHI', 'muc' => 'ok', 'thong_bao' => $d['loai'] === 'CUON_CHAN' ? 'Đã ghi. Nhóm có ' . count($tem) . ' cuộn.' : 'Đã ghi kiện chờ xuất.', 'dong' => $ket])
                    + ['doi_tuong' => self::doiTuong($d)];
            }
            // Cần nhập số ở màn 5, 6, 10 hoặc 12.
            if ($d['loai'] === 'CUON_CHAN') { if ($k || ($dong && self::tem($dong))) self::saiCheDo(true); }
            elseif ($dong && (int) $dong['NguoiKiemKe_ID'] !== $c['id']) return self::nguoiKhac((string) $dong['NguoiKiemKe'], $dong['ThoiGianKiemKe']);
            $man = match ($d['loai']) { 'CUON_CHAN' => 'CUON_CHAN_SO_LUONG', default => $d['loai'] };
            return ['ket_qua' => 'CAN_NHAP', 'muc' => 'ok', 'thong_bao' => '', 'man' => $man, 'doi_tuong' => self::doiTuong($d),
                'dong' => $dong ? $this->bayDong($dong, $c['id']) : null];
        });
    }

    // ── Các màn nhập (5, 6, 10, 12) ──

    private static function loaiDoi(): never
    { self::loi('KIEM_KE_LOAI_DOI', 'Mã quét không còn đúng loại cho màn này. Hãy quét lại.'); }

    private static function soSai(string $noiDung): never { self::loi('KIEM_KE_SO_SAI', $noiDung, 422); }

    /** Số đầu, số cuối, chiều dài của cuộn lẻ/đoạn: |cuối − đầu| = dài, đầu ≠ cuối (anh chốt 22/12: bằng nhau là nhập sai). */
    private static function kiemMoc(int $dau, int $cuoi, int $dai): void
    {
        if ($dau === $cuoi) self::soSai('Số đầu bằng số cuối là nhập sai.');
        if (abs($cuoi - $dau) !== $dai) self::soSai('Số đầu, số cuối và chiều dài không khớp nhau.');
    }

    /** Màn 10: cộng dồn một lần nhập; gửi lại cùng ma_lan trả kết quả cũ. */
    public function nhapSoLuong(int $userId, int $dotId, string $qr, int $soLuong, string $maLan): array
    {
        return $this->ghi($userId, $dotId, function (array $c) use ($qr, $soLuong, $maLan) {
            $d = $this->phanGiai($qr, false);
            if ($d['loai'] !== 'CUON_CHAN') self::loaiDoi();
            $dong = $this->repo->dongTheoKhoa($c['dot'], $d['khoa']);
            if ($this->kiemQr($c, $qr, $d) || ($dong && self::tem($dong))) self::saiCheDo(true);
            $lan = $dong ? self::lanNhap($dong) : [];
            foreach ($lan as $e) if ($e['MaLan'] === $maLan)
                return ['ket_qua' => 'DA_GHI', 'muc' => 'ok', 'thong_bao' => 'Lần nhập này đã được lưu trước đó.', 'dong' => $this->bayDong($dong, $c['id'])];
            $tong = array_sum(array_column($lan, 'SoLuong')) + $soLuong;
            if ($tong > self::SO_LON_NHAT) self::soSai('Tổng số lượng quá lớn.');
            $lan[] = ['MaLan' => $maLan, 'SoLuong' => $soLuong, 'NguoiKiemKe_ID' => $c['id'], 'NguoiKiemKe' => $c['ten'], 'ThoiGian' => $c['gio'], 'Qr' => $qr];
            $ket = $this->luu($c, $d, $dong, $this->cotGhi($c, [], $lan, ['SoLuongThucTe' => $tong]));
            return ['ket_qua' => 'DA_GHI', 'muc' => 'ok', 'thong_bao' => 'Đã lưu. Nhóm có ' . $tong . ' cuộn.', 'dong' => $ket];
        });
    }

    /** Dòng một QR (màn 5, 6, 12): người khác đã ghi thì không ghi đè; của mình thì ghi đè số và phần tử JSON. */
    private function luuMot(int $userId, int $dotId, string $qr, string $can, string $loaiDong, array $so): array
    {
        return $this->ghi($userId, $dotId, function (array $c) use ($qr, $can, $loaiDong, $so) {
            $d = $this->phanGiai($qr, false);
            if ($d['loai'] !== $can || $d['da_xuat']) self::loaiDoi();
            $k = $this->kiemQr($c, $qr, $d);
            if (isset($k['khac'])) return self::nguoiKhac($k['khac'], $k['gio']);
            $dong = $this->repo->dongTheoKhoa($c['dot'], $d['khoa']);
            if ($dong && (int) $dong['NguoiKiemKe_ID'] !== $c['id']) return self::nguoiKhac((string) $dong['NguoiKiemKe'], $dong['ThoiGianKiemKe']);
            // Dữ liệu dòng bị sửa tay sai dạng: báo lỗi, không ghi đè làm mất dữ liệu.
            if ($dong) { self::tem($dong); self::lanNhap($dong); }
            if (($so['DanhSachSP_ID'] ?? null) !== null && !$this->repo->rows('SELECT id FROM DanhSachMaSP WHERE id=?', [$so['DanhSachSP_ID']]))
                self::loi('KIEM_KE_SAN_PHAM_SAI', 'Không tìm thấy sản phẩm đã chọn.', 422);
            $d['loai'] = $loaiDong;
            $ket = $this->luu($c, $d, $dong, $this->cotGhi($c, [self::phanTu($qr, $c)], [], ['LoaiDoiTuong' => $loaiDong] + $so));
            return ['ket_qua' => 'DA_GHI', 'muc' => 'ok', 'thong_bao' => 'Đã lưu số thực tế.', 'dong' => $ket];
        });
    }

    public function luuCuonLe(int $userId, int $dotId, string $qr, int $dau, int $cuoi, int $dai): array
    {
        self::kiemMoc($dau, $cuoi, $dai);
        return $this->luuMot($userId, $dotId, $qr, 'CUON_LE', 'CUON_LE', ['SoDauThucTe' => $dau, 'SoCuoiThucTe' => $cuoi, 'ChieuDaiThucTe' => $dai]);
    }

    /** Màn 6: C# chỉ so ChieuDaiThucTe của chờ xuất lẻ; mốc lưu để màn 6 và màn 8 hiện lại đúng số đã nhập. */
    public function luuChoXuatLe(int $userId, int $dotId, string $qr, int $dau, int $cuoi, int $dai): array
    {
        self::kiemMoc($dau, $cuoi, $dai);
        return $this->luuMot($userId, $dotId, $qr, 'CHO_XUAT_LE', 'CHO_XUAT_LE', ['SoDauThucTe' => $dau, 'SoCuoiThucTe' => $cuoi, 'ChieuDaiThucTe' => $dai]);
    }

    public function luuCuonLeMoi(int $userId, int $dotId, string $qr, int $sanPham, int $dau, int $cuoi, int $dai): array
    {
        self::kiemMoc($dau, $cuoi, $dai);
        return $this->luuMot($userId, $dotId, $qr, 'KHONG_TIM_THAY', 'CUON_LE',
            ['DanhSachSP_ID' => $sanPham, 'SoDauThucTe' => $dau, 'SoCuoiThucTe' => $cuoi, 'ChieuDaiThucTe' => $dai]);
    }

    public function luuChuaDinhDanh(int $userId, int $dotId, string $qr): array
    {
        return $this->luuMot($userId, $dotId, $qr, 'KHONG_TIM_THAY', 'CHUA_DINH_DANH',
            ['DanhSachSP_ID' => null, 'SoDauThucTe' => null, 'SoCuoiThucTe' => null, 'ChieuDaiThucTe' => null]);
    }

    public function timSanPham(int $userId, string $q): array
    {
        $this->nguoi($userId);
        $mau = '%' . strtr($q, ['\\' => '\\\\', '%' => '\\%', '_' => '\\_']) . '%';
        return ['san_pham' => array_map(fn($r) => ['id' => (int) $r['id'], 'ma' => (string) $r['Ma'], 'ten' => (string) $r['Ten']],
            $this->repo->rows("SELECT id, Ma, Ten FROM DanhSachMaSP WHERE Ma LIKE ? ESCAPE '\\' OR Ten LIKE ? ESCAPE '\\' ORDER BY Ma LIMIT 20", [$mau, $mau]))];
    }

    // ── Màn 8, 9: dòng của tôi, Xoá KK ──

    private function dotDangMo(): ?int
    {
        $dot = $this->repo->coBat() ? $this->repo->dotDangKiem() : null;
        return $dot ? (int) $dot['id'] : null;
    }

    /** $loc: tat_ca | chan | le | cho_xuat | bat_thuong (màn 8). Chỉ dòng có tem hoặc lần nhập của tôi. */
    public function dongCuaToi(int $userId, string $loc): array
    {
        $this->nguoi($userId);
        $dot = $this->dotDangMo();
        $ds = [];
        if ($dot !== null) foreach ($this->repo->dongCuaDot($dot) as $r) {
            if (!$this->cuaToi($r, $userId)) continue;
            $d = $this->bayDong($r, $userId);
            $hop = match ($loc) {
                'chan' => $d['loai'] === 'CUON_CHAN', 'le' => $d['loai'] === 'CUON_LE',
                'cho_xuat' => in_array($d['loai'], ['CHO_XUAT_CHAN', 'CHO_XUAT_LE'], true), 'bat_thuong' => $d['bat_thuong'], default => true,
            };
            if ($hop) $ds[] = $d;
        }
        return ['dot_id' => $dot, 'dong' => $ds];
    }

    /** Vị trí lần nhập cuối cùng của tôi theo thứ tự ghi (mảng chỉ được nối thêm). */
    private static function lanCuoiCuaToi(array $lan, int $userId): ?int
    {
        $cuoi = null;
        foreach ($lan as $i => $e) if (self::cuaMinh($e, $userId)) $cuoi = $i;
        return $cuoi;
    }

    /** Màn 9: chỉ tem/lần nhập của tôi; chỉ lần nhập cuối của tôi xoá được. */
    public function chiTiet(int $userId, int $id): array
    {
        $this->nguoi($userId);
        $dot = $this->dotDangMo();
        $r = $dot === null ? null : $this->repo->dongTheoId($dot, $id);
        if (!$r) self::loi('KIEM_KE_KHONG_THAY_DONG', 'Không tìm thấy dòng kiểm kê trong đợt đang mở.', 404);
        $lan = self::lanNhap($r);
        $cuoi = self::lanCuoiCuaToi($lan, $userId);
        $tem = [];
        foreach (self::tem($r) as $e) if (self::cuaMinh($e, $userId)) $tem[] = ['qr' => $e['Qr'], 'thoi_gian' => $e['ThoiGian'] ?? null];
        $lanToi = [];
        foreach ($lan as $i => $e) if (self::cuaMinh($e, $userId))
            $lanToi[] = ['ma_lan' => $e['MaLan'], 'so_luong' => $e['SoLuong'], 'thoi_gian' => $e['ThoiGian'] ?? null, 'qr' => $e['Qr'] ?? null, 'xoa_duoc' => $i === $cuoi];
        return ['dong' => $this->bayDong($r, $userId), 'tem' => $tem, 'lan_nhap' => $lanToi];
    }

    /** Xoá một tem hoặc lần nhập cuối của tôi; không còn gì thì xoá dòng (C# lại coi là "không ai quét"). */
    public function xoa(int $userId, int $dotId, int $chiTietId, ?string $qr, ?string $maLan): array
    {
        return $this->ghi($userId, $dotId, function (array $c) use ($chiTietId, $qr, $maLan) {
            $r = $this->repo->dongTheoId($c['dot'], $chiTietId);
            $daXoa = ['ket_qua' => 'DA_XOA_TRUOC', 'muc' => 'ok', 'thong_bao' => 'Dữ liệu này đã được xoá trước đó.'];
            if (!$r) return $daXoa + ['dong' => null];
            $tem = self::tem($r); $lan = self::lanNhap($r);
            $ds = $qr !== null ? $tem : $lan;
            $vt = null;
            foreach ($ds as $i => $e) if ($qr !== null ? $e['Qr'] === $qr : $e['MaLan'] === $maLan) { $vt = $i; break; }
            if ($vt === null) return $daXoa + ['dong' => $this->bayDong($r, $c['id'])];
            if (!self::cuaMinh($ds[$vt], $c['id'])) self::loi('KIEM_KE_KHONG_PHAI_CUA_BAN', 'Chỉ xoá được dữ liệu do bạn quét.', 403);
            if ($maLan !== null && self::lanCuoiCuaToi($lan, $c['id']) !== $vt) self::loi('KIEM_KE_CHI_XOA_LAN_CUOI', 'Chỉ xoá được lần nhập gần nhất của bạn.');
            array_splice($ds, $vt, 1);
            if ($qr !== null) $tem = $ds; else $lan = $ds;
            if (!$tem && !$lan) {
                $this->repo->xoaDong((int) $r['id']);
                return ['ket_qua' => 'DA_XOA', 'muc' => 'ok', 'thong_bao' => 'Đã xoá. Cần quét lại.', 'dong' => null];
            }
            $so = $r['LoaiDoiTuong'] === 'CUON_CHAN' ? ['SoLuongThucTe' => $lan ? array_sum(array_column($lan, 'SoLuong')) : count($tem)] : [];
            $this->repo->suaDong((int) $r['id'], $this->cotGhi($c, $tem, $lan, $so));
            return ['ket_qua' => 'DA_XOA', 'muc' => 'ok', 'thong_bao' => 'Đã xoá. Cần quét lại.', 'dong' => $this->bayDong($this->repo->dongTheoId($c['dot'], (int) $r['id']), $c['id'])];
        });
    }
}
