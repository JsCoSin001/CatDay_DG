<?php

namespace Tests\Feature\B3;

use App\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Log;
use PHPUnit\Framework\Attributes\DataProvider;
use Tests\Support\CreatesFactoryFlowSchema;
use Tests\TestCase;

/** Kế hoạch chưa nhận, ghi "đã nhận" và giờ thông báo (spec 2026-12-23-thong-bao-ke-hoach-design). */
final class KeHoachDaNhanTest extends TestCase
{
    use CreatesFactoryFlowSchema;

    private const URL = '/api/b3/ke-hoach-chua-nhan';

    protected function setUp(): void
    {
        parent::setUp();
        $this->createFactoryFlowSchema();
        $db = DB::connection()->getPdo();
        $db->exec('PRAGMA foreign_keys = ON');
        $db->exec('ALTER TABLE KeHoach ADD COLUMN DateInsert TEXT');
        $db->exec('CREATE TABLE ConfigApp (id INTEGER NOT NULL, Ten TEXT UNIQUE, GiaTri TEXT, PRIMARY KEY(id))');
        $db->exec("CREATE TABLE KiemKeKho (id INTEGER PRIMARY KEY, MaDot TEXT, TrangThai TEXT NOT NULL, ThoiGianBatDau TEXT)");
        $this->chayMigration();
        foreach ([58 => 'CatDay1', 60 => 'CatDay2'] as $id => $ten) {
            DB::table('users')->insert(['user_id' => $id, 'username' => $ten, 'password_hash' => 'x', 'is_active' => 1]);
        }
        DB::table('DanhSachMaSP')->insert([['id' => 1, 'Ten' => 'SP A', 'Ma' => 'A'], ['id' => 2, 'Ten' => 'SP B', 'Ma' => 'B']]);
        $this->keHoach(1, 58);
    }

    private function chayMigration(): void
    {
        DB::connection()->getPdo()->exec(file_get_contents(base_path('database/sql/Migration_ThongBaoKeHoach_20261223.sql')));
    }

    private function keHoach(int $id, ?int $nguoi, string $trangThai = 'ACTIVE', int $soMatHang = 1): void
    {
        DB::table('KeHoach')->insert(['id' => $id, 'MaKeHoach' => 'KH'.$id, 'NgayKeHoach' => '2026-12-23', 'NguoiNhan' => 'Đông Nam',
            'TrangThai' => $trangThai, 'Users_id' => $nguoi, 'DateInsert' => '2026-12-23 01:15:00']);
        for ($i = 1; $i <= $soMatHang; $i++) {
            DB::table('KeHoachHang')->insert(['id' => $id * 10 + $i, 'KeHoach_ID' => $id, 'DanhSachMaSP_ID' => $i]);
            DB::table('KeHoachHangQuyCachCuonChan')->insert(['id' => $id * 10 + $i, 'KeHoachHang_ID' => $id * 10 + $i, 'ChieuDai1Cuon' => 100, 'SoLuongCuonCanLay' => 2]);
        }
    }

    private function lamXong(int $id): void
    {
        DB::table('LichSuLayCuon')->insert(['KeHoachHang_ID' => $id * 10 + 1, 'QuyCachCuonChan_ID' => $id * 10 + 1, 'TTCuonDay_ID' => 1, 'SoLuong' => 2, 'NguoiThucHien' => 'x']);
    }

    private function la(int $nguoi): static { $this->actingAs(User::findOrFail($nguoi)); return $this; }
    private function ids(int $nguoi): array { return array_column($this->la($nguoi)->getJson(self::URL)->assertOk()->json('ke_hoach'), 'id'); }
    private function nhan(int $nguoi, int $id) { return $this->la($nguoi)->postJson("/api/b3/ke-hoach/$id/da-nhan"); }
    private function dong(): array { return DB::table('KeHoachDaNhan')->orderBy('KeHoach_ID')->get()->map(fn ($r) => (array) $r)->all(); }
    private function gio(?string $v): void { DB::table('ConfigApp')->where('Ten', 'Notice_time')->update(['GiaTri' => $v]); }

