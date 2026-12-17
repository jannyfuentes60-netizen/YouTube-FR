import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/settings.dart';
import '../core/theme/mornye_motion.dart';
import '../core/yt_theme.dart';
import '../widgets/mornye_chrome.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';
import 'search.dart';

/// Shorts como el oficial, adaptado a liquid glass Mornye: video
/// 9:16 a pantalla completa, snap vertical, riel derecho de vidrio
/// real (los mismos widgets y valores de PocoyiTUBE Music), canal +
/// Suscribirse abajo a la izquierda y progreso fino rojo.
///
/// El apartado siempre va en oscuro sobre el video, como el oficial,
/// aunque el tema de la app sea claro: por eso todo el chrome vive
/// bajo un tema oscuro y el vidrio sale con el material oscuro de
/// Mornye (ios27Dark), no una pastilla plana.
class ShortsPage extends ConsumerStatefulWidget {
  const ShortsPage({
    super.key,
    required this.shorts,
    this.initialIndex = 0,
    this.embedded = false,
  });

  final List<YtVideo> shorts;
  final int initialIndex;

  /// true cuando vive en la pestaña Shorts (sin botón de regreso y
  /// con la barra inferior de vidrio flotando encima).
  final bool embedded;

  @override
  ConsumerState<ShortsPage> createState() => _ShortsPageState();
}

class _ShortsPageState extends ConsumerState<ShortsPage> {
  late final PageController _controller;
  late List<YtVideo> _shorts;
  late int _index;

  /// Like local por video (true/false/null): el parser de `next` no
  /// trae el estado de like, así que se refleja lo que el usuario
  /// toca en esta sesión, como hacía antes.
  final Map<String, bool?> _likes = {};

  /// Datos reales de `next` por video: conteos de like/comentarios,
  /// canal, avatar y estado de suscripción. El estante de Shorts no
  /// trae canal, por eso se enriquece el Short actual (y el
  /// siguiente) al llegar a él.
  final Map<String, YtWatchInfo> _info = {};
  final Map<String, Future<void>> _infoLoading = {};

  /// Suscripción tocada en esta sesión, por canal: manda sobre el
  /// estado que trajo `next` para que todos los Shorts del mismo
  /// canal se vean igual.
  final Map<String, bool> _subscribedOverride = {};

  bool _loadingMore = false;
  bool _userPaused = false;
  Offset? _heartAt;
  int _heartKey = 0;
  IconData? _flashIcon;
  int _flashKey = 0;

  static const _shadow = [
    Shadow(color: Colors.black54, blurRadius: 6, offset: Offset(0, 1)),
  ];

