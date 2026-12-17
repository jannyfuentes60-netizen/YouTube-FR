import 'dart:ui' show lerpDouble;

import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';

import '../core/models.dart';
import '../core/theme/mornye_motion.dart';
import '../core/yt_theme.dart';
import 'mornye_chrome.dart';
import 'mornye_glass_press.dart';
import 'pocoyi_pressable.dart';

/// Piezas compartidas del lenguaje «súper iOS»: esquinas continuas
/// grandes (superelipse, no radio circular), tarjetas agrupadas
/// planas como iOS/Music, vidrio Mornye SOLO en superficies
/// flotantes (barras, chips, botones circulares, hojas) y press
/// con resorte en todo lo táctil. Nada de vidrio pintado: donde no
/// hay lente Mornye, la superficie es plana de sistema iOS, como
/// las tarjetas de Ajustes de Music.

/// Logo PocoyiTUBE: insignia roja squircle con play + nombre en
/// peso 800 apretado, como un logotipo iOS.
class PocoyiLogo extends StatelessWidget {
  const PocoyiLogo({super.key, this.height = 20});
  final double height;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        ClipRSuperellipse(
          borderRadius: BorderRadius.circular(height * 0.32),
          child: Container(
            width: height * 1.45,
            height: height,
            color: YtColors.red,
            child: Icon(
              Icons.play_arrow,
              color: Colors.white,
              size: height * 0.72,
            ),
          ),
        ),
        const SizedBox(width: 6),
        Text(
          'PocoyiTUBE',
          style: TextStyle(
            fontSize: height * 0.95,
            fontWeight: FontWeight.w800,
            letterSpacing: -0.8,
            color: context.ytText,
          ),
        ),
      ],
    );
  }
}

/// Icono de Shorts dibujado (la S de Shorts, silueta simple): se
/// usa en barra inferior y estante.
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
    canvas.drawPath(play, Paint()..color = color);
  }

  @override
  bool shouldRepaint(_ShortsPainter old) =>
      old.color != color || old.filled != filled;
}

/// Avatar circular de canal con caché a su tamaño (ligero en gama
/// baja, sin bajar calidad: se pide el triple de píxeles del hueco)
/// y hairline de sistema alrededor, como iOS.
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
          letterSpacing: -0.3,
          color: context.ytText,
        ),
      ),
    );
    final avatar = (url == null || url!.isEmpty)
        ? placeholder
        : ClipOval(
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
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        border: Border.all(
          color: context.ytText.withValues(alpha: 0.08),
          width: 0.5,
        ),
      ),
      child: avatar,
    );
  }
}

/// Miniatura 16:9 real en buena calidad, esquina continua cuando
/// lleva radio propio y badge de duración en cápsula (abajo a la
/// derecha), como el concepto iOS.
class VideoThumbnail extends StatelessWidget {
  const VideoThumbnail({super.key, required this.video, this.borderRadius = 0});

  final YtVideo video;
  final double borderRadius;

  @override
  Widget build(BuildContext context) {
    final width = MediaQuery.sizeOf(context).width;
    final content = Stack(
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
              CupertinoIcons.play_circle,
              color: context.ytSecondary,
              size: 40,
            ),
          ),
        ),
        if (video.isLive)
          Positioned(
            left: 10,
            bottom: 10,
            child: _ThumbBadge(
              label: 'EN VIVO',
              background: YtColors.red,
              foreground: Colors.white,
            ),
          )
        else if (video.durationText != null)
          Positioned(
            right: 10,
            bottom: 10,
            child: _ThumbBadge(
              label: video.durationText!,
              background: Colors.black.withValues(alpha: 0.72),
              foreground: Colors.white,
            ),
          ),
      ],
    );
    return AspectRatio(
      aspectRatio: 16 / 9,
      child: borderRadius <= 0
          ? content
          : ClipRSuperellipse(
              borderRadius: BorderRadius.circular(borderRadius),
              child: content,
            ),
    );
  }
}

class _ThumbBadge extends StatelessWidget {
  const _ThumbBadge({
    required this.label,
    required this.background,
    required this.foreground,
  });
  final String label;
  final Color background;
  final Color foreground;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 7, vertical: 3),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(7),
      ),
      child: Text(
        label,
        style: TextStyle(
          color: foreground,
          fontSize: 12,
          fontWeight: FontWeight.w600,
          letterSpacing: 0.1,
          fontFeatures: const [FontFeature.tabularFigures()],
        ),
      ),
    );
  }
}

