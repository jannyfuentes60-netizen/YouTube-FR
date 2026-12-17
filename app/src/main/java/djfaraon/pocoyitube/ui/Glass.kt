package djfaraon.pocoyitube.ui

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import djfaraon.pocoyitube.core.GlassMode
import djfaraon.pocoyitube.core.Prefs

/**
 * Liquid glass REAL con Backdrop de Kyant0 (el motor de
 * BitChord/Mornye): vibrancy + blur 8dp + lens 24dp/24dp con
 * depthEffect, highlight y sombra por defecto de la librería.
 *
 * Costo en gama baja (Galaxy A07): el vidrio va SOLO en barras,
 * pills, menús y miniplayer, nunca en cada tarjeta. El backdrop
 * raíz se crea una vez en App y viaja por CompositionLocal.
 *
 * Modos (Prefs.glassMode): FULL = blur + refracción; FROST =
 * solo blur (escarchado); OFF o API < 31 = superficie sólida
 * translúcida sin backdrop (el blur de la librería exige API 31
 * y el lens API 33; abajo de eso no se registra la capa).
 */
val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * El lens de Backdrop es un RuntimeShader AGSL (API 33+). En
 * MediaTek/Mali de gama baja (Galaxy A07, Helio G99) ese shader
 * es el sospechoso #1 del crash instantáneo de la 0.2.0 al abrir:
 * la primera composición dibuja barra superior + barra inferior
 * + pastilla + botón +, todos con lens. Ahí se queda blur +
 * vibrancy + highlight (vidrio escarchado real, sin refracción)
 * hasta tener el crash log que lo confirme o lo descarte.
 */
private fun lensSafe(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val hw = (Build.HARDWARE + " " + Build.BOARD + " " +
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else "")
        .lowercase()
    return !(hw.contains("mt6") || hw.contains("mt8") ||
        hw.contains("mediatek") || hw.contains("mali"))
}

/** ¿Vale la pena registrar la capa de fondo para el vidrio? */
fun glassLayerEnabled(): Boolean =
    Prefs.glassMode != GlassMode.OFF && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Modifier de vidrio. [shape] debe ser redondeada
 * (RoundedCornerShape/CircleShape): el lens de Backdrop calcula
 * la refracción desde los radios de esquina y truena con otra.
 * [strong] sube el tinte para hojas/menús que necesitan lectura.
 */
@Composable
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    backdrop: Backdrop? = LocalBackdrop.current,
): Modifier {
    val pal = palette
    val mode = Prefs.glassMode
    if (backdrop == null || mode == GlassMode.OFF ||
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    ) {
        return this
            .background(pal.glassSolid, shape)
            .border(0.5.dp, pal.glassBorder, shape)
    }
    val tint = if (strong) pal.glassTintStrong else pal.glassTint
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(8.dp.toPx())
            if (mode == GlassMode.FULL && lensSafe()) {
                lens(24.dp.toPx(), 24.dp.toPx(), depthEffect = true)
            }
        },
        highlight = { Highlight.Default },
        shadow = { Shadow.Default },
        onDrawSurface = { drawRect(tint) },
    )
}

/** Superficie de vidrio con contenido recortado a la forma. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(modifier.glass(shape, strong).clip(shape)) { content() }
}

/**
 * Toque sensible: la base se encoge con spring al presionar,
 * como BitChord/Mornye. Sin ripple de Material (eso es Android
 * stock, no liquid glass).
 */
@Composable
fun Modifier.pressable(
    scaleDown: Float = 0.96f,
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) scaleDown else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "pressScale",
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}
