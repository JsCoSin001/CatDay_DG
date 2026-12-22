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
    @Test fun wrongPlanCannotReview(){val s=B4State().choosePlan(p).copy(phase=B4Phase.RESOLVING);try{s.review(i.copy(planId=11),token,"QR");fail("Wrong plan")}catch(_:IllegalArgumentException){}}
    @Test fun savingCannotCancel(){val s=B4State().choosePlan(p).copy(phase=B4Phase.SAVING);assertEquals(s,s.cancelReview());assertFalse(s.canConfirm)}
    @Test fun scannerOverflowAndLockedFramesDiscard(){val f=B4ScannerFrame();repeat(2001){assertNull(f.key('a'.code,false,it.toLong(),true))};assertNull(f.key('b'.code,false,2002,true));assertNull(f.key(0,true,2003,true));f.key('x'.code,false,2004,false);f.key('y'.code,false,2005,true);assertNull(f.key(0,true,2006,true));f.key('Q'.code,false,2007,true);assertEquals("Q",f.key(0,true,2008,true))}
}
