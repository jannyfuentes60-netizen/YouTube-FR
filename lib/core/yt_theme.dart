import 'package:flutter/material.dart';

import 'theme/mornye_theme.dart';

/// Paleta y tipografía del YouTube oficial (Roboto, #0F0F0F en
/// oscuro, chips #272727, secundario #AAAAAA). El liquid glass de
/// Mornye va encima en barras/chips/pastillas; el contenido se ve
/// como YouTube normal, sin glassificarlo.
abstract final class YtColors {
  static const darkBackground = Color(0xFF0F0F0F);
  static const darkSurface = Color(0xFF272727);
  static const darkChip = Color(0xFF272727);
  static const darkText = Color(0xFFF1F1F1);
  static const darkSecondary = Color(0xFFAAAAAA);
  static const darkOutline = Color(0xFF3F3F3F);

  static const lightBackground = Color(0xFFFFFFFF);
  static const lightSurface = Color(0xFFF2F2F2);
  static const lightChip = Color(0xFFF2F2F2);
  static const lightText = Color(0xFF0F0F0F);
  static const lightSecondary = Color(0xFF606060);
  static const lightOutline = Color(0xFFE5E5E5);

  static const red = Color(0xFFFF0000);
}

ThemeData ytTheme(Brightness brightness) {
  final dark = brightness == Brightness.dark;
  final background = dark ? YtColors.darkBackground : YtColors.lightBackground;
  final surface = dark ? YtColors.darkSurface : YtColors.lightSurface;
  final text = dark ? YtColors.darkText : YtColors.lightText;
  final secondary = dark ? YtColors.darkSecondary : YtColors.lightSecondary;
  return ThemeData(
    brightness: brightness,
    scaffoldBackgroundColor: background,
    fontFamily: 'Roboto',
    colorScheme: ColorScheme(
      brightness: brightness,
      primary: text,
      onPrimary: background,
      secondary: secondary,
      onSecondary: background,
      error: YtColors.red,
      onError: Colors.white,
      surface: background,
      onSurface: text,
      surfaceContainerLowest: background,
      surfaceContainerLow: surface,
      surfaceContainer: surface,
      surfaceContainerHigh: surface,
      surfaceContainerHighest: surface,
      onSurfaceVariant: secondary,
      outline: dark ? YtColors.darkOutline : YtColors.lightOutline,
      outlineVariant: dark ? YtColors.darkOutline : YtColors.lightOutline,
      tertiary: YtColors.red,
      onTertiary: Colors.white,
    ),
    textTheme: TextTheme(
      titleLarge: TextStyle(
        fontSize: 20,
        fontWeight: FontWeight.w700,
        color: text,
        letterSpacing: -0.2,
      ),
      titleMedium: TextStyle(
        fontSize: 16,
        fontWeight: FontWeight.w500,
        color: text,
        height: 1.25,
      ),
      titleSmall: TextStyle(
        fontSize: 14,
        fontWeight: FontWeight.w500,
        color: text,
      ),
      bodyLarge: TextStyle(fontSize: 16, color: text, height: 1.35),
      bodyMedium: TextStyle(fontSize: 14, color: text, height: 1.35),
      bodySmall: TextStyle(fontSize: 12, color: secondary, height: 1.3),
      labelLarge: TextStyle(
        fontSize: 14,
        fontWeight: FontWeight.w500,
        color: text,
      ),
      labelMedium: TextStyle(
        fontSize: 12,
        fontWeight: FontWeight.w500,
        color: text,
      ),
      labelSmall: TextStyle(fontSize: 10, color: text),
    ),
    iconTheme: IconThemeData(size: 24, color: text),
    dividerTheme: DividerThemeData(
      color: dark ? YtColors.darkOutline : YtColors.lightOutline,
      thickness: 0.6,
      space: 0,
    ),
    extensions: const [MornyeTheme()],
  );
}

extension YtContext on BuildContext {
  bool get isDark => Theme.of(this).brightness == Brightness.dark;
  Color get ytText => isDark ? YtColors.darkText : YtColors.lightText;
  Color get ytSecondary =>
      isDark ? YtColors.darkSecondary : YtColors.lightSecondary;
  Color get ytChip => isDark ? YtColors.darkChip : YtColors.lightChip;
  Color get ytBackground =>
      isDark ? YtColors.darkBackground : YtColors.lightBackground;
}