  @override
  void initState() {
    super.initState();
    _shorts = [...widget.shorts];
    _index = _shorts.isEmpty
        ? 0
        : widget.initialIndex.clamp(0, _shorts.length - 1);
    _controller = PageController(initialPage: _index);
    WidgetsBinding.instance.addPostFrameCallback((_) => _playCurrent());
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  YtVideo get _video => _shorts[_index];

  Future<void> _playCurrent() async {
    if (_shorts.isEmpty) return;
    final video = _video;
    final host = ref.read(hostProvider);
    final settings = ref.read(settingsProvider);
    await host.setBackground(settings.backgroundPlayback || settings.autoPip);
    ref.read(currentVideoProvider.notifier).set(video);
    try {
      await host.play(video, loop: true);
    } catch (_) {
      // El error exacto se ve en el estado del reproductor.
    }
    _loadInfo(video.id);
    _loadMoreIfNeeded();
  }

  Future<void> _loadInfo(String videoId, {bool prefetchNext = true}) {
    if (_info.containsKey(videoId)) return Future.value();
    // Si ya viene en camino (p. ej. tocaron Comentarios mientras
    // cargaba), se espera ese mismo future en vez de abrir vacío.
    return _infoLoading.putIfAbsent(videoId, () async {
      try {
        final account = ref.read(accountProvider);
        final info = await ref
            .read(innerTubeProvider)
            .watch(videoId, auth: account?.connected == true);
        if (!mounted) return;
        setState(() => _info[videoId] = info);
      } catch (_) {
        // Sin datos de `next` el riel muestra las etiquetas y el
        // canal que traiga el estante; nada se inventa.
      } finally {
        _infoLoading.remove(videoId);
      }
      if (prefetchNext && mounted && _index + 1 < _shorts.length) {
        _loadInfo(_shorts[_index + 1].id, prefetchNext: false);
      }
    });
  }

  Future<void> _loadMoreIfNeeded() async {
    if (_loadingMore || _index < _shorts.length - 4) return;
    _loadingMore = true;
    try {
      final more = await ref.read(innerTubeProvider).shortsSequence(_video.id);
      if (!mounted || more.isEmpty) return;
      final seen = _shorts.map((v) => v.id).toSet();
      final fresh = more.where((v) => seen.add(v.id)).toList();
      if (fresh.isEmpty) return;
      setState(() => _shorts = [..._shorts, ...fresh]);
    } finally {
      _loadingMore = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    return Theme(
      data: ytTheme(Brightness.dark),
      child: Builder(builder: _build),
    );
  }

  Widget _build(BuildContext context) {
    if (_shorts.isEmpty) {
      return Scaffold(
        backgroundColor: Colors.black,
        body: YtEmptyState(
          icon: Icons.play_circle_outline,
          title: 'Sin Shorts por ahora',
          message: 'YouTube no devolvió Shorts. Inténtalo de nuevo.',
          actionLabel: widget.embedded ? null : 'Volver',
          onAction: widget.embedded ? null : () => Navigator.of(context).pop(),
        ),
      );
    }
    final video = _video;
    final info = _info[video.id];
    final viewPadding = MediaQuery.viewPaddingOf(context);
    // En la pestaña, la barra inferior de vidrio flota sobre el
    // video (bottom 12 + ~62 de alto + inset del sistema): el
    // progreso y el contenido van justo encima de ella, como el
    // oficial, no escondidos detrás.
    final progressBottom = widget.embedded
        ? 78 + viewPadding.bottom
        : viewPadding.bottom;
    final contentBottom = progressBottom + 16;
    final channelId = info?.channelId ?? video.channelId;
    final channelName = (info?.channelName?.isNotEmpty == true)
        ? info!.channelName!
        : video.channelName;
    final subscribed = channelId == null
        ? false
        : _subscribedOverride[channelId] ?? info?.subscribed ?? false;

    return AnnotatedRegion<SystemUiOverlayStyle>(
      value: SystemUiOverlayStyle.light,
      child: Scaffold(
        backgroundColor: Colors.black,
        body: Stack(
          fit: StackFit.expand,
          children: [
            PageView.builder(
              controller: _controller,
              scrollDirection: Axis.vertical,
              // Snap firme tipo oficial y la siguiente página ya
              // construida con su miniatura para que no parpadee.
              physics: const PageScrollPhysics(parent: ClampingScrollPhysics()),
              allowImplicitScrolling: true,
              itemCount: _shorts.length,
              onPageChanged: (index) {
                setState(() {
                  _index = index;
                  _userPaused = false;
                  _heartAt = null;
                  _flashIcon = null;
                });
                _playCurrent();
              },
              itemBuilder: (context, index) =>
                  _ShortSurface(short: _shorts[index], active: index == _index),
            ),
            // Gradientes sutiles del oficial: arriba para el header,
            // abajo para canal/título y etiquetas del riel.
            const Positioned(
              top: 0,
              left: 0,
              right: 0,
              height: 130,
              child: IgnorePointer(
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [Colors.black54, Colors.transparent],
                    ),
                  ),
                ),
              ),
            ),
            const Positioned(
              bottom: 0,
              left: 0,
              right: 0,
              height: 300,
              child: IgnorePointer(
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [Colors.transparent, Colors.black87],
                    ),
                  ),
                ),
              ),
            ),
            // Toque = pausa/reanuda, doble toque = like con corazón.
            // Translúcido: el arrastre vertical sigue siendo del
            // PageView.
            Positioned.fill(
              child: GestureDetector(
                behavior: HitTestBehavior.translucent,
                onTap: _togglePlay,
                onDoubleTapDown: (details) =>
                    setState(() => _heartAt = details.localPosition),
                onDoubleTap: () => _doubleTapLike(video),
              ),
            ),
            // Estado central y error exacto, en su propio Consumer:
            // los ticks de posición del reproductor no reconstruyen
            // el riel de vidrio (ligero en el A07).
            Positioned.fill(
              child: _CenterStatus(
                videoId: video.id,
                userPaused: _userPaused,
                bottomInset: contentBottom + 96,
                onRetry: _playCurrent,
              ),
            ),
            if (_flashIcon != null)
              Center(
                child: IgnorePointer(
                  child: _CenterFlash(
                    key: ValueKey(_flashKey),
                    icon: _flashIcon!,
                    onDone: () {
                      if (mounted) setState(() => _flashIcon = null);
                    },
                  ),
                ),
              ),
            if (_heartAt != null)
              Positioned(
                left: _heartAt!.dx - 48,
                top: _heartAt!.dy - 48,
                child: IgnorePointer(
                  child: _HeartBurst(
                    key: ValueKey(_heartKey),
                    onDone: () {
                      if (mounted) setState(() => _heartAt = null);
                    },
                  ),
                ),
              ),
            // Header oficial: logo Shorts a la izquierda, buscar a
            // la derecha (abre Buscar de verdad; sin cámara falsa).
            Positioned(
              top: (widget.embedded ? 10 : viewPadding.top + 10),
              left: 12,
              right: 12,
              child: Row(
                children: [
                  if (!widget.embedded) ...[
                    GlassIconButton(
                      size: 40,
                      tooltip: 'Volver',
                      onTap: () => Navigator.of(context).pop(),
                      icon: const Icon(
                        Icons.arrow_back,
                        color: Colors.white,
                        size: 22,
                      ),
                    ),
                    const SizedBox(width: 10),
                  ],
                  const ShortsIcon(size: 30, color: YtColors.red, filled: true),
                  const SizedBox(width: 7),
                  const Text(
                    'Shorts',
                    style: TextStyle(
                      color: Colors.white,
                      fontSize: 20,
                      fontWeight: FontWeight.w700,
                      letterSpacing: -0.3,
                      shadows: _shadow,
                    ),
                  ),
                  const Spacer(),
                  GlassIconButton(
                    size: 40,
                    tooltip: 'Buscar',
                    onTap: () => Navigator.of(context).push(
                      SteadyPageRoute<void>(
                        pageBuilder: (_, _, _) => const SearchPage(),
                      ),
                    ),
                    icon: const Icon(
                      Icons.search,
                      color: Colors.white,
                      size: 23,
                    ),
                  ),
                ],
              ),
            ),
            // Riel derecho de vidrio real, tamaños del oficial:
            // círculo 48, icono 26, etiqueta 12 debajo.
            Positioned(
              right: 10,
              bottom: contentBottom,
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  _RailButton(
                    icon: _likes[video.id] == true
                        ? Icons.thumb_up
                        : Icons.thumb_up_outlined,
                    label: info?.likeCountText ?? 'Me gusta',
                    tooltip: 'Me gusta',
                    onTap: () => _toggleLike(video, true),
                  ),
                  _RailButton(
                    icon: _likes[video.id] == false
                        ? Icons.thumb_down
                        : Icons.thumb_down_outlined,
                    label: null,
                    tooltip: 'No me gusta',
                    onTap: () => _toggleLike(video, false),
                  ),
                  _RailButton(
                    icon: Icons.mode_comment_outlined,
                    label:
                        _countLabel(info?.commentsCountText) ?? 'Comentarios',
                    tooltip: 'Comentarios',
                    onTap: () => _openComments(context, video),
                  ),
                  _RailButton(
                    icon: Icons.share_outlined,
                    label: 'Compartir',
                    tooltip: 'Compartir',
                    onTap: () => _share(context, video),
                  ),
                  _RailButton(
                    icon: Icons.more_vert,
                    label: null,
                    tooltip: 'Más opciones',
                    onTap: () => showVideoMenu(context, ref, video),
                    last: true,
                  ),
                ],
              ),
            ),
            // Canal + Suscribirse + título, abajo a la izquierda.
            Positioned(
              left: 12,
              right: 84,
              bottom: contentBottom,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisSize: MainAxisSize.min,
                children: [
                  SizedBox(
                    height: 34,
                    child: Row(
                      children: [
                        if (channelName.isNotEmpty) ...[
                          GestureDetector(
                            onTap: channelId == null
                                ? null
                                : () => openChannel(
                                    context,
                                    channelId,
                                    name: channelName,
                                  ),
                            child: ChannelAvatar(
                              url: info?.channelAvatar ?? video.channelAvatar,
                              name: channelName,
                              size: 32,
                            ),
                          ),
                          const SizedBox(width: 8),
                          Flexible(
                            child: GestureDetector(
                              onTap: channelId == null
                                  ? null
                                  : () => openChannel(
                                      context,
                                      channelId,
                                      name: channelName,
                                    ),
                              child: Text(
                                channelName,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                  color: Colors.white,
                                  fontSize: 14.5,
                                  fontWeight: FontWeight.w600,
                                  shadows: _shadow,
                                ),
                              ),
                            ),
                          ),
                          if (channelId != null) ...[
                            const SizedBox(width: 10),
                            _SubscribePill(
                              subscribed: subscribed,
                              onTap: () =>
                                  _toggleSubscribe(channelId, subscribed),
                            ),
                          ],
                        ],
                      ],
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    video.title,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      color: Colors.white,
                      fontSize: 15,
                      height: 1.3,
                      shadows: _shadow,
                    ),
                  ),
                ],
              ),
            ),
            // Progreso fino rojo del oficial, en su propio Consumer.
            Positioned(
              left: 0,
              right: 0,
              bottom: progressBottom,
              child: _ShortProgress(videoId: video.id),
            ),
          ],
        ),
      ),
    );
  }

  String? _countLabel(String? text) {
    if (text == null || text.isEmpty) return null;
    // El header de comentarios a veces trae «1.234 comentarios»:
    // en el riel va solo el conteo, como el oficial.
    return text
        .replaceAll(RegExp(r'\s*comentarios?$', caseSensitive: false), '')
        .trim();
  }

  void _togglePlay() {
    final host = ref.read(hostProvider);
    final state = ref.read(playerStateProvider).value;
    if (state?.playing == true) {
      host.pause();
      setState(() => _userPaused = true);
    } else {
      host.resume();
      setState(() {
        _userPaused = false;
        _flashIcon = Icons.play_arrow;
        _flashKey++;
      });
    }
  }

  Future<void> _doubleTapLike(YtVideo video) async {
    setState(() => _heartKey++);
    if (_likes[video.id] == true) return;
    await _setLike(video, true);
  }

  Future<void> _toggleLike(YtVideo video, bool like) async {
    if (_likes[video.id] == like) {
      await _setLike(video, null);
    } else {
      await _setLike(video, like);
    }
  }

  Future<void> _setLike(YtVideo video, bool? like) async {
    final account = ref.read(accountProvider);
    if (account?.connected != true) {
      _snack('Inicia sesión para que tu opinión cuente');
      return;
    }
    final was = _likes[video.id];
    setState(() => _likes[video.id] = like);
    final innerTube = ref.read(innerTubeProvider);
    try {
      if (like == null) {
        await innerTube.removeLike(video.id);
      } else if (like) {
        await innerTube.like(video.id);
      } else {
        await innerTube.dislike(video.id);
      }
    } catch (e) {
      if (!mounted) return;
      setState(() => _likes[video.id] = was);
      _snack('No se pudo: $e');
    }
  }

  Future<void> _toggleSubscribe(String channelId, bool subscribed) async {
    final account = ref.read(accountProvider);
    if (account?.connected != true) {
      _snack('Inicia sesión para suscribirte');
      return;
    }
    setState(() => _subscribedOverride[channelId] = !subscribed);
    final innerTube = ref.read(innerTubeProvider);
    try {
      if (subscribed) {
        await innerTube.unsubscribe(channelId);
      } else {
        await innerTube.subscribe(channelId);
      }
    } catch (e) {
      if (!mounted) return;
      setState(() => _subscribedOverride[channelId] = subscribed);
      _snack('No se pudo: $e');
    }
  }

  Future<void> _share(BuildContext context, YtVideo video) async {
    await Clipboard.setData(
      ClipboardData(text: 'https://www.youtube.com/shorts/${video.id}'),
    );
    if (context.mounted) {
      ScaffoldMessenger.of(context)
          .showSnackBar(const SnackBar(content: Text('Enlace copiado')));
    }
  }

  Future<void> _openComments(BuildContext context, YtVideo video) async {
    if (!_info.containsKey(video.id)) {
      await _loadInfo(video.id, prefetchNext: false);
    }
    if (!context.mounted) return;
    final info = _info[video.id];
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      isScrollControlled: true,
      builder: (_) => _CommentsSheet(video: video, info: info),
    );
  }

  void _snack(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text(message)));
  }
}

