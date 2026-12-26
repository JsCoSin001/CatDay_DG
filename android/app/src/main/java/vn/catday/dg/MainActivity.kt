package vn.catday.dg

import android.Manifest
import android.app.DatePickerDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class MainActivity: ComponentActivity() {
    private val model:AppModel by viewModels()
    private val scanner=StringBuilder()
    private var lastKeyTime=0L
    private val b4Scanner=B4ScannerFrame()
    private var b4LastGeneration=-1L
    private val kkScanner=B4ScannerFrame()
    private var kkLastGeneration=-1L
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme=lightColorScheme(primary=Blue,secondary=Green,background=Bg,surface=Color.White,onSurface=Ink,error=Red,secondaryContainer=Color(0xFFD3E4FF),onSecondaryContainer=Blue,surfaceContainer=Color.White,surfaceContainerHigh=Color.White), shapes=Shapes(small=RoundedCornerShape(8.dp),medium=RoundedCornerShape(12.dp),large=RoundedCornerShape(16.dp))) { CatDay(model) } }
        if(savedInstanceState==null)xemTuThongBao(intent)
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);xemTuThongBao(intent)}
    private fun xemTuThongBao(i:Intent?){val id=i?.getLongExtra(EXTRA_KE_HOACH,0)?:0;if(id>0)model.xemKeHoach(id)}
    override fun onResume(){
        super.onResume()
        PhienLamViec.appDangMo=true;PhienLamViec.batDau(this)
        val nm=getSystemService(NotificationManager::class.java)
        model.mayTatThongBao=!nm.areNotificationsEnabled() || nm.getNotificationChannel(DichVuKeHoach.KENH_MOI)?.importance==NotificationManager.IMPORTANCE_NONE
    }
    override fun onPause(){PhienLamViec.appDangMo=false;super.onPause()}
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
        // Kiểm kê: chỉ màn quét KK-03 nhận mã từ đầu đọc (đang gõ ô nội dung QR thì phím đi vào ô); các màn nhập để phím đi vào ô đang gõ, không quét chồng.
        if(model.screen=="KK-03"){
            scanner.clear()
            if(kkLastGeneration!=model.kkGeneration){kkScanner.invalidate();kkLastGeneration=model.kkGeneration}
            val enter=event.keyCode==KeyEvent.KEYCODE_ENTER || event.keyCode==KeyEvent.KEYCODE_NUMPAD_ENTER
            val c=event.unicodeChar
            if(enter || c>=32 && c!=127 || event.isPrintingKey){
                if(event.action==KeyEvent.ACTION_DOWN){val raw=kkScanner.key(c,enter,event.eventTime,model.kkQuetDuoc);if(raw!=null)model.quetKK(raw)}
                return if(model.dangGoQr && !model.busy)super.dispatchKeyEvent(event) else true
            }
            return super.dispatchKeyEvent(event)
        }
        kkScanner.reset();kkLastGeneration=-1L
        if(model.screen!="04" || model.busy || model.dangGoQr){scanner.clear();return super.dispatchKeyEvent(event)}
        if(event.action==KeyEvent.ACTION_DOWN){
            if(event.eventTime-lastKeyTime>1500)scanner.clear()
            lastKeyTime=event.eventTime
            if(event.keyCode==KeyEvent.KEYCODE_ENTER || event.keyCode==KeyEvent.KEYCODE_NUMPAD_ENTER){val raw=scanner.toString();scanner.clear();if(raw.isNotBlank()){model.moCameraQuet=false;model.resolve(raw)};return true}
            val c=event.unicodeChar
            if(c>=32 && c!=127){if(scanner.length<2000)scanner.append(c.toChar()) else scanner.clear();return true}
        }
        return super.dispatchKeyEvent(event)
    }
}
private val Blue=Color(0xFF0D6EFD);private val Green=Color(0xFF198754);private val Bg=Color(0xFFF4F8FC);private val Ink=Color(0xFF17334F);private val Muted=Color(0xFF526B85);private val Red=Color(0xFFB42318);private val Line=Color(0xFFD6E1ED);private val Pale=Color(0xFFEAF3FF);private val Orange=Color(0xFFB45309);private val Brown=Color(0xFF7A4A0B)
/** Nền của ô nhập hoặc nút chọn thuộc bước đang cần làm. */
private val Vang=Color(0xFFFFF3BF)
/** Khoảng cách chung giữa các ô, nút và trường nhập ở mọi màn. */
private val Cach=8.dp
private fun fmt(n:Long)=NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(n)
@Composable private fun Small(t:String){Text(t,fontSize=13.sp,color=Muted)}
@Composable private fun Heading(t:String){Text(t,fontSize=17.sp,fontWeight=FontWeight.SemiBold,color=Ink)}
@Composable private fun Panel(nen:Color=Color.White,vien:Color=Line,content:@Composable ColumnScope.()->Unit){Column(Modifier.fillMaxWidth().background(nen,RoundedCornerShape(12.dp)).border(1.dp,vien,RoundedCornerShape(12.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)}
/** true khi thẻ đang bao quanh là bước cần làm: ô nhập và nút chọn bên trong tự tô vàng, thẻ vẫn trắng. */
private val CanNhap=compositionLocalOf{false}
/** Thẻ của một bước. dang = bước này đang chờ người dùng nhập hoặc chọn. */
@Composable private fun TheBuoc(dang:Boolean,content:@Composable ColumnScope.()->Unit)=CompositionLocalProvider(CanNhap provides dang){Panel(content=content)}
/** Biểu tượng mở/thu gọn dùng chung cả app: đổi kiểu thì chỉ sửa ở đây. */
@Composable private fun MuiTen(mo:Boolean){
    Box(Modifier.size(32.dp).background(Pale,CircleShape).semantics{contentDescription=if(mo)"Thu gọn" else "Mở"},contentAlignment=Alignment.Center){
        Canvas(Modifier.size(width=13.dp,height=7.dp)){
            val dinh=Offset(size.width/2,if(mo)0f else size.height);val y=if(mo)size.height else 0f
            listOf(0f,size.width).forEach{drawLine(Blue,Offset(it,y),dinh,2.4.dp.toPx(),StrokeCap.Round)}
        }
    }
}
@Composable private fun Collapsible(title:String,initial:Boolean=false,dang:Boolean=false,content:@Composable ColumnScope.()->Unit){var opened by remember{mutableStateOf(initial)};TheBuoc(dang){Row(Modifier.fillMaxWidth().heightIn(min=40.dp).clickable{opened=!opened},verticalAlignment=Alignment.CenterVertically){Text(title,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f));MuiTen(opened)};if(opened)content()}}
@Composable private fun Primary(text:String,enabled:Boolean=true,green:Boolean=false,action:()->Unit){Button(onClick=action,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=RoundedCornerShape(8.dp),colors=ButtonDefaults.buttonColors(containerColor=if(green)Green else Blue)){Text(text,fontWeight=FontWeight.SemiBold,textAlign=TextAlign.Center)}}
@Composable private fun Secondary(text:String,enabled:Boolean=true,action:()->Unit){NutVien(text,enabled,false,action)}
/** Nút viền; dang = nút này là lựa chọn đang chờ người dùng, tô vàng. */
@Composable private fun NutVien(text:String,enabled:Boolean,dang:Boolean,action:()->Unit){OutlinedButton(onClick=action,enabled=enabled,colors=ButtonDefaults.outlinedButtonColors(containerColor=if(dang)Vang else Color.Transparent),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(8.dp)){Text(text,textAlign=TextAlign.Center)}}
/** Ô nhập nền trắng để nổi trên thẻ vàng. */
@Composable private fun mauO(dang:Boolean=CanNhap.current)=(if(dang)Vang else Color.White).let{OutlinedTextFieldDefaults.colors(focusedContainerColor=it,unfocusedContainerColor=it,disabledContainerColor=it)}
@Composable private fun mauChip()=FilterChipDefaults.filterChipColors(containerColor=if(CanNhap.current)Vang else Color.Transparent)
@Composable private fun Field(label:String,value:String,onChange:(String)->Unit,enabled:Boolean=true,number:Boolean=false,password:Boolean=false,placeholder:String="",modifier:Modifier=Modifier.fillMaxWidth(),conTro:FocusRequester?=null,dang:Boolean=CanNhap.current){
    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){Small(label);OutlinedTextField(value,onChange,modifier=Modifier.fillMaxWidth().then(if(conTro!=null)Modifier.focusRequester(conTro) else Modifier),enabled=enabled,colors=mauO(dang),singleLine=true,placeholder={if(placeholder.isNotBlank())Text(placeholder)},visualTransformation=if(password)PasswordVisualTransformation() else VisualTransformation.None,keyboardOptions=KeyboardOptions(keyboardType=if(password)KeyboardType.Password else if(number)KeyboardType.Number else KeyboardType.Text),shape=RoundedCornerShape(8.dp))}
}
@Composable private fun <T> Combo(label:String,selected:T?,options:List<T>,text:(T)->String,enabled:Boolean=true,dang:Boolean=CanNhap.current,onSelect:(T)->Unit){
    var opened by remember{mutableStateOf(false)}
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){if(label.isNotBlank())Small(label);Box(Modifier.fillMaxWidth()){OutlinedButton(onClick={opened=true},enabled=enabled && options.isNotEmpty(),modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp),colors=(if(dang)Vang else Color.White).let{ButtonDefaults.outlinedButtonColors(containerColor=it,disabledContainerColor=it)},shape=RoundedCornerShape(8.dp)){Text(selected?.let(text)?:"— Chọn —",modifier=Modifier.weight(1f),textAlign=TextAlign.Start);MuiTen(opened)};DropdownMenu(expanded=opened,onDismissRequest={opened=false},modifier=Modifier.heightIn(max=340.dp)){options.forEach{option->DropdownMenuItem(text={Text(text(option))},onClick={opened=false;onSelect(option)})}}}}
}
@Composable private fun DataLine(k:String,v:String,co:TextUnit=TextUnit.Unspecified){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(Cach)){Small(k);Spacer(Modifier.weight(1f));Text(v,fontSize=co,fontWeight=FontWeight.Medium,textAlign=TextAlign.End)}}
/** Mép dưới của header đang hiện (px), để thông báo nổi luôn nằm dưới header kể cả khi máy đặt cỡ chữ lớn. */
private val DayHeader=compositionLocalOf<MutableIntState>{error("Chưa có DayHeader")}
@Composable private fun Header(title:String,m:AppModel,back:Boolean=true){val day=DayHeader.current;Row(Modifier.fillMaxWidth().onGloballyPositioned{day.intValue=it.boundsInRoot().bottom.toInt()}.background(Blue,RoundedCornerShape(8.dp)).padding(8.dp),verticalAlignment=Alignment.CenterVertically){if(back)TextButton(onClick=m::back,enabled=!m.busy){Text("‹",color=Color.White,fontSize=25.sp)};Text(title,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=19.sp,modifier=Modifier.weight(1f).padding(start=if(back)0.dp else 8.dp));MenuTaiKhoan(m)}}
/** Dấu ba chấm trên header mọi màn: tên người dùng, đổi mật khẩu, đăng xuất. Menu và hộp hỏi chặn phím cứng (trừ Back) để đầu đọc POS không tự chọn. */
@Composable private fun MenuTaiKhoan(m:AppModel){
    var mo by remember{mutableStateOf(false)};var hoiThoat by remember{mutableStateOf(false)}
    val ten=m.user?.s("name").orEmpty();val taiKhoan=m.user?.s("username").orEmpty()
    Box{
        IconButton(onClick={mo=true},enabled=!m.busy,modifier=Modifier.semantics{contentDescription="Tài khoản"}){Text("⋮",color=Color.White,fontSize=26.sp,fontWeight=FontWeight.Bold)}
        DropdownMenu(expanded=mo,onDismissRequest={mo=false},modifier=Modifier.widthIn(min=200.dp).onPreviewKeyEvent{it.key!=Key.Back}){
            Column(Modifier.padding(horizontal=12.dp,vertical=8.dp)){Heading(ten.ifBlank{taiKhoan});if(ten.isNotBlank() && ten!=taiKhoan)Small(taiKhoan)}
            HorizontalDivider()
            DropdownMenuItem(text={Text("Đổi mật khẩu")},onClick={mo=false;m.passwordOpen=true},enabled=!m.busy && m.doiMatKhauDuoc)
            DropdownMenuItem(text={Text("Đăng xuất",color=Red)},onClick={mo=false;if(m.dangLamDo)hoiThoat=true else m.logout()},enabled=!m.busy)
        }
    }
    if(hoiThoat)AlertDialog(onDismissRequest={hoiThoat=false},modifier=Modifier.onPreviewKeyEvent{it.key!=Key.Back},title={Heading("Đăng xuất?")},text={Text("Phần đang làm ở màn này chưa lưu sẽ mất.")},
        confirmButton={TextButton(onClick={hoiThoat=false;m.logout()},enabled=!m.busy){Text("Đăng xuất",color=Red,fontWeight=FontWeight.SemiBold)}},dismissButton={TextButton(onClick={hoiThoat=false}){Text("Ở lại",fontWeight=FontWeight.SemiBold)}})
}
@Composable private fun Notice(m:AppModel){if(m.message.isNotBlank())Text(m.message,color=if(m.messageGood)Green else Red,fontSize=14.sp,modifier=Modifier.fillMaxWidth().background(if(m.messageGood)Color(0xFFE5F4EB) else Color(0xFFFFF0ED),RoundedCornerShape(8.dp)).padding(10.dp))}
@Composable private fun Frame(m:AppModel,title:String,back:Boolean=true,footer:(@Composable ColumnScope.()->Unit)?=null,dau:@Composable ()->Unit={},body:@Composable ColumnScope.()->Unit){Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(10.dp),verticalArrangement=Arrangement.spacedBy(Cach)){Header(title,m,back);if(m.busy)LinearProgressIndicator(Modifier.fillMaxWidth());dau();Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(Cach)){Notice(m);body()};footer?.invoke(this)}}
@Composable private fun CatDay(m:AppModel){
    BackHandler(m.screen!="01" || m.passwordOpen){if(m.passwordOpen&&!m.busy)m.passwordOpen=false else m.back()}
    LaunchedEffect(m.screen){if(m.screen=="02")m.vaoManChinh()}
    XinQuyen(m)
    val dayHeader=remember{mutableIntStateOf(0)}
    CompositionLocalProvider(DayHeader provides dayHeader){Surface(Modifier.fillMaxSize(),color=Bg){Box(Modifier.fillMaxSize()){key(m.screen){when(m.screen){"01"->Login(m);"02"->Home(m);"03"->Worklist(m);"04"->Scan(m);"05"->ScanResult(m);"06"->Whole(m);"07A","07B"->Markers(m);"08","09"->Cut(m);"11"->Recovery(m);"12A"->Excel(m);"12B"->Planning(m);"B4-01"->ExportMain(m);"B4-02"->ExportReview(m);"KK-03"->KiemKeQuet(m);"KK-05","KK-06"->KiemKeMoc(m);"KK-10"->KiemKeSoLuong(m);"KK-12"->KiemKeKhongThay(m);"KK-08"->KiemKeDanhSach(m);"KK-09"->KiemKeChiTiet(m);else->Text("Màn hình không khả dụng")}};if(m.passwordOpen)PasswordDialog(m);HopTemCuon(m);if(!m.passwordOpen)KhungThongBao(m)}}}
}
/** Sau đăng nhập: xin quyền thông báo (Android 13+), rồi xin chạy nền không hạn chế pin — thiếu quyền pin thì tắt màn hình là mất nhịp 3 phút. */
@Composable private fun XinQuyen(m:AppModel){
    val c=LocalContext.current
    val pin=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){}
    fun xinPin(){if(!c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName))try{pin.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:${c.packageName}")))}catch(_:ActivityNotFoundException){}}
    val thongBao=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){xinPin()}
    LaunchedEffect(m.user!=null){if(m.user!=null){if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(c,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)thongBao.launch(Manifest.permission.POST_NOTIFICATIONS) else xinPin()}}
}
@Composable private fun TheMayTatThongBao(c:Context=LocalContext.current){
    Column(Modifier.fillMaxWidth().background(Color(0xFFFFF4E5),RoundedCornerShape(12.dp)).border(1.dp,Color(0xFFF5C07A),RoundedCornerShape(12.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text("Máy đang tắt thông báo",fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=Color(0xFF8A4B00));Text("Bạn sẽ không nghe báo khi có kế hoạch mới.",fontSize=13.sp,color=Color(0xFF6B3B00))
        Button(onClick={c.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,c.packageName))},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(8.dp),colors=ButtonDefaults.buttonColors(containerColor=Orange)){Text("BẬT THÔNG BÁO",fontWeight=FontWeight.SemiBold)}
    }
}
/** Các thông báo nổi đang hiện, xếp dưới header; màn đăng nhập không có header thì nằm sát mép trên. */
@Composable private fun BoxScope.KhungThongBao(m:AppModel){
    val ds=m.thongBao
    if(ds.isEmpty())return
    val tren=(if(m.screen=="01")WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() else DayHeader.current.intValue.let{if(it==0)96.dp else with(LocalDensity.current){it.toDp()}})+Cach
    Column(Modifier.align(Alignment.TopCenter).padding(start=16.dp,end=16.dp,top=tren).fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(Cach)){ds.forEachIndexed{i,t->key(t.ma){HienThongBaoNoi(t,m,tren,i)}}}
}
/**
 * Một thông báo nổi: trượt từ trên xuống, nảy nhẹ một nhịp rồi đứng yên cho vạch trắng chạy hết (thành công 2,5 giây, còn lại 4 giây) và trượt ngược ra; chạm để tắt sớm.
 */
