<?php

namespace Tests\Feature\B3;

use App\Models\User;
use Illuminate\Support\Facades\DB;
use Tests\Support\CreatesFactoryFlowSchema;
use Tests\TestCase;

class PlanWorklistPageTest extends TestCase
{
    use CreatesFactoryFlowSchema;

    protected function setUp(): void
    {
        parent::setUp();
        $this->createFactoryFlowSchema();
        // Danh sách đã thực hiện đọc cờ xuất kho của B4.
        DB::connection()->getPdo()->exec(file_get_contents(base_path('database/sql/Migration_B4_20261208.sql')));
        DB::table('users')->insert(['user_id' => 58, 'username' => 'CatDay1', 'password_hash' => 'x', 'is_active' => 1]);
        DB::table('DanhSachMaSP')->insert(['id' => 1, 'Ten' => 'Dây điện', 'Ma' => 'D']);
        $this->actingAs(User::query()->findOrFail(58));
    }

    public function test_pending_pages_sort_before_pagination_and_exclude_completed_and_other_owners(): void
    {
        for ($id = 1; $id <= 13; $id++) {
            $this->addPlan($id, 'KH'.$id, $id === 13 ? 99 : 58);
        }
        $this->addCut(12, 12, '2026-11-09 12:00:00');
        DB::table('TonCuonLe')->insert(['id' => 1, 'MaCuon' => 'LOT-A', 'TTThanhPham_ID' => 1, 'TTCuonDay_ID' => 1, 'SoDau' => 0, 'SoCuoi' => 350]);
        DB::table('KeHoachCatNhom')->where('id', 1)->update(['TonCuonLe_ID' => 1]);

        $first = $this->getJson('/api/b3/worklist?section=pending')
            ->assertOk()->assertJsonPath('total', 11)->assertJsonPath('last_page', 2)->assertJsonCount(10, 'rows');
        $this->assertSame(array_map(fn ($id) => 'KH'.$id, range(1, 10)), array_column($first->json('rows'), 'ma_ke_hoach'));
        $first->assertJsonPath('rows.0.lot', 'LOT-A')->assertJsonPath('rows.0.so_truoc_cat', [0, 350])
            ->assertJsonPath('rows.0.so_da_cat', null);

        $this->getJson('/api/b3/worklist?section=pending&page=3')->assertOk()
            ->assertJsonPath('page', 2)->assertJsonPath('rows.0.ma_ke_hoach', 'KH11')->assertJsonCount(1, 'rows');
        $this->getJson('/api/b3/plans/13/worklist?section=completed')->assertNotFound();
        $this->getJson('/api/b3/plans?q=KH12&include_completed=1')->assertOk()->assertJsonPath('plans.0.ma_ke_hoach', 'KH12');
        $this->getJson('/api/b3/plans/12/worklist?section=pending')->assertOk()->assertJsonPath('total', 0);
    }

    public function test_completed_rows_use_the_exact_qr_and_historical_markers_for_each_cut(): void
    {
        $this->addPlan(1, '123-test');
        DB::table('KeHoachCatChiTiet')->insert(['id' => 2, 'KeHoachCatNhom_ID' => 1, 'ChieuDaiCanCat' => 100]);
        $qr = 'LOT-A; Cáp điện <XLPE> & mô tả';
        $this->addCut(1, 1, '2026-11-10 08:00:00', ['MaQuetThucTe' => $qr]);
        $this->addCut(2, 2, '2026-11-10 09:00:00', [
            'MaQuetThucTe' => $qr, 'LoaiNguon' => 'CUON_LE', 'SoCuoiTruoc' => 350,
            'SoDauCat' => 350, 'SoCuoiCat' => 250, 'SoCuoiSau' => 250,
        ]);

        $this->getJson('/api/b3/plans/1/worklist?section=completed')->assertOk()->assertJsonPath('total', 2)
            ->assertJsonPath('rows.0.lot', $qr)->assertJsonPath('rows.0.so_truoc_cat', [0, 350])
            ->assertJsonPath('rows.0.so_da_cat', [350, 250])->assertJsonPath('rows.0.so_con_lai', [0, 250])
            ->assertJsonPath('rows.1.lot', $qr)->assertJsonPath('rows.1.so_truoc_cat', [0, 500])
            ->assertJsonPath('rows.1.so_da_cat', [500, 350])->assertJsonPath('rows.1.so_con_lai', [0, 350]);
    }

