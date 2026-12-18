package djfaraon.pocoyitube.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.core.Prefs

/** Rojo YouTube oficial (logo, progreso, EN VIVO, Shorts). */
val YtRed = Color(0xFFFF0033)

/** Azul de enlaces/switches de YouTube. */
val YtBlue = Color(0xFF3EA6FF)

/**
 * Paleta plana oficial de YouTube, sin liquid glass (orden
 * 2026-12-18: interfaz exactamente como el oficial normal).
 * Oscuro: fondo #0F0F0F, hojas #212121, chips #272727,
 * texto secundario #AAAAAA. Claro: blanco, chips #F2F2F2,
 * secundario #606060. Roboto del sistema.
 */
data class YtPalette(
    val dark: Boolean,
    val bg: Color,
    /** Hojas inferiores, miniplayer, diálogos. */
    val sheet: Color,
    /** Tarjetas suaves (descripción, comentarios, banner). */
    val surface: Color,
    val chip: Color,
    val chipSelectedBg: Color,
    val chipSelectedText: Color,
    val text: Color,
    val subtext: Color,
    val divider: Color,
    val subscribeBg: Color,
    val subscribeText: Color,
    val subscribedBg: Color,
    val subscribedText: Color,
    /** Fondo de botones del rail de Shorts / sobre video. */
    val onVideoButton: Color,
)

private val DarkPalette = YtPalette(
    dark = true,
    bg = Color(0xFF0F0F0F),
    sheet = Color(0xFF212121),
    surface = Color(0xFF272727),
    chip = Color(0xFF272727),
    chipSelectedBg = Color.White,
    chipSelectedText = Color(0xFF0F0F0F),
    text = Color.White,
    subtext = Color(0xFFAAAAAA),
    divider = Color(0xFF272727),
    subscribeBg = Color.White,
    subscribeText = Color(0xFF0F0F0F),
    subscribedBg = Color(0xFF272727),
    subscribedText = Color.White,
    onVideoButton = Color.Black.copy(alpha = 0.35f),
)

private val LightPalette = YtPalette(
    dark = false,
    bg = Color.White,
    sheet = Color.White,
    surface = Color(0xFFF2F2F2),
    chip = Color(0xFFF2F2F2),
    chipSelectedBg = Color(0xFF0F0F0F),
    chipSelectedText = Color.White,
    text = Color(0xFF0F0F0F),
    subtext = Color(0xFF606060),
    divider = Color(0xFFE5E5E5),
    subscribeBg = Color(0xFF0F0F0F),
    subscribeText = Color.White,
    subscribedBg = Color(0xFFF2F2F2),
    subscribedText = Color(0xFF0F0F0F),
    onVideoButton = Color.Black.copy(alpha = 0.35f),
)

val LocalPalette = staticCompositionLocalOf<YtPalette> { DarkPalette }

/** Atajo: `val pal = palette` dentro de cualquier composable. */
val palette: YtPalette
    @Composable get() = LocalPalette.current

@Composable
fun PocoyiTheme(content: @Composable () -> Unit) {
    val pal = if (Prefs.darkTheme) DarkPalette else LightPalette
    val scheme = if (pal.dark) {
        darkColorScheme(
            primary = YtRed, background = pal.bg, surface = pal.sheet,
            onBackground = pal.text, onSurface = pal.text,
            surfaceVariant = pal.chip, onSurfaceVariant = pal.subtext,
            outline = pal.divider,
        )
    } else {
        lightColorScheme(
            primary = YtRed, background = pal.bg, surface = pal.sheet,
            onBackground = pal.text, onSurface = pal.text,
            surfaceVariant = pal.chip, onSurfaceVariant = pal.subtext,
            outline = pal.divider,
        )
    }
    // Roboto del sistema, escala oficial de YouTube.
    val typography = Typography(
        titleLarge = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold,
            fontSize = 20.sp, lineHeight = 26.sp,
        ),
        titleMedium = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,
            fontSize = 16.sp, lineHeight = 22.sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 24.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default, fontSize = 14.sp, lineHeight = 20.sp,
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.Default, fontSize = 12.sp, lineHeight = 16.sp,
        ),
        labelMedium = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,
            fontSize = 13.sp, lineHeight = 18.sp,
        ),
    )
    CompositionLocalProvider(LocalPalette provides pal) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
