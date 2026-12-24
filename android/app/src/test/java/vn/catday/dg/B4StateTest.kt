package vn.catday.dg
import org.junit.Assert.*
import org.junit.Test
class B4StateTest {
    private val p=PlanSummary(10,"P","Customer",8,5,3)
    private val i=ExportItem("le",187,10,"P","Customer","SP","Wire",200,500,300,"LOT","worker","time",false,"","")
    private val token="a".repeat(64)
    @Test fun scanOnlyWithReadyPlan(){assertFalse(B4State().canScan);val s=B4State().choosePlan(p);assertTrue(s.canScan);assertFalse(s.copy(summaryFresh=false).canScan);assertFalse(s.copy(phase=B4Phase.RESOLVING).canScan)}
    @Test fun reviewLocksScanAndKeepsOneCandidate(){val s=B4State().choosePlan(p).copy(phase=B4Phase.RESOLVING).review(i,token,"QR");assertFalse(s.canScan);assertTrue(s.canConfirm);assertEquals(i,s.item);val c=s.cancelReview();assertTrue(c.canScan);assertNull(c.item);assertNull(c.snapshot)}
    @Test fun reviewKhongConGhiChu(){val s=B4State().choosePlan(p).copy(phase=B4Phase.RESOLVING).review(i.copy(revision=3,plannedLengthM=180,lengthMismatch=true),token,"QR");assertTrue(s.canConfirm);assertEquals(3L,s.item?.revision);assertEquals(180L,s.item?.plannedLengthM);assertTrue(s.item?.lengthMismatch==true)}
    @Test fun lechChuaDongYKhongGui(){val k=i.copy(lengthM=180,plannedLengthM=200,lengthMismatch=true);assertEquals(-20L,k.chenhLechM);assertNull(k.xacNhanLechGuiDi(false));assertEquals(true,k.xacNhanLechGuiDi(true))}
    @Test fun khongLechLuonGuiFalse(){assertEquals(0L,i.chenhLechM);assertEquals(false,i.xacNhanLechGuiDi(false));assertEquals(false,i.xacNhanLechGuiDi(true))}
    @Test fun dongBoLoaiKhongCoKeHoach(){val chiCat=TienDoSanPham("SP","Wire",TienDoLoai(0,0,0),TienDoLoai(2,1,0));assertEquals(listOf("Cắt lẻ"),chiCat.dong().map{it.first});val ca=TienDoSanPham("SP","Wire",TienDoLoai(1,1,0),TienDoLoai(3,2,1));assertEquals(listOf("Lấy nguyên" to TienDoLoai(1,1,0),"Cắt lẻ" to TienDoLoai(3,2,1)),ca.dong())}
    @Test fun planSummaryGiuMacDinhCu(){val c=PlanSummary(10,"P","C",8,5,3);assertEquals(0,c.planned);assertTrue(c.products.isEmpty())}
    @Test fun planSummaryCoKienThieu(){val c=PlanSummary(10,"P","C",5,2,2,planned=5,missing=1);assertEquals(1,c.missing);try{PlanSummary(10,"P","C",5,2,3,planned=5,missing=1);fail("Sai bất biến")}catch(_:IllegalArgumentException){};assertEquals(0,TienDoLoai(3,3,1).missing);assertEquals(0,PlanSummary(10,"P","C",8,5,3).missing)}
    private val khong=TienDoLoai(0,0,0)
    private fun keHoach(vararg sp:Pair<TienDoLoai,TienDoLoai>):PlanSummary {
        val ds=sp.mapIndexed{n,(chan,le)->TienDoSanPham("SP$n","Wire",chan,le)};val tat=ds.flatMap{listOf(it.whole,it.cut)}
        return PlanSummary(10,"P","C",tat.sumOf{it.executed},tat.sumOf{it.exported},tat.sumOf{it.choXuat},tat.sumOf{it.planned},ds,tat.sumOf{it.missing})
    }
    private fun kiem(k:PlanSummary,sanPham:String,le:String,chan:String,choLe:String,choChan:String)=assertEquals(listOf(sanPham,le,chan,choLe,choChan),listOf(k.sanPham.chu(),k.cuonLe.chu(),k.cuonChan.chu(),k.choXuatLe,k.choXuatChan))
    @Test fun tienDoKeHoach2029()=kiem(keHoach(khong to TienDoLoai(1,1,1),khong to TienDoLoai(3,3,0)),"2/2/1","4/4/1","-/-/-","3","-")
    @Test fun tienDoXuatMotPhanChuaTinhLaDu()=kiem(keHoach(khong to TienDoLoai(7,7,1)),"1/1/0","7/7/1","-/-/-","6","-")
    @Test fun tienDoMoiCatMotPhan()=kiem(keHoach(khong to TienDoLoai(2,1,0)),"1/0/0","2/1/0","-/-/-","1","-")
    @Test fun tienDoCoCaChanVaLe(){kiem(keHoach(TienDoLoai(5,5,5) to TienDoLoai(4,4,1)),"1/1/0","4/4/1","5/5/5","3","0");kiem(keHoach(TienDoLoai(5,3,2) to khong),"1/0/0","-/-/-","5/3/2","-","1")}
    @Test fun tienDoCoKienThieu()=kiem(keHoach(khong to TienDoLoai(5,5,2,1)),"1/1/0","5/5/2","-/-/-","2","-")
    @Test fun tienDoVuotKeHoachPhaiXuatHet(){kiem(keHoach(khong to TienDoLoai(1,2,1)),"1/1/0","1/2/1","-/-/-","1","-");kiem(keHoach(khong to TienDoLoai(0,2,0)),"1/1/0","0/2/0","-/-/-","2","-")}
    @Test fun wrongPlanCannotReview(){val s=B4State().choosePlan(p).copy(phase=B4Phase.RESOLVING);try{s.review(i.copy(planId=11),token,"QR");fail("Wrong plan")}catch(_:IllegalArgumentException){}}
    @Test fun savingCannotCancel(){val s=B4State().choosePlan(p).copy(phase=B4Phase.SAVING);assertEquals(s,s.cancelReview());assertFalse(s.canConfirm)}
    @Test fun scannerOverflowAndLockedFramesDiscard(){val f=B4ScannerFrame();repeat(2001){assertNull(f.key('a'.code,false,it.toLong(),true))};assertNull(f.key('b'.code,false,2002,true));assertNull(f.key(0,true,2003,true));f.key('x'.code,false,2004,false);f.key('y'.code,false,2005,true);assertNull(f.key(0,true,2006,true));f.key('Q'.code,false,2007,true);assertEquals("Q",f.key(0,true,2008,true))}
}
