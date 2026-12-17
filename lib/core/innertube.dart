import 'dart:convert';

import 'host.dart';
import 'models.dart';

/// Cliente InnerTube de YouTube GENERAL (www.youtube.com, cliente
/// WEB). Verificado en vivo el 2026-12-17: search y next responden
/// anónimos; el feed FEwhat_to_watch anónimo vino vacío desde la IP
/// de datacenter de la VM (con la cuenta conectada, en el teléfono,
/// es el feed personalizado oficial). InnerTubeX solo parsea
/// páginas de YouTube Music, por eso este parser es propio; los
/// streams sí salen de InnerTubeX en el host nativo.
class InnerTube {
  InnerTube(this._host);
  final Host _host;

  static const Map<String, dynamic> _context = {
    'client': {
      'clientName': 'WEB',
      'clientVersion': '2.20251217.01.00',
      'hl': 'es',
      'gl': 'MX',
      'platform': 'DESKTOP',
      'browserName': 'Chrome',
      'browserVersion': '131.0.0.0',
      'osName': 'Windows',
      'osVersion': '10.0',
    },
  };

  Future<Map<String, dynamic>> _post(
    String path,
    Map<String, dynamic> body, {
    bool auth = false,
  }) async {
    final raw = await _host.innertubePost(
      path,
      jsonEncode({'context': _context, ...body}),
      auth: auth,
    );
    final decoded = jsonDecode(raw);
    return decoded is Map<String, dynamic> ? decoded : <String, dynamic>{};
  }

  /// Feed de Inicio (FEwhat_to_watch). Con cuenta = tu feed oficial.
  Future<YtPage> home({bool auth = false, String? continuation}) async {
    final root = await _post('browse', {
      if (continuation != null)
        'continuation': continuation
      else
        'browseId': 'FEwhat_to_watch',
    }, auth: auth);
    return parsePage(root);
  }

  Future<YtPage> subscriptions({String? continuation}) async {
    final root = await _post('browse', {
      if (continuation != null)
        'continuation': continuation
      else
        'browseId': 'FEsubscriptions',
    }, auth: true);
    return parsePage(root);
  }

  /// Página Tú/Biblioteca e historial (con cuenta).
  Future<YtPage> library() async {
    final root = await _post('browse', {'browseId': 'FElibrary'}, auth: true);
    return parsePage(root);
  }

  Future<YtPage> history() async {
    final root = await _post('browse', {'browseId': 'FEhistory'}, auth: true);
    return parsePage(root);
  }

  Future<YtPage> browse(String browseId, {bool auth = false}) async {
    final root = await _post('browse', {'browseId': browseId}, auth: auth);
    return parsePage(root);
  }

  /// Búsqueda general. [params] son los filtros oficiales
  /// (Shorts/Videos/En vivo…) cuando se conocen.
  Future<YtPage> search(
    String query, {
    String? params,
    String? continuation,
    bool auth = false,
  }) async {
    final root = await _post('search', {
      if (continuation != null)
        'continuation': continuation
      else
        'query': query,
      if (params != null && continuation == null) 'params': params,
    }, auth: auth);
    return parsePage(root);
  }

  Future<List<String>> suggestions(String query) async {
    if (query.trim().isEmpty) return const [];
    final raw = await _host.suggestions(query);
    return parseSuggestions(raw);
  }

  /// Página de video: título, canal, suscripción, relacionados y
  /// el token para cargar comentarios.
  Future<YtWatchInfo> watch(String videoId, {bool auth = false}) async {
    final root = await _post('next', {
      'videoId': videoId,
      'contentCheckOk': true,
      'racyCheckOk': true,
    }, auth: auth);
    return parseWatch(root);
  }

  Future<List<YtComment>> comments(
    String continuation, {
    bool auth = false,
  }) async {
    final root = await _post('next', {
      'continuation': continuation,
    }, auth: auth);
    return parseComments(root);
  }

