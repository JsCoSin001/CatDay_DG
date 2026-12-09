<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use App\Services\B3\ExportLabelDataService;
use Illuminate\Support\Facades\DB;
final class CutLabelDataTest extends B4TestCase
{
    public function test_saved_cut_label_uses_historical_markers_and_current_reel():void
    {
        $svc=new ExportLabelDataService();$a=$svc->forSavedCut(900001);
        $this->assertSame(500,$a['export_segment']['start_marker']);$this->assertSame(300,$a['export_segment']['end_marker']);$this->assertSame(200,$a['export_segment']['length_m']);$this->assertSame(300,$a['remaining_reel']['length_m']);
        DB::table('TonCuonLe')->where('id',900001)->update(['SoCuoi'=>250]);
        $b=$svc->forSavedCut(900001);$this->assertSame($a['export_segment'],$b['export_segment']);$this->assertSame(250,$b['remaining_reel']['length_m']);
        $this->assertNull($svc->forSavedCut(900002)['remaining_reel']);
    }
}
