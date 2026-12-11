package com.faouzi.tv.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class CatalogLiveEndpointTest {
    @Test fun existingPlainAddressesAreNotChanged() {
        assertEquals("https://example.test/portal/live/test/simple/12.m3u8",
            CatalogLiveEndpoint.url("https://example.test/portal/", "test", "simple", 12, "m3u8"))
    }
    @Test fun reservedSymbolsStayInsideCredentialSegments() {
        val address = CatalogLiveEndpoint.url("https://example.test/prefix", "fake/a", "b?#%+\$é", 12, "ts").toHttpUrl()
        assertEquals(listOf("prefix","live","fake/a","b?#%+\$é","12.ts"), address.pathSegments)
        assertNull(address.query); assertNull(address.fragment)
    }
    @Test fun noUrlOrSecretGoesIntoQueryOrFragment() {
        val address = CatalogLiveEndpoint.url("https://example.test/prefix?fake=1#area", "viewer", "demo", 12, "ts").toHttpUrl()
        assertEquals("/prefix/live/viewer/demo/12.ts", address.encodedPath)
        assertNull(address.query); assertNull(address.fragment)
    }
    @Test fun autoUsesOnlyDeclaredFormats() {
        assertEquals(listOf("ts"),CatalogLiveEndpoint.supportedFormats(
            listOf("m3u8","ts"), CatalogLiveEndpoint.knownFormats(listOf("MPEGTS"))))
    }
    @Test fun explicitUnsupportedFormatDoesNotBecomeAnotherRequest() {
        assertTrue(CatalogLiveEndpoint.supportedFormats(listOf("m3u8"), setOf("ts")).isEmpty())
    }
    @Test fun unknownCapabilitiesPreserveExistingOrder() {
        assertEquals(listOf("m3u8","ts"),CatalogLiveEndpoint.supportedFormats(
            listOf("m3u8","ts"), CatalogLiveEndpoint.knownFormats(listOf("MP4"))))
    }
    @Test fun refusalIsPreservedByTheLocalTestServer() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403))
            val url = CatalogLiveEndpoint.url(server.url("/test/").toString(),"demo/a","not?real#","7".toInt(),"ts")
            OkHttpClient().newCall(Request.Builder().url(url).build()).execute().use { assertEquals(403,it.code) }
            val request=server.takeRequest()
            assertEquals("/test/live/demo%2Fa/not%3Freal%23/7.ts",request.path)
            assertEquals(1,server.requestCount)
        }
    }
}
