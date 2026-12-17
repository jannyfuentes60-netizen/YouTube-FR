import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'core/app_providers.dart';
import 'core/host.dart';
import 'core/models.dart';
import 'core/settings.dart';
import 'core/theme/mornye_motion.dart';
import 'core/yt_theme.dart';
import 'features/feed.dart';
import 'features/search.dart';
import 'features/settings.dart';
import 'features/shorts.dart';
import 'features/you.dart';
import 'widgets/mornye_chrome.dart';
import 'widgets/nav.dart';
import 'widgets/pocoyi_loading.dart';
import 'widgets/yt_widgets.dart';

class PocoyiTubeApp extends ConsumerWidget {
  const PocoyiTubeApp({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settings = ref.watch(settingsProvider);
    return MaterialApp(
      title: 'PocoyiTUBE',
      debugShowCheckedModeBanner: false,
      theme: ytTheme(Brightness.light),
      darkTheme: ytTheme(Brightness.dark),
      themeMode: settings.themeMode,
      home: const AppShell(),
    );
  }
}

/// Shell con la estructura del YouTube oficial: barra superior con
/// logo/buscar, barra inferior Inicio/Shorts/Crear/Suscripciones/Tú
/// en liquid glass Mornye con pastilla deslizante, y mini
/// reproductor al salir de un video.
class AppShell extends ConsumerStatefulWidget {
  const AppShell({super.key});

  @override
  ConsumerState<AppShell> createState() => _AppShellState();
}

class _AppShellState extends ConsumerState<AppShell> {
  int _tab = 0;
  bool _inPip = false;

  /// Pestañas ya construidas. Arranque rápido de verdad: al abrir
  /// solo se construye Inicio; Shorts, Suscripciones y Tú nacen
  /// (y cargan su red) la primera vez que se entra, no antes del
  /// primer frame. Una vez construidas se quedan vivas en el
  /// IndexedStack, como antes.
  final _visitedTabs = <int>{0};

  /// Pantalla de carga de apertura (mensajes rotando) mientras
  /// Inicio hace su primera carga detrás. Se va en cuanto Inicio
  /// responde (o falla: el error con Reintentar queda visible),
  /// con un mínimo corto para que no parpadee y un tope de
  /// seguridad para que nunca tape la app.
  bool _booting = true;
  bool _bootVisible = true;
  final _bootClock = Stopwatch()..start();

  @override
  void initState() {
    super.initState();
    final host = ref.read(hostProvider);
    host.init();
    host.onSharedText = _handleSharedText;
    host.onPipChanged = (inPip) {
      if (mounted) setState(() => _inPip = inPip);
    };
    WidgetsBinding.instance.addPostFrameCallback((_) async {
      final shared = await host.sharedText();
      if (shared != null && shared.isNotEmpty) _handleSharedText(shared);
    });
    // Tope de seguridad de la pantalla de carga: pase lo que pase
    // con la red, a los 12 s se quita y se ve Inicio (o su error).
    Future<void>.delayed(const Duration(seconds: 12), _hideBoot);
  }

  void _hideBoot() {
    if (!mounted || !_booting) return;
    setState(() => _booting = false);
  }

  /// Inicio terminó su primera carga: fuera pantalla de carga,
  /// sin parpadeo si respondió casi al instante.
  void _onHomeReady() {
    final elapsed = _bootClock.elapsedMilliseconds;
    if (elapsed >= 650) {
      _hideBoot();
    } else {
      Future<void>.delayed(Duration(milliseconds: 650 - elapsed), _hideBoot);
    }
  }

  void _handleSharedText(String text) {
    final videoId = videoIdFromText(text);
    if (videoId == null || !mounted) return;
    final video = YtVideo(id: videoId, title: 'Video de YouTube');
    if (isShortsLink(text)) {
      openShorts(context, [video], 0);
    } else {
      openWatch(context, video);
    }
  }