  /// Shorts reales: el estante del feed/búsqueda y, para seguir
  /// deslizando, la secuencia reel oficial a partir de un Short.
  Future<List<YtVideo>> shortsSequence(String videoId) async {
    try {
      final root = await _post('reel/reel_item_watch', {
        'playerRequest': {'videoId': videoId},
        'disablePlayerResponse': true,
      });
      final page = parsePage(root);
      return [...page.shorts, ...page.videos.where((v) => v.isShort)];
    } catch (_) {
      return const [];
    }
  }

  // Acciones con cuenta (like/suscribirse). Sin cuenta, YouTube
  // responde error y la UI pide iniciar sesión: nada se finge.
  Future<void> like(String videoId) => _post('like/like', {
    'target': {'videoId': videoId},
  }, auth: true);

  Future<void> dislike(String videoId) => _post('like/dislike', {
    'target': {'videoId': videoId},
  }, auth: true);

  Future<void> removeLike(String videoId) => _post('like/removelike', {
    'target': {'videoId': videoId},
  }, auth: true);

  Future<void> subscribe(String channelId) => _post('subscription/subscribe', {
    'channelIds': [channelId],
  }, auth: true);

  Future<void> unsubscribe(String channelId) =>
      _post('subscription/unsubscribe', {
        'channelIds': [channelId],
      }, auth: true);
}

// ---------------------------------------------------------------------------
// Parser (puro, probado con respuestas reales capturadas en vivo)
// ---------------------------------------------------------------------------

void _walk(dynamic node, String key, List<dynamic> out, [int depth = 0]) {
  if (depth > 22) return;
  if (node is Map) {
    for (final entry in node.entries) {
      if (entry.key == key) out.add(entry.value);
      _walk(entry.value, key, out, depth + 1);
    }
  } else if (node is List) {
    for (final item in node) {
      _walk(item, key, out, depth + 1);
    }
  }
}

List<dynamic> _findAll(dynamic root, String key) {
  final out = <dynamic>[];
  _walk(root, key, out);
  return out;
}

String _text(dynamic node) {
  if (node == null) return '';
  if (node is String) return node;
  if (node is Map) {
    final simple = node['simpleText'];
    if (simple is String) return simple;
    final content = node['content'];
    if (content is String) return content;
    final runs = node['runs'];
    if (runs is List) {
      return runs
          .whereType<Map>()
          .map((run) => run['text'] as String? ?? '')
          .join();
    }
  }
  return '';
}

String? _bestThumbnail(dynamic thumbnailsNode) {
  final list = thumbnailsNode is Map
      ? thumbnailsNode['thumbnails']
      : thumbnailsNode;
  if (list is! List || list.isEmpty) return null;
  Map? best;
  var bestWidth = -1;
  for (final item in list.whereType<Map>()) {
    final width = (item['width'] as num?)?.toInt() ?? 0;
    if (width > bestWidth) {
      bestWidth = width;
      best = item;
    }
  }
  var url = best?['url'] as String?;
  if (url != null && url.startsWith('//')) url = 'https:$url';
  return url;
}

String? _browseIdOf(dynamic runsNode) {
  if (runsNode is Map) {
    final runs = runsNode['runs'];
    if (runs is List) {
      for (final run in runs.whereType<Map>()) {
        final endpoint = run['navigationEndpoint'];
        if (endpoint is Map) {
          final browse = endpoint['browseEndpoint'];
          if (browse is Map && browse['browseId'] is String) {
            return browse['browseId'] as String;
          }
        }
      }
    }
  }
  return null;
}

