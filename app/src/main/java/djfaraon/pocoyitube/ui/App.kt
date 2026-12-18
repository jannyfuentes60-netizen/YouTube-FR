package djfaraon.pocoyitube.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.core.YtVideo
import djfaraon.pocoyitube.player.DownloadManager
import djfaraon.pocoyitube.player.PlayerEngine
import djfaraon.pocoyitube.session.YouTubeSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { Home, Shorts, Subs, You }

sealed interface Screen {
    data class Channel(val channelId: String) : Screen
    data class Search(val query: String = "") : Screen
    data object Settings : Screen
    data object Login : Screen
}

/** Altura oficial de la barra inferior y del miniplayer. */
val BottomBarHeight = 56.dp
val MiniPlayerHeight = 64.dp
val MiniThumbWidth = 112.dp

/**
 * Navegación propia (sin nav-compose): pestañas + pila de
 * pantallas + página de video como overlay arrastrable.
 * [watchFraction] 0 = Watch completo, 1 = miniplayer; el dedo
 * lo mueve 1:1 y al soltar cae con resorte, como el oficial.
 */
class Navigator {
    var tab by mutableStateOf(Tab.Home)
    val stack = mutableStateListOf<Screen>()
    var account by mutableStateOf(YouTubeSession.Account(connected = false))
    var shortsSeed by mutableStateOf<YtVideo?>(null)
    var loginPrompt by mutableStateOf(false)
    var plusSheet by mutableStateOf(false)
    /** Hojas abiertas: atrás las cierra a ellas primero. */
    var openSheets by mutableIntStateOf(0)
    var watchFullscreen by mutableStateOf(false)

    var watchVideo by mutableStateOf<YtVideo?>(null)
    val watchFraction = Animatable(1f)
    /** Recorrido en px de Watch completo a mini (lo pone App). */
    var watchTravelPx by mutableFloatStateOf(1f)
    var scope: CoroutineScope? = null

    val watchMinimized: Boolean
        get() = watchVideo != null && watchFraction.value > 0.95f
    val watchFull: Boolean
        get() = watchVideo != null && watchFraction.value < 0.05f

    private fun animateWatchTo(target: Float, velocityPxPerSec: Float = 0f) {
        val travel = watchTravelPx.coerceAtLeast(1f)
        scope?.launch {
            watchFraction.animateTo(
                target,
                spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                initialVelocity = velocityPxPerSec / travel,
            )
        }
    }

    fun openVideo(video: YtVideo) {
        if (video.isShort) { openShort(video); return }
        if (watchVideo?.id == video.id) {
            expandWatch()
            return
        }
        val wasMinimizedOrClosed = watchFraction.value > 0.5f
        watchVideo = video
        if (wasMinimizedOrClosed) {
            // Sube desde abajo/mini, como el oficial.
            scope?.launch {
                if (watchFraction.value < 0.98f) watchFraction.snapTo(1f)
                animateWatchTo(0f)
            }
        }
        // Si ya estaba completo (relacionado), solo cambia el video.
    }

    fun openShort(video: YtVideo) {
        watchVideo = null
        scope?.launch { watchFraction.snapTo(1f) }
        shortsSeed = video
        stack.clear()
        tab = Tab.Shorts
    }

    fun minimizeWatch() = animateWatchTo(1f)
    fun expandWatch() = animateWatchTo(0f)

    fun closeWatch() {
        watchVideo = null
        scope?.launch { watchFraction.snapTo(1f) }
    }

    /** Arrastre 1:1 con el dedo (dy en px, positivo hacia abajo). */
    fun dragWatchBy(dyPx: Float) {
        val travel = watchTravelPx.coerceAtLeast(1f)
        scope?.launch {
            watchFraction.snapTo(
                (watchFraction.value + dyPx / travel).coerceIn(0f, 1f),
            )
        }
    }

    /** Al soltar: resorte a mini o a completo según posición/velocidad. */
    fun settleWatch(velocityPxPerSec: Float) {
        val f = watchFraction.value
        val target = when {
            velocityPxPerSec > 900f -> 1f
            velocityPxPerSec < -900f -> 0f
            f > 0.32f -> 1f
            else -> 0f
        }
        animateWatchTo(target, velocityPxPerSec)
    }

