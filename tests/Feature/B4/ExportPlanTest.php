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
}
