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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.core.InnerTube
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.core.YtChannel
import djfaraon.pocoyitube.core.YtVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Filtros oficiales de búsqueda (params conocidos de YouTube). */
private val SearchFilters = listOf(
    "Todo" to null,
    "Videos" to "EgIQAQ%3D%3D",
    "Shorts" to "EgQQARgB",
    "En vivo" to "EgJAAQ%3D%3D",
)

/**
 * Buscar como el oficial: campo pill plano con sugerencias en
 * vivo, historial local, resultados a todo el ancho + estante
 * de Shorts y filtros reales Todo/Videos/Shorts/En vivo.
 */
@Composable
fun SearchScreen(initialQuery: String) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    var query by remember { mutableStateOf(initialQuery) }
    var submitted by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Todo") }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var history by remember { mutableStateOf(Prefs.searchHistory(context)) }
    val videos = remember { mutableStateListOf<YtVideo>() }
    val shorts = remember { mutableStateListOf<YtVideo>() }
    var channels by remember { mutableStateOf<List<YtChannel>>(emptyList()) }
    var continuation by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menuVideo by remember { mutableStateOf<YtVideo?>(null) }
    val listState = rememberLazyListState()

    fun runSearch(q: String, filterName: String = filter) {
        val trimmed = q.trim()
        if (trimmed.isEmpty()) return
        submitted = trimmed
        query = trimmed
        Prefs.addSearchHistory(context, trimmed)
        history = Prefs.searchHistory(context)
        keyboard?.hide()
        loading = true
        error = null
        val params = SearchFilters.firstOrNull { it.first == filterName }?.second
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    InnerTube.search(context, trimmed, params, null, nav.account.connected)
                }
                videos.clear()
                videos.addAll(page.videos.filter { !it.isShort }.distinctBy { it.id })
                shorts.clear()
                shorts.addAll(
                    page.shorts.ifEmpty { page.videos.filter { it.isShort } },
                )
                channels = page.channels
                continuation = page.continuation
                if (videos.isEmpty() && shorts.isEmpty() && channels.isEmpty()) {
                    error = "Sin resultados para «$trimmed»."
                }
            } catch (e: Exception) {
                error = "No se pudo buscar. Revisa tu conexión."
            } finally {
                loading = false
            }
        }
    }

    fun loadMore() {
        val cont = continuation ?: return
        if (loadingMore || loading || submitted.isEmpty()) return
        loadingMore = true
        val params = SearchFilters.firstOrNull { it.first == filter }?.second
        scope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    InnerTube.search(context, submitted, params, cont, nav.account.connected)
                }
                val seen = videos.map { it.id }.toHashSet()
                videos.addAll(page.videos.filter { !it.isShort && it.id !in seen })
                val seenShorts = shorts.map { it.id }.toHashSet()
                shorts.addAll(page.shorts.filter { it.id !in seenShorts })
                continuation = page.continuation
            } catch (e: Exception) {
                continuation = null
            } finally {
                loadingMore = false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (initialQuery.isNotBlank()) runSearch(initialQuery)
        else runCatching { focusRequester.requestFocus() }
    }
    // Sugerencias en vivo con debounce.
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty() || q == submitted) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        suggestions = runCatching {
            withContext(Dispatchers.IO) { InnerTube.suggestions(q) }
        }.getOrDefault(emptyList())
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

    val showSuggestions = query.isNotBlank() && query.trim() != submitted &&
        suggestions.isNotEmpty()
    val showHistory = query.isBlank() && submitted.isEmpty()

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.fillMaxSize()) {
            // Barra de búsqueda oficial: atrás + pill + limpiar.
            Row(
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(42.dp).ytClickable { nav.back() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(YtIcons.Back, "Atrás", tint = pal.text, modifier = Modifier.size(24.dp))
                }
                Row(
                    Modifier.weight(1f).height(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(pal.chip)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Buscar en PocoyiTUBE", color = pal.subtext, fontSize = 16.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = pal.text, fontSize = 16.sp),
                            cursorBrush = SolidColor(YtRed),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { runSearch(query) },
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            Modifier.size(34.dp).ytClickable {
                                query = ""
                                submitted = ""
                                videos.clear()
                                shorts.clear()
                                channels = emptyList()
                                error = null
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(YtIcons.Close, "Limpiar", tint = pal.text,
                                modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Spacer(Modifier.width(4.dp))
            }

            when {
                showSuggestions -> LazyColumn(Modifier.fillMaxSize()) {
                    items(suggestions, key = { it }) { suggestion ->
                        Row(
                            Modifier.fillMaxWidth()
                                .ytClickable { runSearch(suggestion) }
                                .padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(YtIcons.Search, null, tint = pal.text,
                                modifier = Modifier.size(21.dp))
                            Spacer(Modifier.width(18.dp))
                            Text(
                                suggestion, color = pal.text, fontSize = 15.sp,
                                fontWeight = FontWeight.Medium, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                Modifier.size(34.dp).ytClickable {
                                    query = suggestion
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(YtIcons.ArrowUpRight, "Completar", tint = pal.subtext,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                showHistory -> LazyColumn(Modifier.fillMaxSize()) {
                    if (history.isNotEmpty()) {
                        item(key = "history-head") {
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Historial de búsqueda", color = pal.text,
                                    fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    Modifier.clip(RoundedCornerShape(16.dp))
                                        .ytClickable {
                                            Prefs.clearSearchHistory(context)
                                            history = emptyList()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Text("Borrar todo", color = pal.subtext, fontSize = 13.sp)
                                }
                            }
                        }
                        items(history, key = { it }) { entry ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .ytClickable { runSearch(entry) }
                                    .padding(horizontal = 18.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(YtIcons.History, null, tint = pal.text,
                                    modifier = Modifier.size(21.dp))
                                Spacer(Modifier.width(18.dp))
                                Text(entry, color = pal.text, fontSize = 15.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        item(key = "history-empty") {
                            Text(
                                "Busca videos, Shorts y canales de YouTube.",
                                color = pal.subtext, fontSize = 14.sp,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                }
                loading -> LoadingState()
                error != null && videos.isEmpty() && shorts.isEmpty() ->
                    ErrorState(error!!, onRetry = { runSearch(submitted) })
                submitted.isNotEmpty() -> Column(Modifier.fillMaxSize()) {
                    ChipsRow(
                        chips = SearchFilters.map { it.first },
                        selected = filter,
                        onSelect = { name ->
                            if (name != filter) {
                                filter = name
                                runSearch(submitted, name)
                            }
                        },
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 6.dp, bottom = 140.dp),
                    ) {
                        items(channels, key = { "ch:${it.id}" }) { channel ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .ytClickable {
                                        nav.openChannel(channel.id)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Avatar(channel.avatar, channel.name, 56.dp)
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(channel.name, color = pal.text, fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis)
                                    channel.subscriberCountText?.let {
                                        Text(it, color = pal.subtext, fontSize = 12.5.sp)
                                    }
                                }
                                Icon(YtIcons.ChevronRight, null, tint = pal.subtext,
                                    modifier = Modifier.size(20.dp))
                            }
                        }
                        items(videos.take(4), key = { it.id }) { video ->
                            VideoCard(
                                video = video,
                                onOpen = { nav.openVideo(it) },
                                onChannel = { nav.openChannel(it.channelId) },
                                onMenu = { menuVideo = it },
                            )
                        }
                        if (shorts.isNotEmpty()) {
                            item(key = "shorts-shelf") {
                                ShortsShelf(shorts, onOpen = { nav.openShort(it) })
                            }
                        }
                        items(videos.drop(4), key = { it.id }) { video ->
                            VideoCard(
                                video = video,
                                onOpen = { nav.openVideo(it) },
                                onChannel = { nav.openChannel(it.channelId) },
                                onMenu = { menuVideo = it },
                            )
                        }
                        if (loadingMore) {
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
                else -> Spacer(Modifier.height(1.dp))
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

