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
    /** Cạnh mã QR, bằng nhau trên mọi tem (23 mm) dù mã nhiều hay ít ô. */
    const val CANH_QR=185
    /** Mép trái của ô thứ i, làm tròn theo chấm in: các ô rộng lệch nhau tối đa 1 chấm. */
    fun mepO(i:Int,soO:Int)=(i*CANH_QR/soO.toFloat()).roundToInt()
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
    /** Như haiDong, nhưng quá hai dòng thì cuối dòng hai là …. */
    fun haiDongCat(v:String,vua:(String)->Boolean):List<String>{
        haiDong(v,vua)?.let{return it}
        val tu=v.split(' ').filter{it.isNotEmpty()};fun dau(n:Int)=tu.take(n).joinToString(" ")
        val n=(tu.size-1 downTo 1).firstOrNull{vua(dau(it))}
        if(n!=null)return listOf(dau(n),catBot(tu.drop(n).joinToString(" "),vua))
        // Từ đầu tiên đã dài hơn một dòng: ngắt giữa từ.
        val c=(v.length-1 downTo 1).firstOrNull{vua(v.take(it))}?:1
        return listOf(v.take(c),catBot(v.drop(c),vua))
    }
}

/**
 * Vẽ nội dung tem thành ảnh đen trắng, 8 chấm mỗi mm. Nội dung sát cả bốn mép ảnh (anh Bill chốt 26/12): giấy đã tự có lề trắng quanh ảnh,
 * trên và dưới 5 mm (giấy 58 mm, đầu in 48 mm), trái khoảng 6 mm (từ đầu in tới vạch xé), phải theo MayInIMin.DAY_GIAY. Lề đó cũng là viền trắng bên trái cho mã QR.
 * Bố cục (anh Bill chốt 26/12 15:05): tên sản phẩm căn giữa trọn hàng trên; mã QR cạnh số mét và các dòng thông tin; khách hàng; chuỗi QR.
 */
object VeTem{
    const val RONG=720;const val CAO=384 // 90 mm × trọn bề rộng đầu in 48 mm
    /** Hai vạch ngang: trên và dưới dòng khách hàng. */
    private const val VACH1=284;private const val VACH2=338
    /** Khoảng trống dưới tên, và giữa số mét với các dòng thông tin. */
    private const val DUOI_TEN=16;private const val DUOI_MET=12
    /** Số mét cao ít nhất chừng này chấm, thiếu chỗ thì các dòng thông tin nhỏ chữ trước. */
    private const val MET_CAO=55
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
        val b=Rect()

        // Tên sản phẩm căn giữa tem: một dòng cỡ 46 tới 34, không vừa thì hai dòng cỡ 34, quá hai dòng thì ….
        val mot=vua(t.ten,DAM,46,34,RONG);val motDong=mot.measureText(t.ten)<=RONG
        val pTen=if(motDong)mot else but(DAM,34);val ten=if(motDong)listOf(t.ten) else QuyTacTem.haiDongCat(t.ten){pTen.measureText(it)<=RONG}
        pTen.getTextBounds(ten[0],0,ten[0].length,b);var day=-b.top
        ten.forEachIndexed{i,s->if(i>0)day+=(pTen.textSize*1.12f).roundToInt();c.drawText(s,((RONG-pTen.measureText(s))/2).roundToInt().toFloat(),day.toFloat(),pTen)}
        ten.last().let{pTen.getTextBounds(it,0,it.length,b)};val duoiTen=day+maxOf(b.bottom,4)

        // Mã QR giữa tên và vạch 1, phần trống phía trên nhiều hơn vì chữ sát mã khó quét hơn.
        val o=QuyTacTem.oQr(t.qr);val canh=QuyTacTem.CANH_QR;fun mep(i:Int)=QuyTacTem.mepO(i,o.size)
        val yQr=VACH1-canh-maxOf(8,((VACH1-duoiTen-canh)*0.3f).roundToInt())
        o.forEachIndexed{y,hang->hang.forEachIndexed{x,den1->if(den1)c.drawRect(mep(x).toFloat(),(yQr+mep(y)).toFloat(),mep(x+1).toFloat(),(yQr+mep(y+1)).toFloat(),den)}}
        val x=canh+28;val rong=RONG-x

