package djfaraon.pocoyitube

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Log simple + handler global de crash.
 *
 * El crash se escribe en Descargas/PocoyiTUBE/pocoyitube-crash.log
 * (MediaStore, sin permiso en Android 10+) y de respaldo en
 * Android/data/<paquete>/files/logs/, para que Linejaque pueda
 * mandarlo desde su teléfono. Nunca cookies/tokens.
 */
object AppLog {
    private const val TAG = "PocoyiTUBE"
    private var installed = false

    fun log(context: Context, message: String) {
        Log.d(TAG, message)
        runCatching {
            val dir = File(context.filesDir, "logs").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            File(dir, "pocoyitube.log").appendText("$stamp $message\n")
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
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val stack = StringWriter().also {
            error.printStackTrace(PrintWriter(it))
        }.toString()
        val text = buildString {
            appendLine("PocoyiTUBE crash $stamp")
            appendLine(
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) " +
                    "${Build.MANUFACTURER} ${Build.MODEL} hardware=${Build.HARDWARE} " +
                    "board=${Build.BOARD}" +
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        " soc=${Build.SOC_MODEL}"
                    } else {
                        ""
                    },
            )
            appendLine("Hilo: ${thread.name}")
            appendLine(stack)
        }
        Log.e(TAG, text)
        // Respaldo accesible por gestor de archivos.
        runCatching {
            val dir = File(context.getExternalFilesDir(null), "logs")
                .apply { mkdirs() }
            File(dir, "pocoyitube-crash.log").appendText(text + "\n")
        }
        // Descargas/PocoyiTUBE vía MediaStore (sin permiso, API 29+).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "pocoyitube-crash.log")
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(
                        MediaStore.Downloads.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/PocoyiTUBE",
                    )
                }
                val uri = context.contentResolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    values,
                )
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri, "wa")?.use {
                        it.write(text.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }
    }
}
