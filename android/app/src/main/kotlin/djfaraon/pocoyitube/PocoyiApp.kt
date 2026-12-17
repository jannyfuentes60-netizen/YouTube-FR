package djfaraon.pocoyitube

import android.app.Application

class PocoyiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.installCrashHandler(this)
        AppLog.startupLog(this, "PocoyiTUBE arranque")
    }
}