/// Una página del Short: miniatura vertical de respaldo sin estirar
/// (cover sobre la miniatura 9:16 del estante; si el parser no trajo
/// URL, la vertical oficial oardefault, no la 16:9) y, en la página
/// activa, la superficie de video encima cubriendo todo.
class _ShortSurface extends StatelessWidget {
  const _ShortSurface({required this.short, required this.active});

  final YtVideo short;
  final bool active;

  @override
  Widget build(BuildContext context) {
    final width = MediaQuery.sizeOf(context).width;
    final cacheWidth = (width * MediaQuery.devicePixelRatioOf(context))
        .round()
        .clamp(360, 1080);
    return Stack(
      fit: StackFit.expand,
      children: [
        CachedNetworkImage(
          imageUrl:
              short.thumbnail ??
              'https://i.ytimg.com/vi/${short.id}/oardefault.jpg',
          fit: BoxFit.cover,
          memCacheWidth: cacheWidth,
          fadeInDuration: Duration.zero,
          placeholder: (_, _) => const ColoredBox(color: Colors.black),
          errorWidget: (_, _, _) => const ColoredBox(color: Colors.black),
        ),
        if (active)
          const AndroidView(
            // Llave constante: al cambiar de página la superficie se
            // mueve en vez de destruirse y recrearse (menos parpadeo
            // negro al deslizar).
            key: ValueKey('shorts-video-surface'),
            viewType: 'djfaraon.pocoyitube/video-view',
            creationParams: {'resizeMode': 'zoom'},
            creationParamsCodec: StandardMessageCodec(),
          ),
      ],
    );
  }
}

