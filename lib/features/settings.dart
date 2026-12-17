import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/providers/providers.dart';
import '../core/settings.dart';
import '../core/yt_theme.dart';
import '../widgets/mornye_chrome.dart';
import '../widgets/pocoyi_pressable.dart';
import '../widgets/yt_widgets.dart';

/// Ajustes súper iOS, como los de iOS/Music: título grande que
/// colapsa continuo con el scroll, grupos agrupados planos con
/// esquina continua grande, filas con cuadrito de color, switches
/// verdes iOS (Ios27Switch de Mornye, con arrastre y resorte) y
/// hojas de elección flotantes de vidrio Mornye real. Pantalla
/// completa sin barra inferior. Los grupos van planos a propósito
/// (lección de Music: cero vidrio dentro de la lista para que el
/// scroll no pague backdrop en el A07); el vidrio vive en el botón
/// de volver y en las hojas.
class SettingsPage extends ConsumerWidget {
  const SettingsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settings = ref.watch(settingsProvider);
    final account = ref.watch(accountProvider);
    final glassMode = ref.watch(glassModeProvider);
    final connected = account?.connected == true;
    return Scaffold(
      backgroundColor: context.ytBackground,
      body: SafeArea(
        bottom: false,
        child: CustomScrollView(
          slivers: [
            const IosCollapsingHeaderSliver(title: 'Ajustes', showBack: true),
            SliverList.list(
              children: [
                IosGroup(
                  title: 'Cuenta',
                  titleTopPadding: 10,
                  dividerIndent: 76,
                  children: [
                    Padding(
                      padding: const EdgeInsets.fromLTRB(16, 14, 16, 14),
                      child: Row(
                        children: [
                          ChannelAvatar(
                            url: account?.photoUrl,
                            name: account?.name ?? '',
                            size: 52,
                          ),
                          const SizedBox(width: 14),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  connected
                                      ? (account?.name ?? 'Cuenta conectada')
                                      : 'Sin cuenta conectada',
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: const TextStyle(
                                    fontSize: 20,
                                    fontWeight: FontWeight.w700,
                                    letterSpacing: -0.4,
                                    height: 1.15,
                                  ),
                                ),
                                const SizedBox(height: 2),
                                Text(
                                  connected
                                      ? (account?.handle ?? 'YouTube')
                                      : 'Inicia sesión dentro de la app',
                                  style: TextStyle(
                                    fontSize: 14.5,
                                    color: context.ytSecondary,
                                  ),
                                ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 12),
                          if (connected)
                            PocoyiPressable(
                              onTap: () async {
                                await ref
                                    .read(accountProvider.notifier)
                                    .disconnect();
                              },
                              pressedScale: 0.94,
                              borderRadius: BorderRadius.circular(18),
                              child: Container(
                                height: 38,
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 16,
                                ),
                                alignment: Alignment.center,
                                decoration: BoxDecoration(
                                  color: context.ytChip,
                                  borderRadius: BorderRadius.circular(19),
                                ),
                                child: const Text(
                                  'Cerrar sesión',
                                  style: TextStyle(
                                    fontSize: 15,
                                    fontWeight: FontWeight.w600,
                                    letterSpacing: -0.2,
                                    color: YtColors.systemRed,
                                  ),
                                ),
                              ),
                            )
                          else
                            IosPillButton(
                              label: 'Iniciar sesión',
                              onTap: () => openLogin(context),
                            ),
                        ],
                      ),
                    ),
                  ],
                ),
                IosGroup(
                  title: 'Reproducción',
                  children: [
                    IosRow(
                      icon: CupertinoIcons.play_fill,
                      iconColor: YtColors.systemIndigo,
                      title: 'Reproducir en segundo plano',
                      subtitle:
                          'Sigue sonando con la pantalla apagada, '
                          'como Premium',
                      subtitleMaxLines: null,
                      trailing: Ios27Switch(
                        value: settings.backgroundPlayback,
                        onChanged: (value) {
                          ref
                              .read(settingsProvider.notifier)
                              .setBackgroundPlayback(value);
                          ref
                              .read(hostProvider)
                              .setBackground(value || settings.autoPip);
                        },
                      ),
                      onTap: () {
                        final value = !settings.backgroundPlayback;
                        ref
                            .read(settingsProvider.notifier)
                            .setBackgroundPlayback(value);
                        ref
                            .read(hostProvider)
                            .setBackground(value || settings.autoPip);
                      },
                    ),
                    IosRow(
                      icon: CupertinoIcons.rectangle_on_rectangle,
                      iconColor: YtColors.systemPurple,
                      title: 'Miniatura flotante (PiP) automática',
                      subtitle: 'Al salir de la app con un video sonando',
                      subtitleMaxLines: null,
                      trailing: Ios27Switch(
                        value: settings.autoPip,
                        onChanged: (value) {
                          ref.read(settingsProvider.notifier).setAutoPip(value);
                          ref
                              .read(hostProvider)
                              .setBackground(
                                settings.backgroundPlayback || value,
                              );
                        },
                      ),
                      onTap: () {
                        final value = !settings.autoPip;
                        ref.read(settingsProvider.notifier).setAutoPip(value);
                        ref
                            .read(hostProvider)
                            .setBackground(
                              settings.backgroundPlayback || value,
                            );
                      },
                    ),
                    IosRow(
                      icon: CupertinoIcons.slider_horizontal_3,
                      iconColor: YtColors.systemBlue,
                      title: 'Calidad preferida',
                      subtitle: settings.preferredQuality == 'auto'
                          ? 'Automática (la mejor disponible)'
                          : '${settings.preferredQuality}p',
                      onTap: () => _showQualitySheet(context, ref, settings),
                    ),
                  ],
                ),
                IosGroup(
                  title: 'Apariencia',
                  children: [
                    IosRow(
                      icon: CupertinoIcons.circle_lefthalf_fill,
                      iconColor: YtColors.systemOrange,
                      title: 'Tema',
                      subtitle: switch (settings.themeMode) {
                        ThemeMode.system => 'Como el sistema',
                        ThemeMode.light => 'Claro',
                        ThemeMode.dark => 'Oscuro',
                      },
                      onTap: () => _showThemeSheet(context, ref, settings),
                    ),
                    IosRow(
                      icon: CupertinoIcons.drop_fill,
                      iconColor: YtColors.systemTeal,
                      title: 'Liquid glass',
                      subtitle: switch (glassMode) {
                        GlassMode.full => 'Completo (Mornye)',
                        GlassMode.frost => 'Esmerilado',
                        GlassMode.off => 'Apagado',
                      },
                      onTap: () => _showGlassSheet(context, ref, glassMode),
                    ),
                  ],
                ),
                IosGroup(
                  title: 'Acerca de',
                  children: [
                    IosRow(
                      icon: CupertinoIcons.info_circle_fill,
                      iconColor: YtColors.systemGray,
                      title: 'PocoyiTUBE',
                      subtitle:
                          'Versión 0.4.0 de prueba\n'
                          'YouTube general con liquid glass, sin anuncios.\n'
                          'Cliente propio de DJ Faraón; no es la app oficial.',
                      subtitleMaxLines: null,
                    ),
                  ],
                ),
                const SizedBox(height: 48),
              ],
            ),
          ],
        ),
      ),
    );
  }

  void _showQualitySheet(
    BuildContext context,
    WidgetRef ref,
    AppSettings settings,
  ) {
    _sheet(
      context,
      title: 'Calidad preferida',
      children: [
        for (final quality in ['auto', '1080', '720', '480', '360'])
          _ChoiceRow(
            label: quality == 'auto' ? 'Automática' : '${quality}p',
            selected: settings.preferredQuality == quality,
            onTap: () {
              ref.read(settingsProvider.notifier).setPreferredQuality(quality);
              Navigator.of(context).pop();
            },
          ),
      ],
    );
  }

  void _showThemeSheet(
    BuildContext context,
    WidgetRef ref,
    AppSettings settings,
  ) {
    _sheet(
      context,
      title: 'Tema',
      children: [
        for (final (mode, label) in [
          (ThemeMode.system, 'Como el sistema'),
          (ThemeMode.light, 'Claro'),
          (ThemeMode.dark, 'Oscuro'),
        ])
          _ChoiceRow(
            label: label,
            selected: settings.themeMode == mode,
            onTap: () {
              ref.read(settingsProvider.notifier).setThemeMode(mode);
              Navigator.of(context).pop();
            },
          ),
      ],
    );
  }

  void _showGlassSheet(BuildContext context, WidgetRef ref, GlassMode mode) {
    _sheet(
      context,
      title: 'Liquid glass',
      children: [
        for (final (value, label) in [
          (GlassMode.full, 'Completo (Mornye)'),
          (GlassMode.frost, 'Esmerilado'),
          (GlassMode.off, 'Apagado'),
        ])
          _ChoiceRow(
            label: label,
            selected: mode == value,
            onTap: () {
              ref.read(glassModeProvider.notifier).set(value);
              Navigator.of(context).pop();
            },
          ),
      ],
    );
  }

  /// Hoja de elección flotante de vidrio Mornye real, radio 34,
  /// grabber y filas iOS con palomita.
  void _sheet(
    BuildContext context, {
    required String title,
    required List<Widget> children,
  }) {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      builder: (sheetContext) => Padding(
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
                  padding: const EdgeInsets.fromLTRB(20, 16, 20, 8),
                  child: Align(
                    alignment: Alignment.centerLeft,
                    child: Text(
                      title,
                      style: const TextStyle(
                        fontSize: 22,
                        fontWeight: FontWeight.w700,
                        letterSpacing: -0.4,
                      ),
                    ),
                  ),
                ),
                ...children,
                const SizedBox(height: 10),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _ChoiceRow extends StatelessWidget {
  const _ChoiceRow({
    required this.label,
    required this.selected,
    required this.onTap,
  });
  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return PocoyiPressable(
      onTap: onTap,
      pressedScale: 0.99,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 14),
        child: Row(
          children: [
            Expanded(
              child: Text(
                label,
                style: TextStyle(
                  fontSize: 17,
                  letterSpacing: -0.2,
                  fontWeight: selected ? FontWeight.w600 : FontWeight.w400,
                ),
              ),
            ),
            if (selected)
              const Icon(
                CupertinoIcons.checkmark_alt,
                size: 21,
                color: YtColors.systemBlue,
              ),
          ],
        ),
      ),
    );
  }
}

