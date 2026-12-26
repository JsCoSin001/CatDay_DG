package vn.catday.dg
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
class InTemTest {
    private fun tem(qr:String)=LabelPayload(LoaiTem.DOAN_CAT,qr,"QA",60,emptyList(),"—")
    private fun viec(id:Long,coTem:Boolean=true,tuThe:Boolean=false)=ViecIn(ViecIn.khoaDoan(id),"Đoạn 60 m","723 → 663",if(coTem)tem("q$id") else null,id,tuThe)
    /** Máy in giả: mỗi lần in lấy một kết quả, hết thì in được. */
    private class May(vararg kq:suspend ()->String?):LabelPrintService{
        val daIn=mutableListOf<String>();private val hang=ArrayDeque(kq.toList())
        override suspend fun print(label:LabelPayload):String?{daIn+=label.qr;return hang.removeFirstOrNull()?.invoke()}
    }
    private suspend fun HangChoIn.cho(dk:(List<ViecIn>)->Boolean){withTimeout(3000){while(!dk(viec.value))delay(2)}}
    private fun HangChoIn.tt()=viec.value.map{it.khoa to it.trangThai}
    private fun thu(f:suspend CoroutineScope.()->Unit)=runBlocking{val c=CoroutineScope(coroutineContext+Job());try{c.f()}finally{c.cancel()}}
    private val khongLay:suspend (Long)->LabelPayload={error("không được hỏi máy chủ")}

