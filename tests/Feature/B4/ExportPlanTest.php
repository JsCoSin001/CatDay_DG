<?php
namespace Tests\Feature\B4;
use Tests\Support\B4TestCase;
use Tests\Support\B4Fixture as F;
final class ExportPlanTest extends B4TestCase
{
    public function test_counts_executed_not_planned_and_keeps_summary():void
    {
        $this->getJson('/api/b4/plans?q=B4_QA_')->assertOk()->assertJsonCount(1,'plans')->assertJsonPath('plans.0.pending_count',3);
        foreach([F::WHOLE_QR,F::PART_QR,F::LAST_QR] as $qr)$this->postJson('/api/b4/confirm',$this->resolvePayload($qr))->assertOk();
        $this->getJson('/api/b4/plans?q=B4_QA_')->assertOk()->assertJsonCount(0,'plans');
        $this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertOk()->assertJsonPath('summary.executed_count',3)->assertJsonPath('summary.exported_count',3)->assertJsonPath('summary.pending_count',0);
    }
    // AD05: tiến độ có mẫu số theo sản phẩm.
    public function test_tom_tat_co_mau_so_theo_san_pham():void
    {
        $s=$this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertOk()->json('summary');
        $this->assertSame(4,$s['planned_count']);
        $this->assertCount(1,$s['products']);
        $this->assertSame(F::ID,$s['products'][0]['product_id']);
        $this->assertSame(['planned'=>1,'executed'=>1,'exported'=>0],$s['products'][0]['whole']);
        $this->assertSame(['planned'=>3,'executed'=>2,'exported'=>0],$s['products'][0]['cut']);
        $this->assertSame([3,0,3],[$s['executed_count'],$s['exported_count'],$s['pending_count']]);
        $this->postJson('/api/b4/confirm',$this->resolvePayload())->assertOk();
        $this->getJson('/api/b4/plans/'.F::ID.'/summary')->assertOk()->assertJsonPath('summary.products.0.cut.exported',1)->assertJsonPath('summary.products.0.whole.exported',0);
    }
}
