package djfaraon.pocoyitube.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import djfaraon.pocoyitube.core.InnerTube
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.core.YtComment
import djfaraon.pocoyitube.core.YtVideo
import djfaraon.pocoyitube.core.YtWatchInfo
import djfaraon.pocoyitube.player.PlayerEngine
import djfaraon.pocoyitube.player.StreamResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado de Shorts hoisted en App: la lista sobrevive al cambio de pestaña. */
class ShortsState {
    val videos = mutableStateListOf<YtVideo>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var currentIndex by mutableIntStateOf(0)
    var seedId by mutableStateOf<String?>(null)
    val liked = mutableStateMapOf<String, Boolean>()
    val disliked = mutableStateMapOf<String, Boolean>()
    val subscribed = mutableStateMapOf<String, Boolean>()
    val watchInfo = mutableStateMapOf<String, YtWatchInfo>()
}

/** PlayerView con TextureView: escala con el arrastre a miniplayer. */
fun makePlayerView(context: android.content.Context, zoom: Boolean): PlayerView {
    return PlayerView(context).apply {
        useController = false
        resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        else AspectRatioFrameLayout.RESIZE_MODE_FIT
        // setSurfaceType por reflexión: si la versión de Media3 no
        // lo trae, queda SurfaceView y todo sigue funcionando.
        runCatching {
            val method = PlayerView::class.java.getMethod(
                "setSurfaceType", Int::class.javaPrimitiveType,
            )
            val texture = PlayerView::class.java
                .getField("SURFACE_TYPE_TEXTURE_VIEW").getInt(null)
            method.invoke(this, texture)
        }
        setBackgroundColor(android.graphics.Color.BLACK)
    }
}

/**
 * Shorts rehecho como el oficial: VerticalPager pantalla
 * completa con snap, video 9:16 llenando, degradado inferior,
 * rail derecho oficial, canal + Suscribirse abajo y progreso
 * fino. Reproduce al asentarse la página y precarga el siguiente.
 */
