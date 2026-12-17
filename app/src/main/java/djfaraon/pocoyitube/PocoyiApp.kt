package djfaraon.pocoyitube

import android.app.Application
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.player.DownloadManager

/** Application de PocoyiTUBE: ajustes y descargas listos al arrancar. */
class PocoyiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Primero el handler: si algo truena al abrir, queda log
        // mandable en Descargas/PocoyiTUBE (crash 0.2.0 en A07).
        AppLog.installCrashHandler(this)
        runCatching { Prefs.load(this) }
        runCatching { DownloadManager.loadExisting(this) }
        AppLog.log(this, "PocoyiTUBE 0.2.1 Kotlin (Application)")
    }
}
