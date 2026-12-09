package vn.catday.dg

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File

/** Pending data are private to the app, not credentials; backup is disabled. Fail closed on corruption. */
class Journal(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir,"pending_operation.json"))
    fun read(): JSONObject? = try { JSONObject(String(file.readFully(), Charsets.UTF_8)) } catch (e: java.io.FileNotFoundException) { if (file.baseFile.exists() || File(file.baseFile.path+".bak").exists() || File(file.baseFile.path+".new").exists()) throw e else null }
    fun write(value: JSONObject) {
        val out=file.startWrite()
        try { out.write(value.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(out) } catch(e: Exception) { file.failWrite(out); throw e }
        check(read()?.toString()==value.toString()) { "Không thể xác minh nhật ký đã lưu." }
    }
    fun clear() { file.delete(); check(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists() && !File(file.baseFile.path+".new").exists()) { "Không thể xóa nhật ký đã xác minh." } }
}
