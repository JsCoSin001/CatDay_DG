<?php
namespace App\Http\Controllers\B4;
use App\Http\Controllers\Controller;
use App\Services\B4\ExportService;
use App\Services\B4\ExportRejected;
use App\Support\B3\B3Exception;
use Illuminate\Http\Request;
use Illuminate\Http\JsonResponse;

final class ExportController extends Controller
{
    public function __construct(private ExportService $service){}
    private function actor(Request $r): int {return (int)$r->user()->getAuthIdentifier();}
    private function response(Request $r,array $result): JsonResponse{return response()->json(['success'=>true]+$result)->header('Cache-Control','no-store');}
    private function validateBody(Request $r,bool $identity,bool $note=false): array
    {
        $a=$r->json()->all();
        $keys=['plan_id','raw_qr'];if($identity)$keys=array_merge($keys,['kind','history_id','snapshot','revision']);if($note)array_push($keys,'note','length_diff_acknowledged');
        if(array_diff(array_keys($a),$keys)||!is_int($a['plan_id']??null)||$a['plan_id']<=0||!is_string($a['raw_qr']??null)||($identity&&(!in_array($a['kind']??null,['chan','le'],true)||!is_int($a['history_id']??null)||$a['history_id']<=0||!is_string($a['snapshot']??null)||!preg_match('/^[a-f0-9]{64}$/D',$a['snapshot']))))throw B3Exception::make('EXPORT_QR_INVALID','Yêu cầu xác nhận không hợp lệ.',422);
        if($identity&&(!is_int($a['revision']??null)||$a['revision']<0))throw B3Exception::make('EXPORT_QR_INVALID','Yêu cầu xác nhận không hợp lệ.',422);
        if($note&&!is_bool($a['length_diff_acknowledged']??false))throw B3Exception::make('EXPORT_QR_INVALID','Yêu cầu xác nhận không hợp lệ.',422);
        if($note)ExportService::rejectNote($a['note']??null);
        return $a;
    }
    public function plans(Request $r): JsonResponse
    {
        $q=$r->query('q','');if(!is_string($q)||strlen($q)>2000)throw B3Exception::make('EXPORT_QR_INVALID','Từ khóa không hợp lệ.',422);
        $rows=$this->service->plans($q,$this->actor($r));
        return $this->response($r,['plans'=>array_values(array_filter($rows,fn($row)=>!isset($row['error_code']))),'invalid_plan_ids'=>array_values(array_map(fn($row)=>$row['plan_id'],array_filter($rows,fn($row)=>isset($row['error_code']))))]);
    }
    public function summary(Request $r,string $id): JsonResponse
    {return $this->response($r,['summary'=>$this->service->summary(\App\Services\B4\ExportQrCodec::number($id,true),$this->actor($r))]);}
    public function resolve(Request $r): JsonResponse
    {$a=$this->validateBody($r,false);return $this->response($r,$this->service->resolve($a['plan_id'],$a['raw_qr'],$this->actor($r)));}
    public function confirm(Request $r): JsonResponse
    {try{$a=$this->validateBody($r,true,true);}catch(B3Exception $e){throw new ExportRejected($e);}return $this->response($r,$this->service->confirm($a,$this->actor($r)));}
    public function recovery(Request $r): JsonResponse
    {return $this->response($r,$this->service->recoveryStatus($this->validateBody($r,true),$this->actor($r)));}
}
