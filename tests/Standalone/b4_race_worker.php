<?php
namespace Illuminate\Support\Facades {
    final class DB {
        public static \PDO $pdo;
        public static function connection(){return new class{function getPdo(){return DB::$pdo;}};}
    }
}
namespace {
use App\Repositories\B4\ExportRepository;
use App\Services\B4\{ExportAccess,ExportQrCodec,ExportService};
use App\Support\B3\{B3Exception,B3Transaction};
use Tests\Support\B4Fixture as F;
use Illuminate\Support\Facades\DB;
function config($k,$d=null){return $k==='app.key'?'race-test-key':$d;}
$root=dirname(__DIR__,2);
foreach(['app/Support/B3/B3Exception.php','app/Support/B3/B3Transaction.php','app/Repositories/B4/ExportRepository.php','app/Services/B4/ExportAccess.php','app/Services/B4/ExportQrCodec.php','app/Services/B4/ExportRejected.php','app/Services/B4/ExportService.php','tests/Support/B4Fixture.php','tests/Standalone/TestSqlite.php'] as $f)require $root.'/'.$f;
[$self,$mode,$dir,$token,$slot]=$argv+[4=>''];
$dir=realpath($dir);if(!$dir || !str_starts_with(basename($dir),'catday_b4_race_') || !is_file($dir.'/marker') || !hash_equals(trim(file_get_contents($dir.'/marker')),$token))throw new RuntimeException('Disposable test directory required');
$dbpath=$dir.'/test.db';if(!is_file($dbpath)||is_link($dbpath))throw new RuntimeException('Disposable DB required');
$db=in_array('sqlite',PDO::getAvailableDrivers(),true)?new PDO('sqlite:'.$dbpath):new TestSqlite($dbpath);DB::$pdo=$db;
$s=$db->prepare('PRAGMA database_list');$s->execute();$list=$s->fetchAll(PDO::FETCH_ASSOC);if(realpath($list[0]['file']??'')!==realpath($dbpath))throw new RuntimeException('DB path mismatch');
$db->exec('PRAGMA foreign_keys=ON');$tx=new B3Transaction();
if($mode==='setup'){
 foreach(explode(';',preg_replace('/^--.*$/m','',file_get_contents($root.'/database/sql/Migration_B4_20261208.sql')))as $stmt)if(trim($stmt)!=='')$db->exec($stmt);
 $tx->run(fn()=>F::insert($db));echo "SETUP PASS\n";exit;
}
if($mode!=='worker'||!in_array($slot,['a','b'],true))throw new RuntimeException('Invalid worker');
$actor=$slot==='a'?F::ID:F::OTHER;$svc=new ExportService(new ExportRepository($db),new ExportAccess($db),new ExportQrCodec(),$tx);
$r=$svc->resolve(F::ID,F::PART_QR,$actor);$payload=['kind'=>'le','history_id'=>F::ID,'plan_id'=>F::ID,'raw_qr'=>F::PART_QR,'snapshot'=>$r['snapshot'],'note'=>'race-'.$slot];
file_put_contents($dir.'/ready-'.$slot,json_encode(['pid'=>getmypid(),'db'=>$list[0]['file'],'snapshot'=>$r['snapshot']]));
$until=microtime(true)+20;while(!is_file($dir.'/go')){if(microtime(true)>$until)throw new RuntimeException('Barrier timeout');usleep(10000);}
$start=microtime(true);try{$v=$svc->confirm($payload,$actor);$result=['ok'=>true,'actor'=>$v['item']['exported_by']];}catch(B3Exception $e){$result=['ok'=>false,'code'=>$e->errorCode];}
echo json_encode($result+['pid'=>getmypid(),'start'=>$start,'end'=>microtime(true)],JSON_THROW_ON_ERROR)."\n";
}
