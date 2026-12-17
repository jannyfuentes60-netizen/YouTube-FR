package djfaraon.pocoyitube

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Log simple en archivos internos + logcat. Nunca cookies/tokens. */
object AppLog {
    private const val TAG = "PocoyiTUBE"

    fun log(context: Context, message: String) {
        Log.d(TAG, message)
        runCatching {
            val dir = File(context.filesDir, "logs").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            File(dir, "pocoyitube.log").appendText("$stamp $message\n")
        }
    }
}
