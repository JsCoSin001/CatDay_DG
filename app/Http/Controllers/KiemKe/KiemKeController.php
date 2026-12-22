<?php
namespace App\Http\Controllers\KiemKe;

use App\Http\Controllers\Controller;
use App\Services\KiemKe\KiemKeService;
use App\Support\B3\B3Exception;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

/** API kiểm kê cho Android (spec mục 7.5). Kiểm khóa và kiểu của thân JSON; quy tắc nghiệp vụ ở KiemKeService. */
final class KiemKeController extends Controller
{
    public function __construct(private KiemKeService $service) {}

    private function nguoi(Request $r): int { return (int) $r->user()->getAuthIdentifier(); }
    private function tra(array $ketQua): JsonResponse { return response()->json(['success' => true] + $ketQua)->header('Cache-Control', 'no-store'); }
    private static function sai(): never { throw B3Exception::make('KIEM_KE_YEU_CAU_SAI', 'Yêu cầu kiểm kê không hợp lệ.', 422); }

    /** $kieu: tên khóa => id | qr | bool | so | uuid. Thiếu khóa, thừa khóa hoặc sai kiểu → 422. */
    private function than(Request $r, array $kieu): array
    {
        $a = $r->json()->all();
        if (array_diff(array_keys($a), array_keys($kieu)) || array_diff(array_keys($kieu), array_keys($a))) self::sai();
        foreach ($kieu as $k => $t) {
            $v = $a[$k];
            $dung = match ($t) {
                'id' => is_int($v) && $v > 0,
                'bool' => is_bool($v),
                'so' => is_int($v) && $v >= 0 && $v <= 2147483647,
                'uuid' => is_string($v) && preg_match('/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/D', $v),
                'qr' => is_string($v) && preg_match('//u', $v) && !preg_match('/[\x00-\x1f\x7f]/', $v) && trim($v) !== '' && mb_strlen($v) <= 2000,
            };
            if (!$dung) self::sai();
            if ($t === 'qr') $a[$k] = trim($v);
        }
        return $a;
    }

    public function trangThai(Request $r): JsonResponse { return $this->tra($this->service->trangThai($this->nguoi($r))); }

    public function quet(Request $r): JsonResponse
    {
        $a = $this->than($r, ['dot_id' => 'id', 'qr' => 'qr', 'quet_tung_tem' => 'bool']);
        return $this->tra($this->service->quet($this->nguoi($r), $a['dot_id'], $a['qr'], $a['quet_tung_tem']));
    }

    public function cuonChanSoLuong(Request $r): JsonResponse
    {
        $a = $this->than($r, ['dot_id' => 'id', 'qr' => 'qr', 'so_luong' => 'so', 'ma_lan' => 'uuid']);
        return $this->tra($this->service->nhapSoLuong($this->nguoi($r), $a['dot_id'], $a['qr'], $a['so_luong'], $a['ma_lan']));
    }

    private const MOC = ['dot_id' => 'id', 'qr' => 'qr', 'so_dau' => 'so', 'so_cuoi' => 'so', 'chieu_dai' => 'so'];

    public function cuonLe(Request $r): JsonResponse
    {
        $a = $this->than($r, self::MOC);
        return $this->tra($this->service->luuCuonLe($this->nguoi($r), $a['dot_id'], $a['qr'], $a['so_dau'], $a['so_cuoi'], $a['chieu_dai']));
    }

    public function choXuatLe(Request $r): JsonResponse
    {
        $a = $this->than($r, self::MOC);
        return $this->tra($this->service->luuChoXuatLe($this->nguoi($r), $a['dot_id'], $a['qr'], $a['so_dau'], $a['so_cuoi'], $a['chieu_dai']));
    }

    public function cuonLeMoi(Request $r): JsonResponse
    {
        $a = $this->than($r, self::MOC + ['san_pham_id' => 'id']);
        return $this->tra($this->service->luuCuonLeMoi($this->nguoi($r), $a['dot_id'], $a['qr'], $a['san_pham_id'], $a['so_dau'], $a['so_cuoi'], $a['chieu_dai']));
    }

    public function chuaDinhDanh(Request $r): JsonResponse
    {
        $a = $this->than($r, ['dot_id' => 'id', 'qr' => 'qr']);
        return $this->tra($this->service->luuChuaDinhDanh($this->nguoi($r), $a['dot_id'], $a['qr']));
    }

    public function sanPham(Request $r): JsonResponse
    {
        $q = $r->query('q');
        if (!is_string($q) || !preg_match('//u', $q) || trim($q) === '' || mb_strlen($q) > 100) self::sai();
        return $this->tra($this->service->timSanPham($this->nguoi($r), trim($q)));
    }

    public function dongCuaToi(Request $r): JsonResponse
    {
        $loc = $r->query('loc', 'tat_ca');
        if (!in_array($loc, ['tat_ca', 'chan', 'le', 'cho_xuat', 'bat_thuong'], true)) self::sai();
        return $this->tra($this->service->dongCuaToi($this->nguoi($r), $loc));
    }

    public function chiTiet(Request $r, string $id): JsonResponse
    {
        if (!preg_match('/^[1-9][0-9]{0,17}$/D', $id)) self::sai();
        return $this->tra($this->service->chiTiet($this->nguoi($r), (int) $id));
    }

    /** Xoá theo đúng một trong hai: qr (tem/dòng một QR) hoặc ma_lan (lần nhập số lượng). */
    public function xoa(Request $r): JsonResponse
    {
        $theo = array_key_exists('qr', $r->json()->all()) ? ['qr' => 'qr'] : ['ma_lan' => 'uuid'];
        $a = $this->than($r, ['dot_id' => 'id', 'chi_tiet_id' => 'id'] + $theo);
        return $this->tra($this->service->xoa($this->nguoi($r), $a['dot_id'], $a['chi_tiet_id'], $a['qr'] ?? null, $a['ma_lan'] ?? null));
    }
}