YtVideo? _videoFromRenderer(Map renderer) {
  final id = renderer['videoId'] as String?;
  if (id == null || id.isEmpty) return null;
  final title = _text(renderer['title']);
  if (title.isEmpty) return null;
  final channelName = _text(renderer['ownerText']).isNotEmpty
      ? _text(renderer['ownerText'])
      : _text(renderer['shortBylineText']).isNotEmpty
      ? _text(renderer['shortBylineText'])
      : _text(renderer['longBylineText']);
  String? avatar;
  final channelThumb = renderer['channelThumbnailSupportedRenderers'];
  if (channelThumb is Map) {
    final withLink = channelThumb['channelThumbnailWithLinkRenderer'];
    if (withLink is Map) avatar = _bestThumbnail(withLink['thumbnail']);
  }
  avatar ??= _bestThumbnail(
    (renderer['avatar'] as Map?)?['thumbnails'] ?? (renderer['avatar'] as Map?),
  );
  final badges = renderer['badges'];
  var isLive = false;
  if (badges is List) {
    isLive = badges.any((b) => b.toString().contains('LIVE'));
  }
  final overlays = renderer['thumbnailOverlays'];
  String? duration = _text(renderer['lengthText']);
  if (duration.isEmpty && overlays is List) {
    for (final overlay in overlays.whereType<Map>()) {
      final status = overlay['thumbnailOverlayTimeStatusRenderer'];
      if (status is Map) {
        duration = _text(status['text']);
        if (status['style'] == 'LIVE') isLive = true;
      }
    }
  }
  return YtVideo(
    id: id,
    title: title,
    channelName: channelName,
    channelId:
        _browseIdOf(renderer['ownerText']) ??
        _browseIdOf(renderer['shortBylineText']) ??
        _browseIdOf(renderer['longBylineText']),
    channelAvatar: avatar,
    thumbnail: _bestThumbnail(renderer['thumbnail']),
    durationText: (duration ?? '').isEmpty ? null : duration,
    viewCountText: _shortViews(
      _text(renderer['shortViewCountText']).isNotEmpty
          ? _text(renderer['shortViewCountText'])
          : _text(renderer['viewCountText']),
    ),
    publishedText: _text(renderer['publishedTimeText']).isEmpty
        ? null
        : _text(renderer['publishedTimeText']),
    isLive: isLive,
  );
}

/// "92.171.557 visualizaciones" → "92 M de vistas", como el oficial
/// en las tarjetas. Si ya viene corto, se deja tal cual.
String? _shortViews(String raw) {
  if (raw.isEmpty) return null;
  final digits = raw.replaceAll(RegExp(r'[^0-9]'), '');
  if (digits.length < 7) {
    return raw.replaceAll('visualizaciones', 'vistas').trim();
  }
  final value = int.tryParse(digits);
  if (value == null) return raw;
  if (value >= 1000000000) {
    final v = value / 1000000000;
    return '${v.toStringAsFixed(v >= 10 ? 0 : 1).replaceAll('.', ',')} mil M de vistas';
  }
  if (value >= 1000000) {
    final v = value / 1000000;
    return '${v.toStringAsFixed(v >= 100 ? 0 : 1).replaceAll(',0', '').replaceAll('.', ',')} M de vistas';
  }
  if (value >= 1000) {
    return '${(value / 1000).round()} mil vistas';
  }
  return '$value vistas';
}

YtVideo? _shortFromLockup(Map lockup) {
  String? id;
  String? title;
  String? views;
  String? thumbnail;
  final onTap = lockup['onTap'];
  if (onTap is Map) {
    final command = onTap['innertubeCommand'];
    if (command is Map) {
      final reel = command['reelWatchEndpoint'];
      if (reel is Map) {
        id = reel['videoId'] as String?;
        thumbnail = _bestThumbnail(reel['thumbnail']);
      }
    }
  }
  final overlay = lockup['overlayMetadata'];
  if (overlay is Map) {
    title = _text(overlay['primaryText']);
    views = _text(overlay['secondaryText']);
  }
  if (id == null || id.isEmpty) {
    final entity = lockup['entityId'] as String?;
    if (entity != null && entity.contains('-')) {
      id = entity.split('-').last;
    }
  }
  if (id == null || id.isEmpty || (title ?? '').isEmpty) return null;
  final thumbVm = lockup['thumbnailViewModel'];
  if (thumbnail == null && thumbVm is Map) {
    final image = thumbVm['image'];
    if (image is Map) thumbnail = _bestThumbnail(image['sources']);
  }
  return YtVideo(
    id: id,
    title: title!,
    thumbnail: thumbnail ?? 'https://i.ytimg.com/vi/$id/frame0.jpg',
    viewCountText: views,
    isShort: true,
  );
}

