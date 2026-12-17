import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Ajustes de la app (Ajustes como BitChord: grupos de vidrio).
class AppSettings {
  const AppSettings({
    this.themeMode = ThemeMode.system,
    this.backgroundPlayback = true,
    this.autoPip = true,
    this.preferredQuality = 'auto',
    this.searchHistory = const [],
  });

  final ThemeMode themeMode;

  /// Segundo plano tipo Premium (notificación + sesión multimedia).
  final bool backgroundPlayback;

  /// PiP automático al salir de la app con video sonando.
  final bool autoPip;

  /// auto | 1080 | 720 | 480 | 360 (preferencia, no promesa: manda
  /// lo que el resolve entregue).
  final String preferredQuality;

  final List<String> searchHistory;

  AppSettings copyWith({
    ThemeMode? themeMode,
    bool? backgroundPlayback,
    bool? autoPip,
    String? preferredQuality,
    List<String>? searchHistory,
  }) {
    return AppSettings(
      themeMode: themeMode ?? this.themeMode,
      backgroundPlayback: backgroundPlayback ?? this.backgroundPlayback,
      autoPip: autoPip ?? this.autoPip,
      preferredQuality: preferredQuality ?? this.preferredQuality,
      searchHistory: searchHistory ?? this.searchHistory,
    );
  }
}

final settingsProvider = NotifierProvider<SettingsNotifier, AppSettings>(
  SettingsNotifier.new,
);

class SettingsNotifier extends Notifier<AppSettings> {
  @override
  AppSettings build() {
    _load();
    return const AppSettings();
  }

  Future<void> _load() async {
    final prefs = await SharedPreferences.getInstance();
    state = AppSettings(
      themeMode: switch (prefs.getString('themeMode')) {
        'light' => ThemeMode.light,
        'dark' => ThemeMode.dark,
        _ => ThemeMode.system,
      },
      backgroundPlayback: prefs.getBool('backgroundPlayback') ?? true,
      autoPip: prefs.getBool('autoPip') ?? true,
      preferredQuality: prefs.getString('preferredQuality') ?? 'auto',
      searchHistory: prefs.getStringList('searchHistory') ?? const [],
    );
  }

  Future<void> _save() async {
    final prefs = await SharedPreferences.getInstance();
    await prefs.setString('themeMode', state.themeMode.name);
    await prefs.setBool('backgroundPlayback', state.backgroundPlayback);
    await prefs.setBool('autoPip', state.autoPip);
    await prefs.setString('preferredQuality', state.preferredQuality);
    await prefs.setStringList('searchHistory', state.searchHistory);
  }

  void setThemeMode(ThemeMode mode) {
    state = state.copyWith(themeMode: mode);
    _save();
  }

  void setBackgroundPlayback(bool value) {
    state = state.copyWith(backgroundPlayback: value);
    _save();
  }

  void setAutoPip(bool value) {
    state = state.copyWith(autoPip: value);
    _save();
  }

  void setPreferredQuality(String value) {
    state = state.copyWith(preferredQuality: value);
    _save();
  }

  void addSearchHistory(String query) {
    final trimmed = query.trim();
    if (trimmed.isEmpty) return;
    final history = [
      trimmed,
      ...state.searchHistory.where((item) => item != trimmed),
    ].take(20).toList();
    state = state.copyWith(searchHistory: history);
    _save();
  }

  void clearSearchHistory() {
    state = state.copyWith(searchHistory: const []);
    _save();
  }
}
