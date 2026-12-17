package djfaraon.pocoyitube.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Parser contra respuestas reales capturadas en vivo (2026-12-17). */
class InnerTubeParserTest {
    private fun fixture(name: String): JSONObject {
        val candidates = listOf(
            File("src/test/resources/fixtures/$name"),
            File("app/src/test/resources/fixtures/$name"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: javaClass.classLoader
                ?.getResourceAsStream("fixtures/$name")
                ?.let { return JSONObject(it.bufferedReader().readText()) }
            ?: error("fixture $name no encontrado")
        return JSONObject(file.readText())
    }

    @Test
    fun searchFixtureParseaVideosYShorts() {
        val page = parsePage(fixture("search.json"))
        assertTrue("videos: ${page.videos.size}", page.videos.isNotEmpty())
        assertTrue(page.videos.all { it.id.length == 11 && it.title.isNotBlank() })
        assertTrue("shorts: ${page.shorts.size}", page.shorts.isNotEmpty())
        assertTrue(page.shorts.all { it.isShort })
    }

    @Test
    fun nextFixtureParseaWatchYRelacionados() {
        val info = parseWatch(fixture("next.json"))
        assertTrue("related: ${info.related.size}", info.related.isNotEmpty())
        assertTrue(info.related.all { it.id.length == 11 })
    }

    @Test
    fun sugerenciasParsean() {
        val raw = """window.google.ac.h(["payaso",[["payaso de rodeo",0],["payaso",0]],{}])"""
        assertEquals(listOf("payaso de rodeo", "payaso"), parseSuggestions(raw))
    }

    @Test
    fun vistasCortasComoElOficial() {
        assertEquals("6,2 M de vistas", shortViews("6.200.000 visualizaciones"))
        assertEquals("92 mil vistas", shortViews("92.171 visualizaciones"))
    }
}
