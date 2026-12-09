package vn.catday.dg

data class ExportSegmentLabel(val historyId:Long,val productCode:String,val productName:String,val lengthM:Long,val startMarker:Long,val endMarker:Long,val sourceId:Long,val sourceCode:String,val planCode:String,val customer:String?,val performedBy:String?,val performedAt:String?)
data class RemainingReelLabel(val rawQr:String,val productCode:String,val productName:String,val sourceId:Long,val sourceCode:String,val lengthM:Long,val startMarker:Long,val endMarker:Long,val performedBy:String?,val performedAt:String?)
data class CutLabelData(val exportSegment:ExportSegmentLabel,val remainingReel:RemainingReelLabel?)
data class LabelPayload(val title:String,val qr:String,val fields:Map<String,String>)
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
    fun build(data:CutLabelData):List<LabelPayload> = buildList {
        val e=data.exportSegment
        add(LabelPayload("XUẤT LẺ",QrXuatKhoBuilder.build(e),mapOf("Mã vật tư" to e.productCode,"Tên sản phẩm" to e.productName,"Chiều dài" to "${e.lengthM} m","Số đầu" to e.startMarker.toString(),"Số cuối" to e.endMarker.toString(),"Nguồn" to e.sourceCode,"Kế hoạch" to e.planCode,"Khách hàng" to e.customer.orEmpty(),"Người thực hiện" to e.performedBy.orEmpty(),"Thời gian" to e.performedAt.orEmpty())))
        data.remainingReel?.takeIf{it.lengthM>0}?.let { r ->
            require(r.rawQr.isNotBlank())
            add(LabelPayload("CUỘN CÒN LẠI",r.rawQr,mapOf("Mã vật tư" to r.productCode,"Tên sản phẩm" to r.productName,"Chiều dài" to "${r.lengthM} m","Số đầu" to r.startMarker.toString(),"Số cuối" to r.endMarker.toString(),"Nguồn" to r.sourceCode,"Người thực hiện" to r.performedBy.orEmpty(),"Thời gian" to r.performedAt.orEmpty())))
        }
    }
}
/** Future adapter only. No print implementation or simulated print success. */
interface LabelPrintService { suspend fun print(label:LabelPayload) }
