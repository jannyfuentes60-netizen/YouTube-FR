import 'package:flutter/cupertino.dart';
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
import 'pocoyi_pressable.dart';
import 'yt_widgets.dart';

/// Transición de página iOS (deslizar desde la derecha con
/// parallax de la anterior) sobre la ruta estable de Mornye, que
/// no pierde el arranque de la animación en el primer frame caro.
SteadyPageRoute<void> _iosRoute(Widget page) {
  return SteadyPageRoute<void>(
    pageBuilder: (_, _, _) => page,
    transitionDuration: const Duration(milliseconds: 380),
    reverseTransitionDuration: const Duration(milliseconds: 320),
    transitionsBuilder: (context, animation, secondaryAnimation, child) {
      final curved = CurvedAnimation(
        parent: animation,
        curve: MornyeMotion.standardCurve,
        reverseCurve: Curves.easeInCubic,
      );
      return SlideTransition(
        position: Tween<Offset>(
          begin: const Offset(1, 0),
          end: Offset.zero,
        ).animate(curved),
        child: child,
      );
    },
  );
}

/// Ruta del reproductor como el oficial: la página de video SUBE
/// desde abajo (no desliza de lado ni corta seco) y al minimizar
/// baja igual, revelando la pantalla anterior detrás (opaque:
/// false) para que el arrastre hacia abajo siga el dedo 1:1 y se
/// vea Inicio detrás, igual que YouTube.
SteadyPageRoute<void> watchRoute(YtVideo video) {
  return SteadyPageRoute<void>(
    opaque: false,
    pageBuilder: (_, _, _) => WatchPage(video: video),
    transitionDuration: const Duration(milliseconds: 460),
    reverseTransitionDuration: const Duration(milliseconds: 380),
    transitionsBuilder: (context, animation, secondaryAnimation, child) {
      final curved = CurvedAnimation(
        parent: animation,
        curve: MornyeMotion.standardCurve,
        reverseCurve: Curves.easeInCubic,
      );
      return SlideTransition(
        position: Tween<Offset>(
          begin: const Offset(0, 1),
          end: Offset.zero,
        ).animate(curved),
        child: child,
      );
    },
  );
}

void openWatch(BuildContext context, YtVideo video) {
  Navigator.of(context).push(watchRoute(video));
}

/// Video relacionado desde Watch: reemplaza con la misma subida
/// desde abajo, como el oficial al picar un siguiente.
void openWatchReplacement(BuildContext context, YtVideo video) {
  Navigator.of(context).pushReplacement(watchRoute(video));
}

void openShorts(BuildContext context, List<YtVideo> shorts, int index) {
  // Shorts entra como hoja a pantalla completa iOS: sube desde
  // abajo con resorte, no desliza de lado como una página.
  Navigator.of(context).push(
    SteadyPageRoute<void>(
      pageBuilder: (_, _, _) => ShortsPage(shorts: shorts, initialIndex: index),
      transitionDuration: const Duration(milliseconds: 420),
      reverseTransitionDuration: const Duration(milliseconds: 300),
      transitionsBuilder: (context, animation, secondaryAnimation, child) {
        final curved = CurvedAnimation(
          parent: animation,
          curve: MornyeMotion.standardCurve,
          reverseCurve: Curves.easeInCubic,
        );
        return SlideTransition(
          position: Tween<Offset>(
            begin: const Offset(0, 1),
            end: Offset.zero,
          ).animate(curved),
          child: child,
        );
      },
    ),
  );
}

void openChannel(BuildContext context, String channelId, {String? name}) {
  Navigator.of(context)
      .push(_iosRoute(ChannelPage(channelId: channelId, name: name)));
}

/// Hoja de acciones del video (elipsis), flotante de vidrio Mornye
/// real con radio de hoja 34 y grabber, como una hoja iOS 26: el
/// video arriba (miniatura + título) y las acciones reales en
/// filas con press de resorte. Nada de botones muertos.
void showVideoMenu(BuildContext context, WidgetRef ref, YtVideo video) {
  showModalBottomSheet<void>(
    context: context,
    backgroundColor: Colors.transparent,
    isScrollControlled: true,
    builder: (sheetContext) {
      return Padding(
        padding: const EdgeInsets.fromLTRB(12, 0, 12, 12),
        child: MornyeGlassPanel.overlay(
          radius: IosDesign.sheetRadius,
          child: SafeArea(
            top: false,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                const SizedBox(height: 10),
                Container(
                  width: 40,
                  height: 5,
                  decoration: BoxDecoration(
                    color: sheetContext.ytSecondary.withValues(alpha: 0.55),
                    borderRadius: BorderRadius.circular(3),
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(18, 16, 18, 14),
                  child: Row(
                    children: [
                      SizedBox(
                        width: 104,
                        child: VideoThumbnail(video: video, borderRadius: 12),
                      ),
                      const SizedBox(width: 14),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              video.title,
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
                              video.metadataLine,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                fontSize: 13.5,
                                color: sheetContext.ytSecondary,
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                Divider(
                  height: 0.5,
                  indent: 18,
                  endIndent: 18,
                  color: sheetContext.ytText.withValues(alpha: 0.12),
                ),
                _MenuRow(
                  icon: CupertinoIcons.arrow_down_circle,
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
                  icon: CupertinoIcons.share,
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
                    icon: CupertinoIcons.person_crop_circle,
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
                const SizedBox(height: 10),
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
    return PocoyiPressable(
      onTap: onTap,
      pressedScale: 0.99,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 14),
        child: Row(
          children: [
            Icon(icon, size: 25, color: context.ytText),
            const SizedBox(width: 14),
            Expanded(
              child: Text(
                label,
                style: const TextStyle(fontSize: 17, letterSpacing: -0.2),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// Fila de canales (Suscripciones): avatares grandes con nombre
/// debajo y press de resorte, aire iOS.
class ChannelRow extends StatelessWidget {
  const ChannelRow({super.key, required this.channels});
  final List<YtChannel> channels;

  @override
  Widget build(BuildContext context) {
    if (channels.isEmpty) return const SizedBox.shrink();
    return SizedBox(
      height: 104,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.fromLTRB(
          IosDesign.titleMargin,
          10,
          IosDesign.titleMargin,
          6,
        ),
        itemCount: channels.length,
        separatorBuilder: (_, _) => const SizedBox(width: 18),
        itemBuilder: (context, index) {
          final channel = channels[index];
          return PocoyiPressable(
            onTap: () => openChannel(context, channel.id, name: channel.name),
            pressedScale: 0.94,
            child: SizedBox(
              width: 68,
              child: Column(
                children: [
                  ChannelAvatar(
                    url: channel.avatar,
                    name: channel.name,
                    size: 60,
                  ),
                  const SizedBox(height: 7),
                  Text(
                    channel.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    textAlign: TextAlign.center,
                    style: const TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w500,
                      letterSpacing: -0.1,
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
}