@Composable private fun HienThongBaoNoi(t:ThongBaoNoi,m:AppModel,tren:Dp=0.dp,thuTu:Int=0){
    // y: -1 = khuất hẳn trên mép màn hình, 0 = đúng chỗ, 1 = quá đà 9 dp. con: phần thời gian còn lại.
    val y=remember{Animatable(-1f)};val mo=remember{Animatable(1f)};val con=remember{Animatable(1f)};var tat by remember{mutableStateOf(false)}
    LaunchedEffect(tat){
        if(!tat){
            y.animateTo(0f,keyframes{durationMillis=420;-1f at 0 using LinearOutSlowInEasing;1f at 260 using FastOutSlowInEasing;-0.02f at 350 using FastOutSlowInEasing})
            con.animateTo(0f,tween(if(t.muc==MucBao.OK)2500 else 4000,easing=LinearEasing));tat=true
        }else{
            launch{mo.animateTo(0f,tween(200))}
            y.animateTo(-1f,tween(200,easing=FastOutLinearInEasing))
            m.tatThongBao(t)
        }
    }
    Row(Modifier.fillMaxWidth().graphicsLayer{alpha=mo.value;translationY=if(y.value>0f)y.value*9.dp.toPx() else y.value*(tren.toPx()+(size.height+Cach.toPx())*(thuTu+1))}.shadow(8.dp,RoundedCornerShape(10.dp)).background(when(t.muc){MucBao.OK->Color(0xFF146C43);MucBao.CANH->Orange;MucBao.LOI->Red;MucBao.TIN->Color(0xFF0A58CA)}).clickable{tat=true}
        .drawWithContent{drawContent();4.dp.toPx().let{drawRect(Color.White.copy(alpha=.75f),Offset(0f,size.height-it),Size(size.width*con.value,it))}}.padding(horizontal=14.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Box(Modifier.size(26.dp).border(2.dp,Color.White,CircleShape),contentAlignment=Alignment.Center){Text(if(t.muc==MucBao.OK)"✓" else "!",color=Color.White,fontWeight=FontWeight.Bold,fontSize=15.sp)}
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){Text(t.tieuDe,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=15.sp);if(t.noiDung.isNotBlank())Text(t.noiDung,color=Color.White,fontSize=13.sp)}
    }
}
/** Hỏi in tem cuộn còn lại. Bắt buộc trả lời bằng nút; chặn phím cứng để đầu đọc POS không tự chọn. */
@Composable private fun HopTemCuon(m:AppModel){
    val h=m.hoiTemHien?:return
    AlertDialog(onDismissRequest={},modifier=Modifier.onPreviewKeyEvent{true},title={Heading("In tem cuộn còn lại")},
        text={Text((if(h.chiOk)"Đã cắt hết theo kế hoạch. " else "")+"${h.tem.ten}."+if(h.chiOk)"" else " In tem cuộn còn lại không?",fontSize=16.sp)},
        confirmButton={if(h.chiOk)Primary("OK, IN TEM"){m.traLoiTemCuon(true)} else Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Box(Modifier.weight(1f)){Secondary("KHÔNG"){m.traLoiTemCuon(false)}};Box(Modifier.weight(1f)){Primary("CÓ"){m.traLoiTemCuon(true)}}}})
}
@Composable private fun Login(m:AppModel){var name by remember{mutableStateOf(m.tenDaNho)};val oTen=remember{FocusRequester()};val oMatKhau=remember{FocusRequester()};LaunchedEffect(Unit){(if(name.isBlank())oTen else oMatKhau).requestFocus()};var password by remember{mutableStateOf("")};Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.Center){Spacer(Modifier.height(90.dp));Panel{Heading("Đăng nhập");Field("Tên đăng nhập",name,{name=it},!m.busy,conTro=oTen);Field("Mật khẩu",password,{password=it},!m.busy,password=true,conTro=oMatKhau);Primary("ĐĂNG NHẬP",!m.busy){m.login(name,password);password=""};if(m.busy)LinearProgressIndicator(Modifier.fillMaxWidth());Notice(m)};Spacer(Modifier.height(20.dp))}}
@Composable private fun Home(m:AppModel){val kk=m.kk?.takeIf{it.coKiemKe};Frame(m,"CatDay_DG",back=false){
    // Kho đang kiểm kê: không vẽ ba ô nghiệp vụ, chỉ thẻ cam và ô Kiểm kê kho (người có quyền).
    if(kk!=null){
        Column(Modifier.fillMaxWidth().background(Color(0xFFFFF4E5),RoundedCornerShape(12.dp)).border(1.dp,Color(0xFFF5C07A),RoundedCornerShape(12.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){Text("Kho đang kiểm kê",fontSize=15.sp,fontWeight=FontWeight.SemiBold,color=Color(0xFF8A4B00));Text("Đợt ${kk.maDot} · bắt đầu ${ChuKK.gio(kk.batDau)}. Các chức năng lập kế hoạch, cắt dây và xuất kho tạm ẩn cho đến khi C# tắt kiểm kê.",fontSize=13.sp,color=Color(0xFF6B3B00))}
        if(kk.coQuyen)HomeTile("Kiểm kê kho","Quét tem, ghi số thực tế",!m.busy,m::openKiemKe)
        return@Frame
    }
    // Lưới hai cột: các ô cùng rộng, cùng cao, cách đều nhau.
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(Cach)){
        Box(Modifier.weight(1f).fillMaxHeight()){
            HomeTile("Thực hiện kế hoạch","Cắt/lấy dây",!m.busy,m::openB3)
            val n=m.theoDoi.chuaNhan.size
            if(n>0)Box(Modifier.align(Alignment.TopEnd).padding(10.dp).heightIn(min=26.dp).widthIn(min=26.dp).background(Red,CircleShape).padding(horizontal=7.dp),contentAlignment=Alignment.Center){Text("$n",color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold)}
        }
        Box(Modifier.weight(1f).fillMaxHeight()){HomeTile("Lập kế hoạch","Theo phân quyền",!m.busy && m.planner,m::openPlanning)}
    }
    if(m.exporter)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(Cach)){Box(Modifier.weight(1f)){HomeTile("Xác nhận xuất kho","Quét QR xuất hàng",!m.busy,m::openB4)};Spacer(Modifier.weight(1f))}
}}
@Composable private fun HomeTile(title:String,sub:String,enabled:Boolean,onClick:()->Unit){Column(Modifier.fillMaxWidth().fillMaxHeight().heightIn(min=112.dp).background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).clickable(enabled=enabled,onClick=onClick).padding(12.dp),verticalArrangement=Arrangement.Center){Heading(title);Small(sub)}}
@Composable private fun PasswordDialog(m:AppModel){var old by remember{mutableStateOf("")};var new by remember{mutableStateOf("")};var again by remember{mutableStateOf("")};AlertDialog(onDismissRequest={if(!m.busy)m.passwordOpen=false},title={Heading("Đổi mật khẩu")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){m.thongBao.forEach{key(it.ma){HienThongBaoNoi(it,m)}};Small("Mật khẩu mới từ 8 ký tự, tối đa 72 byte, khác mật khẩu hiện tại.");Field("Mật khẩu hiện tại",old,{old=it},!m.busy,password=true);Field("Mật khẩu mới",new,{new=it},!m.busy,password=true);Field("Nhập lại mật khẩu mới",again,{again=it},!m.busy,password=true)}},confirmButton={TextButton(onClick={m.password(old,new,again)},enabled=!m.busy){Text("Lưu mật khẩu")}},dismissButton={TextButton(onClick={m.passwordOpen=false},enabled=!m.busy){Text("Hủy")}})}
@Composable private fun Worklist(m:AppModel){Frame(m,"Cắt/lấy dây",dau={KhungInLoi(m)},footer={Row(verticalAlignment=Alignment.CenterVertically){Switch(m.continuous,{m.continuous=it},enabled=!m.busy);Spacer(Modifier.width(8.dp));Text("Quét liên tiếp")};Primary("QUÉT QR",m.scanAllowed,action=m::openScan)}){
    if(m.mayTatThongBao)TheMayTatThongBao()
    // Đã chọn kế hoạch thì thu lại còn một dòng; bấm vào dòng đó để tìm kế hoạch khác.
    TheBuoc(!m.coPhamVi){
        val dangXem=m.scopeChosen||m.loc.co
        if(dangXem)Row(Modifier.fillMaxWidth().heightIn(min=40.dp).clickable(enabled=!m.busy){m.timKeHoachMo=!m.timKeHoachMo},verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Small("Kế hoạch đang xem");Heading(tenKeHoachDangXem(m))};MuiTen(m.timKeHoachMo)}
        if(!dangXem || m.timKeHoachMo){PlanPicker(m);Secondary("TÌM TOÀN BỘ KẾ HOẠCH",!m.busy){m.choosePlan(null)}}
    }
    BoLoc(m)
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(Cach)){
        Box{
            FilterChip(selected=m.section==TAB_MOI,onClick={m.chooseSection(TAB_MOI)},label={Text("KH mới")},enabled=!m.busy&&!m.xemNguoiKhac)
            val n=m.theoDoi.chuaNhan.size
            if(n>0)Box(Modifier.align(Alignment.TopEnd).offset(x=7.dp,y=(-2).dp).heightIn(min=22.dp).widthIn(min=22.dp).background(Red,CircleShape).padding(horizontal=6.dp),contentAlignment=Alignment.Center){Text("$n",color=Color.White,fontSize=13.sp,lineHeight=16.sp,fontWeight=FontWeight.Bold)}
        }
        FilterChip(selected=m.section=="pending",onClick={m.chooseSection("pending")},label={Text("Chưa/Đang")},enabled=!m.busy&&m.coPhamVi)
        FilterChip(selected=m.section=="completed",onClick={m.chooseSection("completed")},label={Text("Đã thực hiện")},enabled=!m.busy&&(m.scopeChosen||m.loc.co))
    }
    if(m.xemNguoiKhac)Small("Đang xem việc của người khác: chỉ xem, không quét và không in lại tem.")
    if(m.loc.lot.isNotEmpty() && m.section!="completed")Small("Các cuộn chẵn chưa lấy sẽ không có trong danh sách")
    if(m.coPhamVi && m.worklist.isEmpty()&&!m.busy)Small(if(m.loc.co)"Không có công việc khớp bộ lọc." else if(m.section==TAB_MOI)"Không có kế hoạch mới." else "Không có công việc trong phạm vi đã chọn.")
    m.worklist.forEach{r->key(r.s("work_id")){WorkCard(r,m.laTheMoi(r),{m.xemThe(r)}){DataLine("Kế hoạch",r.s("ma_ke_hoach"));if(m.loc.co){DataLine("Người cắt/lấy",r.s("nguoi_cat"));DataLine(tenNgay(m),Rules.ngayViet(r.s("ngay")))};DataLine("SL cuộn chẵn",r.s("so_luong_cuon").ifBlank{"—"});DataLine("SL cắt lẻ",r.s("so_cuon_cat_le").ifBlank{"—"});listOf("so_truoc_cat" to "Số trước cắt","so_da_cat" to "Số đã cắt","so_con_lai" to "Số còn lại").forEach{(k,t)->val a=r.optJSONArray(k);DataLine(t,if(a!=null)"${a.optString(0)} – ${a.optString(1)}" else "—")};if(m.inLaiDuoc(r)){
        if(r.optBoolean("da_xuat"))Text("Đã xuất kho, không in lại",fontSize=14.sp,color=Muted,textAlign=TextAlign.Center,modifier=Modifier.fillMaxWidth().padding(vertical=6.dp))
        else{val dang=m.dangInThe(r);Secondary(if(dang)"ĐANG IN…" else "IN LẠI TEM",!dang){m.inLaiThe(r)}}
    }}}}
    if(m.coPhamVi){Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={m.changePage(m.page-1)},enabled=!m.busy&&m.page>1){Text("‹ Trước")};Spacer(Modifier.weight(1f));Small("${m.page}/${m.lastPage} · ${m.count}");Spacer(Modifier.weight(1f));TextButton(onClick={m.changePage(m.page+1)},enabled=!m.busy&&m.page<m.lastPage){Text("Sau ›")}}}
}}
@Composable private fun Scan(m:AppModel){var camera by remember{mutableStateOf(false)};var qr by remember{mutableStateOf("")};val focus=LocalFocusManager.current;val context=LocalContext.current;val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){camera=it;m.moCameraQuet=it}
    fun batCamera(){m.moCameraQuet=true;if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)camera=true else permission.launch(Manifest.permission.CAMERA)}
    LaunchedEffect(Unit){if(m.moCameraQuet)batCamera()}
    Frame(m,"Quét QR",footer={Secondary(if(camera)"Dừng camera" else "Dùng camera",!m.busy){focus.clearFocus();if(camera){camera=false;m.moCameraQuet=false}else batCamera()};Secondary("HỦY",!m.busy,m::back)}){Panel{Small("Phạm vi kế hoạch");Heading(m.keHoachQuet?.let{id->m.plans.firstOrNull{it.optLong("id")==id}?.s("ma_ke_hoach")?:"Kế hoạch #$id"}?:"Toàn bộ kế hoạch")};ONhapQr(m,qr,{qr=it},"cuontp;...",{m.dangGoQr=it},khiGo={camera=false}){m.resolve(it,goTay=true)};if(camera){NativeCamera(Modifier.fillMaxWidth().height(300.dp),onScan={camera=false;m.resolve(it)})}else{Column(Modifier.fillMaxWidth().heightIn(min=260.dp).background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text("▣",fontSize=92.sp,color=Blue);Heading("Sẵn sàng quét QR");Text("Hướng đầu đọc vào tem cuộn dây và nhấn nút quét vật lý trên POS.",textAlign=TextAlign.Center,color=Muted)}}}}
