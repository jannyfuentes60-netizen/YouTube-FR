package djfaraon.pocoyitube.engine

import android.content.Context
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.session.YouTubeSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Resolve de streams de VIDEO sin anuncios (cliente propio, igual
 * que BitChord/Music):
 *
 * 1. InnerTubeX v0.14.0 con wantVideo: devuelve video y audio por
 *    separado en alta calidad; ExoPlayer los fusiona
 *    (MergingMediaSource). Trae las alturas disponibles.
 * 2. Rotación VISIONOS → ANDROID_VR (la verificada en Music):
 *    progresivo ≤720p con audio en una sola URL.
 *
 * Los dos caminos corren en carrera; gana el primero que dé URL
 * reproducible. SABR sin URL directa no se acepta.
 */
object StreamResolver {

    data class Resolved(
        val videoId: String,
        val videoUrl: String?,
        val audioUrl: String?,
        val progressiveUrl: String?,
        val headers: Map<String, String>,
        val height: Int?,
        val heights: List<Int>,
        val source: String,
        val title: String? = null,
        val author: String? = null,
        val durationSeconds: Long? = null,
    ) {
        fun toMap(): Map<String, Any?> = mapOf(
            "videoId" to videoId,
            "videoUrl" to videoUrl,
            "audioUrl" to audioUrl,
            "progressiveUrl" to progressiveUrl,
            "headers" to headers,
            "height" to height,
            "heights" to heights,
            "source" to source,
            "title" to title,
            "author" to author,
            "durationSeconds" to durationSeconds,
        )
    }

    private data class Stack(val extractor: InnerTubeExtractor, val innerTube: InnerTube)

    @Volatile private var stackCache: Stack? = null
    @Volatile private var stackFailedAtMs: Long = 0L

