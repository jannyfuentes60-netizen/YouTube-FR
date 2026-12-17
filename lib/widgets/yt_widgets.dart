import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/material.dart';

import '../core/models.dart';
import '../core/yt_theme.dart';
import 'mornye_chrome.dart';
import 'mornye_glass_press.dart';

/// Logo PocoyiTUBE en la barra superior, en la posición y tamaño
/// del logo oficial: insignia roja redondeada con play + nombre.
class PocoyiLogo extends StatelessWidget {
  const PocoyiLogo({super.key, this.height = 20});
  final double height;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        Container(
          width: height * 1.45,
          height: height,
          decoration: BoxDecoration(
            color: YtColors.red,
            borderRadius: BorderRadius.circular(height * 0.28),
          ),
          child: Icon(
            Icons.play_arrow,
            color: Colors.white,
            size: height * 0.72,
          ),
        ),
        const SizedBox(width: 5),
        Text(
          'PocoyiTUBE',
          style: TextStyle(
            fontSize: height * 0.92,
            fontWeight: FontWeight.w700,
            letterSpacing: -0.8,
            color: context.ytText,
          ),
        ),
      ],
    );
  }
}

/// Icono de Shorts dibujado (la S de Shorts del oficial, en
/// silueta simple): se usa en barra inferior y estante.
class ShortsIcon extends StatelessWidget {
  const ShortsIcon({
    super.key,
    this.size = 24,
    this.color,
    this.filled = false,
  });
  final double size;
  final Color? color;
  final bool filled;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      size: Size(size, size),
      painter: _ShortsPainter(color ?? context.ytText, filled),
    );
  }
}

class _ShortsPainter extends CustomPainter {
  _ShortsPainter(this.color, this.filled);
  final Color color;
  final bool filled;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = color
      ..style = filled ? PaintingStyle.fill : PaintingStyle.stroke
      ..strokeWidth = size.width * 0.09
      ..strokeJoin = StrokeJoin.round;
    final w = size.width;
    final h = size.height;
    // Silueta tipo Shorts: dos lóbulos redondeados en diagonal.
    final path = Path()
      ..moveTo(w * 0.62, h * 0.06)
      ..cubicTo(w * 0.86, h * 0.06, w * 0.98, h * 0.20, w * 0.94, h * 0.38)
      ..cubicTo(w * 0.90, h * 0.54, w * 0.72, h * 0.60, w * 0.56, h * 0.62)
      ..cubicTo(w * 0.38, h * 0.64, w * 0.24, h * 0.72, w * 0.26, h * 0.84)
      ..cubicTo(w * 0.28, h * 0.96, w * 0.44, h * 1.0, w * 0.58, h * 0.96)
      ..lineTo(w * 0.40, h * 0.94)
      ..cubicTo(w * 0.14, h * 0.94, w * 0.02, h * 0.80, w * 0.06, h * 0.62)
      ..cubicTo(w * 0.10, h * 0.46, w * 0.28, h * 0.40, w * 0.44, h * 0.38)
      ..cubicTo(w * 0.62, h * 0.36, w * 0.76, h * 0.28, w * 0.74, h * 0.16)
      ..cubicTo(w * 0.72, h * 0.08, w * 0.66, h * 0.06, w * 0.62, h * 0.06)
      ..close();
    canvas.drawPath(path, paint);
    // Play interior.
    final play = Path()
      ..moveTo(w * 0.44, h * 0.36)
      ..lineTo(w * 0.66, h * 0.50)
      ..lineTo(w * 0.44, h * 0.64)
      ..close();
    canvas.drawPath(play, Paint()..color = filled ? Colors.transparent : color);
    if (!filled) {
      canvas.drawPath(play, Paint()..color = color);
    }
  }

  @override
  bool shouldRepaint(_ShortsPainter old) =>
      old.color != color || old.filled != filled;
}

/// Avatar circular de canal con caché a su tamaño (ligero en gama
/// baja, sin bajar calidad: se pide el doble de píxeles del hueco).
class ChannelAvatar extends StatelessWidget {
  const ChannelAvatar({super.key, this.url, this.name = '', this.size = 36});

  final String? url;
  final String name;
  final double size;

  @override
  Widget build(BuildContext context) {
    final placeholder = Container(
      width: size,
      height: size,
      decoration: BoxDecoration(color: context.ytChip, shape: BoxShape.circle),
      alignment: Alignment.center,
      child: Text(
        name.isNotEmpty ? name.characters.first.toUpperCase() : '?',
        style: TextStyle(
          fontSize: size * 0.42,
          fontWeight: FontWeight.w600,
          color: context.ytText,
        ),
      ),
    );
    if (url == null || url!.isEmpty) return placeholder;
    return ClipOval(
      child: CachedNetworkImage(
        imageUrl: url!,
        width: size,
        height: size,
        fit: BoxFit.cover,
        memCacheWidth: (size * 3).round(),
        placeholder: (_, _) => placeholder,
        errorWidget: (_, _, _) => placeholder,
      ),
    );
  }
}