@Composable private fun ScanResult(m:AppModel){Frame(m,"Thực hiện kế hoạch",footer={Secondary("Hủy và quét lại",!m.busy,m::back)}){val s=m.source;Panel{Heading("QR hợp lệ");DataLine("Loại cuộn",if(m.isPartial)"Cuộn lẻ" else "Cuộn chẵn");if(s!=null)Small(s.s("raw_qr"))};val candidates=m.scan?.items("candidate_contexts").orEmpty();if(candidates.size>1)TheBuoc(m.context==null){Combo("Chọn kế hoạch / vật tư",m.context,candidates,{it.o("plan").s("ma_ke_hoach")+" · "+it.o("item").s("product_name")},!m.busy,onSelect=m::chooseContext)};m.item?.let{Panel{Heading(it.s("product_name"));Small(m.context!!.o("plan").s("ma_ke_hoach"));DataLine("Chiều dài",if(m.isPartial)"${kotlin.math.abs(s!!.o("partial").getLong("SoCuoi")-s.o("partial").getLong("SoDau"))} m" else "${s!!.s("chieu_dai_1cuon")} m")}};if(m.actions.isNotEmpty())Panel{Small("Chọn cách thực hiện");if("TAKE_WHOLE_REEL" in m.actions)Secondary("LẤY NGUYÊN CUỘN",!m.busy){m.chooseAction("TAKE_WHOLE_REEL")};m.actions.firstOrNull{it.startsWith("CUT_")}?.let{a->Primary("CẮT LẺ",!m.busy){m.chooseAction(a)}}}}}
@Composable private fun Whole(m:AppModel){val i=m.item;Frame(m,"Lấy nguyên cuộn",footer={Primary("LƯU",!m.busy&&m.pending==null,true,m::saveWhole);Secondary("Hủy",!m.busy,m::back)}){if(i!=null)Panel{Heading(i.s("product_name"));Small(m.context!!.o("plan").s("ma_ke_hoach"));Small("Chiều dài một cuộn");Text(i.s("standard_length")+" m",fontSize=36.sp,color=Blue,fontWeight=FontWeight.Bold);DataLine("Kế hoạch",i.s("whole_required"));DataLine("Đã lấy",i.s("whole_done"));DataLine("Còn lại",(i.optInt("whole_required")-i.optInt("whole_done")).toString())};Panel{Small("Lần này lấy");Text("1 CUỘN",fontSize=30.sp,color=Blue,fontWeight=FontWeight.Bold)};Row(verticalAlignment=Alignment.CenterVertically){Checkbox(m.continuous,{m.continuous=it},enabled=!m.busy);Text("Quét liên tiếp sau khi lưu")}}}
@Composable private fun Markers(m:AppModel){val partial=m.screen=="07B";val mk=if(partial)m.markers else Rules.fullMarkers(m.source?.optLong("chieu_dai_1cuon")?:0,Rules.marker(m.firstEnd),m.firstDirection)
    val focus=LocalFocusManager.current;val oSoCuoi=remember{FocusRequester()}
    // Vào màn là gõ được ngay; chọn chiều xong thì cất bàn phím để thấy số đầu, số cuối.
    if(!partial)LaunchedEffect(Unit){if(m.firstEnd.isBlank())oSoCuoi.requestFocus()}
    val thieuSo=Rules.marker(m.firstEnd)==null || (m.firstDirection!=0 && mk==null)
    fun chonChieu(c:Int){m.firstDirection=c;if(!thieuSo)focus.clearFocus()}
    Frame(m,"Thông số cuộn dây",footer={Primary("XÁC NHẬN",mk!=null&&!m.busy){focus.clearFocus();m.confirmReel()};Secondary("Hủy và quét lại",!m.busy,m::back)}){Panel{Heading(m.item?.s("product_name").orEmpty());Small(if(partial)"Cuộn lẻ" else "Cuộn chẵn · ${m.source?.s("chieu_dai_1cuon")} m")};if(!partial){TheBuoc(thieuSo){Field("Nhập số cuối",m.firstEnd,{m.firstEnd=it},!m.busy,number=true,conTro=oSoCuoi)};TheBuoc(!thieuSo&&m.firstDirection==0){Heading("Chọn chiều cuộn");Row(horizontalArrangement=Arrangement.spacedBy(Cach)){FilterChip(m.firstDirection==1,{chonChieu(1)},{Text("Chiều thuận")},enabled=!m.busy,colors=mauChip());FilterChip(m.firstDirection==-1,{chonChieu(-1)},{Text("Chiều nghịch")},enabled=!m.busy,colors=mauChip())}}};Panel{DataLine("Số đầu",mk?.start?.toString()?:"—",18.sp);DataLine("Số cuối",mk?.end?.toString()?:"—",18.sp);DataLine("Chiều cuộn",mk?.let{if(it.direction==1)"Thuận" else "Nghịch"}?:"—");DataLine("Chiều dài dây",mk?.let{"${fmt(it.remaining)} m"}?:"—")};if(partial)Small("Thông tin từ database · Chỉ đọc")}}
