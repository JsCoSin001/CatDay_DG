package vn.catday.dg

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ── Quy tắc báo và nhắc: không đụng tới Android, giờ đưa từ ngoài vào ──

private const val PHUT=60_000L
private const val HOI_TRONG_GIO=3*PHUT
/** Ngoài giờ chỉ hỏi để giữ phiên đăng nhập (máy chủ hết phiên sau 120 phút) và nhận giờ thông báo mới. */
private const val HOI_NGOAI_GIO=60*PHUT
private const val NHAC_LAI=10*PHUT
private val VN=ZoneId.of("Asia/Ho_Chi_Minh")

data class KeHoachMoi(val id:Long,val ma:String,val khach:String,val soMatHang:Int,val lapLuc:String){
    val moTa get()=listOf(khach,"$soMatHang mặt hàng").filter{it.isNotBlank()}.joinToString(" · ")
}
/** Khung giờ được báo, tính bằng phút trong ngày theo giờ Việt Nam; tu > den là qua nửa đêm. */
data class GioBao(val tu:Int,val den:Int)
data class PhanHoi(val kiemKe:Boolean,val gio:GioBao?,val keHoach:List<KeHoachMoi>)
enum class KetNoi { TOT, MAT_MANG, HET_PHIEN }
/** bao: mỗi kế hoạch một thông báo có chuông; nhac: rung một lần chung cho mọi kế hoạch chưa nhận. */
data class Viec(val bao:List<KeHoachMoi>,val nhac:Boolean)

data class TheoDoi(
    val chuaNhan:List<KeHoachMoi> = emptyList(),
    val daBao:Set<Long> = emptySet(),
    /** Đã mở xem trên máy nhưng máy chủ chưa ghi nhận: không báo nữa, gửi lại ở lần hỏi sau. */
    val choGui:Set<Long> = emptySet(),
    val daGui:Set<Long> = emptySet(),
    val gio:GioBao?=null,
    val kiemKe:Boolean=false,
    val ketNoi:KetNoi=KetNoi.TOT,
    val hoiLuc:Long?=null,
    val nhacLuc:Long?=null,
){
    private fun phutTrongNgay(luc:Long)=Instant.ofEpochMilli(luc).atZone(VN).let{it.hour*60+it.minute}
    fun trongGio(luc:Long):Boolean{
        val g=gio?:return true;val p=phutTrongNgay(luc)
        return if(g.tu<g.den)p>=g.tu && p<g.den else p>=g.tu || p<g.den
    }
    private fun toiMoc(luc:Long,phut:Int):Long{
        val trongNgay=Math.floorMod(luc+7*60*PHUT,1440*PHUT)
        return Math.floorMod(phut*PHUT-trongNgay-1,1440*PHUT)+1
    }
    /** Đồng hồ máy bị chỉnh lùi thì coi như đã tới hạn, không im lặng chờ. */
    private fun toiHan(truoc:Long?,cach:Long,luc:Long)=truoc==null || luc-truoc>=cach || luc<truoc
    fun canHoi(luc:Long):Boolean=when{
        ketNoi==KetNoi.HET_PHIEN->false
        trongGio(luc)->toiHan(hoiLuc,HOI_TRONG_GIO,luc) || !trongGio(hoiLuc!!)
        else->toiHan(hoiLuc,HOI_NGOAI_GIO,luc)
    }
    fun nhanPhanHoi(p:PhanHoi,luc:Long):TheoDoi{
        val moi=copy(gio=p.gio,kiemKe=p.kiemKe,ketNoi=KetNoi.TOT,hoiLuc=luc)
        val dangHien=chuaNhan.map{it.id}.toSet();val trong=moi.trongGio(luc)
        // Ngoài giờ: kế hoạch lập thêm được giữ lại tới giờ mở mới hiện.
        val ds=p.keHoach.filter{it.id !in choGui && (trong || it.id in dangHien)}
        return moi.copy(chuaNhan=ds,daBao=daBao intersect ds.map{it.id}.toSet())
    }
    fun laMoi(id:Long)=chuaNhan.any{it.id==id}
    fun matMang(luc:Long)=copy(ketNoi=KetNoi.MAT_MANG,hoiLuc=luc)
    fun hetPhien()=TheoDoi(gio=gio,ketNoi=KetNoi.HET_PHIEN)
    /** Người cắt vừa mở được kế hoạch: tính là đã nhận. */
    fun mo(id:Long)=if(id in daGui && chuaNhan.none{it.id==id})this else copy(chuaNhan=chuaNhan.filter{it.id!=id},daBao=daBao-id,choGui=choGui+id)
    fun daGui(id:Long)=copy(choGui=choGui-id,daGui=daGui+id)
    fun nhip(luc:Long):Pair<TheoDoi,Viec>{
        val khong=Viec(emptyList(),false)
        // Quên "đã báo" khi hết giờ hoặc kiểm kê, để lúc mở lại báo đủ mọi kế hoạch chưa nhận.
        if(kiemKe || !trongGio(luc))return copy(daBao=emptySet(),nhacLuc=null) to khong
        val moi=chuaNhan.filter{it.id !in daBao}
        if(moi.isNotEmpty())return copy(daBao=chuaNhan.map{it.id}.toSet(),nhacLuc=luc) to Viec(moi,false)
        if(chuaNhan.isNotEmpty() && toiHan(nhacLuc,NHAC_LAI,luc))return copy(nhacLuc=luc) to Viec(emptyList(),true)
        return this to khong
    }
    /** Mili giây tới việc kế tiếp: hỏi máy chủ, nhắc lại, hoặc tới giờ mở/đóng. */
    fun cho(luc:Long):Long{
        if(canHoi(luc))return 0
        val trong=trongGio(luc);val moc=mutableListOf(hoiLuc!!+(if(trong)HOI_TRONG_GIO else HOI_NGOAI_GIO)-luc)
        gio?.let{moc+=toiMoc(luc,if(trong)it.den else it.tu)}
        if(trong && !kiemKe && chuaNhan.isNotEmpty() && nhacLuc!=null)moc+=nhacLuc+NHAC_LAI-luc
        return moc.min().coerceAtLeast(0)
    }
    fun dongCoDinh(luc:Long):String=when{
        ketNoi==KetNoi.HET_PHIEN->"Đăng nhập lại để nhận kế hoạch"
        !trongGio(luc)->gio!!.tu.let{"Ngoài giờ làm việc, báo lại từ %d:%02d".format(it/60,it%60)}
        ketNoi==KetNoi.MAT_MANG->"Mất kết nối máy chủ"
        kiemKe->"Đang kiểm kê, xong sẽ báo kế hoạch mới"
        else->"Đang chờ kế hoạch mới"
    }
}
fun docPhanHoi(j:JSONObject)=PhanHoi(j.getBoolean("dang_kiem_ke"),j.optJSONObject("gio_bao")?.let{GioBao(it.getInt("tu"),it.getInt("den"))},
    j.getJSONArray("ke_hoach").let{a->(0 until a.length()).map{i->a.getJSONObject(i).let{KeHoachMoi(it.getLong("id"),it.getString("ma_ke_hoach"),it.s("khach_hang"),it.getInt("so_mat_hang"),it.s("lap_luc"))}}})
