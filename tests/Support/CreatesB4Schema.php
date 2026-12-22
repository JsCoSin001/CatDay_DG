<?php
namespace Tests\Support;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;
use Illuminate\Database\Schema\Blueprint;
trait CreatesB4Schema
{
    use CreatesFactoryFlowSchema;
    protected function createB4Schema(bool $migrate=true):void
    {
        // The inherited helper drops tables: force and verify isolated memory first.
        config(['database.default'=>'sqlite','database.connections.sqlite.database'=>':memory:','database.connections.sqlite.url'=>null,'app.key'=>'base64:'.base64_encode(str_repeat('q',32))]);
        DB::purge('sqlite');
        $db=DB::connection()->getPdo();
        $list=$db->query('PRAGMA database_list')->fetchAll(\PDO::FETCH_ASSOC);
        if(count($list)!==1 || $list[0]['file']!=='')throw new \RuntimeException('Test requires isolated SQLite memory DB');
        $this->createFactoryFlowSchema();
        Schema::create('roles',function(Blueprint $t){$t->increments('role_id');$t->string('role_name')->unique();});
        Schema::create('user_roles',function(Blueprint $t){$t->integer('user_id');$t->integer('role_id');$t->primary(['user_id','role_id']);});
        DB::unprepared("CREATE TABLE B3ThaoTac(ThuTu INTEGER PRIMARY KEY AUTOINCREMENT, MaThaoTac TEXT NOT NULL UNIQUE,Loai TEXT NOT NULL CHECK(Loai IN('TAKE','CUT')),LichSu_ID INTEGER NOT NULL,KeHoach_ID INTEGER NOT NULL,KeHoachHang_ID INTEGER NOT NULL,TonCuonLe_ID INTEGER,TTCuonDay_ID INTEGER NOT NULL,QuyCachCuonChan_ID INTEGER,RawQr TEXT NOT NULL,NguoiGuiGoc_ID INTEGER NOT NULL,NguoiGuiGoc TEXT NOT NULL,TrangThai TEXT NOT NULL CHECK(TrangThai IN('ACTIVE','HUY')),TruocJson TEXT NOT NULL,SauJson TEXT NOT NULL,UNIQUE(Loai,LichSu_ID))");
        // Bảng phiên bản B3 và hai trigger cập nhật lịch sử, chép nguyên văn Migration_B2B3_ExecutionEdit_20261026.sql (B4 dùng làm revision).
        DB::unprepared("CREATE TABLE IF NOT EXISTS B3PhienBanDuLieu(Khoa TEXT PRIMARY KEY,GiaTri INTEGER NOT NULL CHECK(GiaTri>=0));
INSERT OR IGNORE INTO B3PhienBanDuLieu VALUES('FACTORY',0);
CREATE TRIGGER IF NOT EXISTS TR_EE_LichSuLayCuon_UPDATE AFTER UPDATE ON LichSuLayCuon
BEGIN
 UPDATE B3PhienBanDuLieu SET GiaTri=GiaTri+1 WHERE Khoa='FACTORY';
 INSERT INTO B3PhienBanDuLieu(Khoa,GiaTri) VALUES('SOURCE:' || OLD.TTCuonDay_ID,1) ON CONFLICT(Khoa) DO UPDATE SET GiaTri=GiaTri+1;
 INSERT INTO B3PhienBanDuLieu(Khoa,GiaTri) VALUES('SOURCE:' || NEW.TTCuonDay_ID,1) ON CONFLICT(Khoa) DO UPDATE SET GiaTri=GiaTri+1;
END;
CREATE TRIGGER IF NOT EXISTS TR_EE_LichSuCat_UPDATE AFTER UPDATE ON LichSuCat
BEGIN
 UPDATE B3PhienBanDuLieu SET GiaTri=GiaTri+1 WHERE Khoa='FACTORY';
 INSERT INTO B3PhienBanDuLieu(Khoa,GiaTri) VALUES('REEL:' || OLD.TonCuonLe_ID,1) ON CONFLICT(Khoa) DO UPDATE SET GiaTri=GiaTri+1;
 INSERT INTO B3PhienBanDuLieu(Khoa,GiaTri) VALUES('REEL:' || NEW.TonCuonLe_ID,1) ON CONFLICT(Khoa) DO UPDATE SET GiaTri=GiaTri+1;
END;");
        if($migrate)$this->applyB4Schema();
        // Bảng kiểm kê (CSDL đích phải đã áp Migration_KiemKe_20261217.sql); tóm tắt B4 đọc kiện thiếu từ đây.
        $db->exec(B4Fixture::KIEM_KE_DDL);
        B4Fixture::insert($db);
    }
    protected function applyB4Schema():void
    {
        DB::connection()->getPdo()->exec(file_get_contents(base_path('database/sql/Migration_B4_20261208.sql')));
    }
}
