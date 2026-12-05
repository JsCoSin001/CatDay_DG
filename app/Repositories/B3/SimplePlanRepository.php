<?php
namespace App\Repositories\B3;

use App\Services\B3\SimplePlanRules as Rules;
use PDO;

/** B2-compatible create-only persistence. All writes use the caller's SQLite connection/transaction. */
final class SimplePlanRepository
{
    public function __construct(private PDO $db) {}
    private function rows(string $sql,array $params=[]):array
    {
        $s=$this->db->prepare($sql);$s->execute($params);return $s->fetchAll(PDO::FETCH_ASSOC);
    }
    private function insert(string $sql,array $params):int
    {
        $s=$this->db->prepare($sql);$s->execute($params);return (int)$this->db->lastInsertId();
    }
    public function canPlan(int $id):bool
    {
        return (bool)$this->rows("SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.user_id JOIN roles r ON r.role_id=ur.role_id WHERE u.user_id=? AND u.is_active=1 AND r.role_name IN ('Admin','Wh') LIMIT 1",[$id]);
    }
    public function workers():array
    {
        return $this->rows("SELECT DISTINCT u.user_id,u.username,u.name FROM users u JOIN user_roles ur ON ur.user_id=u.user_id JOIN roles r ON r.role_id=ur.role_id WHERE u.is_active=1 AND r.role_name='Worker_WH' ORDER BY u.username COLLATE NOCASE,u.user_id");
    }
    public function creator(int $id):string
    {
        return (string)($this->rows('SELECT username FROM users WHERE user_id=?',[$id])[0]['username']??'');
    }
    public function resolveOrder(array $order):array
    {
        $cache=[];
        foreach($order['rows'] as &$row){
            $code=$row['code'];
            if(!array_key_exists($code,$cache))$cache[$code]=$this->rows('SELECT id,Ma,Ten,DonVi FROM DanhSachMaSP WHERE Ma=? AND Active=1',[$code])[0]??null;
            $sp=$cache[$code];
            if(!$sp || !in_array($sp['DonVi'],['M','m','mét','Mét'],true))Rules::fail("Dòng {$row['row']}: mã vật tư $code không tồn tại, không hoạt động hoặc không quản lý theo mét.",'EXCEL_INVALID');
            $row['product_id']=(int)$sp['id'];$row['name']=$sp['Ten'];
        }unset($row);
        return $order;
    }
    public function matchingPlans(string $base):array
    {
        // Literal prefix, not LIKE: ERP order identifiers may contain '_' and '%'.
        $rows=$this->rows("SELECT k.id,k.MaKeHoach,k.NgayKeHoach,k.NguoiNhan,k.NguoiTao,k.GhiChu,k.TrangThai,k.DateInsert,k.Users_id,u.username,u.name AS worker_name
            FROM KeHoach k LEFT JOIN users u ON u.user_id=k.Users_id
            WHERE TRIM(k.MaKeHoach)=? COLLATE NOCASE OR substr(TRIM(k.MaKeHoach),1,length(?)+1)=(? || '_') COLLATE NOCASE ORDER BY k.id",[$base,$base,$base]);
        return array_values(array_filter($rows,fn($r)=>strcasecmp(trim($r['MaKeHoach']),$base)===0 || preg_match('/^'.preg_quote($base,'/').'_[0-9]+$/iD',trim($r['MaKeHoach']))));
    }
    public function orderStatus(string $base):array
    {
        $plans=$this->matchingPlans($base);
        return ['existing'=>$plans,'minimum'=>Rules::nextSuffix($base,array_column($plans,'MaKeHoach'))];
    }
    public function details(string $base):array
    {
        $plans=$this->matchingPlans($base);
        foreach($plans as &$plan){
            $plan['items']=$this->rows('SELECT h.id,h.DanhSachMaSP_ID,sp.Ma,sp.Ten FROM KeHoachHang h JOIN DanhSachMaSP sp ON sp.id=h.DanhSachMaSP_ID WHERE h.KeHoach_ID=? ORDER BY h.id',[$plan['id']]);
            foreach($plan['items'] as &$item){
                $item['full']=$this->rows('SELECT q.id,q.ChieuDai1Cuon,q.SoLuongCuonCanLay,COALESCE((SELECT SUM(l.SoLuong) FROM LichSuLayCuon l WHERE l.QuyCachCuonChan_ID=q.id),0) AS done FROM KeHoachHangQuyCachCuonChan q WHERE q.KeHoachHang_ID=? ORDER BY q.ChieuDai1Cuon',[$item['id']]);
                $item['groups']=$this->rows('SELECT n.id,n.TonCuonLe_ID,n.QuyCachCuonChan_ID,t.MaCuon,q.ChieuDai1Cuon FROM KeHoachCatNhom n LEFT JOIN TonCuonLe t ON t.id=n.TonCuonLe_ID LEFT JOIN KeHoachHangQuyCachCuonChan q ON q.id=n.QuyCachCuonChan_ID WHERE n.KeHoachHang_ID=? ORDER BY n.id',[$item['id']]);
                foreach($item['groups'] as &$g){$g['cuts']=$this->rows('SELECT d.id,d.ChieuDaiCanCat,EXISTS(SELECT 1 FROM LichSuCat l WHERE l.KeHoachCatChiTiet_ID=d.id) AS done FROM KeHoachCatChiTiet d WHERE d.KeHoachCatNhom_ID=? ORDER BY d.id',[$g['id']]);}unset($g);
            }unset($item);
        }unset($plan);
        return $plans;
    }
    public function inventory(int $product):array
    {
        // B2 LayKhoBatch perLengthSql: count converted physical reels once; isolate malformed sources.
        // Also count conversion histories as B3 does. Exclude inconsistent sources rather than offer stock B3 cannot execute.
        $sources=$this->rows(<<<'SQL'
SELECT cd.id,cd.ChieuDai_1cuon AS length,cd.SoCuon AS imported,
 COALESCE((SELECT SUM(l.SoLuong) FROM LichSuLayCuon l WHERE l.TTCuonDay_ID=cd.id),0) AS taken,
 (SELECT COUNT(*) FROM TonCuonLe t WHERE t.TTCuonDay_ID=cd.id AND EXISTS(SELECT 1 FROM LichSuCat l WHERE l.TonCuonLe_ID=t.id AND l.LoaiNguon='CUON_CHAN')) AS converted,
 (SELECT COUNT(*) FROM LichSuCat l JOIN TonCuonLe t ON t.id=l.TonCuonLe_ID WHERE t.TTCuonDay_ID=cd.id AND l.LoaiNguon='CUON_CHAN') AS converted_history
FROM TTCuonDay cd JOIN TTNhapKhoTP nk ON nk.id=cd.ThongTinNhapKho_ID JOIN TTThanhPham tp ON tp.id=nk.TTThanhPham_ID
WHERE tp.DanhSachSP_ID=? AND tp.NhapKho=1 AND tp.Temp=0 AND cd.SoDau IS NULL AND cd.SoCuoi IS NULL AND cd.ChieuDai_1cuon>0 AND cd.SoCuon>0
ORDER BY cd.ChieuDai_1cuon,cd.id
SQL,[$product]);
        $full=[];$sourceData=[];
        foreach($sources as $s){
            $l=(int)$s['length'];if($l>Rules::MAX)continue;
            $full[$l]??=['length'=>$l,'actual'=>0,'reserved'=>0];
            $sourceData[$l][]=$s;
            $import=(int)$s['imported'];$taken=(int)$s['taken'];$converted=(int)$s['converted'];
            if($taken<0 || $converted<0 || $taken+$converted>$import || $converted!==(int)$s['converted_history'])continue;
            $full[$l]['actual']+=$import-$taken-$converted;
        }
        $reserved=$this->rows(<<<'SQL'
SELECT q.ChieuDai1Cuon AS length,
 MAX(0,q.SoLuongCuonCanLay-COALESCE((SELECT SUM(l.SoLuong) FROM LichSuLayCuon l WHERE l.QuyCachCuonChan_ID=q.id),0)) AS whole,
 (SELECT COUNT(*) FROM KeHoachCatNhom n WHERE n.QuyCachCuonChan_ID=q.id AND n.TonCuonLe_ID IS NULL AND EXISTS(SELECT 1 FROM KeHoachCatChiTiet d WHERE d.KeHoachCatNhom_ID=n.id AND NOT EXISTS(SELECT 1 FROM LichSuCat l WHERE l.KeHoachCatChiTiet_ID=d.id))) AS groups
FROM KeHoachHangQuyCachCuonChan q JOIN KeHoachHang h ON h.id=q.KeHoachHang_ID JOIN KeHoach k ON k.id=h.KeHoach_ID
WHERE k.TrangThai='ACTIVE' AND h.DanhSachMaSP_ID=?
SQL,[$product]);
        foreach($reserved as $r){$l=(int)$r['length'];if(isset($full[$l]))$full[$l]['reserved']+=(int)$r['whole']+(int)$r['groups'];}
        foreach($full as $l=>&$r){$r['available']=max(0,$r['actual']-$r['reserved']);$r['snapshot']=$this->fingerprint([$product,$r,$sourceData[$l]]);}unset($r);
        // B3 QrResolver requires a valid original receipt lineage, not just an ACTIVE TonCuonLe.
        $partials=$this->rows(<<<'SQL'
SELECT t.id,t.MaCuon AS lot,t.SoDau AS start,t.SoCuoi AS end,t.TTThanhPham_ID,t.TTCuonDay_ID,
 ABS(t.SoCuoi-t.SoDau) AS actual,
 COALESCE((SELECT SUM(d.ChieuDaiCanCat) FROM KeHoachCatNhom n JOIN KeHoachHang h ON h.id=n.KeHoachHang_ID JOIN KeHoach k ON k.id=h.KeHoach_ID JOIN KeHoachCatChiTiet d ON d.KeHoachCatNhom_ID=n.id WHERE n.TonCuonLe_ID=t.id AND k.TrangThai='ACTIVE' AND NOT EXISTS(SELECT 1 FROM LichSuCat l WHERE l.KeHoachCatChiTiet_ID=d.id)),0) AS reserved
FROM TonCuonLe t JOIN TTThanhPham tp ON tp.id=t.TTThanhPham_ID JOIN TTCuonDay cd ON cd.id=t.TTCuonDay_ID JOIN TTNhapKhoTP nk ON nk.id=cd.ThongTinNhapKho_ID AND nk.TTThanhPham_ID=tp.id
WHERE tp.DanhSachSP_ID=? AND tp.NhapKho=1 AND tp.Temp=0 AND t.TrangThai='ACTIVE' AND t.SoDau<>t.SoCuoi AND ((cd.SoDau IS NULL AND cd.SoCuoi IS NULL) OR (cd.SoDau IS NOT NULL AND cd.SoCuoi IS NOT NULL))
ORDER BY t.MaCuon COLLATE NOCASE,t.id
SQL,[$product]);
        foreach($partials as &$r){foreach(['id','start','end','TTThanhPham_ID','TTCuonDay_ID','actual','reserved'] as $key)$r[$key]=(int)$r[$key];$r['available']=max(0,$r['actual']-$r['reserved']);$r['snapshot']=$this->fingerprint([$product,$r]);}unset($r);
        return ['full'=>array_values($full),'partial'=>$partials];
    }
    private function fingerprint(array $data):string{return hash('sha256',json_encode($data,JSON_THROW_ON_ERROR));}
    public function insertPlan(string $code,string $recipient,string $note,string $creator,int $worker):int
    {
        $date=(new \DateTimeImmutable('now',new \DateTimeZone('Asia/Ho_Chi_Minh')))->format('Y-m-d');
        return $this->insert("INSERT INTO KeHoach(MaKeHoach,NgayKeHoach,TrangThai,NguoiNhan,GhiChu,NguoiTao,DateInsert,Users_id) VALUES (?,?,'ACTIVE',?,?,?,CURRENT_TIMESTAMP,?)",[$code,$date,$recipient,$note,$creator,$worker]);
    }
    public function insertItem(int $plan,int $product):int
    {
        return $this->insert("INSERT INTO KeHoachHang(KeHoach_ID,DanhSachMaSP_ID,SoLuongCuonCanLay,ChieuDai1Cuon_KeHoach,GhiChu,DateInsert) VALUES (?,?,0,NULL,'',CURRENT_TIMESTAMP)",[$plan,$product]);
    }
    public function insertStandard(int $item,int $length,int $whole):int
    {
        return $this->insert('INSERT INTO KeHoachHangQuyCachCuonChan(KeHoachHang_ID,ChieuDai1Cuon,SoLuongCuonCanLay) VALUES (?,?,?)',[$item,$length,$whole]);
    }
    public function insertGroup(int $item,?int $partial,?int $standard,array $lengths):void
    {
        $id=$this->insert("INSERT INTO KeHoachCatNhom(KeHoachHang_ID,TonCuonLe_ID,QuyCachCuonChan_ID,GhiChu,DateInsert) VALUES (?,?,?,'',CURRENT_TIMESTAMP)",[$item,$partial,$standard]);
        foreach($lengths as $l)$this->insert("INSERT INTO KeHoachCatChiTiet(KeHoachCatNhom_ID,ChieuDaiCanCat,GhiChu,DateInsert) VALUES (?,?,'',CURRENT_TIMESTAMP)",[$id,$l]);
    }
}
