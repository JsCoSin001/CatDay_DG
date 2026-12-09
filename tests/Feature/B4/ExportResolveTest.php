<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
use Illuminate\Support\Facades\DB;
final class ExportResolveTest extends B4TestCase
{
    public function test_exact_identity_and_read_only():void
    {
        $before=$this->tableRows('LichSuCat');
        $this->assertSame('chan',$this->resolvePayload(F::WHOLE_QR)['kind']);$this->assertSame('le',$this->resolvePayload()['kind']);$this->resolvePayload(F::LAST_QR);
        $this->assertSame($before,$this->tableRows('LichSuCat'));
        foreach([[F::ID,F::WHOLE_QR.'x',404],[F::OTHER,F::PART_QR,409],[F::ID,'B4_LOT_A',422],[F::ID,str_replace(';200;',';190;',F::PART_QR),409]] as [$plan,$raw,$status])$this->postJson('/api/b4/scan/resolve',['plan_id'=>$plan,'raw_qr'=>$raw])->assertStatus($status);
        DB::table('B3ThaoTac')->where('MaThaoTac','qa-cut-900001')->update(['TrangThai'=>'HUY']);
        $this->postJson('/api/b4/scan/resolve',['plan_id'=>F::ID,'raw_qr'=>F::PART_QR])->assertStatus(409);
    }
}
