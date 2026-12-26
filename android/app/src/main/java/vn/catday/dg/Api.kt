package vn.catday.dg

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.json.JSONArray
import java.io.IOException
import java.util.concurrent.TimeUnit

fun obj(vararg values: Pair<String, Any?>): JSONObject = JSONObject().apply { values.forEach { (k,v) -> put(k,v ?: JSONObject.NULL) } }
fun JSONObject.s(k: String): String = if (isNull(k)) "" else optString(k, "")
fun JSONObject.o(k: String): JSONObject = getJSONObject(k)
fun JSONObject.items(k: String): List<JSONObject> = optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
fun List<JSONObject>.json(): JSONArray = JSONArray().apply { this@json.forEach { put(it) } }
class ApiError(val status: Int, val code: String, message: String, val writeOutcome:String=""): IOException(message)

/** Native HTTP client. In-memory session cookie, no WebView, no automatic write retries. */
class Api(endpoint: String) {
    val base = endpoint.trimEnd('/')
    private val root by lazy { base.toHttpUrl().also { require(it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null) } }
    private val cookies = mutableListOf<Cookie>()
    @Volatile private var csrf = ""
    private val client = OkHttpClient.Builder().cookieJar(object: CookieJar {
        override fun saveFromResponse(url: HttpUrl, received: List<Cookie>) {
            synchronized(cookies) { received.forEach { c -> cookies.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }; if(c.expiresAt > System.currentTimeMillis()) cookies.add(c) } }
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(cookies) { cookies.filter { it.expiresAt > System.currentTimeMillis() && it.matches(url) } }
    }).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        // Không giữ kết nối rảnh: máy chủ tự đóng nó sau vài giây, yêu cầu kế tiếp gửi vào kết nối đã chết là lỗi (đăng nhập lần đầu không được).
        .connectionPool(ConnectionPool(0,1,TimeUnit.MILLISECONDS))
        .connectTimeout(12,TimeUnit.SECONDS).readTimeout(40,TimeUnit.SECONDS).writeTimeout(40,TimeUnit.SECONDS).callTimeout(60,TimeUnit.SECONDS).build()
    /** Hủy cả yêu cầu nền đang chạy, để phản hồi về muộn không ghi cookie của phiên cũ đè lên phiên mới. */
    fun clear() { client.dispatcher.cancelAll(); synchronized(cookies){cookies.clear()}; csrf="" }
    fun call(path: String, data: JSONObject?=null, query: Map<String,String> = emptyMap(), multipart: RequestBody?=null): JSONObject {
        val u = root.newBuilder().apply { path.trim('/').split('/').forEach { addPathSegment(it) }; query.forEach { (k,v)->addQueryParameter(k,v) } }.build()
        val b = Request.Builder().url(u).header("Accept","application/json").header("Cache-Control","no-store")
        if(csrf.isNotBlank()) b.header("X-CSRF-TOKEN",csrf)
        if(multipart!=null) b.post(multipart) else if(data!=null) {
            val body=data.toString().toRequestBody("application/json".toMediaType())
            // OkHttp may follow certain HTTP retry responses even with connection retry disabled.
            // A B4 confirmation is one-shot; recovery is an explicit read-only request.
            if(path.trim('/')=="api/b4/confirm") b.post(object:RequestBody(){
                override fun contentType()=body.contentType()
                override fun contentLength()=body.contentLength()
                override fun isOneShot()=true
                override fun writeTo(sink:okio.BufferedSink)=body.writeTo(sink)
            }) else b.post(body)
        }
        client.newCall(b.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            val j = try { JSONObject(raw) } catch (_: Exception) { throw ApiError(response.code,"BAD_RESPONSE","Máy chủ trả phản hồi không hợp lệ (HTTP ${response.code}).") }
            val next = j.s("csrf_token").ifBlank { response.header("X-CSRF-TOKEN").orEmpty() }; if(next.isNotBlank()) csrf=next
            if(!response.isSuccessful || !j.optBoolean("success",true)) throw ApiError(response.code,j.s("error_code"),j.s("message").ifBlank { "Lỗi HTTP ${response.code}" },j.s("write_outcome"))
            return j
        }
    }
    fun login(username: String,password: String): JSONObject {
        require(base.isNotBlank()) { "Chưa cấu hình CATDAY_SERVER_URL khi build." }
        try { call("api/b3/session") } catch(e: ApiError) { if(e.status!=401 && e.code!="USER_INACTIVE") throw e }
        require(csrf.isNotBlank()) { "Không nhận được CSRF token từ Laravel." }
        return call("login",obj("username" to username,"password" to password)).o("user")
    }
    fun excel(name: String, bytes: ByteArray): JSONObject {
        val part=MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("file",name,bytes.toRequestBody("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet".toMediaType())).build()
        return call("api/b3/simple-plan/import",multipart=part)
    }
}
