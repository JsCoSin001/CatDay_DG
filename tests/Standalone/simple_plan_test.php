<?php
// php tests/Standalone/simple_plan_test.php [database-copy-or-original-readonly-input] [rows.json]
require __DIR__.'/../../app/Support/B3/B3Exception.php';
foreach (['SimplePlanRules','ExcelOrderService','SimplePlanService'] as $class) {
    $file=__DIR__.'/../../app/Services/B3/'.$class.'.php';
    if (is_file($file)) require $file;
}
use App\Services\B3\SimplePlanRules as Rules;
use App\Services\B3\ExcelOrderService as Excel;
use App\Support\B3\B3Exception;
function eq($actual,$expected,$name){if($actual!==$expected) throw new RuntimeException($name.': '.json_encode($actual).' != '.json_encode($expected));echo "PASS $name\n";}
function rejects(callable $f,string $name){try{$f();}catch(B3Exception $e){echo "PASS $name ({$e->errorCode})\n";return;}throw new RuntimeException("FAIL $name");}
if(!class_exists(Rules::class)) {fwrite(STDERR,"FAIL: SimplePlanRules chưa có\n");exit(1);}
eq(Rules::cuts('100; 200;'),[100,200],'parser B2');
foreach(['100;;200','100,200','100.5','100;0','-1','2147483648'] as $v) rejects(fn()=>Rules::cuts($v),'reject '.$v);
eq(Rules::nextSuffix('KH_1',['KH_1','KH_1_01','KH_1_05','KH_12_99','KH_1_A']),6,'literal suffix');
eq(Rules::code('KH_1','06',6),'KH_1_06','suffix formatting');
rejects(fn()=>Rules::code('KH_1','5',6),'suffix too small');
$rows=[6=>['C'=>'Số đơn hàng','D'=>'Đối tượng công nợ','G'=>'[Vật tư hàng hóa]-->Mã','H'=>'Vật tư hàng hóa','I'=>'[Vật tư hàng hóa]-->Đvt','J'=>'Số lượng'],8=>['C'=>'KH1','D'=>'A','G'=>'SP1','I'=>'mét','J'=>'1000'],9=>['C'=>'KH1','D'=>'A','G'=>'SP1','I'=>'mét','J'=>'300']];
$order=Excel::normalizeRows($rows);
eq(array_column($order['rows'],'row'),[8,9],'duplicate material retained');
eq($order['order'],'KH1','order');
$bad=$rows;$bad[9]['C']='KH2';rejects(fn()=>Excel::normalizeRows($bad),'one order only');
$bad=$rows;$bad[9]['J']='1.5';rejects(fn()=>Excel::normalizeRows($bad),'fractional quantity rejected');
if(isset($argv[2]) && $argv[2]!=='-') { $sample=Excel::normalizeRows(json_decode(file_get_contents($argv[2]),true)); eq(array_column($sample['rows'],'quantity'),[1461,373,536],'actual Excel extracted rows'); }
if(isset($argv[3])) {
    if(class_exists(ZipArchive::class)&&class_exists(DOMDocument::class)) {
        $real=(new Excel())->read($argv[3]);eq(array_column($real['rows'],'quantity'),[1461,373,536],'native XLSX read');
    }else echo "SKIP native XLSX reader: PHP zip/dom missing\n";
}
