<?php
namespace App\Services\B3;
use Illuminate\Support\Facades\DB;

/** Read only. Caller has verified the saved cut in the existing transaction. */
final class ExportLabelDataService
{
    public function forSavedCut(int $historyId): array
    {
        $r=DB::selectOne('SELECT ls.id history_id,sp.Ma product_code,sp.Ten product_name,ls.ChieuDaiCat length_m,ls.SoDauCat start_marker,ls.SoCuoiCat end_marker,t.id source_id,t.MaCuon source_code,k.MaKeHoach plan_code,k.NguoiNhan customer,ls.NguoiThucHien performed_by,ls.ThoiGianThucHien performed_at,t.SoDau remaining_start,t.SoCuoi remaining_end,t.TrangThai remaining_status FROM LichSuCat ls JOIN KeHoachCatChiTiet d ON d.id=ls.KeHoachCatChiTiet_ID JOIN KeHoachCatNhom n ON n.id=d.KeHoachCatNhom_ID JOIN KeHoachHang h ON h.id=n.KeHoachHang_ID JOIN KeHoach k ON k.id=h.KeHoach_ID JOIN DanhSachMaSP sp ON sp.id=h.DanhSachMaSP_ID JOIN TonCuonLe t ON t.id=ls.TonCuonLe_ID WHERE ls.id=?',[$historyId]);
        if(!$r)throw new \RuntimeException('Saved cut missing label data');
        $segment=(array)$r;foreach(['remaining_start','remaining_end','remaining_status'] as $k)unset($segment[$k]);
        foreach(['history_id','length_m','start_marker','end_marker','source_id'] as $k)$segment[$k]=(int)$segment[$k];
        $length=abs((int)$r->remaining_end-(int)$r->remaining_start);
        $remaining=null;
        if($r->remaining_status==='ACTIVE'&&$length>0){$remaining=array_intersect_key($segment,array_flip(['product_code','product_name','source_id','source_code','performed_by','performed_at']));$remaining+=['raw_qr'=>$r->source_code,'length_m'=>$length,'start_marker'=>(int)$r->remaining_start,'end_marker'=>(int)$r->remaining_end];}
        return ['export_segment'=>$segment,'remaining_reel'=>$remaining];
    }
}
