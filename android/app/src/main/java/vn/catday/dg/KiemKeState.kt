package vn.catday.dg

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Mức thông báo nổi (mô phỏng kiểm kê bản 6): xanh lá 1,5 giây; cam, đỏ và xanh dương (kế hoạch mới) 3 giây. */
enum class MucBao { OK, CANH, LOI, TIN }
data class BaoKK(val muc:MucBao,val tieuDe:String,val noiDung:String)

private const val SO_LON_NHAT=2147483647L
/** Chỉ nhận chuỗi chữ số, giá trị không vượt giới hạn cột INTEGER của bảng kiểm kê. */
internal fun soNguyen(t:String):Long?=if(t.isNotEmpty() && t.all{it in '0'..'9'})t.toLongOrNull()?.takeIf{it<=SO_LON_NHAT} else null

/**
 * Bốn ô số thực tế của màn 5 và 6, đúng quy tắc mô phỏng: số cuối = số đầu + chiều × chiều dài.
 * Sửa số đầu giữ chiều dài và chiều; sửa số cuối tính lại số đầu; sửa chiều dài giữ số đầu; đổi chiều tính lại số cuối.
 * Ô đang gõ giữ nguyên chuỗi người dùng gõ (raw) để báo lỗi mà không mất chữ.
 */
data class MocNhap(val dau:Long,val dai:Long,val chieu:Int,val raw:Pair<String,String>?=null) {
    val cuoi get()=dau+chieu*dai
    private fun o(k:String,v:Long)=raw?.takeIf{it.first==k}?.second?:v.toString()
    fun oDau()=o("dau",dau)
    fun oCuoi()=o("cuoi",cuoi)
    fun oDai()=o("dai",dai)
    fun suaDau(t:String)=soNguyen(t).let{n->if(n==null)copy(raw="dau" to t) else copy(dau=n,raw="dau" to t)}
    fun suaCuoi(t:String)=soNguyen(t).let{n->if(n==null)copy(raw="cuoi" to t) else copy(dau=n-chieu*dai,raw="cuoi" to t)}
    fun suaDai(t:String)=soNguyen(t).let{n->if(n==null)copy(raw="dai" to t) else copy(dai=n,raw="dai" to t)}
    fun doiChieu(c:Int)=copy(chieu=if(c<0)-1 else 1,raw=null)
    fun loi():String=when{
        raw!=null && soNguyen(raw.second)==null->"Chỉ nhận số nguyên ≥ 0. Nhập lại."
        dai==0L->"Số đầu bằng số cuối ($dau = $cuoi) là lỗi thao tác. Nhập lại."
        dau<0 || cuoi<0 || dau>SO_LON_NHAT || cuoi>SO_LON_NHAT->"Số đầu hoặc số cuối tính ra bị âm ($dau → $cuoi). Nhập lại."
        else->""
    }
    fun loiKhiLuu():String=loi().ifEmpty{if(kotlin.math.abs(cuoi-dau)!=dai || Integer.signum((cuoi-dau).toInt().coerceIn(-1,1))!=chieu)"Số đầu, số cuối, chiều dài và chiều không khớp nhau. Kiểm tra lại." else ""}
    companion object {
        /** Mở màn từ mốc hệ thống hoặc số đã lưu: chiều theo dấu cuối − đầu (bằng nhau thì Thuận). */
        fun tu(dau:Long,cuoi:Long,dai:Long)=MocNhap(dau,dai,if(cuoi<dau)-1 else 1)
    }
}

/** Màn 12, khai báo cuộn lẻ mới: nhập số cuối, chiều, chiều dài; số đầu tự tính = cuối − chiều × dài. */
data class KhaiBaoMoi(val cuoi:String="",val dai:String="",val chieu:Int=1) {
    fun dau():Long?{val c=soNguyen(cuoi)?:return null;val d=soNguyen(dai)?:return null;return c-chieu*d}
    fun loi():String{
        val c=soNguyen(cuoi);val d=soNguyen(dai);val a=dau()
        return when{
            (cuoi!="" && c==null) || (dai!="" && d==null)->"Chỉ nhận số nguyên ≥ 0. Nhập lại."
            d==0L->"Số đầu bằng số cuối (chiều dài 0) là lỗi thao tác. Nhập lại."
            a!=null && (a<0 || a>SO_LON_NHAT)->"Số đầu tính ra bị âm ($a). Nhập lại."
            else->""
        }
    }
    fun oDau()=dau()?.takeIf{loi().isEmpty()}?.toString()?:"—"
    fun loiKhiLuu(daChonSanPham:Boolean)=when{
        !daChonSanPham->"Chưa chọn sản phẩm trong danh sách gợi ý."
        loi().isNotEmpty()->loi()
        dau()==null->"Chưa nhập đủ số cuối và chiều dài dây."
        else->""
    }
}

