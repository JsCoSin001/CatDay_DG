package vn.catday.dg

data class PlanSummary(val id:Long,val code:String,val customer:String,val executed:Int,val exported:Int,val pending:Int) {
    init { require(id>0 && executed>=0 && exported>=0 && pending>=0 && executed.toLong()==exported.toLong()+pending) }
}
data class ExportItem(val kind:String,val historyId:Long,val planId:Long,val planCode:String,val customer:String,val productCode:String,val productName:String,val lengthM:Long,val startMarker:Long?,val endMarker:Long?,val sourceCode:String,val performedBy:String,val performedAt:String,val exported:Boolean,val exportedBy:String,val exportedAt:String,val revision:Long=0,val plannedLengthM:Long=lengthM,val lengthMismatch:Boolean=false) {
    init { require(kind in setOf("chan","le") && historyId>0 && planId>0 && lengthM>0 && (startMarker==null)==(endMarker==null)) }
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
