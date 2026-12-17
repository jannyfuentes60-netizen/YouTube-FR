package djfaraon.pocoyitube.player

import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/**
 * Servicio de reproducción: expone el ExoPlayer único de
 * PlayerEngine como MediaSession. Media3 pone la notificación
 * multimedia (con controles) y mantiene el audio en segundo plano;
 * PiP lo maneja MainActivity sobre el mismo player.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        session = MediaSession.Builder(this, PlayerEngine.player(this))
            .build()
        addSession(session!!)
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaSession? = session

    override fun onDestroy() {
        session?.run {
            // No se libera el player: es el único de la app y la UI
            // (miniplayer/Watch) lo sigue usando al volver.
            release()
        }
        session = null
        super.onDestroy()
    }
}
