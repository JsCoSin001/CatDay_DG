<?php
namespace App\Http\Controllers\B3;

use App\Http\Controllers\Controller;
use App\Repositories\B3\SimplePlanRepository;
use App\Services\B3\ExcelOrderService;
use App\Services\B3\SimplePlanRules as Rules;
use App\Services\B3\SimplePlanService;
use App\Support\B3\B3Transaction;
use Illuminate\Contracts\Encryption\DecryptException;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Crypt;
use Illuminate\Support\Facades\DB;

final class SimplePlanController extends Controller
{
    private function repo():SimplePlanRepository{return new SimplePlanRepository(DB::connection()->getPdo());}
    private function authorizePlanner(Request $request):SimplePlanRepository
    {
        $repo=$this->repo();
        if(!$request->user()||!$repo->canPlan((int)$request->user()->user_id))Rules::fail('Chỉ Admin hoặc Wh được lập kế hoạch.','PLAN_FORBIDDEN',403);
        return $repo;
    }
    private function response(array $data){return response()->json(['success'=>true]+$data)->header('Cache-Control','no-store');}
    public function page(Request $request)
    {
        if(!$request->user()||!$request->user()->is_active)return redirect('/');
        if(!$this->repo()->canPlan((int)$request->user()->user_id))abort(403,'Bạn không có quyền lập kế hoạch.');
        return response()->view('simple-plan')->header('Cache-Control','no-store');
    }
    public function import(Request $request,ExcelOrderService $excel)
    {
        $repo=$this->authorizePlanner($request);$file=$request->file('file');
        if(!$file instanceof \Illuminate\Http\UploadedFile || !$file->isValid() || strtolower($file->getClientOriginalExtension())!=='xlsx')Rules::fail('Vui lòng chọn file .xlsx hợp lệ (tối đa 8 MB).','EXCEL_INVALID');
        $order=$repo->resolveOrder($excel->read($file->getRealPath()));
        // No Excel in DB, files or Laravel sessions; the browser holds only an authenticated encrypted token.
        $token=Crypt::encryptString(json_encode(['order'=>$order,'user'=>(int)$request->user()->user_id,'session'=>hash('sha256',$request->session()->getId()),'expires'=>time()+7200],JSON_THROW_ON_ERROR));
        return $this->response(['order'=>$order,'token'=>$token,'workers'=>$repo->workers()]);
    }
    private function order(Request $request):array
    {
        $token=$request->input('token');
        if(!is_string($token)||strlen($token)>4*1024*1024)Rules::fail('Phiên Excel không hợp lệ. Hãy nhập lại file.','IMPORT_EXPIRED',409);
        try{$data=json_decode(Crypt::decryptString($token),true,512,JSON_THROW_ON_ERROR);}
        catch(DecryptException|\JsonException $e){Rules::fail('Phiên Excel không hợp lệ. Hãy nhập lại file.','IMPORT_EXPIRED',409);}
        if(!is_array($data)||($data['user']??null)!==(int)$request->user()->user_id||($data['session']??null)!==hash('sha256',$request->session()->getId())||($data['expires']??0)<time()||!is_array($data['order']??null))Rules::fail('Phiên Excel đã hết hạn. Hãy nhập lại file.','IMPORT_EXPIRED',409);
        return $data['order'];
    }
    public function status(Request $request)
    {
        $repo=$this->authorizePlanner($request);$order=$this->order($request);
        return $this->response($repo->orderStatus($order['order'])+['workers'=>$repo->workers()]);
    }
    public function details(Request $request)
    {
        $repo=$this->authorizePlanner($request);$order=$this->order($request);
        return $this->response(['plans'=>$repo->details($order['order'])]);
    }
    public function inventory(Request $request)
    {
        $repo=$this->authorizePlanner($request);$order=$repo->resolveOrder($this->order($request));
        $row=Rules::integer($request->input('row'));$map=array_column($order['rows'],null,'row');
        if(!isset($map[$row]))Rules::fail('Dòng Excel không hợp lệ.');
        // Read a coherent snapshot, same SQLite connection; lock only for this short query.
        $stock=(new B3Transaction())->run(fn()=>$repo->inventory($map[$row]['product_id']));
        return $this->response(['stock'=>$stock,'product'=>$map[$row]]);
    }
    public function save(Request $request)
    {
        $this->authorizePlanner($request);$order=$this->order($request);$body=$request->only(['suffix','worker_id','note','acknowledged','rows']);
        $user=(int)$request->user()->user_id;
        $result=(new B3Transaction())->run(fn()=>(new SimplePlanService($this->repo()))->create($order,$body,$user));
        return $this->response(['plan'=>$result]);
    }
}