YtVideo? _videoFromLockup(Map lockup) {
  // Relacionados de la página de video (lockupViewModel).
  String? id;
  final contentId = lockup['contentId'];
  if (contentId is String) id = contentId;
  final metadata = lockup['metadata'];
  if (metadata is! Map) return null;
  final meta = metadata['lockupMetadataViewModel'];
  if (meta is! Map) return null;
  final title = _text(meta['title']);
  if (title.isEmpty) return null;
  String? thumbnail;
  String? duration;
  final contentImage = lockup['contentImage'];
  if (contentImage is Map) {
    final thumbVm = contentImage['thumbnailViewModel'];
    if (thumbVm is Map) {
      final image = thumbVm['image'];
      if (image is Map) thumbnail = _bestThumbnail(image['sources']);
      final overlays = thumbVm['overlays'];
      if (overlays is List) {
        for (final overlay in overlays.whereType<Map>()) {
          final bottom = overlay['thumbnailBottomOverlayViewModel'];
          if (bottom is Map) {
            final badges = bottom['badges'];
            if (badges is List) {
              for (final badge in badges.whereType<Map>()) {
                final badgeVm = badge['thumbnailBadgeViewModel'];
                if (badgeVm is Map && badgeVm['text'] is String) {
                  duration = badgeVm['text'] as String;
                }
              }
            }
          }
        }
      }
    }
  }
  if (id == null && thumbnail != null) {
    final match = RegExp(r'/vi/([A-Za-z0-9_-]{11})/').firstMatch(thumbnail);
    id = match?.group(1);
  }
  if (id == null || id.isEmpty) return null;
  String channelName = '';
  String? views;
  String? published;
  final rows = (meta['metadata'] as Map?)?['contentMetadataViewModel'];
  if (rows is Map) {
    final metadataRows = rows['metadataRows'];
    if (metadataRows is List) {
      final parts = <String>[];
      for (final row in metadataRows.whereType<Map>()) {
        final rowParts = row['metadataParts'];
        if (rowParts is List) {
          for (final part in rowParts.whereType<Map>()) {
            final text = _text(part['text']);
            if (text.isNotEmpty) parts.add(text);
          }
        }
      }
      if (parts.isNotEmpty) channelName = parts.first;
      for (final part in parts.skip(1)) {
        if (part.contains('vista') || part.contains('visualizacion')) {
          views = part;
        } else if (part.startsWith('hace')) {
          published = part;
        }
      }
    }
  }
  String? avatar;
  final image = meta['image'];
  if (image is Map) {
    final decorated = image['decoratedAvatarViewModel'];
    if (decorated is Map) {
      final avatarVm = (decorated['avatar'] as Map?)?['avatarViewModel'];
      if (avatarVm is Map) {
        final avatarImage = avatarVm['image'];
        if (avatarImage is Map) avatar = _bestThumbnail(avatarImage['sources']);
      }
    }
  }
  return YtVideo(
    id: id,
    title: title,
    channelName: channelName,
    channelAvatar: avatar,
    thumbnail: thumbnail,
    durationText: duration,
    viewCountText: views,
    publishedText: published,
  );
}

