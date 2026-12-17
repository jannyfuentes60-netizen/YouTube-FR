package djfaraon.pocoyitube.downloads

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.engine.StreamResolver
import io.flutter.plugin.common.EventChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Descargas tipo Premium: el progresivo (video+audio en una URL) se
 * baja a Películas/PocoyiTUBE por MediaStore, con progreso real por
 * EventChannel. La lista vive en SharedPreferences; el archivo es
 * del usuario y se ve en su galería.
 */
object DownloadEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    var eventSink: EventChannel.EventSink? = null
    private val active = mutableSetOf<String>()

    private fun prefs(context: Context) =
        context.getSharedPreferences("pocoyitube_downloads", Context.MODE_PRIVATE)

    fun list(context: Context): List<Map<String, Any?>> {
        val raw = prefs(context).getString("items", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val out = mutableListOf<Map<String, Any?>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += mapOf(
                "videoId" to o.optString("videoId"),
                "title" to o.optString("title"),
                "author" to o.optString("author"),
                "thumbnail" to o.optString("thumbnail"),
                "uri" to o.optString("uri"),
                "sizeBytes" to o.optLong("sizeBytes"),
                "height" to o.optInt("height"),
                "downloadedAt" to o.optLong("downloadedAt"),
            )
        }
        return out
    }

    private fun save(context: Context, item: JSONObject) {
        val raw = prefs(context).getString("items", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("videoId") != item.optString("videoId")) kept.put(o)
        }
        kept.put(item)
        prefs(context).edit().putString("items", kept.toString()).apply()
    }

    fun delete(context: Context, videoId: String): Boolean {
        val items = list(context)
        val target = items.firstOrNull { it["videoId"] == videoId } ?: return false
        val uri = target["uri"] as? String
        if (!uri.isNullOrBlank()) {
            runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }
            runCatching { File(uri).delete() }
        }
        val kept = JSONArray()
        for (item in items) {
            if (item["videoId"] == videoId) continue
            kept.put(JSONObject(item.filterValues { it != null }))
        }
        prefs(context).edit().putString("items", kept.toString()).apply()
        return true
    }

    fun start(
        context: Context,
        videoId: String,
        title: String,
        author: String,
        thumbnail: String?,
    ) {
        if (!active.add(videoId)) return
        scope.launch {
            try {
                emit(videoId, 0.0, "resolving", null)
                val resolved = StreamResolver.resolve(context, videoId)
                val url = resolved.progressiveUrl
                    ?: throw IllegalStateException(
                        "Este video no dio un archivo descargable directo."
                    )
                val safeTitle = title.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim()
                    .ifBlank { videoId }
                val fileName = "$safeTitle.mp4"
                var uri: Uri? = null
                var outStream: java.io.OutputStream? = null
                var file: File? = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(
                            MediaStore.Video.Media.RELATIVE_PATH,
                            Environment.DIRECTORY_MOVIES + "/PocoyiTUBE"
                        )
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    uri = context.contentResolver.insert(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values
                    ) ?: throw IllegalStateException("No se pudo crear el archivo")
                    outStream = context.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("No se pudo abrir el archivo")
                } else {
                    val dir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                        "PocoyiTUBE"
                    ).apply { mkdirs() }
                    file = File(dir, fileName)
                    outStream = file.outputStream()
                }
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 30_000
                    resolved.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                var downloaded = 0L
                try {
                    val total = connection.contentLengthLong
                    connection.inputStream.use { input ->
                        outStream.use { output ->
                            val buffer = ByteArray(256 * 1024)
                            var lastEmit = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 400L) {
                                    lastEmit = now
                                    emit(
                                        videoId,
                                        if (total > 0) downloaded.toDouble() / total else -1.0,
                                        "downloading", null
                                    )
                                }
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val done = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    context.contentResolver.update(uri, done, null, null)
                }
                save(
                    context,
                    JSONObject()
                        .put("videoId", videoId)
                        .put("title", title)
                        .put("author", author)
                        .put("thumbnail", thumbnail ?: "")
                        .put("uri", uri?.toString() ?: file?.absolutePath ?: "")
                        .put("sizeBytes", downloaded)
                        .put("height", resolved.height ?: 0)
                        .put("downloadedAt", System.currentTimeMillis())
                )
                AppLog.logAction(context, "descarga lista $videoId ($downloaded bytes)")
                emit(videoId, 1.0, "done", null)
            } catch (e: Exception) {
                AppLog.logAction(context, "descarga FALLO $videoId: ${e.message}")
                emit(videoId, 0.0, "error", e.message ?: "Error al descargar")
            } finally {
                active.remove(videoId)
            }
        }
    }

    private fun emit(videoId: String, progress: Double, status: String, error: String?) {
        val sink = eventSink ?: return
        val event = mapOf(
            "videoId" to videoId,
            "progress" to progress,
            "status" to status,
            "error" to error,
        )
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { sink.success(event) }
        }
    }
}