    // ── File SQL ──

    public function test_migration_chay_hai_lan(): void
    {
        $this->assertSame(['4:00-22:00'], DB::table('ConfigApp')->where('Ten', 'Notice_time')->pluck('GiaTri')->all());
        $this->gio('5:00-21:00');
        $this->nhan(58, 1)->assertOk();
        $this->chayMigration();
        $this->assertSame(['5:00-21:00'], DB::table('ConfigApp')->where('Ten', 'Notice_time')->pluck('GiaTri')->all());
        $this->assertCount(1, $this->dong());
    }

    public function test_doi_nguoi_hoac_xoa_ke_hoach_thi_mat_da_nhan(): void
    {
        $this->nhan(58, 1)->assertOk();
        DB::table('KeHoach')->where('id', 1)->update(['Users_id' => 58, 'GhiChu' => 'sửa']);
        $this->assertCount(1, $this->dong());
        DB::table('KeHoach')->where('id', 1)->update(['Users_id' => 60]);
        $this->assertSame([], $this->dong());

        $this->keHoach(2, 60, 'ACTIVE', 0);
        DB::table('KeHoachDaNhan')->insert(['KeHoach_ID' => 2, 'Users_id' => 60, 'ThoiGianNhan' => '2026-12-23T01:00:00Z']);
        DB::table('KeHoach')->where('id', 2)->delete();
        $this->assertSame([], $this->dong());
    }

    // ── Danh sách chưa nhận ──

    public function test_tra_du_thong_tin_ke_hoach(): void
    {
        $this->keHoach(3, 58, 'ACTIVE', 2);
        $this->la(58)->getJson(self::URL)->assertOk()->assertExactJson([
            'success' => true, 'dang_kiem_ke' => false, 'gio_bao' => ['tu' => 240, 'den' => 1320],
            'ke_hoach' => [
                ['id' => 1, 'ma_ke_hoach' => 'KH1', 'khach_hang' => 'Đông Nam', 'so_mat_hang' => 1, 'lap_luc' => '2026-12-23T01:15:00Z'],
                ['id' => 3, 'ma_ke_hoach' => 'KH3', 'khach_hang' => 'Đông Nam', 'so_mat_hang' => 2, 'lap_luc' => '2026-12-23T01:15:00Z'],
            ],
        ]);
    }

    public function test_chi_ke_hoach_dang_hoat_dong_con_viec_cua_minh(): void
    {
        $this->keHoach(2, 60);
        $this->keHoach(3, null);
        $this->keHoach(4, 58, 'HUY');
        $this->keHoach(5, 58);
        $this->lamXong(5);
        $this->keHoach(6, 58, 'ACTIVE', 0);
        $this->assertSame([1], $this->ids(58));
        $this->assertSame([2], $this->ids(60));
    }

    public function test_da_nhan_thi_het_va_chuyen_di_chuyen_lai_thi_co_lai(): void
    {
        $this->nhan(58, 1)->assertOk();
        $this->assertSame([], $this->ids(58));
        DB::table('KeHoach')->where('id', 1)->update(['Users_id' => 60]);
        $this->assertSame([1], $this->ids(60));
        DB::table('KeHoach')->where('id', 1)->update(['Users_id' => 58]);
        $this->assertSame([1], $this->ids(58));
    }

    public function test_dang_kiem_ke_thi_giu_lai(): void
    {
        DB::table('ConfigApp')->insert(['Ten' => 'KiemKeKho', 'GiaTri' => 'true']);
        $this->assertSame([1], $this->ids(58)); // bật cờ nhưng chưa có đợt
        DB::table('KiemKeKho')->insert(['id' => 1, 'MaDot' => 'KK', 'TrangThai' => 'DANG_KIEM_KE']);
        $this->la(58)->getJson(self::URL)->assertOk()->assertJsonPath('dang_kiem_ke', true)->assertJsonPath('ke_hoach', []);
        DB::table('ConfigApp')->where('Ten', 'KiemKeKho')->update(['GiaTri' => 'false']);
        $this->assertSame([1], $this->ids(58));
    }

