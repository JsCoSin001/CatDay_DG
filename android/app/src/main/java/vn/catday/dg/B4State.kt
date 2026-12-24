package vn.catday.dg

/** Một loại kiện của một sản phẩm: số theo kế hoạch, đã làm (đã cắt/lấy), đã xuất. */
data class TienDoLoai(val planned:Int,val executed:Int,val exported:Int,val missing:Int=0) {
    val coViec get()=planned>0 || executed>0
    val lamDu get()=executed>=planned
    /** Đã làm vượt kế hoạch thì phải xuất hết số đã làm. */
    val xuatDu get()=exported>=maxOf(planned,executed)
    val choXuat get()=executed-exported-missing
}
/** Ba số trên thẻ tiến độ: kế hoạch / đã cắt (lấy) / đã xuất. */
data class BaSo(val keHoach:Int,val daLam:Int,val daXuat:Int) {
    fun chu()=if(keHoach==0 && daLam==0)"-/-/-" else "$keHoach/$daLam/$daXuat"
}
data class TienDoSanPham(val code:String,val name:String,val whole:TienDoLoai,val cut:TienDoLoai) {
    /** Các dòng cần hiện, theo thứ tự lấy nguyên rồi cắt lẻ; bỏ loại không có kế hoạch và chưa làm. */
    fun dong()=listOf("Lấy nguyên" to whole,"Cắt lẻ" to cut).filter{it.second.planned>0 || it.second.executed>0}
}
data class PlanSummary(val id:Long,val code:String,val customer:String,val executed:Int,val exported:Int,val pending:Int,val planned:Int=0,val products:List<TienDoSanPham> = emptyList(),val missing:Int=0) {
    // Kiện thiếu sau kiểm kê không tính vào chờ xuất (spec 7.4).
    init { require(id>0 && executed>=0 && exported>=0 && pending>=0 && planned>=0 && missing>=0 && executed.toLong()==exported.toLong()+pending+missing) }
    /** Đếm mã sản phẩm; mã được tính là đã làm/đã xuất khi đủ cả cuộn chẵn và cuộn lẻ. */
    val sanPham get()=products.filter{it.whole.coViec || it.cut.coViec}.let{ds->BaSo(ds.size,ds.count{it.whole.lamDu && it.cut.lamDu},ds.count{it.whole.xuatDu && it.cut.xuatDu})}
    /** Cuộn lẻ đếm theo đoạn cắt ra. */
    val cuonLe get()=tong(products.map{it.cut})
    val cuonChan get()=tong(products.map{it.whole})
    val choXuatLe get()=choXuat(products.map{it.cut})
    val choXuatChan get()=choXuat(products.map{it.whole})
    private fun tong(ds:List<TienDoLoai>)=BaSo(ds.sumOf{it.planned},ds.sumOf{it.executed},ds.sumOf{it.exported})
    private fun choXuat(ds:List<TienDoLoai>)=if(ds.none{it.coViec})"-" else ds.sumOf{it.choXuat}.toString()
}
data class ExportItem(val kind:String,val historyId:Long,val planId:Long,val planCode:String,val customer:String,val productCode:String,val productName:String,val lengthM:Long,val startMarker:Long?,val endMarker:Long?,val sourceCode:String,val performedBy:String,val performedAt:String,val exported:Boolean,val exportedBy:String,val exportedAt:String,val revision:Long=0,val plannedLengthM:Long=lengthM,val lengthMismatch:Boolean=false) {
    init { require(kind in setOf("chan","le") && historyId>0 && planId>0 && lengthM>0 && (startMarker==null)==(endMarker==null)) }
    /** Chiều dài thực tế trừ kế hoạch (âm = thiếu). */
    val chenhLechM get()=lengthM-plannedLengthM
    /** Giá trị gửi cho length_diff_acknowledged; null = kiện lệch chưa được người dùng chọn "Có", không được gửi. */
    fun xacNhanLechGuiDi(dongY:Boolean):Boolean?=if(!lengthMismatch)false else if(dongY)true else null
}
enum class B4Phase { SELECT_PLAN, READY, RESOLVING, REVIEW, SAVING, RECOVERY }
data class B4State(val plan:PlanSummary?=null,val item:ExportItem?=null,val snapshot:String?=null,val rawQr:String="",val phase:B4Phase=B4Phase.SELECT_PLAN,val summaryFresh:Boolean=false) {
    val canScan get()=phase==B4Phase.READY && plan!=null && summaryFresh
    val canConfirm get()=phase==B4Phase.REVIEW && item!=null && !item.exported && item.planId==plan?.id && snapshot?.matches(Regex("[a-f0-9]{64}"))==true
    fun choosePlan(p:PlanSummary)=B4State(plan=p,phase=B4Phase.READY,summaryFresh=true)
    fun clearCandidate()=copy(item=null,snapshot=null,rawQr="",phase=if(plan==null)B4Phase.SELECT_PLAN else B4Phase.READY)
    fun cancelReview()=if(phase==B4Phase.REVIEW)clearCandidate() else this
    fun review(i:ExportItem,token:String,raw:String):B4State {
        require(phase==B4Phase.RESOLVING && i.planId==plan?.id && !i.exported && token.matches(Regex("[a-f0-9]{64}")))
        return copy(item=i,snapshot=token,rawQr=raw,phase=B4Phase.REVIEW)
    }
}
object B4RecoveryRules {
    fun verifiedExport(item:ExportItem,kind:String,id:Long,plan:Long)=item.exported && item.kind==kind && item.historyId==id && item.planId==plan && item.exportedBy.isNotBlank() && item.exportedAt.isNotBlank()
    fun definitiveRejection(outcome:String)=outcome=="NOT_COMMITTED"
}
/** ENTER-framed generic wedge. Drop entire overflow frame, never submit tail. */
class B4ScannerFrame {
    private val buffer=StringBuilder()
    private var discard=false
    private var last=0L
    fun invalidate(){if(buffer.isNotEmpty())discard=true;buffer.clear()}
    fun reset(){buffer.clear();discard=false;last=0L}
    fun key(c:Int,enter:Boolean,time:Long,allowed:Boolean):String? {
        if(time-last>1500){buffer.clear();discard=false}
        last=time
        if(!allowed){buffer.clear();discard=!enter;return null}
        if(enter){val result=if(discard)null else buffer.toString().takeIf{it.isNotBlank()};reset();return result}
        if(c>=32&&c!=127){if(buffer.length+Character.charCount(c)>2000){discard=true;buffer.clear()}else if(!discard)buffer.appendCodePoint(c)}
        return null
    }
}
