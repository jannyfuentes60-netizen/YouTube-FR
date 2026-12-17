import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/yt_theme.dart';
import '../widgets/nav.dart';
import '../widgets/pocoyi_pressable.dart';
import '../widgets/yt_widgets.dart';
import 'settings.dart';

/// Pestaña Tú súper iOS: título grande que colapsa con el scroll,
/// engrane de vidrio flotante, tarjeta de cuenta agrupada,
/// Historial en estante, Descargas en grupo iOS y Ajustes con
/// cuadrito de color. Sin cuenta, invita a iniciar sesión dentro
/// de la app.
class YouPage extends ConsumerStatefulWidget {
  const YouPage({super.key, required this.onLogin});
  final VoidCallback onLogin;

  @override
  ConsumerState<YouPage> createState() => _YouPageState();
}

class _YouPageState extends ConsumerState<YouPage>
    with AutomaticKeepAliveClientMixin {
  List<DownloadedVideo> _downloads = const [];
  YtPage? _history;

  @override
  bool get wantKeepAlive => true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final downloads = await ref.read(hostProvider).downloads();
    if (mounted) setState(() => _downloads = downloads);
    final account = ref.read(accountProvider);
    if (account?.connected == true) {
      try {
        final history = await ref.read(innerTubeProvider).history();
        if (mounted) setState(() => _history = history);
      } catch (_) {}
    }
  }

  void _openSettings() {
    Navigator.of(context)
        .push(MaterialPageRoute<void>(builder: (_) => const SettingsPage()));
  }

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final account = ref.watch(accountProvider);
    final progress = ref.watch(downloadProgressProvider);
    final connected = account?.connected == true;
    return RefreshIndicator(
      onRefresh: _load,
      color: context.ytText,
      child: CustomScrollView(
        physics: const AlwaysScrollableScrollPhysics(),
        slivers: [
          IosCollapsingHeaderSliver(
            title: 'Tú',
            trailing: GlassIconButton(
              tooltip: 'Ajustes',
              onTap: _openSettings,
              icon: Icon(
                CupertinoIcons.gear_alt,
                size: 23,
                color: context.ytText,
              ),
            ),
          ),
          SliverToBoxAdapter(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(
                IosDesign.pageMargin,
                8,
                IosDesign.pageMargin,
                0,
              ),
              child: Material(
                color: context.ytCard,
                shape: RoundedSuperellipseBorder(
                  borderRadius: BorderRadius.circular(IosDesign.groupRadius),
                ),
                clipBehavior: Clip.antiAlias,
                child: Padding(
                  padding: const EdgeInsets.all(18),
                  child: Row(
                    children: [
                      ChannelAvatar(
                        url: account?.photoUrl,
                        name: account?.name ?? '',
                        size: 72,
                      ),
                      const SizedBox(width: 16),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              connected
                                  ? (account?.name ?? 'Tu cuenta')
                                  : 'Invitado',
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: const TextStyle(
                                fontSize: 23,
                                fontWeight: FontWeight.w700,
                                letterSpacing: -0.5,
                                height: 1.15,
                              ),
                            ),
                            const SizedBox(height: 3),
                            Text(
                              connected
                                  ? (account?.handle ??
                                        'Cuenta de YouTube conectada')
                                  : 'Inicia sesión para tu historial y '
                                        'suscripciones',
                              style: TextStyle(
                                fontSize: 14.5,
                                height: 1.3,
                                color: context.ytSecondary,
                              ),
                            ),
                            const SizedBox(height: 14),
                            IosPillButton(
                              label: connected
                                  ? 'Cuenta y ajustes'
                                  : 'Iniciar sesión',
                              icon: connected
                                  ? CupertinoIcons.person_crop_circle
                                  : CupertinoIcons.arrow_right_circle,
                              filled: !connected,
                              onTap: connected ? _openSettings : widget.onLogin,
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ),
          if (_history != null && _history!.videos.isNotEmpty) ...[
            SliverToBoxAdapter(
              child: _SectionTitle(
                title: 'Historial',
                onTap: () => _openVideoList('Historial', _history!.videos),
              ),
            ),
            SliverToBoxAdapter(child: _historyShelf(context)),
          ],
          SliverToBoxAdapter(
            child: IosGroup(
              title: 'Descargas',
              dividerIndent: 124,
              children: [
                if (_downloads.isEmpty && progress.isEmpty)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
                    child: Row(
                      children: [
                        const _TileIcon(
                          icon: CupertinoIcons.arrow_down_circle,
                          color: YtColors.systemGreen,
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Text(
                            'Los videos que descargues se guardan en '
                            'Películas/PocoyiTUBE y aparecen aquí.',
                            style: TextStyle(
                              fontSize: 15,
                              height: 1.35,
                              color: context.ytSecondary,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                for (final entry in progress.entries)
                  Padding(
                    padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
                    child: Row(
                      children: [
                        const SizedBox(
                          width: 96,
                          height: 54,
                          child: Center(child: CircularProgressIndicator()),
                        ),
                        const SizedBox(width: 12),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              const Text(
                                'Descargando…',
                                style: TextStyle(
                                  fontSize: 16,
                                  fontWeight: FontWeight.w600,
                                  letterSpacing: -0.2,
                                ),
                              ),
                              const SizedBox(height: 8),
                              ClipRRect(
                                borderRadius: BorderRadius.circular(3),
                                child: LinearProgressIndicator(
                                  value: entry.value >= 0 ? entry.value : null,
                                  minHeight: 5,
                                  color: YtColors.red,
                                  backgroundColor: context.ytChip,
                                ),
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                for (final download in _downloads)
                  _DownloadRow(
                    download: download,
                    onTap: () => openWatch(
                      context,
                      YtVideo(
                        id: download.videoId,
                        title: download.title,
                        channelName: download.author,
                        thumbnail: download.thumbnail,
                      ),
                    ),
                    onDelete: () async {
                      await ref
                          .read(hostProvider)
                          .deleteDownload(download.videoId);
                      _load();
                    },
                  ),
              ],
            ),
          ),
          SliverToBoxAdapter(
            child: IosGroup(
              title: 'General',
              children: [
                IosRow(
                  icon: CupertinoIcons.gear_alt_fill,
                  iconColor: YtColors.systemGray,
                  title: 'Ajustes',
                  onTap: _openSettings,
                ),
              ],
            ),
          ),
          const SliverToBoxAdapter(child: SizedBox(height: 120)),
        ],
      ),
    );
  }

  Widget _historyShelf(BuildContext context) {
    final videos = _history!.videos;
    return SizedBox(
      height: 210 * 9 / 16 + 62,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: IosDesign.pageMargin),
        itemCount: videos.length,
        separatorBuilder: (_, _) => const SizedBox(width: 14),
        itemBuilder: (context, index) {
          final video = videos[index];
          return PocoyiPressable(
            onTap: () => openWatch(context, video),
            pressedScale: 0.97,
            highlightAlpha: 0.05,
            borderRadius: BorderRadius.circular(18),
            child: SizedBox(
              width: 210,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  VideoThumbnail(video: video, borderRadius: 18),
                  const SizedBox(height: 9),
                  Text(
                    video.title,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      fontSize: 15,
                      fontWeight: FontWeight.w600,
                      letterSpacing: -0.2,
                      height: 1.25,
                    ),
                  ),
                  Text(
                    video.channelName,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 13.5,
                      color: context.ytSecondary,
                    ),
                  ),
                ],
              ),
            ),
          );
        },
      ),
    );
  }

  void _openVideoList(String title, List<YtVideo> videos) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (context) => Scaffold(
          backgroundColor: context.ytBackground,
          body: SafeArea(
            bottom: false,
            child: CustomScrollView(
              slivers: [
                IosCollapsingHeaderSliver(title: title, showBack: true),
                SliverList.builder(
                  itemCount: videos.length,
                  itemBuilder: (context, index) => VideoCard(
                    video: videos[index],
                    onTap: () => openWatch(context, videos[index]),
                  ),
                ),
                const SliverToBoxAdapter(child: SizedBox(height: 40)),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _TileIcon extends StatelessWidget {
  const _TileIcon({required this.icon, required this.color});
  final IconData icon;
  final Color color;

  @override
  Widget build(BuildContext context) {
    return ClipRSuperellipse(
      borderRadius: BorderRadius.circular(9),
      child: Container(
        width: 32,
        height: 32,
        color: color,
        child: Icon(icon, size: 19, color: Colors.white),
      ),
    );
  }
}

class _DownloadRow extends StatelessWidget {
  const _DownloadRow({
    required this.download,
    required this.onTap,
    required this.onDelete,
  });
  final DownloadedVideo download;
  final VoidCallback onTap;
  final VoidCallback onDelete;

  @override
  Widget build(BuildContext context) {
    return PocoyiPressable(
      onTap: onTap,
      pressedScale: 0.995,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 8, 12),
        child: Row(
          children: [
            ClipRSuperellipse(
              borderRadius: BorderRadius.circular(12),
              child: SizedBox(
                width: 96,
                height: 54,
                child: download.thumbnail == null
                    ? ColoredBox(color: context.ytChip)
                    : Image.network(
                        download.thumbnail!,
                        fit: BoxFit.cover,
                        errorBuilder: (_, _, _) =>
                            ColoredBox(color: context.ytChip),
                      ),
              ),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    download.title,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.w600,
                      letterSpacing: -0.2,
                      height: 1.25,
                    ),
                  ),
                  const SizedBox(height: 3),
                  Text(
                    [
                      download.author,
                      if (download.height > 0) '${download.height}p',
                      '${(download.sizeBytes / 1024 / 1024).toStringAsFixed(1)} MB',
                    ].where((part) => part.isNotEmpty).join(' • '),
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 13.5,
                      color: context.ytSecondary,
                    ),
                  ),
                ],
              ),
            ),
            IconButton(
              tooltip: 'Borrar descarga',
              icon: const Icon(
                CupertinoIcons.trash,
                size: 21,
                color: YtColors.systemRed,
              ),
              onPressed: onDelete,
            ),
          ],
        ),
      ),
    );
  }
}

class _SectionTitle extends StatelessWidget {
  const _SectionTitle({required this.title, this.onTap});
  final String title;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(IosDesign.titleMargin, 26, 12, 12),
      child: Row(
        children: [
          Text(
            title,
            style: IosDesign.sectionTitle.copyWith(color: context.ytText),
          ),
          const Spacer(),
          if (onTap != null)
            PocoyiPressable(
              onTap: onTap,
              pressedScale: 0.94,
              borderRadius: BorderRadius.circular(16),
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: 10,
                  vertical: 6,
                ),
                child: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      'Ver todo',
                      style: TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w600,
                        letterSpacing: -0.2,
                        color: context.ytSecondary,
                      ),
                    ),
                    Icon(
                      CupertinoIcons.forward,
                      size: 16,
                      color: context.ytSecondary,
                    ),
                  ],
                ),
              ),
            ),
        ],
      ),
    );
  }
}
