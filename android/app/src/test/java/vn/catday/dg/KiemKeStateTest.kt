package vn.catday.dg
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
/** Phần tính toán màn kiểm kê; số liệu lấy đúng ví dụ của mô phỏng bản 6. */
class KiemKeStateTest {
    private val hcm=ZoneId.of("Asia/Ho_Chi_Minh")
    private fun j(s:String)=JSONObject(s)
    private fun loi(block:()->Unit){try{block();fail("Phải báo lỗi")}catch(_:IllegalArgumentException){}}
    private val sp="""{"id":5,"ma":"TP.32400606","ten":"Dây mẫu B"}"""
    private fun dong(them:String)=j("""{"id":7,"loai":"CUON_CHAN","khoa":"CHAN:5:265878:200","san_pham":$sp,"lot":"265878","quy_cach":200,"ma_cuon":null,"che_do":"TUNG_TEM","so_luong_thuc_te":47,"so_dau":null,"so_cuoi":null,"chieu_dai":null,"bat_thuong":false,"da_xuat":false,"ke_hoach":null,"qr":"cuontp;265878;200;A","cua_toi":{"so_tem":30,"so_luong":0,"so_lan_nhap":0,"thoi_gian":"2026-12-22T01:42:00.000Z"}}""").apply{val t=j(them);t.keys().forEach{put(it,t.get(it))}}
    private fun doiTuong(them:String)=j("""{"loai":"CHO_XUAT_LE","khoa":"CXL:187","san_pham":$sp,"lot":null,"quy_cach":null,"ma_cuon":null,"da_xuat":false,"ke_hoach":"DH001_01","xuat_boi":null,"xuat_luc":null,"he_thong":{"so_dau":500,"so_cuoi":200,"chieu_dai":300}}""").apply{val t=j(them);t.keys().forEach{put(it,t.get(it))}}

