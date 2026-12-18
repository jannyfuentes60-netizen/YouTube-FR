package djfaraon.pocoyitube.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import djfaraon.pocoyitube.MainActivity
import djfaraon.pocoyitube.core.InnerTube
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.core.YtComment
import djfaraon.pocoyitube.core.YtVideo
import djfaraon.pocoyitube.core.YtWatchInfo
import djfaraon.pocoyitube.player.DownloadManager
import djfaraon.pocoyitube.player.PlayerEngine
import djfaraon.pocoyitube.player.ResolvedStreams
import djfaraon.pocoyitube.player.StreamResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Página de video como la oficial: reproductor 16:9 arriba,
 * título, canal + Suscribirse, pills (Me gusta|No me gusta,
 * Compartir, Descargar, Calidad), descripción y comentarios en
 * hoja, siguientes. Se arrastra hacia abajo al miniplayer
 * ([fraction] 0 completo → 1 mini, lo mueve App/Navigator).
 */
@Composable
fun WatchScreen(
    video: YtVideo,
    fraction: Float,
    onMinimize: () -> Unit,
    onDragBy: (Float) -> Unit,
    onDragSettle: (Float) -> Unit,
) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected = nav.account.connected

    var info by remember(video.id) { mutableStateOf<YtWatchInfo?>(null) }
    var resolved by remember(video.id) {
        mutableStateOf<ResolvedStreams?>(StreamResolver.cached(video.id))
    }
    var playError by remember(video.id) { mutableStateOf<String?>(null) }
    var liked by remember(video.id) { mutableStateOf(false) }
    var disliked by remember(video.id) { mutableStateOf(false) }
    var subscribed by remember(video.id) { mutableStateOf(false) }
    var descSheet by remember(video.id) { mutableStateOf(false) }
    var commentsSheet by remember(video.id) { mutableStateOf(false) }
    var comments by remember(video.id) { mutableStateOf<List<YtComment>>(emptyList()) }
    var commentsLoading by remember(video.id) { mutableStateOf(false) }
    var commentsError by remember(video.id) { mutableStateOf<String?>(null) }
    var settingsSheet by remember { mutableStateOf(false) }
    var qualitySheet by remember { mutableStateOf(false) }
    var speedSheet by remember { mutableStateOf(false) }
    var menuVideo by remember { mutableStateOf<YtVideo?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    SideEffect { nav.watchFullscreen = fullscreen }

    val title = info?.title?.takeIf { it.isNotBlank() } ?: video.title
    val channelName = info?.channelName ?: video.channelName
    val channelId = info?.channelId ?: video.channelId
    val channelAvatar = info?.channelAvatar ?: video.channelAvatar
    val related = info?.related.orEmpty().distinctBy { it.id }
    val relatedVideos = related.filter { !it.isShort }
    val relatedShorts = related.filter { it.isShort }
    val nextVideo = relatedVideos.firstOrNull { it.id != video.id }

    fun startPlayback(force: Boolean = false) {
        scope.launch {
            try {
                playError = null
                val streams = withContext(Dispatchers.IO) {
                    StreamResolver.resolve(context, video.id, force)
                }
                resolved = streams
                val cap = if (Prefs.qualityCap > 0) Prefs.qualityCap else 1080
                val already = PlayerEngine.currentVideo?.id == video.id
                PlayerEngine.play(
                    context,
                    video.copy(title = title, channelName = channelName),
                    streams, cap,
                    if (already) PlayerEngine.positionMs() else 0,
                )
            } catch (e: Exception) {
                playError = e.message
                    ?: "Este video no se pudo reproducir (${e.javaClass.simpleName})."
            }
        }
    }

    fun loadComments() {
        if (commentsLoading || comments.isNotEmpty()) return
        val cont = info?.commentsContinuation ?: return
        commentsLoading = true
        commentsError = null
        scope.launch {
            try {
                comments = withContext(Dispatchers.IO) {
                    InnerTube.comments(context, cont, connected)
                }
                if (comments.isEmpty()) commentsError = "Todavía no hay comentarios."
            } catch (e: Exception) {
                commentsError = "No se pudieron cargar los comentarios."
            } finally {
                commentsLoading = false
            }
        }
    }

    LaunchedEffect(video.id) {
        if (PlayerEngine.currentVideo?.id != video.id) startPlayback()
        runCatching {
            withContext(Dispatchers.IO) { InnerTube.watch(context, video.id, connected) }
        }.getOrNull()?.let {
            info = it
            subscribed = it.subscribed
        }
    }
    // Comentarios por adelantado para la vista previa oficial.
    LaunchedEffect(info?.commentsContinuation) { loadComments() }

    LaunchedEffect(video.id, nextVideo?.id) {
        PlayerEngine.onEnded = {
            if (Prefs.autoplayNext) nextVideo?.let { nav.openVideo(it) }
        }
    }
    DisposableEffect(video.id) {
        onDispose {
            PlayerEngine.onEnded = null
            nav.watchFullscreen = false
        }
    }

    fun setFullscreen(value: Boolean) {
        fullscreen = value
        val activity = context as? Activity ?: return
        activity.requestedOrientation = if (value) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        val controller = WindowCompat.getInsetsController(
            activity.window, activity.window.decorView,
        )
        if (value) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler(enabled = fullscreen) { setFullscreen(false) }
    DisposableEffect(Unit) {
        onDispose {
            val activity = context as? Activity
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.let {
                WindowCompat.getInsetsController(it.window, it.window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    fun toggleLike() {
        if (!nav.requireAccount()) return
        val now = !liked
        liked = now
        if (now) disliked = false
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (now) InnerTube.like(context, video.id)
                else InnerTube.removeLike(context, video.id)
            }.onFailure {
                withContext(Dispatchers.Main) {
                    liked = !now
                    toast(context, "No se pudo guardar tu Me gusta")
                }
            }
        }
    }

    fun toggleDislike() {
        if (!nav.requireAccount()) return
        val now = !disliked
        disliked = now
        if (now) liked = false
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (now) InnerTube.dislike(context, video.id)
                else InnerTube.removeLike(context, video.id)
            }.onFailure {
                withContext(Dispatchers.Main) {
                    disliked = !now
                    toast(context, "No se pudo guardar")
                }
            }
        }
    }

    fun toggleSubscribe() {
        if (!nav.requireAccount()) return
        val id = channelId
        if (id == null) {
            toast(context, "Este video no trae canal para suscribirte")
            return
        }
        val now = !subscribed
        subscribed = now
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (now) InnerTube.subscribe(context, id)
                else InnerTube.unsubscribe(context, id)
            }.onFailure {
                withContext(Dispatchers.Main) {
                    subscribed = !now
                    toast(context, "No se pudo cambiar la suscripción")
                }
            }
        }
    }

    val detailsAlpha = (1f - fraction * 1.7f).coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxSize()
            .background(pal.bg.copy(alpha = (1f - fraction).coerceIn(0f, 1f))),
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!fullscreen) Spacer(Modifier.statusBarsPadding())
            PlayerArea(
                video = video,
                fullscreen = fullscreen,
                minimized = fraction > 0.05f,
                playError = playError,
                onRetry = { startPlayback(force = true) },
                onMinimize = { if (fullscreen) setFullscreen(false) else onMinimize() },
                onFullscreen = { setFullscreen(!fullscreen) },
                onPip = { (context as? MainActivity)?.enterPip() },
                onSettings = { settingsSheet = true },
                onMenu = { menuVideo = video.copy(title = title, channelName = channelName, channelId = channelId) },
                onNext = nextVideo?.let { next -> { nav.openVideo(next) } },
                onDragBy = onDragBy,
                onDragSettle = onDragSettle,
                modifier = if (fullscreen) Modifier.fillMaxSize()
                else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
            if (!fullscreen) {
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = detailsAlpha },
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item(key = "header") {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                            Text(
                                title, color = pal.text, fontSize = 18.sp,
                                fontWeight = FontWeight.Medium, lineHeight = 24.sp,
                                maxLines = 3, overflow = TextOverflow.Ellipsis,
                            )
                            val meta = listOfNotNull(
                                info?.viewCountText ?: video.viewCountText,
                                info?.publishedText ?: video.publishedText,
                            ).filter { it.isNotBlank() }.joinToString(" • ")
                            if (meta.isNotBlank() || !info?.description.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .ytClickable { descSheet = true },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        meta, color = pal.subtext, fontSize = 12.5.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (!info?.description.isNullOrBlank()) {
                                        Text(
                                            "  …más", color = pal.text, fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .ytClickable { nav.openChannel(channelId) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Avatar(channelAvatar, channelName, 40.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            channelName, color = pal.text,
                                            fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                        info?.subscriberCountText?.let {
                                            Text(it, color = pal.subtext, fontSize = 12.sp,
                                                maxLines = 1)
                                        }
                                    }
                                }
                                SubscribeButton(subscribed, onClick = { toggleSubscribe() })
                            }
                            Spacer(Modifier.height(14.dp))
                            // Pills oficiales planas.
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item(key = "like-dislike") {
                                    Row(
                                        Modifier
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(pal.chip),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            Modifier
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(
                                                    topStart = 18.dp, bottomStart = 18.dp))
                                                .ytClickable { toggleLike() }
                                                .padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                if (liked) YtIcons.LikeFilled else YtIcons.Like,
                                                "Me gusta", tint = pal.text,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            info?.likeCountText?.let {
                                                Spacer(Modifier.width(6.dp))
                                                Text(it, color = pal.text, fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Medium)
                                            }
                                        }
                                        Box(
                                            Modifier.width(1.dp).height(20.dp)
                                                .background(pal.divider),
                                        )
                                        Box(
                                            Modifier
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(
                                                    topEnd = 18.dp, bottomEnd = 18.dp))
                                                .ytClickable { toggleDislike() }
                                                .padding(horizontal = 12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                if (disliked) YtIcons.DislikeFilled
                                                else YtIcons.Dislike,
                                                "No me gusta", tint = pal.text,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                                item(key = "share") {
                                    ActionPill(YtIcons.Share, "Compartir", onClick = {
                                        shareVideo(context, video.copy(title = title))
                                    })
                                }
                                item(key = "download") {
                                    val item = DownloadManager.items
                                        .firstOrNull { it.videoId == video.id }
                                    val label = when {
                                        item == null -> "Descargar"
                                        item.state == "done" -> "Descargado"
                                        item.state == "error" -> "Reintentar"
                                        else -> "Descargando ${(item.progress * 100).toInt()}%"
                                    }
                                    ActionPill(
                                        if (item?.state == "done") YtIcons.Check
                                        else YtIcons.Download,
                                        label,
                                        onClick = {
                                            if (item?.state == "done") {
                                                toast(context, "Ya está en Tú → Descargas")
                                            } else {
                                                scope.launch {
                                                    val error = downloadVideo(
                                                        context,
                                                        video.copy(
                                                            title = title,
                                                            channelName = channelName,
                                                        ),
                                                    )
                                                    toast(
                                                        context,
                                                        error
                                                            ?: "Descargando: míralo en Tú → Descargas",
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                                item(key = "quality") {
                                    ActionPill(
                                        YtIcons.Sliders,
                                        PlayerEngine.currentHeight?.let { "${it}p" }
                                            ?: "Calidad",
                                        onClick = { qualitySheet = true },
                                    )
                                }
                            }
                            // Vista previa de comentarios oficial.
                            Spacer(Modifier.height(16.dp))
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(pal.surface)
                                    .ytClickable {
                                        commentsSheet = true
                                        loadComments()
                                    }
                                    .padding(12.dp),
                            ) {
                                Text(
                                    "Comentarios" +
                                        (info?.commentsCountText?.let { "  $it" } ?: ""),
                                    color = pal.text, fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(8.dp))
                                val preview = comments.firstOrNull()
                                when {
                                    preview != null -> Row(
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Avatar(preview.avatar, preview.author, 28.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            preview.text, color = pal.text,
                                            fontSize = 13.5.sp, lineHeight = 18.sp,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    commentsLoading -> Text(
                                        "Cargando comentarios…", color = pal.subtext,
                                        fontSize = 13.5.sp,
                                    )
                                    commentsError != null -> Text(
                                        commentsError!!, color = pal.subtext,
                                        fontSize = 13.5.sp,
                                    )
                                    info == null -> Text(
                                        "Cargando…", color = pal.subtext, fontSize = 13.5.sp,
                                    )
                                    else -> Text(
                                        "Este video no trae comentarios disponibles.",
                                        color = pal.subtext, fontSize = 13.5.sp,
                                    )
                                }
                            }
                        }
                    }
                    items(relatedVideos.take(3), key = { it.id }) { next ->
                        CompactRow(
                            video = next,
                            onOpen = { nav.openVideo(it) },
                            onMenu = { menuVideo = it },
                        )
                    }
                    if (relatedShorts.isNotEmpty()) {
                        item(key = "related-shorts") {
                            ShortsShelf(relatedShorts, onOpen = { nav.openShort(it) })
                        }
                    }
                    items(relatedVideos.drop(3), key = { it.id }) { next ->
                        CompactRow(
                            video = next,
                            onOpen = { nav.openVideo(it) },
                            onMenu = { menuVideo = it },
                        )
                    }
                    if (info == null) {
                        item(key = "loading-related") {
                            Box(
                                Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = pal.subtext, modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hoja de descripción oficial.
        YtSheet(
            visible = descSheet,
            onDismiss = { descSheet = false },
            maxHeightFraction = 0.85f,
        ) {
            SheetHeader("Descripción") { descSheet = false }
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    title, color = pal.text, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, lineHeight = 22.sp,
                )
                val meta = listOfNotNull(
                    info?.viewCountText ?: video.viewCountText,
                    info?.publishedText ?: video.publishedText,
                    info?.likeCountText?.let { "$it Me gusta" },
                ).filter { it.isNotBlank() }.joinToString(" • ")
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(meta, color = pal.subtext, fontSize = 12.5.sp)
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(pal.divider))
            }
            SheetScrollText(
                info?.description?.takeIf { it.isNotBlank() }
                    ?: "Este video no trae descripción.",
            )
        }

        // Hoja de comentarios oficial.
        YtSheet(
            visible = commentsSheet,
            onDismiss = { commentsSheet = false },
            maxHeightFraction = 0.88f,
        ) {
            SheetHeader(
                "Comentarios" + (info?.commentsCountText?.let { "  $it" } ?: ""),
            ) { commentsSheet = false }
            when {
                commentsLoading && comments.isEmpty() -> Box(
                    Modifier.fillMaxWidth().height(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = pal.subtext, modifier = Modifier.size(30.dp),
                        strokeWidth = 2.5.dp,
                    )
                }
                commentsError != null && comments.isEmpty() -> Text(
                    commentsError!!, color = pal.subtext, fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                )
                else -> LazyColumn(Modifier.fillMaxWidth()) {
                    items(comments.size, key = { it }) { i ->
                        CommentRow(comments[i])
                    }
                }
            }
        }

        // Ajustes del reproductor como el oficial: el engrane
        // abre Calidad y Velocidad de reproducción, cada una
        // con su valor actual y su hoja.
        YtSheet(visible = settingsSheet, onDismiss = { settingsSheet = false }) {
            SheetHeader("Ajustes") { settingsSheet = false }
            MenuRow(
                icon = YtIcons.Sliders,
                label = "Calidad",
                subtitle = PlayerEngine.currentHeight?.let { "${it}p" }
                    ?: "Cargando…",
                onClick = {
                    settingsSheet = false
                    qualitySheet = true
                },
            )
            MenuRow(
                icon = YtIcons.Speed,
                label = "Velocidad de reproducción",
                subtitle = speedLabel(PlayerEngine.playbackSpeed),
                onClick = {
                    settingsSheet = false
                    speedSheet = true
                },
            )
        }

        // Hoja de velocidad oficial 0.25x–2x con check en la
        // actual (PlayerEngine.setSpeed / playbackSpeed; se
        // conserva entre videos y calidades).
        YtSheet(visible = speedSheet, onDismiss = { speedSheet = false }) {
            SheetHeader("Velocidad de reproducción") { speedSheet = false }
            listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
                .forEach { speed ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .ytClickable {
                                speedSheet = false
                                PlayerEngine.setSpeed(speed)
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            speedLabel(speed), color = pal.text,
                            fontSize = 15.sp, modifier = Modifier.weight(1f),
                        )
                        if (kotlin.math.abs(
                                PlayerEngine.playbackSpeed - speed,
                            ) < 0.01f
                        ) {
                            Icon(
                                YtIcons.Check, null, tint = pal.text,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
        }

        // Hoja de calidad con alturas reales del stream
        // (PlayerEngine.setQuality / currentHeight).
        YtSheet(visible = qualitySheet, onDismiss = { qualitySheet = false }) {
            SheetHeader("Calidad") { qualitySheet = false }
            val heights = resolved?.heights().orEmpty()
                .ifEmpty { PlayerEngine.currentHeights }
            if (heights.isEmpty()) {
                Text(
                    "Todavía no hay calidades: espera a que cargue el video.",
                    color = pal.subtext, fontSize = 13.5.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            } else {
                heights.sortedDescending().forEach { height ->
                    MenuRow(
                        icon = YtIcons.Sliders,
                        label = "${height}p",
                        subtitle = when (height) {
                            2160 -> "4K"
                            1440 -> "2K"
                            1080 -> "Full HD"
                            720 -> "HD"
                            else -> null
                        },
                        onClick = {
                            qualitySheet = false
                            PlayerEngine.setQuality(context, height)
                        },
                        trailing = {
                            if (PlayerEngine.currentHeight == height) {
                                Icon(YtIcons.Check, null, tint = pal.text,
                                    modifier = Modifier.size(20.dp))
                            }
                        },
                    )
                }
            }
        }

        VideoMenuSheet(
            video = menuVideo,
            onDismiss = { menuVideo = null },
            onChannel = { nav.openChannel(it.channelId) },
            onDownload = { v ->
                scope.launch {
                    val error = downloadVideo(context, v)
                    toast(context, error ?: "Descargando: míralo en Tú → Descargas")
                }
            },
        )
    }
}

/** Etiqueta oficial de velocidad: 1x se lee "Normal". */
private fun speedLabel(speed: Float): String = when {
    kotlin.math.abs(speed - 1f) < 0.01f -> "Normal"
    speed == speed.toInt().toFloat() -> "${speed.toInt()}x"
    else -> "${speed}x"
}

/**
 * Reproductor con controles oficiales planos: toque muestra/
 * esconde, doble toque ±10 s con indicador, arrastre hacia
 * abajo al miniplayer, progreso arrastrable con burbuja.
 */
@Composable
private fun PlayerArea(
    video: YtVideo,
    fullscreen: Boolean,
    minimized: Boolean,
    playError: String?,
    onRetry: () -> Unit,
    onMinimize: () -> Unit,
    onFullscreen: () -> Unit,
    onPip: () -> Unit,
    onSettings: () -> Unit,
    onMenu: () -> Unit,
    onNext: (() -> Unit)?,
    onDragBy: (Float) -> Unit,
    onDragSettle: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val playing = PlayerEngine.isPlaying
    val buffering = PlayerEngine.isBuffering
    var controlsVisible by remember(video.id) { mutableStateOf(true) }
    var position by remember(video.id) { mutableLongStateOf(0L) }
    var duration by remember(video.id) { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableStateOf(0f) }
    // Indicador doble toque: lado (-1/1), segundos acumulados.
    var seekSide by remember { mutableIntStateOf(0) }
    var seekSeconds by remember { mutableIntStateOf(0) }
    var seekKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(video.id) {
        while (true) {
            if (!scrubbing && PlayerEngine.currentVideo?.id == video.id) {
                position = PlayerEngine.positionMs()
                duration = PlayerEngine.durationMs()
            }
            delay(250)
        }
    }
    LaunchedEffect(controlsVisible, playing, scrubbing) {
        if (controlsVisible && playing && !scrubbing) {
            delay(2800)
            controlsVisible = false
        }
    }
    LaunchedEffect(seekKey) {
        if (seekKey == 0) return@LaunchedEffect
        delay(700)
        seekSide = 0
        seekSeconds = 0
    }

    val dragTracker = remember { VelocityTracker() }
    Box(modifier.background(Color.Black)) {
        Thumb(video.thumbUrl, Modifier.fillMaxSize())
        AndroidView(
            factory = { ctx -> makePlayerView(ctx, zoom = false) },
            update = { view -> view.player = PlayerEngine.player(context) },
            modifier = Modifier.fillMaxSize(),
        )
        if (!minimized) {
            // Gestos oficiales sobre el video.
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(video.id, fullscreen) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                val side = if (offset.x < size.width / 2f) -1 else 1
                                if (seekSide != side) seekSeconds = 0
                                seekSide = side
                                seekSeconds += 10
                                seekKey++
                                val target = (PlayerEngine.positionMs() +
                                    side * 10_000L).coerceAtLeast(0)
                                PlayerEngine.seekTo(target)
                                position = target
                            },
                        )
                    }
                    .then(
                        if (fullscreen) Modifier else Modifier.pointerInput(video.id) {
                            detectVerticalDragGestures(
                                onDragStart = { dragTracker.resetTracking() },
                                onDragEnd = {
                                    onDragSettle(dragTracker.calculateVelocity().y)
                                },
                                onDragCancel = { onDragSettle(0f) },
                            ) { change, dragAmount ->
                                change.consume()
                                dragTracker.addPosition(
                                    change.uptimeMillis, change.position,
                                )
                                onDragBy(dragAmount)
                            }
                        },
                    ),
            )
        }

        // Indicador ±10 s oficial: semicírculo + flecha + texto.
        if (seekSide != 0) {
            Box(
                Modifier
                    .align(
                        if (seekSide < 0) Alignment.CenterStart
                        else Alignment.CenterEnd,
                    )
                    .size(240.dp)
                    .offset(x = if (seekSide < 0) (-120).dp else 120.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)),
            )
            Column(
                Modifier
                    .align(
                        if (seekSide < 0) Alignment.CenterStart
                        else Alignment.CenterEnd,
                    )
                    .padding(horizontal = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (seekSide < 0) YtIcons.Rewind else YtIcons.Forward,
                        null, tint = Color.White, modifier = Modifier.size(44.dp),
                    )
                    Text(
                        "10", color = Color.White, fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "$seekSeconds segundos", color = Color.White,
                    fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
                )
            }
        }

        if (buffering && playError == null && !minimized) {
            CircularProgressIndicator(
                color = Color.White, strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center).size(44.dp),
            )
        }
        if ((playError != null || PlayerEngine.errorMessage != null) && !minimized) {
            Column(
                Modifier.align(Alignment.Center).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    playError ?: PlayerEngine.errorMessage!!,
                    color = Color.White, fontSize = 14.5.sp, lineHeight = 20.sp,
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .ytClickable(onClick = onRetry)
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Reintentar", color = Color.Black, fontWeight = FontWeight.Medium)
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible && !minimized,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.45f), Color.Transparent,
                                Color.Transparent, Color.Black.copy(alpha = 0.55f),
                            ),
                        ),
                    ),
                )
                // Arriba: bajar (minimizar), PiP, ajustes, menú.
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .then(if (fullscreen) Modifier.statusBarsPadding() else Modifier)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    YtIconButton(
                        YtIcons.ChevronDown,
                        if (fullscreen) "Salir de pantalla completa" else "Minimizar",
                        onClick = onMinimize, tint = Color.White,
                    )
                    Spacer(Modifier.weight(1f))
                    YtIconButton(
                        YtIcons.Pip, "Imagen en imagen",
                        onClick = onPip, tint = Color.White,
                    )
                    YtIconButton(
                        YtIcons.Settings, "Ajustes",
                        onClick = onSettings, tint = Color.White,
                    )
                    YtIconButton(
                        YtIcons.MoreHoriz, "Más opciones",
                        onClick = onMenu, tint = Color.White,
                    )
                }
                // Centro: play/pausa oficial (+ siguiente en fullscreen).
                Row(
                    Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                ) {
                    if (fullscreen && onNext != null) {
                        Spacer(Modifier.size(56.dp))
                    }
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .ytClickable {
                                PlayerEngine.togglePlayPause()
                                controlsVisible = true
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (playing) YtIcons.Pause else YtIcons.Play,
                            if (playing) "Pausar" else "Reproducir",
                            tint = Color.White, modifier = Modifier.size(36.dp),
                        )
                    }
                    if (fullscreen && onNext != null) {
                        Box(
                            Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .ytClickable(onClick = onNext),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                YtIcons.Next, "Siguiente",
                                tint = Color.White, modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }
                // Abajo: tiempos, pantalla completa y progreso.
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .then(if (fullscreen) Modifier.navigationBarsPadding() else Modifier),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val shownMs = if (scrubbing) {
                            (scrubFraction * duration).toLong()
                        } else position
                        Text(
                            "${formatMs(shownMs)} / ${formatMs(duration)}",
                            color = Color.White, fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        YtIconButton(
                            YtIcons.Fullscreen,
                            if (fullscreen) "Salir de pantalla completa"
                            else "Pantalla completa",
                            onClick = onFullscreen, tint = Color.White,
                            size = 44.dp, iconSize = 22.dp,
                        )
                    }
                    SeekBar(
                        fraction = if (scrubbing) scrubFraction
                        else if (duration > 0) {
                            (position.toFloat() / duration).coerceIn(0f, 1f)
                        } else 0f,
                        scrubbing = scrubbing,
                        bubbleText = formatMs((scrubFraction * duration).toLong()),
                        thumbUrl = video.thumbUrl,
                        onScrub = { f ->
                            scrubbing = true
                            scrubFraction = f
                            controlsVisible = true
                        },
                        onScrubEnd = { f ->
                            if (duration > 0) {
                                PlayerEngine.seekTo((f * duration).toLong())
                                position = (f * duration).toLong()
                            }
                            scrubbing = false
                            controlsVisible = true
                        },
                    )
                }
            }
        }
        // Progreso fino cuando los controles están escondidos.
        if (!controlsVisible && !minimized && duration > 0) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color.White.copy(alpha = 0.25f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(
                            (position.toFloat() / duration).coerceIn(0f, 1f),
                        )
                        .height(2.dp)
                        .background(YtRed),
                )
            }
        }
    }
}

