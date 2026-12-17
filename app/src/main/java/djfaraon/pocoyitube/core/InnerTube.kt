package djfaraon.pocoyitube.core

import android.content.Context
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.session.YouTubeSession
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Cliente InnerTube de YouTube GENERAL (www.youtube.com, cliente WEB),
 * puerto Kotlin del parser de la 0.1.0 Flutter (probado con fixtures
 * reales capturados en vivo el 2026-12-17). Con sesión usa las
 * cookies cifradas de YouTubeSession; sin sesión todo va anónimo.
 * Los streams NO salen de aquí: eso es player.StreamResolver
 * (IOS/ANDROID, que sí dan URL directa; WEB sin PoToken no).
 */
object InnerTube {
    // Llave pública del cliente InnerTube web (la misma que usa
    // cualquier cliente; no es credencial del usuario).
    private const val KEY = "AIzaSyAO_FJ2SlqU8Q4STEHLGCilw_Y9_11qcW8"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private fun contextJson(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB")
            put("clientVersion", "2.20251217.01.00")
            put("hl", "es"); put("gl", "MX")
            put("platform", "DESKTOP")
            put("browserName", "Chrome"); put("browserVersion", "131.0.0.0")
            put("osName", "Windows"); put("osVersion", "10.0")
        })
    }

    private fun post(
        context: Context,
        path: String,
        body: JSONObject,
        auth: Boolean,
    ): JSONObject {
        val payload = JSONObject().apply {
            put("context", contextJson())
            body.keys().forEach { put(it, body.get(it)) }
        }
        val url = URL(
            "https://www.youtube.com/youtubei/v1/$path?key=$KEY&prettyPrint=false"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000; readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", UA)
            setRequestProperty("Origin", "https://www.youtube.com")
            setRequestProperty("Referer", "https://www.youtube.com/")
            setRequestProperty("X-YouTube-Client-Name", "1")
            setRequestProperty("X-YouTube-Client-Version", "2.20251217.01.00")
        }
        if (auth) YouTubeSession.applyAuth(context, conn)
        try {
            conn.outputStream.use {
                it.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            if (code !in 200..299) {
                AppLog.log(context, "innertube $path HTTP $code")
                error("YouTube respondió HTTP $code")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    /** Feed Inicio. Con cuenta = feed oficial; sin cuenta puede venir
     * vacío (IP/datacenter o sin personalizar): la UI cae a búsqueda
     * real, nunca a un feed inventado. */
    fun home(context: Context, connected: Boolean, continuation: String?): YtPage {
        val body = JSONObject().apply {
            if (continuation != null) put("continuation", continuation)
            else put("browseId", "FEwhat_to_watch")
        }
        return parsePage(post(context, "browse", body, connected))
    }

    fun subscriptions(context: Context, continuation: String?): YtPage {
        val body = JSONObject().apply {
            if (continuation != null) put("continuation", continuation)
            else put("browseId", "FEsubscriptions")
        }
        return parsePage(post(context, "browse", body, true))
    }

    fun library(context: Context): YtPage = parsePage(
        post(context, "browse", JSONObject().put("browseId", "FElibrary"), true)
    )

    fun history(context: Context): YtPage = parsePage(
        post(context, "browse", JSONObject().put("browseId", "FEhistory"), true)
    )

    fun channel(context: Context, channelId: String, connected: Boolean): YtChannelPage =
        parseChannelPage(
            post(context, "browse", JSONObject().put("browseId", channelId), connected)
        )

    fun search(
        context: Context,
        query: String,
        params: String?,
        continuation: String?,
        connected: Boolean,
    ): YtPage {
        val body = JSONObject().apply {
            if (continuation != null) put("continuation", continuation)
            else {
                put("query", query)
                if (params != null) put("params", params)
            }
        }
        return parsePage(post(context, "search", body, connected))
    }

    fun suggestions(query: String): List<String> {
        if (query.trim().isEmpty()) return emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        val url = URL(
            "https://suggestqueries.google.com/complete/search" +
                "?client=youtube&ds=yt&hl=es&q=$q"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000; readTimeout = 8000
            setRequestProperty("User-Agent", UA)
        }
        return try {
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            parseSuggestions(raw)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn.disconnect()
        }
    }

    fun watch(context: Context, videoId: String, connected: Boolean): YtWatchInfo {
        val body = JSONObject().apply {
            put("videoId", videoId)
            put("contentCheckOk", true); put("racyCheckOk", true)
        }
        return parseWatch(post(context, "next", body, connected))
    }

    fun comments(
        context: Context,
        continuation: String,
        connected: Boolean,
    ): List<YtComment> = parseComments(
        post(context, "next", JSONObject().put("continuation", continuation), connected)
    )

    /** Secuencia reel oficial de Shorts a partir de un Short. */
    fun shortsSequence(context: Context, videoId: String): List<YtVideo> {
        val body = JSONObject().apply {
            put("playerRequest", JSONObject().put("videoId", videoId))
            put("disablePlayerResponse", true)
        }
        val page = parsePage(post(context, "reel/reel_item_watch", body, false))
        return (page.shorts + page.videos.filter { it.isShort })
            .distinctBy { it.id }
    }

    // Acciones con cuenta. Sin sesión YouTube responde error y la UI
    // pide iniciar sesión: nada se finge.
    fun like(context: Context, videoId: String) {
        post(context, "like/like",
            JSONObject().put("target", JSONObject().put("videoId", videoId)), true)
    }

    fun dislike(context: Context, videoId: String) {
        post(context, "like/dislike",
            JSONObject().put("target", JSONObject().put("videoId", videoId)), true)
    }

    fun removeLike(context: Context, videoId: String) {
        post(context, "like/removelike",
            JSONObject().put("target", JSONObject().put("videoId", videoId)), true)
    }

    fun subscribe(context: Context, channelId: String) {
        post(context, "subscription/subscribe",
            JSONObject().put("channelIds", JSONArray().put(channelId)), true)
    }

    fun unsubscribe(context: Context, channelId: String) {
        post(context, "subscription/unsubscribe",
            JSONObject().put("channelIds", JSONArray().put(channelId)), true)
    }
}

// ---------------------------------------------------------------------
// Parser (puro, probado con fixtures reales)
// ---------------------------------------------------------------------

internal fun findAll(root: Any?, key: String, depth: Int = 0): List<Any?> {
    if (depth > 22) return emptyList()
    val out = mutableListOf<Any?>()
    when (root) {
        is JSONObject -> {
            if (root.has(key)) out.add(root.get(key))
            root.keys().forEach { out.addAll(findAll(root.get(it), key, depth + 1)) }
        }
        is JSONArray -> for (i in 0 until root.length()) {
            out.addAll(findAll(root.get(i), key, depth + 1))
        }
    }
    return out
}

internal fun textOf(node: Any?): String = when (node) {
    null -> ""
    is String -> node
    is JSONObject -> {
        node.optString("simpleText").takeIf { it.isNotEmpty() }
            ?: node.optString("content").takeIf { it.isNotEmpty() }
            ?: node.optJSONArray("runs")?.let { runs ->
                buildString {
                    for (i in 0 until runs.length()) {
                        append(runs.optJSONObject(i)?.optString("text").orEmpty())
                    }
                }
            } ?: ""
    }
    else -> ""
}

internal fun bestThumbnail(node: Any?): String? {
    val list = when (node) {
        is JSONObject -> node.optJSONArray("thumbnails")
        is JSONArray -> node
        else -> null
    } ?: return null
    var best: String? = null
    var bestWidth = -1
    for (i in 0 until list.length()) {
        val item = list.optJSONObject(i) ?: continue
        val width = item.optInt("width", 0)
        val url = item.optString("url").takeIf { it.isNotBlank() } ?: continue
        if (width > bestWidth) { bestWidth = width; best = url }
    }
    return best?.let { if (it.startsWith("//")) "https:$it" else it }
}

internal fun browseIdOf(runsNode: Any?): String? {
    val runs = (runsNode as? JSONObject)?.optJSONArray("runs") ?: return null
    for (i in 0 until runs.length()) {
        val id = runs.optJSONObject(i)
            ?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")?.takeIf { it.isNotEmpty() }
        if (id != null) return id
    }
    return null
}

internal fun shortViews(raw: String): String? {
    if (raw.isBlank()) return null
    // Ya viene corto del servidor («92 mil visualizaciones»,
    // «6,2 M de visualizaciones»): solo se cambia la palabra.
    if (raw.contains("mil") || raw.contains(" M") || raw.contains(" K")) {
        return raw.replace("visualizaciones", "vistas").trim()
    }
    val digits = raw.replace(Regex("[^0-9]"), "")
    if (digits.isEmpty()) {
        return raw.replace("visualizaciones", "vistas").trim()
    }
    val value = digits.toLongOrNull() ?: return raw
    // Como el oficial: millones con un decimal coma (6,2 M) y
    // miles sin decimal (92 mil), truncando, no redondeando.
    fun fmt(v: Double): String {
        val truncated = if (v >= 100) Math.floor(v) else Math.floor(v * 10) / 10
        return (if (v >= 100) "%.0f".format(truncated) else "%.1f".format(truncated))
            .replace(".", ",").removeSuffix(",0")
    }
    return when {
        value >= 1_000_000_000 -> "${fmt(value / 1e9)} mil M de vistas"
        value >= 1_000_000 -> "${fmt(value / 1e6)} M de vistas"
        value >= 1_000 -> "${value / 1_000} mil vistas"
        value == 1L -> "1 vista"
        else -> "$value vistas"
    }
}

internal fun videoFromRenderer(r: JSONObject): YtVideo? {
    val id = r.optString("videoId").takeIf { it.isNotEmpty() } ?: return null
    val title = textOf(r.opt("title")).takeIf { it.isNotEmpty() } ?: return null
    val channelName = textOf(r.opt("ownerText"))
        .ifEmpty { textOf(r.opt("shortBylineText")) }
        .ifEmpty { textOf(r.opt("longBylineText")) }
    var avatar = r.optJSONObject("channelThumbnailSupportedRenderers")
        ?.optJSONObject("channelThumbnailWithLinkRenderer")
        ?.let { bestThumbnail(it.opt("thumbnail")) }
    if (avatar == null) {
        val av = r.optJSONObject("avatar")
        avatar = bestThumbnail(av?.optJSONArray("thumbnails") ?: av)
    }
    var isLive = r.optJSONArray("badges")?.toString()?.contains("LIVE") == true
    var duration = textOf(r.opt("lengthText"))
    val overlays = r.optJSONArray("thumbnailOverlays")
    if (overlays != null) {
        for (i in 0 until overlays.length()) {
            val status = overlays.optJSONObject(i)
                ?.optJSONObject("thumbnailOverlayTimeStatusRenderer") ?: continue
            if (duration.isEmpty()) duration = textOf(status.opt("text"))
            if (status.optString("style") == "LIVE") isLive = true
        }
    }
    return YtVideo(
        id = id,
        title = title,
        channelName = channelName,
        channelId = browseIdOf(r.opt("ownerText"))
            ?: browseIdOf(r.opt("shortBylineText"))
            ?: browseIdOf(r.opt("longBylineText")),
        channelAvatar = avatar,
        thumbnail = bestThumbnail(r.opt("thumbnail")),
        durationText = duration.takeIf { it.isNotEmpty() },
        viewCountText = shortViews(
            textOf(r.opt("shortViewCountText"))
                .ifEmpty { textOf(r.opt("viewCountText")) }
        ),
        publishedText = textOf(r.opt("publishedTimeText"))
            .takeIf { it.isNotEmpty() },
        isLive = isLive,
    )
}

internal fun shortFromLockup(lockup: JSONObject): YtVideo? {
    var id: String? = null
    var thumbnail: String? = null
    val reel = lockup.optJSONObject("onTap")
        ?.optJSONObject("innertubeCommand")
        ?.optJSONObject("reelWatchEndpoint")
    if (reel != null) {
        id = reel.optString("videoId").takeIf { it.isNotEmpty() }
        thumbnail = bestThumbnail(reel.opt("thumbnail"))
    }
    val overlay = lockup.optJSONObject("overlayMetadata")
    val title = textOf(overlay?.opt("primaryText"))
    val views = textOf(overlay?.opt("secondaryText"))
    if (id == null) {
        val entity = lockup.optString("entityId")
        if (entity.contains('-')) id = entity.substringAfterLast('-')
    }
    if (id.isNullOrEmpty() || title.isEmpty()) return null
    if (thumbnail == null) {
        thumbnail = lockup.optJSONObject("thumbnailViewModel")
            ?.optJSONObject("image")
            ?.let { bestThumbnail(it.optJSONArray("sources")) }
    }
    return YtVideo(
        id = id, title = title,
        thumbnail = thumbnail ?: "https://i.ytimg.com/vi/$id/frame0.jpg",
        viewCountText = views.takeIf { it.isNotEmpty() },
        isShort = true,
    )
}

internal fun videoFromLockup(lockup: JSONObject): YtVideo? {
    var id = lockup.optString("contentId").takeIf { it.isNotEmpty() }
    val meta = lockup.optJSONObject("metadata")
        ?.optJSONObject("lockupMetadataViewModel") ?: return null
    val title = textOf(meta.opt("title")).takeIf { it.isNotEmpty() } ?: return null
    var thumbnail: String? = null
    var duration: String? = null
    val thumbVm = lockup.optJSONObject("contentImage")
        ?.optJSONObject("thumbnailViewModel")
    if (thumbVm != null) {
        thumbnail = thumbVm.optJSONObject("image")
            ?.let { bestThumbnail(it.optJSONArray("sources")) }
        val overlays = thumbVm.optJSONArray("overlays")
        if (overlays != null) for (i in 0 until overlays.length()) {
            val badges = overlays.optJSONObject(i)
                ?.optJSONObject("thumbnailBottomOverlayViewModel")
                ?.optJSONArray("badges") ?: continue
            for (j in 0 until badges.length()) {
                val t = badges.optJSONObject(j)
                    ?.optJSONObject("thumbnailBadgeViewModel")
                    ?.optString("text")?.takeIf { it.isNotEmpty() }
                if (t != null) duration = t
            }
        }
    }
    if (id == null && thumbnail != null) {
        id = Regex("/vi/([A-Za-z0-9_-]{11})/").find(thumbnail)?.groupValues?.get(1)
    }
    if (id.isNullOrEmpty()) return null
    var channelName = ""
    var views: String? = null
    var published: String? = null
    val rows = meta.optJSONObject("metadata")
        ?.optJSONObject("contentMetadataViewModel")
        ?.optJSONArray("metadataRows")
    if (rows != null) {
        val parts = mutableListOf<String>()
        for (i in 0 until rows.length()) {
            val rowParts = rows.optJSONObject(i)?.optJSONArray("metadataParts")
                ?: continue
            for (j in 0 until rowParts.length()) {
                val t = textOf(rowParts.optJSONObject(j)?.opt("text"))
                if (t.isNotEmpty()) parts += t
            }
        }
        if (parts.isNotEmpty()) channelName = parts.first()
        for (part in parts.drop(1)) {
            if (part.contains("vista") || part.contains("visualizacion")) views = part
            else if (part.startsWith("hace")) published = part
        }
    }
    val avatar = meta.optJSONObject("image")
        ?.optJSONObject("decoratedAvatarViewModel")
        ?.optJSONObject("avatar")
        ?.optJSONObject("avatarViewModel")
        ?.optJSONObject("image")
        ?.let { bestThumbnail(it.optJSONArray("sources")) }
    return YtVideo(
        id = id, title = title, channelName = channelName,
        channelAvatar = avatar, thumbnail = thumbnail,
        durationText = duration, viewCountText = views,
        publishedText = published,
    )
}

internal fun parsePage(root: JSONObject): YtPage {
    val videos = mutableListOf<YtVideo>()
    val seen = mutableSetOf<String>()
    for (key in listOf("videoRenderer", "gridVideoRenderer", "compactVideoRenderer")) {
        for (node in findAll(root, key)) {
            val v = (node as? JSONObject)?.let(::videoFromRenderer) ?: continue
            if (seen.add(v.id)) videos += v
        }
    }
    if (videos.isEmpty()) {
        for (node in findAll(root, "lockupViewModel")) {
            val v = (node as? JSONObject)?.let(::videoFromLockup) ?: continue
            if (seen.add(v.id)) videos += v
        }
    }
    val shorts = mutableListOf<YtVideo>()
    val seenShorts = mutableSetOf<String>()
    for (node in findAll(root, "shortsLockupViewModel")) {
        val s = (node as? JSONObject)?.let(::shortFromLockup) ?: continue
        if (seenShorts.add(s.id)) shorts += s
    }
    for (node in findAll(root, "reelItemRenderer")) {
        val r = node as? JSONObject ?: continue
        val id = r.optString("videoId").takeIf { it.isNotEmpty() } ?: continue
        val title = textOf(r.opt("headline")).takeIf { it.isNotEmpty() } ?: continue
        if (seenShorts.add(id)) {
            shorts += YtVideo(
                id = id, title = title,
                thumbnail = bestThumbnail(r.opt("thumbnail")),
                viewCountText = textOf(r.opt("viewCountText"))
                    .takeIf { it.isNotEmpty() },
                isShort = true,
            )
        }
    }
    val channels = mutableListOf<YtChannel>()
    val seenChannels = mutableSetOf<String>()
    for (key in listOf("channelRenderer", "gridChannelRenderer")) {
        for (node in findAll(root, key)) {
            val r = node as? JSONObject ?: continue
            val id = r.optString("channelId").takeIf { it.isNotEmpty() } ?: continue
            val name = textOf(r.opt("title")).takeIf { it.isNotEmpty() } ?: continue
            if (seenChannels.add(id)) {
                channels += YtChannel(
                    id = id, name = name,
                    avatar = bestThumbnail(r.opt("thumbnail")),
                    subscriberCountText = textOf(r.opt("subscriberCountText"))
                        .takeIf { it.isNotEmpty() },
                )
            }
        }
    }
    val chips = mutableListOf<String>()
    for (node in findAll(root, "chipCloudChipRenderer")) {
        val t = textOf((node as? JSONObject)?.opt("text"))
        if (t.isNotEmpty() && t !in chips) chips += t
    }
    var continuation: String? = null
    for (node in findAll(root, "continuationCommand")) {
        val token = (node as? JSONObject)?.optString("token")
            ?.takeIf { it.isNotEmpty() }
        if (token != null) { continuation = token; break }
    }
    return YtPage(videos, shorts, channels, chips, continuation)
}

internal fun parseWatch(root: JSONObject): YtWatchInfo {
    var title: String? = null
    var views: String? = null
    var published: String? = null
    var likes: String? = null
    for (node in findAll(root, "videoPrimaryInfoRenderer")) {
        val p = node as? JSONObject ?: continue
        title = textOf(p.opt("title")).takeIf { it.isNotEmpty() }
        val renderer = p.optJSONObject("viewCount")
            ?.optJSONObject("videoViewCountRenderer")
        if (renderer != null) views = shortViews(textOf(renderer.opt("viewCount")))
        published = textOf(p.opt("dateText")).takeIf { it.isNotEmpty() }
    }
    for (node in findAll(root, "segmentedLikeDislikeButtonViewModel")) {
        val buttonVm = (node as? JSONObject)
            ?.optJSONObject("likeButtonViewModel")
            ?.optJSONObject("likeButtonViewModel")
            ?.optJSONObject("toggleButtonViewModel")
            ?.optJSONObject("toggleButtonViewModel")
            ?.optJSONObject("defaultButtonViewModel")
            ?.optJSONObject("buttonViewModel")
        buttonVm?.optString("title")?.takeIf { it.isNotEmpty() }?.let { likes = it }
    }
    var channelName: String? = null
    var channelId: String? = null
    var channelAvatar: String? = null
    var subscribers: String? = null
    var description: String? = null
    for (node in findAll(root, "videoSecondaryInfoRenderer")) {
        val s = node as? JSONObject ?: continue
        val renderer = s.optJSONObject("owner")
            ?.optJSONObject("videoOwnerRenderer")
        if (renderer != null) {
            channelName = textOf(renderer.opt("title")).takeIf { it.isNotEmpty() }
            channelId = browseIdOf(renderer.opt("title"))
            channelAvatar = bestThumbnail(renderer.opt("thumbnail"))
            subscribers = textOf(renderer.opt("subscriberCountText"))
                .takeIf { it.isNotEmpty() }
        }
        if (description == null) {
            description = textOf(s.opt("description")).takeIf { it.isNotEmpty() }
        }
    }
    var subscribed = false
    for (node in findAll(root, "subscribeButtonRenderer")) {
        val b = node as? JSONObject ?: continue
        subscribed = b.optBoolean("subscribed", false)
        if (channelId == null) {
            channelId = b.optString("channelId").takeIf { it.isNotEmpty() }
        }
    }
    for (node in findAll(root, "attributedDescriptionBodyText")) {
        val content = (node as? JSONObject)?.optString("content")
            ?.takeIf { it.isNotEmpty() }
        if (content != null) description = content
    }
    val related = mutableListOf<YtVideo>()
    val seen = mutableSetOf<String>()
    for (node in findAll(root, "lockupViewModel")) {
        val v = (node as? JSONObject)?.let(::videoFromLockup) ?: continue
        if (seen.add(v.id)) related += v
    }
    if (related.isEmpty()) {
        for (node in findAll(root, "compactVideoRenderer")) {
            val v = (node as? JSONObject)?.let(::videoFromRenderer) ?: continue
            if (seen.add(v.id)) related += v
        }
    }
    var commentsContinuation: String? = null
    for (node in findAll(root, "itemSectionRenderer")) {
        val section = node as? JSONObject ?: continue
        if (section.optString("targetId") == "comments-section" ||
            section.optString("sectionIdentifier") == "comment-item-section"
        ) {
            for (cmd in findAll(section, "continuationCommand")) {
                val token = (cmd as? JSONObject)?.optString("token")
                    ?.takeIf { it.isNotEmpty() }
                if (token != null) { commentsContinuation = token; break }
            }
        }
    }
    var commentsCount: String? = null
    for (node in findAll(root, "commentsHeaderRenderer")) {
        val count = textOf((node as? JSONObject)?.opt("countText"))
        if (count.isNotEmpty()) commentsCount = count
    }
    return YtWatchInfo(
        title = title, viewCountText = views, publishedText = published,
        likeCountText = likes, channelName = channelName,
        channelId = channelId, channelAvatar = channelAvatar,
        subscriberCountText = subscribers, subscribed = subscribed,
        description = description, related = related,
        commentsContinuation = commentsContinuation,
        commentsCountText = commentsCount,
    )
}

internal fun parseComments(root: JSONObject): List<YtComment> {
    val comments = mutableListOf<YtComment>()
    for (node in findAll(root, "commentThreadRenderer")) {
        val renderer = (node as? JSONObject)
            ?.optJSONObject("comment")
            ?.optJSONObject("commentRenderer") ?: continue
        val text = textOf(renderer.opt("contentText"))
        if (text.isEmpty()) continue
        comments += YtComment(
            author = textOf(renderer.opt("authorText")),
            text = text,
            avatar = bestThumbnail(renderer.opt("authorThumbnail")),
            publishedText = textOf(renderer.opt("publishedTimeText"))
                .takeIf { it.isNotEmpty() },
            likeCountText = textOf(renderer.opt("voteCount"))
                .takeIf { it.isNotEmpty() },
        )
    }
    if (comments.isNotEmpty()) return comments
    for (node in findAll(root, "commentEntityPayload")) {
        val entity = node as? JSONObject ?: continue
        val properties = entity.optJSONObject("properties") ?: continue
        val content = properties.optJSONObject("content")
            ?.optString("content").orEmpty()
        if (content.isEmpty()) continue
        val author = entity.optJSONObject("author")
        comments += YtComment(
            author = author?.optString("displayName").orEmpty(),
            text = content,
            avatar = author?.optString("avatarThumbnailUrl")
                ?.takeIf { it.isNotEmpty() },
            publishedText = properties.optString("publishedTime")
                .takeIf { it.isNotEmpty() },
            likeCountText = entity.optJSONObject("toolbar")
                ?.optString("likeCountNotliked")?.takeIf { it.isNotEmpty() },
        )
    }
    return comments
}

internal fun parseChannelPage(root: JSONObject): YtChannelPage {
    var name: String? = null
    var handle: String? = null
    var avatar: String? = null
    var banner: String? = null
    var subscribers: String? = null
    var subscribed = false
    for (node in findAll(root, "c4TabbedHeaderRenderer")) {
        val h = node as? JSONObject ?: continue
        name = textOf(h.opt("title")).takeIf { it.isNotEmpty() }
        avatar = bestThumbnail(h.opt("avatar"))
        banner = bestThumbnail(h.opt("banner"))
        subscribers = textOf(h.opt("subscriberCountText"))
            .takeIf { it.isNotEmpty() }
        handle = textOf(h.opt("channelHandleText")).takeIf { it.isNotEmpty() }
        val renderer = h.optJSONObject("subscribeButton")
            ?.optJSONObject("subscribeButtonRenderer")
        if (renderer != null) subscribed = renderer.optBoolean("subscribed", false)
    }
    if (name == null) {
        for (node in findAll(root, "pageHeaderViewModel")) {
            val h = node as? JSONObject ?: continue
            name = textOf(h.opt("title")).takeIf { it.isNotEmpty() }
            avatar = h.optJSONObject("image")
                ?.optJSONObject("decoratedAvatarViewModel")
                ?.optJSONObject("avatar")
                ?.optJSONObject("avatarViewModel")
                ?.optJSONObject("image")
                ?.let { bestThumbnail(it.optJSONArray("sources")) }
            val rows = h.optJSONObject("metadata")
                ?.optJSONObject("contentMetadataViewModel")
                ?.optJSONArray("metadataRows")
            if (rows != null) {
                for (i in 0 until rows.length()) {
                    val rowParts = rows.optJSONObject(i)
                        ?.optJSONArray("metadataParts") ?: continue
                    for (j in 0 until rowParts.length()) {
                        val part = textOf(rowParts.optJSONObject(j)?.opt("text"))
                        if (part.startsWith("@")) handle = part
                        if (part.contains("suscriptor")) subscribers = part
                    }
                }
            }
        }
    }
    return YtChannelPage(
        page = parsePage(root), name = name, handle = handle,
        avatar = avatar, banner = banner,
        subscriberCountText = subscribers, subscribed = subscribed,
    )
}

/** suggestqueries: window.google.ac.h(["q",[["sug",0],…]]) */
internal fun parseSuggestions(raw: String): List<String> {
    val start = raw.indexOf('(')
    val end = raw.lastIndexOf(')')
    if (start < 0 || end <= start) return emptyList()
    return runCatching {
        val decoded = JSONArray(raw.substring(start + 1, end))
        val items = decoded.optJSONArray(1) ?: return emptyList()
        buildList {
            for (i in 0 until items.length()) {
                val item = items.optJSONArray(i) ?: continue
                item.optString(0).takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
    }.getOrDefault(emptyList())
}
