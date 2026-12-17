/// Modelos de YouTube general (video). Los textos de vistas/tiempo
/// vienen tal cual de YouTube (es-MX), como en la app oficial.
class YtVideo {
  const YtVideo({
    required this.id,
    required this.title,
    this.channelName = '',
    this.channelId,
    this.channelAvatar,
    this.thumbnail,
    this.durationText,
    this.viewCountText,
    this.publishedText,
    this.isLive = false,
    this.isShort = false,
  });

  final String id;
  final String title;
  final String channelName;
  final String? channelId;
  final String? channelAvatar;
  final String? thumbnail;
  final String? durationText;
  final String? viewCountText;
  final String? publishedText;
  final bool isLive;
  final bool isShort;

  String get watchUrl => 'https://www.youtube.com/watch?v=$id';

  /// Miniatura en buena calidad: la de 720p de YouTube, no la
  /// chiquita. Si el parser no trajo URL, se construye la estándar.
  String get thumbnailUrl =>
      thumbnail ?? 'https://i.ytimg.com/vi/$id/hq720.jpg';

  String get metadataLine {
    final parts = <String>[
      if (channelName.isNotEmpty) channelName,
      if (viewCountText != null && viewCountText!.isNotEmpty) viewCountText!,
      if (publishedText != null && publishedText!.isNotEmpty) publishedText!,
    ];
    return parts.join(' • ');
  }
}

class YtChannel {
  const YtChannel({required this.id, required this.name, this.avatar});
  final String id;
  final String name;
  final String? avatar;
}

/// Una página de feed/búsqueda: videos, estante de Shorts y token
/// de continuación para seguir cargando al hacer scroll.
class YtPage {
  const YtPage({
    this.videos = const [],
    this.shorts = const [],
    this.channels = const [],
    this.chips = const [],
    this.continuation,
  });

  final List<YtVideo> videos;
  final List<YtVideo> shorts;
  final List<YtChannel> channels;
  final List<String> chips;
  final String? continuation;

  bool get isEmpty => videos.isEmpty && shorts.isEmpty;
}

class YtComment {
  const YtComment({
    required this.author,
    required this.text,
    this.avatar,
    this.publishedText,
    this.likeCountText,
  });
  final String author;
  final String text;
  final String? avatar;
  final String? publishedText;
  final String? likeCountText;
}

/// Datos de la página de video (endpoint next).
class YtWatchInfo {
  const YtWatchInfo({
    this.title,
    this.viewCountText,
    this.publishedText,
    this.likeCountText,
    this.channelName,
    this.channelId,
    this.channelAvatar,
    this.subscriberCountText,
    this.subscribed = false,
    this.description,
    this.related = const [],
    this.commentsContinuation,
    this.commentsCountText,
  });

  final String? title;
  final String? viewCountText;
  final String? publishedText;
  final String? likeCountText;
  final String? channelName;
  final String? channelId;
  final String? channelAvatar;
  final String? subscriberCountText;
  final bool subscribed;
  final String? description;
  final List<YtVideo> related;
  final String? commentsContinuation;
  final String? commentsCountText;
}

class YtAccount {
  const YtAccount({
    this.connected = false,
    this.name,
    this.photoUrl,
    this.handle,
    this.error,
  });

  final bool connected;
  final String? name;
  final String? photoUrl;
  final String? handle;
  final String? error;

  factory YtAccount.fromMap(Map<dynamic, dynamic>? map) {
    if (map == null) return const YtAccount();
    return YtAccount(
      connected: map['connected'] == true,
      name: map['name'] as String?,
      photoUrl: map['photoUrl'] as String?,
      handle: map['handle'] as String?,
      error: map['error'] as String?,
    );
  }
}

class PlayerState {
  const PlayerState({
    this.videoId,
    this.title,
    this.author,
    this.thumbnail,
    this.height,
    this.heights = const [],
    this.playing = false,
    this.playWhenReady = false,
    this.buffering = false,
    this.ended = false,
    this.positionMs = 0,
    this.durationMs = 0,
    this.bufferedMs = 0,
    this.speed = 1,
    this.videoWidth = 0,
    this.videoHeight = 0,
    this.error,
  });

  final String? videoId;
  final String? title;
  final String? author;
  final String? thumbnail;
  final int? height;
  final List<int> heights;
  final bool playing;
  final bool playWhenReady;
  final bool buffering;
  final bool ended;
  final int positionMs;
  final int durationMs;
  final int bufferedMs;
  final double speed;
  final int videoWidth;
  final int videoHeight;
  final String? error;

  double get aspectRatio =>
      videoWidth > 0 && videoHeight > 0 ? videoWidth / videoHeight : 16 / 9;

  factory PlayerState.fromMap(Map<dynamic, dynamic> map) {
    return PlayerState(
      videoId: map['videoId'] as String?,
      title: map['title'] as String?,
      author: map['author'] as String?,
      thumbnail: map['thumbnail'] as String?,
      height: (map['height'] as num?)?.toInt(),
      heights: [
        for (final h in (map['heights'] as List? ?? const []))
          if (h is num) h.toInt(),
      ],
      playing: map['playing'] == true,
      playWhenReady: map['playWhenReady'] == true,
      buffering: map['buffering'] == true,
      ended: map['ended'] == true,
      positionMs: (map['positionMs'] as num?)?.toInt() ?? 0,
      durationMs: (map['durationMs'] as num?)?.toInt() ?? 0,
      bufferedMs: (map['bufferedMs'] as num?)?.toInt() ?? 0,
      speed: (map['speed'] as num?)?.toDouble() ?? 1,
      videoWidth: (map['videoWidth'] as num?)?.toInt() ?? 0,
      videoHeight: (map['videoHeight'] as num?)?.toInt() ?? 0,
      error: map['error'] as String?,
    );
  }
}

class DownloadedVideo {
  const DownloadedVideo({
    required this.videoId,
    required this.title,
    this.author = '',
    this.thumbnail,
    this.uri,
    this.sizeBytes = 0,
    this.height = 0,
  });

  final String videoId;
  final String title;
  final String author;
  final String? thumbnail;
  final String? uri;
  final int sizeBytes;
  final int height;

  factory DownloadedVideo.fromMap(Map<dynamic, dynamic> map) {
    return DownloadedVideo(
      videoId: map['videoId'] as String? ?? '',
      title: map['title'] as String? ?? '',
      author: map['author'] as String? ?? '',
      thumbnail: map['thumbnail'] as String?,
      uri: map['uri'] as String?,
      sizeBytes: (map['sizeBytes'] as num?)?.toInt() ?? 0,
      height: (map['height'] as num?)?.toInt() ?? 0,
    );
  }
}
