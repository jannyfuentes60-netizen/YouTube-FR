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
        // Breadcrumb síncrono por etapa: la 0.2.1 murió sin crash
        // log (muerte nativa/GPU), esto dice hasta dónde llegó.
        AppLog.breadcrumb(this, "1 Application.onCreate")
        runCatching { Prefs.load(this) }
        AppLog.breadcrumb(
            this,
            "2 Prefs cargados (vidrio=${Prefs.glassMode} " +
                "explicito=${Prefs.glassExplicit})",
        )
        runCatching { DownloadManager.loadExisting(this) }
        AppLog.breadcrumb(this, "3 Application listo")
        AppLog.log(this, "PocoyiTUBE 0.2.3 Kotlin (Application)")
    }
}