/**
 * Một lần đếm ở màn 10. Đã gửi mà chưa biết kết quả thì khóa số đã gửi: lưu lại gửi đúng số đó với cùng mã lần,
 * để máy chủ có thể đã ghi vẫn không cộng hai lần và thông báo không nói một số khác số đã lưu.
 */
data class LanDem(val maLan:String,val soDaGui:Long?=null) {
    val khoa get()=soDaGui!=null
    fun soGui(t:String):Long?=soDaGui?:soNguyen(t)
    fun daGui(n:Long)=copy(soDaGui=n)
}

/** Một trang của danh sách màn 9 (anh Bill chốt 22/12: 15 mục một trang); số trang ngoài khoảng thì kẹp lại. */
data class Trang<T>(val muc:List<T>,val so:Int,val tong:Int) {
    companion object {
        const val CO=15
        fun <T> cua(ds:List<T>,so:Int):Trang<T>{val tong=maxOf(1,(ds.size+CO-1)/CO);val s=so.coerceIn(1,tong);return Trang(ds.drop((s-1)*CO).take(CO),s,tong)}
    }
}

data class TrangThaiKK(val coKiemKe:Boolean,val coQuyen:Boolean,val dotId:Long?,val maDot:String,val batDau:String,val soDong:Int,val soLan:Int)
data class SanPhamKK(val id:Long,val ma:String,val ten:String)
data class HeThongKK(val soLuong:Long?,val soDau:Long?,val soCuoi:Long?,val chieuDai:Long?)
data class DoiTuongKK(val loai:String,val khoa:String,val sanPham:SanPhamKK?,val lot:String?,val quyCach:Long?,val maCuon:String?,val daXuat:Boolean,val keHoach:String?,val xuatBoi:String?,val xuatLuc:String?,val heThong:HeThongKK?)
data class DongKK(val id:Long,val loai:String,val khoa:String,val sanPham:SanPhamKK?,val lot:String?,val quyCach:Long?,val maCuon:String?,val cheDo:String?,val soLuong:Long?,val soDau:Long?,val soCuoi:Long?,val chieuDai:Long?,
                  val batThuong:Boolean,val daXuat:Boolean,val keHoach:String?,val qr:String?,val soTem:Int,val soLuongToi:Long,val soLanNhap:Int,val thoiGian:String?)
data class KetQuaKK(val ketQua:String,val muc:MucBao,val thongBao:String,val man:String?,val doiTuong:DoiTuongKK?,val dong:DongKK?,val nguoi:String?,val thoiGian:String?)
data class TemKK(val qr:String,val thoiGian:String?)
data class LanNhapKK(val maLan:String,val soLuong:Long,val thoiGian:String?,val qr:String?,val xoaDuoc:Boolean)
data class ChiTietKK(val dong:DongKK,val tem:List<TemKK>,val lanNhap:List<LanNhapKK>)

