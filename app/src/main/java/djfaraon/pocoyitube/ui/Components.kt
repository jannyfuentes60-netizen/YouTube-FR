package djfaraon.pocoyitube.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.core.YtComment
import djfaraon.pocoyitube.core.YtVideo
import djfaraon.pocoyitube.player.DownloadManager
import djfaraon.pocoyitube.player.StreamResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------- Utilidades reales (compartir, copiar, descargar) ----------

fun toast(context: Context, msg: String) {
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}

fun shareVideo(context: Context, video: YtVideo) {
    val url = if (video.isShort) "https://youtube.com/shorts/${video.id}"
    else "https://youtu.be/${video.id}"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "${video.title}\n$url")
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Compartir")) }
}

fun copyVideoLink(context: Context, video: YtVideo) {
    val url = if (video.isShort) "https://youtube.com/shorts/${video.id}"
    else "https://youtu.be/${video.id}"
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("PocoyiTUBE", url))
    toast(context, "Enlace copiado")
}

/** Resuelve y encola la descarga; devuelve error legible o null. */
suspend fun downloadVideo(context: Context, video: YtVideo): String? {
    val existing = DownloadManager.items.firstOrNull { it.videoId == video.id }
    if (existing != null && existing.state != "error") {
        return "Ya está en Descargas"
    }
    return try {
        val resolved = withContext(Dispatchers.IO) {
            StreamResolver.resolve(context, video.id)
        }
        val cap = if (Prefs.qualityCap > 0) Prefs.qualityCap else 2160
        DownloadManager.enqueue(context, video, resolved, cap)
        null
    } catch (e: Exception) {
        e.message ?: "No se pudo descargar"
    }
}

fun formatMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// ---------- Logo PocoyiTUBE (dibujado, sin asset oficial) ----------

@Composable
fun PocoyiLogo(modifier: Modifier = Modifier) {
    val pal = palette
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 32.dp, height = 22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(YtRed),
            contentAlignment = Alignment.Center,
        ) {
            Icon(YtIcons.Play, contentDescription = null, tint = Color.White,
                modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(
            "PocoyiTUBE",
            color = pal.text,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        )
    }
}

// ---------- Imágenes acotadas (Coil, gama baja) ----------

