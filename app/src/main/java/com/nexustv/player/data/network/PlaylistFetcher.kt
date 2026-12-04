package com.nexustv.player.data.network

import com.nexustv.player.data.parser.M3uEntry
import com.nexustv.player.data.parser.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import kotlin.coroutines.coroutineContext

sealed interface FetchResult {
    data class Success(
        val entries: List<M3uEntry>,
        val totalEntries: Int,
        val malformed: Int,
        val etag: String?,
        val lastModified: String?,
        val epgUrl: String?,
    ) : FetchResult

    data object NotModified : FetchResult
    data class Failure(val message: String) : FetchResult
}

/**
 * Downloads a playlist and parses it as it streams in, keeping only the entries [accept] approves.
 * Uses ETag / Last-Modified so unchanged playlists aren't downloaded again.
 */
class PlaylistFetcher(
    private val client: OkHttpClient,
    private val parser: M3uParser,
) {
    suspend fun fetch(
        url: String,
        etag: String?,
        lastModified: String?,
        accept: (M3uEntry) -> Boolean,
    ): FetchResult = withContext(Dispatchers.IO) {
        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Cache-Control", "no-cache")
                .apply {
                    etag?.let { header("If-None-Match", it) }
                    lastModified?.let { header("If-Modified-Since", it) }
                }
                .build()
        } catch (e: IllegalArgumentException) {
            return@withContext FetchResult.Failure("Invalid playlist URL")
        }

        try {
            client.newCall(request).await().use { response ->
                if (response.code == 304) return@withContext FetchResult.NotModified
                if (!response.isSuccessful) {
                    return@withContext FetchResult.Failure(NetworkErrors.describeHttp(response.code))
                }
                val body = response.body ?: return@withContext FetchResult.Failure("Empty response from server")
                val job = coroutineContext[Job]
                val kept = ArrayList<M3uEntry>()
                val stats = body.charStream().buffered(64 * 1024).use { reader ->
                    parser.parse(reader, isCancelled = { job?.isActive == false }) { entry ->
                        if (accept(entry)) kept += entry
                    }
                }
                if (job?.isActive == false) return@withContext FetchResult.Failure("Cancelled")
                if (!stats.hadHeader && stats.entries == 0) {
                    return@withContext FetchResult.Failure("The file is not a valid M3U playlist")
                }
                FetchResult.Success(
                    entries = kept,
                    totalEntries = stats.entries,
                    malformed = stats.malformed,
                    etag = response.header("ETag"),
                    lastModified = response.header("Last-Modified"),
                    epgUrl = stats.epgUrl,
                )
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            FetchResult.Failure(NetworkErrors.describe(e))
        }
    }

    companion object {
        const val USER_AGENT = "NexusTV/1.0 (Android; +playlist-manager)"
    }
}
