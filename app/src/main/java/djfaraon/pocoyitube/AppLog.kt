package djfaraon.pocoyitube

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import djfaraon.pocoyitube.core.Device
import djfaraon.pocoyitube.core.Prefs
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Log simple + handler global de crash + breadcrumb de arranque.
 *
 * La 0.2.1 se cerró al instante en el A07 SIN dejar crash log:
 * o la muerte fue nativa/GPU (sin excepción Java que el handler
 * pueda cazar) o el handler no alcanzó a escribir. Por eso la
 * 0.2.2 deja breadcrumb SÍNCRONO por etapa de arranque en
 * Descargas/PocoyiTUBE/pocoyitube-startup.log (un solo archivo,
 * sobrescrito en cada etapa vía upsert en MediaStore, sin
 * duplicados "(1)", "(2)") y respaldo en
 * Android/data/<paquete>/files/logs/. Si truena, el archivo dice
 * hasta dónde llegó. Nunca cookies/tokens.
 */
object AppLog {
    private const val TAG = "PocoyiTUBE"
    private const val STARTUP_NAME = "pocoyitube-startup.log"
    private const val CRASH_NAME = "pocoyitube-crash.log"
    private const val PLAYBACK_NAME = "pocoyitube-playback.log"
    private var installed = false

    private val lock = Any()
    // Escrituras del log de reproducción fuera del hilo que
    // llama: onPlayerError/onPlaybackStateChanged corren en Main
    // y escribir a MediaStore ahí tironea la UI. Breadcrumb y
    // crash siguen síncronos (tienen que quedar sí o sí).
    private val playbackWriter = Executors.newSingleThreadExecutor()
    private val stages = mutableListOf<String>()
    private val playbackLines = mutableListOf<String>()
    private var startElapsed = 0L
    /** Uri de MediaStore ya resuelta por archivo (evita re-consultar). */
    private val mediaUris = mutableMapOf<String, Uri>()

    /**
     * Quita URLs completas y valores de cookies/tokens de
     * cualquier línea antes de escribirla: el log se manda para
     * diagnosticar y jamás debe llevar una URL de googlevideo
     * firmada ni una cookie, aunque un mensaje de error de
     * Media3/red la traiga pegada.
     */
    internal fun sanitize(message: String): String = message
        .replace(Regex("""https?://\S+"""), "<url>")
        .replace(
            Regex(
                """(?i)(cookie|authorization|sapisid[^=\s]*|""" +
                    """__Secure-[^=\s]*|SAPISIDHASH)\s*[:=]\s*\S+"""
            ),
            "$1=<oculto>",
        )

    fun log(context: Context, message: String) {
        val clean = sanitize(message)
        Log.d(TAG, clean)
        runCatching {
            val dir = File(context.filesDir, "logs").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            File(dir, "pocoyitube.log").appendText("$stamp $clean\n")
        }
    }

    /**
     * Marca una etapa de arranque y la escribe YA (síncrono) en
     * Descargas/PocoyiTUBE/pocoyitube-startup.log + respaldo.
     * El archivo se reescribe completo con todas las etapas del
     * proceso; un arranque nuevo lo sobrescribe desde cero.
     */
    fun breadcrumb(context: Context, stage: String) {
        val app = context.applicationContext
        synchronized(lock) {
            if (stages.isEmpty()) startElapsed = SystemClock.elapsedRealtime()
            val ms = SystemClock.elapsedRealtime() - startElapsed
            stages += "+${ms}ms $stage"
            if (stages.size > 60) stages.removeAt(0)
            val text = buildString {
                appendLine("PocoyiTUBE arranque ${stamp()} v${versionName(app)}")
                appendLine(Device.describe())
                appendLine(
                    "vidrio=${Prefs.glassMode} explicito=${Prefs.glassExplicit}",
                )
                stages.forEach { appendLine(it) }
            }
            Log.d(TAG, "breadcrumb: $stage")
            writeExternal(app, STARTUP_NAME, text)
            writeDownloads(app, STARTUP_NAME, text)
        }
    }