    fun openChannel(channelId: String?) {
        if (!channelId.isNullOrBlank()) stack.add(Screen.Channel(channelId))
    }

    fun openSearch(query: String = "") { stack.add(Screen.Search(query)) }
    fun openSettings() { stack.add(Screen.Settings) }
    fun openLogin() { loginPrompt = false; stack.add(Screen.Login) }

    /** true si consumió el atrás (sin contar Watch, que minimiza). */
    fun back(): Boolean {
        if (stack.isNotEmpty()) {
            stack.removeAt(stack.lastIndex)
            return true
        }
        if (tab != Tab.Home) { tab = Tab.Home; return true }
        return false
    }

    /** Acciones reales con cuenta: sin sesión pide login, nada fingido. */
    fun requireAccount(): Boolean {
        if (account.connected) return true
        loginPrompt = true
        return false
    }
}

val LocalNav = staticCompositionLocalOf<Navigator> { error("Navigator no provisto") }

/** Extrae el videoId de un enlace o texto compartido de YouTube. */
fun extractVideoId(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val patterns = listOf(
        Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
        Regex("""[?&]v=([A-Za-z0-9_-]{11})"""),
        Regex("""youtube\.com/(?:shorts|live|embed|v)/([A-Za-z0-9_-]{11})"""),
    )
    for (p in patterns) p.find(raw)?.let { return it.groupValues[1] }
    val trimmed = raw.trim()
    if (Regex("""[A-Za-z0-9_-]{11}""").matches(trimmed)) return trimmed
    return null
}

