<?php
namespace Tests\Feature\B3;

use App\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Database\Schema\Blueprint;
use Tests\Support\CreatesFactoryFlowSchema;
use Tests\TestCase;

final class MobileOperationRecoveryTest extends TestCase
{
    use CreatesFactoryFlowSchema;
    private const TOKEN = '11111111-1111-4111-8111-111111111111';
    protected function setUp(): void
    {
        parent::setUp();
        $this->createFactoryFlowSchema();
        DB::table('users')->insert([
            ['user_id'=>1,'username'=>'worker1','password_hash'=>'x','is_active'=>1],
            ['user_id'=>2,'username'=>'worker2','password_hash'=>'x','is_active'=>1],
        ]);
        Schema::create('B3ThaoTac',function(Blueprint $t){
            $t->string('MaThaoTac')->primary(); $t->integer('NguoiGuiGoc_ID'); $t->integer('KeHoach_ID');
            $t->integer('KeHoachHang_ID'); $t->string('RawQr'); $t->string('TrangThai'); $t->string('Loai');
        });
        DB::table('B3ThaoTac')->insert(['MaThaoTac'=>self::TOKEN,'NguoiGuiGoc_ID'=>1,'KeHoach_ID'=>10,'KeHoachHang_ID'=>20,'RawQr'=>'QR-1','TrangThai'=>'ACTIVE','Loai'=>'TAKE']);
    }
    private function path(string $token=self::TOKEN):string
    { return '/api/b3/operations/'.$token.'?ke_hoach_id=10&ke_hoach_hang_id=20&raw_qr=QR-1'; }
    public function test_only_original_actor_can_confirm_saved_operation():void
    {
        $this->actingAs(User::findOrFail(1))->getJson($this->path())->assertOk()->assertJsonPath('operation_status','SAVED');
        $this->actingAs(User::findOrFail(2))->getJson($this->path())->assertNotFound();
        $this->assertSame(1, DB::table('B3ThaoTac')->count());
    }
    public function test_cancelled_and_missing_operations_are_distinct():void
    {
        DB::table('B3ThaoTac')->where('MaThaoTac',self::TOKEN)->update(['TrangThai'=>'HUY']);
        $this->actingAs(User::findOrFail(1))->getJson($this->path())->assertOk()->assertJsonPath('operation_status','CANCELLED');
        $this->getJson($this->path('22222222-2222-4222-8222-222222222222'))->assertOk()->assertJsonPath('operation_status','NOT_FOUND');
    }
}
