package djfaraon.pocoyitube.player

import android.content.Context
import android.view.View
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.flutter.plugin.common.StandardMessageCodec
import io.flutter.plugin.platform.PlatformView
import io.flutter.plugin.platform.PlatformViewFactory

/**
 * Superficie de video nativa (PlayerView sin controles: los
 * controles son de Dart, en liquid glass). resizeMode llega como
 * argumento: "fit" (16:9 en la página de video) o "zoom" (Shorts
 * a pantalla completa, recorte como el oficial).
 */
@OptIn(UnstableApi::class)
class VideoViewFactory : PlatformViewFactory(StandardMessageCodec.INSTANCE) {
    override fun create(context: Context, viewId: Int, args: Any?): PlatformView {
        val params = args as? Map<*, *>
        return VideoView(context, params?.get("resizeMode") as? String ?: "fit")
    }
}

@OptIn(UnstableApi::class)
class VideoView(context: Context, resizeMode: String) : PlatformView {
    private val playerView: PlayerView = PlayerView(context).apply {
        useController = false
        setShutterBackgroundColor(android.graphics.Color.BLACK)
        this.resizeMode = if (resizeMode == "zoom") {
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        } else {
            AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        player = PlayerEngine.player(context)
    }

    override fun getView(): View = playerView

    override fun dispose() {
        playerView.player = null
    }
}