        // Số mét và các dòng thông tin chia nhau phần bên phải.
        val tren=duoiTen+DUOI_TEN;val duoi=VACH1-6;val dai="${t.dai} m";val n=t.dong.size
        fun choMet(co:Int)=duoi-tren-(n*co*1.22f).roundToInt()-DUOI_MET
        val coChu=(36 downTo 26).firstOrNull{choMet(it)>=MET_CAO}?:26
        val pDai=(100 downTo 30).map{but(DAM,it)}.let{l->l.firstOrNull{p->p.getTextBounds(dai,0,dai.length,b);p.measureText(dai)<=rong && b.height()<=choMet(coChu)}?:l.last()}
        pDai.getTextBounds(dai,0,dai.length,b);c.drawText(dai,(x-b.left).toFloat(),(tren-b.top).toFloat(),pDai)
        val trenDong=tren+b.height()+DUOI_MET;val buocDong=(duoi-trenDong).toFloat()/maxOf(n,1)

        // Nội dung dài thì nhỏ chữ trước, vẫn không vừa mới bỏ bớt cuối; riêng Lot không bao giờ bị cắt bớt.
        val nhan=but(Typeface.SANS_SERIF,maxOf(20,coChu*6/10));val leChu=((t.dong.maxOfOrNull{nhan.measureText(it.first)}?:0f)+14).toInt();val rongChu=rong-leChu
        t.dong.forEachIndexed{i,(tenDong,chu)->
            val p=vua(chu,DAM,coChu,if(tenDong==TemCuonDayBuilder.LOT)10 else 20,rongChu)
            val v=if(tenDong==TemCuonDayBuilder.LOT)chu else QuyTacTem.catBot(chu){p.measureText(it)<=rongChu}
            // Cùng một đường chân chữ cho cả hàng, tính theo cỡ chữ đầy đủ.
            val chan=(trenDong+i*buocDong+(buocDong+coChu*0.72f)/2).roundToInt().toFloat()
            c.drawText(tenDong,x.toFloat(),chan,nhan);c.drawText(v,(x+leChu).toFloat(),chan,p)
        }

        val phai=RONG.toFloat()
        if(t.loai==LoaiTem.DOAN_CAT){
            c.drawRect(0f,VACH1.toFloat(),phai,VACH1+2f,den);c.drawRect(0f,VACH2.toFloat(),phai,VACH2+2f,den)
            val pn=but(Typeface.SANS_SERIF,22);c.giua("Khách hàng:",0f,VACH1+2,VACH2,pn)
            val xk=pn.measureText("Khách hàng:")+10;val cho=RONG-xk
            c.giua(QuyTacTem.catBot(t.khach){pn.measureText(it)<=cho},xk,VACH1+2,VACH2,pn)
        }else{
            c.drawRect(0f,VACH1.toFloat(),phai,VACH2+2f,den)
            val p=but(DAM,34).apply{color=Color.WHITE};val s="CUỘN CÒN LẠI";c.giua(s,(RONG-p.measureText(s))/2,VACH1,VACH2+2,p)
        }

        // Chuỗi QR để gõ tay khi không quét được: một dòng, dài quá thì hai dòng, không bao giờ cắt bớt.
        val p1=vua(t.qr,DEU,28,17,RONG)
        /** Phần mực thấp nhất chạm mép dưới. */
        fun sat(v:String,duoiCung:Int,p:Paint){p.getTextBounds(v,0,v.length,b);c.drawText(v,0f,(duoiCung-b.bottom).toFloat(),p)}
        if(p1.measureText(t.qr)<=RONG)sat(t.qr,CAO,p1)
        else{val hai=QuyTacTem.tachDoi(t.qr);val p=hai.map{vua(it,DEU,18,6,RONG)}.minByOrNull{it.textSize}!!;sat(hai[0],CAO-20,p);sat(hai[1],CAO,p)}
        return anh
    }
    /** Giấy ra theo cạnh 90 mm nên ảnh gửi máy in là ảnh đứng 384 × 720. */
    fun xoay(anh:Bitmap):Bitmap=Bitmap.createBitmap(anh,0,0,anh.width,anh.height,Matrix().apply{postRotate(90f)},false)
}