void openLogin(BuildContext context) {
  Navigator.of(context)
      .push(MaterialPageRoute<void>(builder: (_) => const LoginPage()));
}

/// Login de YouTube DENTRO de la app (WebView propio, como Music):
/// la contraseña la escribe el usuario en la página de Google y la
/// app solo captura las cookies de sesión cifradas en el teléfono.
/// Barra iOS: volver de vidrio, título semibold y «Listo».
class LoginPage extends ConsumerStatefulWidget {
  const LoginPage({super.key});

  @override
  ConsumerState<LoginPage> createState() => _LoginPageState();
}

class _LoginPageState extends ConsumerState<LoginPage> {
  bool _checking = false;

  Future<void> _capture() async {
    setState(() => _checking = true);
    final account = await ref.read(accountProvider.notifier).captureLogin();
    if (!mounted) return;
    setState(() => _checking = false);
    if (account.connected) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Sesión iniciada como ${account.name ?? ''}')),
      );
      Navigator.of(context).pop();
    } else {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Todavía no se detecta la sesión. Termina de iniciar sesión '
            'en la página y vuelve a tocar Listo.',
          ),
        ),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: context.ytBackground,
      body: SafeArea(
        bottom: false,
        child: Column(
          children: [
            SizedBox(
              height: 56,
              child: Padding(
                padding: const EdgeInsets.symmetric(
                  horizontal: IosDesign.pageMargin,
                ),
                child: Row(
                  children: [
                    GlassIconButton(
                      tooltip: 'Volver',
                      onTap: () => Navigator.maybePop(context),
                      icon: Icon(
                        CupertinoIcons.chevron_left,
                        size: 22,
                        color: context.ytText,
                      ),
                    ),
                    const SizedBox(width: 12),
                    const Expanded(
                      child: Text(
                        'Iniciar sesión',
                        style: TextStyle(
                          fontSize: 20,
                          fontWeight: FontWeight.w700,
                          letterSpacing: -0.4,
                        ),
                      ),
                    ),
                    PocoyiPressable(
                      onTap: _checking ? null : _capture,
                      pressedScale: 0.94,
                      borderRadius: BorderRadius.circular(18),
                      child: Container(
                        height: 38,
                        padding: const EdgeInsets.symmetric(horizontal: 16),
                        alignment: Alignment.center,
                        decoration: BoxDecoration(
                          color: context.ytText,
                          borderRadius: BorderRadius.circular(19),
                        ),
                        child: _checking
                            ? SizedBox(
                                width: 18,
                                height: 18,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                  color: context.ytBackground,
                                ),
                              )
                            : Text(
                                'Listo',
                                style: TextStyle(
                                  fontSize: 15.5,
                                  fontWeight: FontWeight.w600,
                                  letterSpacing: -0.2,
                                  color: context.ytBackground,
                                ),
                              ),
                      ),
                    ),
                  ],
                ),
              ),
            ),
            const Expanded(
              child: AndroidView(
                viewType: 'djfaraon.pocoyitube/youtube-login',
                creationParamsCodec: StandardMessageCodec(),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
