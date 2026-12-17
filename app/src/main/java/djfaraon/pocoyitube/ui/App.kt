package djfaraon.pocoyitube.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.core.YtVideo
import djfaraon.pocoyitube.player.DownloadManager
import djfaraon.pocoyitube.player.PlayerEngine
import djfaraon.pocoyitube.session.YouTubeSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { Home, Shorts, Subs, You }

sealed interface Screen {
    data class Watch(val video: YtVideo) : Screen
    data class Channel(val channelId: String) : Screen
    data class Search(val query: String = "") : Screen
    data object Settings : Screen
    data object Login : Screen
}

/**
 * Navegación simple propia (sin nav-compose): pestañas + pila de
 * pantallas. También lleva la cuenta y el miniplayer.
 */
class Navigator {
    var tab by mutableStateOf(Tab.Home)
    val stack = mutableStateListOf<Screen>()
    var account by mutableStateOf(YouTubeSession.Account(connected = false))
    var miniVideo by mutableStateOf<YtVideo?>(null)
    var shortsSeed by mutableStateOf<YtVideo?>(null)
    var loginPrompt by mutableStateOf(false)
    var plusSheet by mutableStateOf(false)

    fun openVideo(video: YtVideo) {
        if (video.isShort) { openShort(video); return }
        miniVideo = null
        val top = stack.lastOrNull()
        if (top is Screen.Watch && top.video.id == video.id) return
        stack.add(Screen.Watch(video))
    }

    fun openShort(video: YtVideo) {
        miniVideo = null
        shortsSeed = video
        stack.clear()
        tab = Tab.Shorts
    }

    fun openChannel(channelId: String?) {
        if (!channelId.isNullOrBlank()) stack.add(Screen.Channel(channelId))
    }

    fun openSearch(query: String = "") { stack.add(Screen.Search(query)) }
    fun openSettings() { stack.add(Screen.Settings) }
    fun openLogin() { loginPrompt = false; stack.add(Screen.Login) }

    /** true si consumió el atrás. */
    fun back(): Boolean {
        val top = stack.lastOrNull()
        if (top != null) {
            stack.removeAt(stack.lastIndex)
            // Al salir de Watch con video cargado queda el miniplayer.
            if (top is Screen.Watch && PlayerEngine.currentVideo?.id == top.video.id) {
                miniVideo = top.video
            }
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
    // Breadcrumb de primera composición (síncrono): si el GPU
    // muere dibujando el primer frame, el archivo llega hasta aquí.
    remember {
        AppLog.breadcrumb(
            context,
            "6 primera composición (backdrop=${backdropAllowed()})",
        )
        true
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        AppLog.breadcrumb(context, "7 primer frame presentado")
        delay(3000)
        AppLog.breadcrumb(context, "8 vivo tras 3 s")
        // Backdrop diferido: arranque seguro (0.2.2 abrió así) y
        // a los 3 s vivo entra el blur real tipo BitChord. El
        // breadcrumb va ANTES de armar: si el GPU muere al
        // activar, el startup.log lo dice exacto.
        if (!backdropAllowed()) {
            AppLog.breadcrumb(
                context,
                "9 activando backdrop diferido (solo blur)",
            )
            armBackdrop()
            delay(1500)
            AppLog.breadcrumb(context, "10 backdrop diferido vivo")
        }
    }
    val nav = remember { Navigator() }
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
        val backdrop = rememberLayerBackdrop()
        val glassOn = glassLayerEnabled()
        CompositionLocalProvider(
            LocalNav provides nav,
            LocalBackdrop provides if (glassOn) backdrop else null,
        ) {
            Box(Modifier.fillMaxSize().background(pal.bg)) {
                // Contenido registrado como fondo del vidrio: las
                // barras/pills/menús de arriba refractan esto.
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(if (glassOn) Modifier.layerBackdrop(backdrop) else Modifier)
                        .background(pal.bg),
                ) {
                    val top = nav.stack.lastOrNull()
                    AnimatedContent(
                        targetState = top?.let { "screen:$it" } ?: "tab:${nav.tab}",
                        transitionSpec = {
                            (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { it / 14 })
                                .togetherWith(
                                    fadeOut(tween(160)) +
                                        slideOutHorizontally(tween(200)) { -it / 18 }
                                )
                        },
                        label = "nav",
                    ) { key ->
                        Box(Modifier.fillMaxSize().background(pal.bg)) {
                            when {
                                key.startsWith("screen:") -> when (val s = top) {
                                    is Screen.Watch -> WatchScreen(s.video)
                                    is Screen.Channel -> ChannelScreen(s.channelId)
                                    is Screen.Search -> SearchScreen(s.query)
                                    Screen.Settings -> SettingsScreen()
                                    Screen.Login -> LoginScreen()
                                    null -> Unit
                                }
                                else -> when (nav.tab) {
                                    Tab.Home -> HomeScreen(homeState)
                                    Tab.Shorts -> ShortsScreen(shortsState, active = true)
                                    Tab.Subs -> SubsScreen(subsState)
                                    Tab.You -> YouScreen(youState)
                                }
                            }
                        }
                    }
                }

                val inTabs = nav.stack.isEmpty()
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    if (inTabs && nav.miniVideo != null && nav.tab != Tab.Shorts) {
                        MiniPlayer(nav.miniVideo!!)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (inTabs) {
                        BottomBar()
                        Spacer(Modifier.height(10.dp))
                    }
                }

                PlusSheet()
                LoginPromptSheet()
            }
        }
    }

