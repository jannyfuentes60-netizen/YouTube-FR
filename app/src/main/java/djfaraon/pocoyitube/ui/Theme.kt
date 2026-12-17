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

/** Rojo YouTube, acento mínimo (logo, progreso, EN VIVO). */
val YtRed = Color(0xFFFF0033)

/**
 * Paleta oficial de YouTube (oscuro #0F0F0F / claro blanco).
 * Sin Material You: los colores son los de YouTube, el vidrio
 * liquid glass va encima en barras, pills y menús.
 */
data class YtPalette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val chip: Color,
    val chipSelectedBg: Color,
    val chipSelectedText: Color,
    val text: Color,
    val subtext: Color,
    val divider: Color,
    val pill: Color,
    val subscribeBg: Color,
    val subscribeText: Color,
    val subscribedBg: Color,
    val subscribedText: Color,
    /** Superficie que tiñe el vidrio (drawBackdrop onDrawSurface). */
    val glassTint: Color,
    val glassTintStrong: Color,
    /** Superficie sólida cuando el vidrio está apagado o API < 31. */
    val glassSolid: Color,
    val glassBorder: Color,
    /**
     * Vidrio SEGURO (sin backdrop): degradado translúcido con luz
     * arriba y cuerpo abajo, para MediaTek/Mali y API < 31. Se
     * dibuja normal, sin shader ni capa grabada.
     */
    val glassSafeTop: Color,
    val glassSafeBottom: Color,
)

private val DarkPalette = YtPalette(
    dark = true,
    bg = Color(0xFF0F0F0F),
    surface = Color(0xFF1F1F1F),
    chip = Color(0xFF272727),
    chipSelectedBg = Color.White,
    chipSelectedText = Color(0xFF0F0F0F),
    text = Color.White,
    subtext = Color(0xFFAAAAAA),
    divider = Color(0xFF272727),
    pill = Color(0xFF272727),
    subscribeBg = Color.White,
    subscribeText = Color(0xFF0F0F0F),
    subscribedBg = Color(0xFF272727),
    subscribedText = Color.White,
    glassTint = Color.White.copy(alpha = 0.10f),
    glassTintStrong = Color.White.copy(alpha = 0.16f),
    glassSolid = Color(0xE61F1F1F),
    glassBorder = Color.White.copy(alpha = 0.14f),
    glassSafeTop = Color(0xF22B2B2B),
    glassSafeBottom = Color(0xE6181818),
)

private val LightPalette = YtPalette(
    dark = false,
    bg = Color.White,
    surface = Color(0xFFF2F2F2),
    chip = Color(0xFFF2F2F2),
    chipSelectedBg = Color(0xFF0F0F0F),
    chipSelectedText = Color.White,
    text = Color(0xFF0F0F0F),
    subtext = Color(0xFF606060),
    divider = Color(0xFFE5E5E5),
    pill = Color(0xFFF2F2F2),
    subscribeBg = Color(0xFF0F0F0F),
    subscribeText = Color.White,
    subscribedBg = Color(0xFFF2F2F2),
    subscribedText = Color(0xFF0F0F0F),
    // En claro el tinte blanco necesita más cuerpo para leerse
    // sobre miniaturas claras; el blur y el highlight hacen el resto.
    glassTint = Color.White.copy(alpha = 0.45f),
    glassTintStrong = Color.White.copy(alpha = 0.60f),
    glassSolid = Color(0xF2FFFFFF),
    glassBorder = Color.Black.copy(alpha = 0.08f),
    glassSafeTop = Color(0xF7FFFFFF),
    glassSafeBottom = Color(0xE6F2F2F2),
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
            primary = YtRed, background = pal.bg, surface = pal.surface,
            onBackground = pal.text, onSurface = pal.text,
        )
    } else {
        lightColorScheme(
            primary = YtRed, background = pal.bg, surface = pal.surface,
            onBackground = pal.text, onSurface = pal.text,
        )
    }
    // Roboto del sistema, como el YouTube oficial.
    val typography = Typography(
        titleMedium = TextStyle(
            fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium,
            fontSize = 16.sp, lineHeight = 22.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = FontFamily.Default, fontSize = 14.sp, lineHeight = 20.sp,
        ),
        bodySmall = TextStyle(
            fontFamily = FontFamily.Default, fontSize = 12.5.sp, lineHeight = 17.sp,
        ),
    )
    CompositionLocalProvider(LocalPalette provides pal) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
