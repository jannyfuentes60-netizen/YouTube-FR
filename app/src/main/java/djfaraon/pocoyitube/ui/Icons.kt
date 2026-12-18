package djfaraon.pocoyitube.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Iconos propios dibujados con ImageVector/Path, estilo outline
 * oficial de YouTube, rellenos al seleccionar. Sin
 * material-icons-extended (pesa y se ve genérico).
 * Viewport 24, trazo 1.8 con extremos redondos.
 */
private fun icon(
    name: String,
    filled: Boolean = false,
    block: PathBuilder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f,
).apply {
    path(
        fill = if (filled) SolidColor(Color.Black) else null,
        stroke = if (filled) null else SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathFillType = PathFillType.EvenOdd,
        pathBuilder = block,
    )
}.build()

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, true, true, cx + r, cy)
    arcTo(r, r, 0f, true, true, cx - r, cy)
    close()
}

private fun PathBuilder.roundRect(x: Float, y: Float, w: Float, h: Float, r: Float) {
    moveTo(x + r, y)
    lineTo(x + w - r, y)
    quadTo(x + w, y, x + w, y + r)
    lineTo(x + w, y + h - r)
    quadTo(x + w, y + h, x + w - r, y + h)
    lineTo(x + r, y + h)
    quadTo(x, y + h, x, y + h - r)
    lineTo(x, y + r)
    quadTo(x, y, x + r, y)
    close()
}

private fun PathBuilder.playTriangle(cx: Float = 12f, cy: Float = 12f, s: Float = 4.2f) {
    moveTo(cx - s * 0.75f, cy - s)
    lineTo(cx + s, cy)
    lineTo(cx - s * 0.75f, cy + s)
    close()
}

private fun PathBuilder.homePath() {
    moveTo(3.5f, 10.8f)
    lineTo(12f, 3.5f)
    lineTo(20.5f, 10.8f)
    lineTo(20.5f, 20.5f)
    lineTo(14.8f, 20.5f)
    lineTo(14.8f, 14.8f)
    lineTo(9.2f, 14.8f)
    lineTo(9.2f, 20.5f)
    lineTo(3.5f, 20.5f)
    close()
}

private fun PathBuilder.shortsPath() {
    // Rectángulo vertical redondeado con play adentro, como el oficial.
    roundRect(5.5f, 2.8f, 13f, 18.4f, 4.5f)
    playTriangle(12.3f, 12f, 3.6f)
}

private fun PathBuilder.subsPath() {
    // Dos rectángulos encimados con play, como el oficial.
    moveTo(7.5f, 3.8f)
    lineTo(18.5f, 3.8f)
    quadTo(20.5f, 3.8f, 20.5f, 5.8f)
    lineTo(20.5f, 15f)
    roundRect(3.5f, 7f, 14f, 13.2f, 2.5f)
    playTriangle(10.8f, 13.6f, 3.2f)
}

private fun PathBuilder.likePath() {
    moveTo(6.5f, 21f)
    lineTo(6.5f, 11.5f)
    lineTo(11.2f, 4.2f)
    curveTo(11.6f, 3.6f, 12.6f, 3.5f, 13.1f, 4.1f)
    curveTo(13.7f, 4.8f, 13.8f, 5.8f, 13.4f, 7f)
    lineTo(12.7f, 9.2f)
    lineTo(19.3f, 9.2f)
    curveTo(20.5f, 9.2f, 21.3f, 10.2f, 21.1f, 11.4f)
    lineTo(19.9f, 18.9f)
    curveTo(19.7f, 20.1f, 18.7f, 21f, 17.5f, 21f)
    close()
    moveTo(3.2f, 11.5f)
    lineTo(3.2f, 21f)
}

object YtIcons {
    val Home = icon("home") { homePath() }
    val HomeFilled = icon("homeFilled", filled = true) { homePath() }
    val Shorts = icon("shorts") { shortsPath() }
    // Relleno con el play en hueco (EvenOdd).
    val ShortsFilled = icon("shortsFilled", filled = true) { shortsPath() }
    val Subs = icon("subs") { subsPath() }
    val SubsFilled = icon("subsFilled", filled = true) { subsPath() }