@OptIn(ExperimentalFoundationApi::class)
@Composable private fun Cut(m:AppModel){val mk=m.markers;val after=mk?.after(m.cutLength)
    val daChon=m.detail!=null && after!=null;val theSoCuoi=remember{BringIntoViewRequester()};val theChon=remember{BringIntoViewRequester()};val focus=LocalFocusManager.current
    // Chọn xong chiều dài thì cuộn tới trọn thẻ số cuối; còn phải chọn thì cuộn về thẻ chọn.
    LaunchedEffect(daChon,m.detail?.optLong("id"),mk?.end){focus.clearFocus();withFrameNanos{};withFrameNanos{};(if(daChon)theSoCuoi else theChon).bringIntoView()}
    Frame(m,if(m.screen=="09")"Cắt lẻ – tiếp tục" else "Cắt lẻ",dau={KhungInLoi(m)},footer={
        if(m.coMayIn)Row(Modifier.fillMaxWidth().heightIn(min=44.dp).clickable(enabled=!m.busy){m.catHet=!m.catHet},verticalAlignment=Alignment.CenterVertically){Checkbox(m.catHet,{m.catHet=it},enabled=!m.busy);Text("Cắt toàn bộ theo kế hoạch",fontSize=15.sp,fontWeight=FontWeight.SemiBold)}
        Primary("LƯU VÀ TIẾP",after!=null&&!m.busy&&m.pending==null,true,m::saveCut);Secondary(if(m.screen=="09")"KẾT THÚC CUỘN" else "HỦY",!m.busy,m::finishReel)}){Panel{Heading(m.item?.s("product_name").orEmpty());Small(m.context?.optJSONObject("plan")?.s("ma_ke_hoach").orEmpty());Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Column(Modifier.weight(1f)){Small("Chiều dài còn lại");Text(mk?.let{"${fmt(it.remaining)} m"}?:"—",fontSize=22.sp,fontWeight=FontWeight.Bold)};Column(Modifier.weight(1f)){Small("Số cuối hiện tại");Text(mk?.end?.toString()?:"—",fontSize=22.sp,fontWeight=FontWeight.Bold)}};Collapsible("Thông tin cuộn/lô lẻ"){DataLine("Số đầu hiện tại",mk?.start?.toString()?:"—");DataLine("LOT",m.source?.optJSONObject("partial")?.s("MaCuon")?:m.source?.s("raw_qr").orEmpty());DataLine("Chiều",if(mk?.direction==1)"Thuận" else "Nghịch")}};Box(Modifier.bringIntoViewRequester(theChon)){TheBuoc(!daChon){if(m.groups.size>1)Combo("Nhóm cần thực hiện",m.group,m.groups,{"Nhóm ${m.groups.indexOf(it)+1} · "+it.items("details").joinToString("; "){d->d.s("ChieuDaiCanCat")+" m"}},!m.busy,dang=m.group==null,onSelect=m::chooseGroup)else Heading("Nhóm cần thực hiện");val ds=m.group?.items("details").orEmpty();if(ds.isNotEmpty()){Small("${ds.count{it.optInt("done")!=0}}/${ds.size} đoạn");Small("Chọn chiều dài cần cắt");ds.chunked(3).forEach{row->Row(horizontalArrangement=Arrangement.spacedBy(Cach)){row.forEach{d->Box(Modifier.weight(1f)){val selected=m.detail?.optLong("id")==d.optLong("id");if(selected)Primary(d.s("ChieuDaiCanCat")+" m",!m.busy){m.chooseDetail(d)}else NutVien(d.s("ChieuDaiCanCat")+" m"+if(d.optInt("done")!=0)" ✓" else "",!m.busy&&m.eligible(d),!daChon&&m.eligible(d)){m.chooseDetail(d)}}};repeat(3-row.size){Spacer(Modifier.weight(1f))}}}}}};Column(Modifier.bringIntoViewRequester(theSoCuoi).fillMaxWidth().background(Pale,RoundedCornerShape(12.dp)).padding(14.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)){Text("SỐ CUỐI SAU CẮT",color=Blue,fontWeight=FontWeight.SemiBold);Text(after?.toString()?:"—",fontSize=64.sp,color=Blue,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center);if(mk!=null&&after!=null){val remaining=mk.remaining-m.cutLength;Row(Modifier.fillMaxWidth().height(16.dp)){if(remaining>0)Box(Modifier.weight(remaining.toFloat()).fillMaxHeight().background(Blue));Box(Modifier.weight(m.cutLength.toFloat()).fillMaxHeight().background(Color(0xFFF59E0B)))};DataLine("Số đầu / Số cuối", "${mk.start} / ${mk.end}");DataLine("Cắt lần này","${m.cutLength} m");DataLine("Dự kiến còn lại","$remaining m")}}}}
