import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/settings.dart';
import '../core/yt_theme.dart';
import '../widgets/mornye_chrome.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';

/// Error de reproducción tal cual lo dijo el host (motivo exacto
/// por cliente), sin envoltorios tipo PlatformException(...).
String formatPlayError(Object error) {
  if (error is PlatformException) return error.message ?? error.code;
  return error.toString().replaceFirst('Exception: ', '');
}

String formatDuration(int ms) {
  final total = ms ~/ 1000;
  final h = total ~/ 3600;
  final m = (total % 3600) ~/ 60;
  final s = total % 60;
  final ss = s.toString().padLeft(2, '0');
  if (h > 0) return '$h:${m.toString().padLeft(2, '0')}:$ss';
  return '$m:$ss';
}

class WatchPage extends ConsumerStatefulWidget {
  const WatchPage({super.key, required this.video});
  final YtVideo video;

  @override
  ConsumerState<WatchPage> createState() => _WatchPageState();
}

class _WatchPageState extends ConsumerState<WatchPage> {
  YtWatchInfo? _info;
  Object? _playError;
  bool _controlsVisible = true;
  Timer? _hideTimer;
  bool? _liked;
  bool? _subscribed;
  List<YtComment>? _comments;
  bool _commentsLoading = false;

  YtVideo get video => widget.video;

  @override
  void initState() {
    super.initState();
    _start();
  }

  @override
  void dispose() {
    _hideTimer?.cancel();
    super.dispose();
  }

  Future<void> _start() async {
    final host = ref.read(hostProvider);
    final settings = ref.read(settingsProvider);
    if (_playError != null && mounted) {
      setState(() => _playError = null);
    }
    await host.setBackground(settings.backgroundPlayback || settings.autoPip);
    ref.read(currentVideoProvider.notifier).set(video);
    try {
      // Cap de calidad de Ajustes («auto» = 1080).
      await host.play(
        video,
        maxHeight: int.tryParse(settings.preferredQuality) ?? 1080,
      );
    } catch (e) {
      if (mounted) setState(() => _playError = e);
    }
    _loadInfo();
    _scheduleHide();
  }

  Future<void> _loadInfo() async {
    try {
      final account = ref.read(accountProvider);
      final info = await ref
          .read(innerTubeProvider)
          .watch(video.id, auth: account?.connected == true);
      if (!mounted) return;
      setState(() {
        _info = info;
        _subscribed = info.subscribed;
      });
    } catch (_) {
      // La página sigue con los datos de la tarjeta.
    }
  }

  void _scheduleHide() {
    _hideTimer?.cancel();
    _hideTimer = Timer(const Duration(seconds: 3), () {
      if (mounted) setState(() => _controlsVisible = false);
    });
  }

  void _toggleControls() {
    setState(() => _controlsVisible = !_controlsVisible);
    if (_controlsVisible) _scheduleHide();
  }

