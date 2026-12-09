package vn.catday.dg
import org.junit.Assert.*
import org.junit.Test
class B4RecoveryRulesTest {
    private val i=ExportItem("le",187,10,"P","Customer","SP","Wire",200,500,300,"LOT","worker","time",true,"Wh02","2026-12-08T01:00:00Z")
    @Test fun recoveryRequiresExactIdentityAndActualMetadata(){assertTrue(B4RecoveryRules.verifiedExport(i,"le",187,10));assertFalse(B4RecoveryRules.verifiedExport(i,"chan",187,10));assertFalse(B4RecoveryRules.verifiedExport(i.copy(exported=false),"le",187,10));assertFalse(B4RecoveryRules.verifiedExport(i.copy(exportedBy=""),"le",187,10));assertFalse(B4RecoveryRules.verifiedExport(i.copy(exportedAt=""),"le",187,10))}
    @Test fun onlyExplicitRejectionClearsPending(){assertTrue(B4RecoveryRules.definitiveRejection("NOT_COMMITTED"));listOf("","UNKNOWN","NOT_EXPORTED","409","500").forEach{assertFalse(B4RecoveryRules.definitiveRejection(it))}}
}