/// Botón de tres puntos iOS: elipsis en círculo tonal, con press
/// de resorte. Sustituye al kebab Material en tarjetas y filas.
class IosMenuButton extends StatelessWidget {
  const IosMenuButton({super.key, required this.onTap, this.size = 32});
  final VoidCallback? onTap;
  final double size;

  @override
  Widget build(BuildContext context) {
    if (onTap == null) return SizedBox(width: size, height: size);
    return PocoyiPressable(
      onTap: onTap,
      pressedScale: 0.9,
      borderRadius: BorderRadius.circular(size / 2),
      child: Container(
        width: size,
        height: size,
        decoration: BoxDecoration(
          color: context.ytText.withValues(alpha: context.isDark ? 0.1 : 0.06),
          shape: BoxShape.circle,
        ),
        child: Icon(
          CupertinoIcons.ellipsis,
          size: size * 0.56,
          color: context.ytText,
        ),
      ),
    );
  }
}

/// Tarjeta de video iOS: tarjeta agrupada con esquina continua
/// grande sobre el fondo de sistema, miniatura a sangre en la
/// parte alta de la tarjeta, avatar 40, título 17 semibold
/// apretado, metadatos secundarios y elipsis en círculo. Press
/// con resorte en toda la tarjeta (visual: el tap lo lleva el
/// InkWell, el avatar y el menú ganan su propio gesto).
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
    final shape = RoundedSuperellipseBorder(
      borderRadius: BorderRadius.circular(IosDesign.cardRadius),
    );
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        IosDesign.pageMargin,
        6,
        IosDesign.pageMargin,
        6,
      ),
      child: PocoyiPressable(
        visualOnly: true,
        pressedScale: 0.99,
        highlightAlpha: 0.04,
        borderRadius: BorderRadius.circular(IosDesign.cardRadius),
        child: Material(
          color: context.ytCard,
          shape: shape,
          clipBehavior: Clip.antiAlias,
          child: InkWell(
            onTap: onTap,
            customBorder: shape,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                VideoThumbnail(video: video),
                Padding(
                  padding: const EdgeInsets.fromLTRB(14, 12, 12, 14),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      GestureDetector(
                        onTap: onChannelTap,
                        child: ChannelAvatar(
                          url: video.channelAvatar,
                          name: video.channelName,
                          size: 40,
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
                                fontSize: 13.5,
                                letterSpacing: -0.1,
                                color: context.ytSecondary,
                              ),
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(width: 8),
                      IosMenuButton(onTap: onMenu),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// Fila compacta de relacionados como tarjeta iOS: miniatura
/// continua a la izquierda, título semibold y metadatos.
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
    final shape = RoundedSuperellipseBorder(
      borderRadius: BorderRadius.circular(20),
    );
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        IosDesign.pageMargin,
        5,
        IosDesign.pageMargin,
        5,
      ),
      child: PocoyiPressable(
        visualOnly: true,
        pressedScale: 0.99,
        highlightAlpha: 0.04,
        borderRadius: BorderRadius.circular(20),
        child: Material(
          color: context.ytCard,
          shape: shape,
          clipBehavior: Clip.antiAlias,
          child: InkWell(
            onTap: onTap,
            customBorder: shape,
            child: Padding(
              padding: const EdgeInsets.all(10),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  SizedBox(
                    width: 148,
                    child: VideoThumbnail(
                      video: video,
                      borderRadius: IosDesign.thumbRadius - 2,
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
                          style: const TextStyle(
                            fontSize: 15.5,
                            fontWeight: FontWeight.w600,
                            letterSpacing: -0.2,
                            height: 1.25,
                          ),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          video.metadataLine,
                          maxLines: 2,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 13,
                            color: context.ytSecondary,
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(width: 6),
                  IosMenuButton(onTap: onMenu, size: 30),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// Tarjeta de Short del estante (9:16, esquina continua grande,
/// título semibold y vistas secundarias), con press de resorte.
class ShortCard extends StatelessWidget {
  const ShortCard({super.key, required this.video, required this.onTap});
  final YtVideo video;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return PocoyiPressable(
      onTap: onTap,
      pressedScale: 0.97,
      highlightAlpha: 0.05,
      borderRadius: BorderRadius.circular(20),
      child: SizedBox(
        width: 152,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            AspectRatio(
              aspectRatio: 9 / 16,
              child: ClipRSuperellipse(
                borderRadius: BorderRadius.circular(20),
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
                fontSize: 14.5,
                fontWeight: FontWeight.w600,
                letterSpacing: -0.2,
                height: 1.25,
              ),
            ),
            if (video.viewCountText != null)
              Text(
                video.viewCountText!,
                style: TextStyle(fontSize: 13, color: context.ytSecondary),
              ),
          ],
        ),
      ),
    );
  }
}

/// Estante de Shorts: título de sección iOS y fila con aire.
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
          padding: const EdgeInsets.fromLTRB(
            IosDesign.titleMargin,
            14,
            IosDesign.titleMargin,
            12,
          ),
          child: Row(
            children: [
              const ShortsIcon(size: 26, color: YtColors.red, filled: true),
              const SizedBox(width: 8),
              Text(
                'Shorts',
                style: IosDesign.sectionTitle.copyWith(color: context.ytText),
              ),
            ],
          ),
        ),
        SizedBox(
          height: 152 * 16 / 9 + 66,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(
              horizontal: IosDesign.pageMargin,
            ),
            itemCount: shorts.length,
            separatorBuilder: (_, _) => const SizedBox(width: 12),
            itemBuilder: (context, index) =>
                ShortCard(video: shorts[index], onTap: () => onTap(index)),
          ),
        ),
        const SizedBox(height: 14),
      ],
    );
  }
}

/// Chips de categorías en UNA barra flotante de vidrio Mornye real
/// (una sola lente, ligera en el A07; antes cada chip pagaba su
/// propio backdrop). Dentro, cápsulas tonales y la seleccionada
/// invertida como iOS, con press de resorte.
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
    return Padding(
      padding: const EdgeInsets.fromLTRB(
        IosDesign.pageMargin,
        6,
        IosDesign.pageMargin,
        10,
      ),
      child: MornyeGlass.navigation(
        blurEnabled: true,
        radius: 26,
        child: SizedBox(
          height: 48,
          child: ListView.separated(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 5),
            itemCount: chips.length,
            separatorBuilder: (_, _) => const SizedBox(width: 6),
            itemBuilder: (context, index) {
              final chip = chips[index];
              final isSelected = chip == selected;
              return PocoyiPressable(
                onTap: () => onSelected(chip),
                pressedScale: 0.94,
                borderRadius: BorderRadius.circular(19),
                child: AnimatedContainer(
                  duration: MornyeMotion.fastCurve.duration,
                  curve: MornyeMotion.fastCurve,
                  padding: const EdgeInsets.symmetric(horizontal: 15),
                  alignment: Alignment.center,
                  decoration: BoxDecoration(
                    color: isSelected
                        ? context.ytText
                        : context.ytText.withValues(
                            alpha: context.isDark ? 0.1 : 0.06,
                          ),
                    borderRadius: BorderRadius.circular(19),
                  ),
                  child: Text(
                    chip,
                    style: TextStyle(
                      fontSize: 15,
                      fontWeight: isSelected
                          ? FontWeight.w600
                          : FontWeight.w500,
                      letterSpacing: -0.2,
                      color: isSelected ? context.ytBackground : context.ytText,
                    ),
                  ),
                ),
              );
            },
          ),
        ),
      ),
    );
  }
}

