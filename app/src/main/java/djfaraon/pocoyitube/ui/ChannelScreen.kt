package djfaraon.pocoyitube.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.core.InnerTube
import djfaraon.pocoyitube.core.YtChannelPage
import djfaraon.pocoyitube.core.YtVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Canal como el oficial: banner, avatar, handle, subs y videos. */
@Composable
fun ChannelScreen(channelId: String) {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember(channelId) { mutableStateOf<YtChannelPage?>(null) }
    var loading by remember(channelId) { mutableStateOf(true) }
    var error by remember(channelId) { mutableStateOf<String?>(null) }
    var subscribed by remember(channelId) { mutableStateOf(false) }
    var menuVideo by remember { mutableStateOf<YtVideo?>(null) }
    var reloadKey by remember(channelId) { mutableStateOf(0) }

    LaunchedEffect(channelId, reloadKey) {
        loading = true
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                InnerTube.channel(context, channelId, nav.account.connected)
            }
            page = result
            subscribed = result.subscribed
        } catch (e: Exception) {
            error = "No se pudo cargar el canal. Revisa tu conexión."
        } finally {
            loading = false
        }
    }

    fun toggleSubscribe() {
        if (!nav.requireAccount()) return
        val now = !subscribed
        subscribed = now
        scope.launch(Dispatchers.IO) {
            runCatching {
                if (now) InnerTube.subscribe(context, channelId)
                else InnerTube.unsubscribe(context, channelId)
            }.onFailure {
                withContext(Dispatchers.Main) {
                    subscribed = !now
                    toast(context, "No se pudo cambiar la suscripción")
                }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        when {
            loading && page == null -> LoadingState()
            error != null && page == null ->
                ErrorState(error!!, onRetry = { reloadKey++ })
            page != null -> {
                val channel = page!!
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    item(key = "header") {
                        Column {
                            if (!channel.banner.isNullOrBlank()) {
                                Box(
                                    Modifier.fillMaxWidth()
                                        .aspectRatio(16f / 5.2f),
                                ) {
                                    Thumb(channel.banner, Modifier.fillMaxSize(),
                                        widthPx = 1080, heightPx = 360)
                                }
                            } else {
                                Spacer(Modifier.statusBarsPadding().height(56.dp))
                            }
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Avatar(channel.avatar, channel.name ?: "Canal", 72.dp)
                                    Spacer(Modifier.width(16.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            channel.name ?: "Canal",
                                            color = pal.text, fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold, maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val meta = listOfNotNull(
                                            channel.handle,
                                            channel.subscriberCountText,
                                        ).filter { it.isNotBlank() }.joinToString(" • ")
                                        if (meta.isNotBlank()) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(meta, color = pal.subtext, fontSize = 12.5.sp,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(16.dp))
                                Box(
                                    Modifier.fillMaxWidth().height(40.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(
                                            if (subscribed) pal.subscribedBg
                                            else pal.subscribeBg
                                        )
                                        .pressable(scaleDown = 0.98f) { toggleSubscribe() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (subscribed) "Suscrito" else "Suscribirse",
                                        color = if (subscribed) pal.subscribedText
                                        else pal.subscribeText,
                                        fontWeight = FontWeight.Medium, fontSize = 14.sp,
                                    )
                                }
                            }
                        }
                    }
                    if (channel.page.shorts.isNotEmpty()) {
                        item(key = "shorts") {
                            ShortsShelf(channel.page.shorts,
                                onOpen = { nav.openShort(it) })
                        }
                    }
                    items(channel.page.videos.distinctBy { it.id }, key = { it.id }) { video ->
                        VideoCard(
                            video = video,
                            onOpen = { nav.openVideo(it) },
                            onChannel = { },
                            onMenu = { menuVideo = it },
                        )
                    }
                    if (channel.page.videos.isEmpty() && channel.page.shorts.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                "Este canal todavía no muestra videos aquí.",
                                color = pal.subtext, fontSize = 14.sp,
                                modifier = Modifier.padding(24.dp),
                            )
                        }
                    }
                }
            }
        }
        // Atrás de vidrio sobre el banner.
        Box(
            Modifier.align(Alignment.TopStart).statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp),
        ) {
            GlassIconButton(
                YtIcons.Back, "Atrás", onClick = { nav.back() },
                tint = if (!page?.banner.isNullOrBlank()) Color.White else pal.text,
            )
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