    @Test fun mocTheoMoPhong(){
        val m=MocNhap.tu(1000,1750,750)
        assertEquals(listOf<Any>(1000L,750L,1,1750L),listOf(m.dau,m.dai,m.chieu,m.cuoi))
        val c=m.suaCuoi("1700");assertEquals(listOf(950L,750L,1700L),listOf(c.dau,c.dai,c.cuoi));assertEquals(listOf("950","1700","750"),listOf(c.oDau(),c.oCuoi(),c.oDai()))
        val n=m.doiChieu(-1);assertEquals(250L,n.cuoi);assertEquals("250",n.oCuoi())
        assertEquals(1650L,m.suaDau("900").cuoi);assertEquals(1800L,m.suaDai("800").cuoi);assertEquals(1000L,m.suaDai("800").dau)
        assertEquals("",m.loi());assertEquals("",m.loiKhiLuu())
        val g=MocNhap.tu(500,200,300);assertEquals(listOf<Any>(500L,300L,-1,200L),listOf(g.dau,g.dai,g.chieu,g.cuoi))
        assertEquals("1000 → 1750 · 750 m · Thuận",ChuKK.moc(1000,1750,750));assertEquals("500 → 200 · 300 m · Nghịch",ChuKK.moc(500,200,300))
    }
    @Test fun mocBaoLoi(){
        val m=MocNhap.tu(1000,1750,750)
        assertEquals("Số đầu bằng số cuối (1000 = 1000) là lỗi thao tác. Nhập lại.",m.suaDai("0").loi())
        assertEquals("Số đầu hoặc số cuối tính ra bị âm (-250 → 500). Nhập lại.",m.suaCuoi("500").loi())
        val chu=m.suaDau("12a");assertEquals("Chỉ nhận số nguyên ≥ 0. Nhập lại.",chu.loi());assertEquals(1000L,chu.dau);assertEquals("12a",chu.oDau())
        assertEquals("Chỉ nhận số nguyên ≥ 0. Nhập lại.",m.suaDai("").loi());assertEquals("Chỉ nhận số nguyên ≥ 0. Nhập lại.",m.suaCuoi("2147483648").loi())
        assertEquals("Số đầu bằng số cuối (1000 = 1000) là lỗi thao tác. Nhập lại.",m.suaDai("0").loiKhiLuu())
        assertEquals("",m.suaDai("12a").doiChieu(-1).loi())
    }
    @Test fun khaiBaoMoiTuTinhSoDau(){
        assertEquals(1000L,KhaiBaoMoi("1750","750",1).dau());assertEquals(2500L,KhaiBaoMoi("1750","750",-1).dau());assertEquals("1000",KhaiBaoMoi("1750","750",1).oDau())
        assertEquals("Số đầu tính ra bị âm (-650). Nhập lại.",KhaiBaoMoi("100","750",1).loi());assertEquals("—",KhaiBaoMoi("100","750",1).oDau())
        assertEquals("Số đầu bằng số cuối (chiều dài 0) là lỗi thao tác. Nhập lại.",KhaiBaoMoi("1750","0",1).loi())
        assertEquals("Chỉ nhận số nguyên ≥ 0. Nhập lại.",KhaiBaoMoi("x","",1).loi());assertEquals("",KhaiBaoMoi("","",1).loi());assertNull(KhaiBaoMoi("","",1).dau())
        assertEquals("Chưa chọn sản phẩm trong danh sách gợi ý.",KhaiBaoMoi("1750","750",1).loiKhiLuu(false));assertEquals("Chưa nhập đủ số cuối và chiều dài dây.",KhaiBaoMoi("1750","",1).loiKhiLuu(true));assertEquals("",KhaiBaoMoi("1750","750",1).loiKhiLuu(true))
    }
    @Test fun soCuonDemDuoc(){
        assertEquals("Chưa nhập số cuộn đếm được lần này.",ChuKK.loiSoCuon(""));assertEquals("Chỉ nhận số nguyên ≥ 0.",ChuKK.loiSoCuon("3a"));assertNull(ChuKK.loiSoCuon("0"));assertNull(ChuKK.loiSoCuon("300"))
    }
    @Test fun lanDemGiuSoDaGuiKhiChuaBietKetQua(){
        // Nhập 30, mất phản hồi; sửa thành 35 rồi lưu lại: vẫn gửi 30 với cùng mã lần (máy chủ có thể đã ghi 30).
        val l=LanDem("u-1")
        assertFalse(l.khoa);assertEquals(30L,l.soGui("30"))
        val k=l.daGui(30);assertTrue(k.khoa);assertEquals("u-1",k.maLan);assertEquals(30L,k.soGui("35"));assertEquals(30L,k.soGui("abc"))
        assertNull(l.soGui("3a"))
    }
    @Test fun phanTrang15MucMotTrang(){
        val ds=(1..32).toList()
        assertEquals(Trang((1..15).toList(),1,3),Trang.cua(ds,1));assertEquals(Trang((31..32).toList(),3,3),Trang.cua(ds,3))
        assertEquals(Trang((31..32).toList(),3,3),Trang.cua(ds,9));assertEquals(Trang((1..15).toList(),1,3),Trang.cua(ds,0))
        assertEquals(Trang(emptyList<Int>(),1,1),Trang.cua(emptyList<Int>(),2))
    }
    @Test fun docTrangThai(){
        val t=DocKK.trangThai(j("""{"success":true,"co_kiem_ke":true,"co_quyen":true,"dot":{"id":1,"ma_dot":"KK-2026-12-22","bat_dau":"2026-12-22T01:00:00.000Z"},"cua_toi":{"so_dong":24,"so_lan":38}}"""))
        assertEquals(TrangThaiKK(true,true,1,"KK-2026-12-22","2026-12-22T01:00:00.000Z",24,38),t)
        assertEquals(TrangThaiKK(false,false,null,"","",0,0),DocKK.trangThai(j("""{"co_kiem_ke":false,"co_quyen":false,"dot":null,"cua_toi":null}""")))
        loi{DocKK.trangThai(j("""{"co_kiem_ke":true,"dot":null,"cua_toi":null}"""))}
        loi{DocKK.trangThai(j("""{"co_kiem_ke":true,"co_quyen":false,"dot":null,"cua_toi":null}"""))}
    }
    @Test fun docKetQuaQuet(){
        val ghi=DocKK.ketQua(j("""{"ket_qua":"DA_GHI","muc":"ok","thong_bao":"Đã ghi. Nhóm có 47 cuộn.","dong":${dong("{}")}}"""));assertEquals(MucBao.OK,ghi.muc);assertEquals(47L,ghi.dong!!.soLuong);assertEquals(30,ghi.dong!!.soTem)
        assertEquals("DA_QUET",DocKK.ketQua(j("""{"ket_qua":"DA_QUET","muc":"canh","thong_bao":"Bạn đã quét tem này, không tính thêm.","dong":${dong("{}")}}""")).ketQua)
        val khac=DocKK.ketQua(j("""{"ket_qua":"NGUOI_KHAC_DA_QUET","muc":"canh","thong_bao":"x","nguoi":"nguyenvana","thoi_gian":"2026-12-22T01:42:00.000Z"}"""));assertEquals("nguyenvana",khac.nguoi)
        val can=DocKK.ketQua(j("""{"ket_qua":"CAN_NHAP","muc":"ok","thong_bao":"","man":"CHO_XUAT_LE","doi_tuong":${doiTuong("{}")},"dong":null}"""));assertEquals(HeThongKK(null,500,200,300),can.doiTuong!!.heThong);assertNull(can.dong)
        loi{DocKK.ketQua(j("""{"ket_qua":"DA_GHI","thong_bao":"","dong":${dong("{}")}}"""))}
        loi{DocKK.ketQua(j("""{"ket_qua":"LA","muc":"ok","thong_bao":""}"""))}
        loi{DocKK.ketQua(j("""{"ket_qua":"CAN_NHAP","muc":"ok","thong_bao":"","man":"KHAC","doi_tuong":${doiTuong("{}")},"dong":null}"""))}
        loi{DocKK.ketQua(j("""{"ket_qua":"CAN_NHAP","muc":"ok","thong_bao":"","man":"CHO_XUAT_LE","doi_tuong":${doiTuong("""{"he_thong":{"so_luong":3}}""")},"dong":null}"""))}
        loi{DocKK.ketQua(j("""{"ket_qua":"DA_GHI","muc":"ok","thong_bao":"","dong":${dong("""{"cua_toi":{"so_tem":1}}""")}}"""))}
    }
    @Test fun doiGioUtcSangGioMay(){
        assertEquals("08:42",ChuKK.gio("2026-12-22T01:42:00.000Z",hcm));assertEquals("20/12",ChuKK.ngay("2026-12-20T03:00:00Z",hcm));assertEquals("",ChuKK.gio("sai",hcm));assertEquals("",ChuKK.gio(null,hcm))
    }
    @Test fun thongBaoQuetNhuMoPhong(){
        val chan=DocKK.ketQua(j("""{"ket_qua":"DA_GHI","muc":"ok","thong_bao":"","dong":${dong("{}")},"doi_tuong":${doiTuong("""{"loai":"CUON_CHAN","khoa":"CHAN:5:265878:200","lot":"265878","quy_cach":200,"ke_hoach":null,"he_thong":{"so_luong":500}}""")}}"""))
        assertEquals(BaoKK(MucBao.OK,"Đã ghi cuộn chẵn","TP.32400606 · Lot 265878 · 200 m · nhóm có 47 tem"),ChuKK.baoQuet(chan,hcm))
        val kien=DocKK.ketQua(j("""{"ket_qua":"DA_GHI","muc":"ok","thong_bao":"","dong":${dong("""{"loai":"CHO_XUAT_CHAN","khoa":"CXC:42","so_luong_thuc_te":1,"ke_hoach":"DH002_01","che_do":null,"lot":null}""")},"doi_tuong":${doiTuong("""{"loai":"CHO_XUAT_CHAN","khoa":"CXC:42","quy_cach":200,"ke_hoach":"DH002_01","he_thong":{"so_luong":1}}""")}}"""))
        assertEquals(BaoKK(MucBao.OK,"Đã ghi kiện lấy nguyên","Kiện 42 · DH002_01 · TP.32400606 · 200 m · 1 kiện"),ChuKK.baoQuet(kien,hcm))
        val xuat=DocKK.ketQua(j("""{"ket_qua":"DA_GHI","muc":"canh","thong_bao":"","dong":${dong("""{"loai":"CHO_XUAT_LE","khoa":"CXL:187","che_do":null}""")},"doi_tuong":${doiTuong("""{"da_xuat":true,"xuat_boi":"thukho02","xuat_luc":"2026-12-20T03:00:00Z"}""")}}"""))
        assertEquals(BaoKK(MucBao.CANH,"Kiện này đã xuất kho","Đoạn 187 xuất 20/12 bởi thukho02. Đã ghi dòng bất thường, không cộng vào tồn."),ChuKK.baoQuet(xuat,hcm))
        val khac=DocKK.ketQua(j("""{"ket_qua":"NGUOI_KHAC_DA_QUET","muc":"canh","thong_bao":"x","nguoi":"nguyenvana","thoi_gian":"2026-12-22T01:42:00.000Z"}"""))
        assertEquals(BaoKK(MucBao.CANH,"Cuộn này đã được nguyenvana quét","Lúc 08:42. Không tính thêm lần nữa."),ChuKK.baoQuet(khac,hcm))
    }
    @Test fun thongBaoLoi(){
        assertEquals(BaoKK(MucBao.LOI,"Đợt KK-2026-12-22 đã được duyệt","Không ghi thêm được. Lần quét vừa rồi không được lưu.") to true,ChuKK.baoLoi(409,"KIEM_KE_DOT_DONG","m","x","KK-2026-12-22"))
        assertEquals(BaoKK(MucBao.LOI,"Không ghi được: mã không phân biệt từng cuộn","E8-265878/5-07-00 là mã Bin. Bỏ tích \"Quét từng tem\" để nhập số lượng.") to false,ChuKK.baoLoi(422,"KIEM_KE_MA_KHONG_RIENG","m","E8-265878/5-07-00","K"))
        assertEquals(BaoKK(MucBao.LOI,"Chưa biết đã lưu hay chưa","Quét lại tem để kiểm tra.") to false,ChuKK.baoLoi(null,"","","x","K"))
        assertEquals(BaoKK(MucBao.LOI,"Chưa biết đã lưu hay chưa","Quét lại tem để kiểm tra.") to false,ChuKK.baoLoi(500,"","Lỗi","x","K"))
        assertEquals(BaoKK(MucBao.LOI,"Xoá thất bại","Chỉ xoá được dữ liệu do bạn quét.") to false,ChuKK.baoLoi(403,"KIEM_KE_KHONG_PHAI_CUA_BAN","Chỉ xoá được dữ liệu do bạn quét.","x","K","Xoá thất bại"))
    }
    @Test fun dongDanhSachNhuMoPhong(){
        fun h(s:String)=ChuKK.dongHien(DocKK.dong(dong(s)))
        assertEquals(DongHien("CUỘN CHẴN",0xFF0D6EFD,"TP.32400606 · Lot 265878","Quy cách 200 m · quét từng tem","30 cuộn"),h("{}"))
        assertEquals(DongHien("CUỘN CHẴN",0xFF0D6EFD,"TP.32400606 · Lot 265878","Quy cách 200 m · bạn nhập 2 lần","700 cuộn"),h("""{"che_do":"SO_LUONG","cua_toi":{"so_tem":0,"so_luong":700,"so_lan_nhap":2,"thoi_gian":null}}"""))
        assertEquals(DongHien("CUỘN LẺ",0xFF146C43,"E10-262446/5-03","Mốc 1000 → 1700","700 m"),h("""{"loai":"CUON_LE","khoa":"LE:3","ma_cuon":"E10-262446/5-03","che_do":null,"so_dau":1000,"so_cuoi":1700,"chieu_dai":700}"""))
        assertEquals(DongHien("CHỜ XUẤT – ĐOẠN CẮT",0xFF8A4B00,"Đoạn 187 · DH001_01","Mốc 500 → 220 · giảm","280 m"),h("""{"loai":"CHO_XUAT_LE","khoa":"CXL:187","ke_hoach":"DH001_01","che_do":null,"so_dau":500,"so_cuoi":220,"chieu_dai":280}"""))
        assertEquals(DongHien("CHỜ XUẤT – LẤY NGUYÊN",0xFF8A4B00,"Kiện 42 · DH002_01","Quy cách 200 m","1 kiện"),h("""{"loai":"CHO_XUAT_CHAN","khoa":"CXC:42","ke_hoach":"DH002_01","che_do":null,"so_luong_thuc_te":1}"""))
        // Hàng đã xuất kho: không có số thực tế, hiện "—" thay vì 0 (anh Bill chốt 22/12).
        assertEquals(DongHien("BẤT THƯỜNG",0xFFB42318,"Kiện 42 · DH002_01","Quy cách 200 m · đã xuất kho","—"),h("""{"loai":"CHO_XUAT_CHAN","khoa":"CXC:42","ke_hoach":"DH002_01","che_do":null,"so_luong_thuc_te":null,"bat_thuong":true,"da_xuat":true}"""))
        assertEquals(DongHien("BẤT THƯỜNG",0xFFB42318,"Đoạn 187 · DH001_01","đã xuất kho","—"),h("""{"loai":"CHO_XUAT_LE","khoa":"CXL:187","ke_hoach":"DH001_01","che_do":null,"bat_thuong":true,"da_xuat":true}"""))
        assertEquals(DongHien("BẤT THƯỜNG",0xFFB42318,"cuontp;264814;750;…","Chưa định danh","—"),h("""{"loai":"CHUA_DINH_DANH","khoa":"QR:cuontp;264814;750;2026110514","san_pham":null,"che_do":null,"bat_thuong":true,"qr":"cuontp;264814;750;2026110514"}"""))
    }
    @Test fun goTayMaGhiNgayThiHoiLai(){
        assertTrue(ChuKK.phaiHoiLai(" cuontp;266410;200;CAT01 ",true));assertTrue(ChuKK.phaiHoiLai("CUONTP;266410;200;CAT01;phu",true))
        // Không ghi ngay: có màn nhập phía sau hoặc máy chủ từ chối.
        for(qr in listOf("cuontp;266410;200","cuontp;266410;200; ","E15-265239/5-01","xuat;v1;le;174;TP.32401200;100;663;563;1267;981",""))assertFalse(qr,ChuKK.phaiHoiLai(qr,true))
        assertFalse(ChuKK.phaiHoiLai("cuontp;266410;200;CAT01",false))
    }
}