/// Botón circular flotante de vidrio Mornye real (barra superior,
/// volver, controles) con press de vidrio. Si el icono cambia, se
/// convierte con escala/opacidad antes de que cualquier base se
/// mueva: la base es fija y el glifo manda.
class GlassIconButton extends StatelessWidget {
  const GlassIconButton({
    super.key,
    required this.icon,
    required this.onTap,
    this.tooltip,
    this.size = 44,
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
            child: Center(
              child: AnimatedSwitcher(
                duration: const Duration(milliseconds: 180),
                switchInCurve: MornyeMotion.fastCurve,
                switchOutCurve: Curves.easeIn,
                transitionBuilder: (child, animation) => ScaleTransition(
                  scale: Tween<double>(begin: 0.6, end: 1).animate(animation),
                  child: FadeTransition(opacity: animation, child: child),
                ),
                child: KeyedSubtree(
                  key: ValueKey(icon.toString()),
                  child: icon,
                ),
              ),
            ),
          ),
        ),
      ),
    );
    return tooltip == null ? button : Tooltip(message: tooltip!, child: button);
  }
}

/// Encabezado iOS con título grande que colapsa continuo con el
/// scroll (patrón BitChord/Music `BitChordSettingsHeader`): el
/// mismo texto sube y se hace chiquito hasta acomodarse junto al
/// botón de vidrio de volver, sin cuadro sólido: fondo continuo
/// con degradado que aparece al colapsar y hairline al final.
/// [bottom] es una fila fija bajo el título (el buscador de
/// Buscar), siempre visible.
class IosCollapsingHeaderSliver extends StatelessWidget {
  const IosCollapsingHeaderSliver({
    super.key,
    required this.title,
    this.showBack = false,
    this.onBack,
    this.trailing,
    this.bottom,
    this.bottomHeight = 0,
  });

