package djfaraon.pocoyitube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.core.InnerTube
import djfaraon.pocoyitube.core.YtChannel
import djfaraon.pocoyitube.core.YtVideo
import djfaraon.pocoyitube.player.DownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SubsState {
    val videos = mutableStateListOf<YtVideo>()
    val shorts = mutableStateListOf<YtVideo>()
    var channels by mutableStateOf<List<YtChannel>>(emptyList())
    var continuation by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var loaded by mutableStateOf(false)
    var filter by mutableStateOf("Todo")
}

class YouState {
    val history = mutableStateListOf<YtVideo>()
    val library = mutableStateListOf<YtVideo>()
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var loadedForAccount by mutableStateOf<Boolean?>(null)
}

@Composable
private fun SignInInvite(title: String, body: String, onLogin: () -> Unit) {
    val pal = palette
    Column(
        Modifier.fillMaxSize().padding(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(YtIcons.Subs, null, tint = pal.text, modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(22.dp))
        Text(title, color = pal.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(body, color = pal.subtext, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(pal.subscribeBg)
                .ytClickable(onClick = onLogin)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Iniciar sesión", color = pal.subscribeText, fontWeight = FontWeight.Medium)
        }
    }
}

/**
 * Suscripciones como el oficial: barra superior plana, fila de
 * canales, chips Todo/Videos/Shorts y tarjetas a todo el ancho.
 * Sin cuenta, la invitación oficial a iniciar sesión.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubsScreen(state: SubsState) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var menuVideo by remember { mutableStateOf<YtVideo?>(null) }

    fun refresh() {
        if (!nav.account.connected || state.loading || state.refreshing) return
        state.refreshing = state.videos.isNotEmpty()
        state.loading = state.videos.isEmpty()
        state.error = null
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    InnerTube.subscriptions(context, null)
                }
                state.videos.clear()
                state.videos.addAll(page.videos.filter { !it.isShort }.distinctBy { it.id })
                state.shorts.clear()
                state.shorts.addAll(page.shorts)
                state.channels = page.channels
                state.continuation = page.continuation
                state.loaded = true
                if (state.videos.isEmpty() && state.channels.isEmpty()) {
                    state.error =
                        "Tu cuenta todavía no tiene suscripciones con videos nuevos."
                }
            } catch (e: Exception) {
                if (state.videos.isEmpty()) {
                    state.error = "No se pudieron cargar tus suscripciones."
                } else toast(context, "No se pudo actualizar")
            } finally {
                state.loading = false
                state.refreshing = false
            }
        }
    }

    fun loadMore() {
        val cont = state.continuation ?: return
        if (state.loadingMore || state.loading) return
        state.loadingMore = true
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    InnerTube.subscriptions(context, cont)
                }
                val seen = state.videos.map { it.id }.toHashSet()
                state.videos.addAll(page.videos.filter { !it.isShort && it.id !in seen })
                state.continuation = page.continuation
            } catch (e: Exception) {
                state.continuation = null
            } finally {
                state.loadingMore = false
            }
        }
    }

    LaunchedEffect(nav.account.connected) {
        if (nav.account.connected && !state.loaded) refresh()
    }
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { nearEnd }.collect { if (it) loadMore() }
    }

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.fillMaxSize()) {
            OfficialTopBar {
                YtIconButton(YtIcons.Search, "Buscar", onClick = { nav.openSearch() })
            }
            if (!nav.account.connected) {
                SignInInvite(
                    title = "No te pierdas los videos nuevos",
                    body = "Inicia sesión para ver las novedades de tus canales favoritos.",
                    onLogin = { nav.openLogin() },
                )
            } else {
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = { refresh() },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    when {
                        state.loading && state.videos.isEmpty() -> LoadingState()
                        state.error != null && state.videos.isEmpty() ->
                            ErrorState(state.error!!, onRetry = { refresh() })
                        else -> LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 140.dp),
                        ) {
                            if (state.channels.isNotEmpty()) {
                                item(key = "channels") {
                                    LazyRow(
                                        contentPadding = PaddingValues(
                                            horizontal = 14.dp, vertical = 12.dp,
                                        ),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        items(state.channels, key = { it.id }) { channel ->
                                            Column(
                                                Modifier
                                                    .width(64.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .ytClickable {
                                                        nav.openChannel(channel.id)
                                                    },
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Avatar(channel.avatar, channel.name, 56.dp)
                                                Spacer(Modifier.height(6.dp))
                                                Text(
                                                    channel.name, color = pal.text,
                                                    fontSize = 11.5.sp, maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    ChipsRow(
                                        chips = listOf("Todo", "Videos", "Shorts"),
                                        selected = state.filter,
                                        onSelect = { state.filter = it },
                                        modifier = Modifier.padding(bottom = 12.dp),
                                    )
                                    Box(
                                        Modifier.fillMaxWidth().height(1.dp)
                                            .background(pal.divider),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                            if (state.filter != "Shorts") {
                                items(state.videos, key = { it.id }) { video ->
                                    VideoCard(
                                        video = video,
                                        onOpen = { nav.openVideo(it) },
                                        onChannel = { nav.openChannel(it.channelId) },
                                        onMenu = { menuVideo = it },
                                    )
                                }
                            }
                            if (state.filter != "Videos" && state.shorts.isNotEmpty()) {
                                item(key = "shorts-shelf") {
                                    ShortsShelf(state.shorts, onOpen = { nav.openShort(it) })
                                }
                            }
                            if (state.loadingMore) {
                                item(key = "loading-more") {
                                    Box(
                                        Modifier.fillMaxWidth().padding(20.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("Cargando más…", color = pal.subtext,
                                            fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        VideoMenuSheet(
            video = menuVideo,
            onDismiss = { menuVideo = null },
            onChannel = { nav.openChannel(it.channelId) },
            onDownload = { video ->
                scope.launch {
                    val error = downloadVideo(context, video)
                    toast(context, error ?: "Descargando: míralo en Tú → Descargas")
                }
            },
        )
    }
}

/**
 * Tú como el oficial: barra superior plana, cuenta, Historial en
 * estante, biblioteca, Descargas con progreso y Ajustes.
 */
@Composable
fun YouScreen(state: YouState) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuVideo by remember { mutableStateOf<YtVideo?>(null) }
    val account = nav.account

    LaunchedEffect(account.connected) {
        withContext(Dispatchers.IO) {
            runCatching { DownloadManager.loadExisting(context) }
        }
        if (state.loadedForAccount == account.connected) return@LaunchedEffect
        state.loadedForAccount = account.connected
        if (!account.connected) {
            state.history.clear()
            state.library.clear()
            return@LaunchedEffect
        }
        state.loading = true
        state.error = null
        try {
            val history = withContext(Dispatchers.IO) {
                runCatching { InnerTube.history(context) }.getOrNull()
            }
            val library = withContext(Dispatchers.IO) {
                runCatching { InnerTube.library(context) }.getOrNull()
            }
            state.history.clear()
            history?.let { state.history.addAll(it.videos) }
            state.library.clear()
            library?.let { state.library.addAll(it.videos) }
        } catch (e: Exception) {
            state.error = "No se pudo cargar tu cuenta."
        } finally {
            state.loading = false
        }
    }

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.fillMaxSize()) {
            OfficialTopBar {
                YtIconButton(YtIcons.Search, "Buscar", onClick = { nav.openSearch() })
                YtIconButton(YtIcons.Settings, "Ajustes", onClick = { nav.openSettings() })
            }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 140.dp),
            ) {
                item(key = "account") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .ytClickable {
                                if (account.connected) nav.openSettings() else nav.openLogin()
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (account.connected && !account.photoUrl.isNullOrBlank()) {
                            Avatar(account.photoUrl, account.name ?: "Tú", 72.dp)
                        } else {
                            Box(
                                Modifier.size(72.dp).clip(CircleShape)
                                    .background(pal.chip),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(YtIcons.Person, null, tint = pal.text,
                                    modifier = Modifier.size(40.dp))
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (account.connected) account.name ?: "Tu cuenta"
                                else "Inicia sesión",
                                color = pal.text, fontSize = 20.sp,
                                fontWeight = FontWeight.Bold, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                when {
                                    account.connected && !account.handle.isNullOrBlank() ->
                                        account.handle
                                    account.connected -> "Cuenta de YouTube conectada"
                                    else -> "Para ver tu historial y suscripciones"
                                },
                                color = pal.subtext, fontSize = 13.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!account.connected) {
                                Spacer(Modifier.height(10.dp))
                                Box(
                                    Modifier
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(pal.subscribeBg)
                                        .ytClickable { nav.openLogin() }
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Iniciar sesión", color = pal.subscribeText,
                                        fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                                }
                            }
                        }
                        Icon(YtIcons.ChevronRight, null, tint = pal.subtext,
                            modifier = Modifier.size(22.dp))
                    }
                }

                // Historial real en estante horizontal, como el oficial.
                item(key = "history-head") {
                    SectionTitle(YtIcons.History, "Historial")
                }
                when {
                    !account.connected -> item(key = "history-login") {
                        Text(
                            "Inicia sesión para ver los videos que ya viste.",
                            color = pal.subtext, fontSize = 13.5.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    state.loading && state.history.isEmpty() -> item(key = "history-loading") {
                        Text(
                            "Cargando tu historial…", color = pal.subtext, fontSize = 13.5.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    state.history.isEmpty() -> item(key = "history-empty") {
                        Text(
                            "Todavía no hay videos en tu historial.",
                            color = pal.subtext, fontSize = 13.5.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    else -> item(key = "history-shelf") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                state.history.distinctBy { it.id }.take(15),
                                key = { "h:${it.id}" },
                            ) { video ->
                                Column(
                                    Modifier
                                        .width(160.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .ytClickable { nav.openVideo(video) },
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(8.dp)),
                                    ) {
                                        Thumb(video.thumbUrl, Modifier.fillMaxSize(),
                                            widthPx = 480, heightPx = 270)
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        video.title, color = pal.text, fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Medium, lineHeight = 18.sp,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    )
                                    if (video.channelName.isNotBlank()) {
                                        Text(
                                            video.channelName, color = pal.subtext,
                                            fontSize = 12.sp, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (account.connected && state.library.isNotEmpty()) {
                    item(key = "library-head") {
                        SectionTitle(YtIcons.Playlist, "Tu biblioteca")
                    }
                    items(state.library.distinctBy { it.id }.take(10), key = { "l:${it.id}" }) { video ->
                        CompactRow(video, onOpen = { nav.openVideo(it) },
                            onMenu = { menuVideo = it })
                    }
                }

                // Descargas con progreso/estado reales.
                item(key = "downloads-head") {
                    SectionTitle(YtIcons.Download, "Descargas")
                }
                if (DownloadManager.items.isEmpty()) {
                    item(key = "downloads-empty") {
                        Text(
                            "Los videos que descargues quedan en Películas/PocoyiTUBE.",
                            color = pal.subtext, fontSize = 13.5.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    items(
                        DownloadManager.items,
                        key = { "d:${it.videoId}:${it.fileName ?: ""}" },
                    ) { item ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.width(112.dp).height(63.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            ) {
                                Thumb(item.thumbnail, Modifier.fillMaxSize(),
                                    widthPx = 320, heightPx = 180)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.title, color = pal.text, fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, lineHeight = 18.sp,
                                )
                                Spacer(Modifier.height(4.dp))
                                val stateText = when (item.state) {
                                    "done" -> "Descargado" +
                                        (item.fileName?.let { " • $it" } ?: "")
                                    "error" -> item.error ?: "Error al descargar"
                                    "downloading" ->
                                        "Descargando ${(item.progress * 100).toInt()}%"
                                    "queued" -> "En cola"
                                    else -> item.state
                                }
                                Text(
                                    stateText,
                                    color = if (item.state == "error") YtRed else pal.subtext,
                                    fontSize = 12.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.state == "downloading" || item.state == "queued") {
                                    Spacer(Modifier.height(6.dp))
                                    LinearProgressIndicator(
                                        progress = { item.progress.coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(3.dp)
                                            .clip(RoundedCornerShape(2.dp)),
                                        color = YtRed,
                                        trackColor = pal.divider,
                                    )
                                }
                            }
                            if (item.state == "done") {
                                Icon(YtIcons.Check, null, tint = pal.subtext,
                                    modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                item(key = "settings-row") {
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier.fillMaxWidth().height(1.dp).background(pal.divider),
                    )
                    MenuRow(YtIcons.Settings, "Ajustes") { nav.openSettings() }
                    if (account.connected) {
                        MenuRow(
                            YtIcons.Person, "Cuenta de YouTube",
                            subtitle = account.name ?: account.handle ?: "Conectada",
                        ) { nav.openSettings() }
                    } else {
                        MenuRow(YtIcons.Person, "Iniciar sesión en YouTube") {
                            nav.openLogin()
                        }
                    }
                }
            }
        }
        VideoMenuSheet(
            video = menuVideo,
            onDismiss = { menuVideo = null },
            onChannel = { nav.openChannel(it.channelId) },
            onDownload = { video ->
                scope.launch {
                    val error = downloadVideo(context, video)
                    toast(context, error ?: "Descargando: míralo en Tú → Descargas")
                }
            },
        )
    }
}

@Composable
private fun SectionTitle(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    val pal = palette
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = pal.text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}
