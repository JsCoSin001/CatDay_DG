<?php

namespace Tests\Feature\B3;

use App\Models\User;
use App\Services\B3\ExportLabelDataService;
use Illuminate\Support\Facades\DB;
use Tests\Support\B4Fixture as F;
use Tests\Support\B4TestCase;

/** In lại tem đoạn đã cắt: danh sách đã thực hiện và GET /api/b3/cuts/{id}/label. */
final class CutLabelTest extends B4TestCase
{
    private const TABLES = ['LichSuCat', 'LichSuLayCuon', 'TonCuonLe', 'KeHoach', 'KeHoachCatChiTiet', 'B3ThaoTac', 'B3PhienBanDuLieu'];

    protected function setUp(): void
    {
        parent::setUp();
        $this->actingAs(User::findOrFail(900003)); // người cắt được giao hai kế hoạch mẫu
    }

    public function test_returns_the_same_segment_as_after_the_cut_and_writes_nothing(): void
    {
        $before = array_map(fn ($t) => $this->tableRows($t), self::TABLES);
        $response = $this->label(F::ID)->assertOk()->assertJsonPath('success', true)
            ->assertJsonPath('label_data.export_segment.history_id', F::ID)
            ->assertJsonPath('label_data.export_segment.product_code', 'B4.TEST')
            ->assertJsonPath('label_data.export_segment.length_m', 200)
            ->assertJsonPath('label_data.export_segment.start_marker', 500)
            ->assertJsonPath('label_data.export_segment.end_marker', 300)
            ->assertJsonPath('label_data.export_segment.plan_code', 'B4_QA_01');
        $this->assertSame((new ExportLabelDataService())->forSavedCut(F::ID)['export_segment'], $response->json('label_data.export_segment'));
        // Tem cuộn còn lại chỉ in khi kết thúc cuộn, không in lại từ đây.
        $this->assertSame(['export_segment'], array_keys($response->json('label_data')));
        $this->assertSame($before, array_map(fn ($t) => $this->tableRows($t), self::TABLES));
    }

    public function test_missing_cut_and_cut_of_another_user_look_the_same(): void
    {
        $missing = $this->label(123456)->assertNotFound()->assertJsonPath('error_code', 'CUT_NOT_FOUND')
            ->assertJsonPath('message', 'Không tìm thấy đoạn cắt.');
        $this->actingAs(User::findOrFail(900001));
        $other = $this->label(F::ID)->assertNotFound()->assertJsonPath('error_code', 'CUT_NOT_FOUND');
        $this->assertSame($missing->json('message'), $other->json('message'));
    }

    public function test_rejects_inactive_plan(): void
    {
        DB::table('KeHoach')->where('id', F::ID)->update(['TrangThai' => 'HUY']);
        $this->label(F::ID)->assertStatus(409)->assertJsonPath('error_code', 'PLAN_NOT_ACTIVE')
            ->assertJsonPath('message', 'Kế hoạch không còn hiệu lực.');
    }

    public function test_rejects_exported_cut(): void
    {
        $this->export(F::ID);
        $this->label(F::ID)->assertStatus(409)->assertJsonPath('error_code', 'CUT_EXPORTED')
            ->assertJsonPath('message', 'Đoạn này đã xuất kho.');
        $this->label(F::OTHER)->assertOk();
    }

    public function test_requires_login(): void
    {
        $this->app['auth']->forgetGuards();
        $this->label(F::ID)->assertUnauthorized();
    }

    public function test_completed_rows_carry_history_id_and_export_flag(): void
    {
        $this->export(F::ID);
        $rows = collect($this->getJson('/api/b3/worklist?section=completed')->assertOk()->json('rows'))->keyBy('work_id');
        $this->assertSame([F::ID, true], [$rows['cut-detail-900001']['history_id'], $rows['cut-detail-900001']['da_xuat']]);
        $this->assertSame([F::OTHER, false], [$rows['cut-detail-900002']['history_id'], $rows['cut-detail-900002']['da_xuat']]);
        $this->assertSame([null, false], [$rows['whole-900001']['history_id'], $rows['whole-900001']['da_xuat']]);

        $pending = $this->getJson('/api/b3/worklist?section=pending')->assertOk()->json('rows');
        $this->assertNotEmpty($pending);
        $this->assertSame([null], array_values(array_unique(array_column($pending, 'history_id'))));
    }

    private function label(int $id)
    {
        return $this->getJson("/api/b3/cuts/$id/label");
    }

    private function export(int $id): void
    {
        DB::table('LichSuCat')->where('id', $id)->update(['FlgXuatKho' => 1, 'NguoiXacNhanXuat' => 'b4_qa_wh1', 'ThoiGianXuatKho' => '2026-12-24T01:00:00Z']);
    }
}