/// Miniatura 16:9 real en buena calidad, con badge de duración
/// como el oficial (abajo a la derecha, negro translúcido).
class VideoThumbnail extends StatelessWidget {
  const VideoThumbnail({super.key, required this.video, this.borderRadius = 0});

  final YtVideo video;
  final double borderRadius;

  @override
  Widget build(BuildContext context) {
    final width = MediaQuery.sizeOf(context).width;
    return AspectRatio(
      aspectRatio: 16 / 9,
      child: ClipRRect(
        borderRadius: BorderRadius.circular(borderRadius),
        child: Stack(
          fit: StackFit.expand,
          children: [
            CachedNetworkImage(
              imageUrl: video.thumbnailUrl,
              fit: BoxFit.cover,
              memCacheWidth: (width * 2).round().clamp(360, 1280),
              placeholder: (_, _) => ColoredBox(color: context.ytChip),
              errorWidget: (_, _, _) => ColoredBox(
                color: context.ytChip,
                child: Icon(
                  Icons.play_circle_outline,
                  color: context.ytSecondary,
                  size: 40,
                ),
              ),
            ),
            if (video.isLive)
              Positioned(
                left: 8,
                bottom: 8,
                child: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 6,
                    vertical: 2,
                  ),
                  decoration: BoxDecoration(
                    color: YtColors.red,
                    borderRadius: BorderRadius.circular(4),
                  ),
                  child: const Text(
                    'EN VIVO',
                    style: TextStyle(
                      color: Colors.white,
                      fontSize: 11,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                ),
              )
            else if (video.durationText != null)
              Positioned(
                right: 8,
                bottom: 8,
                child: Container(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 4,
                    vertical: 2,
                  ),
                  decoration: BoxDecoration(
                    color: Colors.black.withValues(alpha: 0.8),
                    borderRadius: BorderRadius.circular(4),
                  ),
                  child: Text(
                    video.durationText!,
                    style: const TextStyle(
                      color: Colors.white,
                      fontSize: 12,
                      fontWeight: FontWeight.w500,
                    ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

/// Tarjeta del feed igual a la oficial: miniatura a todo el ancho,
/// avatar 36, título 16 a dos líneas, metadatos grises y kebab.
class VideoCard extends StatelessWidget {
  const VideoCard({
    super.key,
    required this.video,
    required this.onTap,
    this.onMenu,
    this.onChannelTap,
  });

  final YtVideo video;
  final VoidCallback onTap;
  final VoidCallback? onMenu;
  final VoidCallback? onChannelTap;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          VideoThumbnail(video: video),
          Padding(
            padding: const EdgeInsets.fromLTRB(12, 12, 4, 20),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                GestureDetector(
                  onTap: onChannelTap,
                  child: ChannelAvatar(
                    url: video.channelAvatar,
                    name: video.channelName,
                    size: 36,
                  ),
                ),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        video.title,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                      const SizedBox(height: 3),
                      Text(
                        video.metadataLine,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: TextStyle(
                          fontSize: 12.5,
                          color: context.ytSecondary,
                        ),
                      ),
                    ],
                  ),
                ),
                IconButton(
                  onPressed: onMenu,
                  icon: Icon(Icons.more_vert, color: context.ytText),
                  iconSize: 20,
                  visualDensity: VisualDensity.compact,
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// Fila compacta de relacionados (miniatura izquierda redondeada,
/// título y metadatos a la derecha), como en la página de video.
class CompactVideoRow extends StatelessWidget {
  const CompactVideoRow({
    super.key,
    required this.video,
    required this.onTap,
    this.onMenu,
  });

  final YtVideo video;
  final VoidCallback onTap;
  final VoidCallback? onMenu;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.fromLTRB(12, 6, 4, 6),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SizedBox(
              width: 168,
              child: VideoThumbnail(video: video, borderRadius: 12),
            ),
            const SizedBox(width: 12),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    video.title,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      fontSize: 14.5,
                      fontWeight: FontWeight.w500,
                      height: 1.25,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    video.metadataLine,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(fontSize: 12, color: context.ytSecondary),
                  ),
                ],
              ),
            ),
            IconButton(
              onPressed: onMenu,
              icon: Icon(Icons.more_vert, color: context.ytText),
              iconSize: 18,
              visualDensity: VisualDensity.compact,
            ),
          ],
        ),
      ),
    );
  }
}

/// Tarjeta de Short del estante (9:16 redondeada, título y vistas).
class ShortCard extends StatelessWidget {
  const ShortCard({super.key, required this.video, required this.onTap});
  final YtVideo video;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: SizedBox(
        width: 156,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            AspectRatio(
              aspectRatio: 9 / 16,
              child: ClipRRect(
                borderRadius: BorderRadius.circular(12),
                child: CachedNetworkImage(
                  imageUrl: video.thumbnailUrl,
                  fit: BoxFit.cover,
                  memCacheWidth: 420,
                  placeholder: (_, _) => ColoredBox(color: context.ytChip),
                  errorWidget: (_, _, _) => ColoredBox(color: context.ytChip),
                ),
              ),
            ),
            const SizedBox(height: 8),
            Text(
              video.title,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: const TextStyle(
                fontSize: 14,
                fontWeight: FontWeight.w500,
                height: 1.25,
              ),
            ),
            if (video.viewCountText != null)
              Text(
                video.viewCountText!,
                style: TextStyle(fontSize: 12, color: context.ytSecondary),
              ),
          ],
        ),
      ),
    );
  }
}

