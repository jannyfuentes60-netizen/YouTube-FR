import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/providers/providers.dart';
import '../core/settings.dart';
import '../core/yt_theme.dart';
import '../widgets/mornye_chrome.dart';
import '../widgets/yt_widgets.dart';

/// Ajustes como BitChord: grupos de liquid glass con filas claras,
/// pantalla completa sin barra inferior.
class SettingsPage extends ConsumerWidget {
  const SettingsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settings = ref.watch(settingsProvider);
    final account = ref.watch(accountProvider);
    final glassMode = ref.watch(glassModeProvider);
    return Scaffold(
      backgroundColor: context.ytBackground,
      appBar: AppBar(
        backgroundColor: context.ytBackground,
        elevation: 0,
        title: const Text(
          'Ajustes',
          style: TextStyle(fontSize: 20, fontWeight: FontWeight.w700),
        ),
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 8, 16, 40),
        children: [
          _Group(
            title: 'Cuenta',
            children: [
              ListTile(
                leading: ChannelAvatar(
                  url: account?.photoUrl,
                  name: account?.name ?? '',
                  size: 44,
                ),
                title: Text(
                  account?.connected == true
                      ? (account?.name ?? 'Cuenta conectada')
                      : 'Sin cuenta conectada',
                ),
                subtitle: Text(
                  account?.connected == true
                      ? (account?.handle ?? 'YouTube')
                      : 'Inicia sesión dentro de la app',
                ),
                trailing: account?.connected == true
                    ? TextButton(
                        onPressed: () async {
                          await ref.read(accountProvider.notifier).disconnect();
                        },
                        child: const Text('Cerrar sesión'),
                      )
                    : FilledButton(
                        onPressed: () => openLogin(context),
                        style: FilledButton.styleFrom(
                          backgroundColor: context.ytText,
                          foregroundColor: context.ytBackground,
                          shape: const StadiumBorder(),
                        ),
                        child: const Text('Iniciar sesión'),
                      ),
              ),
            ],
          ),
          _Group(
            title: 'Reproducción',
            children: [
              SwitchListTile(
                title: const Text('Reproducir en segundo plano'),
                subtitle: const Text(
                  'Sigue sonando con la pantalla apagada, como Premium',
                ),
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
              SwitchListTile(
                title: const Text('Miniatura flotante (PiP) automática'),
                subtitle: const Text('Al salir de la app con un video sonando'),
                value: settings.autoPip,
                onChanged: (value) {
                  ref.read(settingsProvider.notifier).setAutoPip(value);
                  ref
                      .read(hostProvider)
                      .setBackground(settings.backgroundPlayback || value);
                },
              ),
              ListTile(
                title: const Text('Calidad preferida'),
                subtitle: Text(
                  settings.preferredQuality == 'auto'
                      ? 'Automática (la mejor disponible)'
                      : '${settings.preferredQuality}p',
                ),
                trailing: Icon(Icons.chevron_right, color: context.ytSecondary),
                onTap: () => _showQualitySheet(context, ref, settings),
              ),
            ],
          ),
          _Group(
            title: 'Apariencia',
            children: [
              ListTile(
                title: const Text('Tema'),
                subtitle: Text(switch (settings.themeMode) {
                  ThemeMode.system => 'Como el sistema',
                  ThemeMode.light => 'Claro',
                  ThemeMode.dark => 'Oscuro',
                }),
                trailing: Icon(Icons.chevron_right, color: context.ytSecondary),
                onTap: () => _showThemeSheet(context, ref, settings),
              ),
              ListTile(
                title: const Text('Liquid glass'),
                subtitle: Text(switch (glassMode) {
                  GlassMode.full => 'Completo (Mornye)',
                  GlassMode.frost => 'Esmerilado',
                  GlassMode.off => 'Apagado',
                }),
                trailing: Icon(Icons.chevron_right, color: context.ytSecondary),
                onTap: () => _showGlassSheet(context, ref, glassMode),
              ),
            ],
          ),
          _Group(
            title: 'Acerca de',
            children: const [
              ListTile(
                title: Text('PocoyiTUBE'),
                subtitle: Text(
                  'Versión 0.1.0 de prueba\n'
                  'YouTube general con liquid glass, sin anuncios.\n'
                  'Cliente propio de DJ Faraón; no es la app oficial.',
                ),
              ),
            ],
          ),
        ],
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
          ListTile(
            title: Text(quality == 'auto' ? 'Automática' : '${quality}p'),
            trailing: settings.preferredQuality == quality
                ? Icon(Icons.check, color: context.ytText)
                : null,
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
          ListTile(
            title: Text(label),
            trailing: settings.themeMode == mode
                ? Icon(Icons.check, color: context.ytText)
                : null,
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
          ListTile(
            title: Text(label),
            trailing: mode == value
                ? Icon(Icons.check, color: context.ytText)
                : null,
            onTap: () {
              ref.read(glassModeProvider.notifier).set(value);
              Navigator.of(context).pop();
            },
          ),
      ],
    );
  }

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
          radius: 28,
          child: SafeArea(
            top: false,
            child: Column(
              mainAxisSize: MainAxisSize.min,
              children: [
                Padding(
                  padding: const EdgeInsets.all(16),
                  child: Text(
                    title,
                    style: const TextStyle(
                      fontSize: 16,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                ),
                ...children,
                const SizedBox(height: 8),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _Group extends StatelessWidget {
  const _Group({required this.title, required this.children});
  final String title;
  final List<Widget> children;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 24),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(4, 0, 4, 10),
            child: Text(
              title,
              style: TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w700,
                color: context.ytSecondary,
                letterSpacing: 0.4,
              ),
            ),
          ),
          MornyeGlass.navigation(
            blurEnabled: true,
            radius: 20,
            refracts: false,
            child: Material(
              type: MaterialType.transparency,
              child: Column(children: children),
            ),
          ),
        ],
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
      appBar: AppBar(
        backgroundColor: context.ytBackground,
        elevation: 0,
        title: const Text(
          'Iniciar sesión',
          style: TextStyle(fontSize: 18, fontWeight: FontWeight.w700),
        ),
        actions: [
          TextButton(
            onPressed: _checking ? null : _capture,
            child: _checking
                ? const SizedBox(
                    width: 18,
                    height: 18,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Text('Listo'),
          ),
        ],
      ),
      body: const AndroidView(
        viewType: 'djfaraon.pocoyitube/youtube-login',
        creationParamsCodec: StandardMessageCodec(),
      ),
    );
  }
}
