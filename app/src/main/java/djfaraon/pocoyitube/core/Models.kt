package djfaraon.pocoyitube.core

/** Modelos de YouTube general (mismos campos que la 0.1.0). */
data class YtVideo(
    val id: String,
    val title: String,
    val channelName: String = "",
    val channelId: String? = null,
    val channelAvatar: String? = null,
    val thumbnail: String? = null,
    val durationText: String? = null,
    val viewCountText: String? = null,
    val publishedText: String? = null,
    val isLive: Boolean = false,
    val isShort: Boolean = false,
) {
    val thumbUrl: String
        get() = thumbnail ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
}

data class YtChannel(
    val id: String,
    val name: String,
    val avatar: String? = null,
    val subscriberCountText: String? = null,
)

data class YtPage(
    val videos: List<YtVideo> = emptyList(),
    val shorts: List<YtVideo> = emptyList(),
    val channels: List<YtChannel> = emptyList(),
    val chips: List<String> = emptyList(),
    val continuation: String? = null,
)

data class YtWatchInfo(
    val title: String? = null,
    val viewCountText: String? = null,
    val publishedText: String? = null,
    val likeCountText: String? = null,
    val channelName: String? = null,
    val channelId: String? = null,
    val channelAvatar: String? = null,
    val subscriberCountText: String? = null,
    val subscribed: Boolean = false,
    val description: String? = null,
    val related: List<YtVideo> = emptyList(),
    val commentsContinuation: String? = null,
    val commentsCountText: String? = null,
)

data class YtComment(
    val author: String,
    val text: String,
    val avatar: String? = null,
    val publishedText: String? = null,
    val likeCountText: String? = null,
)

data class YtChannelPage(
    val page: YtPage,
    val name: String? = null,
    val handle: String? = null,
    val avatar: String? = null,
    val banner: String? = null,
    val subscriberCountText: String? = null,
    val subscribed: Boolean = false,
)
