import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/yt_theme.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';

/// Chips oficiales de Inicio. Tocar uno filtra de verdad: busca
/// esa categoría en YouTube general (resultados reales).
const homeChips = [
  'Todo',
  'Música',
  'Videojuegos',
  'Noticias',
  'En vivo',
  'Podcasts',
  'Deportes',
  'Cocina',
  'Comedia',
  'Tecnología',
  'Películas',
  'Aprendizaje',
];

/// Título grande iOS que colapsa continuo con el scroll: el mismo
/// texto sube y se hace chiquito hasta acomodarse arriba, sin
/// aparecer de golpe. Escucha el ScrollController de la lista.
class CollapsingLargeTitle extends StatelessWidget {
  const CollapsingLargeTitle({
    super.key,
    required this.title,
    required this.controller,
  });
  final String title;
  final ScrollController controller;

  @override
  Widget build(BuildContext context) {
    return AnimatedBuilder(
      animation: controller,
      builder: (context, _) {
        final offset = controller.hasClients ? controller.offset : 0.0;
        final t = (offset / 64).clamp(0.0, 1.0);
        final fontSize = 34 - 15 * t;
        return Padding(
          padding: EdgeInsets.fromLTRB(20, 6 - 2 * t, 20, 4 - 2 * t),
          child: Align(
            alignment: Alignment.centerLeft,
            child: Text(
              title,
              style: TextStyle(
                fontSize: fontSize,
                fontWeight: FontWeight.w800,
                letterSpacing: -0.6 + 0.3 * t,
                height: 1.05,
              ),
            ),
          ),
        );
      },
    );
  }
}

class HomePage extends ConsumerStatefulWidget {
  const HomePage({super.key, required this.onLogin, this.onFirstLoadDone});
  final VoidCallback onLogin;

  /// Avisa una sola vez cuando la primera carga termina, bien o
  /// mal: es la señal para retirar la pantalla de carga de
  /// apertura. Inicio carga en segundo plano detrás de ella.
  final VoidCallback? onFirstLoadDone;

  @override
  ConsumerState<HomePage> createState() => _HomePageState();
}

class _HomePageState extends ConsumerState<HomePage>
    with AutomaticKeepAliveClientMixin {
  String _chip = 'Todo';
  YtPage? _page;
  Object? _error;
  bool _loading = true;
  bool _loadingMore = false;
  bool _firstLoadReported = false;
  final _scroll = ScrollController();

  @override
  bool get wantKeepAlive => true;

  @override
  void initState() {
    super.initState();
    _scroll.addListener(_onScroll);
    // Tras el primer frame: pintar la pantalla de carga primero,
    // la red después. Nada pesado antes de pintar.
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) _load();
    });
  }

  void _reportFirstLoad() {
    if (_firstLoadReported) return;
    _firstLoadReported = true;
    widget.onFirstLoadDone?.call();
  }

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  void _onScroll() {
    if (_scroll.position.pixels > _scroll.position.maxScrollExtent - 1200) {
      _loadMore();
    }
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final account = ref.read(accountProvider);
      final innerTube = ref.read(innerTubeProvider);
      YtPage page;
      if (_chip == 'Todo') {
        page = await innerTube.home(auth: account?.connected == true);
        if (page.isEmpty && account?.connected != true) {
          // Anónimo, YouTube a veces no suelta el feed (verificado
          // desde IP de datacenter). Respaldo real, no inventado:
          // tendencias por búsqueda amplia en español, y la UI lo
          // dice con el aviso de iniciar sesión para tu feed.
          page = await innerTube.search('videos populares hoy');
        }
      } else {
        page = await innerTube.search(
          _chip == 'En vivo' ? 'en vivo' : _chip.toLowerCase(),
          auth: account?.connected == true,
        );
      }
      if (!mounted) return;
      setState(() {
        _page = page;
        _loading = false;
      });
      _reportFirstLoad();
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e;
        _loading = false;
      });
      _reportFirstLoad();
    }
  }

  Future<void> _loadMore() async {
    final page = _page;
    if (page == null || page.continuation == null || _loadingMore) return;
    _loadingMore = true;
    try {
      final account = ref.read(accountProvider);
      final innerTube = ref.read(innerTubeProvider);
      final next = _chip == 'Todo'
          ? await innerTube.home(
              auth: account?.connected == true,
              continuation: page.continuation,
            )
          : await innerTube.search(
              _chip.toLowerCase(),
              continuation: page.continuation,
              auth: account?.connected == true,
            );
      if (!mounted) return;
      final seen = page.videos.map((v) => v.id).toSet();
      setState(() {
        _page = YtPage(
          videos: [...page.videos, ...next.videos.where((v) => seen.add(v.id))],
          shorts: page.shorts,
          channels: page.channels,
          chips: page.chips,
          continuation: next.continuation,
        );
      });
    } catch (_) {
      // La continuación falló: el feed que ya hay se queda.
    } finally {
      _loadingMore = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final account = ref.watch(accountProvider);
    final page = _page;
    return Column(
      children: [
        CollapsingLargeTitle(title: 'Inicio', controller: _scroll),
        GlassChipsRow(
          chips: homeChips,
          selected: _chip,
          onSelected: (chip) {
            if (chip == _chip) return;
            setState(() => _chip = chip);
            _load();
          },
        ),
        Expanded(
          child: _loading && page == null
              ? const Center(child: CircularProgressIndicator())
              : _error != null && page == null
              ? YtEmptyState(
                  icon: Icons.cloud_off_outlined,
                  title: 'No se pudo cargar Inicio',
                  message: '$_error',
                  actionLabel: 'Reintentar',
                  onAction: _load,
                )
              : RefreshIndicator(
                  onRefresh: _load,
                  color: context.ytText,
                  child: ListView.builder(
                    controller: _scroll,
                    physics: const AlwaysScrollableScrollPhysics(),
                    padding: const EdgeInsets.only(bottom: 110),
                    itemCount: _itemCount(page),
                    itemBuilder: (context, index) =>
                        _item(context, page!, index, account),
                  ),
                ),
        ),
      ],
    );
  }

  int _itemCount(YtPage? page) {
    if (page == null) return 0;
    // Aviso de sesión (solo sin cuenta) + videos + estante Shorts
    // tras el segundo video, como el oficial.
    return page.videos.length + (page.shorts.isNotEmpty ? 1 : 0) + 1;
  }

  Widget _item(
    BuildContext context,
    YtPage page,
    int index,
    YtAccount? account,
  ) {
    if (index == 0) {
      if (account?.connected == true) return const SizedBox.shrink();
      return Padding(
        padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
        child: Row(
          children: [
            Expanded(
              child: Text(
                'Inicia sesión para ver tu feed de YouTube',
                style: TextStyle(fontSize: 14, color: context.ytSecondary),
              ),
            ),
            TextButton(
              onPressed: widget.onLogin,
              child: const Text('Iniciar sesión'),
            ),
          ],
        ),
      );
    }
    final videoIndex = index - 1;
    final shelfAt = page.shorts.isNotEmpty ? 2 : -1;
    if (videoIndex == shelfAt) {
      return ShortsShelf(
        shorts: page.shorts,
        onTap: (i) => openShorts(context, page.shorts, i),
      );
    }
    final adjusted = videoIndex > shelfAt && shelfAt >= 0
        ? videoIndex - 1
        : videoIndex;
    if (adjusted >= page.videos.length) {
      return const Padding(
        padding: EdgeInsets.all(24),
        child: Center(child: CircularProgressIndicator()),
      );
    }
    final video = page.videos[adjusted];
    return VideoCard(
      video: video,
      onTap: () => openWatch(context, video),
      onMenu: () => showVideoMenu(context, ref, video),
      onChannelTap: video.channelId == null
          ? null
          : () =>
                openChannel(context, video.channelId!, name: video.channelName),
    );
  }
}