    /**
     * Breadcrumb de reproducción en
     * Descargas/PocoyiTUBE/pocoyitube-playback.log (+ respaldo):
     * cada intento de resolve (cliente, status, sonda HTTP),
     * cada play y cada error de ExoPlayer con su código. La
     * 0.2.2 abría pero «no se reproduce nada» y el error en
     * pantalla era genérico: esto deja la causa exacta mandable.
     * Nunca URLs completas ni cookies/tokens.
     */
    fun playback(context: Context, line: String) {
        val app = context.applicationContext
        val clean = sanitize(line)
        val text = synchronized(lock) {
            playbackLines += "${stamp()} $clean"
            while (playbackLines.size > 120) playbackLines.removeAt(0)
            buildString {
                appendLine("PocoyiTUBE reproducción v${versionName(app)}")
                appendLine(Device.describe())
                playbackLines.forEach { appendLine(it) }
            }
        }
        Log.d(TAG, "playback: $clean")
        // En orden y fuera de Main: el executor de un hilo
        // conserva la secuencia de líneas en el archivo.
        runCatching {
            playbackWriter.execute {
                synchronized(lock) {
                    writeExternal(app, PLAYBACK_NAME, text)
                    writeDownloads(app, PLAYBACK_NAME, text)
                }
            }
        }
    }

    /** Instalar lo primero en Application.onCreate. */
    fun installCrashHandler(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeCrash(app, thread, error) }
            // Que el sistema siga su curso (diálogo/cierre normal).
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    private fun writeCrash(context: Context, thread: Thread, error: Throwable) {
        val stack = StringWriter().also {
            error.printStackTrace(PrintWriter(it))
        }.toString()
        val text = buildString {
            appendLine("PocoyiTUBE crash ${stamp()} v${versionName(context)}")
            appendLine(Device.describe())
            appendLine("Hilo: ${thread.name}")
            appendLine(stack)
        }
        Log.e(TAG, text)
        synchronized(lock) {
            writeExternal(context, CRASH_NAME, text)
            writeDownloads(context, CRASH_NAME, text)
        }
    }

    private fun stamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"

    /** Respaldo en Android/data/<paquete>/files/logs/ (sobrescribe). */
    private fun writeExternal(context: Context, name: String, text: String) {
        runCatching {
            val dir = File(context.getExternalFilesDir(null), "logs")
                .apply { mkdirs() }
            File(dir, name).writeText(text)
        }
    }

    /**
     * Descargas/PocoyiTUBE vía MediaStore (sin permiso, API 29+),
     * con upsert: si el archivo ya existe (mismo DISPLAY_NAME en
     * la carpeta) se sobrescribe con "wt" en vez de crear
     * duplicados; si hay duplicados viejos se intentan borrar.
     */
    private fun writeDownloads(context: Context, name: String, text: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val resolver = context.contentResolver
            var uri = mediaUris[name]
            if (uri == null) {
                uri = findDownloads(context, name)
                if (uri != null) mediaUris[name] = uri
            }
            if (uri != null) {
                val ok = runCatching {
                    resolver.openOutputStream(uri, "wt")?.use {
                        it.write(text.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
                if (ok) return
                // Uri vieja sin permiso de escritura (p. ej. de una
                // instalación anterior): se olvida y se inserta nueva.
                mediaUris.remove(name)
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/PocoyiTUBE",
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val inserted = resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values,
            ) ?: return
            resolver.openOutputStream(inserted, "wt")?.use {
                it.write(text.toByteArray(Charsets.UTF_8))
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(inserted, values, null, null)
            mediaUris[name] = inserted
        }
    }

    /** Busca el archivo propio en Descargas/PocoyiTUBE; limpia duplicados. */
    private fun findDownloads(context: Context, name: String): Uri? {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.Downloads._ID)
        val selection =
            "${MediaStore.Downloads.DISPLAY_NAME} = ? AND " +
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
        val args = arrayOf(name, Environment.DIRECTORY_DOWNLOADS + "/PocoyiTUBE%")
        val found = mutableListOf<Uri>()
        resolver.query(
            collection, projection, selection, args,
            "${MediaStore.Downloads.DATE_MODIFIED} DESC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
            while (cursor.moveToNext()) {
                found += ContentUris.withAppendedId(collection, cursor.getLong(idCol))
            }
        }
        // Se conserva el más reciente; el resto se intenta borrar
        // para no acumular "(1)", "(2)" en cada arranque.
        found.drop(1).forEach { dup ->
            runCatching { resolver.delete(dup, null, null) }
        }
        return found.firstOrNull()
    }
}
