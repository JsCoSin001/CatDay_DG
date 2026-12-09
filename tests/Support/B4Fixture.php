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
