package djfaraon.pocoyitube.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener

/**
 * Matemática pura de los rangos cerrados (testeable sin Android).
 * googlevideo rechaza Range abierto (bytes=0-) y sin Range con
 * 403 — probado en vivo en el A07 (Flutter 0.3.0/0.3.1) y desde
 * la VM 2026-12-18 —; Range cerrado acotado da 206. Cada lectura
 * larga se parte en rangos cerrados de 1 MiB encadenados.
 */
internal object RangeChunks {
    const val CHUNK_BYTES = 1024L * 1024L

    /** ¿Esta lectura necesita partirse en rangos cerrados? */
    fun needsChunking(host: String?, length: Long): Boolean =
        host.orEmpty().endsWith("googlevideo.com") &&
            (length == C.LENGTH_UNSET.toLong() || length > CHUNK_BYTES)

    /**
     * Largo del siguiente rango cerrado: 1 MiB, o lo que falte de
     * la lectura si es menos. Sin chunking se pide tal cual vino
     * (solo hosts que no son googlevideo).
     */
    fun chunkLength(chunked: Boolean, specRemaining: Long): Long = when {
        !chunked -> specRemaining
        specRemaining == C.LENGTH_UNSET.toLong() -> CHUNK_BYTES
        else -> minOf(CHUNK_BYTES, specRemaining)
    }

    /** Total del archivo desde un Content-Range «bytes a-b/total». */
    fun totalFromContentRange(contentRange: String?): Long? =
        contentRange?.substringAfterLast('/')?.trim()?.toLongOrNull()
}

/**
 * DataSource que acota cada petición a googlevideo a rangos
 * cerrados de 1 MiB encadenados, sin que el extractor note el
 * corte. Portado de la Flutter 0.3.1/0.4.0 (mismo código que ya
 * reproduce en el A07); los headers UA+Origin+Referer del cliente
 * que resolvió van en el factory delegado.
 *
 * Nota VM 2026-12-18: desde la IP de la VM, los formatos de
 * bitrate bajo (audio mp4a, video ≤360p) dan 403 al pedir desde
 * el offset 1 MiB en adelante, mientras ≥480p da 206 encadenado;
 * en el A07 la Flutter reproduce con este mismo esquema. Si en
 * el teléfono un cliente truena así, PlayerEngine reintenta con
 * el siguiente cliente de la escalera.
 */
@OptIn(UnstableApi::class)
internal class ChunkedHttpDataSource(
    private val httpFactory: DefaultHttpDataSource.Factory,
) : DataSource {
    private var delegate: HttpDataSource? = null
    private var originalSpec: DataSpec? = null
    private var openedUri: Uri? = null
    private var chunked = false
    private var specRemaining = C.LENGTH_UNSET.toLong()
    private var specOffset = 0L
    private var chunkRemaining = 0L
    private var chunkRead = 0L
    private val pendingListeners = mutableListOf<TransferListener>()

    private fun openChunk(): Long {
        val spec = originalSpec ?: return C.LENGTH_UNSET.toLong()
        val chunkLength = RangeChunks.chunkLength(chunked, specRemaining)
        val subSpec = DataSpec.Builder()
            .setUri(spec.uri)
            .setHttpRequestHeaders(spec.httpRequestHeaders)
            .setPosition(spec.position + specOffset)
            .setLength(chunkLength)
            .setKey(spec.key)
            .setFlags(spec.flags)
            .setCustomData(spec.customData)
            .build()
        val created = httpFactory.createDataSource()
        pendingListeners.forEach { created.addTransferListener(it) }
        delegate = created
        val result = try {
            created.open(subSpec)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            // 416 pasado el primer rango = se acabó el archivo
            // (el extractor pidió de más): EOF limpio, no error.
            if (specOffset > 0 && e.responseCode == 416) {
                chunkRemaining = 0L
                return 0L
            }
            throw e
        }
        chunkRead = 0L
        chunkRemaining = when {
            result != C.LENGTH_UNSET.toLong() -> result
            chunkLength != C.LENGTH_UNSET.toLong() -> chunkLength
            else -> Long.MAX_VALUE
        }
        return result
    }

    override fun open(dataSpec: DataSpec): Long {
        originalSpec = dataSpec
        openedUri = dataSpec.uri
        specOffset = 0L
        specRemaining = dataSpec.length
        chunked = RangeChunks.needsChunking(
            dataSpec.uri.host, dataSpec.length,
        )
        val result = openChunk()
        if (!chunked) return result
        if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            return dataSpec.length
        }
        val contentRange = delegate?.responseHeaders
            ?.entries?.firstOrNull { it.key.equals("Content-Range", true) }
            ?.value?.firstOrNull()
        val total = RangeChunks.totalFromContentRange(contentRange)
        return if (total != null && total > dataSpec.position) {
            total - dataSpec.position
        } else {
            C.LENGTH_UNSET.toLong()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        while (true) {
            if (chunkRemaining <= 0L) {
                if (specRemaining == 0L) return C.RESULT_END_OF_INPUT
                specOffset += chunkRead
                if (specRemaining != C.LENGTH_UNSET.toLong()) {
                    specRemaining -= chunkRead
                    if (specRemaining <= 0L) return C.RESULT_END_OF_INPUT
                }
                runCatching { delegate?.close() }
                delegate = null
                if (openChunk() == 0L) return C.RESULT_END_OF_INPUT
                continue
            }
            val toRead = minOf(length.toLong(), chunkRemaining)
                .coerceAtLeast(1L).toInt()
            val n = delegate?.read(buffer, offset, toRead) ?: -1
            if (n == C.RESULT_END_OF_INPUT) {
                chunkRemaining = 0L
                continue
            }
            if (n > 0) {
                chunkRemaining -= n
                chunkRead += n
            }
            return n
        }
    }

    override fun getUri(): Uri? = openedUri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        runCatching { delegate?.close() }
        delegate = null
        openedUri = null
        originalSpec = null
        chunkRemaining = 0L
        chunkRead = 0L
        specOffset = 0L
    }

    override fun addTransferListener(transferListener: TransferListener) {
        if (transferListener !in pendingListeners) {
            pendingListeners += transferListener
        }
        delegate?.addTransferListener(transferListener)
    }
}