/// Botón del riel: círculo de vidrio Mornye de 48 (el mismo
/// GlassIconButton de la app: MornyeGlassPress + MornyeGlass con
/// valores Mornye, sin tinte plano) y etiqueta de 12 debajo. La
/// etiqueta reserva su alto aunque no haya texto (dislike/más, como
/// el oficial) para que el riel no salte cuando llegan los conteos.
class _RailButton extends StatelessWidget {
  const _RailButton({
    required this.icon,
    required this.label,
    required this.tooltip,
    required this.onTap,
    this.last = false,
  });

  final IconData icon;
  final String? label;
  final String tooltip;
  final VoidCallback onTap;
  final bool last;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: EdgeInsets.only(bottom: last ? 0 : 14),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          GlassIconButton(
            size: 48,
            tooltip: tooltip,
            onTap: onTap,
            icon: Icon(icon, color: Colors.white, size: 26),
          ),
          const SizedBox(height: 4),
          SizedBox(
            height: 16,
            child: label == null
                ? null
                : Text(
                    label!,
                    maxLines: 1,
                    style: const TextStyle(
                      color: Colors.white,
                      fontSize: 12,
                      fontWeight: FontWeight.w500,
                      shadows: _ShortsPageState._shadow,
                    ),
                  ),
          ),
        ],
      ),
    );
  }
}

