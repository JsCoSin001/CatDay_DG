<?php
namespace App\Services\B3;

use App\Repositories\B3\SimplePlanRepository;
use App\Services\B3\SimplePlanRules as Rules;

final class SimplePlanService
{
    public function __construct(private SimplePlanRepository $repo){}
    /** Must be called under B3Transaction::run (BEGIN IMMEDIATE), using its PDO connection. */
    public function create(array $order,array $body,int $creator):array
    {
        if(!$this->repo->canPlan($creator))Rules::fail('Bạn không có quyền lập kế hoạch.','PLAN_FORBIDDEN',403);
        // Re-resolve the immutable source codes to detect catalog changes since import.
        $order=$this->repo->resolveOrder($order);
        $worker=Rules::integer($body['worker_id']??null);
        if(!in_array($worker,array_map('intval',array_column($this->repo->workers(),'user_id')),true))Rules::fail('Người cắt phải là tài khoản Worker_WH đang hoạt động.');
        $status=$this->repo->orderStatus($order['order']);
        $code=Rules::code($order['order'],$body['suffix']??null,$status['minimum']);
        if($status['existing'] && ($body['acknowledged']??false)!==true)Rules::fail('Đơn hàng đã có kế hoạch. Vui lòng xem cảnh báo và xác nhận tiếp tục.','PLAN_EXISTS',409);
        $note=$body['note']??'';
        if(!is_string($note)||strlen($note)>4000)Rules::fail('Ghi chú quá dài hoặc không hợp lệ.');
        $sourceRows=array_column($order['rows'],null,'row');
        $draft=$body['rows']??null;
        if(!is_array($draft)||!array_is_list($draft)||count($draft)>count($sourceRows))Rules::fail('Danh sách dòng kế hoạch không hợp lệ.');
        $agg=[];$inventory=[];$seen=[];$totals=[];$segments=0;
        foreach($draft as $row){
            if(!is_array($row))Rules::fail('Dòng kế hoạch không hợp lệ.');
            $n=Rules::integer($row['row']??null);if(isset($seen[$n])||!isset($sourceRows[$n]))Rules::fail('Dòng Excel không hợp lệ hoặc bị gửi trùng.');$seen[$n]=true;
            $pid=$sourceRows[$n]['product_id'];$totals[$n]=0;
            $full=$row['full']??[];$partial=$row['partial']??[];
            if(!is_array($full)||!array_is_list($full)||!is_array($partial)||!array_is_list($partial)||count($full)+count($partial)>3000)Rules::fail('Danh sách nguồn dây không hợp lệ.');
            if(!$full&&!$partial)continue;
            if(!isset($inventory[$pid])){$stock=$this->repo->inventory($pid);$inventory[$pid]=['full'=>array_column($stock['full'],null,'length'),'partial'=>array_column($stock['partial'],null,'id')];}
            $stock=$inventory[$pid];$seenSources=[];
            foreach($full as $r){
                if(!is_array($r))Rules::fail('Nguồn cuộn chẵn không hợp lệ.');
                $l=Rules::integer($r['length']??null);$whole=Rules::integer($r['whole']??0,0);
                $groups=$r['groups']??[];
                if(!is_array($groups)||!array_is_list($groups)||count($groups)>2000)Rules::fail('Nhóm cắt không hợp lệ.');
                if(isset($seenSources['F'.$l]))Rules::fail('Quy cách bị khai báo hai lần trên cùng dòng.');$seenSources['F'.$l]=true;
                $parsed=[];foreach($groups as $g){$cuts=Rules::cuts($g);if(!$cuts)continue;if(array_sum($cuts)>=$l)Rules::fail('Tổng chiều dài nhóm cắt phải nhỏ hơn chiều dài một cuộn; nếu bằng hãy chọn lấy nguyên.');$parsed[]=$cuts;$segments+=count($cuts);}
                if(!$whole&&!$parsed)continue;
                $this->assertSnapshot($stock['full'][$l]??null,$r['snapshot']??null);
                $a=&$agg[$pid]['full'][$l];$a??=['whole'=>0,'groups'=>[]];$a['whole']+=$whole;array_push($a['groups'],...$parsed);
                if($a['whole']+count($a['groups'])>$stock['full'][$l]['available']&&$stock['full'][$l]['has_conflict'])Rules::fail("Dòng $n: quy cách $l m đang mâu thuẫn chuyển lẻ, không công bố số tồn. ".implode(' ',$stock['full'][$l]['warnings']),'STOCK_INSUFFICIENT',409);
                if($a['whole']+count($a['groups'])>$stock['full'][$l]['available']||$a['whole']>Rules::MAX)Rules::fail("Dòng $n: số cuộn khả dụng quy cách $l m không đủ.",'STOCK_INSUFFICIENT',409);
                $totals[$n]+=$whole*$l+array_sum(array_map('array_sum',$parsed));unset($a);
            }
            foreach($partial as $r){
                if(!is_array($r))Rules::fail('Nguồn cuộn lẻ không hợp lệ.');
                $id=Rules::integer($r['id']??null);
                if(isset($seenSources['P'.$id]))Rules::fail('Cuộn lẻ bị khai báo hai lần trên cùng dòng.');$seenSources['P'.$id]=true;
                $cuts=Rules::cuts($r['cuts']??'');if(!$cuts)continue;$segments+=count($cuts);
                $this->assertSnapshot($stock['partial'][$id]??null,$r['snapshot']??null);
                $a=&$agg[$pid]['partial'][$id];$a??=[];array_push($a,...$cuts);
                if(array_sum($a)>$stock['partial'][$id]['available']||array_sum($a)>Rules::MAX)Rules::fail("Dòng $n: chiều dài khả dụng cuộn {$stock['partial'][$id]['lot']} không đủ.",'STOCK_INSUFFICIENT',409);
                $totals[$n]+=array_sum($cuts);unset($a);
            }
            if($segments>20000||$totals[$n]>Rules::MAX)Rules::fail('Kế hoạch quá lớn.');
        }
        if(!$agg)Rules::fail('Kế hoạch mới phải có ít nhất một nội dung lấy/cắt.');
        $id=$this->repo->insertPlan($code,$order['recipient'],$note,$this->repo->creator($creator),$worker);
        foreach($agg as $product=>$sources){
            $item=$this->repo->insertItem($id,$product);
            foreach($sources['full']??[] as $length=>$a){$qc=$this->repo->insertStandard($item,$length,$a['whole']);foreach($a['groups'] as $g)$this->repo->insertGroup($item,null,$qc,$g);}
            foreach($sources['partial']??[] as $partial=>$cuts)$this->repo->insertGroup($item,$partial,null,$cuts);
        }
        return ['id'=>$id,'code'=>$code,'worker_id'=>$worker,'row_totals'=>$totals,'total'=>array_sum($totals)];
    }
    private function assertSnapshot(?array $stock,mixed $snapshot):void
    {
        if(!$stock||!is_string($snapshot)||!hash_equals($stock['snapshot'],$snapshot))Rules::fail('Tồn kho hoặc đặt trước đã thay đổi. Hãy tải lại tồn kho và kiểm tra phương án.','STALE_STOCK',409);
    }
}
