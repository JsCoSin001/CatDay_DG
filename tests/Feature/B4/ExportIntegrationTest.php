<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
use Illuminate\Support\Facades\DB;
final class ExportIntegrationTest extends B4TestCase
{
    private function total():int{return (int)DB::table('TonCuonLe')->where('id',F::ID)->selectRaw('abs(SoCuoi-SoDau) n')->value('n')+(int)DB::table('LichSuCat')->where('id',F::ID)->where('FlgXuatKho',0)->sum('ChieuDaiCat');}
    public function test_stock_oracle_and_no_source_mutation():void
    {
        $this->assertSame(500,$this->total());$before=[];foreach(['TonCuonLe','TTCuonDay','KeHoach','KeHoachHang','B3ThaoTac','B3QrSuDung'] as $t)$before[$t]=$this->tableRows($t);
        $b=$this->resolvePayload();$this->assertSame(500,$this->total());$this->postJson('/api/b4/confirm',$b)->assertOk();$this->assertSame(300,$this->total());
        foreach($before as $t=>$rows)$this->assertSame($rows,$this->tableRows($t));
    }
}
