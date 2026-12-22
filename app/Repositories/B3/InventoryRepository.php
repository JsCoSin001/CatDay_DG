<?php

namespace App\Repositories\B3;

use Illuminate\Support\Facades\DB;
use App\Support\B3\B3Exception;
use App\Services\TonKho\TonKhoCoDau;

class InventoryRepository
{
    public function partialByExactCode(string $maCuon): ?array
    {
        $row = DB::table('TonCuonLe as TCL')
            ->join('TTThanhPham as TP', 'TP.id', '=', 'TCL.TTThanhPham_ID')
            ->leftJoin('TTCuonDay as SRC_CD', 'SRC_CD.id', '=', 'TCL.TTCuonDay_ID')
            ->leftJoin('TTNhapKhoTP as SRC_NK', 'SRC_NK.id', '=', 'SRC_CD.ThongTinNhapKho_ID')
            ->leftJoin('TTThanhPham as SRC_TP', 'SRC_TP.id', '=', 'SRC_NK.TTThanhPham_ID')
            ->where('TCL.MaCuon', $maCuon)
            ->select(
                'TCL.*',
                'TP.DanhSachSP_ID as product_id', 'TP.MaBin as ma_bin', 'TP.NhapKho as nhap_kho', 'TP.Temp as temp',
                'SRC_CD.id as source_ttc_id', 'SRC_CD.SoDau as source_so_dau', 'SRC_CD.SoCuoi as source_so_cuoi',
                'SRC_NK.id as source_nhap_kho_id',
                'SRC_TP.id as source_tt_thanh_pham_id', 'SRC_TP.DanhSachSP_ID as source_product_id',
                'SRC_TP.NhapKho as source_nhap_kho', 'SRC_TP.Temp as source_temp'
            )
            ->first();
        return $row ? (array) $row : null;
    }

    public function fullByMaBin(string $maBin, ?int $length = null): ?array
    {
        $row = DB::table('TTThanhPham as TP')
            ->join('TTNhapKhoTP as NK', 'NK.TTThanhPham_ID', '=', 'TP.id')
            ->join('TTCuonDay as CD', 'CD.ThongTinNhapKho_ID', '=', 'NK.id')
            ->where('TP.MaBin', $maBin)
            ->where('TP.NhapKho', 1)
            ->where('TP.Temp', 0)
            ->whereNull('CD.SoDau')->whereNull('CD.SoCuoi')
            ->when($length !== null, fn($q) => $q->where('CD.ChieuDai_1cuon', $length))
            ->select('TP.id as tt_thanh_pham_id', 'TP.DanhSachSP_ID as product_id', 'TP.MaBin as ma_bin')
            ->first();
        return $row ? (array) $row : null;
    }

    public function fullMaBinsByCode(string $code): array
    {
        return DB::table('TTThanhPham as TP')
            ->join('TTNhapKhoTP as NK', 'NK.TTThanhPham_ID', '=', 'TP.id')
            ->join('TTCuonDay as CD', 'CD.ThongTinNhapKho_ID', '=', 'NK.id')
            // So khóa Lot (giống C# TonKhoCoDau.KhoaLotSql) với mã quét nguyên văn; không phải LIKE nên % và _ không là ký tự đại diện.
            ->whereRaw(TonKhoCoDau::KHOA_LOT_SQL.' = ?', [$code])
            ->where('TP.NhapKho', 1)->where('TP.Temp', 0)
            ->whereNull('CD.SoDau')->whereNull('CD.SoCuoi')
            ->select('TP.id as tt_thanh_pham_id', 'TP.DanhSachSP_ID as product_id',
                'TP.MaBin as ma_bin', 'CD.ChieuDai_1cuon as standard_length')
            ->selectRaw(TonKhoCoDau::KHOA_LOT_SQL.' as lot')
            ->distinct()->get()->map(fn($row) => (array) $row)->all();
    }

    // Only TAKE needs this extra identity check: ambiguous MaBin must not
    // silently resolve to the first product found by fullByMaBin().
    public function fullProductIdsForMaBin(string $maBin): array
    {
        return DB::table('TTThanhPham as TP')
            ->join('TTNhapKhoTP as NK', 'NK.TTThanhPham_ID', '=', 'TP.id')
            ->join('TTCuonDay as CD', 'CD.ThongTinNhapKho_ID', '=', 'NK.id')
            ->where('TP.MaBin', $maBin)
            ->where('TP.NhapKho', 1)->where('TP.Temp', 0)
            ->whereNull('CD.SoDau')->whereNull('CD.SoCuoi')
            ->distinct()->pluck('TP.DanhSachSP_ID')->map(fn($id) => (int)$id)->all();
    }

    // Tồn cuộn chẵn có dấu giống C# TonKhoCoDau: nhóm sản phẩm + Lot + quy cách, pool theo sản phẩm + quy cách.
    private function nhomTonChan(int $productId): array
    {
        return TonKhoCoDau::docNhomTonChan(DB::connection()->getPdo(), $productId);
    }

    public function fullPoolForProduct(int $productId, int $standardLength): array
    {
        $nhom = array_values(array_filter($this->nhomTonChan($productId), fn($g) => $g['ChieuDai'] === $standardLength));
        return TonKhoCoDau::tinhPoolTheoQuyCach($nhom)[$productId.'|'.$standardLength] ?? TonKhoCoDau::poolRong($productId, $standardLength);
    }

