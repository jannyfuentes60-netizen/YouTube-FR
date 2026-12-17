package djfaraon.pocoyitube

import android.app.Application
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.player.DownloadManager

/** Application de PocoyiTUBE: ajustes y descargas listos al arrancar. */
class PocoyiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.load(this)
        runCatching { DownloadManager.loadExisting(this) }
        AppLog.log(this, "PocoyiTUBE 0.2.0 Kotlin (Application)")
    }
}