/// Botón Suscribirse oficial sobre video: pill blanca, texto negro;
/// suscrito pasa a pill translúcida con campana y texto blanco.
class _SubscribePill extends StatelessWidget {
  const _SubscribePill({required this.subscribed, required this.onTap});

  final bool subscribed;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        height: 32,
        padding: const EdgeInsets.symmetric(horizontal: 13),
        decoration: BoxDecoration(
          color: subscribed
              ? Colors.white.withValues(alpha: 0.18)
              : Colors.white,
          borderRadius: BorderRadius.circular(16),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            if (subscribed) ...[
              const Icon(
                Icons.notifications_outlined,
                size: 16,
                color: Colors.white,
              ),
              const SizedBox(width: 5),
            ],
            Text(
              subscribed ? 'Suscrito' : 'Suscribirse',
              style: TextStyle(
                color: subscribed ? Colors.white : Colors.black,
                fontSize: 13.5,
                fontWeight: FontWeight.w600,
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Progreso fino rojo. Consumer aparte: se reconstruye con cada tick
/// de posición sin tocar el resto de la pantalla.
class _ShortProgress extends ConsumerWidget {
  const _ShortProgress({required this.videoId});

  final String videoId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(playerStateProvider).value;
    final value =
        state != null && state.videoId == videoId && state.durationMs > 0
        ? (state.positionMs / state.durationMs).clamp(0.0, 1.0)
        : 0.0;
    return LinearProgressIndicator(
      value: value,
      minHeight: 2.5,
      backgroundColor: Colors.white.withValues(alpha: 0.28),
      valueColor: const AlwaysStoppedAnimation(YtColors.red),
    );
  }
}

/// Centro de la pantalla: spinner al cargar, play de vidrio si el
/// usuario pausó, y el error EXACTO del reproductor con reintento
/// (nada de mensaje genérico) cuando el estado lo trae.
class _CenterStatus extends ConsumerWidget {
  const _CenterStatus({
    required this.videoId,
    required this.userPaused,
    required this.bottomInset,
    required this.onRetry,
  });

  final String videoId;
  final bool userPaused;
  final double bottomInset;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final state = ref.watch(playerStateProvider).value;
    final mine =
        state == null || state.videoId == null || state.videoId == videoId;
    if (!mine) return const SizedBox.shrink();
    final error = state?.error;
    if (error != null && error.isNotEmpty) {
      return Stack(
        children: [
          Positioned(
            left: 16,
            right: 84,
            bottom: bottomInset,
            child: MornyeGlassPanel.overlay(
              radius: 20,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    const Row(
                      children: [
                        Icon(
                          Icons.error_outline,
                          color: Colors.white,
                          size: 20,
                        ),
                        SizedBox(width: 8),
                        Text(
                          'No se pudo reproducir',
                          style: TextStyle(
                            color: Colors.white,
                            fontSize: 15,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 6),
                    Text(
                      error,
                      maxLines: 4,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: Colors.white70,
                        fontSize: 13,
                        height: 1.35,
                      ),
                    ),
                    const SizedBox(height: 10),
                    GestureDetector(
                      onTap: onRetry,
                      child: Container(
                        height: 34,
                        padding: const EdgeInsets.symmetric(horizontal: 16),
                        decoration: BoxDecoration(
                          color: Colors.white,
                          borderRadius: BorderRadius.circular(17),
                        ),
                        alignment: Alignment.center,
                        child: const Text(
                          'Reintentar',
                          style: TextStyle(
                            color: Colors.black,
                            fontSize: 13.5,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
      );
    }
    if (state?.buffering == true) {
      return const Center(
        child: IgnorePointer(
          child: CircularProgressIndicator(color: Colors.white),
        ),
      );
    }
    if (userPaused && state?.playing != true) {
      return Center(
        child: IgnorePointer(
          child: MornyeGlass.navigation(
            blurEnabled: true,
            radius: 32,
            child: const SizedBox(
              width: 64,
              height: 64,
              child: Icon(Icons.play_arrow, color: Colors.white, size: 36),
            ),
          ),
        ),
      );
    }
    return const SizedBox.shrink();
  }
}

/// Icono central que aparece y se desvanece al reanudar, como el
/// oficial.
class _CenterFlash extends StatefulWidget {
  const _CenterFlash({super.key, required this.icon, required this.onDone});

  final IconData icon;
  final VoidCallback onDone;

  @override
  State<_CenterFlash> createState() => _CenterFlashState();
}

class _CenterFlashState extends State<_CenterFlash>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 550),
  )..forward().whenComplete(widget.onDone);

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, child) {
        final t = _controller.value;
        return Opacity(
          opacity: t < 0.35 ? t / 0.35 : 1 - (t - 0.35) / 0.65,
          child: Transform.scale(scale: 0.8 + 0.35 * t, child: child),
        );
      },
      child: MornyeGlass.navigation(
        blurEnabled: true,
        radius: 32,
        child: SizedBox(
          width: 64,
          height: 64,
          child: Icon(widget.icon, color: Colors.white, size: 36),
        ),
      ),
    );
  }
}

/// Corazón del doble toque: crece con rebote y se desvanece, en el
/// punto tocado, como el oficial.
class _HeartBurst extends StatefulWidget {
  const _HeartBurst({super.key, required this.onDone});

  final VoidCallback onDone;

  @override
  State<_HeartBurst> createState() => _HeartBurstState();
}

class _HeartBurstState extends State<_HeartBurst>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 700),
  )..forward().whenComplete(widget.onDone);

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: _controller,
      builder: (context, child) {
        final t = _controller.value;
        final scale = t < 0.35
            ? 0.4 + 0.75 * Curves.easeOutBack.transform(t / 0.35)
            : 1.15 - 0.15 * ((t - 0.35) / 0.65);
        return Opacity(
          opacity: t < 0.55 ? 1 : 1 - (t - 0.55) / 0.45,
          child: Transform.scale(scale: scale, child: child),
        );
      },
      child: const Icon(
        Icons.favorite,
        color: Colors.white,
        size: 96,
        shadows: [
          Shadow(color: Colors.black45, blurRadius: 18, offset: Offset(0, 3)),
        ],
      ),
    );
  }
}