@Composable
fun PocoyiAppUI(
    intentVideoId: State<String?>,
    onIntentConsumed: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    remember {
        AppLog.breadcrumb(context, "6 primera composición (0.5.0 plano, sin vidrio)")
        true
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        AppLog.breadcrumb(context, "7 primer frame presentado")
        delay(3000)
        AppLog.breadcrumb(context, "8 vivo tras 3 s")
    }
    val nav = remember { Navigator() }
    SideEffect { nav.scope = scope }
    val homeState = remember { HomeState() }
    val shortsState = remember { ShortsState() }
    val subsState = remember { SubsState() }
    val youState = remember { YouState() }

    LaunchedEffect(Unit) {
        Prefs.load(context)
        nav.account = withContext(Dispatchers.IO) {
            runCatching { YouTubeSession.cachedAccount(context) }
                .getOrDefault(YouTubeSession.Account(connected = false))
        }
        withContext(Dispatchers.IO) {
            runCatching { DownloadManager.loadExisting(context) }
            runCatching { YouTubeSession.refreshAccount(context) }
                .getOrNull()?.let { nav.account = it }
        }
    }
    LaunchedEffect(intentVideoId.value) {
        val id = intentVideoId.value ?: return@LaunchedEffect
        onIntentConsumed()
        nav.openVideo(YtVideo(id = id, title = ""))
    }

    PocoyiTheme {
        val pal = palette
        CompositionLocalProvider(LocalNav provides nav) {
            BoxWithConstraints(Modifier.fillMaxSize().background(pal.bg)) {
                val density = LocalDensity.current
                val navBarInset = with(density) {
                    WindowInsets.navigationBars.getBottom(density).toDp()
                }
                val inTabs = nav.stack.isEmpty()
                val fraction = nav.watchFraction.value
                val hasWatch = nav.watchVideo != null
                // Recorrido del arrastre: de arriba al miniplayer
                // (encima de la barra inferior si estamos en tabs).
                val bottomReserved = navBarInset +
                    (if (inTabs) BottomBarHeight else 0.dp) + MiniPlayerHeight
                val travelPx = with(density) {
                    (maxHeight - bottomReserved).toPx()
                }.coerceAtLeast(1f)
                SideEffect { nav.watchTravelPx = travelPx }

                // Pestaña actual (queda debajo de Watch al arrastrar).
                Box(Modifier.fillMaxSize()) {
                    when (nav.tab) {
                        Tab.Home -> HomeScreen(homeState)
                        Tab.Shorts -> ShortsScreen(
                            shortsState,
                            active = inTabs && (!hasWatch || fraction > 0.95f),
                        )
                        Tab.Subs -> SubsScreen(subsState)
                        Tab.You -> YouScreen(youState)
                    }
                }

                // Pantalla de la pila (Canal/Buscar/Ajustes/Login).
                val top = nav.stack.lastOrNull()
                AnimatedContent(
                    targetState = top,
                    transitionSpec = {
                        (fadeIn(tween(180)) +
                            slideInHorizontally(tween(240)) { it / 12 })
                            .togetherWith(
                                fadeOut(tween(150)) +
                                    slideOutHorizontally(tween(200)) { -it / 16 }
                            )
                    },
                    label = "stack",
                ) { screen ->
                    Box(Modifier.fillMaxSize()) {
                        when (screen) {
                            is Screen.Channel -> ChannelScreen(screen.channelId)
                            is Screen.Search -> SearchScreen(screen.query)
                            Screen.Settings -> SettingsScreen()
                            Screen.Login -> LoginScreen()
                            null -> Unit
                        }
                    }
                }

                // Watch como overlay: escala hacia la miniatura
                // del miniplayer y baja 1:1 con el dedo.
                val watch = nav.watchVideo
                if (watch != null) {
                    val screenWDp = maxWidth.value.coerceAtLeast(1f)
                    val scale = 1f + (MiniThumbWidth.value / screenWDp - 1f) * fraction
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = scale
                                scaleY = scale
                                translationY = fraction * travelPx
                            },
                    ) {
                        WatchScreen(
                            video = watch,
                            fraction = fraction,
                            onMinimize = { nav.minimizeWatch() },
                            onDragBy = { nav.dragWatchBy(it) },
                            onDragSettle = { nav.settleWatch(it) },
                        )
                    }
                }

                // Miniplayer + barra inferior planos oficiales.
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    if (hasWatch && fraction > 0.55f) {
                        MiniPlayer(
                            video = nav.watchVideo!!,
                            alpha = ((fraction - 0.55f) / 0.45f).coerceIn(0f, 1f),
                        )
                    }
                    if (inTabs && (!hasWatch || fraction > 0.04f)) {
                        BottomBar(
                            alpha = if (hasWatch) {
                                (fraction / 0.5f).coerceIn(0f, 1f)
                            } else 1f,
                        )
                    }
                }

                PlusSheet()
                LoginPromptSheet()
            }
        }
    }

    BackHandler(
        enabled = nav.openSheets == 0 && !nav.watchFullscreen &&
            (nav.watchFull || nav.stack.isNotEmpty() || nav.tab != Tab.Home),
    ) {
        // Atrás en Watch completo minimiza, como el oficial.
        if (nav.watchFull) nav.minimizeWatch() else nav.back()
    }
}

// ---------- Barra superior oficial (Inicio/Suscripciones/Tú) ----------

/**
 * Barra superior plana oficial: logo o título a la izquierda,
 * iconos a la derecha, fondo sólido del tema. Sin vidrio.
 */
@Composable
fun OfficialTopBar(
    title: String? = null,
    actions: @Composable () -> Unit,
) {
    val pal = palette
    Column(Modifier.fillMaxWidth().background(pal.bg)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (title == null) {
                PocoyiLogo(Modifier.weight(1f))
            } else {
                Text(
                    title, color = pal.text, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            }
            actions()
        }
    }
}

// ---------- Barra inferior plana oficial ----------