  final String title;
  final bool showBack;
  final VoidCallback? onBack;
  final Widget? trailing;
  final Widget? bottom;
  final double bottomHeight;

  @override
  Widget build(BuildContext context) {
    return SliverPersistentHeader(
      pinned: true,
      delegate: _IosHeaderDelegate(
        title: title,
        showBack: showBack,
        onBack: onBack,
        trailing: trailing,
        bottom: bottom,
        bottomHeight: bottomHeight,
      ),
    );
  }
}

class _IosHeaderDelegate extends SliverPersistentHeaderDelegate {
  _IosHeaderDelegate({
    required this.title,
    required this.showBack,
    required this.onBack,
    required this.trailing,
    required this.bottom,
    required this.bottomHeight,
  });

  final String title;
  final bool showBack;
  final VoidCallback? onBack;
  final Widget? trailing;
  final Widget? bottom;
  final double bottomHeight;

  @override
  double get minExtent => 52 + bottomHeight;

  @override
  double get maxExtent => 104 + bottomHeight;

  @override
  Widget build(
    BuildContext context,
    double shrinkOffset,
    bool overlapsContent,
  ) {
    final t = (shrinkOffset / 52).clamp(0.0, 1.0);
    final bg = context.ytBackground;
    return DecoratedBox(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            bg.withValues(alpha: 0.94 * t),
            bg.withValues(alpha: 0.55 * t),
            bg.withValues(alpha: 0),
          ],
          stops: const [0, 0.75, 1],
        ),
      ),
      child: Stack(
        children: [
          if (showBack)
            Positioned(
              left: IosDesign.pageMargin,
              top: 4,
              child: GlassIconButton(
                tooltip: 'Volver',
                onTap: onBack ?? () => Navigator.maybePop(context),
                icon: Icon(
                  CupertinoIcons.chevron_left,
                  size: 22,
                  color: context.ytText,
                ),
              ),
            ),
          if (trailing != null)
            Positioned(right: IosDesign.pageMargin, top: 4, child: trailing!),
          Positioned(
            left: lerpDouble(
              IosDesign.titleMargin,
              showBack ? 72 : IosDesign.titleMargin,
              t,
            )!,
            right: trailing != null ? 72 : IosDesign.titleMargin,
            top: lerpDouble(54, 12, t)!,
            child: Text(
              title,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: TextStyle(
                fontSize: lerpDouble(34, 20, t),
                fontWeight: FontWeight.w800,
                letterSpacing: lerpDouble(-0.8, -0.4, t),
                height: 1.1,
                color: context.ytText,
              ),
            ),
          ),
          if (bottom != null)
            Positioned(
              left: IosDesign.pageMargin,
              right: IosDesign.pageMargin,
              bottom: 8,
              height: bottomHeight - 8,
              child: bottom!,
            ),
          Positioned(
            left: 0,
            right: 0,
            bottom: 0,
            child: Opacity(
              opacity: t,
              child: Divider(height: 0.5, color: context.ytSeparator),
            ),
          ),
        ],
      ),
    );
  }

  @override
  bool shouldRebuild(covariant _IosHeaderDelegate oldDelegate) =>
      oldDelegate.title != title ||
      oldDelegate.showBack != showBack ||
      oldDelegate.bottomHeight != bottomHeight ||
      oldDelegate.trailing != trailing ||
      oldDelegate.bottom != bottom;
}