    public function fullActualForProduct(int $productId, ?int $standardLength = null): int
    {
        if ($standardLength !== null) return $this->fullPoolForProduct($productId, $standardLength)['ThucTe'];
        return (TonKhoCoDau::tinhPoolTheoSanPham($this->nhomTonChan($productId))[$productId] ?? TonKhoCoDau::poolRong($productId, null))['ThucTe'];
    }

    public function scannedGroup(int $productId, string $lot, int $standardLength): ?array
    {
        foreach ($this->nhomTonChan($productId) as $g) if ($g['Lot'] === $lot && $g['ChieuDai'] === $standardLength) return $g;
        return null;
    }

    public function fifoFullSourceForLot(int $productId, string $lot, int $standardLength): ?array
    {
        return $this->eligibleFullSources($productId, $standardLength, $lot)[0] ?? null;
    }

    // Chặn: lấy nguyên không được chọn nguồn trên toàn sản phẩm, phải theo nhóm Lot đã quét.
    public function eligibleFullSourcesForTake(int $productId): array
    {
        throw new \LogicException('Unfiltered whole-reel TAKE is forbidden; use fifoFullSourceForLot.');
    }

    /**
     * Nguồn chẵn còn lấy được, xếp FIFO: nhóm của nguồn có Ton > 0 (không mâu thuẫn), nguồn có SoCuon > 0 và ConLai > 0.
     * Giữ khóa cũ id, tt_thanh_pham_id, ma_bin, ChieuDai_1cuon, remaining cho nơi gọi hiện có.
     */
    public function eligibleFullSources(int $productId, ?int $standardLength = null, ?string $lot = null): array
    {
        $nguon = TonKhoCoDau::docNguonTonChan(DB::connection()->getPdo(), $productId);
        $tonNhom = [];
        foreach (TonKhoCoDau::gomNhom($nguon) as $g) $tonNhom[$g['Lot']."\0".$g['ChieuDai']] = $g['Ton'];
        $out = [];
        foreach ($nguon as $n) {
            if ($standardLength !== null && $n['ChieuDai'] !== $standardLength) continue;
            if ($lot !== null && $n['Lot'] !== $lot) continue;
            if ($n['SoCuon'] <= 0 || $n['ConLai'] <= 0 || ($tonNhom[$n['Lot']."\0".$n['ChieuDai']] ?? 0) <= 0) continue;
            $out[] = $n + ['id' => $n['TTCuonDay_ID'], 'tt_thanh_pham_id' => $n['TTThanhPham_ID'], 'ma_bin' => $n['MaBin'],
                'product_id' => $n['SanPhamId'], 'ChieuDai_1cuon' => $n['ChieuDai'], 'remaining' => $n['ConLai']];
        }
        return $out;
    }

    public function partialReservedLength(int $tonCuonLeId): int
    {
        return (int) DB::table('KeHoachCatChiTiet as CT')
            ->join('KeHoachCatNhom as N', 'N.id', '=', 'CT.KeHoachCatNhom_ID')
            ->join('KeHoachHang as KH', 'KH.id', '=', 'N.KeHoachHang_ID')
            ->join('KeHoach as K', 'K.id', '=', 'KH.KeHoach_ID')
            ->leftJoin('LichSuCat as LS', 'LS.KeHoachCatChiTiet_ID', '=', 'CT.id')
            ->where('K.TrangThai', 'ACTIVE')->where('N.TonCuonLe_ID', $tonCuonLeId)->whereNull('LS.id')
            ->sum('CT.ChieuDaiCanCat');
    }

    public function fullReservedForProductLength(int $productId, int $length): int
    {
        $whole = DB::table('KeHoachHangQuyCachCuonChan as QC')
            ->join('KeHoachHang as KH','KH.id','=','QC.KeHoachHang_ID')
            ->join('KeHoach as K','K.id','=','KH.KeHoach_ID')
            ->where('K.TrangThai','ACTIVE')->where('KH.DanhSachMaSP_ID',$productId)
            ->where('QC.ChieuDai1Cuon',$length)
            ->selectRaw('COALESCE(SUM(MAX(0, QC.SoLuongCuonCanLay - COALESCE((SELECT SUM(LS.SoLuong) FROM LichSuLayCuon LS WHERE LS.QuyCachCuonChan_ID=QC.id),0))),0) v')
            ->value('v');
        $groups = DB::table('KeHoachCatNhom as N')
            ->join('KeHoachHangQuyCachCuonChan as QC','QC.id','=','N.QuyCachCuonChan_ID')
            ->join('KeHoachHang as KH','KH.id','=','QC.KeHoachHang_ID')
            ->join('KeHoach as K','K.id','=','KH.KeHoach_ID')
            ->where('K.TrangThai','ACTIVE')->where('KH.DanhSachMaSP_ID',$productId)
            ->where('QC.ChieuDai1Cuon',$length)->whereNull('N.TonCuonLe_ID')
            ->whereExists(function($q){$q->selectRaw('1')->from('KeHoachCatChiTiet as CT')
                ->leftJoin('LichSuCat as LS','LS.KeHoachCatChiTiet_ID','=','CT.id')
                ->whereColumn('CT.KeHoachCatNhom_ID','N.id')->whereNull('LS.id');})->count();
        return max(0,(int)$whole) + $groups;
    }
}
