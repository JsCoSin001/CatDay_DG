<?php
namespace Tests\Feature\B3;

use App\Models\User;
use App\Repositories\B3\SimplePlanRepository;
use App\Services\B3\SimplePlanService;
use App\Support\B3\B3Exception;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Tests\Support\CreatesFactoryFlowSchema;
use Tests\TestCase;
use ZipArchive;

/** Real Laravel HTTP integration test, intended to run on the deployment PHP runtime. */
class SimplePlanFeatureTest extends TestCase
{
    use CreatesFactoryFlowSchema;
    protected function setUp(): void
    {
        parent::setUp();
        config(['app.key'=>'base64:'.base64_encode(str_repeat('x',32))]);
        // The fixture drops all tables. Never allow this test to use a file-backed DB.
        $this->assertSame('sqlite', config('database.default'));
        $this->assertSame(':memory:', DB::connection()->getDatabaseName());
        $this->createFactoryFlowSchema();
        Schema::create('roles',function(Blueprint $t){$t->increments('role_id');$t->string('role_name');});
        Schema::create('user_roles',function(Blueprint $t){$t->integer('user_id');$t->integer('role_id');});
        Schema::table('DanhSachMaSP',fn(Blueprint $t)=>$t->integer('Active')->default(1));
        foreach(['KeHoach','KeHoachHang','KeHoachHangQuyCachCuonChan','KeHoachCatNhom','KeHoachCatChiTiet'] as $table)Schema::table($table,fn(Blueprint $t)=>$t->string('DateInsert')->nullable());
        Schema::table('KeHoachHang',fn(Blueprint $t)=>$t->string('GhiChu')->nullable());
        DB::table('roles')->insert([['role_id'=>1,'role_name'=>'Admin'],['role_id'=>2,'role_name'=>'Wh'],['role_id'=>3,'role_name'=>'Worker_WH']]);
        DB::table('users')->insert([['user_id'=>1,'username'=>'planner','password_hash'=>'x','is_active'=>1],['user_id'=>2,'username'=>'worker','password_hash'=>'x','is_active'=>1],['user_id'=>3,'username'=>'other','password_hash'=>'x','is_active'=>1]]);
        DB::table('user_roles')->insert([['user_id'=>1,'role_id'=>1],['user_id'=>2,'role_id'=>3]]);
        DB::table('DanhSachMaSP')->insert(['id'=>1,'Ma'=>'SP1','Ten'=>'Dây 1','DonVi'=>'M']);
        DB::table('TTThanhPham')->insert(['id'=>1,'DanhSachSP_ID'=>1,'MaBin'=>'BIN1','NhapKho'=>1,'Temp'=>0]);
        DB::table('TTNhapKhoTP')->insert(['id'=>1,'TTThanhPham_ID'=>1]);
        DB::table('TTCuonDay')->insert([['id'=>1,'ThongTinNhapKho_ID'=>1,'ChieuDai_1cuon'=>500,'SoCuon'=>5,'SoDau'=>null,'SoCuoi'=>null],['id'=>2,'ThongTinNhapKho_ID'=>1,'ChieuDai_1cuon'=>700,'SoCuon'=>1,'SoDau'=>0,'SoCuoi'=>700]]);
        DB::table('TonCuonLe')->insert(['id'=>1,'MaCuon'=>'LOT1','TTThanhPham_ID'=>1,'TTCuonDay_ID'=>2,'SoDau'=>0,'SoCuoi'=>700]);
    }
    private function user(int $id): User {return User::query()->findOrFail($id);}
    private function makeExcel():string
    {
        $file=tempnam(sys_get_temp_dir(),'plan_');$zip=new ZipArchive();$zip->open($file,ZipArchive::CREATE|ZipArchive::OVERWRITE);
        $zip->addFromString('xl/workbook.xml','<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Order" sheetId="1" r:id="rId1"/></sheets></workbook>');
        $zip->addFromString('xl/_rels/workbook.xml.rels','<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>');
        $cell=fn($ref,$value)=>'<c r="'.$ref.'" t="inlineStr"><is><t>'.htmlspecialchars($value,ENT_XML1,'UTF-8').'</t></is></c>';
        $xml='<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>';
        foreach([6=>['C'=>'Số đơn hàng','D'=>'Đối tượng công nợ','G'=>'[Vật tư hàng hóa]-->Mã','H'=>'Vật tư hàng hóa','I'=>'[Vật tư hàng hóa]-->Đvt','J'=>'Số lượng'],8=>['C'=>'KH1','D'=>'Khách hàng','G'=>'SP1','H'=>'Dây 1','I'=>'mét','J'=>'100'],9=>['C'=>'KH1','D'=>'Khách hàng','G'=>'SP1','H'=>'Dây 1','I'=>'mét','J'=>'200']] as $n=>$cols){$xml.='<row r="'.$n.'">';foreach($cols as $k=>$v)$xml.=$cell($k.$n,$v);$xml.='</row>';}
        $zip->addFromString('xl/worksheets/sheet1.xml',$xml.'</sheetData></worksheet>');$zip->close();return $file;
    }
    public function test_worker_and_other_cannot_create_or_read_plans():void
    {
        $this->actingAs($this->user(2))->getJson('/api/b3/session')->assertOk()->assertJsonPath('user.can_simple_plan',false);
        $this->get('/b3/simple-plan')->assertForbidden();
        foreach(['import','status','details','inventory','save'] as $endpoint)$this->postJson('/api/b3/simple-plan/'.$endpoint,[])->assertForbidden()->assertJsonPath('error_code','PLAN_FORBIDDEN');
    }
    public function test_real_upload_and_save_are_readable_by_existing_worker_plan_api():void
    {
        if(!class_exists(ZipArchive::class)||!class_exists(\DOMDocument::class))$this->markTestSkipped('PHP zip/dom required.');
        $this->actingAs($this->user(1));
        $this->getJson('/api/b3/session')->assertOk()->assertJsonPath('user.can_simple_plan',true);
        $this->get('/b3/simple-plan')->assertOk()->assertSee('Cuộn chẵn')->assertSee('Cuộn lẻ');
        $file=$this->makeExcel();
        try{$import=$this->withHeader('Accept','application/json')->post('/api/b3/simple-plan/import',['file'=>new UploadedFile($file,'test.xlsx','application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',null,true)])->assertOk();}
        finally{@unlink($file);}
        $data=$import->json();
        // Laravel's HTTP test client does not keep a browser cookie jar. Replay the
        // session cookie actually issued by import, including on JSON requests.
        // getCookie() decrypts it; withCookie() encrypts it for the next request.
        $cookieName=(string)config('session.cookie');
        $cookie=$import->getCookie($cookieName);
        $this->assertNotNull($cookie, 'Import must return a session cookie.');
        $sessionId=$cookie->getValue();
        $this->assertNotEmpty($sessionId);
        $this->withCredentials()->withCookie($cookieName,$sessionId);
        $token=$data['token'];$this->assertCount(2,$data['order']['rows']);
        $stock=$this->postJson('/api/b3/simple-plan/inventory',['token'=>$token,'row'=>8])->assertOk()->json('stock');
        $this->assertEquals(5,$stock['full'][0]['actual']);$this->assertEquals(700,$stock['partial'][0]['actual']);
        $payload=['token'=>$token,'suffix'=>'01','worker_id'=>2,'acknowledged'=>false,'note'=>'', 'rows'=>[
            ['row'=>8,'full'=>[['length'=>500,'whole'=>'1','groups'=>['100;50'],'snapshot'=>$stock['full'][0]['snapshot']]],'partial'=>[]],
            ['row'=>9,'full'=>[],'partial'=>[['id'=>1,'cuts'=>'200','snapshot'=>$stock['partial'][0]['snapshot']]]]
        ]];
        $res=$this->postJson('/api/b3/simple-plan/save',$payload)->assertOk()->assertJsonPath('plan.code','KH1_01')->assertJsonPath('plan.total',850)->json('plan');
        $this->assertDatabaseHas('KeHoach',['id'=>$res['id'],'MaKeHoach'=>'KH1_01','Users_id'=>2,'NguoiTao'=>'planner','NguoiNhan'=>'Khách hàng']);
        $this->assertDatabaseCount('KeHoachHang',1);$this->assertDatabaseCount('KeHoachCatNhom',2);$this->assertDatabaseCount('KeHoachCatChiTiet',3);$this->assertDatabaseCount('LichSuCat',0);$this->assertDatabaseCount('LichSuLayCuon',0);
        $this->postJson('/api/b3/simple-plan/save',$payload)->assertStatus(409);
        $this->postJson('/api/b3/simple-plan/status',['token'=>$token])->assertOk()->assertJsonPath('minimum',2);
        $this->postJson('/api/b3/simple-plan/details',['token'=>$token])->assertOk()->assertJsonPath('plans.0.MaKeHoach','KH1_01');
        // Same authorized user, different valid session ID: the token must still
        // be rejected. Keep the original security contract; do not bypass it.
        $otherSessionId=str_repeat($sessionId[0]==='a'?'b':'a',40);
        $this->withCookie($cookieName,$otherSessionId)
            ->postJson('/api/b3/simple-plan/status',['token'=>$token])
            ->assertStatus(409)->assertJsonPath('error_code','IMPORT_EXPIRED');
        $this->assertDatabaseCount('KeHoach',1);
        $this->withCookie($cookieName,$sessionId)
            ->postJson('/api/b3/simple-plan/status',['token'=>$token])
            ->assertOk()->assertJsonPath('minimum',2);
        $this->actingAs($this->user(2))->getJson('/api/b3/plans')->assertOk()->assertJsonPath('plans.0.ma_ke_hoach','KH1_01');
        $this->getJson('/api/b3/plans/'.$res['id'].'/worklist')->assertOk();
        $this->actingAs($this->user(3))->postJson('/api/b3/simple-plan/details',['token'=>$token])->assertForbidden();
    }
    // Tồn cuộn chẵn có dấu (TonKhoCoDau). Gọi thẳng repository/service để không phụ thuộc luồng tải Excel.
    private function khoB2():SimplePlanRepository{return new SimplePlanRepository(DB::connection()->getPdo());}
    private function full500():array
    {
        foreach($this->khoB2()->inventory(1)['full'] as $r)if($r['length']===500)return $r;
        $this->fail('Không có dòng tồn 500 m.');
    }
    private function luuB2(string $snapshot,int $whole=1):array
    {
        $order=['order'=>'KH9','recipient'=>'Khách','rows'=>[['row'=>8,'code'=>'SP1']]];
        $body=['suffix'=>'01','worker_id'=>2,'acknowledged'=>false,'note'=>'','rows'=>[['row'=>8,'full'=>[['length'=>500,'whole'=>(string)$whole,'groups'=>[],'snapshot'=>$snapshot]],'partial'=>[]]]];
        return (new SimplePlanService($this->khoB2()))->create($order,$body,1);
    }
    private function loiB2(callable $f):B3Exception
    {
        try{$f();}catch(B3Exception $e){return $e;}
        $this->fail('Phải báo lỗi.');
    }
    public function test_ton_b2_tinh_phieu_kiem_ke_am():void
    {
        DB::table('TTThanhPham')->insert(['id'=>2,'DanhSachSP_ID'=>1,'MaBin'=>'KK-BIN1/1','NhapKho'=>1,'Temp'=>0]);
        DB::table('TTNhapKhoTP')->insert(['id'=>2,'TTThanhPham_ID'=>2,'LoaiNhapKho'=>'KIEM_KE']);
        DB::table('TTCuonDay')->insert(['id'=>3,'ThongTinNhapKho_ID'=>2,'ChieuDai_1cuon'=>500,'SoCuon'=>-2]);
        $r=$this->full500();
        $this->assertSame(3,$r['actual']);$this->assertSame(3,$r['available']);$this->assertSame(0,$r['shortage']);
        $this->assertFalse($r['has_conflict']);$this->assertSame([],$r['warnings']);
    }
    public function test_ton_b2_mau_thuan_kha_dung_0_va_khong_luu():void
    {
        DB::table('TonCuonLe')->insert(['id'=>2,'MaCuon'=>'R-MT','TTThanhPham_ID'=>1,'TTCuonDay_ID'=>1,'SoDau'=>0,'SoCuoi'=>500]);
        $r=$this->full500();
        $this->assertTrue($r['has_conflict']);$this->assertSame(0,$r['available']);$this->assertNotEmpty($r['warnings']);
        $e=$this->loiB2(fn()=>$this->luuB2($r['snapshot']));
        $this->assertSame('STOCK_INSUFFICIENT',$e->errorCode);$this->assertSame(409,$e->httpStatus);
        $this->assertStringContainsString('mâu thuẫn chuyển lẻ',$e->getMessage());
        $this->assertDatabaseCount('KeHoach',0);
    }
    public function test_ton_b2_dat_truoc_lon_hon_thuc_te():void
    {
        DB::table('KeHoach')->insert(['id'=>50,'MaKeHoach'=>'KHAC','NgayKeHoach'=>'2026-12-01','TrangThai'=>'ACTIVE']);
        DB::table('KeHoachHang')->insert(['id'=>50,'KeHoach_ID'=>50,'DanhSachMaSP_ID'=>1]);
        DB::table('KeHoachHangQuyCachCuonChan')->insert(['id'=>50,'KeHoachHang_ID'=>50,'ChieuDai1Cuon'=>500,'SoLuongCuonCanLay'=>6]);
        $r=$this->full500();
        $this->assertSame([5,6,0,1],[$r['actual'],$r['reserved'],$r['available'],$r['shortage']]);
    }
    public function test_snapshot_b2_doi_khi_nhom_doi():void
    {
        $cu=$this->full500()['snapshot'];
        DB::table('KeHoach')->insert(['id'=>50,'MaKeHoach'=>'KHAC','NgayKeHoach'=>'2026-12-01','TrangThai'=>'DONE']);
        DB::table('KeHoachHang')->insert(['id'=>50,'KeHoach_ID'=>50,'DanhSachMaSP_ID'=>1]);
        DB::table('LichSuLayCuon')->insert(['KeHoachHang_ID'=>50,'TTCuonDay_ID'=>1,'SoLuong'=>1,'NguoiThucHien'=>'x']);
        $this->assertNotSame($cu,$this->full500()['snapshot']);
        $e=$this->loiB2(fn()=>$this->luuB2($cu));
        $this->assertSame('STALE_STOCK',$e->errorCode);
        $this->assertDatabaseCount('KeHoach',1);
    }
}