/// Estante de Shorts en Inicio, como el oficial.
class ShortsShelf extends StatelessWidget {
  const ShortsShelf({super.key, required this.shorts, required this.onTap});
  final List<YtVideo> shorts;
  final void Function(int index) onTap;

  @override
  Widget build(BuildContext context) {
    if (shorts.isEmpty) return const SizedBox.shrink();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.fromLTRB(12, 4, 12, 12),
          child: Row(
            children: [
              ShortsIcon(size: 24, color: YtColors.red, filled: true),
              const SizedBox(width: 8),
              Text(
                'Shorts',
                style: TextStyle(
                  fontSize: 18,
                  fontWeight: FontWeight.w700,
                  color: context.ytText,
                ),
              ),
            ],
          ),
        ),
        SizedBox(
          height: 156 * 16 / 9 + 64,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 12),
            itemCount: shorts.length,
            separatorBuilder: (_, _) => const SizedBox(width: 8),
            itemBuilder: (context, index) =>
                ShortCard(video: shorts[index], onTap: () => onTap(index)),
          ),
        ),
        const SizedBox(height: 16),
      ],
    );
  }
}

/// Chips de categorías en liquid glass (la fila del oficial, con
/// vidrio Mornye). El seleccionado se invierte como en YouTube.
class GlassChipsRow extends StatelessWidget {
  const GlassChipsRow({
    super.key,
    required this.chips,
    required this.selected,
    required this.onSelected,
  });

  final List<String> chips;
  final String selected;
  final ValueChanged<String> onSelected;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 48,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        itemCount: chips.length,
        separatorBuilder: (_, _) => const SizedBox(width: 8),
        itemBuilder: (context, index) {
          final chip = chips[index];
          final isSelected = chip == selected;
          return GestureDetector(
            onTap: () => onSelected(chip),
            child: MornyeGlassPress(
              radius: 10,
              child: MornyeGlass.navigation(
                blurEnabled: true,
                radius: 10,
                tintOpacity: isSelected ? 0.92 : null,
                tintColor: isSelected ? context.ytText : null,
                child: Padding(
                  padding: const EdgeInsets.symmetric(
                    horizontal: 12,
                    vertical: 6,
                  ),
                  child: Text(
                    chip,
                    style: TextStyle(
                      fontSize: 14,
                      fontWeight: FontWeight.w500,
                      color: isSelected ? context.ytBackground : context.ytText,
                    ),
                  ),
                ),
              ),
            ),
          );
        },
      ),
    );
  }
}

/// Botón circular de vidrio para la barra superior y controles.
class GlassIconButton extends StatelessWidget {
  const GlassIconButton({
    super.key,
    required this.icon,
    required this.onTap,
    this.tooltip,
    this.size = 40,
  });

  final Widget icon;
  final VoidCallback onTap;
  final String? tooltip;
  final double size;

  @override
  Widget build(BuildContext context) {
    final button = GestureDetector(
      onTap: onTap,
      child: MornyeGlassPress(
        radius: size / 2,
        child: MornyeGlass.navigation(
          blurEnabled: true,
          radius: size / 2,
          child: SizedBox(
            width: size,
            height: size,
            child: Center(child: icon),
          ),
        ),
      ),
    );
    return tooltip == null ? button : Tooltip(message: tooltip!, child: button);
  }
}

/// Estado vacío/error con la jerarquía del oficial (no una pantalla
/// chafa): icono, título, explicación y acción real.
class YtEmptyState extends StatelessWidget {
  const YtEmptyState({
    super.key,
    required this.icon,
    required this.title,
    required this.message,
    this.actionLabel,
    this.onAction,
  });

  final IconData icon;
  final String title;
  final String message;
  final String? actionLabel;
  final VoidCallback? onAction;

  @override
  Widget build(BuildContext context) {
    return Center(
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 40),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 72, color: context.ytSecondary),
            const SizedBox(height: 20),
            Text(
              title,
              textAlign: TextAlign.center,
              style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w600),
            ),
            const SizedBox(height: 8),
            Text(
              message,
              textAlign: TextAlign.center,
              style: TextStyle(fontSize: 14, color: context.ytSecondary),
            ),
            if (actionLabel != null && onAction != null) ...[
              const SizedBox(height: 20),
              FilledButton(
                onPressed: onAction,
                style: FilledButton.styleFrom(
                  backgroundColor: context.ytText,
                  foregroundColor: context.ytBackground,
                  shape: const StadiumBorder(),
                  padding: const EdgeInsets.symmetric(
                    horizontal: 20,
                    vertical: 10,
                  ),
                ),
                child: Text(actionLabel!),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
