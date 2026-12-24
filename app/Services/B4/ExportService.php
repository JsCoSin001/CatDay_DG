<?php
namespace App\Services\B4;

use App\Repositories\B4\ExportRepository;
use App\Support\B3\B3Exception;
use App\Support\B3\B3Transaction;
use Illuminate\Support\Facades\DB;

final class ExportService
{
    public function __construct(private ExportRepository $repo,private ExportAccess $access,private ExportQrCodec $codec,private B3Transaction $tx) {}
    private function error(string $code,string $message,int $status=409): never {throw B3Exception::make($code,$message,$status);}
    /** Từ khóa "all" lấy toàn bộ kế hoạch còn chờ xuất. */
    public function plans(string $q,int $actorId): array {return $this->tx->run(function()use($q,$actorId){$this->access->assertAllowed($actorId);return $this->repo->summaries($q,strcasecmp(trim($q),'all')===0);});}
    public function summary(int $planId,int $actorId): array {return $this->tx->run(function()use($planId,$actorId){$this->access->assertAllowed($actorId);return $this->repo->summary($planId);});}
    private function find(int $planId,string $raw): array
    {
        $p=$this->codec->parse($raw);
        $item=$p['kind']==='chan'?$this->repo->wholeByRawQr($p['raw_qr']):$this->repo->candidate('le',$p['history_id']);
        if(!$item)$this->error('EXPORT_NOT_FOUND','Không tìm thấy kiện đã thực hiện.',404);
        if($item['_status']!=='ACTIVE')$this->error('EXPORT_NOT_ELIGIBLE','Kế hoạch không còn hiệu lực.');
        if($item['plan_id']!==$planId)$this->error('EXPORT_WRONG_PLAN','Kiện không thuộc kế hoạch đã chọn.');
        if($p['kind']==='le')foreach(['product_code','length_m','start_marker','end_marker','source_id','plan_code'] as $k)if($item[$k]!==$p[$k])$this->error('EXPORT_STALE','Thông tin QR không khớp lịch sử. Kiểm tra và thay tem.');
        if($p['kind']==='chan' && ($item['_raw']!==$p['raw_qr']||$item['length_m']!==$p['length_m']))$this->error('EXPORT_STALE','Thông tin cuộn không khớp lịch sử.');
        return $item;
    }
    // revision: số phiên bản B3PhienBanDuLieu của nguồn (SOURCE:) hoặc cuộn lẻ (REEL:) lúc quét; C# xác nhận/hủy xuất cũng làm tăng số này.
    private function snapshot(array $item,string $raw,int $revision): string
    {
        $tuple=[];foreach(['kind','history_id','plan_id','plan_code','customer','product_id','product_code','product_name','length_m','start_marker','end_marker','source_id','source_code','performed_by','performed_at','planned_length_m'] as $k)$tuple[]=$item[$k];
        $tuple[]=trim($raw);$tuple[]=$revision;$key=(string)config('app.key');if($key==='')throw new \RuntimeException('Missing application key');
        return hash_hmac('sha256',json_encode($tuple,JSON_THROW_ON_ERROR|JSON_UNESCAPED_UNICODE|JSON_UNESCAPED_SLASHES),$key);
    }
    private function publicItem(array $i): array {unset($i['_raw'],$i['_status']);return $i;}
    public function resolve(int $planId,string $raw,int $actorId): array
    {
        return $this->tx->run(function()use($planId,$raw,$actorId){$this->access->assertAllowed($actorId);$i=$this->find($planId,$raw);if($i['exported'])$this->error('EXPORT_ALREADY_DONE','Kiện này đã xuất kho.');return ['item'=>$this->publicItem($i),'snapshot'=>$this->snapshot($i,$raw,$i['revision'])];});
    }
    /** Không còn ghi chú khi xuất kho (GhiChuXuatKho luôn NULL): thiếu, null hoặc chỉ khoảng trắng thì bỏ qua; có chữ thì từ chối. */
    public static function rejectNote(mixed $n): void
    {
        if($n===null)return;
        if(is_string($n)&&preg_match('//u',$n)&&preg_replace('/^[\s\p{Z}]+|[\s\p{Z}]+$/u','',$n)==='')return;
        throw B3Exception::make('EXPORT_NOTE_NOT_ALLOWED','Không còn nhập ghi chú khi xuất kho.',422);
    }
    // doiPhienBanHienTai: xác nhận đòi phiên bản hiện tại bằng phiên bản lúc quét; khôi phục thì không (chính lần xác nhận làm tăng phiên bản).
    private function identity(array $in,bool $doiPhienBanHienTai): array
    {
        $i=$this->find($in['plan_id'],$in['raw_qr']);
        if($i['kind']!==$in['kind']||$i['history_id']!==$in['history_id']||!hash_equals($this->snapshot($i,$in['raw_qr'],$in['revision']),$in['snapshot']))$this->error('EXPORT_STALE','Dữ liệu đã thay đổi. Vui lòng quét lại.');
        // Kiện đã xuất thì để confirm báo EXPORT_ALREADY_DONE (lần xác nhận trước đã làm tăng phiên bản).
        if($doiPhienBanHienTai && !$i['exported'] && $in['revision']!==$i['revision'])$this->error('EXPORT_STALE','Dữ liệu đã thay đổi. Vui lòng quét lại.');
        return $i;
    }
    public function confirm(array $input,int $actorId): array
    {
        $attempted=false;
        try {
            self::rejectNote($input['note']??null);
            return $this->tx->run(function()use($input,$actorId,&$attempted){
                $this->access->assertAllowed($actorId);
                $i=$this->identity($input,true);
                if($i['exported'])$this->error('EXPORT_ALREADY_DONE','Kiện này đã xuất kho.');
                if($i['length_mismatch'] && ($input['length_diff_acknowledged']??false)!==true)$this->error('EXPORT_LENGTH_CONFIRM_REQUIRED','Chiều dài thực tế khác kế hoạch. Cần xác nhận trước khi xuất.');
                $actor=$this->access->username($actorId);
                if(!is_string($actor)||trim($actor)==='')$this->error('EXPORT_FORBIDDEN','Không có quyền xác nhận xuất.',403);
                $time=gmdate('Y-m-d\TH:i:s\Z');
                $attempted=true;
                if($this->repo->markExported($i['kind'],$i['history_id'],$actor,$time)!==1)$this->error('EXPORT_STALE','Không thể xác nhận kiện.');
                $i['exported']=true;$i['exported_by']=$actor;$i['exported_at']=$time;
                return ['item'=>$this->publicItem($i)];
            });
        }catch(B3Exception $e){
            if(!$attempted && $e->errorCode!=='DATABASE_BUSY') throw new ExportRejected($e);
            throw $e;
        }
    }
    public function recoveryStatus(array $identity,int $actorId): array
    {
        return $this->tx->run(function()use($identity,$actorId){
            $this->access->assertAllowed($actorId);
            try{$i=$this->identity($identity,false);}catch(B3Exception $e){
                if($e->errorCode==='EXPORT_NOT_FOUND')return ['state'=>'NOT_FOUND'];
                if(in_array($e->errorCode,['EXPORT_STALE','EXPORT_WRONG_PLAN','EXPORT_NOT_ELIGIBLE','EXPORT_DATA_INVALID','EXPORT_QR_INVALID'],true))return ['state'=>'MISMATCH'];
                throw $e;
            }
            return ['state'=>$i['exported']?'EXPORTED':'NOT_EXPORTED','item'=>$this->publicItem($i)];
        });
    }
}
