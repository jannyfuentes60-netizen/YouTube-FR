package djfaraon.pocoyitube

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.util.Rational
import djfaraon.pocoyitube.downloads.DownloadEngine
import djfaraon.pocoyitube.engine.InnerTubeHttp
import djfaraon.pocoyitube.engine.StreamResolver
import djfaraon.pocoyitube.host.YouTubeLoginView
import djfaraon.pocoyitube.host.YouTubeLoginViewFactory
import djfaraon.pocoyitube.player.PlayerEngine
import djfaraon.pocoyitube.player.VideoViewFactory
import djfaraon.pocoyitube.session.YouTubeSession
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Host nativo de PocoyiTUBE (YouTube general). Dart pinta la
 * interfaz liquid glass; aquí viven InnerTube (HTTP + auth),
 * la escalera de streams (IOS→ANDROID→…), ExoPlayer, PiP,
 * descargas y el login dentro de la app.
 */
class MainActivity : FlutterActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pipChannel: MethodChannel? = null
    private var pendingSharedText: String? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val messenger = flutterEngine.dartExecutor.binaryMessenger
        flutterEngine.platformViewsController.registry.registerViewFactory(
            YouTubeLoginView.VIEW_TYPE, YouTubeLoginViewFactory()
        )
        flutterEngine.platformViewsController.registry.registerViewFactory(
            "djfaraon.pocoyitube/video-view", VideoViewFactory()
        )

        EventChannel(messenger, "djfaraon.pocoyitube/player-events")
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                    PlayerEngine.eventSink = events
                    PlayerEngine.emitState()
                }

                override fun onCancel(arguments: Any?) {
                    PlayerEngine.eventSink = null
                }
            })
        EventChannel(messenger, "djfaraon.pocoyitube/download-events")
            .setStreamHandler(object : EventChannel.StreamHandler {
                override fun onListen(arguments: Any?, events: EventChannel.EventSink?) {
                    DownloadEngine.eventSink = events
                }

                override fun onCancel(arguments: Any?) {
                    DownloadEngine.eventSink = null
                }
            })

        pipChannel = MethodChannel(messenger, "djfaraon.pocoyitube/host")
        pipChannel?.setMethodCallHandler { call, result ->
            when (call.method) {
                "innertubePost" -> {
                    val path = call.argument<String>("path") ?: ""
                    val body = call.argument<String>("body") ?: "{}"
                    val auth = call.argument<Boolean>("auth") ?: false
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                InnerTubeHttp.post(this@MainActivity, path, body, auth)
                            }
                        }.onSuccess { result.success(it) }
                            .onFailure { result.error("innertube", it.message, null) }
                    }
                }
                "suggestions" -> {
                    val query = call.argument<String>("query") ?: ""
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { InnerTubeHttp.suggestions(query) }
                        }.onSuccess { result.success(it) }
                            .onFailure { result.error("suggestions", it.message, null) }
                    }
                }
                "resolve" -> {
                    val videoId = call.argument<String>("videoId") ?: ""
                    val maxHeight =
                        (call.argument<Number>("maxHeight") ?: 1080).toInt()
                    scope.launch {
                        runCatching {
                            StreamResolver.resolve(
                                this@MainActivity, videoId, maxHeight
                            ).toMap()
                        }.onSuccess { result.success(it) }
                            .onFailure {
                                // Error EXACTO por cliente, tal cual
                                // lo armó la escalera.
                                result.error(
                                    "resolve",
                                    it.message ?: it.javaClass.simpleName,
                                    null,
                                )
                            }
                    }
                }
                "play" -> {
                    val videoId = call.argument<String>("videoId") ?: ""
                    val title = call.argument<String>("title")
                    val author = call.argument<String>("author")
                    val thumbnail = call.argument<String>("thumbnail")
                    val loop = call.argument<Boolean>("loop") ?: false
                    val maxHeight =
                        (call.argument<Number>("maxHeight") ?: 1080).toInt()
                    scope.launch {
                        runCatching {
                            val resolved = StreamResolver.resolve(
                                this@MainActivity, videoId, maxHeight
                            )
                            PlayerEngine.play(
                                this@MainActivity, resolved, title, author, thumbnail,
                                loop = loop
                            )
                            PlayerEngine.stateMap()
                        }.onSuccess { result.success(it) }
                            .onFailure {
                                // Error EXACTO (qué dijo cada
                                // cliente) en pantalla vía estado
                                // y en la excepción del canal.
                                val message = it.message
                                    ?: it.javaClass.simpleName
                                PlayerEngine.reportError(
                                    this@MainActivity, videoId, title,
                                    author, thumbnail, message,
                                )
                                result.error("play", message, null)
                            }
                    }
                }
                "playResolved" -> {
                    // Reproducir con un resolve ya hecho (Shorts precarga).
                    val videoId = call.argument<String>("videoId") ?: ""
                    val title = call.argument<String>("title")
                    val author = call.argument<String>("author")
                    val thumbnail = call.argument<String>("thumbnail")
                    val loop = call.argument<Boolean>("loop") ?: false
                    val maxHeight =
                        (call.argument<Number>("maxHeight") ?: 1080).toInt()
                    scope.launch {
                        runCatching {
                            val resolved = StreamResolver.resolve(
                                this@MainActivity, videoId, maxHeight
                            )
                            PlayerEngine.play(
                                this@MainActivity, resolved, title, author, thumbnail,
                                loop = loop
                            )
                            PlayerEngine.stateMap()
                        }.onSuccess { result.success(it) }
                            .onFailure {
                                // Error EXACTO (qué dijo cada
                                // cliente) en pantalla vía estado
                                // y en la excepción del canal.
                                val message = it.message
                                    ?: it.javaClass.simpleName
                                PlayerEngine.reportError(
                                    this@MainActivity, videoId, title,
                                    author, thumbnail, message,
                                )
                                result.error("play", message, null)
                            }
                    }
                }
                "pause" -> { PlayerEngine.pause(); result.success(null) }
                "resume" -> { PlayerEngine.resume(); result.success(null) }
                "seekTo" -> {
                    PlayerEngine.seekTo((call.argument<Number>("positionMs") ?: 0).toLong())
                    result.success(null)
                }
                "setSpeed" -> {
                    PlayerEngine.setSpeed((call.argument<Number>("speed") ?: 1).toFloat())
                    result.success(null)
                }
                "setLoop" -> {
                    PlayerEngine.setLoop(call.argument<Boolean>("loop") ?: false)
                    result.success(null)
                }
                "setBackground" -> {
                    PlayerEngine.backgroundEnabled =
                        call.argument<Boolean>("enabled") ?: true
                    result.success(null)
                }
                "stop" -> { PlayerEngine.stop(this); result.success(null) }
                "playerState" -> result.success(PlayerEngine.stateMap())
                "enterPip" -> result.success(enterPip())
                "account" -> {
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                YouTubeSession.refreshAccount(this@MainActivity).toMap()
                            }
                        }.onSuccess { result.success(it) }
                            .onFailure {
                                result.success(YouTubeSession.cachedAccount(this@MainActivity).toMap())
                            }
                    }
                }
                "cachedAccount" ->
                    result.success(YouTubeSession.cachedAccount(this).toMap())
                "captureLogin" -> {
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                YouTubeSession.captureFromWebView(this@MainActivity).toMap()
                            }
                        }.onSuccess { result.success(it) }
                            .onFailure { result.error("login", it.message, null) }
                    }
                }
                "disconnect" -> {
                    YouTubeSession.disconnect(this)
                    result.success(YouTubeSession.cachedAccount(this).toMap())
                }
                "startDownload" -> {
                    DownloadEngine.start(
                        this,
                        call.argument<String>("videoId") ?: "",
                        call.argument<String>("title") ?: "",
                        call.argument<String>("author") ?: "",
                        call.argument<String>("thumbnail"),
                    )
                    result.success(null)
                }
                "downloads" -> result.success(DownloadEngine.list(this))
                "deleteDownload" -> result.success(
                    DownloadEngine.delete(this, call.argument<String>("videoId") ?: "")
                )
                "sharedText" -> {
                    result.success(pendingSharedText)
                    pendingSharedText = null
                }
                else -> result.notImplemented()
            }
        }

        pendingSharedText = extractSharedText(intent)
        scope.launch(Dispatchers.IO) { StreamResolver.prewarm(this@MainActivity) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val text = extractSharedText(intent)
        if (text != null) {
            pipChannel?.invokeMethod("sharedText", text)
        }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
    }

    private fun enterPip(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            return false
        }
        val state = PlayerEngine.stateMap()
        val width = (state["videoWidth"] as? Int)?.takeIf { it > 0 } ?: 16
        val height = (state["videoHeight"] as? Int)?.takeIf { it > 0 } ?: 9
        val ratio = Rational(width, height).let {
            // PiP exige ratio entre 0.418 y 2.39.
            val value = it.toFloat()
            when {
                value > 2.39f -> Rational(239, 100)
                value < 0.418f -> Rational(418, 1000)
                else -> it
            }
        }
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(ratio)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setAutoEnterEnabled(true)
                    setSeamlessResizeEnabled(true)
                }
            }
            .build()
        return runCatching { enterPictureInPictureMode(params) }.getOrDefault(false)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipChannel?.invokeMethod("pipChanged", isInPictureInPictureMode)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // PiP automático al salir con video sonando (como Premium),
        // solo si Dart lo dejó activado vía setBackground.
        val state = PlayerEngine.stateMap()
        if (PlayerEngine.backgroundEnabled && state["playing"] == true &&
            state["videoId"] != null
        ) {
            enterPip()
        }
    }
}