    @Test fun printsInCutOrderOneAtATime()=thu{
        val xong=CompletableDeferred<String?>();val may=May({xong.await()});val h=HangChoIn(this,may,khongLay)
        h.tuIn("a",viec(1));h.tuIn("b",viec(2));h.cho{it[0].trangThai==TrangThaiIn.DANG_IN}
        assertEquals(listOf("q1"),may.daIn);assertEquals(TrangThaiIn.CHO,h.viec.value[1].trangThai)
        xong.complete(null);h.cho{l->l.all{it.trangThai==TrangThaiIn.XONG}};assertEquals(listOf("q1","q2"),may.daIn)
    }
    @Test fun errorWaitsForUserAndDoesNotBlockNext()=thu{
        val may=May({"Máy in hết giấy."});val h=HangChoIn(this,may,khongLay)
        h.tuIn("a",viec(1));h.tuIn("b",viec(2));h.cho{l->l.none{it.dangCho}}
        assertEquals(listOf("c1" to TrangThaiIn.LOI,"c2" to TrangThaiIn.XONG),h.tt());assertEquals("Máy in hết giấy.",h.viec.value[0].loi)
        delay(30);assertEquals(listOf("q1","q2"),may.daIn)
        h.inLai("c1");h.cho{it.single().trangThai==TrangThaiIn.XONG};assertEquals(listOf("q1","q2","q1"),may.daIn);assertEquals("",h.viec.value[0].loi)
    }
    @Test fun lateAnswerAfterTimeoutChangesNothing()=thu{
        val muon=CompletableDeferred<String?>();val may=May({muon.await()});val h=HangChoIn(this,may,khongLay,hanMs=40)
        h.tuIn("a",viec(1));h.cho{it.single().trangThai==TrangThaiIn.LOI};assertEquals(ChuIn.QUA_GIO,h.viec.value[0].loi)
        muon.complete(null);delay(20);assertEquals(TrangThaiIn.LOI,h.viec.value[0].trangThai)
    }
    @Test fun printerCrashIsReportedAsDisconnected()=thu{
        val h=HangChoIn(this,May({throw IllegalStateException("x")}),khongLay)
        h.tuIn("a",viec(1));h.cho{it.single().trangThai==TrangThaiIn.LOI};assertEquals(ChuIn.KHONG_NOI,h.viec.value[0].loi)
    }
    @Test fun recoveringTheSameCutTwicePrintsOnce()=thu{
        val may=May();val h=HangChoIn(this,may,khongLay)
        h.tuIn("a",viec(1));h.cho{it.single().trangThai==TrangThaiIn.XONG};h.tuIn("a",viec(1));delay(20);assertEquals(listOf("q1"),may.daIn)
    }
    @Test fun missingLabelDataAsksServerOnlyWhenUserReprints()=thu{
        val hoi=mutableListOf<Long>();val may=May();val h=HangChoIn(this,may,{hoi+=it;if(hoi.size==1)throw java.io.IOException() else tem("mới")})
        h.tuIn("a",viec(7,coTem=false));delay(20);assertEquals(listOf("c7" to TrangThaiIn.LOI),h.tt());assertEquals(ChuIn.THIEU_DU_LIEU,h.viec.value[0].loi);assertTrue(hoi.isEmpty())
        h.inLai("c7");h.cho{hoi.size==1 && it.single().trangThai==TrangThaiIn.LOI};assertEquals(ChuIn.THIEU_DU_LIEU,h.viec.value[0].loi)
        h.inLai("c7");h.cho{it.single().trangThai==TrangThaiIn.XONG};assertEquals(listOf("mới"),may.daIn)
    }
    @Test fun cardReprintReportsResultAndServerRefusal()=thu{
        val xong=mutableListOf<String>();val choi=mutableListOf<String>();val may=May()
        val h=HangChoIn(this,may,{if(it==2L)throw ApiError(409,"CUT_EXPORTED","Đoạn này đã xuất kho.") else tem("q$it")},{xong+=it.khoa},{v,l->choi+=v.khoa+" "+l})
        h.them(viec(1,false,true));h.them(viec(1,false,true));h.them(viec(2,false,true));h.cho{l->l.none{it.dangCho}}
        assertEquals(listOf("q1"),may.daIn);assertEquals(listOf("c1"),xong);assertEquals(listOf("c2 Đoạn này đã xuất kho."),choi);assertEquals(listOf("c1" to TrangThaiIn.XONG),h.tt())
    }
    @Test fun refusedReprintLeavesTheErrorCard()=thu{
        val choi=mutableListOf<String>();val h=HangChoIn(this,May(),{throw ApiError(404,"CUT_NOT_FOUND","Không tìm thấy đoạn cắt.")},tuChoi={_,l->choi+=l})
        h.tuIn("a",viec(1,coTem=false));h.inLai("c1");h.cho{it.isEmpty()};assertEquals(listOf("Không tìm thấy đoạn cắt."),choi)
    }
    @Test fun cuttingTheReelAgainDropsItsUnprintedReelLabel()=thu{
        val h=HangChoIn(this,May({"Máy in hết giấy."}),khongLay)
        h.them(ViecIn(ViecIn.khoaCuon(9,174),"Cuộn còn lại 563 m","LOT",tem("r")));h.them(ViecIn(ViecIn.khoaCuon(91,175),"Cuộn còn lại 20 m","KHÁC",tem("k")));h.cho{l->l.none{it.dangCho}}
        h.boCuon(9);assertEquals(listOf("r91/175"),h.viec.value.map{it.khoa})
    }
    @Test fun logoutWhilePrintingClearsEverything()=thu{
        val muon=CompletableDeferred<String?>();val may=May({muon.await()});val h=HangChoIn(this,may,khongLay)
        h.tuIn("a",viec(1));h.tuIn("b",viec(2));h.cho{it[0].trangThai==TrangThaiIn.DANG_IN};h.xoa();muon.complete(null);delay(20)
        assertTrue(h.viec.value.isEmpty());assertEquals(listOf("q1"),may.daIn)
        h.tuIn("c",viec(3));h.cho{it.singleOrNull()?.trangThai==TrangThaiIn.XONG}
    }
    @Test fun qrOnLabelReadsBackExactly(){
        for(v in listOf("xuat;v1;le;174;TP.32401200;100;663;563;1267;981","xuat;v1;le;10174;TP.33501300;1000;2000;1000;11267;KH%20b%E1%BB%95%20sung","xuat;v1;le;10174;TP.32702200.ABCDEF;12500;1003;863;11372;DONHANG-2026-0001234_01","E1-266028/4-07-00","Cuộn đặc biệt")){
            val o=QuyTacTem.oQr(v);val n=o.size;val mep=IntArray(n+1){QuyTacTem.mepO(it,n)};val le=20;val canh=QuyTacTem.CANH_QR+2*le
            // Mọi mã cùng một cạnh; ô nhỏ nhất vẫn từ nửa mm, các ô lệch nhau tối đa 1 chấm.
            assertEquals(0,mep[0]);assertEquals(QuyTacTem.CANH_QR,mep[n]);val rong=(0 until n).map{mep[it+1]-mep[it]};assertTrue(rong.min()>=4 && rong.max()-rong.min()<=1)
            fun o(i:Int)=(0 until n).firstOrNull{i>=mep[it] && i<mep[it+1]}
            val px=IntArray(canh*canh){i->val x=o(i%canh-le);val y=o(i/canh-le);if(x!=null && y!=null && o[y][x])0 else 0xFFFFFF}
            val anh=com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(canh,canh,px)))
            assertEquals(v,com.google.zxing.qrcode.QRCodeReader().decode(anh).text)
        }
    }
    @Test fun longQrTextIsSplitNeverShortened(){
        val v="xuat;v1;le;10174;TP.33501300;1000;2000;1000;11267;KH-2026-12-0015-BOSUNG-LAN2-RAT-DAI";val hai=QuyTacTem.tachDoi(v)
        assertEquals(v,hai.joinToString(""));assertTrue(hai[0].endsWith(";"));assertEquals("ABCDE",QuyTacTem.tachDoi("ABCDE").joinToString(""))
    }
    @Test fun tooWideTextGetsEllipsisAndLongNameWraps(){
        assertEquals("Công ty",QuyTacTem.catBot("Công ty"){it.length<=7});assertEquals("Công…",QuyTacTem.catBot("Công ty TNHH"){it.length<=6})
        assertEquals(listOf("QZJP2-C/XLPO","1x50mm2-SG"),QuyTacTem.haiDong("QZJP2-C/XLPO 1x50mm2-SG"){it.length<=14});assertNull(QuyTacTem.haiDong("a b c"){it.length<=1})
        assertEquals(listOf("Dây điện","mềm tròn"),QuyTacTem.haiDongCat("Dây điện mềm tròn"){it.length<=9});assertEquals(listOf("Dây điện","mềm tròn…"),QuyTacTem.haiDongCat("Dây điện mềm tròn 4x2.5"){it.length<=9})
        assertEquals(listOf("ABCDE","FGHI…"),QuyTacTem.haiDongCat("ABCDEFGHIJKLM"){it.length<=5})
    }
    @Test fun printerStatusTextsAndDeviceDetection(){
        assertNull(cauLoiMay(0));assertNull(cauLoiMay(8));assertEquals("Máy in hết giấy.",cauLoiMay(7));assertEquals("Nắp máy in đang mở.",cauLoiMay(3))
        assertEquals("Đầu in quá nóng. Chờ máy nguội.",cauLoiMay(5));assertEquals(ChuIn.KHONG_NOI,cauLoiMay(-1));assertEquals("Máy in báo lỗi (mã 99).",cauLoiMay(99))
        assertTrue(laIMin("iMin","I24M01"));assertFalse(laIMin("Zebra Technologies","Zebra"));assertFalse(laIMin("Genymobile",null))
    }
}
