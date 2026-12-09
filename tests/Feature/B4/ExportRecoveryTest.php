<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
use App\Models\User;
use Illuminate\Support\Facades\DB;
final class ExportRecoveryTest extends B4TestCase
{
    public function test_status_reports_actual_actor_and_mismatch():void
    {
        $b=$this->resolvePayload();$this->postJson('/api/b4/recovery/status',$b)->assertOk()->assertJsonPath('state','NOT_EXPORTED');
        $this->actingAs(User::findOrFail(F::OTHER))->postJson('/api/b4/confirm',$b)->assertOk();
        $this->actingAs(User::findOrFail(F::ID));$before=$this->tableRows('LichSuCat');
        $this->postJson('/api/b4/recovery/status',$b)->assertOk()->assertJsonPath('state','EXPORTED')->assertJsonPath('item.exported_by','b4_qa_wh2');$this->assertSame($before,$this->tableRows('LichSuCat'));
        DB::table('KeHoach')->where('id',F::ID)->update(['NguoiNhan'=>'new']);$this->postJson('/api/b4/recovery/status',$b)->assertOk()->assertJsonPath('state','MISMATCH');
    }
}
