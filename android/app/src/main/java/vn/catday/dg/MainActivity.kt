package vn.catday.dg

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

class MainActivity: ComponentActivity() {
    private val model:AppModel by viewModels()
    private val scanner=StringBuilder()
    private var lastKeyTime=0L
    private val b4Scanner=B4ScannerFrame()
    private var b4LastGeneration=-1L
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme=lightColorScheme(primary=Blue,secondary=Green,background=Bg,surface=Color.White,onSurface=Ink,error=Red), shapes=Shapes(small=RoundedCornerShape(8.dp),medium=RoundedCornerShape(12.dp),large=RoundedCornerShape(16.dp))) { CatDay(model) } }
    }
    // Generic keyboard-wedge scanner; configure hardware to send ENTER suffix.
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(model.screen.startsWith("B4-") || (model.screen=="11" && model.pending?.s("kind")=="EXPORT")){
            scanner.clear()
            if(b4LastGeneration!=model.b4Generation){b4Scanner.invalidate();b4LastGeneration=model.b4Generation}
            val enter=event.keyCode==KeyEvent.KEYCODE_ENTER || event.keyCode==KeyEvent.KEYCODE_NUMPAD_ENTER
            val c=event.unicodeChar
            // When reviewing, consume hardware text and ENTER.
            // Scanner SDK/IME-injected text still requires validation on the actual POS.
            val search=model.screen=="B4-01" && model.b4SearchFocused && !model.busy
            if(enter || c>=32 && c!=127 || event.isPrintingKey){
                if(event.action==KeyEvent.ACTION_DOWN){
                    val raw=b4Scanner.key(c,enter,event.eventTime,model.b4ScanAllowed)
                    if(raw!=null)model.resolveB4(raw)
                }
                return if(search)super.dispatchKeyEvent(event) else true
            }
            return super.dispatchKeyEvent(event)
        }
        b4Scanner.reset();b4LastGeneration=-1L
        if(model.screen!="04" || model.busy){scanner.clear();return super.dispatchKeyEvent(event)}
        if(event.action==KeyEvent.ACTION_DOWN){
            if(event.eventTime-lastKeyTime>1500)scanner.clear()
            lastKeyTime=event.eventTime
            if(event.keyCode==KeyEvent.KEYCODE_ENTER || event.keyCode==KeyEvent.KEYCODE_NUMPAD_ENTER){val raw=scanner.toString();scanner.clear();if(raw.isNotBlank())model.resolve(raw);return true}
            val c=event.unicodeChar
            if(c>=32 && c!=127){if(scanner.length<2000)scanner.append(c.toChar()) else scanner.clear();return true}
        }
        return super.dispatchKeyEvent(event)
    }
}
private val Blue=Color(0xFF0D6EFD);private val Green=Color(0xFF198754);private val Bg=Color(0xFFF4F8FC);private val Ink=Color(0xFF17334F);private val Muted=Color(0xFF526B85);private val Red=Color(0xFFB42318);private val Line=Color(0xFFD6E1ED);private val Pale=Color(0xFFEAF3FF);private val Orange=Color(0xFFB45309);private val Brown=Color(0xFF7A4A0B)
private fun fmt(n:Long)=NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(n)
@Composable private fun Small(t:String){Text(t,fontSize=13.sp,color=Muted)}
@Composable private fun Heading(t:String){Text(t,fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=Ink)}
@Composable private fun Panel(content:@Composable ColumnScope.()->Unit){Column(Modifier.fillMaxWidth().background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)}
@Composable private fun Collapsible(title:String,initial:Boolean=false,content:@Composable ColumnScope.()->Unit){var opened by remember{mutableStateOf(initial)};Panel{Row(Modifier.fillMaxWidth().heightIn(min=40.dp).clickable{opened=!opened},verticalAlignment=Alignment.CenterVertically){Text(title,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f));Text(if(opened)"⌃" else "⌄",color=Muted,fontSize=22.sp)};if(opened)content()}}
@Composable private fun Primary(text:String,enabled:Boolean=true,green:Boolean=false,action:()->Unit){Button(onClick=action,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(8.dp),colors=ButtonDefaults.buttonColors(containerColor=if(green)Green else Blue)){Text(text,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)}}
@Composable private fun Secondary(text:String,enabled:Boolean=true,action:()->Unit){OutlinedButton(onClick=action,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(8.dp)){Text(text,textAlign=TextAlign.Center)}}
@Composable private fun Field(label:String,value:String,onChange:(String)->Unit,enabled:Boolean=true,number:Boolean=false,password:Boolean=false,placeholder:String="",modifier:Modifier=Modifier.fillMaxWidth()){
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){Small(label);OutlinedTextField(value,onChange,modifier=Modifier.fillMaxWidth(),enabled=enabled,singleLine=true,placeholder={if(placeholder.isNotBlank())Text(placeholder)},visualTransformation=if(password)PasswordVisualTransformation() else VisualTransformation.None,keyboardOptions=KeyboardOptions(keyboardType=if(password)KeyboardType.Password else if(number)KeyboardType.Number else KeyboardType.Text),shape=RoundedCornerShape(8.dp))}
}
@Composable private fun <T> Combo(label:String,selected:T?,options:List<T>,text:(T)->String,enabled:Boolean=true,onSelect:(T)->Unit){
    var opened by remember{mutableStateOf(false)}
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){if(label.isNotBlank())Small(label);Box(Modifier.fillMaxWidth()){OutlinedButton(onClick={opened=true},enabled=enabled && options.isNotEmpty(),modifier=Modifier.fillMaxWidth().heightIn(min=50.dp),shape=RoundedCornerShape(8.dp)){Text(selected?.let(text)?:"— Chọn —",modifier=Modifier.weight(1f),textAlign=TextAlign.Start);Text("⌄")};DropdownMenu(expanded=opened,onDismissRequest={opened=false},modifier=Modifier.heightIn(max=340.dp)){options.forEach{option->DropdownMenuItem(text={Text(text(option))},onClick={opened=false;onSelect(option)})}}}}
}
@Composable private fun DataLine(k:String,v:String){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){Small(k);Spacer(Modifier.weight(1f));Text(v,fontWeight=FontWeight.Medium,textAlign=TextAlign.End)}}
@Composable private fun Header(title:String,m:AppModel,back:Boolean=true,account:Boolean=false){Row(Modifier.fillMaxWidth().background(Blue,RoundedCornerShape(8.dp)).padding(8.dp),verticalAlignment=Alignment.CenterVertically){if(back)TextButton(onClick=m::back,enabled=!m.busy){Text("‹",color=Color.White,fontSize=25.sp)};Text(title,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=19.sp,modifier=Modifier.weight(1f));if(account)TextButton(onClick={m.passwordOpen=true},enabled=!m.busy && m.pending==null){Text("Đổi mật khẩu",color=Color.White,fontSize=12.sp)}}}
@Composable private fun Notice(m:AppModel){if(m.message.isNotBlank())Text(m.message,color=if(m.messageGood)Green else Red,fontSize=14.sp,modifier=Modifier.fillMaxWidth().background(if(m.messageGood)Color(0xFFE5F4EB) else Color(0xFFFFF0ED),RoundedCornerShape(8.dp)).padding(10.dp))}
@Composable private fun Frame(m:AppModel,title:String,account:Boolean=false,footer:(@Composable ColumnScope.()->Unit)?=null,body:@Composable ColumnScope.()->Unit){Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(10.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Header(title,m,account=account);if(m.busy)LinearProgressIndicator(Modifier.fillMaxWidth());Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){Notice(m);body()};footer?.invoke(this)}}
@Composable private fun CatDay(m:AppModel){
    BackHandler(m.screen!="01" || m.passwordOpen){if(m.passwordOpen&&!m.busy)m.passwordOpen=false else m.back()}
    Surface(Modifier.fillMaxSize(),color=Bg){Box(Modifier.fillMaxSize()){key(m.screen){when(m.screen){"01"->Login(m);"02"->Home(m);"03"->Worklist(m);"04"->Scan(m);"05"->ScanResult(m);"06"->Whole(m);"07A","07B"->Markers(m);"08","09"->Cut(m);"11"->Recovery(m);"12A"->Excel(m);"12B"->Planning(m);"B4-01"->ExportMain(m);"B4-02"->ExportReview(m);else->Text("Màn hình không khả dụng")}};if(m.passwordOpen)PasswordDialog(m);m.thongBaoNoi?.let{HienThongBaoNoi(it,m)}}}
}
/** Thông báo nổi tự tắt: xanh khoảng 1,5 giây, đỏ khoảng 3 giây, không có nút OK. */
@Composable private fun BoxScope.HienThongBaoNoi(t:ThongBaoNoi,m:AppModel){
    LaunchedEffect(t.ma){kotlinx.coroutines.delay(if(t.tot)1500L else 3000L);m.tatThongBaoNoi(t.ma)}
    Row(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(start=16.dp,end=16.dp,top=72.dp).fillMaxWidth().shadow(8.dp,RoundedCornerShape(10.dp)).background(if(t.tot)Color(0xFF146C43) else Red,RoundedCornerShape(10.dp)).padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Box(Modifier.size(26.dp).border(2.dp,Color.White,CircleShape),contentAlignment=Alignment.Center){Text(if(t.tot)"✓" else "!",color=Color.White,fontWeight=FontWeight.Bold,fontSize=15.sp)}
        Column(verticalArrangement=Arrangement.spacedBy(2.dp)){Text(t.tieuDe,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=15.sp);if(t.noiDung.isNotBlank())Text(t.noiDung,color=Color.White,fontSize=13.sp)}
    }
}
@Composable private fun Login(m:AppModel){var name by remember{mutableStateOf("")};var password by remember{mutableStateOf("")};Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.Center){Spacer(Modifier.height(90.dp));Panel{Heading("Đăng nhập");Field("Tên đăng nhập",name,{name=it},!m.busy);Field("Mật khẩu",password,{password=it},!m.busy,password=true);Primary("ĐĂNG NHẬP",!m.busy){m.login(name,password);password=""};if(m.busy)LinearProgressIndicator(Modifier.fillMaxWidth());Notice(m)};Spacer(Modifier.height(20.dp))}}
@Composable private fun Home(m:AppModel){Frame(m,"CatDay_DG",footer={Secondary("Đăng xuất",!m.busy,m::logout)}){Small("Người dùng: ${m.user?.s("username").orEmpty()}");Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Box(Modifier.weight(1f)){HomeTile("Thực hiện kế hoạch","Cắt/lấy dây",!m.busy,m::openB3)};Box(Modifier.weight(1f)){HomeTile("Lập kế hoạch","Theo phân quyền",!m.busy && m.planner,m::openPlanning)}};Row{Box(Modifier.weight(1f)){HomeTile("Đổi mật khẩu","Tài khoản cá nhân",!m.busy){m.passwordOpen=true}};if(m.exporter)Box(Modifier.weight(1f)){HomeTile("Xác nhận xuất kho","Quét QR xuất hàng",!m.busy,m::openB4)}else Spacer(Modifier.weight(1f))}}}
@Composable private fun HomeTile(title:String,sub:String,enabled:Boolean,onClick:()->Unit){Column(Modifier.fillMaxWidth().heightIn(min=112.dp).background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).clickable(enabled=enabled,onClick=onClick).padding(12.dp),verticalArrangement=Arrangement.Center){Heading(title);Small(sub)}}
@Composable private fun PasswordDialog(m:AppModel){var old by remember{mutableStateOf("")};var new by remember{mutableStateOf("")};var again by remember{mutableStateOf("")};AlertDialog(onDismissRequest={if(!m.busy)m.passwordOpen=false},title={Heading("Đổi mật khẩu")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){Small("Mật khẩu mới từ 8 ký tự, tối đa 72 byte, khác mật khẩu hiện tại.");Field("Mật khẩu hiện tại",old,{old=it},!m.busy,password=true);Field("Mật khẩu mới",new,{new=it},!m.busy,password=true);Field("Nhập lại mật khẩu mới",again,{again=it},!m.busy,password=true);Notice(m)}},confirmButton={TextButton(onClick={m.password(old,new,again)},enabled=!m.busy){Text("Lưu mật khẩu")}},dismissButton={TextButton(onClick={m.passwordOpen=false},enabled=!m.busy){Text("Hủy")}})}
@Composable private fun Worklist(m:AppModel){Frame(m,"Cắt/lấy dây",account=true,footer={Row(verticalAlignment=Alignment.CenterVertically){Switch(m.continuous,{m.continuous=it},enabled=!m.busy);Spacer(Modifier.width(8.dp));Text("Quét liên tiếp")};Primary("QUÉT QR",m.scanAllowed,action=m::openScan)}){
    Panel{PlanPicker(m);Secondary("TÌM TOÀN BỘ KẾ HOẠCH",!m.busy){m.choosePlan(null)}}
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){FilterChip(selected=m.section=="pending",onClick={m.chooseSection("pending")},label={Text("Chưa/Đang")},enabled=!m.busy&&m.scopeChosen);FilterChip(selected=m.section=="completed",onClick={m.chooseSection("completed")},label={Text("Đã thực hiện")},enabled=!m.busy&&m.scopeChosen)}
    if(m.scopeChosen && m.worklist.isEmpty()&&!m.busy)Small("Không có công việc trong phạm vi đã chọn.")
    m.worklist.forEach{r->key(r.s("work_id")){WorkCard(r){DataLine("Kế hoạch",r.s("ma_ke_hoach"));DataLine("SL cuộn chẵn",r.s("so_luong_cuon").ifBlank{"—"});DataLine("SL cắt lẻ",r.s("so_cuon_cat_le").ifBlank{"—"});listOf("so_truoc_cat" to "Số trước cắt","so_da_cat" to "Số đã cắt","so_con_lai" to "Số còn lại").forEach{(k,t)->val a=r.optJSONArray(k);DataLine(t,if(a!=null)"${a.optString(0)} – ${a.optString(1)}" else "—")}}}}
    if(m.scopeChosen){Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={m.changePage(m.page-1)},enabled=!m.busy&&m.page>1){Text("‹ Trước")};Spacer(Modifier.weight(1f));Small("${m.page}/${m.lastPage} · ${m.count}");Spacer(Modifier.weight(1f));TextButton(onClick={m.changePage(m.page+1)},enabled=!m.busy&&m.page<m.lastPage){Text("Sau ›")}}}
}}
@Composable private fun Scan(m:AppModel){var camera by remember{mutableStateOf(false)};val context=LocalContext.current;val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){camera=it};Frame(m,"Quét QR",footer={Secondary(if(camera)"Dừng camera" else "Dùng camera dự phòng",!m.busy){if(camera)camera=false else if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)camera=true else permission.launch(Manifest.permission.CAMERA)};Secondary("HỦY",!m.busy,m::back)}){Panel{Small("Phạm vi kế hoạch");Heading(if(m.planId==null)"Toàn bộ kế hoạch" else m.plans.firstOrNull{it.optLong("id")==m.planId}?.s("ma_ke_hoach")?:"Kế hoạch #${m.planId}")};if(camera){NativeCamera(Modifier.fillMaxWidth().height(300.dp),onScan={camera=false;m.resolve(it)})}else{Column(Modifier.fillMaxWidth().heightIn(min=260.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text("▣",fontSize=92.sp,color=Blue);Heading("Sẵn sàng quét QR");Text("Hướng đầu đọc vào tem cuộn dây và nhấn nút quét vật lý trên POS.",textAlign=TextAlign.Center,color=Muted)}}}}
@Composable private fun ScanResult(m:AppModel){Frame(m,"Thực hiện kế hoạch",footer={Secondary("Hủy và quét lại",!m.busy,m::back)}){val s=m.source;Panel{Heading("QR hợp lệ");DataLine("Loại cuộn",if(m.isPartial)"Cuộn lẻ" else "Cuộn chẵn");if(s!=null)Small(s.s("raw_qr"))};val candidates=m.scan?.items("candidate_contexts").orEmpty();if(candidates.size>1)Combo("Chọn kế hoạch / vật tư",m.context,candidates,{it.o("plan").s("ma_ke_hoach")+" · "+it.o("item").s("product_name")},!m.busy,m::chooseContext);m.item?.let{Panel{Heading(it.s("product_name"));Small(m.context!!.o("plan").s("ma_ke_hoach"));DataLine("Chiều dài",if(m.isPartial)"${kotlin.math.abs(s!!.o("partial").getLong("SoCuoi")-s.o("partial").getLong("SoDau"))} m" else "${s!!.s("chieu_dai_1cuon")} m")}};if("TAKE_WHOLE_REEL" in m.actions)Secondary("LẤY NGUYÊN CUỘN",!m.busy){m.chooseAction("TAKE_WHOLE_REEL")};m.actions.firstOrNull{it.startsWith("CUT_")}?.let{a->Primary("CẮT LẺ",!m.busy){m.chooseAction(a)}}}}
@Composable private fun Whole(m:AppModel){val i=m.item;Frame(m,"Lấy nguyên cuộn",footer={Primary("LƯU",!m.busy&&m.pending==null,true,m::saveWhole);Secondary("Hủy",!m.busy,m::back)}){if(i!=null)Panel{Heading(i.s("product_name"));Small(m.context!!.o("plan").s("ma_ke_hoach"));Small("Chiều dài một cuộn");Text(i.s("standard_length")+" m",fontSize=36.sp,color=Blue,fontWeight=FontWeight.Bold);DataLine("Kế hoạch",i.s("whole_required"));DataLine("Đã lấy",i.s("whole_done"));DataLine("Còn lại",(i.optInt("whole_required")-i.optInt("whole_done")).toString())};Panel{Small("Lần này lấy");Text("1 CUỘN",fontSize=30.sp,color=Blue,fontWeight=FontWeight.Bold)};Row(verticalAlignment=Alignment.CenterVertically){Checkbox(m.continuous,{m.continuous=it},enabled=!m.busy);Text("Quét liên tiếp sau khi lưu")}}}
@Composable private fun Markers(m:AppModel){val partial=m.screen=="07B";val mk=if(partial)m.markers else Rules.fullMarkers(m.source?.optLong("chieu_dai_1cuon")?:0,Rules.marker(m.firstEnd),m.firstDirection);Frame(m,"Thông số cuộn dây",footer={Primary("XÁC NHẬN",mk!=null&&!m.busy){m.confirmReel()};Secondary("Hủy và quét lại",!m.busy,m::back)}){Panel{Heading(m.item?.s("product_name").orEmpty());Small(if(partial)"Cuộn lẻ" else "Cuộn chẵn · ${m.source?.s("chieu_dai_1cuon")} m")};if(!partial){Field("Nhập số cuối",m.firstEnd,{m.firstEnd=it},!m.busy,number=true);Heading("Chọn chiều cuộn");Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(m.firstDirection==1,{m.firstDirection=1},{Text("Chiều thuận")},enabled=!m.busy);FilterChip(m.firstDirection==-1,{m.firstDirection=-1},{Text("Chiều nghịch")},enabled=!m.busy)}};Panel{DataLine("Số đầu",mk?.start?.toString()?:"—");DataLine("Số cuối",mk?.end?.toString()?:"—");DataLine("Chiều cuộn",mk?.let{if(it.direction==1)"Thuận" else "Nghịch"}?:"—");DataLine("Chiều dài còn lại",mk?.let{"${fmt(it.remaining)} m"}?:"—")};if(partial)Small("Thông tin từ database · Chỉ đọc")}}
@Composable private fun Cut(m:AppModel){val mk=m.markers;val after=mk?.after(m.cutLength);Frame(m,if(m.screen=="09")"CẮT LẺ – TIẾP TỤC" else "CẮT LẺ",footer={Primary("LƯU VÀ TIẾP",after!=null&&!m.busy&&m.pending==null,true,m::saveCut);Secondary(if(m.screen=="09")"KẾT THÚC CUỘN" else "HỦY",!m.busy,m::finishReel)}){if(m.screen=="09")Text("Đã lưu lần cắt ${m.lastCut} m",color=Green,fontWeight=FontWeight.SemiBold);Panel{Heading(m.item?.s("product_name").orEmpty());Small(m.context?.optJSONObject("plan")?.s("ma_ke_hoach").orEmpty());Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Column(Modifier.weight(1f)){Small("Chiều dài còn lại");Text(mk?.let{"${fmt(it.remaining)} m"}?:"—",fontSize=22.sp,fontWeight=FontWeight.Bold)};Column(Modifier.weight(1f)){Small("Số cuối hiện tại");Text(mk?.end?.toString()?:"—",fontSize=22.sp,fontWeight=FontWeight.Bold)}};Collapsible("Thông tin cuộn/lô lẻ"){DataLine("Số đầu hiện tại",mk?.start?.toString()?:"—");DataLine("LOT",m.source?.optJSONObject("partial")?.s("MaCuon")?:m.source?.s("raw_qr").orEmpty());DataLine("Chiều",if(mk?.direction==1)"Thuận" else "Nghịch")}};Panel{if(m.groups.size>1)Combo("Nhóm cần thực hiện",m.group,m.groups,{"Nhóm ${m.groups.indexOf(it)+1} · "+it.items("details").joinToString("; "){d->d.s("ChieuDaiCanCat")+" m"}},!m.busy,m::chooseGroup)else Heading("Nhóm cần thực hiện");val ds=m.group?.items("details").orEmpty();if(ds.isNotEmpty()){Small("${ds.count{it.optInt("done")!=0}}/${ds.size} đoạn");Small("Chọn chiều dài cần cắt");ds.chunked(3).forEach{row->Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){row.forEach{d->Box(Modifier.weight(1f)){val selected=m.detail?.optLong("id")==d.optLong("id");if(selected)Primary(d.s("ChieuDaiCanCat")+" m",!m.busy){m.chooseDetail(d)}else Secondary(d.s("ChieuDaiCanCat")+" m"+if(d.optInt("done")!=0)" ✓" else "",!m.busy&&m.eligible(d)){m.chooseDetail(d)}}};repeat(3-row.size){Spacer(Modifier.weight(1f))}}}}};Column(Modifier.fillMaxWidth().background(Pale,RoundedCornerShape(12.dp)).padding(14.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){Text("SỐ CUỐI SAU CẮT",color=Blue,fontWeight=FontWeight.SemiBold);Text(after?.toString()?:"—",fontSize=64.sp,color=Blue,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center);if(mk!=null&&after!=null){val remaining=mk.remaining-m.cutLength;Row(Modifier.fillMaxWidth().height(16.dp)){if(remaining>0)Box(Modifier.weight(remaining.toFloat()).fillMaxHeight().background(Blue));Box(Modifier.weight(m.cutLength.toFloat()).fillMaxHeight().background(Color(0xFFF59E0B)))};DataLine("Số đầu / Số cuối", "${mk.start} / ${mk.end}");DataLine("Cắt lần này","${m.cutLength} m");DataLine("Dự kiến còn lại","$remaining m")}}}}
@Composable private fun Recovery(m:AppModel){Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){Heading("Phục hồi giao dịch");Text("Chưa xác định kết quả lưu",fontWeight=FontWeight.Bold,color=Color(0xFFB56B00),fontSize=22.sp);Notice(m);m.pending?.let{j->Panel{val b=j.o("payload");Small("Giao dịch đang chờ");DataLine("Loại",j.s("kind"));if(j.s("kind")=="PLAN")DataLine("Mã kế hoạch",b.s("expected_code"))else if(j.s("kind")=="EXPORT"){DataLine("Kế hoạch",b.s("display_plan"));DataLine("Lịch sử",b.s("kind")+" #"+b.s("history_id"));DataLine("Chiều dài",b.s("display_length")+" m")}else{DataLine("QR",b.s("raw_qr"));DataLine("Mã giao dịch",b.s("operation_token"));if(j.s("kind")=="CUT")DataLine("Chiều dài cắt",b.s("expected_cut_length")+" m")}}};Text("Không thực hiện thêm giao dịch trước khi xác minh.",color=Red);if(m.busy)LinearProgressIndicator(Modifier.fillMaxWidth());Primary("TẢI LẠI DỮ LIỆU",!m.busy,action=m::recover);Secondary("Đăng xuất",!m.busy,m::logout)}}
@Composable private fun Excel(m:AppModel){val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)m.importExcel(uri)};Frame(m,"Lập kế hoạch",footer={Secondary("HỦY",!m.busy,m::back)}){Panel{Heading("File Excel (.xlsx)");Small("Một file gồm một đơn hàng; tiêu đề tại dòng 6 theo mẫu ERP.");Primary("CHỌN FILE EXCEL",!m.busy){picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","application/octet-stream"))};Small("Sau khi đọc file thành công, tự động mở thông tin kế hoạch.")}}}
@Composable private fun Planning(m:AppModel){Frame(m,"Lập kế hoạch",footer={Row(verticalAlignment=Alignment.CenterVertically){Heading("Tổng đang nhập");Spacer(Modifier.weight(1f));Text("${fmt(m.total)} m",fontSize=23.sp,fontWeight=FontWeight.Bold,color=Blue)};Primary("KIỂM TRA KẾ HOẠCH",!m.busy){m.checkPlan()};Secondary("QUAY LẠI",!m.busy,m::back)}){
    Collapsible("Thông tin đơn hàng"){DataLine("Khách hàng",m.imported?.s("recipient").orEmpty());DataLine("Mã đơn hàng",m.imported?.s("order").orEmpty())}
    Collapsible("Thông tin kế hoạch",true){Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Box(Modifier.weight(1.45f)){Combo("Người cắt *",m.workers.firstOrNull{it.optLong("user_id")==m.workerId},m.workers,{it.s("username")+it.s("name").let{n->if(n.isBlank())"" else " · $n"}},!m.busy){m.workerId=it.getLong("user_id")}};Field("Số thứ tự *",m.suffix,{m.suffix=it},!m.busy,number=true,modifier=Modifier.weight(1f))};Combo("Vật tư",m.materials.firstOrNull{it.optInt("row")==m.materialNumber},m.materials,{r->r.s("name")+" · "+r.s("code")+m.drafts[r.optInt("row")]?.let{if(it.total>0)" · ${fmt(it.total)} m" else ""}.orEmpty()},!m.busy){m.chooseMaterial(it.getInt("row"))};Collapsible("Ghi chú (không bắt buộc)"){Field("Ghi chú",m.note,{m.note=it},!m.busy)}}
    
    m.selectedMaterial?.let{d->key(d.number){MaterialCard(m,d)}}
    if(m.selectedMaterial==null)Small("Chọn vật tư để khai báo lấy/cắt dây.")
    if(m.existing.isNotEmpty() && !m.acknowledged)Panel{Heading("Đơn hàng đã có kế hoạch");Small("Đã có ${m.existing.size} kế hoạch. Xem chi tiết trước khi tiếp tục.");Secondary("Xem kế hoạch đã lập",!m.busy,m::loadExisting);m.existingDetails.forEach{p->Collapsible(p.s("MaKeHoach")){Small("Người cắt: ${p.s("worker_name")}");Small("Trạng thái: ${p.s("TrangThai")}");p.items("items").forEach{i->Heading(i.s("Ten"));i.items("full").forEach{f->Small("${f.s("ChieuDai1Cuon")} m: lấy ${f.s("SoLuongCuonCanLay")} cuộn")};i.items("groups").forEach{g->Small(g.s("MaCuon")+" · "+g.items("cuts").joinToString("; "){c->c.s("ChieuDaiCanCat")+" m"})}}}};Row(verticalAlignment=Alignment.CenterVertically){Checkbox(m.acknowledged,{m.acknowledged=it},enabled=!m.busy);Text("Tôi xác nhận tiếp tục lập kế hoạch")}}
    }
    if(m.confirmPlan)AlertDialog(onDismissRequest={m.confirmPlan=false},title={Heading("Kiểm tra kế hoạch")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)){m.drafts.values.filter{it.total>0}.forEach{DataLine(it.row.s("name"),"${fmt(it.total)} m")};DataLine("Tổng đang nhập","${fmt(m.total)} m")}},confirmButton={TextButton(onClick=m::savePlan,enabled=!m.busy){Text("Xác nhận lưu")}},dismissButton={TextButton(onClick={m.confirmPlan=false}){Text("Hủy")}})
}
/** Quy cách có Lot mâu thuẫn chuyển lẻ: máy chủ không công bố số tồn, khả dụng 0. Câu cảnh báo lấy nguyên văn máy chủ. */
@Composable private fun CanhBaoMauThuan(stock:JSONObject){
    val canhBao=stock.optJSONArray("warnings")?.let{a->(0 until a.length()).map{a.optString(it)}}.orEmpty().filter{it.isNotBlank()}
    Column(Modifier.fillMaxWidth().background(Color(0xFFFFF4E5),RoundedCornerShape(8.dp)).border(1.dp,Color(0xFFF5C27A),RoundedCornerShape(8.dp)).padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text("Không công bố số tồn quy cách này",fontWeight=FontWeight.Bold,fontSize=14.sp,color=Brown)
        canhBao.forEach{Text(it,fontSize=13.sp,color=Brown)}
        Text("Khả dụng tạm tính 0. Báo kho kiểm tra lại trước khi lập kế hoạch quy cách này.",fontSize=13.sp,color=Brown)
    }
}
@Composable private fun MaterialCard(m:AppModel,d:MaterialDraft){Panel{Row{Text(d.row.s("name"),fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Text("${fmt(d.total)} m",fontWeight=FontWeight.Bold,color=Blue)};Collapsible("Chi tiết nhu cầu và tồn kho"){DataLine("Nhu cầu Excel",d.row.s("quantity")+" m");d.full.forEach{f->DataLine("Quy cách", "${f.length} m");if(f.stock.optBoolean("has_conflict"))Row(Modifier.fillMaxWidth()){Small("Tồn thực tế");Spacer(Modifier.weight(1f));Text("Không công bố",fontWeight=FontWeight.Medium,color=Orange)} else DataLine("Tồn thực tế",f.stock.s("actual")+" cuộn");DataLine("Đặt trước",f.stock.s("reserved")+" cuộn");DataLine("Nháp dòng khác",m.fullOther(d,f).toString());DataLine("Tồn khả dụng",m.fullAvailable(d,f).toString())};d.partial.firstOrNull{it.id==d.chosenPartial}?.let{p->DataLine("LOT",p.stock.s("lot"));DataLine("Tồn thực tế",p.stock.s("actual")+" m");DataLine("Đặt trước",p.stock.s("reserved")+" m");DataLine("Số đầu / cuối",p.stock.s("start")+" / "+p.stock.s("end"));DataLine("Nháp dòng khác",m.partialOther(d,p).toString());DataLine("Tồn khả dụng",m.partialAvailable(d,p).toString()+" m")}}
    if(d.full.isEmpty())Small("Không có cuộn chẵn khả dụng.")
    d.full.forEach{f->key(f.length){HorizontalDivider();Heading("Cuộn chẵn · ${fmt(f.length)} m");if(f.stock.optBoolean("has_conflict"))CanhBaoMauThuan(f.stock);Field("Số cuộn lấy nguyên · tối đa ${m.fullAvailable(d,f)}",f.whole,{f.whole=it},!m.busy,number=true,placeholder="0");f.groups.forEachIndexed{idx,g->Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(5.dp)){Field("Chiều dài cắt lẻ · nhóm ${idx+1}",g,{f.groups[idx]=it},!m.busy,placeholder="100;200",modifier=Modifier.weight(1f));TextButton(onClick={f.groups.removeAt(idx)},enabled=!m.busy){Text("×")}}};Secondary("+ Thêm nhóm cắt lẻ",!m.busy&&f.groups.size<2000){f.groups.add("")};if(!f.valid||f.count>m.fullAvailable(d,f))Text("Số cuộn hoặc chiều dài nhóm không hợp lệ.",color=Red,fontSize=13.sp)}}
    HorizontalDivider();Heading("Cuộn lẻ");Combo("Chọn cuộn lẻ",d.partial.firstOrNull{it.id==d.chosenPartial},d.partial,{p->p.stock.s("lot")+" · ${m.partialAvailable(d,p)} m"+(if(p.meters>0)" · Đã nhập ${p.meters} m" else "")},!m.busy){d.chosenPartial=it.id};d.partial.firstOrNull{it.id==d.chosenPartial}?.let{p->Field("Chiều dài cắt · khả dụng ${m.partialAvailable(d,p)} m",p.cuts,{p.cuts=it},!m.busy,placeholder="100;200");if(Rules.cuts(p.cuts)==null||p.meters>m.partialAvailable(d,p))Text("Chiều dài cắt không hợp lệ hoặc vượt tồn.",color=Red,fontSize=13.sp)};if(d.partial.isEmpty())Small("Không có cuộn lẻ.")
}}