/** Đọc phản hồi máy chủ kiểm kê. Thiếu trường hoặc sai kiểu → IllegalArgumentException, không hiện số sai. */
object DocKK {
    private val LOAI=setOf("CUON_CHAN","CUON_LE","CHO_XUAT_CHAN","CHO_XUAT_LE","CHUA_DINH_DANH","KHONG_TIM_THAY")
    private val KET_QUA=setOf("DA_GHI","DA_QUET","NGUOI_KHAC_DA_QUET","CAN_NHAP","DA_XOA","DA_XOA_TRUOC")
    private val MAN=setOf("CUON_LE","CHO_XUAT_LE","CUON_CHAN_SO_LUONG","KHONG_TIM_THAY")
    private fun JSONObject.can(k:String){require(has(k)){"Phản hồi kiểm kê thiếu \"$k\". Cập nhật máy chủ hoặc ứng dụng."}}
    private fun <T> JSONObject.lay(k:String,f:JSONObject.(String)->T):T{can(k);return try{f(k)}catch(e:Exception){throw IllegalArgumentException("Phản hồi kiểm kê sai kiểu \"$k\".")}}
    private fun JSONObject.chu(k:String)=lay(k){val v=get(it);require(v is String);v as String}
    private fun JSONObject.chuNull(k:String)=lay(k){if(isNull(it))null else {val v=get(it);require(v is String);v as String}}
    private fun JSONObject.so(k:String)=lay(k){val v=get(it);require(v is Int || v is Long);(v as Number).toLong()}
    private fun JSONObject.soNull(k:String)=lay(k){if(isNull(it))null else {val v=get(it);require(v is Int || v is Long);(v as Number).toLong()}}
    private fun JSONObject.dung(k:String)=lay(k){val v=get(it);require(v is Boolean);v as Boolean}
    private fun JSONObject.con(k:String)=lay(k){getJSONObject(it)}
    private fun JSONObject.conNull(k:String)=lay(k){if(isNull(it))null else getJSONObject(it)}
    private fun JSONObject.mang(k:String)=lay(k){getJSONArray(it)}.let{a->(0 until a.length()).map{i->a.getJSONObject(i)}}
    private fun sanPham(j:JSONObject?)=j?.let{SanPhamKK(it.so("id"),it.chu("ma"),it.chu("ten"))}
    fun trangThai(j:JSONObject):TrangThaiKK{
        val co=j.dung("co_kiem_ke");val quyen=j.dung("co_quyen");val dot=j.conNull("dot");val toi=j.conNull("cua_toi")
        require(!co || dot!=null){"Phản hồi kiểm kê thiếu đợt đang kiểm kê."}
        return TrangThaiKK(co,quyen,dot?.so("id"),dot?.chu("ma_dot").orEmpty(),dot?.chu("bat_dau").orEmpty(),toi?.so("so_dong")?.toInt()?:0,toi?.so("so_lan")?.toInt()?:0)
    }
    private fun heThong(j:JSONObject?)=j?.let{HeThongKK(if(it.has("so_luong"))it.soNull("so_luong") else null,if(it.has("so_dau"))it.soNull("so_dau") else null,if(it.has("so_cuoi"))it.soNull("so_cuoi") else null,if(it.has("chieu_dai"))it.soNull("chieu_dai") else null)}
    fun doiTuong(j:JSONObject):DoiTuongKK{
        val loai=j.chu("loai");require(loai in LOAI){"Loại kiểm kê không hợp lệ: $loai."}
        return DoiTuongKK(loai,j.chu("khoa"),sanPham(j.conNull("san_pham")),j.chuNull("lot"),j.soNull("quy_cach"),j.chuNull("ma_cuon"),j.dung("da_xuat"),j.chuNull("ke_hoach"),j.chuNull("xuat_boi"),j.chuNull("xuat_luc"),heThong(j.conNull("he_thong")))
    }
    fun dong(j:JSONObject):DongKK{
        val loai=j.chu("loai");require(loai in LOAI){"Loại kiểm kê không hợp lệ: $loai."};val t=j.con("cua_toi")
        return DongKK(j.so("id"),loai,j.chu("khoa"),sanPham(j.conNull("san_pham")),j.chuNull("lot"),j.soNull("quy_cach"),j.chuNull("ma_cuon"),j.chuNull("che_do"),j.soNull("so_luong_thuc_te"),j.soNull("so_dau"),j.soNull("so_cuoi"),j.soNull("chieu_dai"),
            j.dung("bat_thuong"),j.dung("da_xuat"),j.chuNull("ke_hoach"),j.chuNull("qr"),t.so("so_tem").toInt(),t.so("so_luong"),t.so("so_lan_nhap").toInt(),t.chuNull("thoi_gian"))
    }
    fun ketQua(j:JSONObject):KetQuaKK{
        val k=j.chu("ket_qua");require(k in KET_QUA){"Kết quả kiểm kê không hợp lệ: $k."}
        val muc=when(j.chu("muc")){"ok"->MucBao.OK;"canh"->MucBao.CANH;"loi"->MucBao.LOI;else->throw IllegalArgumentException("Mức thông báo không hợp lệ.")}
        val dong=if(j.has("dong"))j.conNull("dong")?.let(::dong) else null
        val dt=if(j.has("doi_tuong"))doiTuong(j.con("doi_tuong")) else null
        var man:String?=null;var nguoi:String?=null;var gio:String?=null
        when(k){
            "DA_GHI","DA_QUET"->require(dong!=null){"Phản hồi kiểm kê thiếu dòng đã ghi."}
            "NGUOI_KHAC_DA_QUET"->{nguoi=j.chu("nguoi");gio=j.chuNull("thoi_gian")}
            "CAN_NHAP"->{
                man=j.chu("man");require(man in MAN && dt!=null && j.has("dong")){"Phản hồi kiểm kê thiếu màn nhập."}
                if(man=="CUON_LE" || man=="CHO_XUAT_LE")require(dt.heThong?.soDau!=null && dt.heThong.soCuoi!=null && dt.heThong.chieuDai!=null){"Phản hồi kiểm kê thiếu số hệ thống."}
            }
        }
        return KetQuaKK(k,muc,j.chu("thong_bao"),man,dt,dong,nguoi,gio)
    }
    fun danhSach(j:JSONObject)=j.mang("dong").map(::dong)
    fun sanPhamList(j:JSONObject)=j.mang("san_pham").map{sanPham(it)!!}
    fun chiTiet(j:JSONObject)=ChiTietKK(dong(j.con("dong")),j.mang("tem").map{TemKK(it.chu("qr"),it.chuNull("thoi_gian"))},
        j.mang("lan_nhap").map{LanNhapKK(it.chu("ma_lan"),it.so("so_luong"),it.chuNull("thoi_gian"),if(it.has("qr"))it.chuNull("qr") else null,it.dung("xoa_duoc"))})
}