class SubscriptionsPage extends ConsumerStatefulWidget {
  const SubscriptionsPage({super.key, required this.onLogin});
  final VoidCallback onLogin;

  @override
  ConsumerState<SubscriptionsPage> createState() => _SubscriptionsPageState();
}

class _SubscriptionsPageState extends ConsumerState<SubscriptionsPage>
    with AutomaticKeepAliveClientMixin {
  YtPage? _page;
  Object? _error;
  bool _loading = true;
  bool _loadingMore = false;
  final _scroll = ScrollController();

  @override
  bool get wantKeepAlive => true;

  @override
  void initState() {
    super.initState();
    _scroll.addListener(() {
      if (_scroll.position.pixels > _scroll.position.maxScrollExtent - 1200) {
        _loadMore();
      }
    });
    _load();
  }

  @override
  void dispose() {
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final page = await ref.read(innerTubeProvider).subscriptions();
      if (!mounted) return;
      setState(() {
        _page = page;
        _loading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e;
        _loading = false;
      });
    }
  }

  Future<void> _loadMore() async {
    final page = _page;
    if (page == null || page.continuation == null || _loadingMore) return;
    _loadingMore = true;
    try {
      final next = await ref
          .read(innerTubeProvider)
          .subscriptions(continuation: page.continuation);
      if (!mounted) return;
      final seen = page.videos.map((v) => v.id).toSet();
      setState(() {
        _page = YtPage(
          videos: [...page.videos, ...next.videos.where((v) => seen.add(v.id))],
          shorts: page.shorts,
          channels: page.channels,
          continuation: next.continuation,
        );
      });
    } catch (_) {
    } finally {
      _loadingMore = false;
    }
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final account = ref.watch(accountProvider);
    if (account != null && !account.connected) {
      return YtEmptyState(
        icon: Icons.subscriptions_outlined,
        title: 'No te pierdas los videos nuevos',
        message:
            'Inicia sesión dentro de PocoyiTUBE para ver los videos de '
            'los canales a los que estás suscrito.',
        actionLabel: 'Iniciar sesión',
        onAction: widget.onLogin,
      );
    }
    final page = _page;
    if (_loading && page == null) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_error != null && page == null) {
      return YtEmptyState(
        icon: Icons.cloud_off_outlined,
        title: 'No se pudieron cargar tus suscripciones',
        message: '$_error',
        actionLabel: 'Reintentar',
        onAction: _load,
      );
    }
    if (page == null || page.isEmpty) {
      return YtEmptyState(
        icon: Icons.subscriptions_outlined,
        title: 'Aquí aparecerán tus suscripciones',
        message: 'Suscríbete a canales y sus videos nuevos saldrán aquí.',
        actionLabel: 'Actualizar',
        onAction: _load,
      );
    }
    return Column(
      children: [
        CollapsingLargeTitle(title: 'Suscripciones', controller: _scroll),
        Expanded(
          child: RefreshIndicator(
            onRefresh: _load,
            color: context.ytText,
            child: ListView.builder(
              controller: _scroll,
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.only(bottom: 110),
              itemCount: page.videos.length + 1,
              itemBuilder: (context, index) {
                if (index == 0) return ChannelRow(channels: page.channels);
                final video = page.videos[index - 1];
                return VideoCard(
                  video: video,
                  onTap: () => openWatch(context, video),
                  onMenu: () => showVideoMenu(context, ref, video),
                  onChannelTap: video.channelId == null
                      ? null
                      : () => openChannel(
                          context,
                          video.channelId!,
                          name: video.channelName,
                        ),
                );
              },
            ),
          ),
        ),
      ],
    );
  }
}
