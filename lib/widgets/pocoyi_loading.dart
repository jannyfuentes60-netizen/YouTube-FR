import 'dart:async';

import 'package:flutter/material.dart';

import '../core/yt_theme.dart';
import 'mornye_chrome.dart';
import 'yt_widgets.dart';

/// Pantalla de carga SOLO al abrir la app (orden de Linejaque
/// 2026-12-17): logo PocoyiTUBE y mensajes rotando cada ~1.8 s
/// mientras Inicio carga en segundo plano. Al picar un video NO
/// va esto: ahí manda la carga normal de YouTube (spinner sobre
/// el video), sin mensajes.
///
/// El vidrio es el de Mornye de verdad, el mismo de PocoyiTUBE
/// Music: [MornyeGlass.navigation] con sus valores por defecto
/// (samplesBackdrop y refracts en true) llega a la lente premium
/// de `liquid_glass_widgets` (AdaptiveGlass, material iOS 27)
/// cuando el modo de vidrio es FULL. Nada de translúcido pintado.
/// El resplandor rojo del fondo es contenido real detrás de la
/// pastilla para que la lente tenga qué refractar; es estático a
/// propósito, para no obligar a la lente a remuestrear el fondo
/// en cada frame en el A07.
class PocoyiLoadingScreen extends StatefulWidget {
  const PocoyiLoadingScreen({super.key});

  static const messages = [
    'Obteniendo la mejor calidad para ti…',
    'Preparando tu Inicio…',
    'Cargando Shorts…',
    'Buscando tus suscripciones…',
    'Casi listo…',
  ];

  @override
  State<PocoyiLoadingScreen> createState() => _PocoyiLoadingScreenState();
}

class _PocoyiLoadingScreenState extends State<PocoyiLoadingScreen> {
  int _index = 0;
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(milliseconds: 1800), (timer) {
      if (!mounted) return;
      if (_index >= PocoyiLoadingScreen.messages.length - 1) {
        // El último mensaje se queda: volver al primero se sentiría
        // como empezar de cero.
        timer.cancel();
        return;
      }
      setState(() => _index++);
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final dark = context.isDark;
    final reduceMotion = MediaQuery.disableAnimationsOf(context);
    return ColoredBox(
      color: context.ytBackground,
      child: Stack(
        fit: StackFit.expand,
        children: [
          // Resplandor ambiental detrás de la pastilla: es el fondo
          // que la lente Mornye refracta (sin esto, sobre un color
          // plano el vidrio no se lee). Estático, cero costo por
          // frame.
          Center(
            child: Container(
              width: 420,
              height: 420,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                gradient: RadialGradient(
                  colors: [
                    YtColors.red.withValues(alpha: dark ? 0.30 : 0.16),
                    YtColors.red.withValues(alpha: 0),
                  ],
                  stops: const [0, 1],
                ),
              ),
            ),
          ),
          Center(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 32),
              child: Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  TweenAnimationBuilder<double>(
                    tween: Tween(begin: reduceMotion ? 1 : 0, end: 1),
                    duration: const Duration(milliseconds: 450),
                    curve: Curves.easeOutCubic,
                    builder: (context, t, child) => Opacity(
                      opacity: t,
                      child: Transform.translate(
                        offset: Offset(0, 10 * (1 - t)),
                        child: child,
                      ),
                    ),
                    child: const PocoyiLogo(height: 36),
                  ),
                  const SizedBox(height: 28),
                  ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 340),
                    child: MornyeGlass.navigation(
                      blurEnabled: true,
                      radius: 28,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 20,
                          vertical: 16,
                        ),
                        child: Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            SizedBox(
                              width: 20,
                              height: 20,
                              child: CircularProgressIndicator(
                                strokeWidth: 2.4,
                                color: YtColors.red,
                                backgroundColor: context.ytChip,
                              ),
                            ),
                            const SizedBox(width: 14),
                            Flexible(
                              child: AnimatedSwitcher(
                                duration: reduceMotion
                                    ? Duration.zero
                                    : const Duration(milliseconds: 380),
                                switchInCurve: Curves.easeOutCubic,
                                switchOutCurve: Curves.easeInCubic,
                                layoutBuilder: (current, previous) => Stack(
                                  alignment: Alignment.centerLeft,
                                  children: [...previous, ?current],
                                ),
                                transitionBuilder: (child, animation) =>
                                    FadeTransition(
                                      opacity: animation,
                                      child: SlideTransition(
                                        position: Tween<Offset>(
                                          begin: const Offset(0, 0.35),
                                          end: Offset.zero,
                                        ).animate(animation),
                                        child: child,
                                      ),
                                    ),
                                child: Semantics(
                                  key: ValueKey(_index),
                                  liveRegion: true,
                                  child: Text(
                                    PocoyiLoadingScreen.messages[_index],
                                    maxLines: 2,
                                    style: TextStyle(
                                      fontSize: 15,
                                      fontWeight: FontWeight.w500,
                                      color: context.ytText,
                                    ),
                                  ),
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                  const SizedBox(height: 18),
                  Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      for (
                        var i = 0;
                        i < PocoyiLoadingScreen.messages.length;
                        i++
                      )
                        AnimatedContainer(
                          duration: reduceMotion
                              ? Duration.zero
                              : const Duration(milliseconds: 300),
                          curve: Curves.easeOutCubic,
                          margin: const EdgeInsets.symmetric(horizontal: 3),
                          width: i == _index ? 18 : 6,
                          height: 6,
                          decoration: BoxDecoration(
                            color: i == _index
                                ? YtColors.red
                                : context.ytSecondary.withValues(alpha: 0.4),
                            borderRadius: BorderRadius.circular(3),
                          ),
                        ),
                    ],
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
