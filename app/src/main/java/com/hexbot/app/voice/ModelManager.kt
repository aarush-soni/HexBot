package com.hexbot.app.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Downloads the free offline Vosk speech model on first run.
 * It is a public file, so no key is needed and nothing secret is stored in the app.
 * (To switch language/accent, change MODEL_URL: https://alphacephei.com/vosk/models)
 */
object ModelManager {
    const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip"

    /** -1 = idle, 0..100 = downloading, 101 = unpacking */
    private val _progress = MutableStateFlow(-1)
    val progress: StateFlow<Int> = _progress.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun dir(ctx: Context) = File(ctx.filesDir, "vosk-model")

    fun isInstalled(ctx: Context) = File(dir(ctx), "am/final.mdl").exists()

    suspend fun download(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        if (_progress.value in 0..101) return@withContext false
        _error.value = null
        _progress.value = 0
        val zip = File(ctx.cacheDir, "model.zip")
        val tmp = File(ctx.filesDir, "vosk-model-tmp")
        try {
            val conn = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                zip.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) _progress.value = (done * 100 / total).toInt().coerceIn(0, 100)
                    }
                }
            }

            _progress.value = 101
            tmp.deleteRecursively()
            tmp.mkdirs()
            val root = tmp.canonicalPath + File.separator
            ZipInputStream(zip.inputStream().buffered()).use { zin ->
                while (true) {
                    val entry = zin.nextEntry ?: break
                    // Drop the top-level folder inside the zip
                    val rel = entry.name.substringAfter('/', "")
                    if (rel.isEmpty()) continue
                    val out = File(tmp, rel)
                    if (!out.canonicalPath.startsWith(root)) continue // block "zip slip"
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zin.copyTo(it) }
                    }
                }
            }
            dir(ctx).deleteRecursively()
            if (!tmp.renameTo(dir(ctx))) throw IllegalStateException("Could not move the model into place")
            true
        } catch (e: Exception) {
            _error.value = "Download failed: ${e.message ?: e.javaClass.simpleName}"
            tmp.deleteRecursively()
            false
        } finally {
            zip.delete()
            _progress.value = -1
        }
    }
}
