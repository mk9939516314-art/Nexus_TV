package com.nexustv.player.data.network

import com.nexustv.player.domain.model.StreamStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.BufferedSource
import java.util.Locale
import java.util.concurrent.TimeUnit

data class StreamProbe(val url: String, val referrer: String?, val userAgent: String?)

data class HealthResult(val status: StreamStatus, val latencyMs: Long?, val message: String)

/**
 * Probes stream URLs. A stream is only reported as WORKING when it actually answered with
 * stream data (an HLS playlist with media segments, or non-HTML media bytes). Everything
 * else is BROKEN with the reason. Nothing is marked working without being tested.
 */
class StreamHealthChecker(baseClient: OkHttpClient) {

    private val client = baseClient.newBuilder()
        .cache(null)
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun checkAll(
        probes: List<StreamProbe>,
        concurrency: Int = 8,
        onResult: (StreamProbe, HealthResult) -> Unit = { _, _ -> },
    ): Map<String, HealthResult> = coroutineScope {
        val semaphore = Semaphore(concurrency)
        probes.map { probe ->
            async {
                semaphore.withPermit {
                    val r = check(probe)
                    onResult(probe, r)
                    probe.url to r
                }
            }
        }.awaitAll().toMap()
    }

    suspend fun check(probe: StreamProbe): HealthResult = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        try {
            checkInternal(probe.url, probe, depth = 0, started)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            HealthResult(StreamStatus.BROKEN, null, NetworkErrors.describe(e))
        }
    }

    private suspend fun checkInternal(url: String, probe: StreamProbe, depth: Int, started: Long): HealthResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", probe.userAgent?.takeIf { it.isNotBlank() } ?: DEFAULT_UA)
            .apply { probe.referrer?.takeIf { it.isNotBlank() }?.let { header("Referer", it) } }
            .build()

        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) {
                return HealthResult(StreamStatus.BROKEN, elapsed(started), NetworkErrors.describeHttp(response.code))
            }
            val body = response.body ?: return HealthResult(StreamStatus.BROKEN, elapsed(started), "Empty response")
            val bytes = readUpTo(body.source(), MAX_BYTES)
            val latency = elapsed(started)
            if (bytes.isEmpty()) return HealthResult(StreamStatus.BROKEN, latency, "The server sent no data")

            val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
            val head = String(bytes, Charsets.UTF_8).trimStart('﻿', ' ', '\n', '\r', '\t')
            val looksHls = head.startsWith("#EXTM3U") || "mpegurl" in contentType

            if (looksHls) {
                if (!head.startsWith("#EXTM3U")) {
                    return HealthResult(StreamStatus.BROKEN, latency, "Invalid HLS playlist")
                }
                if ("#EXT-X-STREAM-INF" in head && depth == 0) {
                    val variant = firstVariant(head) ?: return HealthResult(StreamStatus.BROKEN, latency, "HLS playlist has no variants")
                    val resolved = response.request.url.resolve(variant)?.toString()
                        ?: return HealthResult(StreamStatus.BROKEN, latency, "Bad variant URL")
                    val inner = checkInternal(resolved, probe, depth + 1, started)
                    return if (inner.status == StreamStatus.WORKING) inner.copy(message = "Live check passed (HLS)") else inner
                }
                return if ("#EXTINF" in head || "#EXT-X-TARGETDURATION" in head) {
                    HealthResult(StreamStatus.WORKING, latency, "Live check passed (HLS)")
                } else {
                    HealthResult(StreamStatus.BROKEN, latency, "HLS playlist has no media segments")
                }
            }
            if (contentType.startsWith("text/html") || head.startsWith("<!doctype", ignoreCase = true) || head.startsWith("<html", ignoreCase = true)) {
                return HealthResult(StreamStatus.BROKEN, latency, "Returned a web page, not a stream")
            }
            return HealthResult(StreamStatus.WORKING, latency, "Live check passed")
        }
    }

    private fun firstVariant(playlist: String): String? {
        val lines = playlist.lineSequence().map { it.trim() }.toList()
        for (i in lines.indices) {
            if (lines[i].startsWith("#EXT-X-STREAM-INF")) {
                for (j in i + 1 until lines.size) {
                    val l = lines[j]
                    if (l.isEmpty()) continue
                    if (l.startsWith("#")) continue
                    return l
                }
            }
        }
        return null
    }

    private fun readUpTo(source: BufferedSource, max: Long): ByteArray {
        val buffer = Buffer()
        while (buffer.size < max) {
            val read = source.read(buffer, minOf(8192L, max - buffer.size))
            if (read == -1L) break
        }
        return buffer.readByteArray()
    }

    private fun elapsed(started: Long) = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

    companion object {
        const val DEFAULT_UA = "NexusTV/1.0 (Android) ExoPlayer"
        private const val MAX_BYTES = 48L * 1024
    }
}
