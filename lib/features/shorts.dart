import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/settings.dart';
import '../core/yt_theme.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';

/// Shorts a pantalla completa, deslizar vertical, riel derecho de
/// acciones y título/canal abajo a la izquierda: igual al oficial.
class ShortsPage extends ConsumerStatefulWidget {
  const ShortsPage({
    super.key,
    required this.shorts,
    this.initialIndex = 0,
    this.embedded = false,
  });

  final List<YtVideo> shorts;
  final int initialIndex;

  /// true cuando vive en la pestaña Shorts (sin botón de regreso).
  final bool embedded;

  @override
  ConsumerState<ShortsPage> createState() => _ShortsPageState();
}

class _ShortsPageState extends ConsumerState<ShortsPage> {
  late final PageController _controller;
  late List<YtVideo> _shorts;
  late int _index;
  bool? _liked;

  @override
  void initState() {
    super.initState();
    _shorts = [...widget.shorts];
    _index = widget.initialIndex.clamp(0, _shorts.length - 1);
    _controller = PageController(initialPage: _index);
    WidgetsBinding.instance.addPostFrameCallback((_) => _playCurrent());
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _playCurrent() async {
    if (_shorts.isEmpty) return;
    final video = _shorts[_index];
    final host = ref.read(hostProvider);
    final settings = ref.read(settingsProvider);
    await host.setBackground(settings.backgroundPlayback || settings.autoPip);
    ref.read(currentVideoProvider.notifier).set(video);
    try {
      await host.play(video, loop: true);
    } catch (_) {
      // El error se ve en el estado del reproductor.
    }
    _loadMoreIfNeeded();
  }

  Future<void> _loadMoreIfNeeded() async {
    if (_index < _shorts.length - 3) return;
    final more = await ref
        .read(innerTubeProvider)
        .shortsSequence(_shorts[_index].id);
    if (!mounted || more.isEmpty) return;
    final seen = _shorts.map((v) => v.id).toSet();
    setState(() {
      _shorts = [..._shorts, ...more.where((v) => seen.add(v.id))];
    });
  }

  @override
  Widget build(BuildContext context) {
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
    final state = ref.watch(playerStateProvider).value;
    final video = _shorts[_index];
    return Scaffold(
      backgroundColor: Colors.black,
      body: Stack(
        fit: StackFit.expand,
        children: [
          PageView.builder(
            controller: _controller,
            scrollDirection: Axis.vertical,
            itemCount: _shorts.length,
            onPageChanged: (index) {
              setState(() {
                _index = index;
                _liked = null;
              });
              _playCurrent();
            },
            itemBuilder: (context, index) {
              final short = _shorts[index];
              return Stack(
                fit: StackFit.expand,
                children: [
                  if (index == _index)
                    const AndroidView(
                      viewType: 'djfaraon.pocoyitube/video-view',
                      creationParams: {'resizeMode': 'zoom'},
                      creationParamsCodec: StandardMessageCodec(),
                    )
                  else
                    Image.network(
                      short.thumbnailUrl,
                      fit: BoxFit.cover,
                      errorBuilder: (_, _, _) =>
                          const ColoredBox(color: Colors.black),
                    ),
                ],
              );
            },
          ),
          // Toque para pausar/reanudar, como el oficial.
          Positioned.fill(
            child: GestureDetector(
              behavior: HitTestBehavior.translucent,
              onTap: () {
                final host = ref.read(hostProvider);
                if (state?.playing == true) {
                  host.pause();
                } else {
                  host.resume();
                }
              },
            ),
          ),
          if (state?.buffering == true)
            const Center(child: CircularProgressIndicator(color: Colors.white)),
          if (state != null && !state.playing && !state.buffering)
            const Center(
              child: Icon(Icons.play_arrow, color: Colors.white, size: 72),
            ),
          SafeArea(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(12, 8, 12, 0),
              child: Row(
                children: [
                  if (!widget.embedded)
                    IconButton(
                      onPressed: () => Navigator.of(context).pop(),
                      icon: const Icon(Icons.arrow_back, color: Colors.white),
                    ),
                  const ShortsIcon(size: 28, color: Colors.white, filled: true),
                  const SizedBox(width: 8),
                  const Text(
                    'Shorts',
                    style: TextStyle(
                      color: Colors.white,
                      fontSize: 20,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ],
              ),
            ),
          ),
          // Riel derecho de acciones.
          Positioned(
            right: 8,
            bottom: 110,
            child: Column(
              children: [
                _RailButton(
                  icon: _liked == true
                      ? Icons.thumb_up
                      : Icons.thumb_up_outlined,
                  label: 'Me gusta',
                  onTap: () => _toggleLike(video, true),
                ),
                _RailButton(
                  icon: _liked == false
                      ? Icons.thumb_down
                      : Icons.thumb_down_outlined,
                  label: 'No me gusta',
                  onTap: () => _toggleLike(video, false),
                ),
                _RailButton(
                  icon: Icons.comment_outlined,
                  label: 'Comentarios',
                  onTap: () => openWatch(context, video),
                ),
                _RailButton(
                  icon: Icons.share_outlined,
                  label: 'Compartir',
                  onTap: () async {
                    await Clipboard.setData(
                      ClipboardData(
                        text: 'https://www.youtube.com/shorts/${video.id}',
                      ),
                    );
                    if (context.mounted) {
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(content: Text('Enlace copiado')),
                      );
                    }
                  },
                ),
                _RailButton(
                  icon: Icons.more_vert,
                  label: '',
                  onTap: () => showVideoMenu(context, ref, video),
                ),
              ],
            ),
          ),
          // Canal + título abajo a la izquierda.
          Positioned(
            left: 12,
            right: 84,
            bottom: 28,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (video.channelName.isNotEmpty)
                  Row(
                    children: [
                      ChannelAvatar(
                        url: video.channelAvatar,
                        name: video.channelName,
                        size: 32,
                      ),
                      const SizedBox(width: 8),
                      Flexible(
                        child: Text(
                          video.channelName,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            color: Colors.white,
                            fontSize: 14,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    ],
                  ),
                const SizedBox(height: 10),
                Text(
                  video.title,
                  maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    color: Colors.white,
                    fontSize: 15,
                    height: 1.3,
                  ),
                ),
              ],
            ),
          ),
          // Barra de progreso fina roja, como el oficial.
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            child: LinearProgressIndicator(
              value: state != null && state.durationMs > 0
                  ? (state.positionMs / state.durationMs).clamp(0, 1)
                  : 0,
              minHeight: 3,
              backgroundColor: Colors.white.withValues(alpha: 0.25),
              valueColor: const AlwaysStoppedAnimation(YtColors.red),
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _toggleLike(YtVideo video, bool like) async {
    final account = ref.read(accountProvider);
    if (account?.connected != true) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text('Inicia sesión para que tu opinión cuente'),
        ),
      );
      return;
    }
    final innerTube = ref.read(innerTubeProvider);
    try {
      if (_liked == like) {
        await innerTube.removeLike(video.id);
        setState(() => _liked = null);
      } else if (like) {
        await innerTube.like(video.id);
        setState(() => _liked = true);
      } else {
        await innerTube.dislike(video.id);
        setState(() => _liked = false);
      }
    } catch (_) {}
  }
}

class _RailButton extends StatelessWidget {
  const _RailButton({
    required this.icon,
    required this.label,
    required this.onTap,
  });

  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 18),
      child: Column(
        children: [
          GestureDetector(
            onTap: onTap,
            child: Container(
              width: 48,
              height: 48,
              decoration: BoxDecoration(
                color: Colors.black.withValues(alpha: 0.45),
                shape: BoxShape.circle,
              ),
              child: Icon(icon, color: Colors.white, size: 24),
            ),
          ),
          if (label.isNotEmpty) ...[
            const SizedBox(height: 4),
            Text(
              label,
              style: const TextStyle(color: Colors.white, fontSize: 12),
            ),
          ],
        ],
      ),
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
      return ColoredBox(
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
      );
    }
    return ShortsPage(shorts: shorts!, embedded: true);
  }
}
