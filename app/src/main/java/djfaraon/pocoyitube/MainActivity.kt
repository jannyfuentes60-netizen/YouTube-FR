package djfaraon.pocoyitube

import android.app.PictureInPictureParams
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.player.PlayerEngine
import djfaraon.pocoyitube.ui.PocoyiAppUI
import djfaraon.pocoyitube.ui.extractVideoId

/**
 * PocoyiTUBE (YouTube general) 0.5.0, Kotlin nativo.
 * Interfaz plana exactamente como el YouTube oficial, sin
 * liquid glass (el Backdrop mataba el Galaxy A07).
 * Edge-to-edge, PiP 16:9 e intents SEND/VIEW de YouTube que
 * abren el video directo en Watch.
 */
class MainActivity : ComponentActivity() {

    private val intentVideoId = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLog.breadcrumb(this, "4 MainActivity.onCreate")
        enableEdgeToEdge()
        Prefs.load(this)
        AppLog.log(this, "PocoyiTUBE 0.5.0 Kotlin inicia (plano oficial)")
        intentVideoId.value = videoIdFromIntent(intent)
        setContent {
            PocoyiAppUI(
                intentVideoId = intentVideoId,
                onIntentConsumed = { intentVideoId.value = null },
            )
        }
        AppLog.breadcrumb(this, "5 setContent regresó (aún sin primer frame)")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        videoIdFromIntent(intent)?.let { intentVideoId.value = it }
    }

    /** PiP manual desde el reproductor (botón de Watch). */
    fun enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (PlayerEngine.currentVideo == null) return
        runCatching {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build(),
            )
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // PiP automático si el ajuste está prendido y hay un video
        // (no Short) sonando.
        val current = PlayerEngine.currentVideo
        if (Prefs.pipAuto && PlayerEngine.isPlaying &&
            current != null && !current.isShort
        ) {
            enterPip()
        }
    }

    private fun videoIdFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> extractVideoId(intent.dataString)
            Intent.ACTION_SEND -> extractVideoId(
                intent.getStringExtra(Intent.EXTRA_TEXT),
            )
            else -> null
        }
    }
}
