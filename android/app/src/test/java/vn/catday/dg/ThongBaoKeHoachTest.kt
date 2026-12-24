package vn.catday.dg

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Quy tắc báo và nhắc kế hoạch (spec 2026-12-23, mục 6). Giờ đưa từ ngoài vào, không phụ thuộc múi giờ của máy chạy test. */
class ThongBaoKeHoachTest {
    private fun luc(gio:String,ngay:Int=23)=LocalDateTime.parse("2026-12-${ngay}T$gio:00").atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant().toEpochMilli()
    private val phut=60_000L
    private val gioKho=GioBao(4*60,22*60)
    private fun kh(id:Long)=KeHoachMoi(id,"KH$id","Đông Nam",2,"2026-12-23T01:15:00Z")
    private fun ph(vararg ids:Long,gio:GioBao?=gioKho,kiemKe:Boolean=false)=PhanHoi(kiemKe,gio,ids.map(::kh))
    private fun TheoDoi.ids()=chuaNhan.map{it.id}
    private fun Viec.ids()=bao.map{it.id}
    /** Một vòng: hỏi được máy chủ rồi quyết định báo hay nhắc. */
    private fun TheoDoi.vong(p:PhanHoi,luc:Long)=nhanPhanHoi(p,luc).nhip(luc)

