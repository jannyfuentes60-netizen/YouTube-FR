package djfaraon.pocoyitube.player

import androidx.media3.common.C
import djfaraon.pocoyitube.AppLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Selección de formatos: avc1 por hardware, mp4a, progresivo. */
class StreamPickTest {
    private fun v(itag: Int, height: Int, codec: String = "avc1.640028") =
        StreamFormat(itag, "https://example.invalid/v$itag",
            "video/mp4; codecs=\"$codec\"", height = height)

    private fun a(itag: Int, bitrate: Long, codec: String = "mp4a.40.2") =
        StreamFormat(itag, "https://example.invalid/a$itag",
            "audio/mp4; codecs=\"$codec\"", bitrate = bitrate)

    private val streams = ResolvedStreams(
        videoId = "OrCBJcbnjB0",
        videoFormats = listOf(
            v(160, 144), v(133, 240), v(134, 360), v(135, 480),
            v(136, 720), v(137, 1080),
            v(248, 1080, "vp09.00.40.08"),
        ),
        audioFormats = listOf(a(139, 48_000), a(140, 128_000),
            a(251, 160_000, "opus")),
        progressive = listOf(v(18, 360), v(22, 720)),
    )

    @Test
    fun alturasRealesAvc1() {
        assertEquals(listOf(144, 240, 360, 480, 720, 1080), streams.heights())
    }

    @Test
    fun pickRespetaTopeYPrefiereMp4a() {
        val (video, audio) = streams.pick(720)!!
        assertEquals(136, video.itag)
        assertEquals(140, audio!!.itag)
    }

    @Test
    fun pick1080() {
        val (video, _) = streams.pick(1080)!!
        assertEquals(137, video.itag)
    }

    @Test
    fun progresivoSiNoHayAdaptivo() {
        val only = ResolvedStreams(
            videoId = "x", progressive = listOf(v(18, 360), v(22, 720))
        )
        val (video, audio) = only.pick(1080)!!
        assertEquals(22, video.itag)
        assertNull(audio)
    }

    @Test
    fun nuncaArribaDe1080AunqueElCapPidaMas() {
        // «La mejor» en Ajustes manda cap=2160: el motor acota a
        // 1080 (avc1 por hardware en gama baja, lo probado).
        val with1440 = streams.copy(
            videoFormats = streams.videoFormats + v(264, 1440),
        )
        assertEquals(
            listOf(144, 240, 360, 480, 720, 1080), with1440.heights(),
        )
        assertEquals(137, with1440.pick(2160)!!.first.itag)
    }

    @Test
    fun headersDelClienteQueResolvio() {
        val resolved = streams.copy(
            clientUsed = "IOS",
            userAgent = "UA-IOS",
        )
        assertEquals(
            mapOf(
                "User-Agent" to "UA-IOS",
                "Origin" to "https://www.youtube.com",
                "Referer" to "https://www.youtube.com/",
            ),
            resolved.headers(),
        )
    }
}

/** Escalera exacta de la Flutter que ya reproduce en el A07. */
class LadderTest {
    @Test
    fun sinSesion() {
        assertEquals(
            listOf("IOS", "ANDROID", "ANDROID_VR", "VISIONOS"),
            StreamResolver.ladderTags(hasSession = false),
        )
    }

    @Test
    fun conSesionAnonimoPrimero() {
        assertEquals(
            listOf(
                "IOS", "ANDROID",
                "ANDROID+sesión", "IOS+sesión",
                "ANDROID_VR", "VISIONOS",
            ),
            StreamResolver.ladderTags(hasSession = true),
        )
    }

    @Test
    fun reintentoExcluyeElClienteQueTrono() {
        assertEquals(
            listOf(
                "ANDROID", "ANDROID+sesión", "IOS+sesión",
                "ANDROID_VR", "VISIONOS",
            ),
            StreamResolver.ladderTags(
                hasSession = true, exclude = setOf("IOS"),
            ),
        )
    }

    @Test
    fun sondaSinBytesNoCuentaComoBuena() {
        assertTrue(StreamResolver.probeOk(206 to ""))
        assertTrue(StreamResolver.probeOk(200 to ""))
        assertFalse(StreamResolver.probeOk(200 to "sin bytes"))
        assertFalse(StreamResolver.probeOk(403 to "Forbidden"))
        assertFalse(StreamResolver.probeOk(0 to "timeout"))
    }
}

/** Rangos cerrados de 1 MiB: abierto/sin Range = 403 googlevideo. */
class RangeChunksTest {
    @Test
    fun soloGooglevideoLargoSeParte() {
        assertTrue(
            RangeChunks.needsChunking(
                "rr1---sn.googlevideo.com", C.LENGTH_UNSET.toLong(),
            )
        )
        assertTrue(
            RangeChunks.needsChunking(
                "rr1---sn.googlevideo.com", 5L * 1024 * 1024,
            )
        )
        assertFalse(
            RangeChunks.needsChunking("rr1---sn.googlevideo.com", 1000)
        )
        assertFalse(
            RangeChunks.needsChunking(
                "example.com", C.LENGTH_UNSET.toLong(),
            )
        )
    }

    @Test
    fun rangosCerradosDe1MiBEncadenados() {
        val unset = C.LENGTH_UNSET.toLong()
        assertEquals(1024L * 1024L, RangeChunks.chunkLength(true, unset))
        assertEquals(
            1024L * 1024L,
            RangeChunks.chunkLength(true, 3L * 1024 * 1024),
        )
        // El último rango es lo que falta, nunca abierto.
        assertEquals(123L, RangeChunks.chunkLength(true, 123L))
        assertEquals(unset, RangeChunks.chunkLength(false, unset))
    }

    @Test
    fun totalDesdeContentRange() {
        assertEquals(
            340930148L,
            RangeChunks.totalFromContentRange(
                "bytes 0-1048575/340930148"
            ),
        )
        assertNull(RangeChunks.totalFromContentRange("bytes 0-1/*"))
        assertNull(RangeChunks.totalFromContentRange(null))
    }
}

/** El log de reproducción nunca lleva URLs ni cookies. */
class AppLogSanitizeTest {
    @Test
    fun quitaUrlsYCookies() {
        val clean = AppLog.sanitize(
            "ERROR https://rr1.googlevideo.com/videoplayback?sig=x " +
                "Cookie: SAPISID=secreto Authorization: SAPISIDHASH abc"
        )
        assertFalse(clean.contains("googlevideo"))
        assertFalse(clean.contains("secreto"))
        assertTrue(clean.contains("<url>"))
    }
}