@Composable private fun PlanPicker(m:AppModel){
    var open by remember{mutableStateOf(false)}
    Small("Tìm kiếm kế hoạch")
    Box(Modifier.fillMaxWidth()){
        OutlinedButton(onClick={open=true},enabled=!m.busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(8.dp)){
            Text(if(m.scopeChosen&&m.planId==null)"Toàn bộ kế hoạch" else m.plans.firstOrNull{it.optLong("id")==m.planId}?.s("ma_ke_hoach")?:"Chọn kế hoạch",modifier=Modifier.weight(1f));Text("⌄")
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max=360.dp)){
            Column(Modifier.padding(8.dp).widthIn(min=220.dp)){Field("Tìm kiếm",m.search,{m.search=it},!m.busy);Secondary("Tìm",!m.busy,m::searchPlans)}
            m.plans.forEach{p->DropdownMenuItem(text={Text(p.s("ma_ke_hoach"))},onClick={open=false;m.choosePlan(p.getLong("id"))})}
        }
    }
}
@Composable private fun WorkCard(r:JSONObject,content:@Composable ColumnScope.()->Unit){
    var open by remember{mutableStateOf(false)}
    Panel{
        Column(Modifier.fillMaxWidth().clickable{open=!open},verticalArrangement=Arrangement.spacedBy(5.dp)){
            Heading(r.s("ten_san_pham"));Row{Small(r.s("lot").ifBlank{r.s("ma_ke_hoach")});Spacer(Modifier.weight(1f));Text(r.s("chieu_dai_lay")+" m",fontWeight=FontWeight.Bold)}
            Row{Small(r.s("tinh_trang"));Spacer(Modifier.weight(1f));Text(if(open)"⌃" else "⌄",color=Muted)}
        };if(open){HorizontalDivider();content()}
    }
}


