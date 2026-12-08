package vn.catday.dg
import org.junit.Test
import org.junit.Assert.*
class RulesTest {
    @Test fun forwardAndReverse(){assertEquals(1800L,Rules.fullMarkers(1000,2000,1)?.after(200));assertEquals(1200L,Rules.fullMarkers(1000,1000,-1)?.after(200))}
    @Test fun partialCannotExceedStock(){assertNull(Rules.partialMarkers(1000,1800)?.after(801));assertEquals(1000L,Rules.partialMarkers(1000,1800)?.after(800))}
    @Test fun planParser(){assertEquals(listOf(100L,200L),Rules.cuts("100; 200;"));assertNull(Rules.cuts("100;;200"));assertNull(Rules.cuts("100;0"));assertNull(Rules.cuts("2147483647;1"))}
}
