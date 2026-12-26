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
    /**
     * Gỡ kết nối cũ rồi mới nối: thư viện dùng chung một kết nối cho cả app, đang nối mà nối thêm lần nữa thì Android không báo onConnected,
     * app sẽ chờ mãi và báo không kết nối được (gặp khi đóng rồi mở lại màn hình app, hoặc dịch vụ in của máy tự khởi động lại).
     */
    private fun ketNoi(){
        noi=CompletableDeferred()
        try{may.deInitPrinterService(app)}catch(_:IllegalArgumentException){} // chưa nối lần nào
        may.initPrinterService(app,object:InitPrinterCallback{
            // Android tự nối lại khi dịch vụ in khởi động lại, nên luôn mở lượt chờ hiện tại.
            override fun onConnected(){noi.complete(Unit)}
            override fun onDisconnected(){noi=CompletableDeferred()}
        })
    }
    private suspend fun choNoi(ms:Long)=withTimeoutOrNull(ms){noi.await()}!=null
    /** Trạng thái máy in; mất kết nối thì nối lại một lần. Chưa gửi tem nào nên nối lại không làm in hai lần. */
    private suspend fun trangThai():Int{
        if(choNoi(1000)){val ma=may.printerStatus;if(ma!=-1 && ma!=1)return ma}
        ketNoi()
        return if(choNoi(4000))may.printerStatus else -1
    }
    override suspend fun print(label:LabelPayload):String?=withContext(Dispatchers.IO){
        cauLoiMay(trangThai())?.let{return@withContext it}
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
        /** 0 là giấy cuộn liền, 1 là tem rời có khe. Anh Bill chốt 25/12: cuộn liền, xé tay. */
        const val GIAY_LIEN=0
        /**
         * Đẩy thêm sau tem, 8 đơn vị là 1 mm. Đo trên máy thật 26/12: từ đầu in tới vạch xé khoảng 6 mm, nên 64 (8 mm) chừa khoảng 2 mm bên phải.
         * Dưới 48 thì vạch xé cắt vào tem. Khoảng 6 mm bên trái tem sau là phần giấy này để lại, không giảm bằng số này được.
         */
        const val DAY_GIAY=64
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
