package vn.catday.dg

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Hàng chờ in tem ở B3 (spec 2026-12-24-in-tem-android): in lần lượt, không tự in lại, chỉ nằm trong bộ nhớ.

enum class TrangThaiIn{CHO,DANG_IN,XONG,LOI}
/**
 * Một tem trong hàng chờ. khoa: cùng đoạn cắt thì cùng khóa; tem cuộn còn lại theo cuộn và lần cắt cuối.
 * tem null là chưa có dữ liệu, lấy từ máy chủ bằng lichSu ngay trước khi in.
 * tuThe: bấm in lại từ thẻ đã thực hiện.
 */
data class ViecIn(val khoa:String,val ten:String,val phu:String,val tem:LabelPayload?,val lichSu:Long=0,val tuThe:Boolean=false,val trangThai:TrangThaiIn=TrangThaiIn.CHO,val loi:String=""){
    val dangCho get()=trangThai==TrangThaiIn.CHO || trangThai==TrangThaiIn.DANG_IN
    companion object{
        fun khoaDoan(lichSu:Long)="c$lichSu"
        fun khoaCuon(cuon:Long,lichSu:Long)="${dauCuon(cuon)}$lichSu"
        fun dauCuon(cuon:Long)="r$cuon/"
    }
}

object ChuIn{
    const val KHONG_NOI="Không kết nối được máy in."
    const val QUA_GIO="Chưa rõ tem đã in chưa. Xem máy in trước khi bấm IN LẠI."
    const val THIEU_DU_LIEU="Chưa chuẩn bị được dữ liệu tem."
    /** Máy chủ trả chắc chắn đoạn này không còn được in lại, bấm lại cũng vậy. */
    private val TU_CHOI=setOf("CUT_NOT_FOUND","PLAN_NOT_ACTIVE","CUT_EXPORTED")
    fun tuChoi(e:Exception)=e is ApiError && e.code in TU_CHOI
}

/** Gọi trên cùng một luồng (màn hình). layTem hỏi máy chủ; xongThe (đã in được), tuChoi để màn hình báo nổi; tem lỗi nằm lại trong viec. */
class HangChoIn(private val scope:CoroutineScope,private val may:LabelPrintService,private val layTem:suspend (Long)->LabelPayload,
    private val xongThe:(ViecIn)->Unit={},private val tuChoi:(ViecIn,String)->Unit={_,_->},private val hanMs:Long=15_000){
    private val ds=MutableStateFlow<List<ViecIn>>(emptyList())
    val viec=ds.asStateFlow()
    /** Lần cắt đã tự in, để phục hồi giao dịch hai lần không ra hai tem. */
    private val daTuIn=mutableSetOf<String>()
    private var vong:Job?=null

    /** Tự in sau khi máy chủ xác nhận đã lưu. Không có dữ liệu tem thì báo lỗi ngay, bấm IN LẠI mới hỏi máy chủ. */
    fun tuIn(maGiaoDich:String,v:ViecIn){
        if(!daTuIn.add(maGiaoDich))return
        xep(if(v.tem==null)v.copy(trangThai=TrangThaiIn.LOI,loi=ChuIn.THIEU_DU_LIEU) else v)
    }
    fun them(v:ViecIn){if(ds.value.none{it.khoa==v.khoa && it.dangCho})xep(v)}
    fun inLai(khoa:String){ds.value.firstOrNull{it.khoa==khoa && !it.dangCho}?.let{xep(it.copy(trangThai=TrangThaiIn.CHO,loi=""))}}
    /** Người dùng bấm BỎ QUA: thôi, không in tem này nữa. */
    fun bo(khoa:String){ds.update{l->l.filterNot{it.khoa==khoa && !it.dangCho}}}
    /** Cuộn vừa bị cắt tiếp: tem cuộn còn lại chưa in ghi số mét cũ, bỏ đi. */
    fun boCuon(cuon:Long){ds.update{l->l.filterNot{it.khoa.startsWith(ViecIn.dauCuon(cuon)) && it.trangThai!=TrangThaiIn.DANG_IN}}}
    fun xoa(){vong?.cancel();vong=null;daTuIn.clear();ds.value=emptyList()}

    private fun xep(v:ViecIn){
        ds.update{l->l.filterNot{it.khoa==v.khoa || it.trangThai==TrangThaiIn.XONG}+v}
        if(vong?.isActive!=true)vong=scope.launch{while(true)inMot(ds.value.firstOrNull{it.trangThai==TrangThaiIn.CHO}?:break)}
    }
    private fun doi(khoa:String,f:(ViecIn)->ViecIn){ds.update{l->l.map{if(it.khoa==khoa)f(it) else it}}}
    private suspend fun inMot(v:ViecIn){
        doi(v.khoa){it.copy(trangThai=TrangThaiIn.DANG_IN)}
        val tem=v.tem?:try{layTem(v.lichSu)}catch(e:Exception){
            if(e is CancellationException)throw e
            // Từ thẻ thì thẻ còn nút để bấm lại; từ thẻ đỏ thì chỉ bỏ khi máy chủ từ chối hẳn.
            if(v.tuThe || ChuIn.tuChoi(e)){ds.update{l->l.filterNot{it.khoa==v.khoa}};tuChoi(v,(e as? ApiError)?.message?:ChuIn.THIEU_DU_LIEU)}
            else doi(v.khoa){it.copy(trangThai=TrangThaiIn.LOI,loi=ChuIn.THIEU_DU_LIEU)}
            return
        }
        var traLoi=false
        val loi=withTimeoutOrNull(hanMs){try{may.print(tem)}catch(e:Exception){if(e is CancellationException)throw e;ChuIn.KHONG_NOI}.also{traLoi=true}}
        val cau=if(traLoi)loi else ChuIn.QUA_GIO
        val sau=v.copy(tem=tem,trangThai=if(cau==null)TrangThaiIn.XONG else TrangThaiIn.LOI,loi=cau.orEmpty())
        doi(v.khoa){sau}
        if(cau==null)xongThe(sau)
    }
}
