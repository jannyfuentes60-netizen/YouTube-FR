package djfaraon.pocoyitube.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class GlassMode { FULL, FROST, OFF }

/**
 * Ajustes locales (como BitChord: grupos de vidrio en Ajustes).
 * Estado Compose respaldado en SharedPreferences; sin Material You
 * ni alternador de temas del sistema: el vidrio se queda.
 */
object Prefs {
    private const val NAME = "pocoyitube_prefs"

    var darkTheme by mutableStateOf(true)
        private set
    var glassMode by mutableStateOf(GlassMode.FULL)
        private set
    /**
     * true solo si el usuario eligió el modo de vidrio en Ajustes.
     * En MediaTek/Mali (A07) el backdrop real (blur de shader
     * sobre capa de pantalla completa) mató la app al abrir sin
     * dejar log Java, así que ahí el vidrio arranca seguro y el
     * backdrop solo entra con elección explícita del usuario.
     */
    var glassExplicit by mutableStateOf(false)
        private set
    var backgroundPlayback by mutableStateOf(true)
        private set
    var pipAuto by mutableStateOf(true)
        private set
    var autoplayNext by mutableStateOf(true)
        private set
    /** Tope de calidad preferido (altura); 0 = la mejor. */
    var qualityCap by mutableIntStateOf(1080)
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        // Defensivo ante datos heredados de la 0.1.0 Flutter: un
        // valor guardado con otro tipo hace que getBoolean/getInt
        // lancen ClassCastException y la app no abra. Cada lectura
        // cae a su default si el tipo no coincide.
        darkTheme = runCatching { p.getBoolean("dark", true) }.getOrDefault(true)
        glassMode = runCatching {
            GlassMode.valueOf(p.getString("glass", "FULL") ?: "FULL")
        }.getOrDefault(GlassMode.FULL)
        glassExplicit =
            runCatching { p.getBoolean("glassExplicit", false) }.getOrDefault(false)
        backgroundPlayback =
            runCatching { p.getBoolean("background", true) }.getOrDefault(true)
        pipAuto = runCatching { p.getBoolean("pip", true) }.getOrDefault(true)
        autoplayNext =
            runCatching { p.getBoolean("autoplay", true) }.getOrDefault(true)
        qualityCap = runCatching { p.getInt("qualityCap", 1080) }.getOrDefault(1080)
    }

    private fun save(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().apply(block).apply()
    }

    fun setDark(context: Context, value: Boolean) {
        darkTheme = value; save(context) { putBoolean("dark", value) }
    }
    fun setGlass(context: Context, value: GlassMode) {
        glassMode = value
        glassExplicit = true
        save(context) {
            putString("glass", value.name)
            putBoolean("glassExplicit", true)
        }
    }
    fun setBackground(context: Context, value: Boolean) {
        backgroundPlayback = value; save(context) { putBoolean("background", value) }
    }
    fun setPip(context: Context, value: Boolean) {
        pipAuto = value; save(context) { putBoolean("pip", value) }
    }
    fun setAutoplay(context: Context, value: Boolean) {
        autoplayNext = value; save(context) { putBoolean("autoplay", value) }
    }
    fun setQualityCap(context: Context, value: Int) {
        qualityCap = value; save(context) { putInt("qualityCap", value) }
    }

    // Historial de búsqueda local.
    fun searchHistory(context: Context): List<String> =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .let { p ->
                runCatching { p.getString("searchHistory", "") }.getOrNull()
            }
            ?.split('\n')?.filter { it.isNotBlank() } ?: emptyList()

    fun addSearchHistory(context: Context, query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val next = (listOf(q) + searchHistory(context).filter { it != q }).take(12)
        save(context) { putString("searchHistory", next.joinToString("\n")) }
    }

    fun clearSearchHistory(context: Context) {
        save(context) { remove("searchHistory") }
    }
}
