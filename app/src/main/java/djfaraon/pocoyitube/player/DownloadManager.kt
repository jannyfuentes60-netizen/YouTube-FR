package djfaraon.pocoyitube.player

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.YtVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

/** Una descarga en la lista de Tú → Descargas (estado real). */
class DownloadItem(
    val videoId: String,
    val title: String,
    val thumbnail: String?,
) {
    var state by mutableStateOf("queued") // queued|downloading|done|error
    var progress by mutableStateOf(0f)
    var fileName by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var uri: Uri? = null
}

/**
 * Descargas a Películas/PocoyiTUBE (MediaStore, visibles en la
 * galería). Adaptivo avc1+mp4a se une con MediaMuxer a un MP4
 * (mux real, sin recodificar); progresivo se copia tal cual.
 * Los bytes se bajan en rangos cerrados de 1 MiB encadenados con
 * UA+Origin+Referer del cliente que resolvió: sin Range o con
 * Range abierto googlevideo da 403 (probado en vivo), así que
 * bajar «de corrido» como antes no podía funcionar. Progreso
 * real por bytes; si algo truena, el item queda en "error" con
 * el motivo exacto, no desaparece ni se finge éxito.
 */
object DownloadManager {
    val items = mutableStateListOf<DownloadItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loadedExisting = false

    fun enqueue(
        context: Context,
        video: YtVideo,
        streams: ResolvedStreams,
        cap: Int,
    ) {
        val app = context.applicationContext
        val existing = items.firstOrNull { it.videoId == video.id }
        val item = if (existing != null && existing.state == "error") {
            existing.apply {
                state = "queued"; progress = 0f; error = null
            }
        } else {
            DownloadItem(video.id, video.title, video.thumbUrl)
                .also { items.add(0, it) }
        }
        scope.launch {
            runCatching { download(app, video, streams, cap, item) }
                .onFailure { e ->
                    item.state = "error"
                    item.error = e.message ?: "Error al descargar"
                    AppLog.log(app, "descarga ${video.id} error: ${e.message}")
                }
        }
    }

    private fun download(
        context: Context,
        video: YtVideo,
        streams: ResolvedStreams,
        cap: Int,
        item: DownloadItem,
    ) {
        val pick = streams.pick(cap)
            ?: error(
                "Sin formatos para descargar (vía " +
                    "${streams.clientUsed}, alturas=" +
                    "${streams.heights()})"
            )
        val (videoFormat, audioFormat) = pick
        // El mux MP4 sin recodificar solo es honesto con avc1 +
        // mp4a. Otro códec (vp9/opus) no se finge: error exacto.
        if (audioFormat != null &&
            (!videoFormat.isAvc1 || !audioFormat.isMp4a)
        ) {
            error(
                "No se puede unir sin recodificar: video " +
                    "itag=${videoFormat.itag} " +
                    "(${videoFormat.mimeType}) audio " +
                    "itag=${audioFormat.itag} " +
                    "(${audioFormat.mimeType}); se necesita " +
                    "avc1 + mp4a"
            )
        }
        val headers = streams.headers()
        val safeTitle = video.title
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ").trim()
            .take(80).ifBlank { "video" }
        val fileName = "$safeTitle [${video.id}].mp4"
        item.state = "downloading"
        item.progress = 0f

        val tmpDir = File(context.cacheDir, "downloads").apply { mkdirs() }
        val tmpVideo = File(tmpDir, "${video.id}.v.tmp")
        val tmpAudio = File(tmpDir, "${video.id}.a.tmp")
        val tmpOut = File(tmpDir, "${video.id}.out.mp4")
        try {
            if (audioFormat == null) {
                // Progresivo: un solo archivo con sonido.
                downloadTo(videoFormat, headers, tmpOut) { p ->
                    item.progress = p
                }
            } else {
                val totalBytes =
                    (videoFormat.contentLength + audioFormat.contentLength)
                        .takeIf { it > 0 } ?: 1
                var doneBytes = 0L
                downloadTo(videoFormat, headers, tmpVideo) { p, bytes ->
                    item.progress =
                        ((doneBytes + bytes).toFloat() / totalBytes * 0.95f)
                            .coerceIn(0f, 0.95f)
                }
                doneBytes = tmpVideo.length()
                downloadTo(audioFormat, headers, tmpAudio) { _, bytes ->
                    item.progress =
                        ((doneBytes + bytes).toFloat() / totalBytes * 0.95f)
                            .coerceIn(0f, 0.95f)
                }
                muxMp4(tmpVideo, tmpAudio, tmpOut)
            }
            val uri = publishToMovies(context, tmpOut, fileName)
            item.uri = uri
            item.fileName = fileName
            item.progress = 1f
            item.state = "done"
            AppLog.log(context, "descarga ${video.id} lista: $fileName")
            AppLog.playback(
                context,
                "descarga ${video.id} lista ${videoFormat.height}p " +
                    "itag=${videoFormat.itag} audio " +
                    "itag=${audioFormat?.itag} vía " +
                    "${streams.clientUsed} rangos=1MB",
            )
        } finally {
            tmpVideo.delete(); tmpAudio.delete(); tmpOut.delete()
        }
    }

