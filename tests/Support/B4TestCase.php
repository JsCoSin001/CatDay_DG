<?php
namespace Tests\Support;
use App\Models\User;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;
abstract class B4TestCase extends TestCase
{
    use CreatesB4Schema;
    protected function setUp():void {parent::setUp();$this->createB4Schema();$this->actingAs(User::findOrFail(B4Fixture::ID));}
    protected function resolvePayload(string $qr=B4Fixture::PART_QR):array
    {
        $r=$this->postJson('/api/b4/scan/resolve',['plan_id'=>B4Fixture::ID,'raw_qr'=>$qr])->assertOk()->json();
        return ['plan_id'=>B4Fixture::ID,'raw_qr'=>$qr,'kind'=>$r['item']['kind'],'history_id'=>$r['item']['history_id'],'snapshot'=>$r['snapshot'],'revision'=>$r['item']['revision']];
    }
    protected function tableRows(string $t):array{return DB::table($t)->orderBy(DB::raw('1'))->get()->map(fn($r)=>(array)$r)->all();}
}
