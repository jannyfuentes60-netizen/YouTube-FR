package djfaraon.pocoyitube.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * Página de video como la oficial: reproductor 16:9 fijo arriba
 * con controles propios de vidrio, título, canal + Suscribirse,
 * pills (like|dislike, Compartir, Descargar, Calidad),
 * descripción expandible, comentarios reales y siguientes.
 * Al salir sonando queda el miniplayer (lo pone Navigator.back).
 */
@Composable
fun WatchScreen(video: YtVideo) {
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
    var descExpanded by remember(video.id) { mutableStateOf(false) }
    var commentsExpanded by remember(video.id) { mutableStateOf(false) }
    var comments by remember(video.id) { mutableStateOf<List<YtComment>>(emptyList()) }
    var commentsLoading by remember(video.id) { mutableStateOf(false) }
    var commentsError by remember(video.id) { mutableStateOf<String?>(null) }
    var qualitySheet by remember { mutableStateOf(false) }
    var menuVideo by remember { mutableStateOf<YtVideo?>(null) }
    var fullscreen by remember { mutableStateOf(false) }

    val title = info?.title?.takeIf { it.isNotBlank() } ?: video.title
    val channelName = info?.channelName ?: video.channelName
    val channelId = info?.channelId ?: video.channelId
    val channelAvatar = info?.channelAvatar ?: video.channelAvatar

    fun startPlayback(force: Boolean = false) {
        scope.launch {
            try {
                playError = null
                val streams = withContext(Dispatchers.IO) {
                    StreamResolver.resolve(context, video.id, force)
                }
                resolved = streams
                val cap = if (Prefs.qualityCap > 0) Prefs.qualityCap else 2160
                val already = PlayerEngine.currentVideo?.id == video.id
                PlayerEngine.play(
                    context,
                    video.copy(title = title, channelName = channelName),
                    streams, cap,
                    if (already) PlayerEngine.positionMs() else 0,
                )
            } catch (e: Exception) {
                // Error exacto (qué dijo cada cliente), no genérico.
                playError = e.message
                    ?: "Este video no se pudo reproducir (${e.javaClass.simpleName})."
            }
        }
    }

    LaunchedEffect(video.id) {
        // Si ya suena (vuelta del miniplayer) no se reinicia.
        if (PlayerEngine.currentVideo?.id != video.id) startPlayback()
        runCatching {
            withContext(Dispatchers.IO) { InnerTube.watch(context, video.id, connected) }
        }.getOrNull()?.let {
            info = it
            subscribed = it.subscribed
        }
    }

    // Autoplay del siguiente según Prefs, vía PlayerEngine.onEnded.
    val related = info?.related.orEmpty().distinctBy { it.id }
    LaunchedEffect(video.id, related.firstOrNull()?.id) {
        PlayerEngine.onEnded = {
            if (Prefs.autoplayNext) {
                related.firstOrNull { !it.isShort && it.id != video.id }?.let { next ->
                    nav.openVideo(next)
                }
            }
        }
    }
    DisposableEffect(video.id) {
        onDispose { PlayerEngine.onEnded = null }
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

    fun loadComments() {
        if (commentsLoading || comments.isNotEmpty()) return
        val cont = info?.commentsContinuation
        if (cont == null) {
            commentsError = "Este video no trae comentarios disponibles."
            return
        }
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

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.fillMaxSize()) {
            if (!fullscreen) Spacer(Modifier.statusBarsPadding())
            PlayerArea(
                video = video,
                fullscreen = fullscreen,
                playError = playError,
                onRetry = { startPlayback(force = true) },
                onBack = { if (fullscreen) setFullscreen(false) else nav.back() },
                onFullscreen = { setFullscreen(!fullscreen) },
                onPip = { (context as? MainActivity)?.enterPip() },
                onQuality = { qualitySheet = true },
                qualityLabel = PlayerEngine.currentHeight?.let { "${it}p" },
                modifier = if (fullscreen) Modifier.fillMaxSize()
                else Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
            if (!fullscreen) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        bottom = 32.dp,
                    ),
                ) {
                    item(key = "header") {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                            Text(
                                title, color = pal.text, fontSize = 18.sp,
                                fontWeight = FontWeight.Bold, lineHeight = 24.sp,
                                maxLines = 3, overflow = TextOverflow.Ellipsis,
                            )
                            val meta = listOfNotNull(
                                info?.viewCountText ?: video.viewCountText,
                                info?.publishedText ?: video.publishedText,
                            ).filter { it.isNotBlank() }.joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(meta, color = pal.subtext, fontSize = 12.5.sp)
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(
                                    Modifier.weight(1f)
                                        .pressable(scaleDown = 0.98f) {
                                            nav.openChannel(channelId)
                                        },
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
                            // Pills de vidrio oficiales.
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item(key = "like-dislike") {
                                    Row(
                                        Modifier.height(36.dp)
                                            .glass(RoundedCornerShape(18.dp))
                                            .padding(horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            Modifier.pressable(scaleDown = 0.92f) {
                                                toggleLike()
                                            }.padding(horizontal = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            MorphIcon(
                                                if (liked) YtIcons.LikeFilled else YtIcons.Like,
                                                "Me gusta", pal.text, Modifier.size(20.dp),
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
                                            Modifier.pressable(scaleDown = 0.92f) {
                                                toggleDislike()
                                            }.padding(horizontal = 10.dp),
                                        ) {
                                            MorphIcon(
                                                if (disliked) YtIcons.DislikeFilled
                                                else YtIcons.Dislike,
                                                "No me gusta", pal.text, Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                                item(key = "share") {
                                    GlassPill(YtIcons.Share, "Compartir", onClick = {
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
                                    GlassPill(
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
                                    GlassPill(
                                        YtIcons.Sliders,
                                        PlayerEngine.currentHeight?.let { "${it}p" }
                                            ?: "Calidad",
                                        onClick = { qualitySheet = true },
                                    )
                                }
                            }
                            // Descripción expandible.
                            val description = info?.description
                            if (!description.isNullOrBlank()) {
                                Spacer(Modifier.height(14.dp))
                                Column(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(pal.surface)
                                        .pressable(scaleDown = 0.99f) {
                                            descExpanded = !descExpanded
                                        }
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        description, color = pal.text, fontSize = 13.5.sp,
                                        lineHeight = 19.sp,
                                        maxLines = if (descExpanded) Int.MAX_VALUE else 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        if (descExpanded) "Mostrar menos" else "…más",
                                        color = pal.text, fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                            // Comentarios: conteo, expandir carga reales.
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.fillMaxWidth()
                                    .pressable(scaleDown = 0.99f) {
                                        commentsExpanded = !commentsExpanded
                                        if (commentsExpanded) loadComments()
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Comentarios" +
                                        (info?.commentsCountText?.let { "  $it" } ?: ""),
                                    color = pal.text, fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                MorphIcon(
                                    if (commentsExpanded) YtIcons.ChevronDown
                                    else YtIcons.ChevronRight,
                                    null, pal.text, Modifier.size(20.dp),
                                )
                            }
                            if (commentsExpanded) {
                                when {
                                    commentsLoading -> Box(
                                        Modifier.fillMaxWidth().padding(20.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            color = pal.subtext,
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 2.5.dp,
                                        )
                                    }
                                    commentsError != null -> Text(
                                        commentsError!!, color = pal.subtext,
                                        fontSize = 13.5.sp,
                                        modifier = Modifier.padding(vertical = 10.dp),
                                    )
                                    else -> Column {
                                        comments.forEach { CommentRow(it) }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    // Siguientes compactos.
                    items(related, key = { it.id }) { next ->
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

        // Hoja de calidad con alturas reales del stream.
        GlassSheet(visible = qualitySheet, onDismiss = { qualitySheet = false }) {
            Text(
                "Calidad",
                color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            val heights = resolved?.heights().orEmpty()
            if (heights.isEmpty()) {
                Text(
                    "Todavía no hay calidades: espera a que cargue el video.",
                    color = pal.subtext, fontSize = 13.5.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                )
            } else {
                heights.sortedDescending().forEach { height ->
                    MenuRow(
                        icon = YtIcons.Sliders,
                        label = "${height}p",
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

/** Reproductor con controles propios de vidrio. */
@Composable
private fun PlayerArea(
    video: YtVideo,
    fullscreen: Boolean,
    playError: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onFullscreen: () -> Unit,
    onPip: () -> Unit,
    onQuality: () -> Unit,
    qualityLabel: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val playing = PlayerEngine.isPlaying
    val buffering = PlayerEngine.isBuffering
    var controlsVisible by remember(video.id) { mutableStateOf(true) }
    var position by remember(video.id) { mutableStateOf(0L) }
    var duration by remember(video.id) { mutableStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableStateOf(0f) }

    LaunchedEffect(video.id) {
        while (true) {
            if (!scrubbing && PlayerEngine.currentVideo?.id == video.id) {
                position = PlayerEngine.positionMs()
                duration = PlayerEngine.durationMs()
            }
            delay(250)
        }
    }
    // Controles se esconden solos reproduciendo.
    LaunchedEffect(controlsVisible, playing) {
        if (controlsVisible && playing) {
            delay(2800)
            controlsVisible = false
        }
    }
    // Base del botón central: escala DESPUÉS de que el icono se
    // convierte (retardo 120 ms), en ambos sentidos.
    val baseScale = remember { Animatable(1f) }
    var firstToggle by remember(video.id) { mutableStateOf(true) }
    LaunchedEffect(playing) {
        if (firstToggle) {
            firstToggle = false
            return@LaunchedEffect
        }
        delay(120)
        baseScale.animateTo(0.88f, tween(110))
        baseScale.animateTo(
            1f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 320f),
        )
    }

    Box(modifier.background(Color.Black)) {
        Thumb(video.thumbUrl, Modifier.fillMaxSize())
        AndroidView(
            factory = { ctx -> makePlayerView(ctx, zoom = false) },
            update = { view -> view.player = PlayerEngine.player(context) },
            modifier = Modifier.fillMaxSize(),
        )
        // Toque muestra/esconde controles.
        Box(
            Modifier.fillMaxSize().pointerInput(video.id) {
                detectTapGestures(onTap = { controlsVisible = !controlsVisible })
            },
        )
        if (buffering && playError == null) {
            CircularProgressIndicator(
                color = Color.White, strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center).size(44.dp),
            )
        }
        if (playError != null || PlayerEngine.errorMessage != null) {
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
                    Modifier.height(40.dp).clip(RoundedCornerShape(20.dp))
                        .background(Color.White).pressable(onClick = onRetry)
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Reintentar", color = Color.Black, fontWeight = FontWeight.Medium)
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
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
                        )
                    ),
                )
                // Arriba: atrás, calidad, PiP.
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .then(if (fullscreen) Modifier.statusBarsPadding() else Modifier)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(
                        YtIcons.Back, "Atrás", onClick = onBack, tint = Color.White,
                    )
                    Spacer(Modifier.weight(1f))
                    if (qualityLabel != null) {
                        Box(
                            Modifier.height(36.dp)
                                .glass(RoundedCornerShape(18.dp), strong = true)
                                .pressable(scaleDown = 0.94f, onClick = onQuality)
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(qualityLabel, color = Color.White, fontSize = 13.sp,
                                fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    GlassIconButton(
                        YtIcons.Pip, "Imagen en imagen", onClick = onPip,
                        tint = Color.White,
                    )
                }
                // Centro: play/pausa de vidrio, icono convierte primero.
                Box(
                    Modifier.align(Alignment.Center).size(72.dp)
                        .graphicsLayer {
                            scaleX = baseScale.value
                            scaleY = baseScale.value
                        }
                        .glass(CircleShape, strong = true)
                        .pressable(scaleDown = 0.92f) {
                            PlayerEngine.togglePlayPause()
                            controlsVisible = true
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    MorphIcon(
                        if (playing) YtIcons.Pause else YtIcons.Play,
                        if (playing) "Pausar" else "Reproducir",
                        Color.White, Modifier.size(36.dp),
                    )
                }
                // Abajo: tiempos, seek, pantalla completa.
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .then(if (fullscreen) Modifier.navigationBarsPadding() else Modifier)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${formatMs(if (scrubbing) (scrubValue * duration).toLong()
                            else position)} / ${formatMs(duration)}",
                            color = Color.White, fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        GlassIconButton(
                            YtIcons.Fullscreen,
                            if (fullscreen) "Salir de pantalla completa"
                            else "Pantalla completa",
                            onClick = onFullscreen, tint = Color.White,
                            size = 38.dp, iconSize = 21.dp,
                        )
                    }
                    Slider(
                        value = if (scrubbing) scrubValue
                        else if (duration > 0) {
                            (position.toFloat() / duration).coerceIn(0f, 1f)
                        } else 0f,
                        onValueChange = {
                            scrubbing = true
                            scrubValue = it
                        },
                        onValueChangeFinished = {
                            if (duration > 0) {
                                PlayerEngine.seekTo((scrubValue * duration).toLong())
                            }
                            scrubbing = false
                            controlsVisible = true
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = YtRed,
                            activeTrackColor = YtRed,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier.fillMaxWidth().height(28.dp),
                    )
                }
            }
        }
        // Progreso fino cuando los controles están escondidos.
        if (!controlsVisible && duration > 0) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.25f)),
            ) {
                Box(
                    Modifier.fillMaxWidth(
                        (position.toFloat() / duration).coerceIn(0f, 1f)
                    ).height(2.5.dp).background(YtRed),
                )
            }
        }
    }
}