@Composable
fun Thumb(
    url: String?,
    modifier: Modifier = Modifier,
    widthPx: Int = 720,
    heightPx: Int = 405,
) {
    val context = LocalContext.current
    val pal = palette
    Box(modifier.background(pal.surface)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = remember(url) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(widthPx, heightPx)
                        .crossfade(120)
                        .build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun Avatar(url: String?, name: String, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    val pal = palette
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(pal.chip),
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            val context = LocalContext.current
            AsyncImage(
                model = remember(url) {
                    ImageRequest.Builder(context).data(url).size(144, 144)
                        .crossfade(120).build()
                },
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "?",
                color = pal.text,
                fontSize = (size.value * 0.42f).sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

// ---------- Icono que se convierte ANTES de que la base se mueva ----------

/**
 * Conversión de icono (play↔pausa, outline↔relleno): el icono
 * cambia con escala/alpha rápidos (110 ms). La base que lo
 * contiene anima después con spring más lento y con retardo,
 * así el icono siempre se convierte antes de que la base se
 * estire o desestire, en ambos sentidos.
 */
@Composable
fun MorphIcon(
    icon: ImageVector,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = icon,
        transitionSpec = {
            (fadeIn(tween(110)) + scaleIn(tween(140), initialScale = 0.55f))
                .togetherWith(fadeOut(tween(90)))
        },
        label = "morphIcon",
    ) { current ->
        Icon(current, contentDescription, tint = tint, modifier = modifier)
    }
}

/** Botón circular de vidrio con icono que se convierte. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    tint: Color = palette.text,
) {
    Box(
        modifier
            .size(size)
            .glass(CircleShape)
            .pressable(scaleDown = 0.9f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MorphIcon(icon, contentDescription, tint, Modifier.size(iconSize))
    }
}

/** Pill de vidrio con icono + texto (like, compartir, descargar…). */
@Composable
fun GlassPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = palette.text,
    showLabel: Boolean = true,
) {
    Row(
        modifier
            .height(36.dp)
            .glass(RoundedCornerShape(18.dp))
            .pressable(scaleDown = 0.94f, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        MorphIcon(icon, label, tint, Modifier.size(20.dp))
        if (showLabel && label.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(label, color = tint, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Botón Suscribirse oficial: blanco (o negro en claro) / gris suscrito. */
@Composable
fun SubscribeButton(
    subscribed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pal = palette
    val bg = if (subscribed) pal.subscribedBg else pal.subscribeBg
    val fg = if (subscribed) pal.subscribedText else pal.subscribeText
    Box(
        modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .pressable(scaleDown = 0.94f, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (subscribed) "Suscrito" else "Suscribirse",
            color = fg, fontSize = 13.5.sp, fontWeight = FontWeight.Medium,
        )
    }
}

// ---------- Tarjetas como el YouTube oficial ----------

@Composable
private fun DurationBadge(video: YtVideo, modifier: Modifier = Modifier) {
    when {
        video.isLive -> Box(
            modifier
                .clip(RoundedCornerShape(4.dp))
                .background(YtRed)
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text("EN VIVO", color = Color.White, fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold)
        }
        !video.durationText.isNullOrBlank() -> Box(
            modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.8f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(video.durationText, color = Color.White, fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium)
        }
    }
}

fun metaLine(video: YtVideo, withChannel: Boolean = true): String {
    val parts = mutableListOf<String>()
    if (withChannel && video.channelName.isNotBlank()) parts += video.channelName
    video.viewCountText?.takeIf { it.isNotBlank() }?.let { parts += it }
    video.publishedText?.takeIf { it.isNotBlank() }?.let { parts += it }
    return parts.joinToString(" • ")
}

/** Tarjeta grande 16:9 ancho completo (Inicio, Suscripciones, Canal). */
@Composable
fun VideoCard(
    video: YtVideo,
    onOpen: (YtVideo) -> Unit,
    onChannel: (YtVideo) -> Unit,
    onMenu: (YtVideo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pal = palette
    val context = LocalContext.current
    // Prefetch al tocar (antes de navegar): el resolve arranca
    // con el dedo encima y Watch ya lo encuentra en caché.
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    LaunchedEffect(pressed) {
        if (pressed) {
            runCatching {
                withContext(Dispatchers.IO) { StreamResolver.prefetch(context, video.id) }
            }
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .clickable(interactionSource = interaction, indication = null) { onOpen(video) },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            Thumb(video.thumbUrl, Modifier.fillMaxSize())
            DurationBadge(video, Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 20.dp),
        ) {
            Box(Modifier.pressable(scaleDown = 0.9f) { onChannel(video) }) {
                Avatar(video.channelAvatar, video.channelName, 36.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    video.title, color = pal.text, fontSize = 16.sp,
                    fontWeight = FontWeight.Medium, lineHeight = 21.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val meta = metaLine(video)
                if (meta.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(meta, color = pal.subtext, fontSize = 12.5.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
            Box(
                Modifier.size(36.dp).pressable(scaleDown = 0.85f) { onMenu(video) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(YtIcons.Kebab, "Más opciones", tint = pal.text, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Fila compacta oficial (relacionados, búsqueda, historial). */
@Composable
fun CompactRow(
    video: YtVideo,
    onOpen: (YtVideo) -> Unit,
    onMenu: ((YtVideo) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val pal = palette
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    LaunchedEffect(pressed) {
        if (pressed) {
            runCatching {
                withContext(Dispatchers.IO) { StreamResolver.prefetch(context, video.id) }
            }
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .clickable(interactionSource = interaction, indication = null) { onOpen(video) }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Box(
            Modifier.width(168.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)),
        ) {
            Thumb(video.thumbUrl, Modifier.fillMaxSize(), widthPx = 480, heightPx = 270)
            DurationBadge(video, Modifier.align(Alignment.BottomEnd).padding(5.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                video.title, color = pal.text, fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium, lineHeight = 19.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val meta = metaLine(video)
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, color = pal.subtext, fontSize = 12.sp, lineHeight = 16.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onMenu != null) {
            Box(
                Modifier.size(32.dp).pressable(scaleDown = 0.85f) { onMenu(video) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(YtIcons.Kebab, "Más opciones", tint = pal.text, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Tarjeta 9:16 del estante de Shorts. */
@Composable
fun ShortCard(
    video: YtVideo,
    onOpen: (YtVideo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pal = palette
    Column(modifier.width(150.dp).pressable(scaleDown = 0.97f) { onOpen(video) }) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(9f / 16f).clip(RoundedCornerShape(12.dp)),
        ) {
            Thumb(video.thumbUrl, Modifier.fillMaxSize(), widthPx = 360, heightPx = 640)
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp),
            ) {
                Icon(YtIcons.Kebab, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            video.title, color = pal.text, fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium, lineHeight = 18.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        video.viewCountText?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = pal.subtext, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** Estante de Shorts entre videos, como el oficial. */
@Composable
fun ShortsShelf(
    shorts: List<YtVideo>,
    onOpen: (YtVideo) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (shorts.isEmpty()) return
    val pal = palette
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(YtIcons.ShortsFilled, null, tint = YtRed, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("Shorts", color = pal.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(shorts, key = { it.id }) { short -> ShortCard(short, onOpen) }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(pal.divider))
    }
}

// ---------- Chips de categorías ----------

@Composable
fun ChipsRow(
    chips: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pal = palette
    LazyRow(
        modifier,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(chips, key = { it }) { chip ->
            val isSelected = chip == selected
            Box(
                Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) pal.chipSelectedBg else pal.chip)
                    .pressable(scaleDown = 0.94f) { onSelect(chip) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    chip,
                    color = if (isSelected) pal.chipSelectedText else pal.text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

// ---------- Estados carga / error / vacío ----------

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = palette.subtext, strokeWidth = 2.5.dp,
            modifier = Modifier.size(36.dp))
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val pal = palette
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(YtIcons.Eye, null, tint = pal.subtext, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(message, color = pal.text, fontSize = 15.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(20.dp))
        Box(
            Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(pal.chipSelectedBg)
                .pressable { onRetry() }
                .padding(horizontal = 22.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Reintentar", color = pal.chipSelectedText, fontWeight = FontWeight.Medium)
        }
    }
}

// ---------- Hoja de vidrio (menús, calidad, comentarios, +) ----------

/**
 * Hoja inferior de vidrio dentro de la misma composición (no en
 * otra ventana) para que el backdrop muestree el contenido real
 * de atrás. Se desliza con spring, como Mornye.
 */
@Composable
fun GlassSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val pal = palette
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(180)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onDismiss() },
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                initialOffsetY = { it },
            ) + fadeIn(tween(160)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp)
                    .pointerInput(Unit) { detectTapGestures { } },
                shape = RoundedCornerShape(28.dp),
                strong = true,
            ) {
                Column(Modifier.padding(bottom = 12.dp)) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(vertical = 10.dp)
                            .size(width = 38.dp, height = 4.5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(pal.subtext.copy(alpha = 0.55f)),
                    )
                    content()
                }
            }
        }
    }
}

@Composable
fun MenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val pal = palette
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(scaleDown = 0.98f, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = pal.text, modifier = Modifier.size(23.dp))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = pal.text, fontSize = 15.sp)
            if (subtitle != null) {
                Text(subtitle, color = pal.subtext, fontSize = 12.5.sp)
            }
        }
        trailing?.invoke()
    }
}

/** Menú kebab de un video: todo hace algo real. */
@Composable
fun VideoMenuSheet(
    video: YtVideo?,
    onDismiss: () -> Unit,
    onChannel: (YtVideo) -> Unit,
    onDownload: (YtVideo) -> Unit,
) {
    val context = LocalContext.current
    var last by remember { mutableStateOf<YtVideo?>(null) }
    if (video != null) last = video
    GlassSheet(visible = video != null, onDismiss = onDismiss) {
        last?.let { v ->
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))) {
                    Thumb(v.thumbUrl, Modifier.fillMaxSize(), widthPx = 320, heightPx = 180)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(v.title, color = palette.text, fontSize = 14.sp,
                        fontWeight = FontWeight.Medium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text(metaLine(v), color = palette.subtext, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
            MenuRow(YtIcons.Download, "Descargar") { onDismiss(); onDownload(v) }
            MenuRow(YtIcons.Share, "Compartir") { onDismiss(); shareVideo(context, v) }
            MenuRow(YtIcons.Link, "Copiar enlace") { onDismiss(); copyVideoLink(context, v) }
            if (v.channelId != null) {
                MenuRow(YtIcons.Person, "Ver canal", subtitle = v.channelName) {
                    onDismiss(); onChannel(v)
                }
            }
        }
    }
}

// ---------- Switch estilo iOS (Ajustes tipo BitChord) ----------

@Composable
fun IosSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val pal = palette
    val thumbOffset by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "iosSwitch",
    )
    Box(
        Modifier
            .size(width = 51.dp, height = 31.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (checked) Color(0xFF34C759)
                else if (pal.dark) Color(0xFF39393D) else Color(0xFFE9E9EA)
            )
            .pressable(scaleDown = 0.95f) { onChange(!checked) }
            .padding(2.dp),
    ) {
        Box(
            Modifier
                .size(27.dp)
                .align(Alignment.CenterStart)
                .offset(x = (20f * thumbOffset).dp)
                .clip(CircleShape)
                .background(Color.White)
                .border(0.5.dp, Color.Black.copy(alpha = 0.06f), CircleShape),
        )
    }
}

// ---------- Comentarios reales ----------

@Composable
fun CommentRow(comment: YtComment) {
    val pal = palette
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Avatar(comment.avatar, comment.author, 36.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val head = listOfNotNull(
                comment.author.takeIf { it.isNotBlank() },
                comment.publishedText?.takeIf { it.isNotBlank() },
            ).joinToString(" • ")
            Text(head, color = pal.subtext, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(comment.text, color = pal.text, fontSize = 14.sp, lineHeight = 19.sp)
            comment.likeCountText?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(YtIcons.Like, null, tint = pal.subtext, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(it, color = pal.subtext, fontSize = 12.sp)
                }
            }
        }
    }
}
