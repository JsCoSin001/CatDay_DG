package vn.catday.dg

/** Preview / local validation only. Laravel remains the authority. */
object Rules {
    const val MAX = 2147483647L
    fun integer(s: String, min: Long = 1): Long? = s.takeIf { it.matches(Regex("[0-9]+")) }?.toLongOrNull()?.takeIf { it in min..MAX }
    fun marker(s: String): Long? = s.takeIf { it.matches(Regex("[0-9]+")) }?.toLongOrNull()?.takeIf { it in 0..9007199254740991L }
    fun cuts(s: String): List<Long>? {
        if (s.toByteArray(Charsets.UTF_8).size > 20000) return null
        val t = s.filterNot { it.isWhitespace() }.trimEnd(';')
        if (t.isEmpty()) return emptyList()
        val p = t.split(';'); if (p.size > 2000) return null
        val v = p.map { integer(it.removePrefix("+")) ?: return null }
        return v.takeIf { it.sum() <= MAX }
    }
    /** Bỏ dấu, không phân biệt hoa thường: gõ "ke hoach" vẫn khớp "Kế hoạch". */
    private fun khongDau(s: String): String = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase(java.util.Locale.ROOT).replace('đ', 'd')
    /** Gợi ý khi gõ: mã chứa chữ đã gõ, mã bắt đầu bằng chữ đó lên trước; còn lại giữ thứ tự gốc. Chưa gõ thì không gợi ý. */
    fun <T> goiY(danhSach: List<T>, chu: String, ma: (T) -> String): List<T> {
        val tim = khongDau(chu)
        if (tim.isEmpty()) return emptyList()
        return danhSach.filter { tim in khongDau(ma(it)) }.sortedBy { !khongDau(ma(it)).startsWith(tim) }
    }
    /** Từ khóa All ở ô tìm kế hoạch xuất: lấy toàn bộ kế hoạch còn chờ xuất. */
    fun laTatCa(chu: String): Boolean = chu.trim().equals("all", ignoreCase = true)
    /** Quét tem vào ô Lot thì chỉ lấy phần lot: cuontp;<lot>;<chiều dài>;<mã cuộn>, tem cũ là <lot>; <tên sản phẩm>. */
    fun lotTuTem(chu: String): String = chu.trim().split(';').let { if (it[0].equals("cuontp", ignoreCase = true) && it.size > 1) it[1] else it[0] }.trim()
    /** 2026-12-26 thành 26/12/2026. */
    fun ngayViet(ngay: String): String = ngay.split('-').reversed().joinToString("/")
    data class Markers(val start: Long, val end: Long, val direction: Int) {
        val remaining: Long get() = kotlin.math.abs(end - start)
        fun after(length: Long): Long? = if (length in 1..remaining) (end - direction * length).takeIf { it >= 0 } else null
    }
    fun fullMarkers(length: Long, end: Long?, direction: Int): Markers? {
        if (end == null || length <= 0 || direction !in listOf(-1,1)) return null
        val start = end - direction * length
        return if (start >= 0 && end >= 0) Markers(start,end,direction) else null
    }
    fun partialMarkers(start: Long, end: Long): Markers? = if (start >= 0 && end >= 0 && start != end) Markers(start,end,if(end>start) 1 else -1) else null
}
