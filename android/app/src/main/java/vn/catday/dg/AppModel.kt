package vn.catday.dg

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

/** Tab "KH mới" ở màn Cắt/lấy dây; hai tab kia dùng đúng tên section của máy chủ. */
const val TAB_MOI="new"

class FullDraft(val stock: JSONObject) {
    var whole by mutableStateOf("")
    val groups = mutableStateListOf("")
    val length get() = stock.getLong("length")
    val count get() = (Rules.integer(whole.ifBlank { "0" },0) ?: 0) + groups.count { (Rules.cuts(it)?.size ?: 0)>0 }
    val meters get() = (Rules.integer(whole.ifBlank { "0" },0) ?: 0)*length + groups.sumOf { Rules.cuts(it)?.sum() ?: 0 }
    val valid get() = Rules.integer(whole.ifBlank { "0" },0)!=null && groups.all { (Rules.cuts(it)?.sum() ?: Long.MAX_VALUE)<length }
}
class PartialDraft(val stock: JSONObject) {
    var cuts by mutableStateOf("")
    val id get() = stock.getLong("id")
    val meters get() = Rules.cuts(cuts)?.sum() ?: 0
}
class MaterialDraft(val row: JSONObject, stock: JSONObject) {
    val full = stock.items("full").map(::FullDraft)
    val partial = stock.items("partial").map(::PartialDraft)
    var chosenPartial by mutableStateOf<Long?>(null)
    val total get() = full.sumOf { it.meters } + partial.sumOf { it.meters }
    val number get() = row.getInt("row")
    val product get() = row.getLong("product_id")
}
/** Thông báo nổi tự tắt (xanh = thành công, cam = cảnh báo, đỏ = bị từ chối); ma để biết thông báo nào đang hiện. */
data class ThongBaoNoi(val tieuDe:String,val noiDung:String,val tot:Boolean,val ma:Long,val muc:MucBao=if(tot)MucBao.OK else MucBao.LOI)
/** Bộ lọc ở màn Cắt/lấy dây. nguoi: rỗng là việc của mình, "all" là mọi người, còn lại là mã người dùng; ngay: YYYY-MM-DD. */
data class LocViec(val soKh:String="",val lot:String="",val nguoi:String="",val tenNguoi:String="",val ngay:String=""){
    /** Các ô đang lọc, khóa là tên tham số gửi máy chủ. */
    val muc get()=listOf("so_kh" to soKh,"lot" to lot,"nguoi" to nguoi,"ngay" to ngay).filter{it.second.isNotEmpty()}
    val co get()=muc.isNotEmpty()
    fun chu(khoa:String)=when(khoa){"so_kh"->soKh;"lot"->lot;"nguoi"->tenNguoi;else->Rules.ngayViet(ngay)}
    fun bo(khoa:String)=when(khoa){"so_kh"->copy(soKh="");"lot"->copy(lot="");"nguoi"->copy(nguoi="",tenNguoi="");else->copy(ngay="")}
}
data class NguoiCat(val ma:String,val ten:String)
/** Câu hỏi in tem cuộn còn lại, chờ tem đoạn cắt có khóa sau xong mới hiện. chiOk: đã cắt hết theo kế hoạch, chỉ có nút in. */
data class HoiTemCuon(val tem:ViecIn,val sau:String,val chiOk:Boolean)
class AppModel(app: Application): AndroidViewModel(app) {
    private val api = PhienLamViec.api
    private val journal = Journal(app)
    var screen by mutableStateOf("01"); private set
    private val luuMay=app.getSharedPreferences("dang_nhap",android.content.Context.MODE_PRIVATE)
    /** Tên tài khoản đăng nhập thành công gần nhất, điền sẵn ở màn đăng nhập. Không bao giờ lưu mật khẩu. */
    val tenDaNho get()=luuMay.getString("ten","").orEmpty()
    var busy by mutableStateOf(false); private set
    var message by mutableStateOf(""); private set
    var messageGood by mutableStateOf(false); private set
    var user by mutableStateOf<JSONObject?>(null); private set
    var passwordOpen by mutableStateOf(false)
    var pending by mutableStateOf<JSONObject?>(null); private set
    private var journalFault = false
    val exporter get() = user?.optBoolean("can_export") == true
    var b4 by mutableStateOf(B4State()); private set
    var b4Plans by mutableStateOf<List<PlanSummary>>(emptyList()); private set
    /** Gợi ý ở ô tìm kế hoạch xuất; b4DangTim: còn chờ máy chủ, danh sách có thể chưa đủ. */
    var b4GoiY by mutableStateOf<List<PlanSummary>>(emptyList()); private set
    var b4DangTim by mutableStateOf(false); private set
    var b4TimLoi by mutableStateOf(false); private set
    private var b4TimViec:kotlinx.coroutines.Job?=null
    var b4SearchFocused by mutableStateOf(false)
    var b4Generation by mutableStateOf(0L); private set
    /** Con trỏ đang ở ô nhập nội dung QR của màn 04 hoặc KK-03: phím của đầu đọc đi vào ô, không quét chồng. */
    var dangGoQr by mutableStateOf(false)
    val b4ScanAllowed get()=screen=="B4-01" && exporter && b4.canScan && !busy && pending==null && !journalFault && !b4SearchFocused
    val b4ConfirmAllowed get()=screen=="B4-02" && exporter && b4.canConfirm && !busy && pending==null && !journalFault
    private var cutLabelError=false
    private fun resetB4(){b4=B4State();b4Plans=emptyList();goiYB4("");b4SearchFocused=false;b4Generation++}
    val planner get() = user?.optBoolean("can_simple_plan") == true
    var plans by mutableStateOf<List<JSONObject>>(emptyList()); private set
    var planId by mutableStateOf<Long?>(null); private set
    var scopeChosen by mutableStateOf(false); private set
    var section by mutableStateOf("pending"); private set
    /** Kế hoạch trong tab "KH mới", chốt lúc mở tab: thẻ vừa xem còn ở lại để đọc tiếp, rời tab mới mất. */
    private var dsMoi:List<Long> = emptyList()
    val coPhamVi get()=scopeChosen || section==TAB_MOI || loc.co
    /** Bộ lọc đang áp dụng (spec 2026-12-26): luôn tìm trong toàn bộ kế hoạch; bỏ lọc thì trở về kế hoạch đang xem. */
    var loc by mutableStateOf(LocViec()); private set
    var locMo by mutableStateOf(false); private set
    var nguoiCat by mutableStateOf<List<NguoiCat>>(emptyList()); private set
    /** Đang xem việc của người khác thì chỉ xem: không quét, cắt hay in lại. */
    val xemNguoiKhac get()=loc.nguoi.isNotEmpty()
    /** Quét từ tab "KH mới" hoặc khi đang lọc là quét trong toàn bộ kế hoạch. */
    val keHoachQuet get()=if(section==TAB_MOI || loc.co)null else planId
    var page by mutableStateOf(1); private set
    var lastPage by mutableStateOf(1); private set
    var count by mutableStateOf(0); private set
    var worklist by mutableStateOf<List<JSONObject>>(emptyList()); private set
    var continuous by mutableStateOf(true)
    var scan by mutableStateOf<JSONObject?>(null); private set
    var context by mutableStateOf<JSONObject?>(null); private set
    var group by mutableStateOf<JSONObject?>(null); private set
    var detail by mutableStateOf<JSONObject?>(null); private set
    var markers by mutableStateOf<Rules.Markers?>(null); private set
    var firstEnd by mutableStateOf("")
    var firstDirection by mutableStateOf(0)
    var lastCut by mutableStateOf(0L); private set
    var lastAfter by mutableStateOf<Long?>(null); private set
    val source get()=scan?.optJSONObject("source")
    val isPartial get()=source?.s("source_type")=="CUON_LE"
    val item get()=context?.optJSONObject("item")
    val groups get()=context?.items("groups").orEmpty()
    val actions get()=context?.optJSONArray("available_actions")?.let { a->(0 until a.length()).map{a.getString(it)} }.orEmpty()
    val cutLength get()=detail?.optLong("ChieuDaiCanCat") ?: 0L
    val scanAllowed get()=coPhamVi && !xemNguoiKhac && section!="completed" && worklist.isNotEmpty() && !busy && pending==null && !journalFault
    var imported by mutableStateOf<JSONObject?>(null); private set
    private var importToken=""
    var workers by mutableStateOf<List<JSONObject>>(emptyList()); private set
    var workerId by mutableStateOf<Long?>(null)
    var suffix by mutableStateOf("")
    var minimum by mutableStateOf(1L); private set
    var note by mutableStateOf("")
    var existing by mutableStateOf<List<JSONObject>>(emptyList()); private set
    var existingDetails by mutableStateOf<List<JSONObject>>(emptyList()); private set
    var acknowledged by mutableStateOf(false)
    var existingOpen by mutableStateOf(false)
    var materialNumber by mutableStateOf<Int?>(null); private set
    val drafts=mutableStateMapOf<Int,MaterialDraft>()
    val materials get()=imported?.items("rows").orEmpty()
    val total get()=drafts.values.sumOf { it.total }
    val selectedMaterial get()=materialNumber?.let { drafts[it] }
    var confirmPlan by mutableStateOf(false)
    init { try { pending=journal.read() } catch(_:Exception){journalFault=true;notice("Không đọc được nhật ký giao dịch. Không thực hiện ghi dữ liệu trước khi quản trị kiểm tra.") } }
    /** Thông báo đều nổi và tự tắt; tem in lỗi thì nằm trong màn hình (KhungInLoi), và giao dịch chưa xác minh (màn 11, nhật ký lỗi) nằm lại trong màn hình (anh Bill chốt 26/12). */
    private fun notice(text:String, good:Boolean=false,phu:String=""){if(screen=="11" || (journalFault && screen=="01")){message=text;messageGood=good} else baoNoi(text,phu,good)}
    var thongBao by mutableStateOf<List<ThongBaoNoi>>(emptyList()); private set
    private var maThongBao=0L
    /** Nhiều nhất hai thông báo cùng hiện. */
    private fun bao(t:ThongBaoNoi){thongBao=(thongBao.filterNot{it.tieuDe==t.tieuDe && it.noiDung==t.noiDung}+t).takeLast(2)}
    private fun baoNoi(tieuDe:String,noiDung:String,tot:Boolean)=bao(ThongBaoNoi(tieuDe,noiDung,tot,++maThongBao))
    private fun baoKK(b:BaoKK)=bao(ThongBaoNoi(b.tieuDe,b.noiDung,b.muc==MucBao.OK,++maThongBao,b.muc))
    fun tatThongBao(t:ThongBaoNoi){thongBao=thongBao.filterNot{it.ma==t.ma}}
    fun clearMessage(){message=""}
    private fun show(id:String){screen=id}
    private suspend fun request(path:String,data:JSONObject?=null,query:Map<String,String> = emptyMap())=withContext(Dispatchers.IO){api.call(path,data,query)}
    private fun run(block:suspend ()->Unit){
        if(busy)return
        busy=true; message=""
        viewModelScope.launch {
            try { block() } catch(e:Exception){
                if(e is kotlinx.coroutines.CancellationException) throw e
                if(e is ApiError && (e.status==401 || e.code=="USER_INACTIVE")) { PhienLamViec.ketThuc(getApplication()); hangIn?.xoa();hoiTemCuon=null; user=null;passwordOpen=false;clearPlanning();resetKK();show("01") } else if(pending!=null && user!=null) show("11")
                notice(if(e is ApiError || e is IllegalArgumentException) e.message.orEmpty() else "Không thể xử lý yêu cầu. Kiểm tra kết nối hoặc liên hệ quản trị.")
            } finally { busy=false; choXem?.let{xemKeHoach(it)} }
        }
    }
    fun login(name:String,password:String)=run {
        require(name.isNotBlank() && password.isNotEmpty()){ "Vui lòng nhập tài khoản và mật khẩu." }
        user=withContext(Dispatchers.IO){api.login(name.trim(),password)}
        luuMay.edit().putString("ten",name.trim()).apply()
        PhienLamViec.dangNhap(getApplication(),user!!)
        vaoManDauTien()
    }
    private suspend fun vaoManDauTien(){
        resetScope();clearPlanning();resetB4();resetKK();b3TuManChinh=false
        if(pending!=null || journalFault){ show("11");notice("Có giao dịch chưa xác minh. Vui lòng kiểm tra trước khi tiếp tục.") }
        else {
            // Kho đang kiểm kê thì mọi người vào màn chính (ba ô nghiệp vụ ẩn); hỏi trạng thái lỗi thì giữ như hiện trạng.
            kk=try{taiKK()}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;null}
            if(kk==null)notice("Không hỏi được trạng thái kiểm kê.")
            if(planner || kiemKeBat){kkMoiTai=true;show("02")} else {show("03");loadPlans()}
        }
    }
    /** Màn đang nhập hoặc đang cắt dở: không đổi mật khẩu (sẽ xóa kế hoạch đang lập), đăng xuất thì hỏi lại. */
    val dangLamDo get()=screen in setOf("05","06","07A","07B","08","09","12B","B4-02","KK-05","KK-06","KK-10","KK-12")
    val doiMatKhauDuoc get()=pending==null && !journalFault && !dangLamDo
    fun logout()=run {
        try {request("logout",obj())} finally {PhienLamViec.ketThuc(getApplication());hangIn?.xoa();hoiTemCuon=null;choXem=null;user=null;passwordOpen=false;resetScope();clearPlanning();resetB4();resetKK();show("01")}
    }
    fun password(old:String,new:String,again:String)=run {
        require(pending==null && !journalFault){"Còn giao dịch chưa xác minh."}
        require(old.isNotEmpty()){ "Vui lòng nhập mật khẩu hiện tại." }
        require(new.length>=8 && new.toByteArray().size<=72){ "Mật khẩu mới cần từ 8 ký tự, không vượt quá 72 byte." }
        require(new==again && old!=new){ "Mật khẩu xác nhận không khớp hoặc trùng mật khẩu cũ." }
        val r=request("api/account/password",obj("current_password" to old,"new_password" to new,"new_password_confirmation" to again));passwordOpen=false;clearPlanning();notice(r.s("message"),true)
    }
    /** Thẻ tìm kế hoạch ở màn Cắt/lấy dây: chọn xong thì thu gọn, bấm vào thẻ để mở lại. Chưa chọn thì luôn mở. */
    var timKeHoachMo by mutableStateOf(false)
    private fun resetScope(){loc=LocViec();locMo=false;planId=null;scopeChosen=false;timKeHoachMo=false;plans=emptyList();worklist=emptyList();section="pending";page=1;lastPage=1;count=0;resetReel()}
    private fun resetReel(){temCuon=null;catHet=true;cutLabelError=false;scan=null;context=null;group=null;detail=null;markers=null;firstEnd="";firstDirection=0;lastCut=0;lastAfter=null}
    private fun clearPlanning(){imported=null;importToken="";workers=emptyList();workerId=null;suffix="";note="";minimum=1;existing=emptyList();existingDetails=emptyList();acknowledged=false;existingOpen=false;materialNumber=null;drafts.clear();confirmPlan=false}
    private suspend fun loadPlans(){plans=request("api/b3/plans",query=mapOf("include_completed" to "1")).items("plans")}
    /** Vào B3 từ màn chính thì quay lại về màn chính, kể cả người không lập kế hoạch (anh Bill chốt 22/12). */
    private var b3TuManChinh=false
    fun openB3()=run{resetScope();b3TuManChinh=true;show("03");loadPlans()}
    /** Chạm vào ô tìm kế hoạch: tải lại ngầm để gợi ý có cả kế hoạch vừa giao; lỗi thì dùng danh sách đang có. */
    fun lamMoiKeHoach(){
        val nguoi=user?:return
        if(busy)return
        viewModelScope.launch {
            try { val ds=request("api/b3/plans",query=mapOf("include_completed" to "1")).items("plans");if(user===nguoi && screen=="03")plans=ds }
            catch(e:Exception){ if(e is kotlinx.coroutines.CancellationException) throw e }
        }
    }
    private suspend fun loadWorklist(){
        if(!coPhamVi)return
        val moi=section==TAB_MOI
        if(moi && dsMoi.isEmpty()){worklist=emptyList();page=1;lastPage=1;count=0;return}
        val path=if(moi || planId==null || loc.co)"api/b3/worklist" else "api/b3/plans/$planId/worklist"
        val phamVi=if(moi)mapOf("section" to "pending","ke_hoach" to dsMoi.joinToString(",")) else mapOf("section" to section)
        val j=request(path,query=phamVi+loc.muc+("page" to page.toString()))
        // Máy chủ cũ bỏ qua bộ lọc và trả đủ danh sách: báo rõ, không để hiểu nhầm là đã lọc.
        require(!loc.co || j.items("rows").all{it.has("nguoi_cat")}){"Máy chủ chưa có bộ lọc. Cần cập nhật máy chủ."}
        worklist=j.items("rows");page=j.optInt("page",1);lastPage=j.optInt("last_page",1);count=j.optInt("total",0)
    }
    fun moBoLoc(){
        locMo=!locMo
        val nguoi=user
        if(locMo && exporter)viewModelScope.launch {
            try { val ds=request("api/b3/nguoi-cat").items("nguoi");if(user===nguoi)nguoiCat=ds.filter{it.optLong("id")!=nguoi?.optLong("user_id")}.map{NguoiCat(it.s("id"),it.s("ten"))} }
            catch(e:Exception){ if(e is kotlinx.coroutines.CancellationException) throw e;notice("Không tải được danh sách người cắt/lấy.") }
        }
    }
    fun locViec(l:LocViec)=run{
        loc=l.copy(soKh=l.soKh.trim(),lot=Rules.lotTuTem(l.lot));locMo=false;worklist=emptyList();page=1;lastPage=1;count=0
        if(!coPhamVi || (xemNguoiKhac && section==TAB_MOI))section="pending"
        loadWorklist()
    }
    fun choosePlan(id:Long?)=run{loc=LocViec();locMo=false;scopeChosen=false;timKeHoachMo=false;worklist=emptyList();planId=id;section="pending";page=1;scopeChosen=true;try{loadWorklist()}catch(e:Exception){scopeChosen=false;throw e};if(id!=null)PhienLamViec.moKeHoach(id)}

    // ── Kế hoạch mới (spec 2026-12-23): mở được kế hoạch, bấm xem thẻ việc hoặc cắt/lấy dây của kế hoạch là đã nhận ──
    var mayTatThongBao by mutableStateOf(false)
    var theoDoi by mutableStateOf(PhienLamViec.theoDoi.value); private set
    /** Bấm thông báo lúc app đang tải hoặc chưa đăng nhập: nhớ lại, mở ngay khi được. */
    private var choXem:Long?=null
    fun xemKeHoach(id:Long){
        if(user==null || busy){choXem=id;return}
        choXem=null
        // Đang cắt, lập kế hoạch, xuất kho hoặc kiểm kê dở: giữ nguyên màn, kế hoạch vẫn là chưa nhận. Màn quét QR chưa có gì dở nên mở luôn.
        if(screen !in listOf("02","03","04") || theoDoi.kiemKe || pending!=null || journalFault)return
        run{
            if(screen=="02")b3TuManChinh=true
            resetScope();show("03");loadPlans();planId=id;scopeChosen=true
            try{loadWorklist()}catch(e:Exception){planId=null;scopeChosen=false;throw e}
            PhienLamViec.moKeHoach(id)
        }
    }
    fun laTheMoi(r:JSONObject)=section!="completed" && theoDoi.laMoi(r.optLong("ke_hoach_id"))
    fun xemThe(r:JSONObject){if(laTheMoi(r))daXem(r.getLong("ke_hoach_id"))}
    private fun daXem(id:Long){if(PhienLamViec.theoDoi.value.laMoi(id))PhienLamViec.moKeHoach(id)}
    /** Đang xem tab "KH mới" mà có kế hoạch mới giao: thêm vào danh sách cho khớp số trên tab. */
    private fun themKeHoachMoi(){
        val them=theoDoi.chuaNhan.map{it.id}-dsMoi.toSet()
        if(section==TAB_MOI && screen=="03" && !busy && them.isNotEmpty())run{dsMoi=dsMoi+them;loadWorklist()}
    }
    fun chooseSection(s:String)=run{section=s;page=1;worklist=emptyList();if(s==TAB_MOI)dsMoi=theoDoi.chuaNhan.map{it.id};loadWorklist()}
    fun changePage(n:Int)=run{page=n.coerceIn(1,lastPage);worklist=emptyList();loadWorklist()}
    /** Màn quét QR có mở sẵn camera không: bấm QUÉT QR thì mở như màn xuất kho; đã dùng đầu đọc thì các lượt quét liên tiếp sau không bật lại. */
    var moCameraQuet by mutableStateOf(false)
    fun openScan(){if(scanAllowed){resetReel();moCameraQuet=true;show("04");clearMessage()}}
    /** Quét bằng camera hay đầu đọc mà lỗi thì về màn Cắt/lấy dây; gõ tay (goTay) thì ở lại, giữ mã để sửa. */
    fun resolve(raw:String,goTay:Boolean=false)=run{
        require(screen=="04" && coPhamVi && pending==null && !journalFault){"Chưa thể quét QR."}
        val r=try{
            require(raw.isNotBlank() && raw.length<=2000){"Mã QR không hợp lệ."}
            request("api/b3/scan/resolve",obj("raw_qr" to raw.trim(),"ke_hoach_id" to keHoachQuet))
        }catch(e:Exception){if(!goTay && e !is kotlinx.coroutines.CancellationException && screen=="04")show("03");throw e}
        scan=r;context=r.optJSONObject("selected_context");group=null;detail=null;show("05")
        context?.let { if(actions.size==1) chooseActionInternal(actions[0]) }
    }
    fun chooseContext(c:JSONObject){if(!busy){context=c;group=null;detail=null; if(actions.size==1)chooseActionInternal(actions[0])}}
    fun chooseAction(action:String){if(!busy && action in actions)chooseActionInternal(action)}
    private fun chooseActionInternal(action:String){
        if(action=="TAKE_WHOLE_REEL"){show("06");return}
        if(isPartial){val p=source!!.o("partial");markers=Rules.partialMarkers(p.getLong("SoDau"),p.getLong("SoCuoi"));show("07B")}
        else{firstEnd="";firstDirection=0;markers=null;show("07A")}
    }
    fun confirmReel(){
        if(busy)return
        if(!isPartial)markers=Rules.fullMarkers(source?.optLong("chieu_dai_1cuon")?:0,Rules.marker(firstEnd),firstDirection)
        if(markers==null){notice("Thông số cuộn không hợp lệ. Kiểm tra số cuối và chiều cuộn.");return}
        selectGroupInternal(groups.singleOrNull());show("08");clearMessage()
    }
    private fun selectGroupInternal(g:JSONObject?){group=g;detail=null;val available=g?.items("details")?.filter{eligible(it)}.orEmpty();if(available.size==1)detail=available[0]}
    fun chooseGroup(g:JSONObject){if(!busy)selectGroupInternal(g)}
    fun eligible(d:JSONObject)=d.optInt("done")==0 && d.optBoolean("selectable",true) && (markers?.after(d.optLong("ChieuDaiCanCat"))!=null)
    fun chooseDetail(d:JSONObject){if(!busy && eligible(d))detail=d}
    private fun payload():JSONObject = obj("raw_qr" to source!!.s("raw_qr"),"ke_hoach_id" to context!!.o("plan").getLong("id"),"ke_hoach_hang_id" to item!!.getLong("id"),"operation_token" to UUID.randomUUID().toString())
    private suspend fun remember(kind:String,body:JSONObject){
        check(pending==null && !journalFault){"Còn giao dịch chưa xác minh."}
        val j=obj("kind" to kind,"server" to api.base,"user_id" to user!!.getLong("user_id"),"payload" to body)
        try { withContext(Dispatchers.IO){journal.write(j)};pending=j } catch(e:Exception){journalFault=true;show("11");throw e}
    }
    private suspend fun clearPending(){withContext(Dispatchers.IO){journal.clear()};pending=null}
    private fun knownRejected(e:Exception)=e is ApiError && e.status in setOf(400,401,403,404,409,419,422,429) && e.code !in listOf("BAD_RESPONSE","DUPLICATE_REQUEST","OPERATION_CANCELLED")
    private suspend fun write(kind:String,path:String,body:JSONObject):JSONObject?{
        remember(kind,body)
        return try{request(path,body)}catch(e:Exception){
            if(e is kotlinx.coroutines.CancellationException)throw e
            if(knownRejected(e)){clearPending();throw e}
            show("11");notice("Chưa xác định kết quả lưu. Không thực hiện thêm thao tác trước khi xác minh.");null
        }
    }
    fun saveWhole()=run{
        require("TAKE_WHOLE_REEL" in actions){"Không có quyền lấy nguyên cuộn này."}
        val body=payload().put("quy_cach_cuon_chan_id",item!!.getLong("quy_cach_id"))
        val r=write("TAKE","api/b3/execute/take-whole",body)?:return@run
        require(r.optBoolean("success")){"Chưa xác định kết quả."};clearPending();daXem(body.getLong("ke_hoach_id"));returnAfterWhole();notice("Đã lưu lấy nguyên cuộn.",true)
    }
    private suspend fun returnAfterWhole(){resetReel();show("03");worklist=emptyList();loadWorklist();if(continuous && scanAllowedAfterLoad())show("04")}
    private fun scanAllowedAfterLoad()=coPhamVi && !xemNguoiKhac && section!="completed" && worklist.isNotEmpty() && pending==null
    fun saveCut()=run {
        val d=detail;val g=group;val m=markers
        require(d!=null && g!=null && m!=null && eligible(d)){"Chọn nhóm và đoạn cắt hợp lệ."}
        val v=scan!!.s("source_version");require(v.isNotBlank()){ "Thiếu phiên bản dữ liệu nguồn. Quét lại." }
        val body=payload().put("group_id",g.getLong("id")).put("detail_id",d.getLong("id")).put("source_version",v).put("expected_cut_length",d.getLong("ChieuDaiCanCat"))
        // Cuộn lẻ: tuyệt đối không gửi thông số điều chỉnh, kể cả lần cắt liên tục.
        if(!isPartial){body.put("end_value",m.end);body.put("direction",m.direction)}
        val r=write("CUT","api/b3/execute/cut",body)?:return@run
        applyCut(r.o("cut_session"),body);clearPending();daXem(body.getLong("ke_hoach_id"));if(screen=="03")loadWorklist();notice("Đã lưu cắt ${lastCut} m",true,if(coMayIn){if(cutLabelError)"" else "Đang in tem xuất."} else if(cutLabelError)"Chưa chuẩn bị được dữ liệu tem." else "")
    }
    private fun applyCut(s:JSONObject,body:JSONObject){
        require(s.s("operation_status")=="SAVED" && s.o("last_operation").s("operation_token")==body.s("operation_token")){"Chưa xác minh được giao dịch đã lưu."}
        lastCut=s.o("last_operation").getLong("cut_length");lastAfter=s.o("last_operation").getLong("end_after")
        val tem=try{ s.optJSONObject("label_data")?.let{buildCutLabels(it)}.orEmpty() }catch(_:Exception){emptyList()}
        cutLabelError=s.has("label_data") && tem.isEmpty()
        scan=obj("source" to s.o("source"),"source_version" to s.s("source_version"));context=s.o("context")
        markers=if(s.isNull("current_start") || s.isNull("current_end"))null else Rules.partialMarkers(s.getLong("current_start"),s.getLong("current_end"))
        if(s.optBoolean("active") && markers!=null){selectGroupInternal(groups.singleOrNull());show("09")}
        else{worklist=emptyList();show("03")}
        inSauKhiCat(s,tem)
    }

    // ── In tem (spec 2026-12-24-in-tem-android): máy không có đầu in thì hangIn null và ẩn mọi phần in ──
    private val hangIn=taoMayIn(app)?.let{HangChoIn(viewModelScope,it,::layTem,xongThe={v->baoNoi((if(v.tuThe)"Đã in lại tem " else "Đã in tem ")+v.ten.replaceFirstChar(Char::lowercase),v.phu,true)},tuChoi={_,loi->baoNoi("Không in lại được",loi,false);if(loi!=ChuIn.THIEU_DU_LIEU && screen=="03" && section=="completed")run{loadWorklist()}})}
    val coMayIn get()=hangIn!=null
    var temIn by mutableStateOf<List<ViecIn>>(emptyList()); private set
    val temLoi get()=temIn.filter{it.trangThai==TrangThaiIn.LOI}
    private var khoaVuaCat=""
    /** Ô "Cắt toàn bộ theo kế hoạch": tích thì chỉ hỏi in tem cuộn khi hết đoạn hoặc rời cuộn, bỏ tích thì hỏi sau mỗi lần cắt. Cuộn mới là tích lại. */
    var catHet by mutableStateOf(true)
    /** Tem cuộn còn lại của lần cắt gần nhất, chưa hỏi có in không. */
    private var temCuon:ViecIn?=null
    private var hoiTemCuon by mutableStateOf<HoiTemCuon?>(null)
    /** Tem đoạn cắt đang in hoặc đang báo lỗi thì chưa hỏi, để còn bấm được IN LẠI. */
    val hoiTemHien get()=hoiTemCuon?.takeIf{h->temIn.none{it.khoa==h.sau && it.trangThai!=TrangThaiIn.XONG}}
    fun traLoiTemCuon(co:Boolean){val h=hoiTemHien?:return;hoiTemCuon=null;if(co)hangIn?.them(h.tem)}
    private fun hoiTem(chiOk:Boolean){temCuon?.let{hoiTemCuon=HoiTemCuon(it,khoaVuaCat,chiOk)};temCuon=null}
    /** Chỉ gọi sau khi máy chủ xác nhận lần cắt đã lưu. */
    private fun inSauKhiCat(s:JSONObject,tem:List<LabelPayload>){
        val h=hangIn?:return
        val op=s.o("last_operation");val id=op.getLong("id");val cuoi=op.getLong("end_after")
        khoaVuaCat=ViecIn.khoaDoan(id)
        h.tuIn(op.s("operation_token"),ViecIn(khoaVuaCat,"Đoạn $lastCut m","${cuoi+s.optLong("direction",1)*lastCut} → $cuoi",tem.firstOrNull(),id))
        val cuon=s.o("source").optJSONObject("partial")?.optLong("id")?:0
        h.boCuon(cuon);hoiTemCuon=null
        temCuon=tem.getOrNull(1)?.let{t->ViecIn(ViecIn.khoaCuon(cuon,id),"Cuộn còn lại ${t.dai} m",t.dong.first{it.first==TemCuonDayBuilder.LOT}.second,t)}
        temIn=h.viec.value // danh sách về trễ một nhịp thì câu hỏi sẽ nháy lên trước khi tem in xong
        if(!catHet)hoiTem(false) else if(screen=="03")hoiTem(true)
    }
    private suspend fun layTem(lichSu:Long)=buildCutLabels(request("api/b3/cuts/$lichSu/label").o("label_data")).first()
    fun inLai(v:ViecIn){hangIn?.inLai(v.khoa)}
    fun boTemLoi(v:ViecIn){hangIn?.bo(v.khoa)}
    /** Máy chủ cũ không trả history_id thì không có nút in lại. */
    fun inLaiDuoc(r:JSONObject)=coMayIn && !xemNguoiKhac && section=="completed" && r.optLong("history_id")>0
    fun dangInThe(r:JSONObject)=temIn.any{it.khoa==ViecIn.khoaDoan(r.optLong("history_id")) && it.dangCho}
    fun inLaiThe(r:JSONObject){
        if(!inLaiDuoc(r))return
        val a=r.optJSONArray("so_da_cat");val id=r.getLong("history_id")
        hangIn?.them(ViecIn(ViecIn.khoaDoan(id),"Đoạn ${r.s("chieu_dai_lay")} m",if(a!=null)"${a.optString(0)} → ${a.optString(1)}" else r.s("lot"),null,id,tuThe=true))
    }
    fun recover()=run {
        require(!journalFault){"Nhật ký bị lỗi. Liên hệ quản trị, không xóa dữ liệu ứng dụng."}
        val j = pending
        if (j == null) {
            show(if (planner) "02" else "03")
            return@run
        }
        require(j.s("server")==api.base && j.getLong("user_id")==user?.optLong("user_id")){"Cần đăng nhập lại đúng tài khoản và máy chủ của giao dịch."}
        val b=j.o("payload")
        if(j.s("kind")=="EXPORT"){recoverB4(b);return@run}
        if(j.s("kind")=="PLAN") {notice("Chưa xác định kết quả lưu kế hoạch. Quản trị cần đối chiếu mã ${b.s("expected_code")} trên hệ thống Web. Không gửi lại tự động.");return@run}
        val q=mapOf("raw_qr" to b.s("raw_qr"),"ke_hoach_id" to b.s("ke_hoach_id"),"ke_hoach_hang_id" to b.s("ke_hoach_hang_id"))
        val r=request("api/b3/operations/${b.s("operation_token")}",query=q)
        when(r.s("operation_status")){
            "SAVED"->{
                loc=LocViec()
                daXem(b.getLong("ke_hoach_id"))
                if(j.s("kind")=="CUT"){
                    val s=request("api/b3/cut-session",query=q+mapOf("group_id" to b.s("group_id"),"detail_id" to b.s("detail_id"),"operation_token" to b.s("operation_token"))).o("cut_session")
                    planId=b.getLong("ke_hoach_id");scopeChosen=true;section="pending";page=1;applyCut(s,b);clearPending();loadPlans();if(screen=="03")loadWorklist()
                }else{clearPending();planId=b.getLong("ke_hoach_id");scopeChosen=true;section="pending";page=1;show("03");loadPlans();loadWorklist()}
                notice("Máy chủ xác nhận giao dịch đã lưu."+if(j.s("kind")=="CUT" && cutLabelError && !coMayIn)" Chưa chuẩn bị được dữ liệu tem." else "",true)
            }
            "CANCELLED"->{clearPending();resetScope();show("03");loadPlans();notice("Giao dịch đã bị hủy tại B2. Vui lòng chọn lại kế hoạch.")}
            else->notice("Chưa tìm thấy giao dịch. Không tự động gửi lại; cần đối chiếu hiện trạng thực tế trước khi tiếp tục.")
        }
    }
    fun finishReel()=run{require(pending==null){"Giao dịch chưa xác minh."};hoiTem(false);resetReel();show("03");worklist=emptyList();loadWorklist()}
    fun openPlanning(){if(planner && !busy && pending==null && !journalFault){clearPlanning();show("12A")}}
    fun importExcel(uri:Uri)=run {
        require(planner){"Không có quyền lập kế hoạch."}
        val result=withContext(Dispatchers.IO){
            val resolver=getApplication<Application>().contentResolver
            val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}?:"DonHang.xlsx"
            require(name.endsWith(".xlsx",true)){"Vui lòng chọn file .xlsx."}
            val bytes=resolver.openInputStream(uri)?.use{ stream->val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=stream.read(buf);if(n<0)break;require(out.size()+n<=8*1024*1024){"File vượt 8 MB."};out.write(buf,0,n)};out.toByteArray()}?:throw IllegalArgumentException("Không đọc được file.")
            api.excel(name,bytes)
        }
        val token=result.s("token");require(token.isNotBlank()){ "Thiếu phiên Excel." }
        val status=request("api/b3/simple-plan/status",obj("token" to token))
        clearPlanning();imported=result.o("order");importToken=token;workers=status.items("workers");minimum=status.getLong("minimum");suffix=minimum.toString().padStart(2,'0');existing=status.items("existing");acknowledged=existing.isEmpty();show("12B");existingOpen=existing.isNotEmpty()
    }
    fun loadExisting()=run{existingDetails=request("api/b3/simple-plan/details",obj("token" to importToken)).items("plans")}
    fun chooseMaterial(row:Int)=run {
        val r=materials.firstOrNull{it.getInt("row")==row}?:throw IllegalArgumentException("Vật tư không hợp lệ.")
        val j=request("api/b3/simple-plan/inventory",obj("token" to importToken,"row" to row));require(j.o("product").getLong("product_id")==r.getLong("product_id")){"Mã vật tư thay đổi. Nhập lại Excel."}
        val previous=drafts[row];val current=MaterialDraft(r,j.o("stock"))
        if(previous!=null){
            val missingFull=previous.full.any { old->old.count>0 && current.full.none { it.length==old.length } }
            val missingPartial=previous.partial.any { old->old.cuts.isNotBlank() && current.partial.none { it.id==old.id } }
            require(!missingFull && !missingPartial){"Nguồn dây đã thay đổi. Bản nháp vẫn được giữ; kiểm tra lại trên Web trước khi lập kế hoạch."}
            current.full.forEach{f->previous.full.firstOrNull{it.length==f.length}?.let{old->f.whole=old.whole;f.groups.clear();f.groups.addAll(old.groups)}}
            current.partial.forEach{p->previous.partial.firstOrNull{it.id==p.id}?.let{old->p.cuts=old.cuts}}
            current.chosenPartial=previous.chosenPartial?.takeIf{id->current.partial.any{it.id==id}}
        }
        drafts[row]=current;materialNumber=row
    }
    fun fullOther(m:MaterialDraft,f:FullDraft)=drafts.values.filter{it.number!=m.number && it.product==m.product}.sumOf{d->d.full.filter{it.length==f.length}.sumOf{it.count}}
    fun partialOther(m:MaterialDraft,p:PartialDraft)=drafts.values.filter{it.number!=m.number && it.product==m.product}.sumOf{d->d.partial.filter{it.id==p.id}.sumOf{it.meters}}
    fun fullAvailable(m:MaterialDraft,f:FullDraft)=(f.stock.getLong("available")-fullOther(m,f)).coerceAtLeast(0)
    fun partialAvailable(m:MaterialDraft,p:PartialDraft)=(p.stock.getLong("available")-partialOther(m,p)).coerceAtLeast(0)
    fun planningError():String? {
        if(!acknowledged)return "Cần xác nhận đơn hàng đã có kế hoạch."
        if((Rules.integer(suffix)?:0)<minimum)return "Số thứ tự phải từ $minimum trở lên."
        if(workerId==null || workers.none{it.getLong("user_id")==workerId})return "Vui lòng chọn người cắt."
        if(note.toByteArray().size>4000)return "Ghi chú quá dài."
        for(m in drafts.values){
            for(f in m.full) if(!f.valid || f.count>fullAvailable(m,f))return "${m.row.s("name")}: quy cách ${f.length} m không hợp lệ hoặc vượt tồn."
            for(p in m.partial) if(Rules.cuts(p.cuts)==null || p.meters>partialAvailable(m,p))return "${m.row.s("name")}: cuộn lẻ ${p.stock.s("lot")} không hợp lệ hoặc vượt tồn."
            if(m.total>Rules.MAX)return "Tổng chiều dài vật tư quá lớn."
        }
        if(total<=0)return "Vui lòng khai báo ít nhất một nội dung lấy/cắt."
        return null
    }
    fun checkPlan(){val e=planningError();if(e!=null)notice(e)else{clearMessage();confirmPlan=true}}
    fun savePlan()=run {
        require(planningError()==null){planningError()?:"Dữ liệu không hợp lệ."};confirmPlan=false
        val rows=drafts.values.mapNotNull{m->
            val full=m.full.filter{it.count>0}.map{f->obj("length" to f.length,"whole" to f.whole.ifBlank{"0"},"snapshot" to f.stock.s("snapshot"),"groups" to JSONArray(f.groups.filter{Rules.cuts(it)?.isNotEmpty()==true}))}
            val partial=m.partial.filter{it.meters>0}.map{p->obj("id" to p.id,"snapshot" to p.stock.s("snapshot"),"cuts" to p.cuts)}
            if(full.isEmpty()&&partial.isEmpty())null else obj("row" to m.number,"full" to full.json(),"partial" to partial.json())
        }
        val code=imported!!.s("order")+"_"+Rules.integer(suffix)!!.toString().padStart(2,'0')
        // Persist only reconciliation metadata, not the encrypted import token / entire order.
        val data=obj("token" to importToken,"suffix" to suffix,"worker_id" to workerId,"note" to note,"acknowledged" to acknowledged,"rows" to rows.json())
        remember("PLAN",obj("expected_code" to code))
        val r=try{request("api/b3/simple-plan/save",data)}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;if(knownRejected(e)){clearPending();if(e is ApiError && e.code in listOf("STALE_SUFFIX","PLAN_EXISTS")){val status=request("api/b3/simple-plan/status",obj("token" to importToken));minimum=status.getLong("minimum");workers=status.items("workers");existing=status.items("existing");acknowledged=existing.isEmpty()};throw e};show("11");notice("Chưa xác định kết quả lưu kế hoạch.");return@run}
        val saved=r.o("plan").s("code");clearPending();clearPlanning();show("02");notice("Đã lưu kế hoạch $saved.",true)
    }

    private fun parseTienDoLoai(j:JSONObject)=TienDoLoai(j.getInt("planned"),j.getInt("executed"),j.getInt("exported"),j.optInt("missing",0))
    private fun parsePlan(j:JSONObject)=PlanSummary(j.getLong("plan_id"),j.getString("plan_code"),j.s("customer"),j.getInt("executed_count"),j.getInt("exported_count"),j.getInt("pending_count"),j.optInt("planned_count",0),
        j.items("products").map{p->TienDoSanPham(p.s("product_code"),p.s("product_name"),parseTienDoLoai(p.o("whole")),parseTienDoLoai(p.o("cut")))},j.optInt("missing_count",0))
    /** Tóm tắt một kế hoạch bắt buộc có số kế hoạch, danh sách sản phẩm và số kiện thiếu (danh sách kế hoạch thì không). */
    private fun parseSummary(j:JSONObject):PlanSummary{require(j.has("planned_count") && j.has("products") && j.has("missing_count")){"Tiến độ thiếu số kế hoạch. Cập nhật máy chủ."};return parsePlan(j)}
    private fun parseItem(j:JSONObject)=ExportItem(j.getString("kind"),j.getLong("history_id"),j.getLong("plan_id"),j.getString("plan_code"),j.s("customer"),j.getString("product_code"),j.s("product_name"),j.getLong("length_m"),if(j.isNull("start_marker"))null else j.getLong("start_marker"),if(j.isNull("end_marker"))null else j.getLong("end_marker"),j.s("source_code"),j.s("performed_by"),j.s("performed_at"),j.getBoolean("exported"),j.s("exported_by"),j.s("exported_at"),j.getLong("revision"),j.getLong("planned_length_m"),j.getBoolean("length_mismatch"))
    private fun buildCutLabels(j:JSONObject):List<LabelPayload>{
        val e=j.o("export_segment")
        val seg=ExportSegmentLabel(e.getLong("history_id"),e.getString("product_code"),e.s("product_name"),e.getLong("length_m"),e.getLong("start_marker"),e.getLong("end_marker"),e.getLong("source_id"),e.s("source_code"),e.getString("plan_code"),e.s("customer"),e.s("performed_by"),e.s("performed_at"))
        val rem=j.optJSONObject("remaining_reel")?.let{r->RemainingReelLabel(r.getString("raw_qr"),r.getString("product_code"),r.s("product_name"),r.getLong("source_id"),r.s("source_code"),r.getLong("length_m"),r.getLong("start_marker"),r.getLong("end_marker"),r.s("performed_by"),r.s("performed_at"))}
        return TemCuonDayBuilder.build(CutLabelData(seg,rem))
    }
    private suspend fun loadB4Plans(){val r=request("api/b4/plans",query=mapOf("q" to ""));b4Plans=r.items("plans").map(::parsePlan);val invalid=r.optJSONArray("invalid_plan_ids")?.length()?:0;if(invalid>0)notice("Có $invalid kế hoạch có dữ liệu lịch sử không hợp lệ. Cần đối chiếu tại B2.")}
    fun openB4()=run {require(exporter && pending==null && !journalFault){"Không thể mở chức năng xuất kho."};resetB4();show("B4-01");loadB4Plans()}
    /** Máy chủ chỉ trả tối đa 100 kế hoạch mỗi lần: gợi ý ngay từ danh sách đang có, ngừng gõ 0,3 giây thì hỏi máy chủ để không sót. Từ khóa All thì máy chủ trả toàn bộ. */
    fun goiYB4(chu:String){
        val tatCa=Rules.laTatCa(chu)
        b4TimViec?.cancel();b4TimLoi=false
        b4GoiY=if(tatCa)b4Plans else Rules.goiY(b4Plans,chu){it.code};b4DangTim=chu.isNotBlank()
        if(!b4DangTim)return
        b4TimViec=viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            try { val ds=request("api/b4/plans",query=mapOf("q" to chu.trim())).items("plans").map(::parsePlan);b4GoiY=if(tatCa)ds.ifEmpty{b4Plans} else Rules.goiY((ds+b4Plans).distinctBy{it.id},chu){it.code} }
            catch(e:Exception){ if(e is kotlinx.coroutines.CancellationException) throw e;b4TimLoi=true }
            b4DangTim=false
        }
    }
    /** Chạm vào ô tìm kế hoạch xuất: tải lại ngầm để có kế hoạch vừa làm xong; lỗi thì dùng danh sách đang có. */
    fun lamMoiB4(){
        val nguoi=user?:return
        if(busy)return
        viewModelScope.launch {
            try { val ds=request("api/b4/plans",query=mapOf("q" to "")).items("plans").map(::parsePlan);if(user===nguoi && screen=="B4-01")b4Plans=ds }
            catch(e:Exception){ if(e is kotlinx.coroutines.CancellationException) throw e }
        }
    }
    private suspend fun refreshB4(id:Long){val p=parseSummary(request("api/b4/plans/$id/summary").o("summary"));require(p.id==id);b4=b4.choosePlan(p);b4Generation++}
    fun chooseB4Plan(p:PlanSummary)=run {require(screen=="B4-01" && exporter && pending==null && !journalFault);b4=B4State();b4Generation++;refreshB4(p.id)}
    fun refreshB4Plan()=run{val p=b4.plan?:return@run;require(screen=="B4-01" && exporter && pending==null && !journalFault);b4=b4.copy(summaryFresh=false);refreshB4(p.id)}
    fun resolveB4(raw:String,generation:Long=b4Generation){
        if(!b4ScanAllowed || generation!=b4Generation)return
        run {
            val p=b4.plan?:return@run
            require(raw.isNotBlank() && raw.length<=2000){"Mã QR không hợp lệ."}
            b4=b4.copy(phase=B4Phase.RESOLVING);b4Generation++
            try {val r=request("api/b4/scan/resolve",obj("plan_id" to p.id,"raw_qr" to raw.trim()));require(r.optBoolean("success"));b4=b4.review(parseItem(r.o("item")),r.getString("snapshot"),raw.trim());show("B4-02")}
            catch(e:Exception){b4=b4.clearCandidate();throw e}
        }
    }
    fun cancelB4Review(){if(busy||pending!=null||journalFault||b4.phase!=B4Phase.REVIEW)return;b4=b4.cancelReview();b4Generation++;clearMessage();show("B4-01")}
    private fun b4Identity(b:JSONObject)=obj("plan_id" to b.getLong("plan_id"),"kind" to b.getString("kind"),"history_id" to b.getLong("history_id"),"raw_qr" to b.getString("raw_qr"),"snapshot" to b.getString("snapshot"),"revision" to b.optLong("revision",0))
    private suspend fun finishB4(item:ExportItem,recovered:Boolean){
        clearPending()
        val old=b4.plan?.takeIf{it.id==item.planId}?:PlanSummary(item.planId,item.planCode,item.customer,0,0,0)
        b4=B4State(plan=old,phase=B4Phase.READY,summaryFresh=false);b4Generation++;show("B4-01")
        val time=try{java.time.Instant.parse(item.exportedAt).atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))}catch(_:Exception){item.exportedAt}
        val text=if(recovered)"Kiện đã xuất: ${item.exportedBy} · $time" else "Xác nhận xuất kho thành công · ${item.lengthM} m"
        if(recovered)notice(text,true) else {clearMessage();baoNoi("Đã xác nhận xuất kho","${item.planCode} · ${item.lengthM} m",true)}
        try{refreshB4(item.planId)}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;notice("$text. Chưa tải được tiến độ; hãy tải lại trước khi quét tiếp.",true)}
    }
    /** dongYLech = người dùng đã chọn "Có, xuất kho" trong hộp hỏi chiều dài khác kế hoạch. */
    fun confirmB4(dongYLech:Boolean=false){
        if(!b4ConfirmAllowed)return
        val xacNhanLech=b4.item?.xacNhanLechGuiDi(dongYLech)?:return
        run {
            val item=b4.item?:return@run
            val b=obj("plan_id" to item.planId,"kind" to item.kind,"history_id" to item.historyId,"raw_qr" to b4.rawQr,"snapshot" to b4.snapshot,"revision" to item.revision,"length_diff_acknowledged" to xacNhanLech)
            b4=b4.copy(phase=B4Phase.SAVING);b4Generation++
            remember("EXPORT",JSONObject(b.toString()).put("display_plan",item.planCode).put("display_length",item.lengthM))
            try{
                val r=request("api/b4/confirm",b);val saved=parseItem(r.o("item"));require(r.optBoolean("success") && B4RecoveryRules.verifiedExport(saved,item.kind,item.historyId,item.planId))
                finishB4(saved,false)
            }catch(e:Exception){
                if(e is kotlinx.coroutines.CancellationException)throw e
                if(pending!=null && e is ApiError && B4RecoveryRules.definitiveRejection(e.writeOutcome)) {clearPending();b4=b4.clearCandidate();b4Generation++;show("B4-01");clearMessage();baoNoi("Chưa xuất kho",e.message.orEmpty(),false)
                    try{refreshB4(item.planId)}catch(r:Exception){if(r is kotlinx.coroutines.CancellationException)throw r}}
                else if(pending!=null){b4=b4.copy(phase=B4Phase.RECOVERY);show("11");notice("Chưa xác định kết quả xuất kho. Kiểm tra trạng thái trước khi tiếp tục.")}
                else throw e
            }
        }
    }
    private suspend fun recoverB4(b:JSONObject){
        require(exporter){"Không có quyền xác minh xuất kho."}
        val r=request("api/b4/recovery/status",b4Identity(b))
        if(r.optBoolean("success") && r.s("state")=="EXPORTED"){
            val i=parseItem(r.o("item"));require(B4RecoveryRules.verifiedExport(i,b.getString("kind"),b.getLong("history_id"),b.getLong("plan_id"))){"Thông tin phục hồi không khớp."}
            finishB4(i,true)
        }else notice("Chưa xác minh được kiện đã xuất (${r.s("state")}). Không gửi lại tự động; cần đối chiếu.")
    }

    // ── Kiểm kê (đợt 6, spec 7.6): màn KK-03 quét, KK-05/06/10/12 nhập, KK-08 dòng của tôi, KK-09 chi tiết ──
    var kk by mutableStateOf<TrangThaiKK?>(null); private set
    private var kkMoiTai=false
    private var kkHoiJob:kotlinx.coroutines.Job?=null
    private var kkTimJob:kotlinx.coroutines.Job?=null
    val kiemKeBat get()=kk?.coKiemKe==true
    var kkTungTem by mutableStateOf(true)
    var kkGeneration by mutableStateOf(0L); private set
    var kkQr by mutableStateOf(""); private set
    /** Chữ trong ô nhập nội dung QR của KK-03; để ở đây vì bỏ qua màn "Không tìm thấy cuộn" thì phải còn để sửa. */
    var kkGoTay by mutableStateOf("")
    var kkKetQua by mutableStateOf<KetQuaKK?>(null); private set
    var kkMoc by mutableStateOf<MocNhap?>(null)
    var kkSoCuon by mutableStateOf("")
    var kkLanDem by mutableStateOf<LanDem?>(null); private set
    var kkCach by mutableStateOf("")
    var kkKhaiBao by mutableStateOf(KhaiBaoMoi())
    var kkTuKhoa by mutableStateOf(""); private set
    var kkGoiY by mutableStateOf<List<SanPhamKK>>(emptyList()); private set
    var kkSanPham by mutableStateOf<SanPhamKK?>(null); private set
    var kkDanhSach by mutableStateOf<List<DongKK>>(emptyList()); private set
    var kkLoc by mutableStateOf("tat_ca")
    var kkChiTiet by mutableStateOf<ChiTietKK?>(null); private set
    var kkTrang by mutableStateOf(1)
    val kkQuetDuoc get()=screen=="KK-03" && kiemKeBat && kk?.coQuyen==true && !busy && pending==null && !journalFault && !dangGoQr
    private fun resetKK(){kk=null;kkMoiTai=false;kkHoiJob?.cancel();kkTimJob?.cancel();kkTungTem=true;kkGeneration++;boManNhapKK();kkDanhSach=emptyList();kkChiTiet=null}
    private fun boManNhapKK(){kkGoTay="";kkQr="";kkKetQua=null;kkMoc=null;kkSoCuon="";kkLanDem=null;kkCach="";kkKhaiBao=KhaiBaoMoi();kkTuKhoa="";kkGoiY=emptyList();kkSanPham=null}
    private suspend fun taiKK()=DocKK.trangThai(request("api/kiem-ke/trang-thai"))
    /** Mỗi lần về màn chính hỏi lại trạng thái; lỗi thì màn chính giữ như hiện trạng (anh Bill chốt 22/12). */
    fun vaoManChinh(){
        if(kkMoiTai){kkMoiTai=false;return}
        if(user==null)return
        kkHoiJob?.cancel()
        kkHoiJob=viewModelScope.launch{try{kk=taiKK()}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;kk=null;notice("Không hỏi được trạng thái kiểm kê.")}}
    }
    private fun dotKK()=kk?.dotId?:throw IllegalArgumentException("Không có đợt kiểm kê đang mở.")
    fun openKiemKe()=run{
        require(pending==null && !journalFault){"Còn giao dịch chưa xác minh."}
        kkHoiJob?.cancel() // lần hỏi của màn chính về trễ không được ghi đè trạng thái vừa tải
        kk=taiKK();require(kiemKeBat && kk?.coQuyen==true){"Kho không còn kiểm kê hoặc tài khoản không có quyền kiểm kê."}
        boManNhapKK();kkGeneration++;show("KK-03")
    }
    private suspend fun capNhatSoKK(){try{kk=taiKK()}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e}}
    private suspend fun veManQuetKK(){boManNhapKK();kkGeneration++;show("KK-03");capNhatSoKK();if(!kiemKeBat)show("02")}
    /** Lỗi khi ghi: không tự gửi lại; không biết kết quả thì báo quét lại để kiểm tra; đợt đóng thì về màn chính. */
    private suspend fun loiGhiKK(e:Exception,tieuDe:String="Lưu thất bại",biTuChoi:()->Unit={}){
        if(e is kotlinx.coroutines.CancellationException)throw e
        if(e is ApiError && (e.status==401 || e.code=="USER_INACTIVE"))throw e
        val (b,veNha)=if(e is ApiError)ChuKK.baoLoi(e.status,e.code,e.message.orEmpty(),kkQr,kk?.maDot.orEmpty(),tieuDe) else ChuKK.baoLoi(null,"","",kkQr,kk?.maDot.orEmpty(),tieuDe)
        baoKK(b);if(veNha){boManNhapKK();kkGeneration++;show("02")} else if(e is ApiError && !ChuKK.chuaBiet(e.status,e.code))biTuChoi()
    }
    private suspend fun quetVaMoKK(qr:String,goTay:Boolean=false){
        val dot=dotKK();kkQr=qr
        val k=try{DocKK.ketQua(request("api/kiem-ke/quet",obj("dot_id" to dot,"qr" to qr,"quet_tung_tem" to kkTungTem)))}catch(e:Exception){loiGhiKK(e);return}
        // Gõ tay: ghi xong thì xóa chữ để gõ cuộn tiếp; không tìm thấy thì giữ để sửa. Sang màn nhập khác thì bỏ.
        if(if(k.ketQua=="CAN_NHAP")!(goTay && k.man=="KHONG_TIM_THAY") else goTay && k.ketQua=="DA_GHI")kkGoTay=""
        if(k.ketQua!="CAN_NHAP"){baoKK(ChuKK.baoQuet(k));kkQr="";capNhatSoKK();return}
        val dt=k.doiTuong!!;val d=k.dong;kkKetQua=k
        when(k.man){
            "CUON_LE","CHO_XUAT_LE"->{val h=dt.heThong!!;kkMoc=if(d?.soDau!=null && d.soCuoi!=null && d.chieuDai!=null)MocNhap.tu(d.soDau,d.soCuoi,d.chieuDai) else MocNhap.tu(h.soDau!!,h.soCuoi!!,h.chieuDai!!);show(if(k.man=="CUON_LE")"KK-05" else "KK-06")}
            "CUON_CHAN_SO_LUONG"->{kkSoCuon="";kkLanDem=LanDem(UUID.randomUUID().toString());show("KK-10")}
            else->{
                kkGoiY=emptyList()
                if(d!=null && d.loai=="CUON_LE"){kkCach="moi";kkSanPham=d.sanPham;kkTuKhoa=d.sanPham?.let{"${it.ma} · ${it.ten}"}.orEmpty();kkKhaiBao=KhaiBaoMoi(d.soCuoi?.toString().orEmpty(),d.chieuDai?.toString().orEmpty(),if((d.soCuoi?:0)<(d.soDau?:0))-1 else 1)}
                else{kkCach="";kkSanPham=null;kkTuKhoa="";kkKhaiBao=KhaiBaoMoi()}
                show("KK-12")
            }
        }
    }
    fun quetKK(raw:String,generation:Long=kkGeneration,goTay:Boolean=false){
        if(!kkQuetDuoc || generation!=kkGeneration)return
        run{
            val qr=raw.trim();require(qr.isNotEmpty() && qr.length<=2000 && qr.none{it.isISOControl()}){"Mã QR không hợp lệ."}
            kkGeneration++;quetVaMoKK(qr,goTay)
        }
    }
    private fun ghiKK(path:String,body:JSONObject,tieuDeLoi:String="Lưu thất bại",biTuChoi:()->Unit={},thanhCong:(KetQuaKK)->BaoKK)=run{
        body.put("dot_id",dotKK()).put("qr",kkQr)
        val k=try{DocKK.ketQua(request(path,body))}catch(e:Exception){loiGhiKK(e,tieuDeLoi,biTuChoi);return@run}
        baoKK(if(k.ketQua=="NGUOI_KHAC_DA_QUET")ChuKK.baoQuet(k) else thanhCong(k));veManQuetKK()
    }
    private fun chuaLuu(loi:String){baoKK(BaoKK(MucBao.LOI,"Chưa lưu được",loi))}
    fun luuMocKK(){
        if(busy || (screen!="KK-05" && screen!="KK-06"))return
        val m=kkMoc?:return;val loi=m.loiKhiLuu();if(loi.isNotEmpty()){chuaLuu(loi);return}
        ghiKK(if(screen=="KK-05")"api/kiem-ke/cuon-le" else "api/kiem-ke/cho-xuat-le",obj("so_dau" to m.dau,"so_cuoi" to m.cuoi,"chieu_dai" to m.dai)){BaoKK(MucBao.OK,"Đã lưu số thực tế","${m.dau} → ${m.cuoi} · ${m.dai} m")}
    }
    fun datLaiMocKK(){val h=kkKetQua?.doiTuong?.heThong?:return;kkMoc=MocNhap.tu(h.soDau?:return,h.soCuoi?:return,h.chieuDai?:return)}
    /** Màn 10: cùng một lần đếm giữ nguyên ma_lan tới khi lưu được, bấm lưu lại không cộng hai lần. */
    fun luuSoCuonKK(){
        if(busy || screen!="KK-10")return
        val lan=kkLanDem?:return
        if(!lan.khoa)ChuKK.loiSoCuon(kkSoCuon)?.let{chuaLuu(it);return}
        val n=lan.soGui(kkSoCuon)!!
        // Từ lúc gửi tới khi biết kết quả, số và mã lần bị khóa (ô nhập bị tắt) — xem LanDem.
        kkLanDem=lan.daGui(n);kkSoCuon=n.toString()
        // Máy chủ từ chối chắc chắn (4xx) thì lần này chưa ghi: mở khóa để sửa số.
        ghiKK("api/kiem-ke/cuon-chan-so-luong",obj("so_luong" to n,"ma_lan" to lan.maLan),biTuChoi={kkLanDem=lan}){k->BaoKK(MucBao.OK,"Đã lưu lần đếm","$n cuộn · nhóm đã kiểm kê ${k.dong?.soLuong?:n} cuộn")}
    }
    fun timSanPhamKK(t:String){
        kkTuKhoa=t;kkSanPham=null;kkTimJob?.cancel()
        val q=t.trim().take(100)
        if(q.isEmpty()){kkGoiY=emptyList();return}
        kkTimJob=viewModelScope.launch{
            kotlinx.coroutines.delay(300)
            kkGoiY=try{DocKK.sanPhamList(request("api/kiem-ke/san-pham",query=mapOf("q" to q)))}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;emptyList()}
        }
    }
    fun chonSanPhamKK(p:SanPhamKK){kkTimJob?.cancel();kkSanPham=p;kkTuKhoa="${p.ma} · ${p.ten}";kkGoiY=emptyList()}
    fun luuKhaiBaoKK(){
        if(busy || screen!="KK-12")return
        val k=kkKhaiBao;val loi=k.loiKhiLuu(kkSanPham!=null);if(loi.isNotEmpty()){chuaLuu(loi);return}
        val sp=kkSanPham!!;val dau=k.dau()!!;val cuoi=soNguyen(k.cuoi)!!;val dai=soNguyen(k.dai)!!
        ghiKK("api/kiem-ke/cuon-le-moi",obj("san_pham_id" to sp.id,"so_dau" to dau,"so_cuoi" to cuoi,"chieu_dai" to dai)){BaoKK(MucBao.OK,"Đã lưu khai báo cuộn lẻ mới","${sp.ma} · $dau → $cuoi · $dai m")}
    }
    fun ghiChuaDinhDanhKK(){
        if(busy || screen!="KK-12")return
        val qr=kkQr;kkCach=""
        ghiKK("api/kiem-ke/chua-dinh-danh",obj()){BaoKK(MucBao.OK,"Đã ghi tem chưa định danh",ChuKK.rutGon(qr))}
    }
    private suspend fun taiDanhSachKK(){kkDanhSach=DocKK.danhSach(request("api/kiem-ke/dong-cua-toi"))}
    fun moDanhSachKK()=run{require(kiemKeBat){"Kho không còn kiểm kê."};taiDanhSachKK();kkLoc="tat_ca";show("KK-08")}
    val kkDanhSachLoc get()=kkDanhSach.filter{d->when(kkLoc){"chan"->d.loai=="CUON_CHAN";"le"->d.loai=="CUON_LE";"cho_xuat"->d.loai=="CHO_XUAT_CHAN"||d.loai=="CHO_XUAT_LE";"bat_thuong"->d.batThuong;else->true}}
    /** Bấm dòng màn 8: cuộn chẵn, kiện lấy nguyên → màn 9; loại khác mở lại màn nhập bằng cách quét lại QR của dòng (không ghi gì). */
    fun moDongKK(d:DongKK)=run{
        if(d.loai=="CUON_CHAN" || d.loai=="CHO_XUAT_CHAN"){kkChiTiet=DocKK.chiTiet(request("api/kiem-ke/dong/${d.id}"));kkTrang=1;show("KK-09")}
        else{val qr=d.qr?:throw IllegalArgumentException("Dòng này không có mã tem để mở lại.");quetVaMoKK(qr)}
    }
    fun xoaKK(qr:String?,maLan:String?,mo:String)=run{
        val c=kkChiTiet?:return@run
        val body=obj("dot_id" to dotKK(),"chi_tiet_id" to c.dong.id).apply{if(qr!=null)put("qr",qr) else put("ma_lan",maLan)}
        val k=try{DocKK.ketQua(request("api/kiem-ke/xoa",body))}catch(e:Exception){loiGhiKK(e,"Xoá thất bại");return@run}
        baoKK(BaoKK(MucBao.OK,"Đã xoá KK",mo));capNhatSoKK()
        if(k.dong==null){try{taiDanhSachKK()}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e};kkChiTiet=null;show("KK-08")}
        else kkChiTiet=try{DocKK.chiTiet(request("api/kiem-ke/dong/${c.dong.id}"))}catch(e:Exception){if(e is kotlinx.coroutines.CancellationException)throw e;kkChiTiet}
    }
    private fun backKK(){
        when(screen){
            "KK-03"->{boManNhapKK();kkGeneration++;show("02")}
            "KK-05","KK-06","KK-10","KK-12","KK-08"->{val giu=if(screen=="KK-12")kkGoTay else "";boManNhapKK();kkGoTay=giu;kkGeneration++;show("KK-03");viewModelScope.launch{capNhatSoKK()}}
            "KK-09"->{kkChiTiet=null;show("KK-08");run{taiDanhSachKK()}}
        }
    }
    fun huyNhapKK(){if(!busy)backKK()}
    fun quetTiepKK(){if(!busy){kkChiTiet=null;boManNhapKK();kkGeneration++;show("KK-03");viewModelScope.launch{capNhatSoKK()}}}

    fun back(){
        if(busy||pending!=null||journalFault)return
        clearMessage();when(screen){"02"->logout();"03"->if(planner || b3TuManChinh)show("02") else logout();"04"->show("03");"05","06","07A","07B"->{resetReel();show("04")};"08","09"->finishReel();"B4-01"->{resetB4();show("02")};"B4-02"->cancelB4Review();"12A"->show("02");"12B"->{clearPlanning();show("12A")};else->if(screen.startsWith("KK-"))backKK()}
    }

    // Để cuối lớp: chạy sau khi mọi thuộc tính ở trên đã khởi tạo.
    init {
        hangIn?.let{h->viewModelScope.launch{h.viec.collect{temIn=it}}}
        viewModelScope.launch{PhienLamViec.theoDoi.collect{theoDoi=it;themKeHoachMoi()}}
        viewModelScope.launch{PhienLamViec.vuaBao.collect{ds->bao(ThongBaoNoi("Kế hoạch mới: "+ds.joinToString(", "){it.ma},"Kéo thanh thông báo xuống rồi bấm để mở.",false,++maThongBao,MucBao.TIN))}}
        // Android dựng lại màn hình trong lúc dịch vụ nền còn chạy: vào tiếp, không bắt đăng nhập lại.
        if(PhienLamViec.conPhien){user=PhienLamViec.user;run{vaoManDauTien()}}
    }
}
