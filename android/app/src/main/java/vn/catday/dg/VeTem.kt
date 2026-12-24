package vn.catday.dg

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlin.math.abs
import kotlin.math.roundToInt

/** Quy tắc chữ và mã QR của tem, không dùng tới màn hình nên kiểm thử được trên máy tính. */
object QuyTacTem{
    /** Ma trận QR mức sửa lỗi M, true là ô đen. */
    fun oQr(chuoi:String):Array<BooleanArray>{
        val goiY=if(chuoi.all{it.code<128})emptyMap() else mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
        val m=Encoder.encode(chuoi,ErrorCorrectionLevel.M,goiY).matrix
        return Array(m.height){y->BooleanArray(m.width){x->m.get(x,y).toInt()==1}}
    }
    /** Số chấm mỗi ô: 7, mã dày thì nhỏ dần cho vừa chỗ trên vạch khách hàng. */
    fun coO(soO:Int)=if(soO<=33)7 else minOf(6,260/soO)
    /** Tách chuỗi QR thành hai dòng gần bằng nhau, sau dấu chấm phẩy nếu có. */
    fun tachDoi(v:String):List<String>{
        val i=v.indices.filter{v[it]==';' && it<v.length-1}.minByOrNull{abs(2*(it+1)-v.length)}?.plus(1)?:((v.length+1)/2)
        return listOf(v.take(i),v.drop(i))
    }
    /** Quá rộng thì bỏ bớt cuối và thêm …; vua cho biết chuỗi có vừa chỗ không. */
    fun catBot(v:String,vua:(String)->Boolean):String{
        if(vua(v))return v
        var s=v
        while(s.isNotEmpty() && !vua(s.trimEnd()+"…"))s=s.dropLast(1)
        return s.trimEnd()+"…"
    }
    /** Xếp từ vào tối đa hai dòng; null nếu không vừa. */
    fun haiDong(v:String,vua:(String)->Boolean):List<String>?{
        val ra=mutableListOf("")
        v.split(' ').filter{it.isNotEmpty()}.forEach{tu->val noi=(ra.last()+" "+tu).trim();if(ra.last().isEmpty() || vua(noi))ra[ra.lastIndex]=noi else ra+=tu}
        return ra.takeIf{it.size<=2 && it.all(vua)}
    }
}

/** Vẽ tem 100 × 50 mm thành ảnh đen trắng, 8 chấm mỗi mm. Vị trí và cỡ chữ theo spec mục 5. */
object VeTem{
    const val RONG=800;const val CAO=384 // cạnh 50 mm chỉ in được 48 mm
    private val DAM:Typeface=Typeface.create(Typeface.SANS_SERIF,Typeface.BOLD)
    private val DEU:Typeface=Typeface.create(Typeface.MONOSPACE,Typeface.BOLD)
    private fun but(kieu:Typeface,co:Int)=Paint().apply{typeface=kieu;textSize=co.toFloat();color=Color.BLACK;isAntiAlias=false;isSubpixelText=false}
    /** Cỡ lớn nhất từ lon tới nho mà chữ vừa rộng; không cỡ nào vừa thì trả nho. */
    private fun vua(v:String,kieu:Typeface,lon:Int,nho:Int,rong:Int)=(lon downTo nho).map{but(kieu,it)}.let{l->l.firstOrNull{it.measureText(v)<=rong}?:l.last()}
    /** Đặt phần mực của chữ vào chính giữa tren..duoi. */
    private fun Canvas.giua(v:String,x:Float,tren:Int,duoi:Int,p:Paint){val b=Rect();p.getTextBounds(v,0,v.length,b);drawText(v,x,((tren+duoi-b.top-b.bottom)/2f).roundToInt().toFloat(),p)}

