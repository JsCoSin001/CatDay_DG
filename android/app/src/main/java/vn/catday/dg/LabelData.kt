package vn.catday.dg

data class ExportSegmentLabel(val historyId:Long,val productCode:String,val productName:String,val lengthM:Long,val startMarker:Long,val endMarker:Long,val sourceId:Long,val sourceCode:String,val planCode:String,val customer:String?,val performedBy:String?,val performedAt:String?)
data class RemainingReelLabel(val rawQr:String,val productCode:String,val productName:String,val sourceId:Long,val sourceCode:String,val lengthM:Long,val startMarker:Long,val endMarker:Long,val performedBy:String?,val performedAt:String?)
data class CutLabelData(val exportSegment:ExportSegmentLabel,val remainingReel:RemainingReelLabel?)
enum class LoaiTem{DOAN_CAT,CUON_CON_LAI}
/** Nội dung in trên tem 100 × 50 mm (spec 2026-12-24). dong là bốn dòng nhãn và nội dung, khach chỉ có ở tem đoạn cắt. */
data class LabelPayload(val loai:LoaiTem,val qr:String,val ten:String,val dai:Long,val dong:List<Pair<String,String>>,val khach:String)
object QrXuatKhoBuilder {
    private fun encode(s:String):String {
        require(s.isNotEmpty() && s.none { it.code<32 || it.code==127 })
        return buildString { for (b in s.toByteArray(Charsets.UTF_8)) { val v=b.toInt() and 255; if(v in 65..90 || v in 97..122 || v in 48..57 || v in listOf(45,46,95,126)) append(v.toChar()) else {append('%');append("0123456789ABCDEF"[v shr 4]);append("0123456789ABCDEF"[v and 15])} } }
    }
    fun build(data:ExportSegmentLabel):String {
        require(data.historyId>0 && data.sourceId>0 && data.lengthM>0)
        return listOf("xuat","v1","le",data.historyId.toString(),encode(data.productCode),data.lengthM.toString(),data.startMarker.toString(),data.endMarker.toString(),data.sourceId.toString(),encode(data.planCode)).joinToString(";").also{require(it.length<=2000)}
    }
}
object TemCuonDayBuilder {
    const val LOT="Lot"
    private fun chu(s:String?)=s?.trim().orEmpty().ifEmpty{"—"}
    /** Cuộn lẻ tách từ cuộn chẵn mang nguyên chuỗi tem cuontp;Lot;dài;mã: dòng Lot chỉ ghi phần Lot. */
    private fun lot(ma:String)=ma.split(';').let{if(it.size>=3 && it[0]=="cuontp")it[1] else ma}
    private val GIO=Regex("""(\d{4})-(\d{2})-(\d{2})[ T](\d{2}:\d{2}).*""")
    /** Máy chủ ghi giờ Việt Nam dạng 2026-12-09 14:18:06. */
    private fun gio(s:String?)=GIO.matchEntire(s.orEmpty())?.destructured?.let{(n,t,g,h)->"$g/$t/$n $h"}?:chu(s)
    fun build(data:CutLabelData):List<LabelPayload> = buildList {
        val e=data.exportSegment
        add(LabelPayload(LoaiTem.DOAN_CAT,QrXuatKhoBuilder.build(e),e.productName.ifBlank{e.productCode},e.lengthM,
            listOf("Mốc" to "${e.startMarker} → ${e.endMarker}","Kế hoạch" to e.planCode,LOT to lot(e.sourceCode),"Ngày xuất" to gio(e.performedAt)),chu(e.customer)))
        data.remainingReel?.takeIf{it.lengthM>0}?.let { r ->
            require(r.rawQr.isNotBlank())
            add(LabelPayload(LoaiTem.CUON_CON_LAI,r.rawQr,r.productName.ifBlank{r.productCode},r.lengthM,
                listOf("Mốc" to "${r.startMarker} → ${r.endMarker}",LOT to lot(r.sourceCode),"Cắt lần cuối" to gio(r.performedAt),"Người cắt" to chu(r.performedBy)),""))
        }
    }
}
/** In một tem. Trả null khi máy in báo xong, ngược lại là câu báo lỗi cho người dùng. */
interface LabelPrintService { suspend fun print(label:LabelPayload):String? }
