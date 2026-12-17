import 'package:flutter/cupertino.dart'
    show CupertinoPageTransitionsBuilder;
import 'package:flutter/material.dart';

import 'theme/mornye_theme.dart';

/// Lenguaje visual «súper iOS» (orden de Linejaque 2026-12-17):
/// concepto de YouTube para iOS 26/27 con liquid glass de Mornye,
/// no el YouTube Android con vidrio encima.
///
/// Paleta de sistema iOS (los mismos valores neutros de PocoyiTUBE
/// Music, `PocoyiColors`): fondo agrupado negro / #F2F2F7, tarjetas
/// #1C1C1E / blancas, secundario #98989F / #6E6E73, separador
/// #38383A / #D1D1D6. El rojo de marca se queda para logo/EN VIVO;
/// el resto de acentos son colores de sistema iOS.
///
/// Fuente iOS (orden de Linejaque 2026-12-17, «Y fuente ios»):
/// la MISMA solución de PocoyiTUBE Music, verificada en su repo:
/// no hay asset de fuente ni `fontFamily` en todo Music — es la
/// fuente del sistema con la escala, pesos (regular/medium/
/// semibold/bold) y tracking de iOS (títulos grandes 34 w800 con
/// tracking -0.8, títulos de tarjeta 17 w600, cuerpo 17/15.5).
/// Nada de Roboto declarado ni SF binario inventado: tal cual
/// Music, sin archivo que bajar.
abstract final class YtColors {
  static const darkBackground = Color(0xFF000000);
  static const darkSurface = Color(0xFF1C1C1E);
  static const darkChip = Color(0xFF2C2C2E);
  static const darkText = Color(0xFFFFFFFF);
  static const darkSecondary = Color(0xFF98989F);
  static const darkOutline = Color(0xFF38383A);

  static const lightBackground = Color(0xFFF2F2F7);
  static const lightSurface = Color(0xFFFFFFFF);
  static const lightChip = Color(0xFFE9E9EE);
  static const lightText = Color(0xFF000000);
  static const lightSecondary = Color(0xFF6E6E73);
  static const lightOutline = Color(0xFFD1D1D6);

  /// Rojo de marca (logo, EN VIVO, Shorts).
  static const red = Color(0xFFFF0000);

  // Colores de sistema iOS (cuadritos de Ajustes, estados).
  static const systemRed = Color(0xFFFF3B30);
  static const systemOrange = Color(0xFFFF9500);
  static const systemYellow = Color(0xFFFFCC00);
  static const systemGreen = Color(0xFF34C759);
  static const systemTeal = Color(0xFF5AC8FA);
  static const systemBlue = Color(0xFF007AFF);
  static const systemIndigo = Color(0xFF5856D6);
  static const systemPurple = Color(0xFFAF52DE);
  static const systemPink = Color(0xFFFF2D55);
  static const systemGray = Color(0xFF8E8E93);
}

/// Tokens de diseño iOS compartidos (radios continuos grandes,
/// márgenes y títulos), un solo sitio para que Buscar/Tú/Ajustes/
/// Canal/feed midan igual. Radios en la línea de Mornye
/// (`MornyeRadii`: panel/hoja 34, tarjeta 18) subidos a iOS 26.
abstract final class IosDesign {
  /// Margen de página de tarjetas y grupos.
  static const double pageMargin = 16;

  /// Margen de títulos grandes y encabezados de sección.
  static const double titleMargin = 20;

  /// Radio continuo de tarjeta de video.
  static const double cardRadius = 24;

  /// Radio continuo de grupo tipo Ajustes iOS.
  static const double groupRadius = 26;

  /// Radio de hoja flotante de vidrio (Mornye `sheet`).
  static const double sheetRadius = 34;

  /// Radio de miniatura compacta / de estante.
  static const double thumbRadius = 16;

  /// Título grande de raíz (34 w800, tracking cerrado), como el
  /// `tabTitle` de Music pero un punto más pesado: iOS 26.
  static const TextStyle largeTitle = TextStyle(
    fontSize: 34,
    fontWeight: FontWeight.w800,
    letterSpacing: -0.8,
    height: 1.1,
  );

  /// Título de sección («Shorts», «Historial»).
  static const TextStyle sectionTitle = TextStyle(
    fontSize: 23,
    fontWeight: FontWeight.w700,
    letterSpacing: -0.4,
    height: 1.15,
  );
}