/**
 * Barra de progreso oficial: pista fina, rojo, pulgar que crece
 * al arrastrar y burbuja con miniatura + tiempo encima.
 * La burbuja usa la miniatura del video (no hay fotograma exacto
 * sin decodificar: diferencia reportada).
 */
@Composable
private fun SeekBar(
    fraction: Float,
    scrubbing: Boolean,
    bubbleText: String,
    thumbUrl: String?,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
) {
    val density = LocalDensity.current
    val currentFraction by rememberUpdatedState(fraction)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(if (scrubbing) 132.dp else 36.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / size.width).coerceIn(0f, 1f)
                    onScrub(f)
                    onScrubEnd(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        onScrub((offset.x / size.width).coerceIn(0f, 1f))
                    },
                    onDragEnd = { currentOnScrubEnd(currentFraction) },
                    onDragCancel = { currentOnScrubEnd(currentFraction) },
                ) { change, _ ->
                    change.consume()
                    onScrub((change.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val thumbX = (fraction * widthPx).roundToInt()
        // Burbuja de vista previa al arrastrar.
        if (scrubbing) {
            val bubbleWidthPx = with(density) { 128.dp.toPx() }
            val bubbleX = (thumbX - bubbleWidthPx / 2)
                .coerceIn(8f, (widthPx - bubbleWidthPx - 8f).coerceAtLeast(8f))
            Column(
                Modifier
                    .offset { IntOffset(bubbleX.roundToInt(), 0) }
                    .width(128.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .width(128.dp)
                        .height(72.dp)
                        .clip(RoundedCornerShape(8.dp)),
                ) {
                    Thumb(thumbUrl, Modifier.fillMaxSize(), widthPx = 320, heightPx = 180)
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        bubbleText, color = Color.White, fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        // Pista + progreso + pulgar, pegados abajo.
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(36.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (scrubbing) 4.dp else 3.dp)
                    .background(Color.White.copy(alpha = 0.35f)),
            )
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(if (scrubbing) 4.dp else 3.dp)
                    .background(YtRed),
            )
            val thumbSize = if (scrubbing) 16.dp else 12.dp
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            thumbX - with(density) { thumbSize.toPx() / 2 }.roundToInt(),
                            0,
                        )
                    }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(YtRed),
            )
        }
    }
}