@Composable
fun ShortsScreen(state: ShortsState, active: Boolean) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected = nav.account.connected
    var playToken by remember { mutableIntStateOf(0) }
    var commentsFor by remember { mutableStateOf<YtVideo?>(null) }
    var menuFor by remember { mutableStateOf<YtVideo?>(null) }
    var comments by remember { mutableStateOf<List<YtComment>>(emptyList()) }
    var commentsLoading by remember { mutableStateOf(false) }
    var commentsError by remember { mutableStateOf<String?>(null) }

    fun loadSequence(seed: YtVideo?) {
        if (state.loading) return
        state.loading = true
        state.error = null
        scope.launch {
            try {
                val list = withContext(Dispatchers.IO) {
                    if (seed != null) {
                        val rest = runCatching {
                            InnerTube.shortsSequence(context, seed.id)
                        }.getOrDefault(emptyList())
                        (listOf(seed) + rest).distinctBy { it.id }
                    } else {
                        val home = runCatching {
                            InnerTube.home(context, connected, null)
                        }.getOrNull()
                        var shorts = home?.shorts.orEmpty()
                        if (shorts.isEmpty()) {
                            val search = InnerTube.search(
                                context, "shorts", "EgQQARgB", null, connected,
                            )
                            shorts = search.shorts.ifEmpty {
                                search.videos.filter { it.isShort }
                            }
                        }
                        val first = shorts.firstOrNull()
                        if (first != null && shorts.size < 8) {
                            val rest = runCatching {
                                InnerTube.shortsSequence(context, first.id)
                            }.getOrDefault(emptyList())
                            shorts = (shorts + rest).distinctBy { it.id }
                        }
                        shorts
                    }
                }
                if (list.isEmpty()) {
                    state.error = "No llegaron Shorts. Revisa tu conexión e inténtalo otra vez."
                } else {
                    state.videos.clear()
                    state.videos.addAll(list)
                    state.currentIndex = 0
                }
            } catch (e: Exception) {
                state.error = "No se pudieron cargar los Shorts. Revisa tu conexión."
            } finally {
                state.loading = false
            }
        }
    }

    LaunchedEffect(nav.shortsSeed?.id) {
        val seed = nav.shortsSeed
        if (seed != null && state.seedId != seed.id) {
            state.seedId = seed.id
            state.videos.clear()
            loadSequence(seed)
        } else if (seed == null && state.videos.isEmpty() && !state.loading) {
            loadSequence(null)
        }
    }

    // Al salir de la pestaña se pausa (si lo que suena es un short).
    DisposableEffect(Unit) {
        onDispose {
            val current = PlayerEngine.currentVideo
            if (PlayerEngine.isPlaying && current != null &&
                state.videos.any { it.id == current.id }
            ) {
                PlayerEngine.togglePlayPause()
            }
        }
    }

    fun playAt(index: Int) {
        val video = state.videos.getOrNull(index) ?: return
        if (PlayerEngine.currentVideo?.id == video.id && PlayerEngine.isPlaying) return
        val token = ++playToken
        scope.launch {
            try {
                val resolved = withContext(Dispatchers.IO) {
                    StreamResolver.resolve(context, video.id)
                }
                if (token != playToken) return@launch
                val cap = if (Prefs.qualityCap > 0) Prefs.qualityCap else 1080
                PlayerEngine.play(context, video, resolved, cap, 0)
                // Precarga el siguiente para que el swipe no espere.
                state.videos.getOrNull(index + 1)?.let { next ->
                    launch(Dispatchers.IO) {
                        runCatching { StreamResolver.prefetch(context, next.id) }
                    }
                }
            } catch (e: Exception) {
                if (token == playToken) {
                    toast(
                        context,
                        "Este Short no se pudo reproducir: " +
                            (e.message ?: e.javaClass.simpleName),
                    )
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            state.loading && state.videos.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp,
                        modifier = Modifier.size(38.dp))
                }
            }
            state.error != null && state.videos.isEmpty() -> {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(YtIcons.Shorts, null, tint = Color.White,
                        modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(state.error!!, color = Color.White, fontSize = 15.sp,
                        lineHeight = 21.sp)
                    Spacer(Modifier.height(20.dp))
                    Box(
                        Modifier.height(42.dp).clip(RoundedCornerShape(21.dp))
                            .background(Color.White)
                            .ytClickable { loadSequence(nav.shortsSeed) }
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Reintentar", color = Color.Black,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
            state.videos.isNotEmpty() -> {
                val pagerState = rememberPagerState(
                    initialPage = state.currentIndex.coerceIn(0, state.videos.lastIndex),
                    pageCount = { state.videos.size },
                )
                LaunchedEffect(state.videos.firstOrNull()?.id) {
                    if (state.currentIndex == 0 && pagerState.currentPage != 0) {
                        pagerState.scrollToPage(0)
                    }
                }
                LaunchedEffect(pagerState, active) {
                    snapshotFlow { pagerState.settledPage }.collect { page ->
                        state.currentIndex = page
                        if (active) playAt(page)
                    }
                }
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1,
                ) { page ->
                    val video = state.videos.getOrNull(page) ?: return@VerticalPager
                    ShortPage(
                        video = video,
                        isCurrent = page == pagerState.settledPage,
                        state = state,
                        onDoubleTapLike = { toggleLike(state, video, nav, context, scope) },
                        onLike = { toggleLike(state, video, nav, context, scope) },
                        onDislike = { toggleDislike(state, video, nav, context, scope) },
                        onComments = {
                            commentsFor = video
                            comments = emptyList()
                            commentsError = null
                            commentsLoading = true
                            scope.launch {
                                try {
                                    val info = state.watchInfo[video.id]
                                        ?: withContext(Dispatchers.IO) {
                                            InnerTube.watch(context, video.id, connected)
                                        }.also { state.watchInfo[video.id] = it }
                                    val cont = info.commentsContinuation
                                    if (cont == null) {
                                        commentsError =
                                            "Este Short no trae comentarios disponibles."
                                    } else {
                                        comments = withContext(Dispatchers.IO) {
                                            InnerTube.comments(context, cont, connected)
                                        }
                                        if (comments.isEmpty()) {
                                            commentsError = "Todavía no hay comentarios."
                                        }
                                    }
                                } catch (e: Exception) {
                                    commentsError = "No se pudieron cargar los comentarios."
                                } finally {
                                    commentsLoading = false
                                }
                            }
                        },
                        onSubscribe = {
                            toggleSubscribeShort(state, video, nav, context, scope)
                        },
                    )
                }
            }
        }

        // Encabezado oficial: Shorts + buscar.
        Row(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(YtIcons.ShortsFilled, null, tint = YtRed, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(7.dp))
            Text("Shorts", color = Color.White, fontSize = 20.sp,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            YtIconButton(
                YtIcons.Search, "Buscar",
                onClick = { nav.openSearch() },
                tint = Color.White,
            )
            YtIconButton(
                YtIcons.MoreHoriz, "Más opciones",
                onClick = {
                    menuFor = state.videos.getOrNull(state.currentIndex)
                },
                tint = Color.White,
            )
        }

        VideoMenuSheet(
            video = menuFor,
            onDismiss = { menuFor = null },
            onChannel = { nav.openChannel(it.channelId) },
            onDownload = { video ->
                scope.launch {
                    val error = downloadVideo(context, video)
                    toast(context, error ?: "Descargando: míralo en Tú → Descargas")
                }
            },
        )

        // Comentarios del short en hoja oficial, reales.
        YtSheet(visible = commentsFor != null, onDismiss = { commentsFor = null }) {
            val info = commentsFor?.let { state.watchInfo[it.id] }
            Text(
                "Comentarios" + (info?.commentsCountText?.let { "  $it" } ?: ""),
                color = palette.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            when {
                commentsLoading -> Box(
                    Modifier.fillMaxWidth().height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = palette.subtext,
                        modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
                }
                commentsError != null -> Text(
                    commentsError!!, color = palette.subtext, fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                )
                else -> Column(
                    Modifier.height(420.dp).padding(bottom = 4.dp),
                ) {
                    androidx.compose.foundation.lazy.LazyColumn {
                        items(comments.size, key = { it }) { i ->
                            CommentRow(comments[i])
                        }
                    }
                }
            }
        }
    }
}

private fun toggleLike(
    state: ShortsState,
    video: YtVideo,
    nav: Navigator,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    if (!nav.requireAccount()) return
    val now = !(state.liked[video.id] ?: false)
    state.liked[video.id] = now
    if (now) state.disliked[video.id] = false
    scope.launch(Dispatchers.IO) {
        runCatching {
            if (now) InnerTube.like(context, video.id)
            else InnerTube.removeLike(context, video.id)
        }.onFailure {
            withContext(Dispatchers.Main) {
                state.liked[video.id] = !now
                toast(context, "No se pudo guardar tu Me gusta")
            }
        }
    }
}

private fun toggleDislike(
    state: ShortsState,
    video: YtVideo,
    nav: Navigator,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    if (!nav.requireAccount()) return
    val now = !(state.disliked[video.id] ?: false)
    state.disliked[video.id] = now
    if (now) state.liked[video.id] = false
    scope.launch(Dispatchers.IO) {
        runCatching {
            if (now) InnerTube.dislike(context, video.id)
            else InnerTube.removeLike(context, video.id)
        }.onFailure {
            withContext(Dispatchers.Main) {
                state.disliked[video.id] = !now
                toast(context, "No se pudo guardar")
            }
        }
    }
}

private fun toggleSubscribeShort(
    state: ShortsState,
    video: YtVideo,
    nav: Navigator,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    if (!nav.requireAccount()) return
    val info = state.watchInfo[video.id]
    val channelId = video.channelId ?: info?.channelId
    if (channelId == null) {
        toast(context, "Este Short no trae canal para suscribirte")
        return
    }
    val now = !(state.subscribed[channelId] ?: info?.subscribed ?: false)
    state.subscribed[channelId] = now
    scope.launch(Dispatchers.IO) {
        runCatching {
            if (now) InnerTube.subscribe(context, channelId)
            else InnerTube.unsubscribe(context, channelId)
        }.onFailure {
            withContext(Dispatchers.Main) {
                state.subscribed[channelId] = !now
                toast(context, "No se pudo cambiar la suscripción")
            }
        }
    }
}

@Composable
private fun ShortPage(
    video: YtVideo,
    isCurrent: Boolean,
    state: ShortsState,
    onDoubleTapLike: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onComments: () -> Unit,
    onSubscribe: () -> Unit,
) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val info = state.watchInfo[video.id]
    val channelId = video.channelId ?: info?.channelId
    val channelName = video.channelName.ifBlank { info?.channelName ?: "" }
    val channelAvatar = video.channelAvatar ?: info?.channelAvatar
    val subscribed = channelId?.let { state.subscribed[it] } ?: info?.subscribed ?: false
    val liked = state.liked[video.id] ?: false
    val disliked = state.disliked[video.id] ?: false

    // Info real del short actual (conteo de likes, canal, suscrito).
    LaunchedEffect(isCurrent, video.id) {
        if (isCurrent && state.watchInfo[video.id] == null) {
            runCatching {
                withContext(Dispatchers.IO) {
                    InnerTube.watch(context, video.id, nav.account.connected)
                }
            }.getOrNull()?.let { state.watchInfo[video.id] = it }
        }
    }

    // Indicador play/pausa oficial al tocar.
    var indicatorKey by remember { mutableIntStateOf(0) }
    var indicatorPlaying by remember { mutableStateOf(true) }
    val indicatorScale = remember { Animatable(0.7f) }
    val indicatorAlpha = remember { Animatable(0f) }
    LaunchedEffect(indicatorKey) {
        if (indicatorKey == 0) return@LaunchedEffect
        indicatorAlpha.snapTo(1f)
        indicatorScale.snapTo(0.7f)
        indicatorScale.animateTo(
            1.12f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 300f),
        )
        delay(320)
        indicatorAlpha.animateTo(0f, tween(220))
    }
    // Corazón del doble toque.
    var heartKey by remember { mutableIntStateOf(0) }
    val heartScale = remember { Animatable(0.4f) }
    val heartAlpha = remember { Animatable(0f) }
    LaunchedEffect(heartKey) {
        if (heartKey == 0) return@LaunchedEffect
        heartAlpha.snapTo(1f)
        heartScale.snapTo(0.4f)
        heartScale.animateTo(
            1.15f,
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 280f),
        )
        delay(280)
        heartAlpha.animateTo(0f, tween(240))
    }

    // Progreso fino inferior.
    var progress by remember(video.id) { mutableStateOf(0f) }
    LaunchedEffect(isCurrent, video.id) {
        if (!isCurrent) return@LaunchedEffect
        while (true) {
            val dur = PlayerEngine.durationMs()
            progress = if (dur > 0 && PlayerEngine.currentVideo?.id == video.id) {
                (PlayerEngine.positionMs().toFloat() / dur).coerceIn(0f, 1f)
            } else 0f
            delay(200)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Thumb(video.thumbUrl, Modifier.fillMaxSize(), widthPx = 540, heightPx = 960)
        if (isCurrent) {
            AndroidView(
                factory = { ctx -> makePlayerView(ctx, zoom = true) },
                update = { view -> view.player = PlayerEngine.player(context) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Degradado inferior oficial para leer título y canal.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(300.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                    )
                ),
        )
        // Toques: tap pausa/play, doble tap Me gusta con corazón.
        if (isCurrent) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(video.id) {
                        detectTapGestures(
                            onTap = {
                                PlayerEngine.togglePlayPause()
                                indicatorPlaying = PlayerEngine.isPlaying
                                indicatorKey++
                            },
                            onDoubleTap = {
                                heartKey++
                                if (!liked) onDoubleTapLike()
                            },
                        )
                    },
            )
        }

        if (isCurrent && PlayerEngine.isBuffering) {
            CircularProgressIndicator(
                color = Color.White, strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center).size(42.dp),
            )
        }
        // Indicador central play/pausa oficial.
        if (indicatorAlpha.value > 0f) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(76.dp)
                    .graphicsLayer {
                        scaleX = indicatorScale.value
                        scaleY = indicatorScale.value
                        alpha = indicatorAlpha.value
                    }
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (indicatorPlaying) YtIcons.Play else YtIcons.Pause,
                    null, tint = Color.White, modifier = Modifier.size(38.dp),
                )
            }
        }
        if (heartAlpha.value > 0f) {
            Icon(
                YtIcons.Heart, null, tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(96.dp)
                    .graphicsLayer {
                        scaleX = heartScale.value
                        scaleY = heartScale.value
                        alpha = heartAlpha.value
                    },
            )
        }

        // Rail derecho de vidrio.
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 10.dp, bottom = 72.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RailButton(
                icon = if (liked) YtIcons.LikeFilled else YtIcons.Like,
                label = info?.likeCountText ?: "Me gusta",
                onClick = onLike,
            )
            RailButton(
                icon = if (disliked) YtIcons.DislikeFilled else YtIcons.Dislike,
                label = "No me gusta",
                onClick = onDislike,
            )
            RailButton(
                icon = YtIcons.Comment,
                label = info?.commentsCountText ?: "Comentarios",
                onClick = onComments,
            )
            RailButton(
                icon = YtIcons.Share,
                label = "Compartir",
                onClick = { shareVideo(context, video) },
            )
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .ytClickable { nav.openChannel(channelId) },
            ) {
                Avatar(channelAvatar, channelName, 48.dp)
            }
        }

        // Abajo: canal + Suscribirse + título, como el oficial.
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 84.dp, bottom = 68.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.ytClickable { nav.openChannel(channelId) }) {
                    Avatar(channelAvatar, channelName, 34.dp)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    if (channelName.startsWith("@") || channelName.isBlank()) channelName
                    else "@$channelName",
                    color = Color.White, fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(12.dp))
                // Pill blanca oficial sobre el video.
                Box(
                    Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(17.dp))
                        .background(if (subscribed) Color.White.copy(alpha = 0.22f)
                        else Color.White)
                        .ytClickable(onClick = onSubscribe)
                        .padding(horizontal = 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (subscribed) "Suscrito" else "Suscribirse",
                        color = if (subscribed) Color.White else Color.Black,
                        fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                video.title, color = Color.White, fontSize = 14.5.sp,
                lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }

        // Barra de progreso fina abajo.
        if (isCurrent) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 58.dp)
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.25f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress)
                        .height(2.5.dp)
                        .background(YtRed),
                )
            }
        }
    }
}

@Composable
private fun RailButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.35f))
                .ytClickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label, color = Color.White, fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium, maxLines = 1,
        )
    }
}