    public function test_chua_dang_nhap_bi_tu_choi(): void
    {
        $this->getJson(self::URL)->assertStatus(401);
        $this->postJson('/api/b3/ke-hoach/1/da-nhan')->assertStatus(401);
        $this->assertSame([], $this->dong());
    }

    // ── Ghi đã nhận ──

    public function test_nhan_hai_lan_mot_dong_giu_gio_dau(): void
    {
        $this->nhan(58, 1)->assertOk()->assertJsonPath('success', true);
        $this->assertMatchesRegularExpression('/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$/', $this->dong()[0]['ThoiGianNhan']);
        DB::table('KeHoachDaNhan')->update(['ThoiGianNhan' => '2026-12-23T01:20:00Z']);
        $this->nhan(58, 1)->assertOk();
        $this->assertSame([['KeHoach_ID' => 1, 'Users_id' => 58, 'ThoiGianNhan' => '2026-12-23T01:20:00Z']], $this->dong());
    }

    public function test_khong_con_giao_cho_minh_thi_tu_choi(): void
    {
        $this->keHoach(2, 60);
        $this->keHoach(4, 58, 'HUY');
        foreach ([2, 4, 999] as $id) {
            $this->nhan(58, $id)->assertStatus(409)->assertJsonPath('error_code', 'PLAN_NOT_ASSIGNED')
                ->assertJsonPath('message', 'Kế hoạch không còn giao cho bạn.');
        }
        $this->assertSame([], $this->dong());
    }

    // ── Giờ thông báo ──

    public static function gioHopLe(): array
    {
        return [['4:00-22:00', 240, 1320], ['04:00 - 22:00', 240, 1320], [' 5:30-21:15 ', 330, 1275], ['22:00-6:00', 1320, 360], ['0:00-24:00', 0, 1440]];
    }

    #[DataProvider('gioHopLe')]
    public function test_gio_hop_le(string $v, int $tu, int $den): void
    {
        $this->gio($v);
        $this->la(58)->getJson(self::URL)->assertOk()->assertJsonPath('gio_bao', ['tu' => $tu, 'den' => $den]);
    }

    public static function gioKhongGioiHan(): array
    {
        return ['trống' => ['', 0], 'khoảng trắng' => ['  ', 0], 'null' => [null, 0], 'chữ h' => ['4h-22h', 1], 'giờ 25' => ['25:00-3:00', 1],
            'phút 60' => ['4:60-5:00', 1], 'bằng nhau' => ['4:00-4:00', 1], '24:30' => ['4:00-24:30', 1], 'đầu 24' => ['24:00-6:00', 1], 'một giờ' => ['4:00', 1]];
    }

    #[DataProvider('gioKhongGioiHan')]
    public function test_gio_sai_hoac_trong_thi_khong_gioi_han(?string $v, int $canhBao): void
    {
        $this->gio($v);
        Log::spy();
        $this->la(58)->getJson(self::URL)->assertOk()->assertJsonPath('gio_bao', null)->assertJsonPath('ke_hoach.0.id', 1);
        $canhBao ? Log::shouldHaveReceived('warning')->once() : Log::shouldNotHaveReceived('warning');
    }

    public function test_khong_co_dong_notice_time_thi_khong_gioi_han(): void
    {
        DB::table('ConfigApp')->where('Ten', 'Notice_time')->delete();
        Log::spy();
        $this->la(58)->getJson(self::URL)->assertOk()->assertJsonPath('gio_bao', null);
        Log::shouldNotHaveReceived('warning');
        DB::table('ConfigApp')->insert(['Ten' => 'Notice_time', 'GiaTri' => '6:00-20:00']); // đổi có hiệu lực ngay
        $this->getJson(self::URL)->assertJsonPath('gio_bao', ['tu' => 360, 'den' => 1200]);
    }
}
