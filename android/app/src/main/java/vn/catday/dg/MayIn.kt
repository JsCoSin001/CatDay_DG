package vn.catday.dg

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.imin.printer.INeoPrinterCallback
import com.imin.printer.InitPrinterCallback
import com.imin.printer.PrinterHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Máy có đầu in hay không, theo tên hãng. Zebra TC21 và Genymotion không có: trả null thì app ẩn mọi phần in. */
fun taoMayIn(context:Context):LabelPrintService?=when{
    BuildConfig.MAY_IN_THU->MayInThu(context)
    laIMin(Build.MANUFACTURER,Build.BRAND)->MayInIMin(context)
    else->null
}
fun laIMin(vararg ten:String?)=ten.any{it.orEmpty().contains("imin",ignoreCase=true)}

/** Mã trạng thái của iMin thành câu báo; null là in được. 8 là sắp hết giấy, vẫn in. */
fun cauLoiMay(ma:Int):String?=when(ma){
    0,8->null
    -1,1->ChuIn.KHONG_NOI
    3->"Nắp máy in đang mở."
    4,5->"Đầu in quá nóng. Chờ máy nguội." // tài liệu iMin ghi 4 là dao cắt hoặc quá nhiệt; máy cầm tay không có dao cắt
    7->"Máy in hết giấy."
    else->"Máy in báo lỗi (mã $ma)."
}

/** iMin Swift 2 Ultra, thư viện IminPrinterLibrary 2.0, giấy cuộn liền. */
class MayInIMin(context:Context):LabelPrintService{
    private val app=context.applicationContext
    private val may get()=PrinterHelper.getInstance()
    @Volatile private var noi=CompletableDeferred<Unit>()
    init{ketNoi()}
    private fun ketNoi(){
        val lan=CompletableDeferred<Unit>();noi=lan
        may.initPrinterService(app,object:InitPrinterCallback{
            override fun onConnected(){lan.complete(Unit)}
            // Dịch vụ in của máy tắt giữa chừng: lần in sau nối lại.
            override fun onDisconnected(){if(noi===lan)noi=CompletableDeferred()}
        })
    }
    override suspend fun print(label:LabelPayload):String?=withContext(Dispatchers.IO){
        if(!noi.isCompleted){ketNoi();withTimeoutOrNull(3000){noi.await()}?:return@withContext ChuIn.KHONG_NOI}
        cauLoiMay(may.printerStatus)?.let{return@withContext it}
        val anh=VeTem.xoay(VeTem.ve(label));val xong=CompletableDeferred<Boolean>()
        may.setPrinterMode(GIAY_LIEN)
        may.printBitmap(anh,object:INeoPrinterCallback(){
            override fun onRunResult(ok:Boolean){xong.complete(ok)}
            override fun onReturnString(s:String?){}
            override fun onRaiseException(ma:Int,s:String?){xong.complete(false)}
            // Tài liệu iMin ghi trái nhau mã nào là in được (0 hay 1): chỉ coi là đã in xong, lỗi hay không thì đọc printerStatus bên dưới.
            override fun onPrintResult(ma:Int,s:String?){xong.complete(true)}
        })
        may.printAndFeedPaper(DAY_GIAY)
        val duoc=xong.await();val ma=may.printerStatus
        cauLoiMay(ma)?:if(duoc)null else "Máy in báo lỗi (mã $ma)."
    }
    private companion object{
        /** 0 là giấy cuộn liền, 1 là tem rời có khe. Anh Bill chốt 25/12: cuộn liền rộng 50 mm, xé tay. */
        const val GIAY_LIEN=0
        /** Đẩy thêm để vạch xé không phạm vào tem; chỉnh theo máy thật (dự kiến 8 đơn vị là 1 mm). */
        const val DAY_GIAY=120
    }
}

/**
 * Chạy thử khi chưa có máy (build với -PCATDAY_MAY_IN_THU=true): lưu ảnh tem vào Android/data/vn.catday.dg/files/tem-thu.
 * Muốn thử lỗi thì ghi mã trạng thái (7 hết giấy, 3 nắp mở, 5 nóng, 1 mất kết nối, 0 không trả lời) vào file loi.txt cùng chỗ, xóa file là in lại được.
 */
class MayInThu(context:Context):LabelPrintService{
    private val thuMuc=File(context.getExternalFilesDir(null),"tem-thu")
    override suspend fun print(label:LabelPayload):String?=withContext(Dispatchers.IO){
        thuMuc.mkdirs();kotlinx.coroutines.delay(900)
        val loi=File(thuMuc,"loi.txt").takeIf{it.exists()}?.readText()?.trim()?.toIntOrNull()
        if(loi==0)awaitCancellation()
        loi?.let(::cauLoiMay)?.let{return@withContext it}
        val anh=VeTem.ve(label)
        File(thuMuc,"${System.currentTimeMillis()}-${label.loai.name.lowercase()}-${label.dai}m.png").outputStream().use{anh.compress(Bitmap.CompressFormat.PNG,100,it)}
        null
    }
}
