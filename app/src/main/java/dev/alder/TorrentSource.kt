package dev.alder

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.CancellationException

internal val supportsTorrentPlayback get() = false // engine removed

private const val CANCEL_POLL = 200L
private fun logInfo(message: String) {
    runCatching { android.util.Log.i("Alder", message) }
}
private val episodeMarker = Regex("""(?i)(?<![a-z0-9])(?:s(\d+)[ ._-]*e(\d+)|(\d{1,2})x(\d+))(?!\d)""")
private val episodeRange = Regex("""(?i)^(?:[ ._]*e\d+|[ ._]*-[ ._]*e?\d+(?![a-z0-9]))""")
private val videoExtensions = setOf("mkv", "mp4", "avi", "webm", "mov", "m4v", "ts", "m2ts", "mpg", "mpeg", "wmv", "flv", "ogv", "vob", "3gp")

/** Closes [opened] when the caller is already [stale], returning whether it was stale. */
internal fun closeStaleOpen(opened: Opened?, stale: Boolean): Boolean {
    if (!stale) return false
    opened?.close()
    return true
}

/** Variant of [Stream.open] that stops waiting on a torrent as soon as [canceled] turns true. */
internal fun Stream.open(context: Context, episode: Pair<Int, Int>? = null, canceled: () -> Boolean): Opened =
    torrent?.open(context, filename, episode, canceled) ?: Opened(url, headers)

internal suspend fun <T> withCancellation(
    canceled: () -> Boolean,
    pollMs: Long = CANCEL_POLL,
    block: suspend CoroutineScope.() -> T,
): T = coroutineScope {
    if (canceled()) throw CancellationException("torrent open canceled")
    val work = async { block() }
    val watcher = launch {
        while (work.isActive) {
            if (canceled()) {
                work.cancel(CancellationException("torrent open canceled"))
                break
            }
            delay(pollMs)
        }
    }
    try {
        work.await()
    } finally {
        watcher.cancel()
    }
}

@Suppress("UNUSED_PARAMETER")
internal fun torrentEpisodeFileIndex(files: List<Any>, episode: Pair<Int, Int>): Int? = null

class TorrentSource private constructor(val infoHash: String, val fileIndex: Int?, internal val trackers: List<String>) {
    // The add-on's trackers, then a few public ones (as NuvioTV does): add-ons often name one tracker or none.
    val magnet: String get() = buildString {
        append("magnet:?xt=urn:btih:").append(infoHash)
        (trackers + PUBLIC_TRACKERS).distinct().forEach { append("&tr=").append(URLEncoder.encode(it, "UTF-8")) }
    }

    fun toJson() = JSONObject().put("infoHash", infoHash).put("fileIdx", fileIndex)
        .put("sources", JSONArray(trackers.map { "tracker:$it" }))

    /** Torrent engine not available in this build — always throws. */
    @Suppress("UNUSED_PARAMETER")
    fun open(context: Context, filename: String? = null, episode: Pair<Int, Int>? = null, canceled: () -> Boolean = { false }): Opened =
        throw UnsupportedOperationException("Torrent engine not available")

    companion object {
        private val hashFormat = Regex("[0-9a-fA-F]{40}")
        private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

        private val PUBLIC_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.demonii.com:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
        )

        fun isTorrentUrl(url: String) = url.startsWith("magnet:", ignoreCase = true) ||
            url.startsWith("torrent:", ignoreCase = true)

        fun from(json: JSONObject): TorrentSource? {
            val uri = json.text("url")?.takeIf(::isTorrentUrl)?.let {
                runCatching { URI(it) }.getOrNull()
            }
            val magnetParams = uri?.takeIf { it.scheme.equals("magnet", ignoreCase = true) }
                ?.rawSchemeSpecificPart?.takeIf { it.startsWith('?') }?.drop(1)?.split('&').orEmpty()
            fun magnetValues(key: String) = magnetParams.asSequence().filter { it.startsWith("$key=") }
                .mapNotNull { runCatching { URLDecoder.decode(it.substringAfter('='), "UTF-8") }.getOrNull() }
            val btih = "urn:btih:"
            val magnetHash = magnetValues("xt").filter { it.startsWith(btih, ignoreCase = true) }
                .firstNotNullOfOrNull { magnetInfoHash(it.drop(btih.length)) }
            val torrentHash = uri?.takeIf { it.scheme.equals("torrent", ignoreCase = true) }
                ?.rawAuthority?.takeIf(hashFormat::matches)
            val hash = json.text("infoHash")?.takeIf(hashFormat::matches) ?: magnetHash ?: torrentHash ?: return null
            val index = json.text("fileIdx")?.let { it.toIntOrNull()?.takeIf { i -> i >= 0 } ?: return null }
            val addonTrackers = json.optJSONArray("sources").strings().asSequence()
                .filter { it.startsWith("tracker:") }.map { it.removePrefix("tracker:") }
            val trackers = (magnetValues("tr") + addonTrackers)
                .filter { tracker ->
                    tracker.length <= 512 && runCatching {
                        val uri = URI(tracker)
                        uri.scheme in setOf("http", "https", "udp") && uri.host != null
                    }.getOrDefault(false)
                }.distinct().take(16).toList()
            return TorrentSource(hash.lowercase(), index, trackers)
        }

        private fun magnetInfoHash(hash: String): String? {
            if (hashFormat.matches(hash)) return hash
            val base32 = hash.uppercase()
            if (base32.length != 32 || base32.any { it !in BASE32 }) return null
            // Eight base32 digits encode five bytes, which are ten hex digits.
            return base32.chunked(8).joinToString("") { digits ->
                digits.fold(0L) { value, digit -> (value shl 5) or BASE32.indexOf(digit).toLong() }
                    .toString(16).padStart(10, '0')
            }
        }
    }
}