YtPage parsePage(Map<String, dynamic> root) {
  final videos = <YtVideo>[];
  final seen = <String>{};
  for (final renderer in _findAll(root, 'videoRenderer').whereType<Map>()) {
    final video = _videoFromRenderer(renderer);
    if (video != null && seen.add(video.id)) videos.add(video);
  }
  for (final renderer in _findAll(root, 'gridVideoRenderer').whereType<Map>()) {
    final video = _videoFromRenderer(renderer);
    if (video != null && seen.add(video.id)) videos.add(video);
  }
  for (final renderer in _findAll(
    root,
    'compactVideoRenderer',
  ).whereType<Map>()) {
    final video = _videoFromRenderer(renderer);
    if (video != null && seen.add(video.id)) videos.add(video);
  }
  if (videos.isEmpty) {
    for (final lockup in _findAll(root, 'lockupViewModel').whereType<Map>()) {
      final video = _videoFromLockup(lockup);
      if (video != null && seen.add(video.id)) videos.add(video);
    }
  }
  final shorts = <YtVideo>[];
  final seenShorts = <String>{};
  for (final lockup in _findAll(
    root,
    'shortsLockupViewModel',
  ).whereType<Map>()) {
    final short = _shortFromLockup(lockup);
    if (short != null && seenShorts.add(short.id)) shorts.add(short);
  }
  for (final reel in _findAll(root, 'reelItemRenderer').whereType<Map>()) {
    final id = reel['videoId'] as String?;
    final title = _text(reel['headline']);
    if (id != null && title.isNotEmpty && seenShorts.add(id)) {
      shorts.add(
        YtVideo(
          id: id,
          title: title,
          thumbnail: _bestThumbnail(reel['thumbnail']),
          viewCountText: _text(reel['viewCountText']),
          isShort: true,
        ),
      );
    }
  }
  final channels = <YtChannel>[];
  final seenChannels = <String>{};
  for (final renderer in _findAll(root, 'channelRenderer').whereType<Map>()) {
    final id = renderer['channelId'] as String?;
    final name = _text(renderer['title']);
    if (id != null && name.isNotEmpty && seenChannels.add(id)) {
      channels.add(
        YtChannel(
          id: id,
          name: name,
          avatar: _bestThumbnail(renderer['thumbnail']),
        ),
      );
    }
  }
  // Fila de canales de Suscripciones (grid de avatares).
  for (final renderer in _findAll(
    root,
    'gridChannelRenderer',
  ).whereType<Map>()) {
    final id = renderer['channelId'] as String?;
    final name = _text(renderer['title']);
    if (id != null && name.isNotEmpty && seenChannels.add(id)) {
      channels.add(
        YtChannel(
          id: id,
          name: name,
          avatar: _bestThumbnail(renderer['thumbnail']),
        ),
      );
    }
  }
  final chips = <String>[];
  for (final chip in _findAll(root, 'chipCloudChipRenderer').whereType<Map>()) {
    final text = _text(chip['text']);
    if (text.isNotEmpty && !chips.contains(text)) chips.add(text);
  }
  String? continuation;
  for (final command in _findAll(
    root,
    'continuationCommand',
  ).whereType<Map>()) {
    final token = command['token'];
    if (token is String && token.isNotEmpty) {
      continuation = token;
      break;
    }
  }
  return YtPage(
    videos: videos,
    shorts: shorts,
    channels: channels,
    chips: chips,
    continuation: continuation,
  );
}