    /**
     * Baja un formato en rangos cerrados de 1 MiB encadenados
     * (bytes=a-b), igual que la reproducción: googlevideo da 403
     * sin Range o con Range abierto. El total sale del
     * contentLength del formato o del Content-Range de la
     * primera respuesta; un HTTP que no sea 206 (o 200 solo si el
     * archivo entero cabe en el primer rango) es error exacto
     * con el rango que tronó.
     */
    private fun downloadTo(
        format: StreamFormat,
        headers: Map<String, String>,
        dest: File,
        onProgress: (Float, Long) -> Unit,
    ) {
        var total = format.contentLength
        var done = 0L
        FileOutputStream(dest).use { output ->
            while (total <= 0L || done < total) {
                val end = if (total > 0) {
                    minOf(done + RangeChunks.CHUNK_BYTES, total) - 1
                } else {
                    done + RangeChunks.CHUNK_BYTES - 1
                }
                val conn = (URL(format.url).openConnection()
                    as HttpURLConnection).apply {
                    connectTimeout = 15000; readTimeout = 30000
                    headers.forEach { (name, value) ->
                        setRequestProperty(name, value)
                    }
                    setRequestProperty("Range", "bytes=$done-$end")
                }
                try {
                    val code = conn.responseCode
                    if (total <= 0L) {
                        total = RangeChunks.totalFromContentRange(
                            conn.getHeaderField("Content-Range")
                        ) ?: conn.contentLengthLong
                    }
                    val wholeFile = code == 200 && done == 0L &&
                        total in 1..RangeChunks.CHUNK_BYTES
                    if (code != 206 && !wholeFile) {
                        error(
                            "HTTP $code al descargar itag=" +
                                "${format.itag} rango " +
                                "bytes=$done-$end"
                        )
                    }
                    var chunkBytes = 0L
                    conn.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            chunkBytes += read
                            onProgress(
                                if (total > 0) {
                                    (done + chunkBytes).toFloat() / total
                                } else {
                                    0f
                                },
                                done + chunkBytes,
                            )
                        }
                    }
                    if (chunkBytes == 0L) {
                        if (done > 0L && total <= 0L) break
                        error(
                            "La descarga vino vacía en itag=" +
                                "${format.itag} rango bytes=$done-$end"
                        )
                    }
                    done += chunkBytes
                    // Respuesta más corta que el rango pedido y
                    // sin total conocido: era el final del archivo.
                    if (total <= 0L &&
                        chunkBytes < RangeChunks.CHUNK_BYTES
                    ) {
                        break
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }
        if (done == 0L) error("La descarga vino vacía")
        if (total > 0L && done < total) {
            error(
                "Descarga incompleta itag=${format.itag}: " +
                    "$done de $total bytes"
            )
        }
    }

    private fun downloadTo(
        format: StreamFormat,
        headers: Map<String, String>,
        dest: File,
        onProgress: (Float) -> Unit,
    ) = downloadTo(format, headers, dest) { p, _ -> onProgress(p) }

    /** Une video (avc1) + audio (mp4a) en un MP4 sin recodificar. */
    private fun muxMp4(videoFile: File, audioFile: File, outFile: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            audioExtractor.setDataSource(audioFile.absolutePath)
            val videoTrack = selectTrack(videoExtractor, "video/")
                ?: error("El video descargado no trae pista de video")
            val audioTrack = selectTrack(audioExtractor, "audio/")
                ?: error("El audio descargado no trae pista de audio")
            muxer = MediaMuxer(
                outFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
            )
            val outVideo = muxer.addTrack(
                videoExtractor.getTrackFormat(videoTrack)
            )
            val outAudio = muxer.addTrack(
                audioExtractor.getTrackFormat(audioTrack)
            )
            videoExtractor.selectTrack(videoTrack)
            audioExtractor.selectTrack(audioTrack)
            muxer.start()
            // Buffer según el max input size real de las pistas
            // (un keyframe 1080p pasa de 1 MiB y readSampleData
            // con buffer chico truena o recorta la muestra).
            val maxInput = listOf(
                videoExtractor.getTrackFormat(videoTrack),
                audioExtractor.getTrackFormat(audioTrack),
            ).maxOf { format ->
                runCatching {
                    format.getInteger(
                        android.media.MediaFormat.KEY_MAX_INPUT_SIZE
                    )
                }.getOrDefault(0)
            }
            val buffer = ByteBuffer.allocate(
                maxOf(maxInput, 4 * 1024 * 1024)
            )
            val info = MediaCodec.BufferInfo()
            fun writeNext(extractor: MediaExtractor, outTrack: Int) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) return
                info.offset = 0
                info.size = size
                info.presentationTimeUs = extractor.sampleTime
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(outTrack, buffer, info)
                extractor.advance()
            }
            // Intercalado por timestamp: escribir todo el video y
            // luego todo el audio deja un MP4 que varios
            // reproductores leen mal o sin sonido al buscar.
            while (true) {
                val videoTime = videoExtractor.sampleTime
                val audioTime = audioExtractor.sampleTime
                if (videoTime < 0 && audioTime < 0) break
                if (audioTime < 0 ||
                    (videoTime >= 0 && videoTime <= audioTime)
                ) {
                    writeNext(videoExtractor, outVideo)
                } else {
                    writeNext(audioExtractor, outAudio)
                }
            }
            muxer.stop()
        } finally {
            runCatching { muxer?.release() }
            videoExtractor.release()
            audioExtractor.release()
        }
    }

    private fun selectTrack(extractor: MediaExtractor, prefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i)
                .getString(android.media.MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(prefix)) return i
        }
        return null
    }

    /** Publica en Películas/PocoyiTUBE (MediaStore API 29+). */
    private fun publishToMovies(
        context: Context,
        source: File,
        fileName: String,
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_MOVIES + "/PocoyiTUBE",
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values
            ) ?: error("No se pudo crear el archivo en Películas")
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    source.inputStream().use { it.copyTo(output) }
                } ?: error("No se pudo escribir en Películas")
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return uri
        }
        // API < 29: carpeta externa de la app en Películas.
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            "PocoyiTUBE",
        ).apply { mkdirs() }
        val dest = File(dir, fileName)
        source.inputStream().use { input ->
            FileOutputStream(dest).use { input.copyTo(it) }
        }
        return Uri.fromFile(dest)
    }

    /** Relee Películas/PocoyiTUBE para listar lo ya descargado. */
    fun loadExisting(context: Context) {
        if (loadedExisting) return
        loadedExisting = true
        val app = context.applicationContext
        scope.launch {
            runCatching {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    return@runCatching
                }
                val resolver = app.contentResolver
                val projection = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                )
                val selection =
                    "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("%PocoyiTUBE%")
                resolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection, selection, args,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(
                        MediaStore.Video.Media._ID
                    )
                    val nameCol = cursor.getColumnIndexOrThrow(
                        MediaStore.Video.Media.DISPLAY_NAME
                    )
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol) ?: continue
                        val videoId = Regex("\\[([A-Za-z0-9_-]{11})]")
                            .find(name)?.groupValues?.get(1) ?: continue
                        if (items.any { it.videoId == videoId }) continue
                        val item = DownloadItem(
                            videoId,
                            name.substringBefore(" [").ifBlank { name },
                            "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                        ).apply {
                            state = "done"
                            progress = 1f
                            fileName = name
                            uri = Uri.withAppendedPath(
                                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                                cursor.getLong(idCol).toString(),
                            )
                        }
                        items.add(item)
                    }
                }
            }.onFailure {
                AppLog.log(app, "loadExisting descargas: ${it.message}")
            }
        }
    }
}
