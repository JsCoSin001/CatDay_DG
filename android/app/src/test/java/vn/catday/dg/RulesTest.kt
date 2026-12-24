package vn.catday.dg
import org.junit.Test
import org.junit.Assert.*
class RulesTest {
    @Test fun forwardAndReverse(){assertEquals(1800L,Rules.fullMarkers(1000,2000,1)?.after(200));assertEquals(1200L,Rules.fullMarkers(1000,1000,-1)?.after(200))}
    @Test fun partialCannotExceedStock(){assertNull(Rules.partialMarkers(1000,1800)?.after(801));assertEquals(1000L,Rules.partialMarkers(1000,1800)?.after(800))}
    @Test fun goiYKhiGo(){
        val ds=listOf("1962","962","Kế hoạch Đông","KH-96","0058")
        assertEquals(listOf("962","1962","KH-96"),Rules.goiY(ds,"96"){it})
        assertEquals(listOf("962","1962"),Rules.goiY(ds," 962 "){it})
        assertEquals(listOf("Kế hoạch Đông"),Rules.goiY(ds,"HOACH dong"){it})
        assertEquals(listOf("KH-96"),Rules.goiY(ds,"kh-"){it})
        assertTrue(Rules.goiY(ds,"xyz"){it}.isEmpty());assertTrue(Rules.goiY(ds,"  "){it}.isEmpty())
    }
    @Test fun tuKhoaAll(){listOf("All","all","ALL"," all ").forEach{assertTrue(Rules.laTatCa(it))};listOf("","al","all1","a ll").forEach{assertFalse(Rules.laTatCa(it))}}
    @Test fun planParser(){assertEquals(listOf(100L,200L),Rules.cuts("100; 200;"));assertNull(Rules.cuts("100;;200"));assertNull(Rules.cuts("100;0"));assertNull(Rules.cuts("2147483647;1"))}
}