YtWatchInfo parseWatch(Map<String, dynamic> root) {
  String? title;
  String? views;
  String? published;
  String? likes;
  for (final primary in _findAll(
    root,
    'videoPrimaryInfoRenderer',
  ).whereType<Map>()) {
    title = _text(primary['title']);
    final viewCount = primary['viewCount'];
    if (viewCount is Map) {
      final renderer = viewCount['videoViewCountRenderer'];
      if (renderer is Map) {
        views = _shortViews(_text(renderer['viewCount']));
      }
    }
    published = _text(primary['dateText']);
  }
  for (final segmented in _findAll(
    root,
    'segmentedLikeDislikeButtonViewModel',
  ).whereType<Map>()) {
    final likeVm =
        (segmented['likeButtonViewModel'] as Map?)?['likeButtonViewModel'];
    final toggle = (likeVm as Map?)?['toggleButtonViewModel'];
    final toggleVm = (toggle as Map?)?['toggleButtonViewModel'];
    final button = (toggleVm as Map?)?['defaultButtonViewModel'];
    final buttonVm = (button as Map?)?['buttonViewModel'];
    if (buttonVm is Map && buttonVm['title'] is String) {
      likes = buttonVm['title'] as String;
    }
  }
  String? channelName;
  String? channelId;
  String? channelAvatar;
  String? subscribers;
  for (final secondary in _findAll(
    root,
    'videoSecondaryInfoRenderer',
  ).whereType<Map>()) {
    final owner = secondary['owner'];
    if (owner is Map) {
      final renderer = owner['videoOwnerRenderer'];
      if (renderer is Map) {
        channelName = _text(renderer['title']);
        channelId = _browseIdOf(renderer['title']);
        channelAvatar = _bestThumbnail(renderer['thumbnail']);
        subscribers = _text(renderer['subscriberCountText']);
      }
    }
  }
  var subscribed = false;
  for (final button in _findAll(
    root,
    'subscribeButtonRenderer',
  ).whereType<Map>()) {
    subscribed = button['subscribed'] == true;
    channelId ??= button['channelId'] as String?;
  }
  String? description;
  for (final desc in _findAll(
    root,
    'attributedDescriptionBodyText',
  ).whereType<Map>()) {
    final content = desc['content'];
    if (content is String && content.isNotEmpty) description = content;
  }
  if (description == null) {
    for (final secondary in _findAll(
      root,
      'videoSecondaryInfoRenderer',
    ).whereType<Map>()) {
      final text = _text(secondary['description']);
      if (text.isNotEmpty) description = text;
    }
  }
  // Relacionados: lockupViewModel (formato actual) o compactos.
  final related = <YtVideo>[];
  final seen = <String>{};
  for (final lockup in _findAll(root, 'lockupViewModel').whereType<Map>()) {
    final video = _videoFromLockup(lockup);
    if (video != null && seen.add(video.id)) related.add(video);
  }
  if (related.isEmpty) {
    for (final renderer in _findAll(
      root,
      'compactVideoRenderer',
    ).whereType<Map>()) {
      final video = _videoFromRenderer(renderer);
      if (video != null && seen.add(video.id)) related.add(video);
    }
  }
  // Token de comentarios (sección comments-section).
  String? commentsContinuation;
  String? commentsCount;
  for (final section in _findAll(
    root,
    'itemSectionRenderer',
  ).whereType<Map>()) {
    if (section['targetId'] == 'comments-section' ||
        section['sectionIdentifier'] == 'comment-item-section') {
      for (final command in _findAll(
        section,
        'continuationCommand',
      ).whereType<Map>()) {
        final token = command['token'];
        if (token is String && token.isNotEmpty) {
          commentsContinuation = token;
          break;
        }
      }
    }
  }
  for (final header in _findAll(
    root,
    'commentsHeaderRenderer',
  ).whereType<Map>()) {
    final count = _text(header['countText']);
    if (count.isNotEmpty) commentsCount = count;
  }
  return YtWatchInfo(
    title: title,
    viewCountText: views,
    publishedText: (published ?? '').isEmpty ? null : published,
    likeCountText: likes,
    channelName: channelName,
    channelId: channelId,
    channelAvatar: channelAvatar,
    subscriberCountText: (subscribers ?? '').isEmpty ? null : subscribers,
    subscribed: subscribed,
    description: description,
    related: related,
    commentsContinuation: commentsContinuation,
    commentsCountText: commentsCount,
  );
}

List<YtComment> parseComments(Map<String, dynamic> root) {
  final comments = <YtComment>[];
  // Formato actual: commentViewModel dentro de commentThreadRenderer,
  // con el texto en frameworkUpdates (entidades) o inline.
  for (final thread in _findAll(
    root,
    'commentThreadRenderer',
  ).whereType<Map>()) {
    final comment = thread['comment'];
    if (comment is Map) {
      final renderer = comment['commentRenderer'];
      if (renderer is Map) {
        final text = _text(renderer['contentText']);
        if (text.isNotEmpty) {
          comments.add(
            YtComment(
              author: _text(renderer['authorText']),
              text: text,
              avatar: _bestThumbnail(renderer['authorThumbnail']),
              publishedText: _text(renderer['publishedTimeText']),
              likeCountText: _text(renderer['voteCount']),
            ),
          );
          continue;
        }
      }
    }
  }
  if (comments.isNotEmpty) return comments;
  // Entidades del formato nuevo (commentEntityPayload).
  for (final entity in _findAll(
    root,
    'commentEntityPayload',
  ).whereType<Map>()) {
    final properties = entity['properties'];
    final author = entity['author'];
    final toolbar = entity['toolbar'];
    if (properties is Map) {
      final content = properties['content'];
      final text = content is Map ? (content['content'] as String? ?? '') : '';
      if (text.isEmpty) continue;
      comments.add(
        YtComment(
          author: author is Map ? (author['displayName'] as String? ?? '') : '',
          text: text,
          avatar: author is Map
              ? (author['avatarThumbnailUrl'] as String?)
              : null,
          publishedText: properties['publishedTime'] as String?,
          likeCountText: toolbar is Map
              ? (toolbar['likeCountNotliked'] as String?)
              : null,
        ),
      );
    }
  }
  return comments;
}