/** "Lập 08:15"; kế hoạch của ngày khác thì kèm ngày. */
fun chuLap(lapLuc:String,luc:Long):String{
    val t=try{Instant.parse(lapLuc).atZone(VN)}catch(_:Exception){return ""}
    val homNay=Instant.ofEpochMilli(luc).atZone(VN).toLocalDate()
    return "Lập "+t.format(DateTimeFormatter.ofPattern(if(t.toLocalDate()==homNay)"HH:mm" else "dd/MM HH:mm"))
}

// ── Phiên làm việc dùng chung cho màn hình và dịch vụ nền; mất khi tiến trình tắt ──

const val EXTRA_KE_HOACH="ke_hoach_id"

object PhienLamViec {
    val api=Api(BuildConfig.SERVER_URL)
    var user:JSONObject?=null; private set
    private val trangThai=MutableStateFlow(TheoDoi())
    val theoDoi=trangThai.asStateFlow()
    /** Kế hoạch vừa báo lúc app đang mở, để màn hình hiện thông báo nổi. */
    val vuaBao=MutableSharedFlow<List<KeHoachMoi>>(extraBufferCapacity=8)
    val danhThuc=Channel<Unit>(Channel.CONFLATED)
    var appDangMo=false
    val conPhien get()=user!=null && theoDoi.value.ketNoi!=KetNoi.HET_PHIEN

    fun dangNhap(context:Context,nguoi:JSONObject){user=nguoi;trangThai.value=TheoDoi();batDau(context)}
    /** Gọi lại nhiều lần không sao: dịch vụ đang chạy thì giữ nguyên. */
    fun batDau(context:Context){
        if(!conPhien)return
        // Android cấm bật dịch vụ khi app vừa bị đưa xuống nền; lần mở app sau sẽ bật lại.
        try{ContextCompat.startForegroundService(context,Intent(context,DichVuKeHoach::class.java))}catch(_:IllegalStateException){}
    }
    fun ketThuc(context:Context){user=null;trangThai.value=TheoDoi();api.clear();context.stopService(Intent(context,DichVuKeHoach::class.java))}
    /** Người cắt vừa mở được kế hoạch: tính là đã nhận, dịch vụ gửi lên máy chủ ngay. */
    fun moKeHoach(id:Long){doi{it.mo(id)};danhThuc.trySend(Unit)}
    fun doi(f:(TheoDoi)->TheoDoi){trangThai.update(f)}
}

