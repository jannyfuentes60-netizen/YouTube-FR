package djfaraon.pocoyitube.engine

import android.content.Context
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.session.YouTubeSession
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Transporte InnerTube de YouTube GENERAL (www.youtube.com).
 *
 * Dart arma el body JSON (contexto WEB, browseId/query/continuation)
 * y parsea la respuesta; aquí solo va el HTTP y, cuando la cuenta
 * está conectada, los headers de sesión que Dart nunca ve
 * (YouTubeSession). La key es la pública embebida de YouTube, la
 * misma que usan todos los clientes.
 */
object InnerTubeHttp {
    private const val KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun post(context: Context, path: String, bodyJson: String, auth: Boolean): String {
        val url = URL("https://www.youtube.com/youtubei/v1/$path?key=$KEY&prettyPrint=false")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Origin", "https://www.youtube.com")
            setRequestProperty("Referer", "https://www.youtube.com/")
            setRequestProperty("X-YouTube-Client-Name", "1")
            setRequestProperty("X-YouTube-Client-Version", "2.20251217.01.00")
            if (auth) YouTubeSession.applyAuth(context, this, "https://www.youtube.com")
        }
        try {
            connection.outputStream.use { it.write(bodyJson.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                AppLog.logAction(context, "innertube $path HTTP $code")
                throw IllegalStateException("YouTube respondió HTTP $code en $path")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    /** Sugerencias de búsqueda, las mismas del buscador oficial. */
    fun suggestions(query: String): String {
        val q = URLEncoder.encode(query, "UTF-8")
        val url = URL(
            "https://suggestqueries.google.com/complete/search" +
                "?client=youtube&ds=yt&q=$q&hl=es"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", UA)
        }
        try {
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