/// Respuesta de suggestqueries: window.google.ac.h(["q",[["sug",0],…]])
List<String> parseSuggestions(String raw) {
  final start = raw.indexOf('(');
  final end = raw.lastIndexOf(')');
  if (start < 0 || end <= start) return const [];
  try {
    final decoded = jsonDecode(raw.substring(start + 1, end));
    if (decoded is List && decoded.length > 1 && decoded[1] is List) {
      return [
        for (final item in decoded[1] as List)
          if (item is List && item.isNotEmpty && item.first is String)
            item.first as String,
      ];
    }
  } catch (_) {
    return const [];
  }
  return const [];
}

class YtChannelPage {
  const YtChannelPage({
    required this.page,
    this.name,
    this.handle,
    this.avatar,
    this.banner,
    this.subscriberCountText,
    this.subscribed = false,
  });
  final YtPage page;
  final String? name;
  final String? handle;
  final String? avatar;
  final String? banner;
  final String? subscriberCountText;
  final bool subscribed;
}

extension InnerTubeChannel on InnerTube {
  Future<YtChannelPage> channel(String channelId, {bool auth = false}) async {
    final root = await _post('browse', {'browseId': channelId}, auth: auth);
    return parseChannelPage(root);
  }
}

YtChannelPage parseChannelPage(Map<String, dynamic> root) {
  String? name;
  String? handle;
  String? avatar;
  String? banner;
  String? subscribers;
  var subscribed = false;
  for (final header in _findAll(
    root,
    'c4TabbedHeaderRenderer',
  ).whereType<Map>()) {
    name = _text(header['title']);
    avatar = _bestThumbnail(header['avatar']);
    banner = _bestThumbnail(header['banner']);
    subscribers = _text(header['subscriberCountText']);
    handle = _text(header['channelHandleText']);
    final subscribe = header['subscribeButton'];
    if (subscribe is Map) {
      final renderer = subscribe['subscribeButtonRenderer'];
      if (renderer is Map) subscribed = renderer['subscribed'] == true;
    }
  }
  // Formato nuevo: pageHeaderRenderer con filas de metadatos.
  if (name == null || name.isEmpty) {
    for (final header in _findAll(
      root,
      'pageHeaderViewModel',
    ).whereType<Map>()) {
      name = _text(header['title']);
      final image = header['image'];
      if (image is Map) {
        final decorated = image['decoratedAvatarViewModel'];
        if (decorated is Map) {
          final avatarVm = (decorated['avatar'] as Map?)?['avatarViewModel'];
          if (avatarVm is Map) {
            final avatarImage = avatarVm['image'];
            if (avatarImage is Map) {
              avatar = _bestThumbnail(avatarImage['sources']);
            }
          }
        }
      }
      final metadata = header['metadata'];
      if (metadata is Map) {
        final rows =
            (metadata['contentMetadataViewModel'] as Map?)?['metadataRows'];
        if (rows is List) {
          final parts = <String>[];
          for (final row in rows.whereType<Map>()) {
            final rowParts = row['metadataParts'];
            if (rowParts is List) {
              for (final part in rowParts.whereType<Map>()) {
                final text = _text(part['text']);
                if (text.isNotEmpty) parts.add(text);
              }
            }
          }
          for (final part in parts) {
            if (part.startsWith('@')) handle = part;
            if (part.contains('suscriptor')) subscribers = part;
          }
        }
      }
    }
  }
  return YtChannelPage(
    page: parsePage(root),
    name: (name ?? '').isEmpty ? null : name,
    handle: (handle ?? '').isEmpty ? null : handle,
    avatar: avatar,
    banner: banner,
    subscriberCountText: (subscribers ?? '').isEmpty ? null : subscribers,
    subscribed: subscribed,
  );
}