/** Một dòng màn 8: nhãn loại, màu nhãn (ARGB), tên, dòng phụ, số của tôi. */
data class DongHien(val nhan:String,val mau:Long,val ten:String,val phu:String,val giaTri:String)

/** Dựng chữ đúng như mô phỏng bản 6. */
object ChuKK {
    fun gio(utc:String?,zone:ZoneId=ZoneId.systemDefault()):String=try{Instant.parse(utc).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))}catch(_:Exception){""}
    fun ngay(utc:String?,zone:ZoneId=ZoneId.systemDefault()):String=try{Instant.parse(utc).atZone(zone).format(DateTimeFormatter.ofPattern("dd/MM"))}catch(_:Exception){""}
    fun moc(dau:Long,cuoi:Long,dai:Long)="$dau → $cuoi · $dai m · ${if(cuoi<dau)"Nghịch" else "Thuận"}"
    fun loiSoCuon(t:String):String?=when{t.isEmpty()->"Chưa nhập số cuộn đếm được lần này.";soNguyen(t)==null->"Chỉ nhận số nguyên ≥ 0.";else->null}
    /** Số sau dấu ":" của khóa, ví dụ "CXC:42" → "42". */
    fun soKhoa(khoa:String)=khoa.substringAfter(':')
    /** Mã tem dài rút gọn như mô phỏng: "cuontp;264814;750;…". */
    fun rutGon(qr:String):String{val p=qr.split(';');return if(p.size>=4 && p[3].isNotEmpty())p.take(3).joinToString(";")+";…" else if(qr.length>28)qr.take(28)+"…" else qr}
    private fun tenChoXuat(loai:String,khoa:String,keHoach:String?)=(if(loai=="CHO_XUAT_CHAN")"Kiện " else "Đoạn ")+soKhoa(khoa)+(keHoach?.let{" · $it"}?:"")
    fun baoQuet(k:KetQuaKK,zone:ZoneId=ZoneId.systemDefault()):BaoKK{
        val d=k.dong;val t=k.doiTuong
        return when(k.ketQua){
            "NGUOI_KHAC_DA_QUET"->BaoKK(MucBao.CANH,"Cuộn này đã được ${k.nguoi} quét",gio(k.thoiGian,zone).let{if(it.isEmpty())"Không tính thêm lần nữa." else "Lúc $it. Không tính thêm lần nữa."})
            "DA_GHI"->when{
                d==null->BaoKK(k.muc,k.thongBao,"")
                d.daXuat || t?.daXuat==true->BaoKK(MucBao.CANH,"Kiện này đã xuất kho",tenChoXuat(d.loai,d.khoa,null)+(t?.xuatLuc?.let{" xuất ${ngay(it,zone)}"}?:"")+(t?.xuatBoi?.let{" bởi $it"}?:"")+". Đã ghi dòng bất thường, không cộng vào tồn.")
                d.loai=="CUON_CHAN"->BaoKK(MucBao.OK,"Đã ghi cuộn chẵn","${d.sanPham?.ma.orEmpty()} · Lot ${d.lot.orEmpty()} · ${d.quyCach?:0} m · nhóm có ${d.soLuong?:0} tem")
                d.loai=="CHO_XUAT_CHAN"->BaoKK(MucBao.OK,"Đã ghi kiện lấy nguyên",tenChoXuat(d.loai,d.khoa,d.keHoach)+" · ${d.sanPham?.ma.orEmpty()} · ${d.quyCach?:0} m · ${d.soLuong?:0} kiện")
                else->BaoKK(k.muc,k.thongBao,"")
            }
            else->BaoKK(k.muc,k.thongBao,"")
        }
    }
    /** Không biết lần ghi đã lưu hay chưa: mất mạng (status null), lỗi máy chủ 5xx, phản hồi hỏng. */
    fun chuaBiet(status:Int?,code:String)=status==null || status>=500 || code=="BAD_RESPONSE"
    /** Thông báo đỏ cho lỗi ghi; phần tử thứ hai = phải về màn chính (đợt đã đóng). */
    fun baoLoi(status:Int?,code:String,message:String,qr:String,maDot:String,tieuDe:String="Lưu thất bại"):Pair<BaoKK,Boolean> = when{
        chuaBiet(status,code)->BaoKK(MucBao.LOI,"Chưa biết đã lưu hay chưa","Quét lại tem để kiểm tra.") to false
        code=="KIEM_KE_DOT_DONG"->BaoKK(MucBao.LOI,"Đợt $maDot đã được duyệt","Không ghi thêm được. Lần quét vừa rồi không được lưu.") to true
        code=="KIEM_KE_MA_KHONG_RIENG" && !qr.contains(';')->BaoKK(MucBao.LOI,"Không ghi được: mã không phân biệt từng cuộn","$qr là mã Bin. Bỏ tích \"Quét từng tem\" để nhập số lượng.") to false
        code=="KIEM_KE_MA_KHONG_RIENG"->BaoKK(MucBao.LOI,"Không ghi được: mã không phân biệt từng cuộn",message) to false
        else->BaoKK(MucBao.LOI,tieuDe,message) to false
    }
    /** Mã gõ tay sẽ được ghi ngay, không qua màn nhập: phải hỏi lại, vì máy chủ không kiểm phần riêng của từng cuộn trên tem cuontp. */
    fun phaiHoiLai(qr:String,tungTem:Boolean):Boolean{val p=qr.trim().split(';');return tungTem && p[0].trim().equals("cuontp",true) && p.getOrNull(3)?.isNotBlank()==true}
    private fun mocPhu(d:DongKK)=if(d.soDau!=null && d.soCuoi!=null)"Mốc ${d.soDau} → ${d.soCuoi}"+(if(d.soCuoi<d.soDau)" · giảm" else "") else ""
    fun dongHien(d:DongKK):DongHien{
        val ten=d.sanPham?.ma.orEmpty()
        val (nhan,mau)=when{
            d.batThuong->"BẤT THƯỜNG" to 0xFFB42318
            d.loai=="CUON_CHAN"->"CUỘN CHẴN" to 0xFF0D6EFD
            d.loai=="CUON_LE"->"CUỘN LẺ" to 0xFF146C43
            d.loai=="CHO_XUAT_LE"->"CHỜ XUẤT – ĐOẠN CẮT" to 0xFF8A4B00
            else->"CHỜ XUẤT – LẤY NGUYÊN" to 0xFF8A4B00
        }
        return when(d.loai){
            "CUON_CHAN"->if(d.cheDo=="SO_LUONG")DongHien(nhan,mau,"$ten · Lot ${d.lot.orEmpty()}","Quy cách ${d.quyCach?:0} m · bạn nhập ${d.soLanNhap} lần","${d.soLuongToi} cuộn")
                else DongHien(nhan,mau,"$ten · Lot ${d.lot.orEmpty()}","Quy cách ${d.quyCach?:0} m · quét từng tem","${d.soTem} cuộn")
            "CUON_LE"->DongHien(nhan,mau,d.maCuon?:rutGon(d.qr.orEmpty()),(if(d.maCuon==null)"Cuộn lẻ mới · " else "")+mocPhu(d)+(if(ten.isNotEmpty() && d.maCuon==null)" · $ten" else ""),"${d.chieuDai?:0} m")
            "CHO_XUAT_LE"->DongHien(nhan,mau,tenChoXuat(d.loai,d.khoa,d.keHoach),listOf(mocPhu(d),if(d.daXuat)"đã xuất kho" else "").filter{it.isNotEmpty()}.joinToString(" · "),if(d.daXuat)"—" else "${d.chieuDai?:0} m")
            "CHO_XUAT_CHAN"->DongHien(nhan,mau,tenChoXuat(d.loai,d.khoa,d.keHoach),"Quy cách ${d.quyCach?:0} m"+(if(d.daXuat)" · đã xuất kho" else ""),if(d.daXuat)"—" else "${d.soLuong?:0} kiện")
            else->DongHien(nhan,mau,rutGon(d.qr?:d.khoa.removePrefix("QR:")),"Chưa định danh","—")
        }
    }
}
