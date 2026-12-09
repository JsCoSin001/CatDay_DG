<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
use App\Models\User;
use Illuminate\Support\Facades\DB;
final class ExportAccessTest extends B4TestCase
{
    public function test_admin_wh_only_on_all_routes():void
    {
        $b=$this->resolvePayload();
        $this->actingAs(User::findOrFail(900004))->getJson('/api/b4/plans')->assertOk();
        $this->actingAs(User::findOrFail(900003))->getJson('/api/b4/plans')->assertForbidden();
        $this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertForbidden();
        $this->postJson('/api/b4/scan/resolve',['plan_id'=>F::ID,'raw_qr'=>F::PART_QR])->assertForbidden();
        $this->postJson('/api/b4/confirm',$b)->assertForbidden();$this->postJson('/api/b4/recovery/status',$b)->assertForbidden();
        $this->actingAs(User::findOrFail(F::ID));DB::table('user_roles')->where('user_id',F::ID)->delete();
        $this->postJson('/api/b4/confirm',$b)->assertForbidden()->assertJsonPath('write_outcome','NOT_COMMITTED');
        $this->assertSame(0,(int)DB::table('LichSuCat')->where('id',F::ID)->value('FlgXuatKho'));
    }
    public function test_b4_json_errors_and_cache_control():void
    {
        $r=$this->postJson('/api/b4/scan/resolve',['plan_id'=>F::ID,'raw_qr'=>'bad'])->assertStatus(422)->assertJsonPath('error_code','EXPORT_QR_INVALID');$this->assertStringContainsString('no-store',$r->headers->get('Cache-Control'));
    }
}
