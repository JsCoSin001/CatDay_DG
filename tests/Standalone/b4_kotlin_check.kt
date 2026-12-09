// No Android/JUnit dependency; actual pure Kotlin code only.
import vn.catday.dg.*
fun main(){
    var n=0
    fun checkIt(name:String,v:Boolean){check(v){name};println("PASS $name");n++}
    val e=ExportSegmentLabel(187,"TP.32400606","Cable",200,500,300,1129,"SOURCE","DH001_01","A","worker","2026-12-08")
    checkIt("approved QR",QrXuatKhoBuilder.build(e)=="xuat;v1;le;187;TP.32400606;200;500;300;1129;DH001_01")
    checkIt("canonical percent and UTF8",QrXuatKhoBuilder.build(e.copy(productCode="A;B%+",planCode="đ"))=="xuat;v1;le;187;A%3BB%25%2B;200;500;300;1129;%C4%91")
    checkIt("history identity",QrXuatKhoBuilder.build(e)!=QrXuatKhoBuilder.build(e.copy(historyId=188)))
    val rem=RemainingReelLabel("cuontp;B;500;ABC",e.productCode,e.productName,e.sourceId,e.sourceCode,300,0,300,"worker","time")
    val labels=TemCuonDayBuilder.build(CutLabelData(e,rem));checkIt("stable remaining QR",labels.size==2&&labels[1].qr==rem.rawQr)
    checkIt("no zero label",TemCuonDayBuilder.build(CutLabelData(e,rem.copy(lengthM=0))).size==1)
    val p=PlanSummary(10,"P","A",8,5,3);val i=ExportItem("le",187,10,"P","A","SP","Cable",200,500,300,"LOT","worker","time",false,"","")
    checkIt("no plan no scan",!B4State().canScan);val ready=B4State().choosePlan(p);checkIt("ready scan",ready.canScan);checkIt("stale summary no scan",!ready.copy(summaryFresh=false).canScan)
    val s=ready.copy(phase=B4Phase.RESOLVING).review(i,"a".repeat(64),"QR")
    checkIt("review locks scan",!s.canScan&&s.canConfirm);checkIt("note 501 denied",!s.copy(note="đ".repeat(501)).canConfirm);checkIt("500 emoji allowed",s.copy(note="😀".repeat(500)).canConfirm)
    checkIt("cancel clears note and candidate",s.copy(note="A").cancelReview().let{it.note.isEmpty()&&it.item==null&&it.canScan});checkIt("saving not cancel",s.copy(phase=B4Phase.SAVING).cancelReview().phase==B4Phase.SAVING)
    checkIt("wrong plan denied",runCatching{ready.copy(phase=B4Phase.RESOLVING).review(i.copy(planId=11),"a".repeat(64),"QR")}.isFailure)
    val f=B4ScannerFrame();repeat(2001){f.key('a'.code,false,it.toLong(),true)};f.key('b'.code,false,2002,true);checkIt("overflow discards entire frame",f.key(0,true,2003,true)==null)
    f.key('x'.code,false,2004,false);f.key('y'.code,false,2005,true);checkIt("locked frame tail ignored",f.key(0,true,2006,true)==null);f.key('Q'.code,false,2007,true);checkIt("new frame accepted",f.key(0,true,2008,true)=="Q")
    val saved=i.copy(exported=true,exportedBy="Wh02",exportedAt="2026-12-08T00:00:00Z");checkIt("recover real actor",B4RecoveryRules.verifiedExport(saved,"le",187,10));checkIt("typed ID mismatch",!B4RecoveryRules.verifiedExport(saved,"chan",187,10));checkIt("unverified actor",!B4RecoveryRules.verifiedExport(saved.copy(exportedBy=""),"le",187,10));checkIt("only explicit rejection",B4RecoveryRules.definitiveRejection("NOT_COMMITTED")&&!B4RecoveryRules.definitiveRejection("409"))
    println("KOTLIN PURE $n PASS")
}