ThemeData ytTheme(Brightness brightness) {
  final dark = brightness == Brightness.dark;
  final background = dark ? YtColors.darkBackground : YtColors.lightBackground;
  final surface = dark ? YtColors.darkSurface : YtColors.lightSurface;
  final text = dark ? YtColors.darkText : YtColors.lightText;
  final secondary = dark ? YtColors.darkSecondary : YtColors.lightSecondary;
  final outline = dark ? YtColors.darkOutline : YtColors.lightOutline;
  return ThemeData(
    brightness: brightness,
    scaffoldBackgroundColor: background,
    useMaterial3: true,
    // Transiciones de página iOS (deslizar + parallax) también en
    // Android: es parte del lenguaje, no un detalle.
    pageTransitionsTheme: const PageTransitionsTheme(
      builders: {
        TargetPlatform.android: CupertinoPageTransitionsBuilder(),
        TargetPlatform.iOS: CupertinoPageTransitionsBuilder(),
      },
    ),
    colorScheme: ColorScheme(
      brightness: brightness,
      primary: text,
      onPrimary: background,
      secondary: secondary,
      onSecondary: background,
      error: YtColors.systemRed,
      onError: Colors.white,
      surface: background,
      onSurface: text,
      surfaceContainerLowest: background,
      surfaceContainerLow: dark
          ? const Color(0xFF121214)
          : const Color(0xFFF7F7F9),
      surfaceContainer: surface,
      surfaceContainerHigh: dark
          ? const Color(0xFF2C2C2E)
          : const Color(0xFFE9E9EE),
      surfaceContainerHighest: dark
          ? const Color(0xFF3A3A3C)
          : const Color(0xFFE5E5EA),
      onSurfaceVariant: secondary,
      outline: outline,
      outlineVariant: outline,
      tertiary: YtColors.red,
      onTertiary: Colors.white,
    ),
    // Escala iOS de Music (1.0.8+81: todo un pelín más grande) con
    // pesos y tracking SF: títulos apretados y pesados, cuerpo
    // regular, etiquetas semibold.
    textTheme: TextTheme(
      displayLarge: TextStyle(
        fontSize: 58,
        fontWeight: FontWeight.w700,
        letterSpacing: -1.2,
        height: 1.05,
        color: text,
      ),
      displayMedium: TextStyle(
        fontSize: 47,
        fontWeight: FontWeight.w700,
        letterSpacing: -1,
        height: 1.08,
        color: text,
      ),
      displaySmall: TextStyle(
        fontSize: 38,
        fontWeight: FontWeight.w700,
        letterSpacing: -0.8,
        height: 1.1,
        color: text,
      ),
      headlineLarge: TextStyle(
        fontSize: 34,
        fontWeight: FontWeight.w800,
        letterSpacing: -0.8,
        height: 1.12,
        color: text,
      ),
      headlineMedium: TextStyle(
        fontSize: 30,
        fontWeight: FontWeight.w700,
        letterSpacing: -0.6,
        height: 1.15,
        color: text,
      ),
      headlineSmall: TextStyle(
        fontSize: 25,
        fontWeight: FontWeight.w700,
        letterSpacing: -0.5,
        height: 1.18,
        color: text,
      ),
      titleLarge: TextStyle(
        fontSize: 23,
        fontWeight: FontWeight.w700,
        letterSpacing: -0.4,
        height: 1.2,
        color: text,
      ),
      // Título de tarjeta de video: 17 semibold apretado, como iOS.
      titleMedium: TextStyle(
        fontSize: 17,
        fontWeight: FontWeight.w600,
        letterSpacing: -0.3,
        height: 1.25,
        color: text,
      ),
      titleSmall: TextStyle(
        fontSize: 15.5,
        fontWeight: FontWeight.w600,
        letterSpacing: -0.2,
        height: 1.3,
        color: text,
      ),
      bodyLarge: TextStyle(
        fontSize: 17,
        letterSpacing: -0.2,
        height: 1.35,
        color: text,
      ),
      bodyMedium: TextStyle(
        fontSize: 15.5,
        letterSpacing: -0.1,
        height: 1.35,
        color: text,
      ),
      bodySmall: TextStyle(fontSize: 13.5, height: 1.35, color: secondary),
      labelLarge: TextStyle(
        fontSize: 15,
        fontWeight: FontWeight.w600,
        letterSpacing: -0.2,
        color: text,
      ),
      labelMedium: TextStyle(
        fontSize: 13,
        fontWeight: FontWeight.w600,
        color: text,
      ),
      labelSmall: TextStyle(
        fontSize: 12,
        fontWeight: FontWeight.w600,
        color: text,
      ),
    ),
    // Color explícito siempre (lección 1.0.8+82 de Music: sin color
    // los iconos caen al negro por defecto y se ven prietos).
    iconTheme: IconThemeData(size: 26, color: text),
    primaryIconTheme: IconThemeData(size: 26, color: text),
    appBarTheme: AppBarTheme(
      backgroundColor: background,
      foregroundColor: text,
      elevation: 0,
      scrolledUnderElevation: 0,
      centerTitle: false,
      titleTextStyle: TextStyle(
        fontSize: 20,
        fontWeight: FontWeight.w700,
        letterSpacing: -0.4,
        color: text,
      ),
    ),
    dividerTheme: DividerThemeData(color: outline, thickness: 0.5, space: 0),
    // Botones pastilla iOS (valores de Music): 52 de alto, w600.
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        minimumSize: const Size(64, 52),
        padding: const EdgeInsets.symmetric(horizontal: 22, vertical: 14),
        shape: const StadiumBorder(),
        textStyle: const TextStyle(
          fontSize: 16.5,
          fontWeight: FontWeight.w600,
          letterSpacing: -0.3,
        ),
      ),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        minimumSize: const Size(64, 52),
        padding: const EdgeInsets.symmetric(horizontal: 22, vertical: 14),
        shape: const StadiumBorder(),
        textStyle: const TextStyle(
          fontSize: 16.5,
          fontWeight: FontWeight.w600,
          letterSpacing: -0.3,
        ),
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(
        minimumSize: const Size(48, 44),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
        shape: const StadiumBorder(),
        textStyle: const TextStyle(
          fontSize: 16,
          fontWeight: FontWeight.w600,
          letterSpacing: -0.3,
        ),
      ),
    ),
    dialogTheme: DialogThemeData(
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(28)),
      titleTextStyle: TextStyle(
        fontSize: 20,
        fontWeight: FontWeight.w700,
        letterSpacing: -0.4,
        color: text,
      ),
      contentTextStyle: TextStyle(fontSize: 15.5, height: 1.35, color: text),
    ),
    // Sin splash Material: la respuesta táctil es el press con
    // resorte de Mornye/PocoyiPressable, como en Music.
    splashColor: Colors.transparent,
    highlightColor: text.withValues(alpha: dark ? 0.08 : 0.06),
    hoverColor: Colors.transparent,
    // Switch Material de reserva en verde iOS (el de verdad en
    // Ajustes es Ios27Switch de Mornye).
    switchTheme: SwitchThemeData(
      thumbColor: const WidgetStatePropertyAll(Colors.white),
      trackColor: WidgetStateProperty.resolveWith(
        (states) => states.contains(WidgetState.selected)
            ? (dark ? const Color(0xFF30D158) : YtColors.systemGreen)
            : YtColors.systemGray.withValues(alpha: dark ? 0.36 : 0.22),
      ),
      trackOutlineColor: const WidgetStatePropertyAll(Colors.transparent),
    ),
    progressIndicatorTheme: ProgressIndicatorThemeData(color: secondary),
    // Mensajes de abajo estilo iOS: pastilla flotante redondeada,
    // nada de la barra Android pegada al borde (como Music).
    snackBarTheme: SnackBarThemeData(
      backgroundColor: dark ? const Color(0xE62C2C2E) : const Color(0xE61C1C1E),
      contentTextStyle: const TextStyle(
        color: Colors.white,
        fontSize: 16,
        fontWeight: FontWeight.w500,
        letterSpacing: -0.2,
      ),
      behavior: SnackBarBehavior.floating,
      elevation: 0,
      insetPadding: const EdgeInsets.fromLTRB(24, 0, 24, 28),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(28),
        side: BorderSide(color: Colors.white.withValues(alpha: 0.14)),
      ),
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

  /// Superficie de tarjeta/grupo iOS sobre el fondo agrupado.
  Color get ytCard => isDark ? YtColors.darkSurface : YtColors.lightSurface;

  /// Separador hairline iOS.
  Color get ytSeparator =>
      isDark ? YtColors.darkOutline : YtColors.lightOutline;
}