// ── Dịch vụ nền: hỏi máy chủ, phát thông báo theo TheoDoi ──

class DichVuKeHoach:Service(){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var vong:Job?=null
    private val nm by lazy{getSystemService(NotificationManager::class.java)}
    private val am by lazy{getSystemService(AlarmManager::class.java)}
    private val giuThuc by lazy{getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"catday:ke-hoach").apply{setReferenceCounted(false)}}
    private val nhanBaoThuc=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){giuThuc.acquire(PHUT);PhienLamViec.danhThuc.trySend(Unit)}}
    private val baoThuc by lazy{PendingIntent.getBroadcast(this,0,Intent(HANH_DONG_BAO_THUC).setPackage(packageName),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)}

    override fun onBind(intent:Intent?):IBinder?=null
    override fun onCreate(){
        super.onCreate()
        taoKenh();hienCoDinh();nm.cancel(ID_HET_PHIEN)
        ContextCompat.registerReceiver(this,nhanBaoThuc,IntentFilter(HANH_DONG_BAO_THUC),ContextCompat.RECEIVER_NOT_EXPORTED)
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        hienCoDinh()
        if(vong==null)vong=scope.launch{chay()}
        return START_NOT_STICKY // phiên đăng nhập nằm trong bộ nhớ, tiến trình tắt thì phải đăng nhập lại
    }
    override fun onTaskRemoved(rootIntent:Intent?){PhienLamViec.ketThuc(this)}
    override fun onDestroy(){
        scope.cancel();unregisterReceiver(nhanBaoThuc);am.cancel(baoThuc)
        if(giuThuc.isHeld)giuThuc.release()
        dangHien().forEach{nm.cancel(THE_KE_HOACH,it)}
        super.onDestroy()
    }

    private suspend fun chay(){
        while(PhienLamViec.user!=null){
            giuThuc.acquire(2*PHUT)
            goThongBaoThua()
            PhienLamViec.theoDoi.value.let{if(it.canHoi(System.currentTimeMillis()) || it.choGui.isNotEmpty())hoiMayChu()}
            if(PhienLamViec.user==null)return
            if(PhienLamViec.theoDoi.value.ketNoi==KetNoi.HET_PHIEN){baoHetPhien();stopSelf();return}
            val luc=System.currentTimeMillis()
            val (moi,viec)=PhienLamViec.theoDoi.value.nhip(luc)
            PhienLamViec.doi{moi}
            goThongBaoThua();phat(viec);hienCoDinh()
            val cho=moi.cho(luc).coerceAtLeast(1000)
            // Trong giờ giữ máy thức để đúng nhịp 3 phút; ngoài giờ cho máy ngủ, dùng báo thức.
            if(moi.trongGio(luc)){am.cancel(baoThuc);giuThuc.acquire(cho+PHUT)} else {datBaoThuc(luc+cho);giuThuc.release()}
            withTimeoutOrNull(cho){PhienLamViec.danhThuc.receive()}
        }
    }
    private suspend fun goi(path:String,data:JSONObject?=null)=withContext(Dispatchers.IO){PhienLamViec.api.call(path,data)}
    private suspend fun hoiMayChu(){
        try{
            for(id in PhienLamViec.theoDoi.value.choGui){
                // 409, 404: kế hoạch không còn giao cho mình, không gửi lại nữa.
                try{goi("api/b3/ke-hoach/$id/da-nhan",obj())}catch(e:ApiError){if(e.status!=409 && e.status!=404)throw e}
                PhienLamViec.doi{it.daGui(id)}
            }
            val p=docPhanHoi(goi("api/b3/ke-hoach-chua-nhan"))
            PhienLamViec.doi{it.nhanPhanHoi(p,System.currentTimeMillis())}
        }catch(e:CancellationException){throw e}
        catch(e:Exception){
            val hetPhien=e is ApiError && (e.status==401 || e.code=="USER_INACTIVE")
            PhienLamViec.doi{if(hetPhien)it.hetPhien() else it.matMang(System.currentTimeMillis())}
        }
    }
    private fun datBaoThuc(luc:Long){
        try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,luc,baoThuc)}
        catch(_:SecurityException){am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,luc,baoThuc)} // chưa được miễn hạn chế pin
    }

    private fun taoKenh(){
        val rung=RUNG
        fun kenh(id:String,ten:String,muc:Int)=NotificationChannel(id,ten,muc).apply{enableVibration(true);vibrationPattern=rung;lockscreenVisibility=Notification.VISIBILITY_PUBLIC}
        nm.createNotificationChannels(listOf(
            kenh(KENH_MOI,"Kế hoạch mới",NotificationManager.IMPORTANCE_HIGH),
            // App đang mở đã có thông báo nổi riêng, kênh này chỉ kêu và rung, không che màn hình.
            kenh(KENH_MOI_TRONG_APP,"Kế hoạch mới khi đang mở app",NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(KENH_CHO,"Đang chờ kế hoạch",NotificationManager.IMPORTANCE_LOW).apply{setShowBadge(false)}))
    }
    private fun moApp(ma:Int,id:Long?=null)=PendingIntent.getActivity(this,ma,
        Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).apply{id?.let{putExtra(EXTRA_KE_HOACH,it)}},
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun khung(kenh:String,tieuDe:String)=NotificationCompat.Builder(this,kenh).setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(tieuDe).setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
    private fun hienCoDinh(){
        val t=PhienLamViec.theoDoi.value;val luc=System.currentTimeMillis()
        val n=khung(KENH_CHO,t.dongCoDinh(luc)).setOngoing(true).setShowWhen(false).setContentIntent(moApp(0))
        t.hoiLuc?.let{n.setContentText("Kiểm tra lúc "+Instant.ofEpochMilli(it).atZone(VN).format(DateTimeFormatter.ofPattern("HH:mm")))}
        ServiceCompat.startForeground(this,ID_CO_DINH,n.build(),if(android.os.Build.VERSION.SDK_INT>=34)ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }
    private fun baoHetPhien(){
        val t=PhienLamViec.theoDoi.value;val luc=System.currentTimeMillis()
        nm.notify(ID_HET_PHIEN,khung(KENH_MOI,t.dongCoDinh(luc)).setContentText("Phiên đăng nhập đã hết.").setSilent(!t.trongGio(luc)).setAutoCancel(true).setContentIntent(moApp(0)).build())
    }
    private fun dangHien()=nm.activeNotifications.filter{it.tag==THE_KE_HOACH}.map{it.id}
    private fun goThongBaoThua(){val con=PhienLamViec.theoDoi.value.chuaNhan.map{it.id.toInt()};dangHien().filter{it !in con}.forEach{nm.cancel(THE_KE_HOACH,it)}}
    private fun hien(k:KeHoachMoi,imLang:Boolean){
        val mo=moApp(k.id.toInt(),k.id)
        // Không tự gỡ khi bấm: đang cắt dở thì kế hoạch vẫn là chưa nhận. Mở được kế hoạch thì goThongBaoThua gỡ.
        nm.notify(THE_KE_HOACH,k.id.toInt(),khung(if(PhienLamViec.appDangMo)KENH_MOI_TRONG_APP else KENH_MOI,"Kế hoạch mới: ${k.ma}").setContentText(listOf(k.moTa,chuLap(k.lapLuc,System.currentTimeMillis())).filter{it.isNotEmpty()}.joinToString(" · "))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setGroup("$THE_KE_HOACH:${k.id}") // mỗi kế hoạch một nhóm: từ 4 thông báo Android tự gộp, bấm nhóm gộp chỉ mở app chứ không mở kế hoạch
            .setSilent(imLang).setContentIntent(mo).addAction(0,"XEM",mo).build())
    }
    private fun phat(viec:Viec){
        viec.bao.forEach{hien(it,false)}
        if(viec.bao.isNotEmpty() && PhienLamViec.appDangMo)PhienLamViec.vuaBao.tryEmit(viec.bao)
        if(viec.nhac){
            val con=dangHien();PhienLamViec.theoDoi.value.chuaNhan.filter{it.id.toInt() !in con}.forEach{hien(it,true)} // người cắt đã gạt bỏ
            rung()
        }
    }
    @Suppress("DEPRECATION")
    private fun rung(){
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(RUNG,-1),AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
    }
    companion object {
        const val KENH_MOI="ke_hoach_moi"
        const val KENH_MOI_TRONG_APP="ke_hoach_moi_trong_app"
        private const val KENH_CHO="cho_ke_hoach"
        private const val THE_KE_HOACH="ke_hoach"
        private const val ID_CO_DINH=1
        private const val ID_HET_PHIEN=2
        private const val HANH_DONG_BAO_THUC="vn.catday.dg.HOI_KE_HOACH"
        private val RUNG=longArrayOf(0,600,250,600)
    }
}