@Composable private fun Recovery(m:AppModel){Frame(m,"Phục hồi giao dịch",back=false,footer={Primary("TẢI LẠI DỮ LIỆU",!m.busy,action=m::recover)}){Text("Chưa xác định kết quả lưu",fontWeight=FontWeight.Bold,color=Color(0xFFB56B00),fontSize=22.sp);m.pending?.let{j->Panel{val b=j.o("payload");Small("Giao dịch đang chờ");DataLine("Loại",j.s("kind"));if(j.s("kind")=="PLAN")DataLine("Mã kế hoạch",b.s("expected_code"))else if(j.s("kind")=="EXPORT"){DataLine("Kế hoạch",b.s("display_plan"));DataLine("Lịch sử",b.s("kind")+" #"+b.s("history_id"));DataLine("Chiều dài",b.s("display_length")+" m")}else{DataLine("QR",b.s("raw_qr"));DataLine("Mã giao dịch",b.s("operation_token"));if(j.s("kind")=="CUT")DataLine("Chiều dài cắt",b.s("expected_cut_length")+" m")}}};Text("Không thực hiện thêm giao dịch trước khi xác minh.",color=Red)}}
@Composable private fun Excel(m:AppModel){val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)m.importExcel(uri)};Frame(m,"Lập kế hoạch",footer={Secondary("HỦY",!m.busy,m::back)}){Panel{Heading("File Excel (.xlsx)");Small("Một file gồm một đơn hàng; tiêu đề tại dòng 6 theo mẫu ERP.");Primary("CHỌN FILE EXCEL",!m.busy){picker.launch(arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","application/octet-stream"))};Small("Sau khi đọc file thành công, tự động mở thông tin kế hoạch.")}}}
@Composable private fun Planning(m:AppModel){Frame(m,"Lập kế hoạch",footer={Row(verticalAlignment=Alignment.CenterVertically){Heading("Tổng đang nhập");Spacer(Modifier.weight(1f));Text("${fmt(m.total)} m",fontSize=23.sp,fontWeight=FontWeight.Bold,color=Blue)};Primary("KIỂM TRA KẾ HOẠCH",!m.busy){m.checkPlan()};Secondary("QUAY LẠI",!m.busy,m::back)}){
    Collapsible("Thông tin đơn hàng"){DataLine("Khách hàng",m.imported?.s("recipient").orEmpty());DataLine("Mã đơn hàng",m.imported?.s("order").orEmpty())}
    val thieuThongTin=m.workerId==null || (Rules.integer(m.suffix)?:0)<m.minimum || m.selectedMaterial==null
    val chuaXemDonCu=m.existing.isNotEmpty() && !m.acknowledged
    Collapsible("Thông tin kế hoạch",true,thieuThongTin){Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Box(Modifier.weight(1.45f)){Combo("Người cắt *",m.workers.firstOrNull{it.optLong("user_id")==m.workerId},m.workers,{it.s("username")+it.s("name").let{n->if(n.isBlank())"" else " · $n"}},!m.busy,dang=m.workerId==null){m.workerId=it.getLong("user_id")}};Field("Số thứ tự *",m.suffix,{m.suffix=it},!m.busy,number=true,modifier=Modifier.weight(1f),dang=(Rules.integer(m.suffix)?:0)<m.minimum)};Combo("Vật tư",m.materials.firstOrNull{it.optInt("row")==m.materialNumber},m.materials,{r->r.s("name")+" · "+r.s("code")+m.drafts[r.optInt("row")]?.let{if(it.total>0)" · ${fmt(it.total)} m" else ""}.orEmpty()},!m.busy,dang=m.selectedMaterial==null){m.chooseMaterial(it.getInt("row"))};Collapsible("Ghi chú (không bắt buộc)"){Field("Ghi chú",m.note,{m.note=it},!m.busy)}}
    
    m.selectedMaterial?.let{d->key(d.number){MaterialCard(m,d,!thieuThongTin && d.total==0L)}}
    if(m.selectedMaterial==null)Small("Chọn vật tư để khai báo lấy/cắt dây.")
    if(chuaXemDonCu)TheBuoc(!thieuThongTin && (m.selectedMaterial?.total?:0L)>0L){Heading("Đơn hàng đã có kế hoạch");Small("Đã có ${m.existing.size} kế hoạch. Xem chi tiết trước khi tiếp tục.");Secondary("Xem kế hoạch đã lập",!m.busy,m::loadExisting);m.existingDetails.forEach{p->Collapsible(p.s("MaKeHoach")){Small("Người cắt: ${p.s("worker_name")}");Small("Trạng thái: ${p.s("TrangThai")}");p.items("items").forEach{i->Heading(i.s("Ten"));i.items("full").forEach{f->Small("${f.s("ChieuDai1Cuon")} m: lấy ${f.s("SoLuongCuonCanLay")} cuộn")};i.items("groups").forEach{g->Small(g.s("MaCuon")+" · "+g.items("cuts").joinToString("; "){c->c.s("ChieuDaiCanCat")+" m"})}}}};Row(Modifier.fillMaxWidth().background(if(CanNhap.current)Vang else Color.Transparent,RoundedCornerShape(8.dp)),verticalAlignment=Alignment.CenterVertically){Checkbox(m.acknowledged,{m.acknowledged=it},enabled=!m.busy);Text("Tôi xác nhận tiếp tục lập kế hoạch")}}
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
@Composable private fun MaterialCard(m:AppModel,d:MaterialDraft,dang:Boolean){TheBuoc(dang){Row{Text(d.row.s("name"),fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));Text("${fmt(d.total)} m",fontWeight=FontWeight.Bold,color=Blue)};Collapsible("Chi tiết nhu cầu và tồn kho"){DataLine("Nhu cầu Excel",d.row.s("quantity")+" m");d.full.forEach{f->DataLine("Quy cách", "${f.length} m");if(f.stock.optBoolean("has_conflict"))Row(Modifier.fillMaxWidth()){Small("Tồn thực tế");Spacer(Modifier.weight(1f));Text("Không công bố",fontWeight=FontWeight.Medium,color=Orange)} else DataLine("Tồn thực tế",f.stock.s("actual")+" cuộn");DataLine("Đặt trước",f.stock.s("reserved")+" cuộn");DataLine("Nháp dòng khác",m.fullOther(d,f).toString());DataLine("Tồn khả dụng",m.fullAvailable(d,f).toString())};d.partial.firstOrNull{it.id==d.chosenPartial}?.let{p->DataLine("LOT",p.stock.s("lot"));DataLine("Tồn thực tế",p.stock.s("actual")+" m");DataLine("Đặt trước",p.stock.s("reserved")+" m");DataLine("Số đầu / cuối",p.stock.s("start")+" / "+p.stock.s("end"));DataLine("Nháp dòng khác",m.partialOther(d,p).toString());DataLine("Tồn khả dụng",m.partialAvailable(d,p).toString()+" m")}}
    if(d.full.isEmpty())Small("Không có cuộn chẵn khả dụng.")
    d.full.forEach{f->key(f.length){HorizontalDivider();Heading("Cuộn chẵn · ${fmt(f.length)} m");if(f.stock.optBoolean("has_conflict"))CanhBaoMauThuan(f.stock);Field("Số cuộn lấy nguyên · tối đa ${m.fullAvailable(d,f)}",f.whole,{f.whole=it},!m.busy,number=true,placeholder="0");f.groups.forEachIndexed{idx,g->Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(Cach)){Field("Chiều dài cắt lẻ · nhóm ${idx+1}",g,{f.groups[idx]=it},!m.busy,placeholder="100;200",modifier=Modifier.weight(1f));TextButton(onClick={f.groups.removeAt(idx)},enabled=!m.busy){Text("×")}}};Secondary("+ Thêm nhóm cắt lẻ",!m.busy&&f.groups.size<2000){f.groups.add("")};if(!f.valid||f.count>m.fullAvailable(d,f))Text("Số cuộn hoặc chiều dài nhóm không hợp lệ.",color=Red,fontSize=13.sp)}}
    HorizontalDivider();Heading("Cuộn lẻ");Combo("Chọn cuộn lẻ",d.partial.firstOrNull{it.id==d.chosenPartial},d.partial,{p->p.stock.s("lot")+" · ${m.partialAvailable(d,p)} m"+(if(p.meters>0)" · Đã nhập ${p.meters} m" else "")},!m.busy){d.chosenPartial=it.id};d.partial.firstOrNull{it.id==d.chosenPartial}?.let{p->Field("Chiều dài cắt · khả dụng ${m.partialAvailable(d,p)} m",p.cuts,{p.cuts=it},!m.busy,placeholder="100;200");if(Rules.cuts(p.cuts)==null||p.meters>m.partialAvailable(d,p))Text("Chiều dài cắt không hợp lệ hoặc vượt tồn.",color=Red,fontSize=13.sp)};if(d.partial.isEmpty())Small("Không có cuộn lẻ.")
}}

/**
 * Ô gõ mã kế hoạch có gợi ý, dùng chung cho màn Cắt/lấy dây và Xác nhận xuất kho: gõ tới đâu gợi ý tới đó, chọn gợi ý mới mở kế hoạch.
 * dangXem: chữ hiện khi không gõ; rời ô mà chưa chọn thì trở lại chữ này. dangTim: còn chờ máy chủ nên gợi ý có thể chưa đủ.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun <T> OGoiY(nhan:String,dangXem:String,chu:String,doiChu:(String)->Unit,goiY:List<T>,ma:(T)->String,phu:(T)->String,enabled:Boolean,dangTim:Boolean=false,loi:Boolean=false,goiMo:String="Nhập mã kế hoạch...",enterChon:Boolean=true,khiGo:(Boolean)->Unit,chon:(T)->Unit){
    val focus=LocalFocusManager.current
    var dangGo by remember{mutableStateOf(false)}
    var an by remember{mutableStateOf(false)}
    fun chonXong(p:T){focus.clearFocus();chon(p)}
    BackHandler(dangGo){focus.clearFocus()}
    Small(nhan)
    ExposedDropdownMenuBox(expanded=dangGo&&!an&&chu.isNotBlank(),onExpandedChange={}){
        OutlinedTextField(if(dangGo)chu else dangXem,{if(dangGo){doiChu(it);an=false}},enabled=enabled,singleLine=true,colors=mauO(),
            placeholder={Text(dangXem.ifBlank{goiMo})},
            trailingIcon=if(dangGo&&chu.isNotEmpty()){{TextButton(onClick={doiChu("")}){Text("×",fontSize=20.sp)}}} else null,
            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
            // Phím Tìm/Enter chỉ mở khi đã rõ một kế hoạch: gõ đúng mã, hoặc đã tìm xong và chỉ còn một gợi ý.
            keyboardActions=KeyboardActions(onSearch={if(enterChon)(goiY.filter{ma(it).equals(chu.trim(),true)}.singleOrNull()?:goiY.singleOrNull().takeIf{!dangTim})?.let(::chonXong)}),
            shape=RoundedCornerShape(8.dp),
            // Compose bỏ focus ngay khi phím Back nhấn xuống, BackHandler ở trên tắt theo và Back thành rời màn (người cắt bị đăng xuất): giữ phím lại ở đây.
            modifier=Modifier.fillMaxWidth().onPreviewKeyEvent{if(it.key==Key.Back){if(it.type==KeyEventType.KeyUp)focus.clearFocus();true}else false}.menuAnchor(MenuAnchorType.PrimaryEditable).onFocusChanged{if(it.isFocused!=dangGo){dangGo=it.isFocused;doiChu("");an=false;khiGo(it.isFocused)}})
        ExposedDropdownMenu(expanded=dangGo&&!an&&chu.isNotBlank(),onDismissRequest={an=true},modifier=Modifier.heightIn(max=300.dp)){
            if(goiY.isEmpty())DropdownMenuItem(text={Small(if(dangTim)"Đang tìm..." else if(loi)"Không hỏi được máy chủ. Kiểm tra kết nối." else "Không tìm thấy kế hoạch.")},onClick={},enabled=false)
            goiY.forEach{p->DropdownMenuItem(text={Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(Cach)){Text(ma(p));Spacer(Modifier.weight(1f));Small(phu(p))}},onClick={chonXong(p)})}
        }
    }
}
private fun tenNgay(m:AppModel)=if(m.section=="completed")"Ngày cắt/lấy" else "Ngày kế hoạch"
/** Bộ lọc ở màn Cắt/lấy dây: mở ra đủ các ô, thu lại còn một dòng và những mục đang lọc, bấm vào mục để bỏ. */
@Composable private fun BoLoc(m:AppModel){
    val l=m.loc;val focus=LocalFocusManager.current
    Panel{
        Row(Modifier.fillMaxWidth().heightIn(min=40.dp).clickable(enabled=!m.busy,onClick=m::moBoLoc),verticalAlignment=Alignment.CenterVertically){Text("Bộ lọc"+if(l.co)" (${l.muc.size})" else "",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f));MuiTen(m.locMo)}
        if(m.locMo){
            var moi by remember(l){mutableStateOf(l)}
            Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Field("Số kế hoạch",moi.soKh,{moi=moi.copy(soKh=it.take(100))},!m.busy,modifier=Modifier.weight(1f));Field("Lot",moi.lot,{moi=moi.copy(lot=it.take(100))},!m.busy,modifier=Modifier.weight(1f))}
            Row(horizontalArrangement=Arrangement.spacedBy(Cach)){
                if(m.exporter)Box(Modifier.weight(1f)){val ds=listOf(NguoiCat("","Của tôi"),NguoiCat("all","Mọi người"))+m.nguoiCat;Combo("Người cắt/lấy",ds.firstOrNull{it.ma==moi.nguoi}?:NguoiCat(moi.nguoi,moi.tenNguoi),ds,{it.ten},!m.busy){moi=moi.copy(nguoi=it.ma,tenNguoi=if(it.ma.isEmpty())"" else it.ten)}}
                Box(Modifier.weight(1f)){ONgay(tenNgay(m),moi.ngay,!m.busy){moi=moi.copy(ngay=it)}}
            }
            Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Box(Modifier.weight(1f)){Secondary("XÓA LỌC",!m.busy&&(moi!=LocViec()||l.co)){focus.clearFocus();moi=LocViec();if(l.co)m.locViec(LocViec())}};Box(Modifier.weight(1f)){Primary("LỌC",!m.busy&&(moi.co||l.co)){focus.clearFocus();m.locViec(moi)}}}
        }else if(l.co)Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(Cach)){l.muc.forEach{(k,_)->FilterChip(selected=true,onClick={m.locViec(l.bo(k))},label={Text(l.chu(k)+"  ×")},enabled=!m.busy)}}
    }
}
/** Ô chọn một ngày (YYYY-MM-DD), rỗng là mọi ngày. */
@Composable private fun ONgay(nhan:String,ngay:String,enabled:Boolean,chon:(String)->Unit){
    val c=LocalContext.current
    fun moLich(){val d=if(ngay.isEmpty())LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")) else LocalDate.parse(ngay);DatePickerDialog(c,{_,n,t,g->chon(LocalDate.of(n,t+1,g).toString())},d.year,d.monthValue-1,d.dayOfMonth).show()}
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)){Small(nhan);OutlinedButton(onClick=::moLich,enabled=enabled,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),contentPadding=PaddingValues(start=16.dp,end=4.dp),colors=ButtonDefaults.outlinedButtonColors(containerColor=Color.White,disabledContainerColor=Color.White),shape=RoundedCornerShape(8.dp)){
        Text(if(ngay.isEmpty())"Mọi ngày" else Rules.ngayViet(ngay),modifier=Modifier.weight(1f),textAlign=TextAlign.Start,maxLines=1)
        if(ngay.isNotEmpty())Box(Modifier.size(40.dp).clickable(enabled=enabled){chon("")}.semantics{contentDescription="Bỏ ngày"},contentAlignment=Alignment.Center){Text("×",fontSize=20.sp)}
    }}
}
private fun tenKeHoachDangXem(m:AppModel)=if(m.loc.co)"Toàn bộ kế hoạch (đang lọc)" else if(m.scopeChosen&&m.planId==null)"Toàn bộ kế hoạch" else m.plans.firstOrNull{it.optLong("id")==m.planId}?.s("ma_ke_hoach").orEmpty()
@Composable private fun PlanPicker(m:AppModel){
    var chu by remember{mutableStateOf("")}
    val daChon=tenKeHoachDangXem(m)
    val goiY=remember(chu,m.plans){Rules.goiY(m.plans,chu){it.s("ma_ke_hoach")}}
    OGoiY("Tìm kiếm kế hoạch",daChon,chu,{chu=it},goiY,{it.s("ma_ke_hoach")},{it.s("ngay").take(10).split("-").reversed().joinToString("/")},!m.busy,khiGo={if(it)m.lamMoiKeHoach()}){m.choosePlan(it.getLong("id"))}
}
/** moi: việc của kế hoạch chưa xem, nền xanh nhạt và chấm đỏ trước tên; mở thẻ là đã xem. */
/** Tem in lỗi ở màn Cắt/lấy dây và Cắt lẻ: đứng yên ngay dưới header, ngoài phần cuộn, để lúc nào cũng bấm IN LẠI được. */
@Composable private fun KhungInLoi(m:AppModel){
    val ds=m.temLoi
    if(ds.isEmpty())return
    Panel(Color(0xFFFFF0ED),Color(0xFFF3B8AE)){
        Text("Chưa in được tem",color=Red,fontSize=17.sp,fontWeight=FontWeight.SemiBold);Text("${ds.last().loi} Dữ liệu cắt đã lưu, vẫn cắt tiếp được.",fontSize=14.sp,color=Ink)
        // Nhiều tem lỗi thì cuộn trong khung, không đẩy mất phần cắt.
        Column(Modifier.heightIn(max=112.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(Cach)){ds.reversed().forEach{v->key(v.khoa){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text(v.ten,fontWeight=FontWeight.SemiBold,color=Ink);Small(v.phu)}
            TextButton(onClick={m.boTemLoi(v)},modifier=Modifier.heightIn(min=48.dp)){Text("BỎ QUA",color=Muted)}
            Button(onClick={m.inLai(v)},modifier=Modifier.heightIn(min=48.dp),shape=RoundedCornerShape(8.dp),colors=ButtonDefaults.buttonColors(containerColor=Red)){Text("IN LẠI",fontWeight=FontWeight.Bold)}
        }}}}
    }
}
@Composable private fun WorkCard(r:JSONObject,moi:Boolean,khiMo:()->Unit,content:@Composable ColumnScope.()->Unit){
    var open by remember{mutableStateOf(false)}
    Panel(if(moi)Pale else Color.White,if(moi)Color(0xFF9EC5FE) else Line){
        Column(Modifier.fillMaxWidth().clickable{open=!open;if(open)khiMo()},verticalArrangement=Arrangement.spacedBy(5.dp)){
            Row{if(moi)Box(Modifier.padding(top=8.dp,end=6.dp).size(7.dp).background(Red,CircleShape));Heading(r.s("ten_san_pham"))};Row{Small(r.s("lot").ifBlank{r.s("ma_ke_hoach")});Spacer(Modifier.weight(1f));Text(r.s("chieu_dai_lay")+" m",fontWeight=FontWeight.Bold)}
            Row{Small(r.s("tinh_trang"));Spacer(Modifier.weight(1f));MuiTen(open)}
        };if(open){HorizontalDivider();content()}
    }
}