    private fun stack(context: Context): Stack? {
        stackCache?.let { return it }
        if (stackFailedAtMs > 0 && System.currentTimeMillis() - stackFailedAtMs < 60_000L) {
            return null
        }
        synchronized(this) {
            stackCache?.let { return it }
            val created = runCatching {
                val httpClient = HttpClient(OkHttp) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                }
                val innerTube = InnerTube(httpClient = httpClient)
                val configStore = RemotePlayerConfigStore(
                    httpClient = innerTube.httpClient,
                    repository = PlayerConfigRepository.disabled(),
                )
                val cipher = YouTubeCipherService(innerTube.httpClient, configStore)
                val extractor = InnerTubeExtractor(
                    configParser = YtConfigParserImpl(
                        innerTube.httpClient, innerTube, configStore, cipherService = cipher
                    ),
                    cipherService = cipher,
                    innerTube = innerTube,
                )
                Stack(extractor, innerTube)
            }.onFailure {
                AppLog.logAction(context, "innertubeX: no se pudo crear (${it.message})")
                stackFailedAtMs = System.currentTimeMillis()
            }.getOrNull()
            stackCache = created
            return created
        }
    }

    suspend fun prewarm(context: Context) {
        val stack = stack(context) ?: return
        val ok = runCatching {
            withTimeoutOrNull(8_000L) { stack.extractor.prewarm() } != null
        }.getOrDefault(false)
        AppLog.logAction(context, "innertubeX: prewarm ${if (ok) "listo" else "no listo"}")
    }

    suspend fun resolve(context: Context, videoId: String): Resolved = coroutineScope {
        val started = System.currentTimeMillis()
        val xDeferred = async(Dispatchers.IO) { resolveViaInnerTubeX(context, videoId) }
        val rotDeferred = async(Dispatchers.IO) { resolveViaRotation(context, videoId) }
        // Carrera con preferencia: InnerTubeX da la mejor calidad;
        // si tarda más de 2.5 s y la rotación ya dio progresivo, se
        // usa el progresivo para que el video arranque ya.
        var x: Resolved? = null
        var rot: Resolved? = null
        val deadline = started + 12_000L
        while (System.currentTimeMillis() < deadline) {
            if (x == null && xDeferred.isCompleted) x = runCatching { xDeferred.await() }.getOrNull()
            if (rot == null && rotDeferred.isCompleted) {
                rot = runCatching { rotDeferred.await() }.getOrNull()
            }
            if (x != null) break
            if (rot != null && System.currentTimeMillis() - started > 2_500L) break
            if (xDeferred.isCompleted && rotDeferred.isCompleted) break
            kotlinx.coroutines.delay(60L)
        }
        val chosen = x ?: rot
            ?: throw IllegalStateException(
                "No se pudo obtener el stream de este video. " +
                    "Puede estar restringido por edad, región o no disponible."
            )
        AppLog.logAction(
            context,
            "resolve $videoId: ${chosen.source} ${chosen.height ?: "?"}p " +
                "en ${System.currentTimeMillis() - started}ms"
        )
        chosen
    }

    private suspend fun resolveViaInnerTubeX(context: Context, videoId: String): Resolved? {
        val stack = stack(context) ?: return null
        val stream = try {
            withTimeoutOrNull(10_000L) {
                stack.extractor.extract(
                    videoId = videoId,
                    hints = ContentHints(wantVideo = true).withStreamCapabilities(
                        allowHls = false,
                        allowSabr = false,
                        allowBoundedRange = true,
                        allowProgressive = true,
                    ),
                    audioQuality = AudioQuality.HIGH,
                )
            }
        } catch (e: StreamResolveException) {
            AppLog.logAction(context, "innertubeX video FALLO: ${e.reason} (${e.message})")
            return null
        } catch (e: Exception) {
            AppLog.logAction(context, "innertubeX video FALLO: ${e.message}")
            return null
        } ?: return null
        if (stream.sabrBootstrap != null && stream.videoUrl.isNullOrBlank()) return null
        val videoUrl = stream.videoUrl
        val audioUrl = stream.audioUrl.takeIf { it.isNotBlank() }
        if (videoUrl.isNullOrBlank() && audioUrl == null) return null
        val meta = stream.mediaMetadata
        return Resolved(
            videoId = videoId,
            videoUrl = videoUrl,
            audioUrl = if (videoUrl.isNullOrBlank()) null else audioUrl,
            progressiveUrl = if (videoUrl.isNullOrBlank()) audioUrl else null,
            headers = stream.headers,
            height = stream.videoHeight,
            heights = stream.availableVideoHeights,
            source = "InnerTubeX",
            title = meta?.title,
            author = meta?.author,
            durationSeconds = meta?.durationSeconds,
        )
    }

    private data class PlayerClient(
        val tag: String,
        val clientName: String,
        val clientVersion: String,
        val deviceMake: String,
        val deviceModel: String,
        val osName: String,
        val osVersion: String,
        val androidSdkVersion: Int?,
        val userAgent: String,
        val xClientName: String?,
    )

    private val visionOs = PlayerClient(
        tag = "visionOS", clientName = "VISIONOS", clientVersion = "1.02",
        deviceMake = "Apple", deviceModel = "RealityDevice17,1",
        osName = "visionOS", osVersion = "26.5.23O471", androidSdkVersion = null,
        userAgent = "Mozilla/5.0 (Apple Vision Pro; U; CPU visionOS 26_5 like Mac OS X) " +
            "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.5 Safari/605.1.15",
        xClientName = null,
    )
    private val androidVr = PlayerClient(
        tag = "androidVR", clientName = "ANDROID_VR", clientVersion = "1.65.10",
        deviceMake = "Oculus", deviceModel = "Quest 3",
        osName = "Android", osVersion = "12L", androidSdkVersion = 32,
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
            "(Linux; U; Android 12L; Quest 3) gzip",
        xClientName = "28",
    )

    private suspend fun resolveViaRotation(context: Context, videoId: String): Resolved? =
        withContext(Dispatchers.IO) {
            for (client in listOf(visionOs, androidVr)) {
                val resolved = runCatching {
                    resolveViaPlayerClient(context, videoId, client, authenticated = false)
                        ?: resolveViaPlayerClient(context, videoId, client, authenticated = true)
                }.getOrNull()
                if (resolved != null) return@withContext resolved
            }
            null
        }

    private fun resolveViaPlayerClient(
        context: Context,
        videoId: String,
        client: PlayerClient,
        authenticated: Boolean,
    ): Resolved? {
        val url = URL(
            "https://www.youtube.com/youtubei/v1/player" +
                "?key=AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
        )
        val body = "{\"context\":{\"client\":{\"clientName\":\"${client.clientName}\"," +
            "\"clientVersion\":\"${client.clientVersion}\",\"deviceMake\":\"${client.deviceMake}\"," +
            "\"deviceModel\":\"${client.deviceModel}\",\"osName\":\"${client.osName}\"," +
            "\"osVersion\":\"${client.osVersion}\"" +
            (client.androidSdkVersion?.let { ",\"androidSdkVersion\":$it" } ?: "") +
            ",\"hl\":\"es\",\"gl\":\"MX\"}}," +
            "\"videoId\":\"$videoId\",\"contentCheckOk\":true,\"racyCheckOk\":true}"
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5_000
            readTimeout = 5_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", client.userAgent)
            client.xClientName?.let {
                setRequestProperty("X-YouTube-Client-Name", it)
                setRequestProperty("X-YouTube-Client-Version", client.clientVersion)
            }
            if (authenticated) {
                YouTubeSession.applyAuth(context, this, "https://www.youtube.com")
            }
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val root = JSONObject(
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            )
            val status = root.optJSONObject("playabilityStatus")?.optString("status") ?: ""
            if (status != "OK") {
                AppLog.logAction(context, "${client.tag} player: status=$status")
                return null
            }
            val sd = root.optJSONObject("streamingData") ?: return null
            val formats = mutableListOf<JSONObject>()
            sd.optJSONArray("formats")?.let { arr ->
                for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { formats += it }
            }
            // Progresivo con audio (mp4a), el más alto hasta 1080p.
            val video = formats.filter {
                val mime = it.optString("mimeType")
                mime.startsWith("video/") && it.optString("url").isNotBlank() &&
                    mime.contains("mp4a")
            }.maxByOrNull { it.optInt("height", 0) } ?: return null
            val details = root.optJSONObject("videoDetails")
            return Resolved(
                videoId = videoId,
                videoUrl = null,
                audioUrl = null,
                progressiveUrl = video.optString("url"),
                headers = mapOf("User-Agent" to client.userAgent),
                height = video.optInt("height").takeIf { it > 0 },
                heights = formats.map { it.optInt("height") }.filter { it > 0 }.distinct().sorted(),
                source = client.tag,
                title = details?.optString("title")?.takeIf { it.isNotBlank() },
                author = details?.optString("author")?.takeIf { it.isNotBlank() },
                durationSeconds = details?.optString("lengthSeconds")?.toLongOrNull(),
            )
        } finally {
            connection.disconnect()
        }
    }
}