/// Encabezado de sección de grupo, estilo Ajustes iOS: mayúsculas
/// chiquitas secundarias sobre la tarjeta.
class IosSectionHeader extends StatelessWidget {
  const IosSectionHeader({
    super.key,
    required this.title,
    this.topPadding = 26,
  });
  final String title;
  final double topPadding;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: EdgeInsets.fromLTRB(
        IosDesign.titleMargin,
        topPadding,
        IosDesign.titleMargin,
        8,
      ),
      child: Semantics(
        header: true,
        child: Text(
          title.toUpperCase(),
          style: TextStyle(
            fontSize: 13,
            fontWeight: FontWeight.w600,
            letterSpacing: 0.3,
            color: context.ytSecondary,
          ),
        ),
      ),
    );
  }
}

/// Grupo agrupado iOS: tarjeta plana de sistema con esquina
/// continua grande y divisores hairline entre filas (indent donde
/// empieza el texto). Plano a propósito, como Ajustes de Music:
/// cero vidrio/blur dentro de la lista para que el scroll no pague
/// backdrop en el A07; el vidrio vive en lo flotante.
class IosGroup extends StatelessWidget {
  const IosGroup({
    super.key,
    this.title,
    required this.children,
    this.dividerIndent = 60,
    this.titleTopPadding = 26,
  });

  final String? title;
  final List<Widget> children;
  final double dividerIndent;
  final double titleTopPadding;

  @override
  Widget build(BuildContext context) {
    final rows = <Widget>[];
    for (var i = 0; i < children.length; i++) {
      if (i > 0) {
        rows.add(
          Divider(
            height: 0.5,
            thickness: 0.5,
            indent: dividerIndent,
            color: context.ytSeparator,
          ),
        );
      }
      rows.add(children[i]);
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (title != null)
          IosSectionHeader(title: title!, topPadding: titleTopPadding),
        Padding(
          padding: const EdgeInsets.symmetric(horizontal: IosDesign.pageMargin),
          child: Material(
            color: context.ytCard,
            shape: RoundedSuperellipseBorder(
              borderRadius: BorderRadius.circular(IosDesign.groupRadius),
            ),
            clipBehavior: Clip.antiAlias,
            child: Column(mainAxisSize: MainAxisSize.min, children: rows),
          ),
        ),
      ],
    );
  }
}

/// Fila iOS de grupo: cuadrito de color con icono blanco (como
/// Ajustes de iOS; Music trae el color por categoría), título 17,
/// subtítulo secundario y chevron `forward`. Con [leading]
/// personalizado (avatar, miniatura) sustituye al cuadrito.
class IosRow extends StatelessWidget {
  const IosRow({
    super.key,
    this.icon,
    this.iconColor,
    this.leading,
    required this.title,
    this.titleStyle,
    this.subtitle,
    this.subtitleMaxLines = 1,
    this.trailing,
    this.onTap,
  });

  final IconData? icon;
  final Color? iconColor;
  final Widget? leading;
  final String title;
  final TextStyle? titleStyle;
  final String? subtitle;
  final int? subtitleMaxLines;
  final Widget? trailing;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final trailingWidget =
        trailing ??
        (onTap != null
            ? Icon(
                CupertinoIcons.forward,
                size: 20,
                color: context.ytSecondary.withValues(alpha: 0.7),
              )
            : null);
    final content = Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
      child: Row(
        children: [
          if (leading != null) ...[
            leading!,
            const SizedBox(width: 12),
          ] else if (icon != null) ...[
            ClipRSuperellipse(
              borderRadius: BorderRadius.circular(9),
              child: Container(
                width: 32,
                height: 32,
                color: iconColor ?? YtColors.systemGray,
                child: Icon(icon, size: 19, color: Colors.white),
              ),
            ),
            const SizedBox(width: 12),
          ],
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              mainAxisSize: MainAxisSize.min,
              children: [
                Text(
                  title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style:
                      titleStyle ??
                      TextStyle(
                        fontSize: 17,
                        letterSpacing: -0.2,
                        height: 1.2,
                        color: context.ytText,
                      ),
                ),
                if (subtitle != null) ...[
                  const SizedBox(height: 1),
                  Text(
                    subtitle!,
                    maxLines: subtitleMaxLines,
                    overflow: subtitleMaxLines == null
                        ? null
                        : TextOverflow.ellipsis,
                    style: TextStyle(
                      fontSize: 14,
                      height: 1.25,
                      color: context.ytSecondary,
                    ),
                  ),
                ],
              ],
            ),
          ),
          if (trailingWidget != null) ...[
            const SizedBox(width: 8),
            trailingWidget,
          ],
        ],
      ),
    );
    if (onTap == null) return content;
    return PocoyiPressable(onTap: onTap, pressedScale: 0.995, child: content);
  }
}

