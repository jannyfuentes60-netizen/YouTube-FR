package djfaraon.pocoyitube.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.MainActivity

/**
 * Segundo plano tipo Premium: MediaSessionService con notificación
 * de medios (pantalla de bloqueo, bandeja, Bluetooth). Mismo patrón
 * verificado en PocoyiTUBE Music: startForeground inmediato con
 * notificación básica que Media3 reemplaza por la del medio.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        try {
            super.onCreate()
            createChannel()
            startForeground(NOTIFICATION_ID, buildNotification())
            setMediaNotificationProvider(
                DefaultMediaNotificationProvider.Builder(this)
                    .setNotificationId(NOTIFICATION_ID)
                    .setChannelId(CHANNEL_ID)
                    .build()
            )
            val sessionActivity = PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
            mediaSession = MediaSession.Builder(this, PlayerEngine.player(this))
                .setSessionActivity(sessionActivity)
                .build()
            mediaSession?.let { addSession(it) }
        } catch (e: Exception) {
            AppLog.logAction(this, "PlaybackService onCreate FALLO: ${e.message}")
            runCatching { mediaSession?.release() }
            mediaSession = null
            stopSelf()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Si el usuario quita la app de recientes y no está sonando,
        // el servicio se apaga; si suena en segundo plano, sigue.
        val exo = PlayerEngine.player(this)
        if (!exo.playWhenReady || exo.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { mediaSession?.release() }
        mediaSession = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "Reproducción", NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(PlayerEngine.currentTitle ?: "PocoyiTUBE")
            .setContentText(PlayerEngine.currentAuthor ?: "Reproduciendo")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "pocoyitube_playback"
        private const val NOTIFICATION_ID = 1001
    }
}