    public function test_whole_reels_move_only_when_complete_and_affect_pending_cut_progress(): void
    {
        $this->addPlan(1, 'KH1');
        DB::table('KeHoachHangQuyCachCuonChan')->insert([
            'id' => 1, 'KeHoachHang_ID' => 1, 'ChieuDai1Cuon' => 500, 'SoLuongCuonCanLay' => 12,
        ]);
        DB::table('KeHoachCatNhom')->where('id', 1)->update(['QuyCachCuonChan_ID' => 1]);
        DB::table('LichSuLayCuon')->insert([
            'KeHoachHang_ID' => 1, 'QuyCachCuonChan_ID' => 1, 'SoLuong' => 3, 'TTCuonDay_ID' => 1, 'NguoiThucHien' => 'CatDay1',
        ]);
        $this->getJson('/api/b3/worklist?section=pending')->assertOk()->assertJsonPath('total', 2)
            ->assertJsonPath('rows.0.tinh_trang', 'Đang thực hiện (3/12)')->assertJsonPath('rows.0.so_luong_cuon', 12)
            ->assertJsonPath('rows.1.tinh_trang', 'Đang thực hiện');
        $this->getJson('/api/b3/worklist?section=completed')->assertOk()->assertJsonPath('total', 0);

        DB::table('LichSuLayCuon')->update(['SoLuong' => 12]);
        $this->getJson('/api/b3/worklist?section=pending')->assertOk()->assertJsonPath('total', 1);
        $this->getJson('/api/b3/worklist?section=completed')->assertOk()->assertJsonPath('total', 1)
            ->assertJsonPath('rows.0.tinh_trang', 'Đã thực hiện (12/12)')->assertJsonPath('rows.0.so_luong_cuon', 12)
            ->assertJsonPath('rows.0.lot', null)->assertJsonPath('rows.0.so_da_cat', null);
    }

    public function test_pending_product_order_distinguishes_vietnamese_letters(): void
    {
        $names = ['Đỗ', 'Dâu', 'Âu', 'Ăn', 'AZE'];
        foreach ($names as $index => $name) {
            $id = $index + 2;
            DB::table('DanhSachMaSP')->insert(['id' => $id, 'Ten' => $name, 'Ma' => 'SP'.$id]);
            $this->addPlan($id, 'KH'.$id, product: $id);
        }
        $rows = $this->getJson('/api/b3/worklist?section=pending')->assertOk()->json('rows');
        $this->assertSame(['AZE', 'Ăn', 'Âu', 'Dâu', 'Đỗ'], array_column($rows, 'ten_san_pham'));
    }

    public function test_completed_history_loads_the_requested_page_in_execution_order(): void
    {
        for ($id = 1; $id <= 12; $id++) {
            $this->addPlan($id, 'KH'.$id);
            $this->addCut($id, $id, sprintf('2026-11-10 08:%02d:00', $id));
        }
        $first = $this->getJson('/api/b3/worklist?section=completed')->assertOk()
            ->assertJsonCount(10, 'rows')->assertJsonPath('rows.0.ma_ke_hoach', 'KH12');
        $second = $this->getJson('/api/b3/worklist?section=completed&page=2')->assertOk()
            ->assertJsonPath('page', 2)->assertJsonPath('last_page', 2)->assertJsonPath('total', 12);
        $this->assertSame(['KH2', 'KH1'], array_column($second->json('rows'), 'ma_ke_hoach'));
    }

    public function test_plan_filter_keeps_only_the_requested_plans_of_this_user(): void
    {
        foreach ([1, 2, 3] as $id) {
            $this->addPlan($id, 'KH'.$id);
        }
        $this->addPlan(4, 'KH4', 99);
        $rows = $this->getJson('/api/b3/worklist?section=pending&ke_hoach=3,1,4')->assertOk()->assertJsonPath('total', 2)->json('rows');
        $this->assertSame([[1, 'KH1'], [3, 'KH3']], array_map(fn ($r) => [$r['ke_hoach_id'], $r['ma_ke_hoach']], $rows));
        $this->addCut(1, 1, '2026-11-10 08:00:00');
        $this->getJson('/api/b3/worklist?section=pending&ke_hoach=1')->assertOk()->assertJsonPath('total', 0)->assertJsonPath('rows', []);
        $this->getJson('/api/b3/plans/1/worklist?section=completed')->assertOk()->assertJsonPath('rows.0.ke_hoach_id', 1);
        // Không đọc được danh sách thì không trả việc nào, không rơi về toàn bộ kế hoạch.
        $this->getJson('/api/b3/worklist?section=pending&ke_hoach=a')->assertOk()->assertJsonPath('total', 0);
    }

    private function addPlan(int $id, string $code, int $owner = 58, int $product = 1): void
    {
        DB::table('KeHoach')->insert(['id' => $id, 'MaKeHoach' => $code, 'NgayKeHoach' => '2026-11-10', 'Users_id' => $owner]);
        DB::table('KeHoachHang')->insert(['id' => $id, 'KeHoach_ID' => $id, 'DanhSachMaSP_ID' => $product]);
        DB::table('KeHoachCatNhom')->insert(['id' => $id, 'KeHoachHang_ID' => $id]);
        DB::table('KeHoachCatChiTiet')->insert(['id' => $id, 'KeHoachCatNhom_ID' => $id, 'ChieuDaiCanCat' => 150]);
    }

    private function addCut(int $id, int $detailId, string $time, array $overrides = []): void
    {
        DB::table('LichSuCat')->insert(array_replace([
            'id' => $id, 'KeHoachCatChiTiet_ID' => $detailId, 'TonCuonLe_ID' => 1,
            'LoaiNguon' => 'CUON_CHAN', 'ChieuDaiCat' => 150, 'HeSoChieu' => 1, 'MaQuetThucTe' => 'LOT-A',
            'SoDauTruoc' => 0, 'SoCuoiTruoc' => 500, 'SoDauCat' => 500, 'SoCuoiCat' => 350,
            'SoDauSau' => 0, 'SoCuoiSau' => 350, 'NguoiThucHien' => 'CatDay1', 'ThoiGianThucHien' => $time,
        ], $overrides));
    }
}