/// Botón pastilla iOS con press de resorte. Si el contenido cambia
/// (Suscribirse → Suscrito), el icono se convierte primero y la
/// base se estira/desestira después con resorte: nunca al revés.
class IosPillButton extends StatelessWidget {
  const IosPillButton({
    super.key,
    required this.label,
    required this.onTap,
    this.icon,
    this.filled = true,
  });

  final String label;
  final VoidCallback onTap;
  final IconData? icon;

  /// Invertido (texto sobre fondo) o tonal (chip de sistema).
  final bool filled;

  @override
  Widget build(BuildContext context) {
    final foreground = filled ? context.ytBackground : context.ytText;
    return PocoyiPressable(
      onTap: onTap,
      pressedScale: 0.94,
      borderRadius: BorderRadius.circular(22),
      child: AnimatedContainer(
        duration: MornyeMotion.fastCurve.duration,
        curve: MornyeMotion.fastCurve,
        height: 44,
        padding: const EdgeInsets.symmetric(horizontal: 20),
        decoration: BoxDecoration(
          color: filled ? context.ytText : context.ytChip,
          borderRadius: BorderRadius.circular(22),
        ),
        child: AnimatedSize(
          duration: MornyeMotion.fastCurve.duration,
          curve: MornyeMotion.fastCurve,
          alignment: Alignment.centerLeft,
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              if (icon != null) ...[
                AnimatedSwitcher(
                  duration: const Duration(milliseconds: 150),
                  switchInCurve: MornyeMotion.fastCurve,
                  transitionBuilder: (child, animation) => ScaleTransition(
                    scale: Tween<double>(begin: 0.5, end: 1).animate(animation),
                    child: FadeTransition(opacity: animation, child: child),
                  ),
                  child: Icon(
                    icon,
                    key: ValueKey(icon),
                    size: 19,
                    color: foreground,
                  ),
                ),
                const SizedBox(width: 7),
              ],
              AnimatedSwitcher(
                duration: const Duration(milliseconds: 150),
                child: Text(
                  label,
                  key: ValueKey(label),
                  style: TextStyle(
                    fontSize: 16,
                    fontWeight: FontWeight.w600,
                    letterSpacing: -0.3,
                    color: foreground,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// Estado vacío/error iOS: icono en círculo tonal, título pesado,
/// explicación secundaria y acción pastilla real.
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
            Container(
              width: 88,
              height: 88,
              decoration: BoxDecoration(
                color: context.ytChip,
                shape: BoxShape.circle,
              ),
              child: Icon(icon, size: 40, color: context.ytSecondary),
            ),
            const SizedBox(height: 20),
            Text(
              title,
              textAlign: TextAlign.center,
              style: const TextStyle(
                fontSize: 22,
                fontWeight: FontWeight.w700,
                letterSpacing: -0.4,
              ),
            ),
            const SizedBox(height: 8),
            Text(
              message,
              textAlign: TextAlign.center,
              style: TextStyle(
                fontSize: 15.5,
                height: 1.35,
                color: context.ytSecondary,
              ),
            ),
            if (actionLabel != null && onAction != null) ...[
              const SizedBox(height: 22),
              IosPillButton(label: actionLabel!, onTap: onAction!),
            ],
          ],
        ),
      ),
    );
  }
}
