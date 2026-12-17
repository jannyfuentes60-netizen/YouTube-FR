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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import djfaraon.pocoyitube.core.Device
import djfaraon.pocoyitube.core.GlassMode
import djfaraon.pocoyitube.core.Prefs

/**
 * Liquid glass con Backdrop de Kyant0 (el motor de
 * BitChord/Mornye): vibrancy + blur 8dp + lens 24dp/24dp con
 * depthEffect, highlight y sombra por defecto de la librería.
 *
 * PERO en MediaTek/Mali (Galaxy A07) eso mató la app al abrir en
 * la 0.2.0 y la 0.2.1, sin crash log Java: muerte nativa/GPU al
 * primer frame, cuando layerBackdrop graba la pantalla completa
 * y barra superior + barra inferior + pastilla + botón + aplican
 * RenderEffect (vibrancy+blur, lens en FULL) sobre esa capa.
 * La 0.2.2 arrancó segura sin backdrop y abrió. La 0.2.3 lo
 * intentó DIFERIDO a los ~3 s (solo blur) y el log real del
 * A07 (SM-A075M, MT6789, 2026-12-17) lo condenó: dos arranques
 * seguidos llegaron a «9 activando backdrop diferido» y nunca
 * a «10 backdrop diferido vivo». El backdrop de Kyant0 mata el
 * Mali aunque sea diferido y solo blur. Desde la 0.2.4 en
 * MediaTek/Mali va APAGADO por defecto, sin activación
 * automática: solo entra si el usuario lo activa explícito en
 * Ajustes, con aviso de que puede cerrar la app. El vidrio por
 * defecto ahí es el seguro mejorado (translúcido con highlight
 * y borde con luz, sin shaders). En no-MediaTek FULL sigue
 * completo desde el arranque.
 *
 * Modos (Prefs.glassMode): FULL = blur + refracción; FROST =
 * solo blur (escarchado); OFF = superficie sólida. API < 31 =
 * vidrio seguro (el blur exige API 31, el lens API 33).
 */
val LocalBackdrop = compositionLocalOf<Backdrop?> { null }

/** ¿Se puede usar el backdrop real (capa grabada + RenderEffect)? */
fun backdropAllowed(): Boolean {
    if (Prefs.glassMode == GlassMode.OFF) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    // En MediaTek/Mali: SOLO con elección explícita en Ajustes.
    // Ni al primer frame ni diferido: el log real de la 0.2.3
    // probó que activar el backdrop (solo blur, a los 3 s)
    // mata el proceso en el A07 sin dejar crash log Java.
    if (Device.isMediaTekMali && !Prefs.glassExplicit) {
        return false
    }
    return true
}

/** ¿Vale la pena registrar la capa de fondo para el vidrio? */
fun glassLayerEnabled(): Boolean = backdropAllowed()

/**
 * El lens es un RuntimeShader AGSL (API 33+): fuera en
 * MediaTek/Mali siempre, aunque el usuario active el backdrop.
 */
private fun lensSafe(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !Device.isMediaTekMali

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
    if (mode == GlassMode.OFF) {
        return this
            .background(pal.glassSolid, shape)
            .border(0.5.dp, pal.glassBorder, shape)
    }
    if (backdrop == null || !backdropAllowed()) {
        return safeGlass(shape, strong)
    }
    val tint = if (strong) pal.glassTintStrong else pal.glassTint
    return this.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            if (Device.isMediaTekMali) {
                // Solo blur, fuerte y translúcido tipo BitChord:
                // sin vibrancy ni lens (menos shaders sobre el
                // Mali; el lens ya probó matar el arranque).
                blur(16.dp.toPx())
            } else {
                vibrancy()
                blur(12.dp.toPx())
                if (mode == GlassMode.FULL && lensSafe()) {
                    lens(24.dp.toPx(), 24.dp.toPx(), depthEffect = true)
                }
            }
        },
        highlight = { Highlight.Default },
        shadow = { Shadow.Default },
        onDrawSurface = { drawRect(tint) },
    )
}

/**
 * Vidrio seguro sin backdrop: sombra suave, degradado
 * translúcido con luz arriba (highlight) y borde 3D en
 * degradado (brillo arriba, caída abajo). Dibujo normal de
 * Compose, cero shader: no puede matar el GPU al primer frame,
 * pero se sigue viendo vidrio, no una pastilla plana.
 */
@Composable
private fun Modifier.safeGlass(shape: Shape, strong: Boolean): Modifier {
    val pal = palette
    // Más translúcido que la 0.2.2 (que se veía plano): el
    // contenido se insinúa detrás, con brillo diagonal tipo
    // reflejo y borde con luz arriba. Sin blur real no hay
    // escarchado, pero tampoco pastilla opaca de Temu.
    val top = if (strong) pal.glassSafeTop.copy(alpha = 0.94f)
    else pal.glassSafeTop
    val bottom = if (strong) pal.glassSafeBottom.copy(alpha = 0.92f)
    else pal.glassSafeBottom
    val sheen = if (pal.dark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.55f)
    }
    val borderTop = if (pal.dark) {
        Color.White.copy(alpha = 0.42f)
    } else {
        Color.White.copy(alpha = 0.95f)
    }
    val borderBottom = if (pal.dark) {
        Color.White.copy(alpha = 0.06f)
    } else {
        Color.Black.copy(alpha = 0.12f)
    }
    return this
        .shadow(
            elevation = 14.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.40f),
            spotColor = Color.Black.copy(alpha = 0.40f),
        )
        .background(
            Brush.verticalGradient(
                0f to top,
                0.45f to top.copy(alpha = top.alpha * 0.88f),
                1f to bottom,
            ),
            shape,
        )
        .background(
            Brush.linearGradient(
                listOf(
                    sheen,
                    Color.Transparent,
                    Color.Transparent,
                    sheen.copy(alpha = sheen.alpha * 0.35f),
                ),
            ),
            shape,
        )
        .border(
            width = 1.dp,
            brush = Brush.verticalGradient(listOf(borderTop, borderBottom)),
            shape = shape,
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