/// Comentarios reales del Short en hoja de vidrio sobre el video,
/// como el oficial (antes abría la página de video y sacaba del
/// Short). Carga con el token que trae `next`; si no hay token, lo
/// dice tal cual.
class _CommentsSheet extends ConsumerStatefulWidget {
  const _CommentsSheet({required this.video, required this.info});

  final YtVideo video;
  final YtWatchInfo? info;

  @override
  ConsumerState<_CommentsSheet> createState() => _CommentsSheetState();
}

class _CommentsSheetState extends ConsumerState<_CommentsSheet> {
  List<YtComment>? _comments;
  Object? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final continuation = widget.info?.commentsContinuation;
    if (continuation == null || continuation.isEmpty) {
      setState(() => _comments = const []);
      return;
    }
    try {
      final account = ref.read(accountProvider);
      final comments = await ref
          .read(innerTubeProvider)
          .comments(continuation, auth: account?.connected == true);
      if (!mounted) return;
      setState(() => _comments = comments);
    } catch (e) {
      if (!mounted) return;
      setState(() => _error = e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final height = MediaQuery.sizeOf(context).height * 0.68;
    final count = widget.info?.commentsCountText;
    return Padding(
      padding: const EdgeInsets.fromLTRB(12, 0, 12, 12),
      child: MornyeGlassPanel.overlay(
        radius: 28,
        child: SizedBox(
          height: height,
          child: Column(
            children: [
              const SizedBox(height: 10),
              Container(
                width: 36,
                height: 4,
                decoration: BoxDecoration(
                  color: Colors.white.withValues(alpha: 0.4),
                  borderRadius: BorderRadius.circular(2),
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(18, 12, 8, 4),
                child: Row(
                  children: [
                    Text(
                      count == null || count.isEmpty
                          ? 'Comentarios'
                          : 'Comentarios · $count',
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 16,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const Spacer(),
                    IconButton(
                      onPressed: () => Navigator.of(context).pop(),
                      icon: const Icon(Icons.close, color: Colors.white),
                    ),
                  ],
                ),
              ),
              Expanded(child: _body()),
            ],
          ),
        ),
      ),
    );
  }

  Widget _body() {
    if (_error != null) {
      return YtEmptyState(
        icon: Icons.cloud_off_outlined,
        title: 'No se pudieron cargar los comentarios',
        message: '$_error',
        actionLabel: 'Reintentar',
        onAction: () {
          setState(() => _error = null);
          _load();
        },
      );
    }
    final comments = _comments;
    if (comments == null) {
      return const Center(
        child: CircularProgressIndicator(color: Colors.white),
      );
    }
    if (comments.isEmpty) {
      return const YtEmptyState(
        icon: Icons.mode_comment_outlined,
        title: 'Sin comentarios para mostrar',
        message: 'YouTube no devolvió comentarios en este Short.',
      );
    }
    return ListView.builder(
      padding: const EdgeInsets.fromLTRB(18, 8, 18, 24),
      itemCount: comments.length,
      itemBuilder: (context, index) {
        final comment = comments[index];
        return Padding(
          padding: const EdgeInsets.only(bottom: 18),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              ChannelAvatar(
                url: comment.avatar,
                name: comment.author,
                size: 32,
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      [
                        comment.author,
                        if (comment.publishedText?.isNotEmpty == true)
                          comment.publishedText!,
                      ].join(' · '),
                      style: const TextStyle(
                        color: Colors.white60,
                        fontSize: 12.5,
                      ),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      comment.text,
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 14,
                        height: 1.35,
                      ),
                    ),
                    if (comment.likeCountText?.isNotEmpty == true) ...[
                      const SizedBox(height: 6),
                      Row(
                        children: [
                          const Icon(
                            Icons.thumb_up_outlined,
                            size: 14,
                            color: Colors.white60,
                          ),
                          const SizedBox(width: 5),
                          Text(
                            comment.likeCountText!,
                            style: const TextStyle(
                              color: Colors.white60,
                              fontSize: 12,
                            ),
                          ),
                        ],
                      ),
                    ],
                  ],
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}

/// Pestaña Shorts: carga el estante del feed y, si viene vacío,
/// Shorts reales por búsqueda.
class ShortsTab extends ConsumerStatefulWidget {
  const ShortsTab({super.key});

  @override
  ConsumerState<ShortsTab> createState() => _ShortsTabState();
}

class _ShortsTabState extends ConsumerState<ShortsTab>
    with AutomaticKeepAliveClientMixin {
  List<YtVideo>? _shorts;
  Object? _error;

  @override
  bool get wantKeepAlive => true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final account = ref.read(accountProvider);
      final innerTube = ref.read(innerTubeProvider);
      var page = await innerTube.home(auth: account?.connected == true);
      var shorts = page.shorts;
      if (shorts.isEmpty) {
        page = await innerTube.search('shorts');
        shorts = page.shorts;
      }
      if (!mounted) return;
      setState(() => _shorts = shorts);
    } catch (e) {
      if (!mounted) return;
      setState(() => _error = e);
    }
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final shorts = _shorts;
    if (shorts == null && _error == null) {
      return const ColoredBox(
        color: Colors.black,
        child: Center(child: CircularProgressIndicator(color: Colors.white)),
      );
    }
    if (_error != null) {
      return Theme(
        data: ytTheme(Brightness.dark),
        child: ColoredBox(
          color: Colors.black,
          child: YtEmptyState(
            icon: Icons.cloud_off_outlined,
            title: 'No se pudieron cargar los Shorts',
            message: '$_error',
            actionLabel: 'Reintentar',
            onAction: () {
              setState(() => _error = null);
              _load();
            },
          ),
        ),
      );
    }
    return ShortsPage(shorts: shorts!, embedded: true);
  }
}