    BackHandler(enabled = nav.stack.isNotEmpty() || nav.tab != Tab.Home) {
        nav.back()
    }
}

// ---------- Barra inferior flotante de vidrio ----------

@Composable
private fun BottomBar() {
    val nav = LocalNav.current
    val pal = palette
    // Posiciones: Inicio 0, Shorts 1, + 2, Suscripciones 3, Tú 4.
    val slot = when (nav.tab) {
        Tab.Home -> 0; Tab.Shorts -> 1; Tab.Subs -> 3; Tab.You -> 4
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(64.dp)
            .glass(RoundedCornerShape(32.dp)),
    ) {
        val itemWidth = maxWidth / 5
        val pillX by animateDpAsState(
            targetValue = itemWidth * slot + 5.dp,
            // Spring más lento que la conversión del icono (110 ms):
            // el icono se convierte ANTES de que la pastilla se mueva.
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 230f),
            label = "pillX",
        )
        // Estiramiento con retardo: la base se estira después de
        // que el icono ya se convirtió, en ambos sentidos.
        val stretch = remember { Animatable(1f) }
        LaunchedEffect(slot) {
            delay(110)
            stretch.animateTo(1.22f, tween(130))
            stretch.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 320f),
            )
        }
        Box(
            Modifier
                .offset(x = pillX, y = 6.dp)
                .width(itemWidth - 10.dp)
                .height(52.dp)
                .graphicsLayer { scaleX = stretch.value }
                .glass(RoundedCornerShape(26.dp), strong = true),
        )
        Row(Modifier.fillMaxSize()) {
            TabItem(
                Modifier.weight(1f),
                icon = if (nav.tab == Tab.Home) YtIcons.HomeFilled else YtIcons.Home,
                label = "Inicio",
                selected = nav.tab == Tab.Home,
            ) { nav.tab = Tab.Home }
            TabItem(
                Modifier.weight(1f),
                icon = if (nav.tab == Tab.Shorts) YtIcons.ShortsFilled else YtIcons.Shorts,
                label = "Shorts",
                selected = nav.tab == Tab.Shorts,
            ) { nav.tab = Tab.Shorts }
            // + central oficial: círculo de vidrio, sin etiqueta.
            Box(
                Modifier.weight(1f).fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .glass(CircleShape, strong = true)
                        .pressable(scaleDown = 0.88f) { nav.plusSheet = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(YtIcons.Plus, "Crear", tint = pal.text, modifier = Modifier.size(26.dp))
                }
            }
            TabItem(
                Modifier.weight(1f),
                icon = if (nav.tab == Tab.Subs) YtIcons.SubsFilled else YtIcons.Subs,
                label = "Suscripciones",
                selected = nav.tab == Tab.Subs,
            ) { nav.tab = Tab.Subs }
            // Tú: avatar de la cuenta o personita.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .pressable(scaleDown = 0.92f) { nav.tab = Tab.You },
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
                                    Modifier.border(1.6.dp, pal.text, CircleShape)
                                else Modifier
                            ),
                    ) {
                        Avatar(account.photoUrl, account.name ?: "Tú", 24.dp)
                    }
                } else {
                    MorphIcon(
                        if (nav.tab == Tab.You) YtIcons.PersonFilled else YtIcons.Person,
                        "Tú",
                        if (nav.tab == Tab.You) pal.text else pal.subtext,
                        Modifier.size(24.dp),
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Tú",
                    color = if (nav.tab == Tab.You) pal.text else pal.subtext,
                    fontSize = 10.sp,
                    fontWeight = if (nav.tab == Tab.You) FontWeight.Medium else FontWeight.Normal,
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
    onClick: () -> Unit,
) {
    val pal = palette
    Column(
        modifier.fillMaxSize().pressable(scaleDown = 0.92f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // El icono se convierte en 110 ms; la pastilla llega después.
        MorphIcon(
            icon, label,
            if (selected) pal.text else pal.subtext,
            Modifier.size(24.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = if (selected) pal.text else pal.subtext,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

// ---------- Miniplayer de vidrio ----------

@Composable
private fun MiniPlayer(video: YtVideo) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val playing = PlayerEngine.isPlaying
    var progress by remember(video.id) { mutableStateOf(0f) }
    LaunchedEffect(video.id, playing) {
        while (true) {
            val dur = PlayerEngine.durationMs()
            progress = if (dur > 0) {
                (PlayerEngine.positionMs().toFloat() / dur).coerceIn(0f, 1f)
            } else 0f
            delay(500)
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .glass(RoundedCornerShape(18.dp), strong = true)
            .pressable(scaleDown = 0.985f) {
                val v = nav.miniVideo ?: return@pressable
                nav.miniVideo = null
                nav.stack.add(Screen.Watch(v))
            },
    ) {
        Column {
            Row(
                Modifier.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(10.dp)),
                ) { Thumb(video.thumbUrl, Modifier.fillMaxSize(), widthPx = 320, heightPx = 180) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        video.title, color = pal.text, fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, lineHeight = 17.sp,
                    )
                    if (video.channelName.isNotBlank()) {
                        Text(video.channelName, color = pal.subtext, fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Box(
                    Modifier.size(42.dp).pressable(scaleDown = 0.88f) {
                        PlayerEngine.togglePlayPause()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    MorphIcon(
                        if (playing) YtIcons.Pause else YtIcons.Play,
                        if (playing) "Pausar" else "Reproducir",
                        pal.text, Modifier.size(26.dp),
                    )
                }
                Box(
                    Modifier.size(42.dp).pressable(scaleDown = 0.88f) {
                        PlayerEngine.stopAndClear(context)
                        nav.miniVideo = null
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(YtIcons.Close, "Cerrar", tint = pal.text, modifier = Modifier.size(22.dp))
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = YtRed,
                trackColor = pal.divider,
            )
        }
    }
}

// ---------- Hoja del + central (honesta) ----------

@Composable
private fun PlusSheet() {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    GlassSheet(visible = nav.plusSheet, onDismiss = { nav.plusSheet = false }) {
        Text(
            "Crear",
            color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        MenuRow(
            YtIcons.Upload, "Subir un video",
            subtitle = "Llega en una versión posterior",
            onClick = { toast(context, "Subir videos llega en una versión posterior") },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Abrir o descargar por enlace",
            color = pal.subtext, fontSize = 12.5.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(pal.chip)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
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
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier
                    .weight(1f).height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(pal.subscribeBg)
                    .pressable {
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
                    .weight(1f).height(44.dp)
                    .glass(RoundedCornerShape(22.dp), strong = true)
                    .pressable(enabled = !busy) {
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
    GlassSheet(visible = nav.loginPrompt, onDismiss = { nav.loginPrompt = false }) {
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
                    .fillMaxWidth().height(46.dp)
                    .clip(RoundedCornerShape(23.dp))
                    .background(pal.subscribeBg)
                    .pressable { nav.openLogin() },
                contentAlignment = Alignment.Center,
            ) {
                Text("Iniciar sesión", color = pal.subscribeText, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth().height(46.dp)
                    .glass(RoundedCornerShape(23.dp), strong = true)
                    .pressable { nav.loginPrompt = false },
                contentAlignment = Alignment.Center,
            ) {
                Text("Ahora no", color = pal.text, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