@Composable
private fun BottomBar(alpha: Float) {
    val nav = LocalNav.current
    val pal = palette
    val inShorts = nav.tab == Tab.Shorts
    val bg = if (inShorts) Color.Black else pal.bg
    val fg = if (inShorts) Color.White else pal.text
    val fgSub = if (inShorts) Color(0xFFAAAAAA) else pal.subtext
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .background(bg),
    ) {
        if (!inShorts) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(pal.divider))
        }
        Row(Modifier.fillMaxWidth().height(BottomBarHeight)) {
            TabItem(
                Modifier.weight(1f),
                icon = if (nav.tab == Tab.Home) YtIcons.HomeFilled else YtIcons.Home,
                label = "Inicio", selected = nav.tab == Tab.Home,
                fg = fg, fgSub = fgSub,
            ) { nav.tab = Tab.Home }
            TabItem(
                Modifier.weight(1f),
                icon = if (nav.tab == Tab.Shorts) YtIcons.ShortsFilled else YtIcons.Shorts,
                label = "Shorts", selected = nav.tab == Tab.Shorts,
                fg = fg, fgSub = fgSub,
            ) { nav.tab = Tab.Shorts }
            // + central oficial: círculo con borde, sin etiqueta.
            Box(
                Modifier.weight(1f).height(BottomBarHeight),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .ytClickable { nav.plusSheet = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .border(1.6.dp, fg, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(YtIcons.Plus, "Crear", tint = fg, modifier = Modifier.size(20.dp))
                    }
                }
            }
            TabItem(
                Modifier.weight(1f),
                icon = if (nav.tab == Tab.Subs) YtIcons.SubsFilled else YtIcons.Subs,
                label = "Suscripciones", selected = nav.tab == Tab.Subs,
                fg = fg, fgSub = fgSub,
            ) { nav.tab = Tab.Subs }
            // Tú: avatar de la cuenta o personita.
            Column(
                Modifier
                    .weight(1f)
                    .height(BottomBarHeight)
                    .ytClickable(bounded = false) { nav.tab = Tab.You },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val account = nav.account
                if (account.connected && !account.photoUrl.isNullOrBlank()) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .then(
                                if (nav.tab == Tab.You)
                                    Modifier.border(1.6.dp, fg, CircleShape)
                                else Modifier
                            ),
                    ) {
                        Avatar(account.photoUrl, account.name ?: "Tú", 24.dp)
                    }
                } else {
                    Icon(
                        if (nav.tab == Tab.You) YtIcons.PersonFilled else YtIcons.Person,
                        "Tú",
                        tint = if (nav.tab == Tab.You) fg else fgSub,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Tú",
                    color = if (nav.tab == Tab.You) fg else fgSub,
                    fontSize = 10.sp,
                    fontWeight = if (nav.tab == Tab.You) FontWeight.Medium
                    else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun TabItem(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    fg: Color,
    fgSub: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier.height(BottomBarHeight).ytClickable(bounded = false, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon, label,
            tint = if (selected) fg else fgSub,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = if (selected) fg else fgSub,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

// ---------- Miniplayer oficial plano ----------

/**
 * Miniplayer oficial: barra plana de 64dp, miniatura viva a la
 * izquierda (es el propio Watch escalado), título/canal,
 * play/pausa, cerrar y progreso rojo abajo. Picar sube,
 * arrastrar hacia arriba también.
 */
@Composable
private fun MiniPlayer(video: YtVideo, alpha: Float) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val playing = PlayerEngine.isPlaying
    var progress by remember(video.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(video.id, playing) {
        while (true) {
            val dur = PlayerEngine.durationMs()
            progress = if (dur > 0) {
                (PlayerEngine.positionMs().toFloat() / dur).coerceIn(0f, 1f)
            } else 0f
            delay(500)
        }
    }
    val tracker = remember { VelocityTracker() }
    Box(
        Modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .graphicsLayer { this.alpha = alpha }
            .pointerInput(video.id) {
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = {
                        nav.settleWatch(tracker.calculateVelocity().y)
                    },
                    onDragCancel = { nav.settleWatch(0f) },
                ) { change, dragAmount ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    nav.dragWatchBy(dragAmount)
                }
            }
            .ytClickable { nav.expandWatch() },
    ) {
        Row(Modifier.fillMaxSize()) {
            // Hueco transparente de la miniatura: ahí se ve el
            // video vivo del Watch escalado, como el oficial.
            Spacer(Modifier.width(MiniThumbWidth))
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .background(pal.sheet)
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            Column(Modifier.weight(1f)) {
                Text(
                    video.title, color = pal.text, fontSize = 14.sp,
                    fontWeight = FontWeight.Medium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, lineHeight = 18.sp,
                )
                if (video.channelName.isNotBlank()) {
                    Text(video.channelName, color = pal.subtext, fontSize = 12.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            YtIconButton(
                if (playing) YtIcons.Pause else YtIcons.Play,
                if (playing) "Pausar" else "Reproducir",
                onClick = { PlayerEngine.togglePlayPause() },
                size = 48.dp, iconSize = 26.dp,
            )
            YtIconButton(
                YtIcons.Close, "Cerrar",
                onClick = {
                    PlayerEngine.stopAndClear(context)
                    nav.closeWatch()
                },
                size = 48.dp, iconSize = 22.dp,
            )
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(2.dp),
            color = YtRed,
            trackColor = pal.divider,
        )
    }
}

// ---------- Hoja del + central (solo acciones reales) ----------

@Composable
private fun PlusSheet() {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    YtSheet(visible = nav.plusSheet, onDismiss = { nav.plusSheet = false }) {
        Text(
            "Crear",
            color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Abrir o descargar por enlace",
            color = pal.subtext, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(pal.chip)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (link.isEmpty()) {
                    Text("Pega un enlace de YouTube", color = pal.subtext, fontSize = 14.sp)
                }
                BasicTextField(
                    value = link,
                    onValueChange = { link = it },
                    singleLine = true,
                    textStyle = TextStyle(color = pal.text, fontSize = 14.sp),
                    cursorBrush = SolidColor(YtRed),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (link.isNotEmpty()) {
                YtIconButton(
                    YtIcons.Close, "Limpiar",
                    onClick = { link = "" }, size = 36.dp, iconSize = 18.dp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .weight(1f).height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(pal.subscribeBg)
                    .ytClickable {
                        val id = extractVideoId(link)
                        if (id == null) toast(context, "Ese enlace no trae un video válido")
                        else {
                            nav.plusSheet = false
                            link = ""
                            nav.openVideo(YtVideo(id = id, title = ""))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("Abrir", color = pal.subscribeText, fontWeight = FontWeight.Medium)
            }
            Box(
                Modifier
                    .weight(1f).height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(pal.chip)
                    .ytClickable(enabled = !busy) {
                        val id = extractVideoId(link)
                        if (id == null) {
                            toast(context, "Ese enlace no trae un video válido")
                        } else {
                            busy = true
                            scope.launch {
                                val error = downloadVideo(
                                    context, YtVideo(id = id, title = "Video de YouTube"),
                                )
                                busy = false
                                if (error == null) {
                                    toast(context, "Descargando: míralo en Tú → Descargas")
                                    nav.plusSheet = false
                                    link = ""
                                } else toast(context, error)
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(YtIcons.Download, null, tint = pal.text, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        if (busy) "Preparando…" else "Descargar",
                        color = pal.text, fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

// ---------- Aviso de iniciar sesión (acciones con cuenta) ----------

@Composable
private fun LoginPromptSheet() {
    val nav = LocalNav.current
    val pal = palette
    YtSheet(visible = nav.loginPrompt, onDismiss = { nav.loginPrompt = false }) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(YtIcons.Person, null, tint = pal.text, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(14.dp))
            Text(
                "Inicia sesión para continuar",
                color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Me gusta, suscripciones e historial necesitan tu cuenta de YouTube. " +
                    "La sesión se abre dentro de la app.",
                color = pal.subtext, fontSize = 13.5.sp, lineHeight = 19.sp,
            )
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier
                    .fillMaxWidth().height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(pal.subscribeBg)
                    .ytClickable { nav.openLogin() },
                contentAlignment = Alignment.Center,
            ) {
                Text("Iniciar sesión", color = pal.subscribeText, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth().height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(pal.chip)
                    .ytClickable { nav.loginPrompt = false },
                contentAlignment = Alignment.Center,
            ) {
                Text("Ahora no", color = pal.text, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
