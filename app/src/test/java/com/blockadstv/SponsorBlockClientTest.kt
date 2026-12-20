package com.blockadstv

import com.blockadstv.data.SponsorBlockClient
import com.blockadstv.model.AppSettings
import com.blockadstv.model.SponsorSegment
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

class SponsorBlockClientTest {

    @Test
    fun sha256Prefix_returnsFirstFourLowercaseHexChars() {
        val videoId = "dQw4w9WgXcQ"
        val fullHash = MessageDigest.getInstance("SHA-256")
            .digest(videoId.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val prefix = SponsorBlockClient.sha256Prefix(videoId)

        assertEquals(4, prefix.length)
        assertEquals(fullHash.substring(0, 4), prefix)
        assertEquals(prefix.lowercase(), prefix)
    }

    @Test
    fun isValidVideoId_acceptsValidAndRejectsInvalid() {
        assertTrue(SponsorBlockClient.isValidVideoId("dQw4w9WgXcQ"))
        assertTrue(SponsorBlockClient.isValidVideoId("abc_12-XYZ"))
        assertTrue(SponsorBlockClient.isValidVideoId("12345"))

        assertFalse(SponsorBlockClient.isValidVideoId(""))
        assertFalse(SponsorBlockClient.isValidVideoId("1234"))
        assertFalse(SponsorBlockClient.isValidVideoId("a".repeat(21)))
        assertFalse(SponsorBlockClient.isValidVideoId("abc'def"))
        assertFalse(SponsorBlockClient.isValidVideoId("abc def"))
        assertFalse(SponsorBlockClient.isValidVideoId("abc/def"))
        assertFalse(SponsorBlockClient.isValidVideoId("abc;alert(1)"))
    }

    @Test
    fun buildUrl_encodesSortedCategoriesAndPrefix() {
        val videoId = "dQw4w9WgXcQ"
        val categories = setOf("sponsor", "intro", "outro")

        val url = SponsorBlockClient.buildUrl(videoId, categories)
        val expectedPrefix = SponsorBlockClient.sha256Prefix(videoId)

        assertTrue(url.startsWith("https://sponsor.ajay.app/api/skipSegments/$expectedPrefix?categories="))
        val encodedPart = url.substringAfter("?categories=")
        val decodedCategories = URLDecoder.decode(encodedPart, StandardCharsets.UTF_8.name())
        val array = JSONArray(decodedCategories)
        assertEquals(3, array.length())
        assertEquals("intro", array.getString(0))
        assertEquals("outro", array.getString(1))
        assertEquals("sponsor", array.getString(2))
    }

    @Test
    fun parseSegmentsForVideo_filtersMatchingVideoIdAndAllowedCategories() {
        val json = """
            [
              {
                "videoID": "OTHER_VIDEO",
                "segments": [
                  { "category": "sponsor", "actionType": "skip", "segment": [0.0, 30.0] }
                ]
              },
              {
                "videoID": "TARGET_VID1",
                "segments": [
                  { "category": "outro", "actionType": "skip", "segment": [120.5, 135.0] },
                  { "category": "sponsor", "actionType": "skip", "segment": [10.0, 25.5] },
                  { "category": "music_offtopic", "actionType": "skip", "segment": [50.0, 70.0] }
                ]
              }
            ]
        """.trimIndent()

        val result = SponsorBlockClient.parseSegmentsForVideo(
            jsonBody = json,
            videoId = "TARGET_VID1",
            allowedCategories = setOf("sponsor", "outro")
        )

        assertEquals(2, result.size)
        // Sorted by startTime
        assertEquals(SponsorSegment(10.0, 25.5, "sponsor", "skip"), result[0])
        assertEquals(SponsorSegment(120.5, 135.0, "outro", "skip"), result[1])
    }

    @Test
    fun parseSegmentsForVideo_skipsInvalidSegments() {
        val json = """
            [
              {
                "videoID": "TARGET_VID1",
                "segments": [
                  { "category": "sponsor", "segment": [20.0, 20.0] },
                  { "category": "sponsor", "segment": [30.0, 15.0] },
                  { "category": "sponsor", "segment": [-5.0, 10.0] },
                  { "category": "sponsor", "segment": [5.0] },
                  { "category": "sponsor", "segment": [40.0, 55.0] }
                ]
              }
            ]
        """.trimIndent()

        val result = SponsorBlockClient.parseSegmentsForVideo(
            jsonBody = json,
            videoId = "TARGET_VID1",
            allowedCategories = setOf("sponsor")
        )

        assertEquals(1, result.size)
        assertEquals(40.0, result[0].startTime, 0.001)
        assertEquals(55.0, result[0].endTime, 0.001)
        assertEquals("skip", result[0].actionType)
    }

    @Test
    fun parseSegmentsForVideo_handlesMalformedAndEmptyJsonGracefully() {
        val allowed = AppSettings.DEFAULT_SB_CATEGORIES
        assertTrue(SponsorBlockClient.parseSegmentsForVideo("", "TARGET_VID1", allowed).isEmpty())
        assertTrue(SponsorBlockClient.parseSegmentsForVideo("[]", "TARGET_VID1", allowed).isEmpty())
        assertTrue(SponsorBlockClient.parseSegmentsForVideo("{not-an-array}", "TARGET_VID1", allowed).isEmpty())
        assertTrue(SponsorBlockClient.parseSegmentsForVideo("[{broken json", "TARGET_VID1", allowed).isEmpty())
        assertTrue(SponsorBlockClient.parseSegmentsForVideo("Not Found", "TARGET_VID1", allowed).isEmpty())
    }

    @Test
    fun fetchSegments_returnsEmptyListOn404() = runBlocking {
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body("Not Found".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val client = SponsorBlockClient(fakeClient)
        val segments = client.fetchSegments("dQw4w9WgXcQ", AppSettings.DEFAULT_SB_CATEGORIES)
        assertTrue(segments.isEmpty())
    }

    @Test
    fun fetchSegments_returnsEmptyListOn500() = runBlocking {
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Internal Server Error")
                    .body("Error".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val client = SponsorBlockClient(fakeClient)
        val segments = client.fetchSegments("dQw4w9WgXcQ", AppSettings.DEFAULT_SB_CATEGORIES)
        assertTrue(segments.isEmpty())
    }

    @Test
    fun fetchSegments_returnsParsedSegmentsOn200WithUserAgentHeader() = runBlocking {
        var capturedUserAgent: String? = null
        val payload = """
            [
              {
                "videoID": "dQw4w9WgXcQ",
                "segments": [
                  { "category": "sponsor", "actionType": "skip", "segment": [12.0, 28.5] }
                ]
              }
            ]
        """.trimIndent()

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedUserAgent = chain.request().header("User-Agent")
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(payload.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = SponsorBlockClient(fakeClient)
        val segments = client.fetchSegments("dQw4w9WgXcQ", setOf("sponsor"))

        assertEquals(SponsorBlockClient.USER_AGENT, capturedUserAgent)
        assertEquals(1, segments.size)
        assertEquals(SponsorSegment(12.0, 28.5, "sponsor", "skip"), segments[0])
    }

    @Test
    fun fetchSegments_skipsNetworkForInvalidVideoId() = runBlocking {
        var called = false
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                called = true
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("[]".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = SponsorBlockClient(fakeClient)
        val segments = client.fetchSegments("bad!", setOf("sponsor"))

        assertFalse(called)
        assertTrue(segments.isEmpty())
    }

    @Test
    fun appSettings_toJsonString_matchesJsEngineContract() {
        val defaults = AppSettings()
        val json = JSONObject(defaults.toJsonString())

        assertTrue(json.getBoolean("adBlockEnabled"))
        assertTrue(json.getBoolean("sponsorBlockEnabled"))
        assertTrue(json.getBoolean("toastEnabled"))
        val categories = json.getJSONArray("sbCategories")
        assertEquals(AppSettings.ALL_SB_CATEGORIES.size, categories.length())

        val custom = AppSettings(
            adBlockEnabled = false,
            sponsorBlockEnabled = true,
            toastEnabled = false,
            sbCategories = setOf("sponsor", "intro"),
            customUserAgent = "CustomUA/1.0"
        )
        val customJson = JSONObject(custom.toJsonString())
        assertFalse(customJson.getBoolean("adBlockEnabled"))
        assertTrue(customJson.getBoolean("sponsorBlockEnabled"))
        assertFalse(customJson.getBoolean("toastEnabled"))
        assertFalse(customJson.has("customUserAgent"))
        val customCats = customJson.getJSONArray("sbCategories")
        assertEquals(2, customCats.length())
        assertEquals("intro", customCats.getString(0))
        assertEquals("sponsor", customCats.getString(1))
    }

    @Test
    fun sponsorSegment_listToJsonArray_serializesExpectedFields() {
        val array = SponsorSegment.listToJsonArray(
            listOf(SponsorSegment(1.5, 10.25, "sponsor", "skip"))
        )
        assertEquals(1, array.length())
        val obj = array.getJSONObject(0)
        assertEquals(1.5, obj.getDouble("startTime"), 0.001)
        assertEquals(10.25, obj.getDouble("endTime"), 0.001)
        assertEquals("sponsor", obj.getString("category"))
        assertEquals("skip", obj.getString("actionType"))
    }
}