@Composable private fun ExportMain(m:AppModel){
    val state=m.b4
    val p=state.plan
    var camera by remember { mutableStateOf(false) }
    val context=LocalContext.current
    val focus=LocalFocusManager.current
    val generation=m.b4Generation
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ granted->camera=granted && m.b4ScanAllowed }
    LaunchedEffect(generation,m.b4ScanAllowed){if(!m.b4ScanAllowed)camera=false}
    DisposableEffect(Unit){onDispose{m.b4SearchFocused=false}}
    Frame(m,"Xác nhận xuất kho",footer={
        Primary(if(camera)"DỪNG CAMERA" else "QUÉT QR",m.b4ScanAllowed||(!m.busy&&m.b4SearchFocused&&state.canScan)){
            focus.clearFocus();m.b4SearchFocused=false
            if(camera)camera=false else if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)camera=true else permission.launch(Manifest.permission.CAMERA)
        }
        if(p!=null&&!state.summaryFresh)Secondary("Tải lại tiến độ",!m.busy,m::refreshB4Plan)
    }){
        Panel{
            Small("Tìm kế hoạch")
            OutlinedTextField(m.b4Search,{m.b4Search=it},enabled=!m.busy,singleLine=true,placeholder={Text("Nhập mã kế hoạch...")},modifier=Modifier.fillMaxWidth().onFocusChanged{m.b4SearchFocused=it.isFocused;if(it.isFocused)camera=false})
            Secondary("Tìm",!m.busy){focus.clearFocus();m.b4SearchFocused=false;m.searchB4Plans()}
            Combo("Kế hoạch xuất",p,m.b4Plans,{it.code},!m.busy){focus.clearFocus();m.b4SearchFocused=false;camera=false;m.chooseB4Plan(it.id)}
            if(p!=null){Small("Khách hàng");Heading(p.customer)}
        }
        if(p!=null)Panel{
            Heading("Tiến độ xuất kho")
            val moi=state.summaryFresh
            if(!moi)Small("Tiến độ chưa được cập nhật.")
            val mauSo=if(p.planned>0)"/${p.planned}" else ""
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
                listOf(Triple("Đã thực hiện","${p.executed}$mauSo",Blue),Triple("Đã xuất","${p.exported}$mauSo",Green),Triple("Chờ xuất",p.pending.toString(),Blue)).forEach{(nhan,so,mau)->
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text(if(moi)so else "—",fontSize=25.sp,fontWeight=FontWeight.Bold,color=mau);Text(nhan,fontSize=12.sp,color=Muted,textAlign=TextAlign.Center)}
                }
            }
            if(moi&&p.planned>0){LinearProgressIndicator(progress={p.exported.toFloat()/p.planned},modifier=Modifier.fillMaxWidth(),color=Green);Small("Kế hoạch ${p.planned} kiện · số sau dấu / là số kiện kế hoạch")}
            else if(moi&&p.executed>0)LinearProgressIndicator(progress={p.exported.toFloat()/p.executed},modifier=Modifier.fillMaxWidth(),color=Green)
            // Kiện thiếu sau kiểm kê (spec 7.4): chỉ hiện khi có, tiến độ đã cập nhật.
            val coThieu=moi&&p.missing>0
            if(coThieu)Text(buildAnnotatedString{withStyle(SpanStyle(fontWeight=FontWeight.Bold)){append("Thiếu sau kiểm kê: ${p.missing} kiện.")};append(" Đã thực hiện, chưa xuất, kiểm kê đã duyệt ghi 0. Không tính vào Chờ xuất.")},
                fontSize=13.sp,color=Brown,modifier=Modifier.fillMaxWidth().background(Color(0xFFFFF4E5),RoundedCornerShape(8.dp)).border(1.dp,Color(0xFFF5C27A),RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=8.dp))
            if(p.products.isNotEmpty()){
                var moSanPham by remember{mutableStateOf(true)}
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min=40.dp).clickable{moSanPham=!moSanPham},verticalAlignment=Alignment.CenterVertically){Text("Theo sản phẩm (${p.products.size})",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f));Text(if(moSanPham)"⌃" else "⌄",color=Muted,fontSize=22.sp)}
                if(moSanPham)p.products.forEach{sp->
                    Column(Modifier.fillMaxWidth().border(1.dp,Line,RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Text(sp.name,fontWeight=FontWeight.SemiBold,fontSize=14.sp);Small(sp.code)
                        Row(Modifier.fillMaxWidth()){Spacer(Modifier.width(90.dp));Text("Đã làm",fontSize=13.sp,color=Muted,textAlign=TextAlign.End,modifier=Modifier.weight(1f));Text("Đã xuất",fontSize=13.sp,color=Muted,textAlign=TextAlign.End,modifier=Modifier.weight(1f));if(coThieu)Text("Thiếu",fontSize=13.sp,color=Muted,textAlign=TextAlign.End,modifier=Modifier.weight(1f))}
                        sp.dong().forEach{(loai,v)->Row(Modifier.fillMaxWidth()){Text(loai,fontSize=13.sp,modifier=Modifier.width(90.dp));Text(if(moi)"${v.executed}/${v.planned}" else "—",fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Blue,textAlign=TextAlign.End,modifier=Modifier.weight(1f));Text(if(moi)"${v.exported}/${v.planned}" else "—",fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Green,textAlign=TextAlign.End,modifier=Modifier.weight(1f));if(coThieu)Text(v.missing.toString(),fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Orange,textAlign=TextAlign.End,modifier=Modifier.weight(1f))}}
                    }
                }
            }
        }
        if(camera&&m.b4ScanAllowed)key(generation){NativeCamera(Modifier.fillMaxWidth().height(300.dp),onScan={raw->if(camera && generation==m.b4Generation && m.b4ScanAllowed){camera=false;m.resolveB4(raw,generation)}})}
        else Panel{Column(Modifier.fillMaxWidth().heightIn(min=150.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text("▣",fontSize=70.sp,color=Blue);Heading(if(m.b4ScanAllowed)"Sẵn sàng quét QR" else if(p==null)"Chọn kế hoạch trước khi quét" else "Chờ kiểm tra dữ liệu");Small("Sử dụng đầu đọc POS hoặc nút QUÉT QR để dùng camera.")}}
    }
}

