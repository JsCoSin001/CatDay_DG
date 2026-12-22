<?php
// Creates a temporary copy: never writes to the supplied database.
require __DIR__.'/simple_plan_test.php';
require __DIR__.'/TestSqlite.php';
use App\Repositories\B3\SimplePlanRepository;
use App\Services\B3\SimplePlanService;
if(!is_file(__DIR__.'/../../app/Repositories/B3/SimplePlanRepository.php')){fwrite(STDERR,"FAIL: repository chưa có\n");exit(1);}
require __DIR__.'/../../app/Services/TonKho/TonKhoCoDau.php';
require __DIR__.'/../../app/Repositories/B3/SimplePlanRepository.php';
if(!isset($argv[1]))throw new RuntimeException('Specify input database path.');
$tmp=tempnam(sys_get_temp_dir(),'catplan_');copy($argv[1],$tmp);
$db=in_array('sqlite',PDO::getAvailableDrivers(),true)?new PDO('sqlite:'.$tmp):new TestSqlite($tmp);
$db->exec('PRAGMA foreign_keys=ON');
$repo=new SimplePlanRepository($db);$svc=new SimplePlanService($repo);
function atomic($db,$f){$db->exec('BEGIN IMMEDIATE');try{$v=$f();$db->exec('COMMIT');return $v;}catch(Throwable $e){$db->exec('ROLLBACK');throw $e;}}
function query($db,$sql,$p=[]){$s=$db->prepare($sql);$s->execute($p);return $s->fetchAll(PDO::FETCH_ASSOC);}
try{
 $before=[];foreach(['TonCuonLe','TTCuonDay','LichSuLayCuon','LichSuCat','B3QrSuDung','B3ThaoTac'] as $t)$before[$t]=query($db,"select * from $t");
 eq($repo->canPlan(25),true,'admin allowed');eq($repo->canPlan(32),true,'Wh allowed');eq($repo->canPlan(58),false,'worker denied');
 eq(array_column($repo->workers(),'user_id'),[58,60],'workers');
 $order=$repo->resolveOrder(['order'=>'TEST_KH_%','recipient'=>'Test','rows'=>[['row'=>8,'code'=>'TP.30307900','name'=>'','quantity'=>100],['row'=>9,'code'=>'TP.30307900','name'=>'','quantity'=>100],['row'=>10,'code'=>query($db,'select Ma from DanhSachMaSP where id=5322')[0]['Ma'],'name'=>'','quantity'=>1]]]);
 $p=$repo->inventory(4526);$reel=array_values(array_filter($p['partial'],fn($r)=>$r['available']>=500))[0];
 $f=$repo->inventory(5322)['full'][0];
 $body=['suffix'=>'01','worker_id'=>58,'acknowledged'=>false,'note'=>'test','rows'=>[
 ['row'=>8,'full'=>[],'partial'=>[['id'=>$reel['id'],'snapshot'=>$reel['snapshot'],'cuts'=>'100;200']]],
 ['row'=>9,'full'=>[],'partial'=>[['id'=>$reel['id'],'snapshot'=>$reel['snapshot'],'cuts'=>'100']]],
 ['row'=>10,'full'=>[['length'=>$f['length'],'snapshot'=>$f['snapshot'],'whole'=>'2','groups'=>['20;30','10']]],'partial'=>[]]
 ]];
 $bad=$body;$bad['worker_id']=25;rejects(fn()=>atomic($db,fn()=>$svc->create($order,$bad,25)),'invalid worker');
 rejects(fn()=>atomic($db,fn()=>$svc->create($order,$body,58)),'invalid planner');
 $bad=$body;$bad['rows'][1]['partial'][0]['cuts']=(string)$reel['available'];rejects(fn()=>atomic($db,fn()=>$svc->create($order,$bad,25)),'duplicate row aggregate oversubscription');
 $bad=$body;$bad['rows'][2]['full'][0]['groups']=[(string)$f['length']];rejects(fn()=>atomic($db,fn()=>$svc->create($order,$bad,25)),'full cut sum must be smaller');
 $bad=$body;$bad['rows'][2]['full'][0]['snapshot']='wrong';rejects(fn()=>atomic($db,fn()=>$svc->create($order,$bad,25)),'stale snapshot');
 eq($repo->matchingPlans($order['order']),[],'no partial save');
 $db->exec("CREATE TRIGGER test_forced_rollback BEFORE INSERT ON KeHoachCatChiTiet BEGIN SELECT RAISE(ABORT,'TEST_FORCED_FAILURE'); END");
 try { atomic($db,fn()=>$svc->create($order,$body,25));throw new RuntimeException('Expected insert failure'); }
 catch(PDOException $e){if(!str_contains($e->getMessage(),'TEST_FORCED_FAILURE'))throw $e;echo "PASS rollback after DB write failure\n";}
 $db->exec('DROP TRIGGER test_forced_rollback');
 eq($repo->matchingPlans($order['order']),[],'header rolled back');
 $bad=$body;$bad['rows'][0]['row']=999;rejects(fn()=>atomic($db,fn()=>$svc->create($order,$bad,25)),'forged Excel row');
 $bad=$body;$bad['rows'][0]['partial'][0]['id']=99999999;rejects(fn()=>atomic($db,fn()=>$svc->create($order,$bad,25)),'forged source');

 $res=atomic($db,fn()=>$svc->create($order,$body,25));eq($res['code'],'TEST_KH_%_01','saved code');
 eq($res['row_totals'],[8=>300,9=>100,10=>2*$f['length']+60],'per-row totals');
 $id=$res['id'];eq(count(query($db,'select * from KeHoachHang where KeHoach_ID=?',[$id])),2,'unique product rows');
 eq(array_column(query($db,'select d.ChieuDaiCanCat from KeHoachCatChiTiet d join KeHoachCatNhom n on n.id=d.KeHoachCatNhom_ID join KeHoachHang h on h.id=n.KeHoachHang_ID where h.KeHoach_ID=? and n.TonCuonLe_ID=? order by d.id',[$id,$reel['id']]),'ChieuDaiCanCat'),[100,200,100],'preserve cuts');
 eq($repo->inventory(4526)['partial'][array_search($reel['id'],array_column($repo->inventory(4526)['partial'],'id'))]['reserved'],$reel['reserved']+400,'partial reservation');
 $f2=array_values(array_filter($repo->inventory(5322)['full'],fn($r)=>$r['length']===$f['length']))[0];eq($f2['reserved'],$f['reserved']+4,'full reservation');
 rejects(fn()=>atomic($db,fn()=>$svc->create($order,$body,25)),'repeat save rejected');
 $bad=$body;$bad['suffix']='02';$bad['acknowledged']=true;rejects(fn()=>atomic($db,fn()=>$svc->create($order,$bad,25)),'other plan changed stock');
 $body['suffix']='02';$body['acknowledged']=true;$body['worker_id']=60;$body['rows']=[['row'=>8,'full'=>[],'partial'=>[['id'=>$reel['id'],'snapshot'=>array_values(array_filter($repo->inventory(4526)['partial'],fn($r)=>$r['id']===$reel['id']))[0]['snapshot'],'cuts'=>'1']]]];
 eq(atomic($db,fn()=>$svc->create($order,$body,25))['code'],'TEST_KH_%_02','second worker');
 eq(count($repo->details($order['order'])),2,'read existing plans');
 foreach($before as $t=>$rows)eq(query($db,"select * from $t"),$rows,"unchanged $t");
 echo "DB CORE PASS\n";
}finally{unset($repo,$svc,$db);unlink($tmp);}
