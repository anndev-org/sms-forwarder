package dev.anndev.smsforwarder.data

import android.util.AtomicFile
import android.util.Log
import java.io.File

/** Small JSON documents in app-private storage, written atomically (no half-written files). */
internal class JsonFile(dir: File, name: String) {
    private val file = AtomicFile(File(dir, name))

    fun read(): String? = try {
        file.readFully().toString(Charsets.UTF_8)
    } catch (_: java.io.FileNotFoundException) {
        null
    } catch (e: Exception) {
        Log.w("JsonFile", "read failed", e)
        null
    }

    fun write(text: String) {
        val out = file.startWrite()
        try {
            out.write(text.toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            Log.e("JsonFile", "write failed", e)
        }
    }
}
