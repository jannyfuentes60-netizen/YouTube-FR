package djfaraon.pocoyitube.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