  void _openSearch() {
    Navigator.of(
      context,
    ).push(SteadyPageRoute<void>(pageBuilder: (_, _, _) => const SearchPage()));
  }

  void _openLogin() => openLogin(context);

  @override
  Widget build(BuildContext context) {
    final account = ref.watch(accountProvider);
    final playerState = ref.watch(playerStateProvider).value;
    final currentVideo = ref.watch(currentVideoProvider);
    final showMiniPlayer =
        !_inPip &&
        currentVideo != null &&
        playerState?.videoId == currentVideo.id &&
        _tab != 1;
    return Stack(
      children: [
        Scaffold(
          backgroundColor: context.ytBackground,
          body: SafeArea(
            bottom: false,
            child: Column(
              children: [
                if (_tab != 1) _TopBar(onSearch: _openSearch),
                Expanded(
                  child: Stack(
                    children: [
                      IndexedStack(
                        index: _tab == 2 ? 0 : _tab,
                        children: [
                          HomePage(
                            onLogin: _openLogin,
                            onFirstLoadDone: _onHomeReady,
                          ),
                          if (_visitedTabs.contains(1))
                            const ShortsTab()
                          else
                            const SizedBox.shrink(),
                          const SizedBox.shrink(),
                          if (_visitedTabs.contains(3))
                            SubscriptionsPage(onLogin: _openLogin)
                          else
                            const SizedBox.shrink(),
                          if (_visitedTabs.contains(4))
                            YouPage(onLogin: _openLogin)
                          else
                            const SizedBox.shrink(),
                        ],
                      ),
                      Positioned(
                        left: 12,
                        right: 12,
                        bottom: 96,
                        child: Column(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            if (showMiniPlayer)
                              _MiniPlayer(
                                video: currentVideo,
                                state: playerState,
                                onTap: () => openWatch(context, currentVideo),
                                onClose: () {
                                  ref.read(hostProvider).stop();
                                  ref
                                      .read(currentVideoProvider.notifier)
                                      .set(null);
                                },
                              ),
                          ],
                        ),
                      ),
                      Positioned(
                        left: 20,
                        right: 20,
                        bottom: 12,
                        child: SafeArea(
                          top: false,
                          child: _BottomBar(
                            selectedIndex: _tab,
                            account: account,
                            onSelected: (index) {
                              if (index == 2) {
                                _showCreateSheet();
                                return;
                              }
                              setState(() {
                                _tab = index;
                                _visitedTabs.add(index);
                              });
                            },
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
        // Pantalla de carga de apertura, encima de todo el shell
        // mientras Inicio carga detrás. Al terminar se desvanece
        // y se retira del árbol (la lente deja de costar).
        if (_bootVisible)
          Positioned.fill(
            child: IgnorePointer(
              ignoring: !_booting,
              child: AnimatedOpacity(
                opacity: _booting ? 1 : 0,
                duration: const Duration(milliseconds: 350),
                curve: Curves.easeOutCubic,
                onEnd: () {
                  if (!_booting && mounted) {
                    setState(() => _bootVisible = false);
                  }
                },
                child: const PocoyiLoadingScreen(),
              ),
            ),
          ),
      ],
    );
  }

  /// Botón central de crear, en su forma y posición oficiales.
  /// Subir videos todavía no existe: no se finge. Lo que sí hace de
  /// verdad es abrir/descargar un video por enlace.
  void _showCreateSheet() {
    final controller = TextEditingController();
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      isScrollControlled: true,
      builder: (sheetContext) => Padding(
        padding: EdgeInsets.fromLTRB(
          12,
          0,
          12,
          12 + MediaQuery.viewInsetsOf(sheetContext).bottom,
        ),
        child: MornyeGlassPanel.overlay(
          radius: 28,
          child: SafeArea(
            top: false,
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text(
                    'Crear',
                    style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    'Subir videos llega en una próxima versión. Por '
                    'ahora puedes abrir o descargar un video pegando '
                    'su enlace.',
                    style: TextStyle(
                      fontSize: 13.5,
                      color: sheetContext.ytSecondary,
                    ),
                  ),
                  const SizedBox(height: 16),
                  TextField(
                    controller: controller,
                    decoration: InputDecoration(
                      hintText: 'Enlace de YouTube',
                      filled: true,
                      fillColor: sheetContext.ytChip,
                      border: OutlineInputBorder(
                        borderRadius: BorderRadius.circular(14),
                        borderSide: BorderSide.none,
                      ),
                    ),
                  ),
                  const SizedBox(height: 14),
                  Row(
                    children: [
                      Expanded(
                        child: FilledButton(
                          onPressed: () {
                            Navigator.of(sheetContext).pop();
                            _handleSharedText(controller.text);
                          },
                          style: FilledButton.styleFrom(
                            backgroundColor: sheetContext.ytText,
                            foregroundColor: sheetContext.ytBackground,
                            shape: const StadiumBorder(),
                          ),
                          child: const Text('Abrir video'),
                        ),
                      ),
                      const SizedBox(width: 10),
                      Expanded(
                        child: OutlinedButton(
                          onPressed: () async {
                            final videoId = videoIdFromText(controller.text);
                            Navigator.of(sheetContext).pop();
                            if (videoId == null) return;
                            await ref
                                .read(hostProvider)
                                .startDownload(
                                  YtVideo(id: videoId, title: 'Video $videoId'),
                                );
                            if (mounted) {
                              ScaffoldMessenger.of(context).showSnackBar(
                                const SnackBar(
                                  content: Text(
                                    'Descargando a Películas/PocoyiTUBE…',
                                  ),
                                ),
                              );
                            }
                          },
                          style: OutlinedButton.styleFrom(
                            shape: const StadiumBorder(),
                          ),
                          child: const Text('Descargar'),
                        ),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _TopBar extends StatelessWidget {
  const _TopBar({required this.onSearch});
  final VoidCallback onSearch;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 56,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16),
        child: Row(
          children: [
            const PocoyiLogo(),
            const Spacer(),
            GlassIconButton(
              tooltip: 'Buscar',
              onTap: onSearch,
              icon: Icon(Icons.search, color: context.ytText, size: 24),
            ),
          ],
        ),
      ),
    );
  }
}

class _BottomBar extends ConsumerWidget {
  const _BottomBar({
    required this.selectedIndex,
    required this.account,
    required this.onSelected,
  });

  final int selectedIndex;
  final YtAccount? account;
  final ValueChanged<int> onSelected;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final textColor = context.ytText;
    Widget destination({
      required int index,
      required Widget icon,
      required Widget activeIcon,
      required String label,
    }) {
      final selected = selectedIndex == index;
      return Expanded(
        child: GestureDetector(
          behavior: HitTestBehavior.opaque,
          onTap: () => onSelected(index),
          child: Padding(
            padding: const EdgeInsets.symmetric(vertical: 7),
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                selected ? activeIcon : icon,
                const SizedBox(height: 2),
                Text(
                  label,
                  maxLines: 1,
                  style: TextStyle(
                    fontSize: 10,
                    fontWeight: selected ? FontWeight.w700 : FontWeight.w500,
                    color: textColor,
                  ),
                ),
              ],
            ),
          ),
        ),
      );
    }

    return MornyeGlass.navigation(
      blurEnabled: true,
      radius: 32,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 4),
        child: Stack(
          children: [
            // Pastilla deslizante 3D de Mornye detrás del destino
            // activo (sin el botón central de crear).
            if (selectedIndex != 2)
              Positioned.fill(
                child: AnimatedAlign(
                  duration: const Duration(milliseconds: 420),
                  curve: Curves.easeOutCubic,
                  alignment: Alignment(-1 + (selectedIndex / 4) * 2, 0),
                  child: FractionallySizedBox(
                    widthFactor: 0.2,
                    heightFactor: 1,
                    child: Padding(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 4,
                        vertical: 2,
                      ),
                      child: MornyeGlass.navigation(
                        blurEnabled: true,
                        radius: 26,
                        tintOpacity: context.isDark ? 0.22 : 0.35,
                        child: const SizedBox.expand(),
                      ),
                    ),
                  ),
                ),
              ),
            Row(
              children: [
                destination(
                  index: 0,
                  icon: Icon(Icons.home_outlined, color: textColor, size: 26),
                  activeIcon: Icon(Icons.home, color: textColor, size: 26),
                  label: 'Inicio',
                ),
                destination(
                  index: 1,
                  icon: ShortsIcon(size: 26, color: textColor),
                  activeIcon: ShortsIcon(
                    size: 26,
                    color: textColor,
                    filled: true,
                  ),
                  label: 'Shorts',
                ),
                Expanded(
                  child: GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: () => onSelected(2),
                    child: Padding(
                      padding: const EdgeInsets.symmetric(vertical: 7),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Container(
                            width: 40,
                            height: 28,
                            decoration: BoxDecoration(
                              border: Border.all(color: textColor, width: 1.6),
                              borderRadius: BorderRadius.circular(9),
                            ),
                            child: Icon(Icons.add, color: textColor, size: 20),
                          ),
                          const SizedBox(height: 2),
                          const Text('', style: TextStyle(fontSize: 10)),
                        ],
                      ),
                    ),
                  ),
                ),
                destination(
                  index: 3,
                  icon: Icon(
                    Icons.subscriptions_outlined,
                    color: textColor,
                    size: 26,
                  ),
                  activeIcon: Icon(
                    Icons.subscriptions,
                    color: textColor,
                    size: 26,
                  ),
                  label: 'Suscripciones',
                ),
                destination(
                  index: 4,
                  icon: account?.connected == true
                      ? ChannelAvatar(
                          url: account?.photoUrl,
                          name: account?.name ?? '',
                          size: 26,
                        )
                      : Icon(
                          Icons.account_circle_outlined,
                          color: textColor,
                          size: 26,
                        ),
                  activeIcon: account?.connected == true
                      ? ChannelAvatar(
                          url: account?.photoUrl,
                          name: account?.name ?? '',
                          size: 26,
                        )
                      : Icon(Icons.account_circle, color: textColor, size: 26),
                  label: 'Tú',
                ),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

class _MiniPlayer extends ConsumerWidget {
  const _MiniPlayer({
    required this.video,
    required this.state,
    required this.onTap,
    required this.onClose,
  });

  final YtVideo video;
  final PlayerState? state;
  final VoidCallback onTap;
  final VoidCallback onClose;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final host = ref.read(hostProvider);
    final playing = state?.playing == true;
    return MornyeGlassPanel.overlay(
      radius: 18,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(18),
        child: Padding(
          padding: const EdgeInsets.all(8),
          child: Row(
            children: [
              ClipRRect(
                borderRadius: BorderRadius.circular(10),
                child: SizedBox(
                  width: 96,
                  height: 54,
                  child: Image.network(
                    video.thumbnailUrl,
                    fit: BoxFit.cover,
                    errorBuilder: (_, _, _) =>
                        ColoredBox(color: context.ytChip),
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      video.title,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        fontSize: 13.5,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                    Text(
                      video.channelName,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                      style: TextStyle(
                        fontSize: 12,
                        color: context.ytSecondary,
                      ),
                    ),
                  ],
                ),
              ),
              IconButton(
                onPressed: () => playing ? host.pause() : host.resume(),
                icon: Icon(
                  playing ? Icons.pause : Icons.play_arrow,
                  color: context.ytText,
                ),
              ),
              IconButton(
                onPressed: onClose,
                icon: Icon(Icons.close, color: context.ytText),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