    @Test fun `ke hoach moi bao mot lan`(){
        val t0=luc("08:00")
        val (a,v)=TheoDoi().vong(ph(1,2),t0)
        assertEquals(listOf(1L,2L),v.ids());assertFalse(v.nhac)
        val (b,w)=a.vong(ph(1,2),t0+3*phut)
        assertTrue(w.ids().isEmpty());assertFalse(w.nhac)
        assertEquals(listOf(3L),b.vong(ph(1,2,3),t0+6*phut).second.ids())
    }
    @Test fun `nhac chung sau 10 phut va lap lai`(){
        val t0=luc("08:00")
        var t=TheoDoi().vong(ph(1,2),t0).first
        t.nhip(t0+10*phut-1).let{assertFalse(it.second.nhac)}
        t.nhip(t0+10*phut).let{assertTrue(it.second.nhac);assertTrue(it.second.bao.isEmpty());t=it.first}
        assertFalse(t.nhip(t0+19*phut).second.nhac)
        assertTrue(t.nhip(t0+20*phut).second.nhac)
    }
    @Test fun `mo xem thi roi danh sach va ngung nhac, cho gui len may chu`(){
        val t0=luc("08:00")
        val t=TheoDoi().vong(ph(1),t0).first.mo(1)
        assertEquals(setOf(1L),t.choGui);assertTrue(t.ids().isEmpty())
        assertFalse(t.nhip(t0+30*phut).second.nhac)
        // Gửi lỗi mạng: máy chủ vẫn trả kế hoạch này là chưa nhận, app không báo lại.
        val (u,v)=t.vong(ph(1),t0+30*phut)
        assertTrue(v.bao.isEmpty());assertFalse(v.nhac);assertTrue(u.ids().isEmpty());assertEquals(setOf(1L),u.choGui)
        assertTrue(u.daGui(1).choGui.isEmpty())
    }
    @Test fun `phan hoi cu ve sau khi mo khong lam ke hoach hien lai`(){
        val t0=luc("08:00")
        val t=TheoDoi().vong(ph(1,2),t0).first.mo(1).nhanPhanHoi(ph(1,2),t0+3*phut)
        assertEquals(listOf(2L),t.ids())
    }
    @Test fun `mo lai ke hoach da gui thi khong gui nua`(){
        val t=TheoDoi().mo(1).daGui(1).mo(1)
        assertTrue(t.choGui.isEmpty())
    }
    @Test fun `chuyen di roi chuyen lai thi bao nhu moi`(){
        val t0=luc("08:00")
        val daNhan=TheoDoi().vong(ph(1),t0).first.mo(1).daGui(1).vong(ph(),t0+phut).first
        val (t,v)=daNhan.vong(ph(1),t0+30*phut)
        assertEquals(listOf(1L),v.ids())
        assertEquals(setOf(1L),t.mo(1).choGui) // xem lần nữa phải gửi lại
        val chuaNhan=TheoDoi().vong(ph(1),t0).first.vong(ph(),t0+3*phut).first
        assertEquals(listOf(1L),chuaNhan.vong(ph(1),t0+6*phut).second.ids())
    }
    @Test fun `rut hoac lam xong thi mat, khong keu`(){
        val t0=luc("08:00")
        val (t,v)=TheoDoi().vong(ph(1),t0).first.vong(ph(),t0+12*phut)
        assertTrue(t.ids().isEmpty());assertTrue(v.bao.isEmpty());assertFalse(v.nhac)
    }
    @Test fun `mat mang van nhac ke hoach da biet`(){
        val t0=luc("08:00")
        val t=TheoDoi().vong(ph(1),t0).first.matMang(t0+3*phut)
        assertEquals("Mất kết nối máy chủ",t.dongCoDinh(t0+3*phut))
        assertTrue(t.nhip(t0+10*phut).second.nhac)
        assertEquals("Đang chờ kế hoạch mới",t.nhanPhanHoi(ph(1),t0+12*phut).dongCoDinh(t0+12*phut))
    }
    @Test fun `het phien thi khong hoi nua`(){
        val t0=luc("08:00")
        val t=TheoDoi().vong(ph(1),t0).first.hetPhien()
        assertFalse(t.canHoi(t0+60*phut));assertEquals("Đăng nhập lại để nhận kế hoạch",t.dongCoDinh(t0))
        assertTrue(t.ids().isEmpty())
    }
    @Test fun `dang kiem ke giu lai, xong moi bao`(){
        val t0=luc("08:00")
        val (a,v)=TheoDoi().vong(ph(1),t0).first.vong(ph(kiemKe=true),t0+12*phut)
        assertTrue(v.bao.isEmpty());assertFalse(v.nhac)
        assertFalse(a.nhip(t0+40*phut).second.nhac)
        assertEquals(listOf(1L,2L),a.vong(ph(1,2),t0+42*phut).second.ids())
    }
    @Test fun `bien gio lam viec`(){
        val t=TheoDoi(gio=gioKho)
        assertEquals(listOf(false,true,true,false),listOf("03:59","04:00","21:59","22:00").map{t.trongGio(luc(it))})
        val dem=TheoDoi(gio=GioBao(22*60,6*60))
        assertEquals(listOf(false,true,true,true,false),listOf("21:59","22:00","00:00","05:59","06:00").map{dem.trongGio(luc(it))})
        assertTrue(TheoDoi(gio=null).trongGio(luc("02:00")))
        assertTrue(TheoDoi(gio=GioBao(0,1440)).trongGio(luc("23:59")))
    }
    @Test fun `ngoai gio khong bao khong nhac, 4 gio bao tat ca`(){
        val toi=TheoDoi().vong(ph(1),luc("21:55")).first
        assertFalse(toi.nhip(luc("22:05")).second.nhac)
        val (dem,v)=toi.vong(ph(1,2),luc("23:00"))
        assertTrue(v.bao.isEmpty());assertFalse(v.nhac)
        assertEquals(listOf(1L),dem.ids()) // kế hoạch lập trong đêm chưa hiện trước giờ mở
        assertEquals("Ngoài giờ làm việc, báo lại từ 4:00",dem.dongCoDinh(luc("23:00")))
        assertEquals(listOf(1L,2L),dem.vong(ph(1,2),luc("04:00",24)).second.ids())
    }
    @Test fun `4 gio ma mat mang van bao ke hoach da biet`(){
        val dem=TheoDoi().vong(ph(1),luc("21:55")).first.nhip(luc("22:00")).first
        assertEquals(listOf(1L),dem.matMang(luc("04:00",24)).nhip(luc("04:00",24)).second.ids())
    }
    @Test fun `khong gioi han gio thi bao ca dem`(){
        assertEquals(listOf(1L),TheoDoi().vong(ph(1,gio=null),luc("02:00")).second.ids())
    }
    @Test fun `nhip hoi may chu`(){
        val t0=luc("08:00")
        assertTrue(TheoDoi().canHoi(t0))
        val t=TheoDoi().vong(ph(1),t0).first
        assertFalse(t.canHoi(t0+3*phut-1));assertTrue(t.canHoi(t0+3*phut))
        assertEquals(3*phut,t.cho(t0))
        val h=t.nhanPhanHoi(ph(1),t0+9*phut)
        assertEquals(phut,h.cho(t0+9*phut)) // lần nhắc phút thứ 10 đến trước lần hỏi phút thứ 12
        val dem=TheoDoi().vong(ph(),luc("22:30")).first
        assertFalse(dem.canHoi(luc("23:29")));assertTrue(dem.canHoi(luc("23:30")));assertEquals(60*phut,dem.cho(luc("22:30")))
        val sang=dem.nhanPhanHoi(ph(),luc("03:58",24))
        assertFalse(sang.canHoi(luc("03:59",24)));assertEquals(2*phut,sang.cho(luc("03:58",24)));assertTrue(sang.canHoi(luc("04:00",24)))
        assertEquals(phut,TheoDoi().vong(ph(),luc("21:59")).first.cho(luc("21:59"))) // dậy đúng giờ đóng để đổi dòng cố định
    }
    @Test fun `doi gio khi dang chay`(){
        val t=TheoDoi().vong(ph(1),luc("20:00")).first
        val (u,v)=t.vong(ph(1,gio=GioBao(4*60,20*60)),luc("20:11"))
        assertFalse(u.trongGio(luc("20:11")));assertFalse(v.nhac)
        assertEquals(listOf(1L),u.vong(ph(1,gio=null),luc("21:11")).second.ids())
    }
    @Test fun `dong ho chinh lui van hoi va nhac`(){
        val t=TheoDoi().vong(ph(1),luc("10:00")).first
        assertTrue(t.canHoi(luc("08:00")));assertTrue(t.nhip(luc("08:00")).second.nhac)
        assertTrue(t.cho(luc("08:00")) in 0..3*phut)
    }
    @Test fun `doc phan hoi`(){
        val p=docPhanHoi(JSONObject("""{"success":true,"dang_kiem_ke":false,"gio_bao":{"tu":240,"den":1320},"ke_hoach":[{"id":7,"ma_ke_hoach":"1060","khach_hang":"Đông Nam","so_mat_hang":3,"lap_luc":"2026-12-23T01:15:00Z"},{"id":8,"ma_ke_hoach":"1061","khach_hang":"","so_mat_hang":1,"lap_luc":null}]}"""))
        assertEquals(PhanHoi(false,gioKho,listOf(KeHoachMoi(7,"1060","Đông Nam",3,"2026-12-23T01:15:00Z"),KeHoachMoi(8,"1061","",1,""))),p)
        assertNull(docPhanHoi(JSONObject("""{"dang_kiem_ke":true,"gio_bao":null,"ke_hoach":[]}""")).gio)
        assertThrows(Exception::class.java){docPhanHoi(JSONObject("""{"success":true}"""))}
        assertThrows(Exception::class.java){docPhanHoi(JSONObject("""{"dang_kiem_ke":false,"gio_bao":null}"""))}
    }
    @Test fun `la ke hoach moi toi khi duoc xem`(){
        val t=TheoDoi().vong(ph(1,2),luc("08:00")).first
        assertTrue(t.laMoi(1));assertFalse(t.laMoi(3))
        assertFalse(t.mo(1).laMoi(1));assertTrue(t.mo(1).laMoi(2))
    }
    @Test fun `chu gio lap va mo ta`(){
        assertEquals("Lập 08:15",chuLap("2026-12-23T01:15:00Z",luc("09:00")))
        assertEquals("Lập 23/12 08:15",chuLap("2026-12-23T01:15:00Z",luc("09:00",24)))
        assertEquals("",chuLap("",luc("09:00")))
        assertEquals("Đông Nam · 2 mặt hàng",kh(1).moTa)
        assertEquals("2 mặt hàng",kh(1).copy(khach="").moTa)
    }
}
