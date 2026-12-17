package djfaraon.pocoyitube.core

import android.os.Build

/**
 * Detección del equipo para el arranque seguro del vidrio.
 *
 * La 0.2.0/0.2.1 se cerraban al instante en el Galaxy A07
 * (MediaTek Helio G99 / Mali-G57) sin dejar crash log Java: la
 * muerte es nativa/GPU, no una excepción. El sospechoso es el
 * backdrop de Kyant0: layerBackdrop graba la pantalla completa
 * en una GraphicsLayer y cada barra/pastilla aplica encima un
 * RenderEffect (vibrancy + blur, y lens en FULL) sobre esa capa
 * al primer frame. Quitar solo el lens (0.2.1) no bastó.
 *
 * En MediaTek/Mali el vidrio arranca SEGURO (translúcido con
 * borde/highlight dibujados normal, sin capa grabada ni
 * RenderEffect) y el backdrop real solo se activa si el usuario
 * lo elige explícitamente en Ajustes. En el resto de equipos
 * FULL sigue como estaba.
 */
object Device {

    val isMediaTekMali: Boolean by lazy {
        val parts = mutableListOf(Build.HARDWARE, Build.BOARD, Build.DEVICE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            parts += Build.SOC_MODEL
            parts += Build.SOC_MANUFACTURER
        }
        val hw = parts.joinToString(" ").lowercase()
        hw.contains("mediatek") || hw.contains("helio") ||
            hw.contains("mt6") || hw.contains("mt8") ||
            hw.contains("mali")
    }

    /** Línea de equipo para logs/breadcrumbs. */
    fun describe(): String = buildString {
        append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ")
        append("${Build.MANUFACTURER} ${Build.MODEL} ")
        append("hardware=${Build.HARDWARE} board=${Build.BOARD}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            append(" soc=${Build.SOC_MODEL} socMaker=${Build.SOC_MANUFACTURER}")
        }
        append(" mediaTekMali=$isMediaTekMali")
    }
}
