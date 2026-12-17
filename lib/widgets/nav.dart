import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/theme/mornye_motion.dart';
import '../core/yt_theme.dart';
import '../features/channel.dart';
import '../features/shorts.dart';
import '../features/watch.dart';
import 'mornye_chrome.dart';
import 'yt_widgets.dart';

void openWatch(BuildContext context, YtVideo video) {
  Navigator.of(context).push(
    SteadyPageRoute<void>(pageBuilder: (_, _, _) => WatchPage(video: video)),
  );
}

void openShorts(BuildContext context, List<YtVideo> shorts, int index) {
  Navigator.of(context).push(
    SteadyPageRoute<void>(
      pageBuilder: (_, _, _) => ShortsPage(shorts: shorts, initialIndex: index),
    ),
  );
}

void openChannel(BuildContext context, String channelId, {String? name}) {
  Navigator.of(context).push(
    SteadyPageRoute<void>(
      pageBuilder: (_, _, _) => ChannelPage(channelId: channelId, name: name),
    ),
  );
}

/// Hoja de acciones del video (kebab), en vidrio como BitChord,
/// con las acciones reales: descargar, compartir/copiar enlace,
/// ir al canal. Nada de botones muertos.
void showVideoMenu(BuildContext context, WidgetRef ref, YtVideo video) {
  showModalBottomSheet<void>(
    context: context,
    backgroundColor: Colors.transparent,
    isScrollControlled: true,
    builder: (sheetContext) {
      return Padding(
        padding: const EdgeInsets.fromLTRB(12, 0, 12, 12),
        child: MornyeGlassPanel.overlay(
          radius: 28,
          child: SafeArea(
            top: false,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                const SizedBox(height: 10),
                Container(
                  width: 36,
                  height: 4,
                  decoration: BoxDecoration(
                    color: sheetContext.ytSecondary.withValues(alpha: 0.5),
                    borderRadius: BorderRadius.circular(2),
                  ),
                ),
                const SizedBox(height: 8),
                _MenuRow(
                  icon: Icons.download_outlined,
                  label: 'Descargar',
                  onTap: () async {
                    Navigator.of(sheetContext).pop();
                    await ref.read(hostProvider).startDownload(video);
                    if (context.mounted) {
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(
                          content: Text('Descargando a Películas/PocoyiTUBE…'),
                        ),
                      );
                    }
                  },
                ),
                _MenuRow(
                  icon: Icons.share_outlined,
                  label: 'Compartir',
                  onTap: () async {
                    Navigator.of(sheetContext).pop();
                    await Clipboard.setData(
                      ClipboardData(text: video.watchUrl),
                    );
                    if (context.mounted) {
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(content: Text('Enlace copiado')),
                      );
                    }
                  },
                ),
                if (video.channelId != null)
                  _MenuRow(
                    icon: Icons.account_circle_outlined,
                    label: 'Ir al canal',
                    onTap: () {
                      Navigator.of(sheetContext).pop();
                      openChannel(
                        context,
                        video.channelId!,
                        name: video.channelName,
                      );
                    },
                  ),
                const SizedBox(height: 12),
              ],
            ),
          ),
        ),
      );
    },
  );
}

class _MenuRow extends StatelessWidget {
  const _MenuRow({
    required this.icon,
    required this.label,
    required this.onTap,
  });
  final IconData icon;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return ListTile(
      leading: Icon(icon, color: context.ytText),
      title: Text(label, style: const TextStyle(fontSize: 15)),
      onTap: onTap,
    );
  }
}

/// Fila de canales (Suscripciones), avatares con nombre debajo.
class ChannelRow extends StatelessWidget {
  const ChannelRow({super.key, required this.channels});
  final List<YtChannel> channels;

  @override
  Widget build(BuildContext context) {
    if (channels.isEmpty) return const SizedBox.shrink();
    return SizedBox(
      height: 96,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        itemCount: channels.length,
        separatorBuilder: (_, _) => const SizedBox(width: 16),
        itemBuilder: (context, index) {
          final channel = channels[index];
          return GestureDetector(
            onTap: () => openChannel(context, channel.id, name: channel.name),
            child: SizedBox(
              width: 64,
              child: Column(
                children: [
                  ChannelAvatar(
                    url: channel.avatar,
                    name: channel.name,
                    size: 56,
                  ),
                  const SizedBox(height: 6),
                  Text(
                    channel.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    textAlign: TextAlign.center,
                    style: const TextStyle(fontSize: 12),
                  ),
                ],
              ),
            ),
          );
        },
      ),
    );
  }
}