@Composable private fun ExportReview(m:AppModel){
    val s=m.b4
    val i=s.item?:return
    val lech=i.lengthMismatch
    val chenh=kotlin.math.abs(i.chenhLechM)
    var hoiLech by remember{mutableStateOf(false)}
    Frame(m,"Xác nhận xuất kho",footer={
        if(lech)Button(onClick={hoiLech=true},enabled=m.b4ConfirmAllowed,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(8.dp),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text("XUẤT THEO CHIỀU DÀI THỰC TẾ",fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)}
        else Primary("XÁC NHẬN XUẤT KHO",m.b4ConfirmAllowed,true){m.confirmB4()}
        Secondary("Hủy và quét lại",!m.busy&&m.pending==null,m::cancelB4Review)
    }){
        Panel{Small("Kế hoạch xuất");Heading(i.planCode);Small(i.customer)}
        if(lech)Text("Lệch kế hoạch – Cần xác nhận",color=Orange,fontWeight=FontWeight.SemiBold)
        else Text("Hợp lệ – Chờ xuất",color=Green,fontWeight=FontWeight.SemiBold)
        Panel{
            Heading(if(i.kind=="chan")"XUẤT CHẴN" else "XUẤT LẺ");HorizontalDivider();Small("Mã vật tư");Heading(i.productCode);Text(i.productName)
            Column(Modifier.fillMaxWidth().padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally){Small("Chiều dài xuất (thực tế)");Text("${fmt(i.lengthM)} m",fontSize=36.sp,fontWeight=FontWeight.Bold,color=Blue)}
            if(lech)Row(Modifier.fillMaxWidth().background(Color(0xFFFFF4E5),RoundedCornerShape(8.dp)).border(1.dp,Color(0xFFF5C27A),RoundedCornerShape(8.dp)).padding(10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text("Kế hoạch",fontSize=13.sp,color=Brown);Text("${fmt(i.plannedLengthM)} m",fontSize=18.sp,fontWeight=FontWeight.Bold,color=Brown)}
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text("Chênh lệch",fontSize=13.sp,color=Brown);Text((if(i.chenhLechM>0)"+" else "−")+"${fmt(chenh)} m",fontSize=18.sp,fontWeight=FontWeight.Bold,color=Brown)}
            }
            if(i.startMarker!=null&&i.endMarker!=null)Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){Column(Modifier.weight(1f).background(Bg).padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){Small("Số đầu");Heading(i.startMarker.toString())};Column(Modifier.weight(1f).background(Bg).padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){Small("Số cuối");Heading(i.endMarker.toString())}}
        }
        Collapsible("Chi tiết"){
            DataLine("Nguồn dây",i.sourceCode);DataLine("Người thực hiện",i.performedBy);Small(i.performedAt)
        }
        Small("Tạm khóa quét kiện tiếp theo.")
    }
    // Hộp hỏi là cửa sổ riêng, không qua dispatchKeyEvent: chặn mọi phím cứng (trừ Back) để đầu đọc POS/bàn phím không tự chọn "Có".
    if(hoiLech)AlertDialog(onDismissRequest={hoiLech=false},modifier=Modifier.onPreviewKeyEvent{it.key!=Key.Back},title={Heading("Chiều dài khác kế hoạch")},
        text={Text("Kế hoạch ${fmt(i.plannedLengthM)} m, thực tế ${fmt(i.lengthM)} m (${if(i.chenhLechM<0)"thiếu" else "dư"} ${fmt(chenh)} m). Vẫn xuất kho theo ${fmt(i.lengthM)} m?")},
        confirmButton={TextButton(onClick={hoiLech=false;m.confirmB4(true)},enabled=m.b4ConfirmAllowed){Text("Có, xuất kho",color=Orange,fontWeight=FontWeight.SemiBold)}},
        dismissButton={TextButton(onClick={hoiLech=false}){Text("Không",fontWeight=FontWeight.SemiBold)}})
}
