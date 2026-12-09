<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
use App\Models\User;
final class ExportQrBoundaryTest extends B4TestCase
{
    public function test_reserved_prefix_rejected_before_source_lookup():void
    {
        $before=$this->tableRows('LichSuCat');
        $this->actingAs(User::findOrFail(900003))->postJson('/api/b3/scan/resolve',['raw_qr'=>F::PART_QR,'ke_hoach_id'=>F::ID])->assertStatus(422)->assertJsonPath('error_code','QR_INVALID_FORMAT');
        $this->assertSame($before,$this->tableRows('LichSuCat'));
    }
}
