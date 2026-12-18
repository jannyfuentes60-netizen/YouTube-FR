package djfaraon.pocoyitube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.InnerTube
import djfaraon.pocoyitube.core.YtVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Inicio como el oficial: barra superior plana con logo, chips
 * de categorías, tarjetas a todo el ancho y estante de Shorts.
 * Estado hoisted en App: volver a la pestaña no recarga.
 */
class HomeState {
    val videos = mutableStateListOf<YtVideo>()
    val shorts = mutableStateListOf<YtVideo>()
    var chips by mutableStateOf<List<String>>(emptyList())
    var selectedChip by mutableStateOf("Todo")
    var continuation by mutableStateOf<String?>(null)
    var loading by mutableStateOf(false)
    var refreshing by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** Sin cuenta y feed vacío: cayó a búsqueda amplia real. */
    var fallback by mutableStateOf(false)
    var loadedForAccount by mutableStateOf<Boolean?>(null)
}

private val DefaultChips = listOf(
    "Todo", "Música", "En vivo", "Videojuegos", "Noticias", "Deportes", "Comedia",
)

private fun chipQuery(chip: String): String? = when (chip) {
    "Todo" -> null
    "Música" -> "música"
    "En vivo" -> "en vivo"
    "Videojuegos" -> "videojuegos"
    "Noticias" -> "noticias hoy"
    "Deportes" -> "deportes"
    "Comedia" -> "comedia"
    else -> chip // chip real del feed: busca eso de verdad
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: HomeState) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var menuVideo by remember { mutableStateOf<YtVideo?>(null) }
    val connected = nav.account.connected

    fun applyPage(
        pageVideos: List<YtVideo>,
        pageShorts: List<YtVideo>,
        pageChips: List<String>,
        continuation: String?,
        append: Boolean,
    ) {
        if (!append) {
            state.videos.clear()
            state.shorts.clear()
        }
        val seen = state.videos.map { it.id }.toHashSet()
        state.videos.addAll(pageVideos.filter { it.id !in seen && !it.isShort })
        val seenShorts = state.shorts.map { it.id }.toHashSet()
        state.shorts.addAll(pageShorts.filter { it.id !in seenShorts })
        if (pageChips.isNotEmpty() && state.selectedChip == "Todo") {
            state.chips = listOf("Todo") + pageChips.filter { it != "Todo" }
        }
        state.continuation = continuation
    }

    suspend fun loadFirst() {
        val query = chipQuery(state.selectedChip)
        if (query != null) {
            state.fallback = false
            val page = withContext(Dispatchers.IO) {
                InnerTube.search(context, query, null, null, connected)
            }
            applyPage(page.videos, page.shorts, page.chips, page.continuation, append = false)
            return
        }
        // Todo = feed. Con cuenta es su feed oficial; sin cuenta
        // puede venir vacío y se cae a búsqueda amplia real con
        // aviso, sin inventar feed.
        val page = withContext(Dispatchers.IO) {
            InnerTube.home(context, connected, null)
        }
        if (page.videos.isEmpty() && !connected) {
            state.fallback = true
            val search = withContext(Dispatchers.IO) {
                InnerTube.search(context, "videos virales", null, null, false)
            }
            applyPage(search.videos, search.shorts, search.chips, search.continuation, false)
        } else {
            state.fallback = false
            applyPage(page.videos, page.shorts, page.chips, page.continuation, false)
        }
    }

    fun refresh() {
        if (state.loading || state.refreshing) return
        state.refreshing = state.videos.isNotEmpty()
        state.loading = state.videos.isEmpty()
        state.error = null
        scope.launch {
            try {
                loadFirst()
                state.loadedForAccount = connected
                AppLog.breadcrumb(
                    context,
                    "Home cargado: ${state.videos.size} videos, " +
                        "${state.shorts.size} shorts",
                )
            } catch (e: Exception) {
                AppLog.breadcrumb(context, "Home error: ${e.message}")
                if (state.videos.isEmpty()) {
                    state.error = "No se pudo cargar Inicio. Revisa tu conexión."
                } else {
                    toast(context, "No se pudo actualizar")
                }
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
                val query = chipQuery(state.selectedChip)
                val page = withContext(Dispatchers.IO) {
                    when {
                        query != null ->
                            InnerTube.search(context, query, null, cont, connected)
                        state.fallback ->
                            InnerTube.search(context, "videos virales", null, cont, false)
                        else -> InnerTube.home(context, connected, cont)
                    }
                }
                applyPage(page.videos, page.shorts, page.chips, page.continuation, append = true)
            } catch (e: Exception) {
                // Paginación fallida: se deja de pedir, sin tumbar la lista.
                state.continuation = null
            } finally {
                state.loadingMore = false
            }
        }
    }

    LaunchedEffect(connected) {
        if (state.loadedForAccount != connected) refresh()
    }

    // Paginación al acercarse al final.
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
            // Barra superior plana oficial: logo, buscar, avatar.
            OfficialTopBar {
                YtIconButton(
                    YtIcons.Search, "Buscar",
                    onClick = { nav.openSearch() },
                )
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .ytClickable { nav.tab = Tab.You },
                    contentAlignment = Alignment.Center,
                ) {
                    val account = nav.account
                    if (account.connected && !account.photoUrl.isNullOrBlank()) {
                        Avatar(account.photoUrl, account.name ?: "Tú", 28.dp)
                    } else {
                        Icon(
                            YtIcons.Person, "Tú", tint = pal.text,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            }
            // Chips oficiales sobre fondo sólido, con divisor.
            Column(Modifier.fillMaxWidth().background(pal.bg)) {
                ChipsRow(
                    chips = state.chips.ifEmpty { DefaultChips },
                    selected = state.selectedChip,
                    onSelect = { chip ->
                        if (chip != state.selectedChip) {
                            state.selectedChip = chip
                            state.videos.clear()
                            state.shorts.clear()
                            state.continuation = null
                            refresh()
                        }
                    },
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(pal.divider))
            }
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
                        if (state.fallback && !connected) {
                            item(key = "login-banner") {
                                LoginBanner { nav.openLogin() }
                            }
                        }
                        itemsIndexed(state.videos, key = { _, v -> v.id }) { index, video ->
                            VideoCard(
                                video = video,
                                onOpen = { nav.openVideo(it) },
                                onChannel = { nav.openChannel(it.channelId) },
                                onMenu = { menuVideo = it },
                            )
                            // Estante de Shorts entre videos, como el oficial.
                            if (index == 3 && state.shorts.isNotEmpty()) {
                                ShortsShelf(state.shorts, onOpen = { nav.openShort(it) })
                                Spacer(Modifier.height(12.dp))
                            }
                        }
                        if (state.videos.isNotEmpty() && state.shorts.isNotEmpty() &&
                            state.videos.size <= 3
                        ) {
                            item(key = "shorts-shelf-end") {
                                ShortsShelf(state.shorts, onOpen = { nav.openShort(it) })
                            }
                        }
                        if (state.loadingMore) {
                            item(key = "loading-more") {
                                Box(
                                    Modifier.fillMaxWidth().padding(20.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Cargando más…", color = pal.subtext, fontSize = 13.sp)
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
                    toast(
                        context,
                        error ?: "Descargando: míralo en Tú → Descargas",
                    )
                }
            },
        )
    }
}

@Composable
private fun LoginBanner(onLogin: () -> Unit) {
    val pal = palette
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(pal.surface)
            .padding(18.dp),
    ) {
        Text(
            "Estás viendo videos virales",
            color = pal.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            "Inicia sesión para ver tu feed de YouTube, tus suscripciones e historial.",
            color = pal.subtext, fontSize = 13.5.sp, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(pal.subscribeBg)
                .ytClickable(onClick = onLogin)
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Iniciar sesión", color = pal.subscribeText, fontWeight = FontWeight.Medium,
                fontSize = 14.sp)
        }
    }
}
