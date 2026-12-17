import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Modo de vidrio (mismo patrón que PocoyiTUBE Music):
/// FULL → liquid, FROST → frosted, OFF → flat.
enum GlassMode { full, frost, off }

final glassModeProvider = NotifierProvider<GlassModeNotifier, GlassMode>(
  GlassModeNotifier.new,
);

class GlassModeNotifier extends Notifier<GlassMode> {
  @override
  GlassMode build() {
    _load();
    return GlassMode.full;
  }

  Future<void> _load() async {
    final prefs = await SharedPreferences.getInstance();
    final name = prefs.getString('glassMode');
    for (final mode in GlassMode.values) {
      if (mode.name == name && state != mode) state = mode;
    }
  }

  void set(GlassMode mode) {
    state = mode;
    SharedPreferences.getInstance().then(
      (prefs) => prefs.setString('glassMode', mode.name),
    );
  }
}