  Future<void> _loadComments() async {
    final continuation = _info?.commentsContinuation;
    if (continuation == null || _comments != null || _commentsLoading) return;
    setState(() => _commentsLoading = true);
    try {
      final account = ref.read(accountProvider);
      final comments = await ref
          .read(innerTubeProvider)
          .comments(continuation, auth: account?.connected == true);
      if (!mounted) return;
      setState(() {
        _comments = comments;
        _commentsLoading = false;
      });
    } catch (_) {
      if (!mounted) return;
      setState(() {
        _comments = const [];
        _commentsLoading = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final playerState = ref.watch(playerStateProvider).value;
    final info = _info;
    final title = info?.title ?? video.title;
    final channelName = info?.channelName ?? video.channelName;
    final channelId = info?.channelId ?? video.channelId;
    final channelAvatar = info?.channelAvatar ?? video.channelAvatar;
    return Scaffold(
      backgroundColor: context.ytBackground,
      body: SafeArea(
        bottom: false,
        child: Column(
          children: [
            _PlayerArea(
              video: video,
              state: playerState,
              controlsVisible: _controlsVisible,
              // Error del intento o el que dejó el reproductor en
              // su estado (resolve/ExoPlayer), solo si es de este
              // video: el motivo exacto, no un genérico.
              playError: _playError ??
                  (playerState?.videoId == video.id
                      ? playerState?.error
                      : null),
              onTap: _toggleControls,
              onBack: () => Navigator.of(context).pop(),
              onRetry: _start,
            ),
            Expanded(
              child: ListView(
                padding: const EdgeInsets.only(bottom: 32),
                children: [
                  Padding(
                    padding: const EdgeInsets.fromLTRB(12, 12, 12, 0),
                    child: Text(
                      title,
                      style: const TextStyle(
                        fontSize: 18,
                        fontWeight: FontWeight.w700,
                        height: 1.3,
                      ),
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(12, 6, 12, 0),
                    child: Text(
                      [
                        if (info?.viewCountText != null) info!.viewCountText!,
                        if (info?.publishedText != null) info!.publishedText!,
                        if (playerState?.height != null)
                          '${playerState!.height}p',
                      ].join('  •  '),
                      style: TextStyle(
                        fontSize: 12.5,
                        color: context.ytSecondary,
                      ),
                    ),
                  ),
                  if (info?.description != null &&
                      info!.description!.isNotEmpty)
                    Padding(
                      padding: const EdgeInsets.fromLTRB(12, 8, 12, 0),
                      child: GestureDetector(
                        onTap: () => _showDescription(info.description!),
                        child: Text(
                          info.description!,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 13,
                            color: context.ytSecondary,
                          ),
                        ),
                      ),
                    ),
                  const SizedBox(height: 12),
                  Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 12),
                    child: Row(
                      children: [
                        GestureDetector(
                          onTap: channelId == null
                              ? null
                              : () => openChannel(
                                  context,
                                  channelId,
                                  name: channelName,
                                ),
                          child: Row(
                            children: [
                              ChannelAvatar(
                                url: channelAvatar,
                                name: channelName,
                                size: 36,
                              ),
                              const SizedBox(width: 10),
                              Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    channelName,
                                    style: const TextStyle(
                                      fontSize: 15,
                                      fontWeight: FontWeight.w600,
                                    ),
                                  ),
                                  if (info?.subscriberCountText != null)
                                    Text(
                                      info!.subscriberCountText!,
                                      style: TextStyle(
                                        fontSize: 12,
                                        color: context.ytSecondary,
                                      ),
                                    ),
                                ],
                              ),
                            ],
                          ),
                        ),
                        const Spacer(),
                        _SubscribeButton(
                          subscribed: _subscribed ?? false,
                          onTap: () => _toggleSubscribe(channelId),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 14),
                  _ActionsRow(
                    likeCount: info?.likeCountText,
                    liked: _liked,
                    onLike: () => _toggleLike(true),
                    onDislike: () => _toggleLike(false),
                    onShare: () async {
                      await Clipboard.setData(
                        ClipboardData(text: video.watchUrl),
                      );
                      if (context.mounted) {
                        ScaffoldMessenger.of(context).showSnackBar(
                          const SnackBar(content: Text('Enlace copiado')),
                        );
                      }
                    },
                    onDownload: () async {
                      await ref.read(hostProvider).startDownload(video);
                      if (context.mounted) {
                        ScaffoldMessenger.of(context).showSnackBar(
                          const SnackBar(
                            content: Text(
                              'Descargando a Películas/PocoyiTUBE…',
                            ),
                          ),
                        );
                      }
                    },
                    onSpeed: () => _showSpeedSheet(playerState),
                    onPip: () => ref.read(hostProvider).enterPip(),
                  ),
                  const SizedBox(height: 16),
                  _CommentsSection(
                    countText: info?.commentsCountText,
                    comments: _comments,
                    loading: _commentsLoading,
                    hasContinuation: info?.commentsContinuation != null,
                    onExpand: _loadComments,
                  ),
                  const SizedBox(height: 8),
                  if (info != null)
                    for (final related in info.related)
                      CompactVideoRow(
                        video: related,
                        onTap: () {
                          Navigator.of(context).pushReplacement(
                            MaterialPageRoute<void>(
                              builder: (_) => WatchPage(video: related),
                            ),
                          );
                        },
                        onMenu: () => showVideoMenu(context, ref, related),
                      ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }

  Future<void> _toggleLike(bool like) async {
    final account = ref.read(accountProvider);
    if (account?.connected != true) {
      _showLoginSnack('Inicia sesión para que tu opinión cuente');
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
    } catch (e) {
      _showLoginSnack('No se pudo registrar: $e');
    }
  }

  Future<void> _toggleSubscribe(String? channelId) async {
    if (channelId == null) return;
    final account = ref.read(accountProvider);
    if (account?.connected != true) {
      _showLoginSnack('Inicia sesión para suscribirte');
      return;
    }
    final innerTube = ref.read(innerTubeProvider);
    final was = _subscribed ?? false;
    setState(() => _subscribed = !was);
    try {
      if (was) {
        await innerTube.unsubscribe(channelId);
      } else {
        await innerTube.subscribe(channelId);
      }
    } catch (e) {
      setState(() => _subscribed = was);
      _showLoginSnack('No se pudo: $e');
    }
  }

  void _showLoginSnack(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
        .showSnackBar(SnackBar(content: Text(message)));
  }

  void _showDescription(String description) {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      isScrollControlled: true,
      builder: (sheetContext) => Padding(
        padding: const EdgeInsets.fromLTRB(12, 0, 12, 12),
        child: MornyeGlassPanel.overlay(
          radius: 28,
          child: SafeArea(
            top: false,
            child: ConstrainedBox(
              constraints: BoxConstraints(
                maxHeight: MediaQuery.sizeOf(sheetContext).height * 0.7,
              ),
              child: SingleChildScrollView(
                padding: const EdgeInsets.all(20),
                child: Text(
                  description,
                  style: const TextStyle(fontSize: 14, height: 1.45),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }

  void _showSpeedSheet(PlayerState? state) {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => Padding(
        padding: const EdgeInsets.fromLTRB(12, 0, 12, 12),
        child: MornyeGlassPanel.overlay(
          radius: 28,
          child: SafeArea(
            top: false,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                const Padding(
                  padding: EdgeInsets.all(16),
                  child: Text(
                    'Velocidad de reproducción',
                    style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
                  ),
                ),
                for (final speed in [
                  0.25,
                  0.5,
                  0.75,
                  1.0,
                  1.25,
                  1.5,
                  1.75,
                  2.0,
                ])
                  ListTile(
                    title: Text(speed == 1.0 ? 'Normal' : '${speed}x'),
                    trailing: (state?.speed ?? 1) == speed
                        ? Icon(Icons.check, color: sheetContext.ytText)
                        : null,
                    onTap: () {
                      ref.read(hostProvider).setSpeed(speed);
                      Navigator.of(sheetContext).pop();
                    },
                  ),
                const SizedBox(height: 8),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _PlayerArea extends ConsumerWidget {
  const _PlayerArea({
    required this.video,
    required this.state,
    required this.controlsVisible,
    required this.playError,
    required this.onTap,
    required this.onBack,
    required this.onRetry,
  });

  final YtVideo video;
  final PlayerState? state;
  final bool controlsVisible;
  final Object? playError;
  final VoidCallback onTap;
  final VoidCallback onBack;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final host = ref.read(hostProvider);
    final playing = state?.playing == true;
    final position = state?.positionMs ?? 0;
    final duration = state?.durationMs ?? 0;
    final buffered = state?.bufferedMs ?? 0;
    return AspectRatio(
      aspectRatio: 16 / 9,
      child: ColoredBox(
        color: Colors.black,
        child: Stack(
          fit: StackFit.expand,
          children: [
            const AndroidView(
              viewType: 'djfaraon.pocoyitube/video-view',
              creationParams: {'resizeMode': 'fit'},
              creationParamsCodec: StandardMessageCodec(),
            ),
            GestureDetector(
              behavior: HitTestBehavior.opaque,
              onTap: onTap,
              onDoubleTapDown: (details) {
                final width = MediaQuery.sizeOf(context).width;
                final delta = details.localPosition.dx < width / 2
                    ? -10000
                    : 10000;
                host.seekTo((position + delta).clamp(0, duration));
              },
              child: const SizedBox.expand(),
            ),
            if (state?.buffering == true && playError == null)
              const Center(
                child: CircularProgressIndicator(color: Colors.white),
              ),
            if (playError != null)
              Center(
                child: Padding(
                  padding: const EdgeInsets.all(24),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      const Icon(
                        Icons.error_outline,
                        color: Colors.white,
                        size: 40,
                      ),
                      const SizedBox(height: 12),
                      Text(
                        formatPlayError(playError!),
                        textAlign: TextAlign.center,
                        style: const TextStyle(color: Colors.white),
                      ),
                      const SizedBox(height: 12),
                      FilledButton(
                        onPressed: onRetry,
                        child: const Text('Reintentar'),
                      ),
                    ],
                  ),
                ),
              ),
            AnimatedOpacity(
              opacity: controlsVisible ? 1 : 0,
              duration: const Duration(milliseconds: 220),
              child: IgnorePointer(
                ignoring: !controlsVisible,
                child: Stack(
                  fit: StackFit.expand,
                  children: [
                    const DecoratedBox(
                      decoration: BoxDecoration(
                        gradient: LinearGradient(
                          begin: Alignment.topCenter,
                          end: Alignment.bottomCenter,
                          colors: [
                            Color(0x66000000),
                            Colors.transparent,
                            Colors.transparent,
                            Color(0x66000000),
                          ],
                          stops: [0, 0.25, 0.75, 1],
                        ),
                      ),
                    ),
                    Positioned(
                      top: 4,
                      left: 4,
                      child: IconButton(
                        onPressed: onBack,
                        icon: const Icon(
                          Icons.keyboard_arrow_down,
                          color: Colors.white,
                          size: 30,
                        ),
                      ),
                    ),
                    Positioned(
                      top: 4,
                      right: 4,
                      child: Row(
                        children: [
                          IconButton(
                            onPressed: () => host.enterPip(),
                            icon: const Icon(
                              Icons.picture_in_picture_alt,
                              color: Colors.white,
                            ),
                          ),
                          IconButton(
                            onPressed: () {
                              SystemChrome.setPreferredOrientations([
                                DeviceOrientation.landscapeLeft,
                                DeviceOrientation.landscapeRight,
                              ]);
                            },
                            icon: const Icon(
                              Icons.fullscreen,
                              color: Colors.white,
                            ),
                          ),
                        ],
                      ),
                    ),
                    Center(
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          IconButton(
                            onPressed: () => host.seekTo(
                              (position - 10000).clamp(0, duration),
                            ),
                            icon: const Icon(
                              Icons.replay_10,
                              color: Colors.white,
                              size: 36,
                            ),
                          ),
                          const SizedBox(width: 28),
                          GestureDetector(
                            onTap: () => playing ? host.pause() : host.resume(),
                            child: Container(
                              width: 64,
                              height: 64,
                              decoration: BoxDecoration(
                                color: Colors.black.withValues(alpha: 0.55),
                                shape: BoxShape.circle,
                              ),
                              child: Icon(
                                playing ? Icons.pause : Icons.play_arrow,
                                color: Colors.white,
                                size: 40,
                              ),
                            ),
                          ),
                          const SizedBox(width: 28),
                          IconButton(
                            onPressed: () => host.seekTo(
                              (position + 10000).clamp(0, duration),
                            ),
                            icon: const Icon(
                              Icons.forward_10,
                              color: Colors.white,
                              size: 36,
                            ),
                          ),
                        ],
                      ),
                    ),
                    Positioned(
                      left: 12,
                      right: 12,
                      bottom: 4,
                      child: Column(
                        children: [
                          Row(
                            children: [
                              Text(
                                '${formatDuration(position)} / ${formatDuration(duration)}',
                                style: const TextStyle(
                                  color: Colors.white,
                                  fontSize: 12,
                                ),
                              ),
                              const Spacer(),
                              if (state?.height != null)
                                Text(
                                  '${state!.height}p',
                                  style: const TextStyle(
                                    color: Colors.white,
                                    fontSize: 12,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                            ],
                          ),
                          SliderTheme(
                            data: SliderTheme.of(context).copyWith(
                              trackHeight: 3,
                              thumbShape: const RoundSliderThumbShape(
                                enabledThumbRadius: 6,
                              ),
                              overlayShape: const RoundSliderOverlayShape(
                                overlayRadius: 14,
                              ),
                              activeTrackColor: YtColors.red,
                              inactiveTrackColor: Colors.white.withValues(
                                alpha: 0.3,
                              ),
                              secondaryActiveTrackColor: Colors.white
                                  .withValues(alpha: 0.55),
                              thumbColor: YtColors.red,
                            ),
                            child: Slider(
                              value: duration > 0
                                  ? (position / duration).clamp(0, 1)
                                  : 0,
                              secondaryTrackValue: duration > 0
                                  ? (buffered / duration).clamp(0, 1)
                                  : 0,
                              onChanged: duration > 0
                                  ? (value) =>
                                        host.seekTo((value * duration).round())
                                  : null,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SubscribeButton extends StatelessWidget {
  const _SubscribeButton({required this.subscribed, required this.onTap});
  final bool subscribed;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return FilledButton(
      onPressed: onTap,
      style: FilledButton.styleFrom(
        backgroundColor: subscribed ? context.ytChip : context.ytText,
        foregroundColor: subscribed ? context.ytText : context.ytBackground,
        shape: const StadiumBorder(),
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 9),
        minimumSize: Size.zero,
        tapTargetSize: MaterialTapTargetSize.shrinkWrap,
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          if (subscribed) ...[
            const Icon(Icons.notifications_outlined, size: 18),
            const SizedBox(width: 6),
          ],
          Text(
            subscribed ? 'Suscrito' : 'Suscribirse',
            style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
          ),
        ],
      ),
    );
  }
}

class _ActionsRow extends StatelessWidget {
  const _ActionsRow({
    required this.likeCount,
    required this.liked,
    required this.onLike,
    required this.onDislike,
    required this.onShare,
    required this.onDownload,
    required this.onSpeed,
    required this.onPip,
  });

  final String? likeCount;
  final bool? liked;
  final VoidCallback onLike;
  final VoidCallback onDislike;
  final VoidCallback onShare;
  final VoidCallback onDownload;
  final VoidCallback onSpeed;
  final VoidCallback onPip;

  @override
  Widget build(BuildContext context) {
    Widget pill({required Widget child, required VoidCallback onTap}) {
      return GestureDetector(
        onTap: onTap,
        child: MornyeGlass.navigation(
          blurEnabled: true,
          radius: 20,
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 8),
            child: child,
          ),
        ),
      );
    }

    return SizedBox(
      height: 40,
      child: ListView(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 12),
        children: [
          MornyeGlass.navigation(
            blurEnabled: true,
            radius: 20,
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: [
                GestureDetector(
                  onTap: onLike,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(14, 8, 10, 8),
                    child: Row(
                      children: [
                        Icon(
                          liked == true
                              ? Icons.thumb_up
                              : Icons.thumb_up_outlined,
                          size: 20,
                          color: context.ytText,
                        ),
                        if (likeCount != null) ...[
                          const SizedBox(width: 6),
                          Text(
                            likeCount!,
                            style: const TextStyle(
                              fontSize: 14,
                              fontWeight: FontWeight.w500,
                            ),
                          ),
                        ],
                      ],
                    ),
                  ),
                ),
                Container(
                  width: 1,
                  height: 20,
                  color: context.ytSecondary.withValues(alpha: 0.4),
                ),
                GestureDetector(
                  onTap: onDislike,
                  child: Padding(
                    padding: const EdgeInsets.fromLTRB(10, 8, 14, 8),
                    child: Icon(
                      liked == false
                          ? Icons.thumb_down
                          : Icons.thumb_down_outlined,
                      size: 20,
                      color: context.ytText,
                    ),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          pill(
            onTap: onShare,
            child: Row(
              children: [
                Icon(Icons.share_outlined, size: 20, color: context.ytText),
                const SizedBox(width: 6),
                const Text(
                  'Compartir',
                  style: TextStyle(fontSize: 14, fontWeight: FontWeight.w500),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          pill(
            onTap: onDownload,
            child: Row(
              children: [
                Icon(Icons.download_outlined, size: 20, color: context.ytText),
                const SizedBox(width: 6),
                const Text(
                  'Descargar',
                  style: TextStyle(fontSize: 14, fontWeight: FontWeight.w500),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          pill(
            onTap: onSpeed,
            child: Row(
              children: [
                Icon(Icons.speed_outlined, size: 20, color: context.ytText),
                const SizedBox(width: 6),
                const Text(
                  'Velocidad',
                  style: TextStyle(fontSize: 14, fontWeight: FontWeight.w500),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          pill(
            onTap: onPip,
            child: Row(
              children: [
                Icon(
                  Icons.picture_in_picture_alt_outlined,
                  size: 20,
                  color: context.ytText,
                ),
                const SizedBox(width: 6),
                const Text(
                  'Miniatura',
                  style: TextStyle(fontSize: 14, fontWeight: FontWeight.w500),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _CommentsSection extends StatelessWidget {
  const _CommentsSection({
    required this.countText,
    required this.comments,
    required this.loading,
    required this.hasContinuation,
    required this.onExpand,
  });

  final String? countText;
  final List<YtComment>? comments;
  final bool loading;
  final bool hasContinuation;
  final VoidCallback onExpand;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12),
      child: MornyeGlass.navigation(
        blurEnabled: true,
        radius: 16,
        refracts: false,
        child: Padding(
          padding: const EdgeInsets.all(14),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              GestureDetector(
                onTap: onExpand,
                behavior: HitTestBehavior.opaque,
                child: Row(
                  children: [
                    Text(
                      countText ?? 'Comentarios',
                      style: const TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                    const Spacer(),
                    Icon(
                      comments == null
                          ? Icons.keyboard_arrow_down
                          : Icons.keyboard_arrow_up,
                      color: context.ytText,
                    ),
                  ],
                ),
              ),
              if (loading) ...[
                const SizedBox(height: 16),
                const Center(child: CircularProgressIndicator()),
              ] else if (comments != null) ...[
                const SizedBox(height: 12),
                if (comments!.isEmpty)
                  Text(
                    hasContinuation
                        ? 'YouTube no devolvió comentarios para este video.'
                        : 'Los comentarios están desactivados.',
                    style: TextStyle(color: context.ytSecondary),
                  )
                else
                  for (final comment in comments!.take(30))
                    Padding(
                      padding: const EdgeInsets.only(bottom: 16),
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
                                    if (comment.publishedText != null)
                                      comment.publishedText!,
                                  ].join('  •  '),
                                  style: TextStyle(
                                    fontSize: 12,
                                    color: context.ytSecondary,
                                  ),
                                ),
                                const SizedBox(height: 3),
                                Text(
                                  comment.text,
                                  style: const TextStyle(
                                    fontSize: 14,
                                    height: 1.35,
                                  ),
                                ),
                                if (comment.likeCountText != null &&
                                    comment.likeCountText!.isNotEmpty) ...[
                                  const SizedBox(height: 6),
                                  Row(
                                    children: [
                                      Icon(
                                        Icons.thumb_up_outlined,
                                        size: 15,
                                        color: context.ytSecondary,
                                      ),
                                      const SizedBox(width: 5),
                                      Text(
                                        comment.likeCountText!,
                                        style: TextStyle(
                                          fontSize: 12,
                                          color: context.ytSecondary,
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
                    ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}
