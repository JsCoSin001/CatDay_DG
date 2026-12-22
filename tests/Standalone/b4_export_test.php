<?php
// Executes actual B4 services and SQL against disposable SQLite, without Laravel HTTP runtime.
namespace Illuminate\Support\Facades {
    final class DB {
        public static \PDO $pdo;
        public static function connection(){return new class {function getPdo(){return DB::$pdo;}};}
        public static function selectOne($sql,$params=[]){$s=self::$pdo->prepare($sql);$s->execute($params);$r=$s->fetchAll(\PDO::FETCH_ASSOC);return isset($r[0])?(object)$r[0]:null;}
    }
}
namespace {
use App\Repositories\B4\ExportRepository;
use App\Services\B4\{ExportAccess,ExportQrCodec,ExportService,ExportRejected};
use App\Services\B3\{ExportLabelDataService,QrResolver};
use App\Repositories\B3\InventoryRepository;
use App\Support\B3\{B3Exception,B3Transaction};
use Illuminate\Support\Facades\DB;
use Tests\Support\B4Fixture as F;
function config($k,$default=null){return $k==='app.key'?'test-only-hmac-key':$default;}
$root=dirname(__DIR__,2);
foreach(['app/Support/B3/B3Exception.php','app/Support/B3/B3Transaction.php','app/Repositories/B4/ExportRepository.php','app/Services/B4/ExportAccess.php','app/Services/B4/ExportQrCodec.php','app/Services/B4/ExportRejected.php','app/Services/B4/ExportService.php','app/Services/B3/ExportLabelDataService.php','app/Services/TonKho/TonKhoCoDau.php','app/Repositories/B3/InventoryRepository.php','app/Services/B3/QrResolver.php','tests/Support/B4Fixture.php','tests/Standalone/TestSqlite.php'] as $f)require $root.'/'.$f;
$source=$argv[1]??throw new RuntimeException('Provide offline DB sample path');
$hash=hash_file('sha256',$source);$tmp=tempnam(sys_get_temp_dir(),'b4test_');if(!copy($source,$tmp))throw new RuntimeException('copy failed');
$db=in_array('sqlite',PDO::getAvailableDrivers(),true)?new PDO('sqlite:'.$tmp):new TestSqlite($tmp);DB::$pdo=$db;
function rows($sql,$p=[]){$q=DB::$pdo->prepare($sql);$q->execute($p);return $q->fetchAll(PDO::FETCH_ASSOC);}
function eq($a,$b,$n){if($a!==$b)throw new RuntimeException('FAIL '.$n.' '.json_encode([$a,$b]));echo "PASS $n\n";}
function reject($fn,$code,$n){try{$fn();}catch(B3Exception $e){eq($e->errorCode,$code,$n);return;}throw new RuntimeException('FAIL '.$n.' unexpectedly accepted');}
function identity($qr,$r,$note=null){return ['plan_id'=>F::ID,'raw_qr'=>$qr,'kind'=>$r['item']['kind'],'history_id'=>$r['item']['history_id'],'snapshot'=>$r['snapshot'],'revision'=>$r['item']['revision'],'note'=>$note];}
function sourceRows(){return array_map(fn($t)=>rows('SELECT * FROM '.$t.' ORDER BY 1'),['TTCuonDay','TonCuonLe','KeHoach','KeHoachHang','KeHoachCatNhom','KeHoachCatChiTiet','B3ThaoTac','B3QrSuDung']);}
try{
    $db->exec('PRAGMA foreign_keys=ON');
    // The existing bridge executes one statement at a time; migration has no semicolons inside literals.
    foreach(explode(';',preg_replace('/^--.*$/m','',file_get_contents($root.'/database/sql/Migration_B4_20261208.sql'))) as $stmt)if(trim($stmt)!=='')$db->exec($stmt);
    $tx=new B3Transaction();$tx->run(fn()=>F::insert($db));
    $repo=new ExportRepository($db);$access=new ExportAccess($db);$codec=new ExportQrCodec();$svc=new ExportService($repo,$access,$codec,$tx);
    eq($access->allowed(F::ID),true,'Wh role');eq($access->allowed(900004),true,'Admin role');eq($access->allowed(900003),false,'Worker denied');
    reject(fn()=>$svc->plans('B4_QA',900003),'EXPORT_FORBIDDEN','server role gate');
    $p=$codec->parse(F::PART_QR);eq([$p['history_id'],$p['length_m'],$p['start_marker'],$p['end_marker']],[F::ID,200,500,300],'typed cut QR');
    $p=$codec->parse('xuat;v1;le;1;A%3BB%25%2B;20;10;-10;2;%C4%91');eq([$p['product_code'],$p['plan_code']],['A;B%+','đ'],'canonical UTF8 and delimiters');
    foreach(['xuat;v2;le;1;A;20;10;-10;2;P','xuat;v1;le;01;A;20;10;-10;2;P','xuat;v1;le;9223372036854775808;A;20;10;-10;2;P','xuat;v1;le;1;%FF;20;10;-10;2;P','xuat;v1;le;1;A%2b;20;10;-10;2;P','xuat;v1;le;1;A;0;10;-10;2;P','xuat;v1;le;1;A;20;10;-10;2;P;extra'] as $n=>$qr)reject(fn()=>$codec->parse($qr),'EXPORT_QR_INVALID','invalid QR '.$n);
    $resolver=new QrResolver(new InventoryRepository());reject(fn()=>$resolver->partialLookupKey('XUAT;v1;le;1'),'QR_INVALID_FORMAT','B3 reserved prefix');eq($resolver->partialLookupKey('B4_LOT_A;old'),'B4_LOT_A','old partial QR');eq($resolver->partialLookupKey(F::WHOLE_QR),F::WHOLE_QR,'old whole QR');
    $label=(new ExportLabelDataService())->forSavedCut(F::ID);eq([$label['export_segment']['history_id'],$label['export_segment']['start_marker'],$label['remaining_reel']['length_m']],[F::ID,500,300],'saved cut label and remaining');eq((new ExportLabelDataService())->forSavedCut(F::OTHER)['remaining_reel'],null,'no zero label');
    $summary=$svc->summary(F::ID,F::ID);eq([$summary['executed_count'],$summary['exported_count'],$summary['pending_count']],[3,0,3],'progress count 3');
    eq(count($svc->plans('B4_QA_',F::ID)),1,'literal search and only pending plan');
    $old=sourceRows();$h1=rows('SELECT * FROM LichSuCat WHERE id=?',[F::ID]);$h2=rows('SELECT * FROM LichSuLayCuon WHERE id=?',[F::ID]);
    $cut=$svc->resolve(F::ID,F::PART_QR,F::ID);$whole=$svc->resolve(F::ID,F::WHOLE_QR,F::ID);$last=$svc->resolve(F::ID,F::LAST_QR,F::ID);
    eq([$cut['item']['kind'],$whole['item']['kind'],$cut['item']['history_id'],$whole['item']['history_id']],['le','chan',F::ID,F::ID],'typed history identity with same ID');
    eq($last['item']['length_m'],200,'HET source exportable');
    eq(sourceRows(),$old,'scan no source writes');eq(rows('SELECT * FROM LichSuCat WHERE id=?',[F::ID]),$h1,'scan no cut write');eq(rows('SELECT * FROM LichSuLayCuon WHERE id=?',[F::ID]),$h2,'scan no take write');
    reject(fn()=>$svc->resolve(F::OTHER,F::PART_QR,F::ID),'EXPORT_WRONG_PLAN','wrong plan');reject(fn()=>$svc->resolve(F::ID,F::WHOLE_QR.'-different',F::ID),'EXPORT_NOT_FOUND','different suffix no fallback');reject(fn()=>$svc->resolve(F::ID,str_replace(';200;',';190;',F::PART_QR),F::ID),'EXPORT_STALE','QR length mismatch');
    $in=identity(F::PART_QR,$cut);
    reject(fn()=>$svc->confirm($in+[],900003),'EXPORT_FORBIDDEN','confirm role denied');
    reject(fn()=>$svc->confirm(array_replace($in,['note'=>'Giao đợt 1']),F::ID),'EXPORT_NOTE_NOT_ALLOWED','note with text rejected');
    ExportService::rejectNote(" \n\t　");ExportService::rejectNote(null);eq(true,true,'blank note ignored');
    $db->exec("UPDATE KeHoach SET NguoiNhan='Changed' WHERE id=900001");reject(fn()=>$svc->confirm($in,F::ID),'EXPORT_STALE','snapshot changes customer');$db->exec("UPDATE KeHoach SET NguoiNhan='QA Customer' WHERE id=900001");
    // Remaining length can legitimately change without invalidating the previously cut segment.
    $db->exec('UPDATE TonCuonLe SET SoCuoi=250 WHERE id=900001');eq((new ExportLabelDataService())->forSavedCut(F::ID)['remaining_reel']['length_m'],250,'recovery uses current remaining');$db->exec('UPDATE TonCuonLe SET SoCuoi=300 WHERE id=900001');
    eq($svc->recoveryStatus($in,F::ID)['state'],'NOT_EXPORTED','pending not exported');
    // Sửa cuộn lẻ có thể làm tăng phiên bản REEL (trigger B3PhienBanDuLieu): quét lại trước khi xác nhận.
    $cut=$svc->resolve(F::ID,F::PART_QR,F::ID);$in=identity(F::PART_QR,$cut);
    $old=sourceRows();
    $scopedTotal=fn()=> (int)rows('SELECT abs(t.SoCuoi-t.SoDau)+CASE WHEN l.FlgXuatKho=0 THEN l.ChieuDaiCat ELSE 0 END AS total FROM LichSuCat l JOIN TonCuonLe t ON t.id=l.TonCuonLe_ID WHERE l.id=900001')[0]['total'];
    eq($scopedTotal(),500,'B5 independent scoped oracle before export');
    $result=$svc->confirm($in,F::ID)['item'];eq([$result['exported'],$result['exported_by']],[true,'b4_qa_wh1'],'confirm cut');
    eq($scopedTotal(),300,'B5 independent scoped oracle after export');
    $after=rows('SELECT * FROM LichSuCat WHERE id=?',[F::ID])[0];eq($after['GhiChuXuatKho'],null,'note always NULL');eq($after['GhiChu'],$h1[0]['GhiChu'],'old GhiChu unchanged');
    foreach(['FlgXuatKho','NguoiXacNhanXuat','ThoiGianXuatKho','GhiChuXuatKho'] as $k){unset($after[$k],$h1[0][$k]);}eq($after,$h1[0],'cut changes only four fields');
    reject(fn()=>$svc->confirm($in,900002),'EXPORT_ALREADY_DONE','repeat denied');eq(rows('SELECT GhiChuXuatKho FROM LichSuCat WHERE id=900001')[0]['GhiChuXuatKho'],null,'repeat note unchanged');
    $recovered=$svc->recoveryStatus($in,900002);eq([$recovered['state'],$recovered['item']['exported_by']],['EXPORTED','b4_qa_wh1'],'recover actual actor not requester');
    eq($svc->confirm(identity(F::WHOLE_QR,$whole,' '),900002)['item']['exported_by'],'b4_qa_wh2','whole confirms independently');eq(rows('SELECT GhiChuXuatKho FROM LichSuLayCuon WHERE id=900001')[0]['GhiChuXuatKho'],null,'whole blank note');
    $db->exec("CREATE TRIGGER b4_test_fail BEFORE UPDATE OF FlgXuatKho ON LichSuCat WHEN NEW.id=900002 BEGIN SELECT RAISE(ABORT,'TEST_FAIL'); END");
    try{$svc->confirm(identity(F::LAST_QR,$last),F::ID);throw new RuntimeException('Expected DB failure');}catch(PDOException $e){eq(str_contains($e->getMessage(),'TEST_FAIL'),true,'failure injection');}
    $db->exec('DROP TRIGGER b4_test_fail');eq(rows('SELECT FlgXuatKho,NguoiXacNhanXuat,ThoiGianXuatKho,GhiChuXuatKho FROM LichSuCat WHERE id=900002')[0],['FlgXuatKho'=>0,'NguoiXacNhanXuat'=>null,'ThoiGianXuatKho'=>null,'GhiChuXuatKho'=>null],'rollback all metadata');
    eq($svc->confirm(identity(F::LAST_QR,$last),F::ID)['item']['exported'],true,'export HET last cut');
    eq(sourceRows(),$old,'confirm no B3/source/plan writes');
    $summary=$svc->summary(F::ID,F::ID);eq([$summary['executed_count'],$summary['exported_count'],$summary['pending_count']],[3,3,0],'progress all exported');eq($svc->plans('B4_QA_',F::ID),[],'completed plan hidden but summary available');
    $db->exec('UPDATE KeHoach SET NguoiNhan=\'Changed\' WHERE id=900001');eq($svc->recoveryStatus($in,F::ID)['state'],'MISMATCH','recovery mismatch holds');
    eq(hash_file('sha256',$source),$hash,'source input unchanged');echo "B4 STANDALONE PASS\n";
} finally {unset($repo,$access,$svc,$tx,$db);unlink($tmp);}
}
