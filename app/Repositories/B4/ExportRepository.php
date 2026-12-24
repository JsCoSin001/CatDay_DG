<?php
namespace App\Repositories\B4;
use Illuminate\Support\Facades\DB;
use App\Support\B3\B3Exception;
use App\Services\TonKho\TonKhoCoDau;

final class ExportRepository
{
    // Use the same PDO connection guarded by B3Transaction. Optional injection supports the existing standalone SQLite bridge.
    public function __construct(private ?\PDO $pdo=null){}
    private function connection(): \PDO{return $this->pdo??DB::connection()->getPdo();}
    private function rows(string $sql,array $params=[]): array{$q=$this->connection()->prepare($sql);$q->execute($params);return $q->fetchAll(\PDO::FETCH_ASSOC);}
    private const PARTIAL = 'SELECT ls.*, k.id plan_id,k.MaKeHoach plan_code,k.NguoiNhan customer,k.TrangThai plan_status,h.id item_id,sp.id product_id,sp.Ma product_code,sp.Ten product_name,t.id source_id,t.MaCuon source_code,t.TTCuonDay_ID cd_id,n.QuyCachCuonChan_ID qc_id,ls.ChieuDaiCat length_m,ls.SoDauCat start_marker,ls.SoCuoiCat end_marker,d.ChieuDaiCanCat planned_length_m,COALESCE((SELECT v.GiaTri FROM B3PhienBanDuLieu v WHERE v.Khoa=\'REEL:\'||t.id),0) revision, (n.TonCuonLe_ID=t.id AND tp.id=t.TTThanhPham_ID AND tp.DanhSachSP_ID=sp.id AND tp.NhapKho=1 AND tp.Temp=0) valid_lineage FROM LichSuCat ls JOIN KeHoachCatChiTiet d ON d.id=ls.KeHoachCatChiTiet_ID JOIN KeHoachCatNhom n ON n.id=d.KeHoachCatNhom_ID JOIN KeHoachHang h ON h.id=n.KeHoachHang_ID JOIN KeHoach k ON k.id=h.KeHoach_ID JOIN DanhSachMaSP sp ON sp.id=h.DanhSachMaSP_ID JOIN TonCuonLe t ON t.id=ls.TonCuonLe_ID JOIN TTCuonDay cd ON cd.id=t.TTCuonDay_ID JOIN TTNhapKhoTP nk ON nk.id=cd.ThongTinNhapKho_ID JOIN TTThanhPham tp ON tp.id=nk.TTThanhPham_ID';
    private const WHOLE = 'SELECT ls.*,k.id plan_id,k.MaKeHoach plan_code,k.NguoiNhan customer,k.TrangThai plan_status,h.id item_id,sp.id product_id,sp.Ma product_code,sp.Ten product_name,cd.id source_id,tp.MaBin source_code,cd.id cd_id,ls.QuyCachCuonChan_ID qc_id,cd.ChieuDai_1cuon length_m,NULL start_marker,NULL end_marker,qc.ChieuDai1Cuon planned_length_m,COALESCE((SELECT v.GiaTri FROM B3PhienBanDuLieu v WHERE v.Khoa=\'SOURCE:\'||cd.id),0) revision,(ls.SoLuong=1 AND qc.KeHoachHang_ID=h.id AND cd.SoDau IS NULL AND cd.SoCuoi IS NULL AND tp.DanhSachSP_ID=sp.id AND tp.NhapKho=1 AND tp.Temp=0) valid_lineage FROM LichSuLayCuon ls JOIN KeHoachHang h ON h.id=ls.KeHoachHang_ID JOIN KeHoach k ON k.id=h.KeHoach_ID JOIN DanhSachMaSP sp ON sp.id=h.DanhSachMaSP_ID JOIN TTCuonDay cd ON cd.id=ls.TTCuonDay_ID JOIN TTNhapKhoTP nk ON nk.id=cd.ThongTinNhapKho_ID JOIN TTThanhPham tp ON tp.id=nk.TTThanhPham_ID JOIN KeHoachHangQuyCachCuonChan qc ON qc.id=ls.QuyCachCuonChan_ID';
    public static function bad(): never { throw B3Exception::make('EXPORT_DATA_INVALID','Dữ liệu lịch sử/nguồn không nhất quán. Cần đối chiếu tại B2.',409); }
    private function table(string $kind): string { return match($kind){'chan'=>'LichSuLayCuon','le'=>'LichSuCat',default=>throw new \InvalidArgumentException('kind')}; }
    public function wholeByRawQr(string $raw): ?array
    {
        $row=$this->rows('SELECT * FROM B3QrSuDung WHERE RawQr=? COLLATE BINARY',[$raw])[0]??null;
        if (!$row || $row['TrangThai']!=='DA_LAY_NGUYEN') return null;
        return $this->candidate('chan',(int)$row['LichSuLayCuon_ID']);
    }
    public function candidate(string $kind,int $id): ?array
    {
        $this->table($kind);
        $sql=$kind==='chan'?self::WHOLE:self::PARTIAL;
        $r=$this->rows($sql.' WHERE ls.id=?',[$id])[0]??null;
        if (!$r) { if($this->rows('SELECT id FROM '.$this->table($kind).' WHERE id=?',[$id])) self::bad(); return null; }
        if (!(int)$r['valid_lineage'] || (int)$r['length_m']<=0) self::bad();
        if ($kind==='chan') {
            $links=$this->rows('SELECT * FROM B3QrSuDung WHERE LichSuLayCuon_ID=?',[$id]);
            if (count($links)!==1 || $links[0]['TrangThai']!=='DA_LAY_NGUYEN') self::bad();
            $raw=$links[0]['RawQr'];
            try{$p=(new \App\Services\B4\ExportQrCodec())->parse($raw);}catch(B3Exception $e){self::bad();}
            if ($p['kind']!=='chan'||$p['length_m']!==(int)$r['length_m']||!(str_contains($r['source_code'],'-'.$p['ma_bin'].'/')||TonKhoCoDau::layKhoaLot($r['source_code'])===$p['ma_bin'])) self::bad();
        } else {
            $raw=$r['MaQuetThucTe'];
            if ($r['start_marker']===null || $r['end_marker']===null || abs($r['start_marker']-$r['end_marker'])!==(int)$r['length_m']) self::bad();
        }
        $ledger=$this->rows('SELECT * FROM B3ThaoTac WHERE Loai=? AND LichSu_ID=?',[$kind==='chan'?'TAKE':'CUT',$id])[0]??null;
        if ($ledger && ($ledger['TrangThai']!=='ACTIVE'||(int)$ledger['KeHoach_ID']!==(int)$r['plan_id']||(int)$ledger['KeHoachHang_ID']!==(int)$r['item_id']||(int)$ledger['TTCuonDay_ID']!==(int)$r['cd_id']||$ledger['RawQr']!==$raw||((int)($ledger['QuyCachCuonChan_ID']??0)!==(int)($r['qc_id']??0))||($kind==='le'&&(int)$ledger['TonCuonLe_ID']!==(int)$r['source_id']))) self::bad();
        $flag=(int)$r['FlgXuatKho'];
        if (!in_array($flag,[0,1],true) || ($flag===0 && ($r['NguoiXacNhanXuat']!==null||$r['ThoiGianXuatKho']!==null||$r['GhiChuXuatKho']!==null)) || ($flag===1 && (empty($r['NguoiXacNhanXuat'])||empty($r['ThoiGianXuatKho'])))) self::bad();
        $item=['kind'=>$kind,'history_id'=>$id];
        foreach(['plan_id','product_id','length_m','planned_length_m','source_id','revision'] as $k) $item[$k]=(int)$r[$k];
        $item['length_mismatch']=$item['length_m']!==$item['planned_length_m'];
        foreach(['plan_code','customer','product_code','product_name','source_code'] as $k) $item[$k]=$r[$k]===null?null:(string)$r[$k];
        foreach(['start_marker','end_marker'] as $k) $item[$k]=$r[$k]===null?null:(int)$r[$k];
        return $item+['performed_by'=>$r['NguoiThucHien'],'performed_at'=>$r['ThoiGianThucHien'],'exported'=>$flag===1,'exported_by'=>$r['NguoiXacNhanXuat'],'exported_at'=>$r['ThoiGianXuatKho'],'_raw'=>$raw,'_status'=>$r['plan_status']];
    }
    public function summary(int $planId): array
    {
        $p=$this->rows("SELECT * FROM KeHoach WHERE id=? AND TrangThai='ACTIVE'",[$planId])[0]??null;
        if (!$p) throw B3Exception::make('EXPORT_NOT_FOUND','Không tìm thấy kế hoạch hợp lệ.',404);
        $all=0;$done=0;$missing=0;$products=[];
        // Mẫu số theo sản phẩm: số cuộn lấy nguyên kế hoạch và số đoạn cắt kế hoạch của các dòng kế hoạch.
        $rong=['planned'=>0,'executed'=>0,'exported'=>0,'missing'=>0];
        foreach($this->rows('SELECT h.DanhSachMaSP_ID product_id,sp.Ma product_code,sp.Ten product_name,
                COALESCE((SELECT SUM(q.SoLuongCuonCanLay) FROM KeHoachHangQuyCachCuonChan q WHERE q.KeHoachHang_ID=h.id),0) whole_planned,
                (SELECT COUNT(*) FROM KeHoachCatChiTiet d JOIN KeHoachCatNhom n ON n.id=d.KeHoachCatNhom_ID WHERE n.KeHoachHang_ID=h.id) cut_planned
            FROM KeHoachHang h JOIN DanhSachMaSP sp ON sp.id=h.DanhSachMaSP_ID WHERE h.KeHoach_ID=? ORDER BY h.id',[$planId]) as $h){
            $pid=(int)$h['product_id'];
            $products[$pid]??=['product_id'=>$pid,'product_code'=>$h['product_code'],'product_name'=>$h['product_name'],'whole'=>$rong,'cut'=>$rong];
            $products[$pid]['whole']['planned']+=(int)$h['whole_planned'];$products[$pid]['cut']['planned']+=(int)$h['cut_planned'];
        }
        foreach(['chan'=>'SELECT ls.id FROM LichSuLayCuon ls JOIN KeHoachHang h ON h.id=ls.KeHoachHang_ID WHERE h.KeHoach_ID=?','le'=>'SELECT ls.id FROM LichSuCat ls JOIN KeHoachCatChiTiet d ON d.id=ls.KeHoachCatChiTiet_ID JOIN KeHoachCatNhom n ON n.id=d.KeHoachCatNhom_ID JOIN KeHoachHang h ON h.id=n.KeHoachHang_ID WHERE h.KeHoach_ID=?'] as $kind=>$sql) {
            foreach($this->rows($sql,[$planId]) as $r) { $item=$this->candidate($kind,(int)$r['id']); if(!$item) self::bad(); $all++; if($item['exported'])$done++;
                $loai=$kind==='chan'?'whole':'cut';$products[$item['product_id']]['product_id']??=$item['product_id'];
                $products[$item['product_id']]+=['product_code'=>$item['product_code'],'product_name'=>$item['product_name'],'whole'=>$rong,'cut'=>$rong];
                $products[$item['product_id']][$loai]['executed']++; if($item['exported'])$products[$item['product_id']][$loai]['exported']++;
                // Kiện thiếu (spec 7.4): đã thực hiện, chưa xuất, kết quả kiểm kê hiệu lực = 0. Không tính vào chờ xuất.
                elseif(TonKhoCoDau::laThieuSauKiemKe($this->connection(),$kind,(int)$r['id'])){$missing++;$products[$item['product_id']][$loai]['missing']++;} }
        }
        $planned=array_sum(array_map(fn($x)=>$x['whole']['planned']+$x['cut']['planned'],$products));
        return ['plan_id'=>$planId,'plan_code'=>$p['MaKeHoach'],'customer'=>$p['NguoiNhan'],'planned_count'=>$planned,'executed_count'=>$all,'exported_count'=>$done,'pending_count'=>$all-$done-$missing,'missing_count'=>$missing,'products'=>array_values($products)];
    }
    // tatCa: không lọc theo mã và không giới hạn; còn lại tối đa 100 kế hoạch.
    public function summaries(string $q,bool $tatCa=false): array
    {
        $out=[];$valid=0;$invalid=0;
        foreach($this->rows("SELECT id FROM KeHoach WHERE TrangThai='ACTIVE' AND instr(MaKeHoach,?)>0 ORDER BY MaKeHoach,id",[$tatCa?'':$q]) as $p) {
            try {$s=$this->summary((int)$p['id']);} catch(B3Exception $e) {if($e->errorCode==='EXPORT_DATA_INVALID'||$e->errorCode==='EXPORT_QR_INVALID') { if($invalid++<100||$tatCa)$out[]=['plan_id'=>(int)$p['id'],'error_code'=>'EXPORT_DATA_INVALID']; continue; } throw $e;}
            // Giữ kế hoạch chỉ còn kiện thiếu để vẫn quét xuất được khi tìm lại kiện.
            if($s['pending_count']+$s['missing_count']>0){$out[]=$s;if(++$valid===100&&!$tatCa)break;}
        }
        return $out;
    }
    // Ghi chú xuất kho luôn NULL (bản bàn giao mục 6).
    public function markExported(string $kind,int $id,string $actor,string $time): int
    {
        $this->rows('UPDATE '.$this->table($kind).' SET FlgXuatKho=1,NguoiXacNhanXuat=?,ThoiGianXuatKho=?,GhiChuXuatKho=NULL WHERE id=? AND FlgXuatKho=0',[$actor,$time,$id]);
        return (int)$this->rows('SELECT changes() n')[0]['n'];
    }
}
