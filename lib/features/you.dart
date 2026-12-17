import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/yt_theme.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';
import 'settings.dart';

/// Pestaña Tú, como la oficial: cuenta arriba, Historial,
/// Descargas y accesos. Sin cuenta, invita a iniciar sesión
/// dentro de la app.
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

  @override
  Widget build(BuildContext context) {
    super.build(context);
    final account = ref.watch(accountProvider);
    final progress = ref.watch(downloadProgressProvider);
    return RefreshIndicator(
      onRefresh: _load,
      color: context.ytText,
      child: ListView(
        physics: const AlwaysScrollableScrollPhysics(),
        padding: const EdgeInsets.only(bottom: 110),
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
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
                        account?.connected == true
                            ? (account?.name ?? 'Tu cuenta')
                            : 'Invitado',
                        style: const TextStyle(
                          fontSize: 22,
                          fontWeight: FontWeight.w700,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        account?.connected == true
                            ? (account?.handle ?? 'Cuenta de YouTube conectada')
                            : 'Inicia sesión para tu historial y suscripciones',
                        style: TextStyle(
                          fontSize: 13,
                          color: context.ytSecondary,
                        ),
                      ),
                      const SizedBox(height: 10),
                      FilledButton(
                        onPressed: account?.connected == true
                            ? () => Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => const SettingsPage(),
                                ),
                              )
                            : widget.onLogin,
                        style: FilledButton.styleFrom(
                          backgroundColor: context.ytChip,
                          foregroundColor: context.ytText,
                          shape: const StadiumBorder(),
                          padding: const EdgeInsets.symmetric(
                            horizontal: 16,
                            vertical: 8,
                          ),
                          minimumSize: Size.zero,
                          tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                        ),
                        child: Text(
                          account?.connected == true
                              ? 'Cuenta y ajustes'
                              : 'Iniciar sesión',
                          style: const TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          if (_history != null && _history!.videos.isNotEmpty) ...[
            _SectionTitle(
              title: 'Historial',
              onTap: () => _openVideoList('Historial', _history!.videos),
            ),
            SizedBox(
              height: 190,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 12),
                itemCount: _history!.videos.length,
                separatorBuilder: (_, _) => const SizedBox(width: 8),
                itemBuilder: (context, index) {
                  final video = _history!.videos[index];
                  return SizedBox(
                    width: 200,
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        GestureDetector(
                          onTap: () => openWatch(context, video),
                          child: VideoThumbnail(video: video, borderRadius: 12),
                        ),
                        const SizedBox(height: 8),
                        Text(
                          video.title,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            fontSize: 13.5,
                            fontWeight: FontWeight.w500,
                            height: 1.25,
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
                  );
                },
              ),
            ),
            const SizedBox(height: 16),
          ],
          _SectionTitle(title: 'Descargas'),
          if (_downloads.isEmpty && progress.isEmpty)
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 4, 16, 16),
              child: Text(
                'Los videos que descargues se guardan en '
                'Películas/PocoyiTUBE y aparecen aquí.',
                style: TextStyle(fontSize: 13.5, color: context.ytSecondary),
              ),
            ),
          for (final entry in progress.entries)
            ListTile(
              leading: const SizedBox(
                width: 48,
                height: 48,
                child: Center(child: CircularProgressIndicator()),
              ),
              title: const Text('Descargando…'),
              subtitle: LinearProgressIndicator(
                value: entry.value >= 0 ? entry.value : null,
                color: YtColors.red,
                backgroundColor: context.ytChip,
              ),
            ),
          for (final download in _downloads)
            ListTile(
              leading: ClipRRect(
                borderRadius: BorderRadius.circular(8),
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
              title: Text(
                download.title,
                maxLines: 2,
                overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 14.5),
              ),
              subtitle: Text(
                [
                  download.author,
                  if (download.height > 0) '${download.height}p',
                  '${(download.sizeBytes / 1024 / 1024).toStringAsFixed(1)} MB',
                ].where((part) => part.isNotEmpty).join(' • '),
              ),
              trailing: IconButton(
                icon: Icon(Icons.delete_outline, color: context.ytText),
                onPressed: () async {
                  await ref.read(hostProvider).deleteDownload(download.videoId);
                  _load();
                },
              ),
              onTap: () => openWatch(
                context,
                YtVideo(
                  id: download.videoId,
                  title: download.title,
                  channelName: download.author,
                  thumbnail: download.thumbnail,
                ),
              ),
            ),
          const SizedBox(height: 8),
          ListTile(
            leading: Icon(Icons.settings_outlined, color: context.ytText),
            title: const Text('Ajustes'),
            onTap: () => Navigator.of(context).push(
              MaterialPageRoute<void>(builder: (_) => const SettingsPage()),
            ),
          ),
        ],
      ),
    );
  }

  void _openVideoList(String title, List<YtVideo> videos) {
    Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (context) => Scaffold(
          appBar: AppBar(title: Text(title)),
          body: ListView.builder(
            itemCount: videos.length,
            itemBuilder: (context, index) => VideoCard(
              video: videos[index],
              onTap: () => openWatch(context, videos[index]),
            ),
          ),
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
      padding: const EdgeInsets.fromLTRB(16, 16, 8, 10),
      child: Row(
        children: [
          Text(
            title,
            style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700),
          ),
          const Spacer(),
          if (onTap != null)
            TextButton(onPressed: onTap, child: const Text('Ver todo')),
        ],
      ),
    );
  }
}