/**
 * Nguồn quét thứ ba, cạnh camera và đầu đọc: nhập đủ nội dung QR của tem rồi đi đúng đường quét của màn (gui).
 * datGo báo con trỏ vào/ra ô để màn khóa hoặc mở lại đường quét của đầu đọc.
 */
@Composable private fun ONhapQr(m:AppModel,qr:String,doiQr:(String)->Unit,goiY:String,datGo:(Boolean)->Unit,quetDuoc:Boolean=true,moSan:Boolean=false,khiGo:()->Unit,gui:(String)->Unit){
    val focus=LocalFocusManager.current
    var dangGo by remember{mutableStateOf(false)}
    val duoc=qr.isNotBlank()&&!m.busy&&quetDuoc
    fun kiemTra(){if(!duoc)return;focus.clearFocus();datGo(false);gui(qr)}
    BackHandler(dangGo){focus.clearFocus()}
    // Thu gọn sẵn; chữ đang nhập giữ lại khi thu gọn.
    Collapsible("Nhập nội dung QR (khi đầu đọc lỗi)",moSan){
        // Thu gọn lúc đang gõ thì ô biến mất mà không báo mất con trỏ: tự mở lại đường quét cho đầu đọc.
        DisposableEffect(Unit){onDispose{if(dangGo){dangGo=false;datGo(false)}}}
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(Cach)){
            OutlinedTextField(qr,{doiQr(it.take(2000))},enabled=!m.busy,singleLine=true,placeholder={Text(goiY,maxLines=1)},
                trailingIcon=if(qr.isNotEmpty()){{TextButton(onClick={doiQr("")}){Text("×",fontSize=20.sp)}}} else null,
                keyboardOptions=KeyboardOptions(autoCorrectEnabled=false,keyboardType=KeyboardType.Ascii,imeAction=ImeAction.Go),keyboardActions=KeyboardActions(onGo={kiemTra()}),shape=RoundedCornerShape(8.dp),
                // Giữ phím Back lại như ô tìm kế hoạch: chỉ thôi gõ, không rời màn.
                modifier=Modifier.weight(1f).onPreviewKeyEvent{if(it.key==Key.Back){if(it.type==KeyEventType.KeyUp)focus.clearFocus();true}else false}.onFocusChanged{if(it.isFocused!=dangGo){dangGo=it.isFocused;datGo(it.isFocused);if(it.isFocused)khiGo()}})
            Button(onClick=::kiemTra,enabled=duoc,modifier=Modifier.heightIn(min=56.dp),shape=RoundedCornerShape(8.dp),contentPadding=PaddingValues(horizontal=12.dp)){Text("KIỂM TRA",fontWeight=FontWeight.SemiBold)}
        }
    }
}
@Composable private fun RowScope.CotTienDo(nhan:String,so:String){Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text(so,fontSize=if(so.length>7)18.sp else 24.sp,fontWeight=FontWeight.Bold,color=Blue,maxLines=1);Text(nhan,fontSize=13.sp,color=Muted,textAlign=TextAlign.Center)}}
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
        TheBuoc(p==null){
            var chu by remember{mutableStateOf("")}
            OGoiY("Tìm kế hoạch",p?.code.orEmpty(),chu,{chu=it;m.goiYB4(it)},m.b4GoiY,{it.code},{it.customer},!m.busy,m.b4DangTim,m.b4TimLoi,"Nhập mã, hoặc All để xem hết",!Rules.laTatCa(chu),khiGo={m.b4SearchFocused=it;if(it){camera=false;m.lamMoiB4()}}){camera=false;m.chooseB4Plan(it)}
        }
        if(p!=null)key(p.id){var qr by remember{mutableStateOf("")};ONhapQr(m,qr,{qr=it},"xuat;v1;le;...",{m.b4SearchFocused=it},state.canScan,khiGo={camera=false}){m.resolveB4(it)}}
        if(camera&&m.b4ScanAllowed)key(generation){NativeCamera(Modifier.fillMaxWidth().height(300.dp),onScan={raw->if(camera && generation==m.b4Generation && m.b4ScanAllowed){camera=false;m.resolveB4(raw,generation)}})}
        if(p!=null)Panel{
            Heading("Tiến độ xuất kho")
            Text("Khách hàng: ${p.customer.ifBlank{"—"}}",fontSize=15.sp,color=Ink)
            val moi=state.summaryFresh
            if(!moi)Small("Tiến độ chưa được cập nhật.")
            // Mỗi cột: kế hoạch / đã cắt (lấy) / đã xuất.
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("Sản phẩm" to p.sanPham,"Cuộn lẻ" to p.cuonLe,"Cuộn chẵn" to p.cuonChan).forEach{(nhan,so)->CotTienDo(nhan,if(moi)so.chu() else "—")}}
            if(moi){
                val mau=if(p.planned>0)p.planned else p.executed
                if(mau>0)LinearProgressIndicator(progress={p.exported.toFloat()/mau},modifier=Modifier.fillMaxWidth(),color=Green)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(Cach)){listOf("Cuộn lẻ chờ xuất" to p.choXuatLe,"Cuộn chẵn chờ xuất" to p.choXuatChan).forEach{(nhan,so)->Text(buildAnnotatedString{append("$nhan: ");withStyle(SpanStyle(fontWeight=FontWeight.Bold,color=Ink)){append(so)}},fontSize=13.sp,color=Muted,textAlign=TextAlign.Center,modifier=Modifier.weight(1f))}}
            }
            // Kiện thiếu sau kiểm kê (spec 7.4): chỉ hiện khi có, tiến độ đã cập nhật.
            val coThieu=moi&&p.missing>0
            if(coThieu)Text(buildAnnotatedString{withStyle(SpanStyle(fontWeight=FontWeight.Bold)){append("Thiếu sau kiểm kê: ${p.missing} kiện.")};append(" Đã thực hiện, chưa xuất, kiểm kê đã duyệt ghi 0. Không tính vào Chờ xuất.")},
                fontSize=13.sp,color=Brown,modifier=Modifier.fillMaxWidth().background(Color(0xFFFFF4E5),RoundedCornerShape(8.dp)).border(1.dp,Color(0xFFF5C27A),RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=8.dp))
            if(p.products.isNotEmpty()){
                var moSanPham by remember{mutableStateOf(true)}
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min=40.dp).clickable{moSanPham=!moSanPham},verticalAlignment=Alignment.CenterVertically){Text("Theo sản phẩm (${p.products.size})",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f));MuiTen(moSanPham)}
                if(moSanPham)p.products.forEach{sp->
                    Column(Modifier.fillMaxWidth().border(1.dp,Line,RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(3.dp)){
                        Text(sp.name,fontWeight=FontWeight.SemiBold,fontSize=14.sp);Small(sp.code)
                        Row(Modifier.fillMaxWidth()){Spacer(Modifier.width(90.dp));Text("Đã làm",fontSize=13.sp,color=Muted,textAlign=TextAlign.End,modifier=Modifier.weight(1f));Text("Đã xuất",fontSize=13.sp,color=Muted,textAlign=TextAlign.End,modifier=Modifier.weight(1f));if(coThieu)Text("Thiếu",fontSize=13.sp,color=Muted,textAlign=TextAlign.End,modifier=Modifier.weight(1f))}
                        sp.dong().forEach{(loai,v)->Row(Modifier.fillMaxWidth()){Text(loai,fontSize=13.sp,modifier=Modifier.width(90.dp));Text(if(moi)"${v.executed}/${v.planned}" else "—",fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Blue,textAlign=TextAlign.End,modifier=Modifier.weight(1f));Text(if(moi)"${v.exported}/${v.planned}" else "—",fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Green,textAlign=TextAlign.End,modifier=Modifier.weight(1f));if(coThieu)Text(v.missing.toString(),fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=Orange,textAlign=TextAlign.End,modifier=Modifier.weight(1f))}}
                    }
                }
            }
        }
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
            Column(Modifier.fillMaxWidth().padding(6.dp),horizontalAlignment=Alignment.CenterHorizontally){Small("Chiều dài xuất (thực tế)");Text("${fmt(i.lengthM)} m",fontSize=44.sp,fontWeight=FontWeight.Bold,color=Blue)}
            if(lech)Row(Modifier.fillMaxWidth().background(Color(0xFFFFF4E5),RoundedCornerShape(8.dp)).border(1.dp,Color(0xFFF5C27A),RoundedCornerShape(8.dp)).padding(10.dp),horizontalArrangement=Arrangement.spacedBy(Cach)){
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text("Kế hoạch",fontSize=13.sp,color=Brown);Text("${fmt(i.plannedLengthM)} m",fontSize=18.sp,fontWeight=FontWeight.Bold,color=Brown)}
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text("Chênh lệch",fontSize=13.sp,color=Brown);Text((if(i.chenhLechM>0)"+" else "−")+"${fmt(chenh)} m",fontSize=18.sp,fontWeight=FontWeight.Bold,color=Brown)}
            }
            if(i.startMarker!=null&&i.endMarker!=null)Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Column(Modifier.weight(1f).background(Bg).padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){Small("Số đầu");Heading(i.startMarker.toString())};Column(Modifier.weight(1f).background(Bg).padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){Small("Số cuối");Heading(i.endMarker.toString())}}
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