    fun ve(t:LabelPayload):Bitmap{
        val anh=Bitmap.createBitmap(RONG,CAO,Bitmap.Config.ARGB_8888);val c=Canvas(anh);c.drawColor(Color.WHITE)
        val den=Paint().apply{color=Color.BLACK;isAntiAlias=false}
        val o=QuyTacTem.oQr(t.qr);val k=QuyTacTem.coO(o.size)
        o.forEachIndexed{y,hang->hang.forEachIndexed{x,b->if(b)c.drawRect(24f+x*k,28f+y*k,24f+(x+1)*k,28f+(y+1)*k,den)}}
        val x=24+o.size*k+28;val rong=RONG-x-10

        // Tên sản phẩm: tối đa hai dòng, dài thì nhỏ dần.
        var co=32;var dong=QuyTacTem.haiDong(t.ten){but(DAM,co).measureText(it)<=rong}
        while(dong==null && co>16){co--;dong=QuyTacTem.haiDong(t.ten){but(DAM,co).measureText(it)<=rong}}
        val pTen=but(DAM,co)
        if(dong==null)dong=QuyTacTem.tachDoi(t.ten).map{s->QuyTacTem.catBot(s){pTen.measureText(it)<=rong}}
        val buoc=(co*1.12f).roundToInt();var day=18-pTen.ascent()
        dong.forEachIndexed{i,s->if(i>0)day+=buoc;c.drawText(s,x.toFloat(),day.roundToInt().toFloat(),pTen)}
        val b=Rect();dong.last().let{pTen.getTextBounds(it,0,it.length,b)};val duoiTen=day.roundToInt()+b.bottom

        // Bốn dòng thông tin; Lot không bao giờ bị cắt bớt, chỉ nhỏ chữ.
        val nhan=but(Typeface.SANS_SERIF,20);var trenMoc=0
        val leChu=t.dong.maxOf{nhan.measureText(it.first)}.toInt().plus(12).coerceAtLeast(104);val rongChu=rong-leChu
        t.dong.forEachIndexed{i,(ten,chu)->
            val p=if(ten==TemCuonDayBuilder.LOT)vua(chu,DAM,24,10,rongChu) else but(DAM,24)
            val v=if(ten==TemCuonDayBuilder.LOT)chu else QuyTacTem.catBot(chu){p.measureText(it)<=rongChu}
            val chan=(154+i*33-but(DAM,24).ascent()).roundToInt().toFloat()
            c.drawText(ten,x.toFloat(),chan,nhan);c.drawText(v,(x+leChu).toFloat(),chan,p)
            if(i==0){p.getTextBounds(v,0,v.length,b);trenMoc=chan.roundToInt()+b.top}
        }
        val dai="${t.dai} m";c.giua(dai,x.toFloat(),duoiTen,trenMoc,vua(dai,DAM,if(trenMoc-duoiTen>80)60 else 52,30,rong))

        if(t.loai==LoaiTem.DOAN_CAT){
            c.drawRect(8f,296f,792f,298f,den);c.drawRect(8f,340f,792f,342f,den)
            val pn=but(Typeface.SANS_SERIF,22);val pk=but(DAM,26);c.giua("Khách hàng:",12f,298,340,pn)
            val xk=12+pn.measureText("Khách hàng:")+10;c.giua(QuyTacTem.catBot(t.khach){pk.measureText(it)<=RONG-12-xk},xk,298,340,pk)
        }else{
            c.drawRect(8f,296f,792f,342f,den)
            val p=but(DAM,28).apply{color=Color.WHITE};val s="CUỘN CÒN LẠI";c.giua(s,(RONG-p.measureText(s))/2,296,342,p)
        }

        // Chuỗi QR để gõ tay khi không quét được: một dòng, dài quá thì hai dòng, không bao giờ cắt bớt.
        val p1=vua(t.qr,DEU,26,17,776)
        if(p1.measureText(t.qr)<=776)c.giua(t.qr,12f,342,CAO,p1)
        else{val hai=QuyTacTem.tachDoi(t.qr);val p=hai.map{vua(it,DEU,17,6,776)}.minByOrNull{it.textSize}!!;c.giua(hai[0],12f,344,364,p);c.giua(hai[1],12f,364,CAO,p)}
        return anh
    }
    /** Giấy ra theo cạnh 100 mm nên ảnh gửi máy in là ảnh đứng 384 × 800. */
    fun xoay(anh:Bitmap):Bitmap=Bitmap.createBitmap(anh,0,0,anh.width,anh.height,Matrix().apply{postRotate(90f)},false)
}
