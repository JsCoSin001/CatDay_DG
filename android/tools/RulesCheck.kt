package vn.catday.dg
fun main(){
    var n=0
    fun checkCase(name:String,ok:Boolean){check(ok){name};println("PASS $name");n++}
    checkCase("full forward",Rules.fullMarkers(1000,2000,1)==Rules.Markers(1000,2000,1))
    checkCase("full reverse",Rules.fullMarkers(1000,1000,-1)==Rules.Markers(2000,1000,-1))
    checkCase("full negative start rejected",Rules.fullMarkers(1000,999,1)==null)
    checkCase("unset direction rejected",Rules.fullMarkers(1000,2000,0)==null)
    checkCase("forward after 200 m",Rules.fullMarkers(1000,2000,1)?.after(200)==1800L)
    checkCase("reverse after 200 m",Rules.fullMarkers(1000,1000,-1)?.after(200)==1200L)
    checkCase("partial uses current markers",Rules.partialMarkers(1000,1800)?.after(100)==1700L)
    checkCase("partial reverse",Rules.partialMarkers(1800,1000)?.after(100)==1100L)
    checkCase("partial empty rejected",Rules.partialMarkers(1000,1000)==null)
    checkCase("cut over remaining rejected",Rules.partialMarkers(1000,1800)?.after(801)==null)
    checkCase("zero cut rejected",Rules.partialMarkers(1000,1800)?.after(0)==null)
    checkCase("exact remaining accepted",Rules.partialMarkers(1000,1800)?.after(800)==1000L)
    checkCase("B2 parser",Rules.cuts("100; 200;")==listOf(100L,200L))
    checkCase("empty parser",Rules.cuts(" ; ")==emptyList<Long>())
    listOf("100;;200","100,200","100.5","100;0","-1","2147483648","2147483647;1").forEach{checkCase("reject $it",Rules.cuts(it)==null)}
    checkCase("positive prefix",Rules.cuts("+100;200")==listOf(100L,200L))
    checkCase("zero whole accepted",Rules.integer("0",0)==0L)
    checkCase("negative whole rejected",Rules.integer("-1",0)==null)
    checkCase("safe markers",Rules.marker("9007199254740991")==9007199254740991L && Rules.marker("9007199254740992")==null)
    println("$n checks passed")
}
