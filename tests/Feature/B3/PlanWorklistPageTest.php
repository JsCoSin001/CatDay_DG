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

    public function test_filters_match_all_given_fields_and_empty_filters_change_nothing(): void
    {
        foreach ([1 => '1054', 2 => '1060', 3 => '2054'] as $id => $code) {
            $this->addPlan($id, $code);
        }
        DB::table('KeHoach')->where('id', 3)->update(['NgayKeHoach' => '2026-12-09 07:00:00']);
        DB::table('TonCuonLe')->insert(['id' => 1, 'MaCuon' => 'cuontp;266362;1054;A', 'TTThanhPham_ID' => 1, 'TTCuonDay_ID' => 1, 'SoDau' => 0, 'SoCuoi' => 350]);
        DB::table('KeHoachCatNhom')->where('id', 1)->update(['TonCuonLe_ID' => 1]);
        $ma = fn (string $q, string $s = 'pending') => array_column($this->getJson("/api/b3/worklist?section=$s&$q")->assertOk()->json('rows'), 'ma_ke_hoach');
        $this->assertSame(['1054', '1060', '2054'], $ma('so_kh=&lot=&ngay=&nguoi='));
        $this->assertSame(['1054', '2054'], $ma('so_kh=054'));
        $this->assertSame(['1054'], $ma('lot=2663'));
        // Số mét và mã cuộn trong tem không phải lot; việc cuộn chẵn chưa làm thì chưa có lot.
        $this->assertSame([], $ma('lot=1054'));
        $this->assertSame(['2054'], $ma('ngay=2026-12-09'));
        $this->assertSame([], $ma('so_kh=1054&ngay=2026-12-09'));
        $this->assertSame(['1060'], $ma('so_kh=0&ke_hoach=2'));
        $this->assertSame([], $ma('so_kh=%25'));

        $this->addCut(1, 1, '2026-12-11 08:00:00', ['MaQuetThucTe' => 'cuontp;266362;1054;A']);
        $this->addCut(2, 2, '2026-12-12 08:00:00', ['MaQuetThucTe' => 'E1-256924/5-04; Dây điện 4x2.5mm2']);
        $this->assertSame(['1054'], $ma('ngay=2026-12-11', 'completed'));
        $this->assertSame([], $ma('ngay=2026-11-10', 'completed'));
        $this->assertSame(['1060'], $ma('lot=e1-2569', 'completed'));
        $this->assertSame([], $ma('lot=1054', 'completed'));
        $this->assertSame([], $ma('lot=4x2.5', 'completed'));
        $this->getJson('/api/b3/worklist?section=completed&lot=266362')->assertJsonPath('rows.0.ngay', '2026-12-11')->assertJsonPath('rows.0.nguoi_cat', 'CatDay1');
    }

    public function test_completed_whole_reels_are_found_by_the_lot_and_day_they_were_taken(): void
    {
        $this->addPlan(1, 'KH1');
        DB::table('KeHoachHangQuyCachCuonChan')->insert(['id' => 1, 'KeHoachHang_ID' => 1, 'ChieuDai1Cuon' => 500, 'SoLuongCuonCanLay' => 2]);
        DB::table('TTThanhPham')->insert(['id' => 7, 'DanhSachSP_ID' => 1, 'MaBin' => 'E10-266123/7-01-00']);
        DB::table('TTNhapKhoTP')->insert(['id' => 7, 'TTThanhPham_ID' => 7]);
        DB::table('TTCuonDay')->insert(['id' => 7, 'ThongTinNhapKho_ID' => 7, 'ChieuDai_1cuon' => 500, 'SoCuon' => 2]);
        foreach (['2026-12-10 08:00:00', '2026-12-11 08:00:00'] as $gio) {
            DB::table('LichSuLayCuon')->insert(['KeHoachHang_ID' => 1, 'QuyCachCuonChan_ID' => 1, 'SoLuong' => 1, 'TTCuonDay_ID' => 7, 'NguoiThucHien' => 'CatDay1', 'ThoiGianThucHien' => $gio]);
        }
        foreach (['lot=266123' => 1, 'lot=999' => 0, 'ngay=2026-12-10' => 1, 'ngay=2026-12-11' => 1, 'ngay=2026-12-12' => 0, 'lot=266123&ngay=2026-12-10' => 1] as $q => $n) {
            $this->getJson("/api/b3/worklist?section=completed&$q")->assertOk()->assertJsonPath('total', $n);
        }
    }

    public function test_only_admin_and_warehouse_can_look_at_other_people(): void
    {
        foreach (['CREATE TABLE IF NOT EXISTS roles(role_id INTEGER PRIMARY KEY, role_name TEXT)', 'CREATE TABLE IF NOT EXISTS user_roles(user_id INTEGER, role_id INTEGER)'] as $sql) {
            DB::statement($sql);
        }
        DB::table('roles')->insert([['role_id' => 8, 'role_name' => 'Wh'], ['role_id' => 12, 'role_name' => 'Worker_WH']]);
        DB::table('users')->insert([['user_id' => 60, 'username' => 'CatDay2', 'name' => 'Cắt dây 2', 'password_hash' => 'x', 'is_active' => 1], ['user_id' => 32, 'username' => 'Kho', 'name' => '', 'password_hash' => 'x', 'is_active' => 1]]);
        DB::table('user_roles')->insert([['user_id' => 58, 'role_id' => 12], ['user_id' => 32, 'role_id' => 8]]);
        $this->addPlan(1, 'KH1');
        $this->addPlan(2, 'KH2', 60);
        $this->getJson('/api/b3/worklist?section=pending&nguoi=58')->assertOk()->assertJsonPath('total', 1);
        foreach (['worklist?section=pending&nguoi=60', 'worklist?section=pending&nguoi=all', 'nguoi-cat'] as $u) {
            $this->getJson("/api/b3/$u")->assertForbidden()->assertJsonPath('error_code', 'VIEW_FORBIDDEN');
        }
        $this->actingAs(User::query()->findOrFail(32));
        $this->getJson('/api/b3/worklist?section=pending')->assertOk()->assertJsonPath('total', 0);
        $this->getJson('/api/b3/worklist?section=pending&nguoi=60')->assertOk()->assertJsonPath('total', 1)->assertJsonPath('rows.0.nguoi_cat', 'Cắt dây 2');
        $this->getJson('/api/b3/worklist?section=pending&nguoi=all')->assertOk()->assertJsonPath('total', 2);
        $this->getJson('/api/b3/nguoi-cat')->assertOk()->assertJsonPath('nguoi', [['id' => 58, 'ten' => 'CatDay1'], ['id' => 60, 'ten' => 'Cắt dây 2']]);
        // Xem được nhưng không cắt thay được.
        $this->getJson('/api/b3/plans/2/worklist?section=pending')->assertNotFound();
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