    val Plus = icon("plus") {
        moveTo(12f, 5f); lineTo(12f, 19f)
        moveTo(5f, 12f); lineTo(19f, 12f)
    }
    val Search = icon("search") {
        circle(10.8f, 10.8f, 6.8f)
        moveTo(15.9f, 15.9f); lineTo(21f, 21f)
    }
    val Kebab = icon("kebab", filled = true) {
        circle(12f, 5f, 1.7f); circle(12f, 12f, 1.7f); circle(12f, 19f, 1.7f)
    }
    val Like = icon("like") { likePath() }
    val LikeFilled = icon("likeFilled", filled = true) { likePath() }
    // Dislike = like girado 180° (se dibuja volteado a mano).
    val Dislike = icon("dislike") {
        moveTo(17.5f, 3f)
        lineTo(17.5f, 12.5f)
        lineTo(12.8f, 19.8f)
        curveTo(12.4f, 20.4f, 11.4f, 20.5f, 10.9f, 19.9f)
        curveTo(10.3f, 19.2f, 10.2f, 18.2f, 10.6f, 17f)
        lineTo(11.3f, 14.8f)
        lineTo(4.7f, 14.8f)
        curveTo(3.5f, 14.8f, 2.7f, 13.8f, 2.9f, 12.6f)
        lineTo(4.1f, 5.1f)
        curveTo(4.3f, 3.9f, 5.3f, 3f, 6.5f, 3f)
        close()
        moveTo(20.8f, 12.5f)
        lineTo(20.8f, 3f)
    }
    val DislikeFilled = icon("dislikeFilled", filled = true) {
        moveTo(17.5f, 3f)
        lineTo(17.5f, 12.5f)
        lineTo(12.8f, 19.8f)
        curveTo(12.4f, 20.4f, 11.4f, 20.5f, 10.9f, 19.9f)
        curveTo(10.3f, 19.2f, 10.2f, 18.2f, 10.6f, 17f)
        lineTo(11.3f, 14.8f)
        lineTo(4.7f, 14.8f)
        curveTo(3.5f, 14.8f, 2.7f, 13.8f, 2.9f, 12.6f)
        lineTo(4.1f, 5.1f)
        curveTo(4.3f, 3.9f, 5.3f, 3f, 6.5f, 3f)
        close()
        moveTo(20.8f, 12.5f)
        lineTo(20.8f, 3f)
    }
    val Share = icon("share") {
        // Flecha curva oficial de compartir.
        moveTo(13.5f, 5.2f)
        lineTo(20.5f, 12f)
        lineTo(13.5f, 18.8f)
        lineTo(13.5f, 14.6f)
        curveTo(8.8f, 14.6f, 5.6f, 16.4f, 3.5f, 20.2f)
        curveTo(4.2f, 13.8f, 7.4f, 9.8f, 13.5f, 9.4f)
        close()
    }
    val Download = icon("download") {
        moveTo(12f, 3.5f); lineTo(12f, 15f)
        moveTo(7.2f, 10.8f); lineTo(12f, 15.6f); lineTo(16.8f, 10.8f)
        moveTo(4f, 19.5f); lineTo(20f, 19.5f)
    }
    val Comment = icon("comment") {
        roundRect(3.5f, 4.5f, 17f, 12f, 3f)
        moveTo(8f, 16.5f)
        lineTo(8f, 20.5f)
        lineTo(13f, 16.5f)
    }
    val Play = icon("play", filled = true) { playTriangle(12.4f, 12f, 5.4f) }
    val Pause = icon("pause", filled = true) {
        roundRect(6.5f, 5f, 3.6f, 14f, 1.2f)
        roundRect(13.9f, 5f, 3.6f, 14f, 1.2f)
    }
    val Next = icon("next", filled = true) {
        playTriangle(10f, 12f, 5f)
        roundRect(16.4f, 5.5f, 2.6f, 13f, 1f)
    }
    val Fullscreen = icon("fullscreen") {
        moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f)
        moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f)
        moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f)
        moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f)
    }
    val Pip = icon("pip") {
        roundRect(3f, 5f, 18f, 14f, 2.5f)
        moveTo(12.5f, 12.5f)
        lineTo(18f, 12.5f)
        lineTo(18f, 16.5f)
        lineTo(12.5f, 16.5f)
        close()
    }
    val Settings = icon("settings") {
        circle(12f, 12f, 3.2f)
        // Ocho dientes del engrane.
        for (a in 0 until 8) {
            val rad = Math.toRadians(a * 45.0)
            val x1 = 12f + 6.4f * kotlin.math.cos(rad).toFloat()
            val y1 = 12f + 6.4f * kotlin.math.sin(rad).toFloat()
            val x2 = 12f + 8.8f * kotlin.math.cos(rad).toFloat()
            val y2 = 12f + 8.8f * kotlin.math.sin(rad).toFloat()
            moveTo(x1, y1); lineTo(x2, y2)
        }
    }
    val Back = icon("back") {
        moveTo(19.5f, 12f); lineTo(5f, 12f)
        moveTo(11f, 5.5f); lineTo(4.5f, 12f); lineTo(11f, 18.5f)
    }
    val Close = icon("close") {
        moveTo(6f, 6f); lineTo(18f, 18f)
        moveTo(18f, 6f); lineTo(6f, 18f)
    }
    val Check = icon("check") {
        moveTo(4.5f, 12.5f); lineTo(9.5f, 17.5f); lineTo(19.5f, 6.5f)
    }
    val Person = icon("person") {
        circle(12f, 8f, 4f)
        moveTo(4.5f, 20.5f)
        curveTo(5.5f, 16.8f, 8.4f, 15f, 12f, 15f)
        curveTo(15.6f, 15f, 18.5f, 16.8f, 19.5f, 20.5f)
    }
    val PersonFilled = icon("personFilled", filled = true) {
        circle(12f, 8f, 4f)
        moveTo(4.5f, 20.5f)
        curveTo(5.5f, 16.8f, 8.4f, 15f, 12f, 15f)
        curveTo(15.6f, 15f, 18.5f, 16.8f, 19.5f, 20.5f)
        close()
    }
    val History = icon("history") {
        moveTo(4.2f, 5.5f)
        curveTo(6f, 3.8f, 8.8f, 3f, 12f, 3f)
        arcTo(9f, 9f, 0f, true, true, 12f, 21f)
        arcTo(9f, 9f, 0f, true, true, 3.2f, 9.5f)
        moveTo(3f, 4f); lineTo(3.2f, 9.5f); lineTo(8.5f, 8.8f)
        moveTo(12f, 7.5f); lineTo(12f, 12f); lineTo(15.5f, 14f)
    }
    val Sliders = icon("sliders") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(4f, 12f); lineTo(20f, 12f)
        moveTo(4f, 17f); lineTo(20f, 17f)
        circle(9f, 7f, 2.2f)
        circle(15.5f, 12f, 2.2f)
        circle(7.5f, 17f, 2.2f)
    }
    val Speed = icon("speed") {
        // Velocímetro oficial: semicírculo + aguja.
        moveTo(3.5f, 17.5f)
        arcTo(8.5f, 8.5f, 0f, false, true, 20.5f, 17.5f)
        moveTo(12f, 17.5f); lineTo(16.2f, 10.8f)
        circle(12f, 17.5f, 1.1f)
    }
    val Heart = icon("heart", filled = true) {
        moveTo(12f, 20.5f)
        curveTo(5f, 15.5f, 3f, 11.8f, 3f, 8.6f)
        curveTo(3f, 5.9f, 5.1f, 4f, 7.7f, 4f)
        curveTo(9.6f, 4f, 11.2f, 5.1f, 12f, 6.6f)
        curveTo(12.8f, 5.1f, 14.4f, 4f, 16.3f, 4f)
        curveTo(18.9f, 4f, 21f, 5.9f, 21f, 8.6f)
        curveTo(21f, 11.8f, 19f, 15.5f, 12f, 20.5f)
        close()
    }
    val ChevronDown = icon("chevronDown") {
        moveTo(5.5f, 9f); lineTo(12f, 15.5f); lineTo(18.5f, 9f)
    }
    val ChevronRight = icon("chevronRight") {
        moveTo(9f, 5.5f); lineTo(15.5f, 12f); lineTo(9f, 18.5f)
    }
    val Link = icon("link") {
        moveTo(10f, 14f); lineTo(14f, 10f)
        moveTo(11.5f, 7.5f)
        lineTo(13.2f, 5.8f)
        curveTo(15.2f, 3.8f, 18.4f, 3.8f, 20.2f, 5.8f)
        curveTo(22f, 7.8f, 22f, 11f, 20.2f, 12.8f)
        lineTo(18.5f, 14.5f)
        moveTo(12.5f, 16.5f)
        lineTo(10.8f, 18.2f)
        curveTo(8.8f, 20.2f, 5.6f, 20.2f, 3.8f, 18.2f)
        curveTo(2f, 16.2f, 2f, 13f, 3.8f, 11.2f)
        lineTo(5.5f, 9.5f)
    }
    val Eye = icon("eye") {
        moveTo(2.5f, 12f)
        curveTo(5.5f, 6.5f, 9f, 4.5f, 12f, 4.5f)
        curveTo(15f, 4.5f, 18.5f, 6.5f, 21.5f, 12f)
        curveTo(18.5f, 17.5f, 15f, 19.5f, 12f, 19.5f)
        curveTo(9f, 19.5f, 5.5f, 17.5f, 2.5f, 12f)
        close()
        circle(12f, 12f, 3f)
    }
    val Moon = icon("moon") {
        moveTo(20f, 14.5f)
        curveTo(18.8f, 18.4f, 15.4f, 20.8f, 11.4f, 20.8f)
        arcTo(8.8f, 8.8f, 0f, true, true, 3.2f, 12f)
        curveTo(3.2f, 8f, 5.6f, 4.6f, 9.5f, 3.4f)
        curveTo(7.8f, 5.4f, 7f, 8.2f, 7.6f, 11f)
        curveTo(8.4f, 14.8f, 11.8f, 17.2f, 15.8f, 17.4f)
        curveTo(17.4f, 17.4f, 18.9f, 16.4f, 20f, 14.5f)
        close()
    }
    val Logout = icon("logout") {
        moveTo(15f, 4f)
        lineTo(19f, 4f)
        quadTo(20.5f, 4f, 20.5f, 5.5f)
        lineTo(20.5f, 18.5f)
        quadTo(20.5f, 20f, 19f, 20f)
        lineTo(15f, 20f)
        moveTo(10.5f, 8f); lineTo(15.5f, 12f); lineTo(10.5f, 16f)
        moveTo(15.5f, 12f); lineTo(3.5f, 12f)
    }
    val Trash = icon("trash") {
        moveTo(4f, 6.5f); lineTo(20f, 6.5f)
        moveTo(9.5f, 6.5f); lineTo(10.2f, 3.8f); lineTo(13.8f, 3.8f); lineTo(14.5f, 6.5f)
        moveTo(6f, 6.5f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 6.5f)
        moveTo(10f, 10.5f); lineTo(10.4f, 16.5f)
        moveTo(14f, 10.5f); lineTo(13.6f, 16.5f)
    }
    val Upload = icon("upload") {
        moveTo(12f, 15.5f); lineTo(12f, 4f)
        moveTo(7.2f, 8.2f); lineTo(12f, 3.5f); lineTo(16.8f, 8.2f)
        moveTo(4f, 16f); lineTo(4f, 19f)
        quadTo(4f, 20.5f, 5.5f, 20.5f)
        lineTo(18.5f, 20.5f)
        quadTo(20f, 20.5f, 20f, 19f)
        lineTo(20f, 16f)
    }
    val Clock = icon("clock") {
        circle(12f, 12f, 8.8f)
        moveTo(12f, 7.5f); lineTo(12f, 12f); lineTo(15.5f, 14f)
    }

    // Flecha circular de retroceder (el "10" va como texto encima).
    val Rewind = icon("rewind") {
        moveTo(12f, 4.5f)
        arcTo(7.5f, 7.5f, 0f, true, false, 4.5f, 12f)
        arcTo(7.5f, 7.5f, 0f, true, false, 12f, 19.5f)
        arcTo(7.5f, 7.5f, 0f, true, false, 19.5f, 12f)
        moveTo(12f, 1.8f); lineTo(12f, 7.2f)
        moveTo(9.2f, 4.5f); lineTo(14.8f, 4.5f)
    }
    val Forward = icon("forward") {
        moveTo(12f, 4.5f)
        arcTo(7.5f, 7.5f, 0f, true, true, 19.5f, 12f)
        arcTo(7.5f, 7.5f, 0f, true, true, 12f, 19.5f)
        arcTo(7.5f, 7.5f, 0f, true, true, 4.5f, 12f)
        moveTo(12f, 1.8f); lineTo(12f, 7.2f)
        moveTo(9.2f, 4.5f); lineTo(14.8f, 4.5f)
    }
    // Completar sugerencia (flecha diagonal oficial).
    val ArrowUpRight = icon("arrowUpRight") {
        moveTo(6f, 18f); lineTo(18f, 6f)
        moveTo(9.5f, 5.5f); lineTo(18.5f, 5.5f); lineTo(18.5f, 14.5f)
    }
    // Lista de reproducción (biblioteca).
    val Playlist = icon("playlist") {
        moveTo(3.5f, 6f); lineTo(13f, 6f)
        moveTo(3.5f, 10.5f); lineTo(13f, 10.5f)
        moveTo(3.5f, 15f); lineTo(9f, 15f)
        playTriangle(16.8f, 16.5f, 4.2f)
    }
    // Campana de notificaciones (solo si hay acción real detrás).
    val Bell = icon("bell") {
        moveTo(6f, 16.5f)
        curveTo(7.5f, 14.5f, 8f, 12.5f, 8f, 10f)
        curveTo(8f, 6.8f, 9.8f, 4.8f, 12f, 4.8f)
        curveTo(14.2f, 4.8f, 16f, 6.8f, 16f, 10f)
        curveTo(16f, 12.5f, 16.5f, 14.5f, 18f, 16.5f)
        close()
        moveTo(10f, 19.5f)
        curveTo(10.6f, 20.7f, 13.4f, 20.7f, 14f, 19.5f)
    }
    // Tres puntos horizontales (menú del reproductor oficial).
    val MoreHoriz = icon("moreHoriz", filled = true) {
        circle(5f, 12f, 1.7f); circle(12f, 12f, 1.7f); circle(19f, 12f, 1.7f)
    }
    // Anterior (fullscreen).
    val Prev = icon("prev", filled = true) {
        roundRect(5f, 5.5f, 2.6f, 13f, 1f)
        moveTo(19f, 6.5f); lineTo(10.5f, 12f); lineTo(19f, 17.5f); close()
    }
}
