package com.nexustv.player.data.network

import com.nexustv.player.data.parser.M3uParser
import com.nexustv.player.domain.model.StreamStatus
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NetworkTest {
    private lateinit var server: MockWebServer
    private val client = OkHttpClient()

    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() { server.shutdown() }

    private val playlist = "#EXTM3U\n#EXTINF:-1 tvg-country=\"IN\",Desi\nhttps://x/1.m3u8\n#EXTINF:-1 tvg-country=\"US\",Foreign\nhttps://x/2.m3u8\n"

    @Test fun fetchFiltersAndReturnsCacheHeaders() = runTest {
        server.enqueue(MockResponse().setBody(playlist).setHeader("ETag", "\"v1\""))
        val r = PlaylistFetcher(client, M3uParser()).fetch(server.url("/p.m3u").toString(), null, null) { it.tvgCountry == "IN" }
        r as FetchResult.Success
        assertEquals(listOf("Desi"), r.entries.map { it.name })
        assertEquals(2, r.totalEntries)
        assertEquals("\"v1\"", r.etag)
    }

    @Test fun conditionalGetReturnsNotModified() = runTest {
        server.enqueue(MockResponse().setResponseCode(304))
        val r = PlaylistFetcher(client, M3uParser()).fetch(server.url("/p.m3u").toString(), "\"v1\"", null) { true }
        assertEquals(FetchResult.NotModified, r)
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test fun httpErrorBecomesFailure() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        val r = PlaylistFetcher(client, M3uParser()).fetch(server.url("/missing").toString(), null, null) { true }
        assertTrue(r is FetchResult.Failure)
    }

    @Test fun hlsMasterFollowedToMediaPlaylist() = runTest {
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nlow/index.m3u8\n"))
        server.enqueue(MockResponse().setBody("#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nseg1.ts\n"))
        val r = StreamHealthChecker(client).check(StreamProbe(server.url("/live/master.m3u8").toString(), null, null))
        assertEquals(StreamStatus.WORKING, r.status)
        server.takeRequest()
        assertEquals("/live/low/index.m3u8", server.takeRequest().path)
    }

    @Test fun htmlPageIsNotAStream() = runTest {
        server.enqueue(MockResponse().setBody("<!doctype html><html>blocked</html>").setHeader("Content-Type", "text/html"))
        val r = StreamHealthChecker(client).check(StreamProbe(server.url("/x").toString(), null, null))
        assertEquals(StreamStatus.BROKEN, r.status)
    }

    @Test fun serverErrorIsBroken() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        val r = StreamHealthChecker(client).check(StreamProbe(server.url("/x").toString(), null, null))
        assertEquals(StreamStatus.BROKEN, r.status)
    }
}
