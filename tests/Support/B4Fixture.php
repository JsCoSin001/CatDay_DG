<?php
namespace Tests\Support;

/** Synthetic identities shared by standalone and feature tests; never used on live data. */
final class B4Fixture
{
    public const ID=900001;
    public const OTHER=900002;
    public const WHOLE_QR='cuontp;B4TEST;500;FIXTURE-ONE';
    public const PART_QR='xuat;v1;le;900001;B4.TEST;200;500;300;900001;B4_QA_01';
    public const LAST_QR='xuat;v1;le;900002;B4.TEST;200;200;0;900002;B4_QA_01';
    /** Hai bảng kiểm kê chép nguyên văn DG_TonKhoBTP_v02/database/Migration_KiemKe_20261217.sql dòng 25–93 (CRLF đổi thành LF). */
    public const KIEM_KE_DDL=<<<'SQL'
CREATE TABLE KiemKeKho(
    id INTEGER PRIMARY KEY,
    MaDot TEXT NOT NULL UNIQUE,
    NgayKiemKe TEXT NOT NULL,
    TrangThai TEXT NOT NULL DEFAULT 'DANG_KIEM_KE'
        CHECK (TrangThai IN ('DANG_KIEM_KE','DA_XAC_NHAN','DA_DUYET','DA_DUYET_CO_LOI','HUY')),
    ThoiGianBatDau TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    ThoiGianXacNhan TEXT NULL,
    ThoiGianDuyet TEXT NULL,
    NguoiTao_ID INTEGER NOT NULL,
    NguoiDuyet_ID INTEGER NULL,
    NguoiTao TEXT NOT NULL,
    NguoiDuyet TEXT NULL,
    GhiChu TEXT NULL,
    PhienBan INTEGER NOT NULL DEFAULT 0
);

-- 2. Chi tiết đợt kiểm kê (handoff 7.2). Khóa ngoài RESTRICT: không xóa đợt còn dòng chi tiết.
CREATE TABLE KiemKeKhoChiTiet(
    id INTEGER PRIMARY KEY,
    KiemKeKho_ID INTEGER NOT NULL REFERENCES KiemKeKho(id) ON DELETE RESTRICT,
    LoaiDoiTuong TEXT NOT NULL
        CHECK (LoaiDoiTuong IN ('CUON_CHAN','CUON_LE','CHO_XUAT_CHAN','CHO_XUAT_LE','CHUA_DINH_DANH')),
    KhoaDoiTuong TEXT NOT NULL,
    DanhSachSP_ID INTEGER NULL,
    TTThanhPham_ID INTEGER NULL,
    TTCuonDay_ID INTEGER NULL,
    TonCuonLe_ID INTEGER NULL,
    LichSuCat_ID INTEGER NULL,
    LichSuLayCuon_ID INTEGER NULL,
    Lot TEXT NULL,
    MaBin TEXT NULL,
    MaCuon TEXT NULL,
    MaSP TEXT NULL,
    TenSP TEXT NULL,
    QuyCach INTEGER NULL,
    SoLuongHeThong INTEGER NULL,
    SoDauHeThong INTEGER NULL,
    SoCuoiHeThong INTEGER NULL,
    ChieuDaiHeThong INTEGER NULL,
    TrangThaiHeThong TEXT NULL,
    SoLuongThucTe INTEGER NULL
        CHECK (SoLuongThucTe IS NULL OR (typeof(SoLuongThucTe)='integer' AND SoLuongThucTe BETWEEN 0 AND 2147483647)),
    SoDauThucTe INTEGER NULL
        CHECK (SoDauThucTe IS NULL OR (typeof(SoDauThucTe)='integer' AND SoDauThucTe BETWEEN 0 AND 2147483647)),
    SoCuoiThucTe INTEGER NULL
        CHECK (SoCuoiThucTe IS NULL OR (typeof(SoCuoiThucTe)='integer' AND SoCuoiThucTe BETWEEN 0 AND 2147483647)),
    ChieuDaiThucTe INTEGER NULL
        CHECK (ChieuDaiThucTe IS NULL OR (typeof(ChieuDaiThucTe)='integer' AND ChieuDaiThucTe BETWEEN 0 AND 2147483647)),
    HeSoChieu INTEGER NULL CHECK (HeSoChieu IN (-1,1)),
    TrangThaiKiemDem TEXT NOT NULL DEFAULT 'CHUA_KIEM'
        CHECK (TrangThaiKiemDem IN ('CHUA_KIEM','DA_KIEM','MAC_DINH_0')),
    CachKiemDem TEXT NULL
        CHECK (CachKiemDem IN ('QUET_LAN_LUOT','NHAP_SO_LUONG','HIEU_CHINH_MOC')),
    QrDaQuetJson TEXT NOT NULL DEFAULT '[]',
    DuLieuNguonJson TEXT NOT NULL DEFAULT '{}',
    CanhBaoJson TEXT NOT NULL DEFAULT '[]',
    TrangThaiApDung TEXT NOT NULL DEFAULT 'CHO_DUYET'
        CHECK (TrangThaiApDung IN ('CHO_DUYET','DA_AP_DUNG','LOI_TON_0')),
    MaLoi TEXT NULL,
    NoiDungLoi TEXT NULL,
    NguoiKiemKe_ID INTEGER NULL,
    NguoiKiemKe TEXT NULL,
    ThoiGianKiemKe TEXT NULL,
    ThoiGianApDung TEXT NULL,
    GhiChu TEXT NULL,
    PhienBan INTEGER NOT NULL DEFAULT 0,
    UNIQUE (KiemKeKho_ID, KhoaDoiTuong)
);
SQL;
    public static function insert(\PDO $db): void
    {
        $q=function(string $sql,array $p=[])use($db){$s=$db->prepare($sql);$s->execute($p);return $s->fetchAll(\PDO::FETCH_ASSOC);};
        foreach(['Admin','Wh','Worker_WH'] as $role){if(!$q('SELECT role_id FROM roles WHERE role_name=?',[$role]))$q('INSERT INTO roles(role_name) VALUES(?)',[$role]);}
        foreach([[900001,'b4_qa_wh1','Wh'],[900002,'b4_qa_wh2','Wh'],[900003,'b4_qa_worker','Worker_WH'],[900004,'b4_qa_admin','Admin']] as [$id,$name,$role]){
            $q('INSERT INTO users(user_id,username,password_hash,is_active) VALUES(?,?,?,1)',[$id,$name,'disabled-fixture-no-login']);
            $q('INSERT INTO user_roles(user_id,role_id) SELECT ?,role_id FROM roles WHERE role_name=?',[$id,$role]);
        }
        $q("INSERT INTO DanhSachMaSP(id,Ma,Ten,DonVi,KieuSP) VALUES(900001,'B4.TEST','QA Cable','m','TP')");
        foreach([[900001,'E9-B4TEST/1-01-00',500,null,null,1],[900002,'E9-B4TESTPART/2-01-00',500,0,500,1],[900003,'E9-B4TESTLAST/3-01-00',200,0,200,1]] as [$id,$bin,$length,$start,$end,$qty]){
            $q('INSERT INTO TTThanhPham(id,DanhSachSP_ID,MaBin,NhapKho,Temp) VALUES(?,900001,?,1,0)',[$id,$bin]);
            $q("INSERT INTO TTNhapKhoTP(id,TTThanhPham_ID,TenSP,TongChieuDai,GhiChu,NguoiLam) VALUES(?,?,'QA Cable',?,'','qa')",[$id,$id,$length]);
            $q('INSERT INTO TTCuonDay(id,SoCuon,ChieuDai_1cuon,SoDau,SoCuoi,ThongTinNhapKho_ID) VALUES(?,?,?,?,?,?)',[$id,$qty,$length,$start,$end,$id]);
        }
        $q("INSERT INTO KeHoach(id,MaKeHoach,NgayKeHoach,NguoiNhan,TrangThai,Users_id) VALUES(900001,'B4_QA_01','2026-12-08','QA Customer','ACTIVE',900003),(900002,'B4_QA_02','2026-12-08','QA Other','ACTIVE',900003)");
        $q('INSERT INTO KeHoachHang(id,KeHoach_ID,DanhSachMaSP_ID) VALUES(900001,900001,900001),(900002,900002,900001)');
        $q('INSERT INTO KeHoachHangQuyCachCuonChan(id,KeHoachHang_ID,ChieuDai1Cuon,SoLuongCuonCanLay) VALUES(900001,900001,500,1)');
        $q("INSERT INTO TonCuonLe(id,MaCuon,TTThanhPham_ID,TTCuonDay_ID,SoDau,SoCuoi,TrangThai) VALUES(900001,'B4_LOT_A',900002,900002,0,300,'ACTIVE'),(900002,'B4_LOT_B',900003,900003,0,0,'HET')");
        $q('INSERT INTO KeHoachCatNhom(id,KeHoachHang_ID,TonCuonLe_ID) VALUES(900001,900001,900001),(900002,900001,900002)');
        $q('INSERT INTO KeHoachCatChiTiet(id,KeHoachCatNhom_ID,ChieuDaiCanCat) VALUES(900001,900001,200),(900002,900002,200),(900003,900001,100)');
        $q("INSERT INTO LichSuLayCuon(id,KeHoachHang_ID,TTCuonDay_ID,SoLuong,NguoiThucHien,GhiChu,QuyCachCuonChan_ID) VALUES(900001,900001,900001,1,'b4_qa_worker','__B3_OP__:qa-take',900001)");
        $q("INSERT INTO B3QrSuDung(RawQr,TrangThai,LichSuLayCuon_ID,NguoiThucHien) VALUES(?,'DA_LAY_NGUYEN',900001,'b4_qa_worker')",[self::WHOLE_QR]);
        foreach([[900001,500,300,'B4_LOT_A',900002],[900002,200,0,'B4_LOT_B',900003]] as [$id,$end,$after,$raw,$cd]){
            $q("INSERT INTO LichSuCat(id,KeHoachCatChiTiet_ID,TonCuonLe_ID,LoaiNguon,ChieuDaiCat,SoDauTruoc,SoCuoiTruoc,SoDauCat,SoCuoiCat,SoDauSau,SoCuoiSau,HeSoChieu,MaQuetThucTe,NguoiThucHien,GhiChu) VALUES(?,?,?,'CUON_LE',200,0,?,?,?,0,?,1,?,'b4_qa_worker',?)",[$id,$id,$id,$end,$end,$after,$after,$raw,'__B3_OP__:qa-cut-'.$id]);
            $q("INSERT INTO B3ThaoTac(MaThaoTac,Loai,LichSu_ID,KeHoach_ID,KeHoachHang_ID,TonCuonLe_ID,TTCuonDay_ID,RawQr,NguoiGuiGoc_ID,NguoiGuiGoc,TrangThai,TruocJson,SauJson) VALUES(?,'CUT',?,900001,900001,?,?,?,900003,'b4_qa_worker','ACTIVE','{}','{}')",['qa-cut-'.$id,$id,$id,$cd,$raw]);
        }
        $q("INSERT INTO B3ThaoTac(MaThaoTac,Loai,LichSu_ID,KeHoach_ID,KeHoachHang_ID,TTCuonDay_ID,QuyCachCuonChan_ID,RawQr,NguoiGuiGoc_ID,NguoiGuiGoc,TrangThai,TruocJson,SauJson) VALUES('qa-take','TAKE',900001,900001,900001,900001,900001,?,900003,'b4_qa_worker','ACTIVE','{}','{}')",[self::WHOLE_QR]);
    }
}