// ── Kiểm kê (đợt 6): đúng mô phỏng bản 6, màn 3, 5, 6, 8, 9, 10, 12 ──
@Composable private fun TheLoi(t:String){Text(t,color=Red,fontSize=14.sp,modifier=Modifier.fillMaxWidth().background(Color(0xFFFFF0ED),RoundedCornerShape(8.dp)).border(1.dp,Color(0xFFF3B8AE),RoundedCornerShape(8.dp)).padding(10.dp))}
@Composable private fun HuyKhongGhi(m:AppModel,t:String="Hủy, không ghi"){TextButton(onClick=m::huyNhapKK,enabled=!m.busy,modifier=Modifier.fillMaxWidth().heightIn(min=44.dp)){Text(t,color=Muted)}}
private fun tenChieu(c:Int)=if(c<0)"Nghịch (số giảm dần)" else "Thuận (số tăng dần)"
@Composable private fun KiemKeQuet(m:AppModel){
    var camera by remember{mutableStateOf(false)};val context=LocalContext.current;val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){camera=it};val kk=m.kk
    val focus=LocalFocusManager.current;var hoiGhi by remember{mutableStateOf("")}
    Frame(m,"Kiểm kê kho",footer={Primary("DÒNG TÔI ĐÃ QUÉT (${kk?.soDong?:0})",!m.busy,action=m::moDanhSachKK);Secondary(if(camera)"Dừng camera" else "Dùng camera dự phòng",!m.busy){focus.clearFocus();if(camera)camera=false else if(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)camera=true else permission.launch(Manifest.permission.CAMERA)}}){
        Panel{Row(verticalAlignment=Alignment.CenterVertically){Heading("Đợt ${kk?.maDot.orEmpty()}");Spacer(Modifier.weight(1f));Text("Đang kiểm kê",fontSize=12.sp,fontWeight=FontWeight.SemiBold,color=Color(0xFF146C43),modifier=Modifier.background(Color(0xFFE3F4EA),RoundedCornerShape(999.dp)).padding(horizontal=10.dp,vertical=4.dp))};Small("Người quét: ${m.user?.s("username").orEmpty()} · Bạn đã quét ${kk?.soLan?:0} tem, ${kk?.soDong?:0} dòng")}
        Row(Modifier.fillMaxWidth().heightIn(min=44.dp).background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).clickable(enabled=!m.busy){m.kkTungTem=!m.kkTungTem}.padding(horizontal=12.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Checkbox(m.kkTungTem,{m.kkTungTem=it},enabled=!m.busy);Column(verticalArrangement=Arrangement.spacedBy(2.dp)){Text("Quét từng tem",fontSize=15.sp,fontWeight=FontWeight.SemiBold);Small(if(m.kkTungTem)"Mỗi tem quét được tính là 1 cuộn chẵn" else "Quét 1 tem đại diện rồi nhập số cuộn đếm được")}}
        ONhapQr(m,m.kkGoTay,{m.kkGoTay=it},"cuontp;...",{m.dangGoQr=it},moSan=m.kkGoTay.isNotEmpty(),khiGo={camera=false}){if(ChuKK.phaiHoiLai(it,m.kkTungTem))hoiGhi=it.trim() else m.quetKK(it,goTay=true)}
        if(camera)NativeCamera(Modifier.fillMaxWidth().height(300.dp),onScan={camera=false;m.quetKK(it)})
        else Column(Modifier.fillMaxWidth().heightIn(min=220.dp).background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).padding(16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterVertically)){Text("▣",fontSize=64.sp,color=Blue);Text("Sẵn sàng quét QR",fontSize=18.sp,fontWeight=FontWeight.SemiBold);Text("Hướng đầu đọc vào tem và nhấn nút quét trên máy POS. Mỗi cuộn chỉ quét một tem.",fontSize=13.sp,color=Muted,textAlign=TextAlign.Center)}
    }
    // Hộp hỏi là cửa sổ riêng: chặn mọi phím cứng (trừ Back) để đầu đọc POS không tự chọn "Có".
    if(hoiGhi.isNotEmpty())AlertDialog(onDismissRequest={hoiGhi=""},modifier=Modifier.onPreviewKeyEvent{it.key!=Key.Back},title={Heading("Ghi cuộn này vào kiểm kê?")},
        text={Column(verticalArrangement=Arrangement.spacedBy(Cach)){Text(hoiGhi,fontSize=17.sp,fontWeight=FontWeight.Bold,color=Ink);Small("So từng ký tự với tem. Bấm Có là tính 1 cuộn.")}},
        confirmButton={TextButton(onClick={val q=hoiGhi;hoiGhi="";m.quetKK(q,goTay=true)},enabled=!m.busy){Text("Có",fontWeight=FontWeight.SemiBold)}},dismissButton={TextButton(onClick={hoiGhi=""}){Text("Không, sửa lại",fontWeight=FontWeight.SemiBold)}})
}
@Composable private fun KiemKeMoc(m:AppModel){
    val dt=m.kkKetQua?.doiTuong;val h=dt?.heThong;val mo=m.kkMoc;val le=m.screen=="KK-05"
    Frame(m,if(le)"Cuộn lẻ" else "Chờ xuất – đoạn cắt",footer={Secondary("Đặt lại theo số hệ thống",!m.busy,m::datLaiMocKK);Primary("LƯU SỐ THỰC TẾ",!m.busy,true,m::luuMocKK);HuyKhongGhi(m)}){
        Panel{if(le)DataLine("Mã cuộn",dt?.maCuon.orEmpty()) else DataLine("Mã đoạn",ChuKK.soKhoa(dt?.khoa.orEmpty())+(dt?.keHoach?.let{" · kế hoạch $it"}?:""));DataLine("Sản phẩm",dt?.sanPham?.ma.orEmpty());if(h?.soDau!=null && h.soCuoi!=null && h.chieuDai!=null)DataLine("Trên hệ thống",ChuKK.moc(h.soDau,h.soCuoi,h.chieuDai))}
        if(mo!=null)TheBuoc(true){
            Small("Số thực tế (sửa nếu khác):")
            Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Field("Số đầu (m)",mo.oDau(),{t->m.kkMoc=m.kkMoc?.suaDau(t)},!m.busy,number=true,modifier=Modifier.weight(1f));Field("Số cuối (m)",mo.oCuoi(),{t->m.kkMoc=m.kkMoc?.suaCuoi(t)},!m.busy,number=true,modifier=Modifier.weight(1f))}
            Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Field("Chiều dài còn (m)",mo.oDai(),{t->m.kkMoc=m.kkMoc?.suaDai(t)},!m.busy,number=true,modifier=Modifier.weight(1f));Box(Modifier.weight(1f)){Combo("Chiều",mo.chieu,listOf(1,-1),::tenChieu,!m.busy){c->m.kkMoc=m.kkMoc?.doiChieu(c)}}}
            val loi=mo.loi();if(loi.isNotEmpty())TheLoi(loi)
        }
    }
}
@Composable private fun KiemKeSoLuong(m:AppModel){
    val dt=m.kkKetQua?.doiTuong;val d=m.kkKetQua?.dong
    Frame(m,"Cuộn chẵn – nhập số lượng",footer={Primary("LƯU LẦN ĐẾM NÀY",!m.busy,true,m::luuSoCuonKK);HuyKhongGhi(m)}){
        Panel{DataLine("Sản phẩm",dt?.sanPham?.ma.orEmpty());DataLine("Quy cách","${dt?.quyCach?:0} m / cuộn");DataLine("Tem vừa quét",m.kkQr);DataLine("Trên hệ thống",dt?.heThong?.soLuong?.let{"$it cuộn"}?:"—");DataLine("Đã kiểm kê","${d?.soLuong?:0} cuộn")}
        TheBuoc(soNguyen(m.kkSoCuon)==null){
            Field("Số cuộn đếm được lần này",m.kkSoCuon,{m.kkSoCuon=it},!m.busy && m.kkLanDem?.khoa!=true,number=true)
            if(m.kkSoCuon.isNotEmpty() && soNguyen(m.kkSoCuon)==null)TheLoi("Chỉ nhận số nguyên ≥ 0.")
        }
    }
}
@Composable private fun KiemKeKhongThay(m:AppModel){
    Frame(m,"Không tìm thấy cuộn",footer={if(m.kkCach=="moi")Primary("LƯU KHAI BÁO",!m.busy,true,m::luuKhaiBaoKK);HuyKhongGhi(m,"Bỏ qua, không ghi")}){
        Panel{Heading("Tem này không có trong hệ thống");Small(m.kkQr)}
        TheBuoc(m.kkCach.isEmpty()){Combo("Chọn cách ghi",m.kkCach,listOf("","moi","cdd"),{when(it){"moi"->"Khai báo cuộn lẻ mới";"cdd"->"Ghi là chưa định danh";else->"— Chọn —"}},!m.busy){m.kkCach=it}}
        if(m.kkCach=="moi"){
            TheBuoc(m.kkSanPham==null){Field("Tìm sản phẩm (gõ mã hoặc tên)",m.kkTuKhoa,m::timSanPhamKK,!m.busy)}
            if(m.kkGoiY.isNotEmpty())Panel{m.kkGoiY.forEach{p->Text(buildAnnotatedString{withStyle(SpanStyle(fontWeight=FontWeight.Bold)){append(p.ma)};append(" · ${p.ten}")},Modifier.fillMaxWidth().clickable(enabled=!m.busy){m.chonSanPhamKK(p)}.padding(vertical=8.dp))}}
            Panel{DataLine("Mã sản phẩm",m.kkSanPham?.ma?:"—");DataLine("Tên sản phẩm",m.kkSanPham?.ten?:"—")}
            val kb=m.kkKhaiBao;val saiSo=kb.loi().isNotEmpty()
            TheBuoc(m.kkSanPham!=null && (kb.dau()==null || saiSo)){
                Row(horizontalArrangement=Arrangement.spacedBy(Cach)){Field("Số cuối (m)",kb.cuoi,{t->m.kkKhaiBao=m.kkKhaiBao.copy(cuoi=t)},!m.busy,number=true,modifier=Modifier.weight(1f),dang=CanNhap.current&&(saiSo||kb.cuoi.isBlank()));Box(Modifier.weight(1f)){Combo("Chiều",kb.chieu,listOf(1,-1),::tenChieu,!m.busy,dang=false){c->m.kkKhaiBao=m.kkKhaiBao.copy(chieu=c)}}}
                Row(horizontalArrangement=Arrangement.spacedBy(Cach),verticalAlignment=Alignment.Bottom){Field("Chiều dài dây (m)",kb.dai,{t->m.kkKhaiBao=m.kkKhaiBao.copy(dai=t)},!m.busy,number=true,modifier=Modifier.weight(1f),dang=CanNhap.current&&(saiSo||kb.dai.isBlank()));Column(Modifier.weight(1f).padding(bottom=10.dp)){Small("Số đầu (tự tính)");Text(kb.oDau(),fontSize=20.sp,fontWeight=FontWeight.SemiBold)}}
                val loi=kb.loi();if(loi.isNotEmpty())TheLoi(loi)
            }
        }
    }
    if(m.kkCach=="cdd")AlertDialog(onDismissRequest={if(!m.busy)m.kkCach=""},title={Heading("Ghi tem này là chưa định danh?")},text={Text("Chỉ lưu mã tem, người quét và giờ quét. Không có số liệu, không ảnh hưởng tồn.")},
        confirmButton={TextButton(onClick=m::ghiChuaDinhDanhKK,enabled=!m.busy){Text("Có")}},dismissButton={TextButton(onClick={m.kkCach=""},enabled=!m.busy){Text("Không")}})
}
@Composable private fun KiemKeDanhSach(m:AppModel){
    Frame(m,"Dòng tôi đã quét",footer={Primary("QUÉT TIẾP",!m.busy,action=m::quetTiepKK)}){
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(Cach)){listOf("tat_ca" to "Tất cả","chan" to "Chẵn","le" to "Lẻ","cho_xuat" to "Chờ xuất","bat_thuong" to "Bất thường").forEach{(k,t)->FilterChip(selected=m.kkLoc==k,onClick={m.kkLoc=k},label={Text(t)},enabled=!m.busy)}}
        m.kkDanhSachLoc.forEach{d->key(d.id){val h=ChuKK.dongHien(d)
            Column(Modifier.fillMaxWidth().background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).clickable(enabled=!m.busy){m.moDongKK(d)}.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(h.nhan,fontSize=11.sp,fontWeight=FontWeight.Bold,color=Color(h.mau))
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(Cach)){Column(Modifier.weight(1f)){Text(h.ten,fontWeight=FontWeight.SemiBold);Small(h.phu)};Text(h.giaTri,fontWeight=FontWeight.Bold,fontSize=16.sp)}
            }}}
    }
}
@Composable private fun DongXoa(chinh:String,phu:String,xoaDuoc:Boolean,enabled:Boolean,hoiXoa:()->Unit){Row(Modifier.fillMaxWidth().background(Color.White,RoundedCornerShape(12.dp)).border(1.dp,Line,RoundedCornerShape(12.dp)).padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(Cach)){Column(Modifier.weight(1f)){Text(chinh,fontSize=14.sp,fontWeight=FontWeight.Medium);Small(phu)};if(xoaDuoc)OutlinedButton(onClick=hoiXoa,enabled=enabled,shape=RoundedCornerShape(8.dp)){Text("Xoá KK",color=Red)}}}
@Composable private fun KiemKeChiTiet(m:AppModel){
    val c=m.kkChiTiet;var hoi by remember{mutableStateOf<Triple<String?,String?,String>?>(null)}
    Frame(m,"Chi tiết nhóm của tôi",footer={Primary("QUÉT TIẾP",!m.busy,action=m::quetTiepKK)}){
        if(c!=null){
            val d=c.dong;val soLuong=d.cheDo=="SO_LUONG";val kien=d.loai=="CHO_XUAT_CHAN"
            Panel{Heading(if(kien)"Kiện ${ChuKK.soKhoa(d.khoa)}"+(d.keHoach?.let{" · $it"}?:"") else "${d.sanPham?.ma.orEmpty()} · Lot ${d.lot.orEmpty()}");Small(if(kien)"Quy cách ${d.quyCach?:0} m" else "Quy cách ${d.quyCach?:0} m / cuộn · "+(if(soLuong)"nhập số lượng" else "quét từng tem"))
                Row(verticalAlignment=Alignment.CenterVertically){Small("Của bạn");Spacer(Modifier.weight(1f));Text(if(soLuong)"${d.soLuongToi} cuộn" else "${d.soTem} tem",fontSize=20.sp,fontWeight=FontWeight.Bold,color=Blue)}}
            Small(if(soLuong)"Các lần bạn đã nhập (mới nhất trước):" else "Các tem bạn đã quét (mới nhất trước):")
            // Phân trang 15 mục một trang (anh Bill chốt 22/12), mới nhất trước.
            val tong:Int;val trang:Int;val soTrang:Int
            if(soLuong){
                val t=Trang.cua(c.lanNhap.mapIndexed{i,l->i to l}.reversed(),m.kkTrang);tong=c.lanNhap.size;trang=t.so;soTrang=t.tong
                t.muc.forEach{(i,l)->key(l.maLan){DongXoa("Lần ${i+1} · ${l.soLuong} cuộn","Lúc ${ChuKK.gio(l.thoiGian)}"+(l.qr?.let{" · tem $it"}?:""),l.xoaDuoc,!m.busy){hoi=Triple(null,l.maLan,"Lần ${i+1} · ${l.soLuong} cuộn")}}}
                if(tong==0)Small("Bạn chưa có lần nhập nào cho nhóm này.")
            }else{
                val t=Trang.cua(c.tem.reversed(),m.kkTrang);tong=c.tem.size;trang=t.so;soTrang=t.tong
                t.muc.forEach{e->key(e.qr){DongXoa(e.qr,"Quét lúc ${ChuKK.gio(e.thoiGian)}",true,!m.busy){hoi=Triple(e.qr,null,e.qr)}}}
            }
            if(soTrang>1)Row(verticalAlignment=Alignment.CenterVertically){TextButton(onClick={m.kkTrang=trang-1},enabled=!m.busy&&trang>1){Text("‹ Trước")};Spacer(Modifier.weight(1f));Small("$trang/$soTrang · $tong");Spacer(Modifier.weight(1f));TextButton(onClick={m.kkTrang=trang+1},enabled=!m.busy&&trang<soTrang){Text("Sau ›")}}
        }
    }
    hoi?.let{h->AlertDialog(onDismissRequest={if(!m.busy)hoi=null},title={Heading("Xoá KK")},text={Column(verticalArrangement=Arrangement.spacedBy(6.dp)){Text("Nếu tiếp tục dữ liệu sẽ xoá và bạn cần quét lại?");Small(h.third)}},
        confirmButton={TextButton(onClick={hoi=null;m.xoaKK(h.first,h.second,h.third)},enabled=!m.busy){Text("Có")}},dismissButton={TextButton(onClick={hoi=null}){Text("Không")}})}
}
