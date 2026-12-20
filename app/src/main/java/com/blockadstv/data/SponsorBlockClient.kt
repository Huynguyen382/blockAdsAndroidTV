package com.blockadstv.data

import com.blockadstv.model.AppSettings
import com.blockadstv.model.SponsorSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class SponsorBlockClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    /**
     * Fetches skip segments for the given YouTube videoId using SponsorBlock's
     * privacy-preserving 4-char SHA-256 hash prefix endpoint.
     * Returns an empty list on HTTP 404, invalid input, network failure, or parse errors.
     */
    suspend fun fetchSegments(
        videoId: String,
        categories: Set<String> = AppSettings.DEFAULT_SB_CATEGORIES
    ): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (!isValidVideoId(videoId) || categories.isEmpty()) {
            return@withContext emptyList()
        }

        val url = buildUrl(videoId, categories)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> {
                        val body = response.body?.string().orEmpty()
                        parseSegmentsForVideo(body, videoId, categories)
                    }
                    404 -> emptyList()
                    else -> emptyList()
                }
            }
        } catch (_: IOException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }

    companion object {
        const val API_BASE_URL = "https://sponsor.ajay.app/api/skipSegments"
        const val USER_AGENT = "BlockAdsTV/1.0"
        private const val CONNECT_TIMEOUT_SECONDS = 5L
        private const val READ_TIMEOUT_SECONDS = 5L
        private const val PREFIX_LENGTH = 4
        private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{5,20}$")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

        /**
         * Validates that a videoId is strictly alphanumeric, '_', or '-', length 5..20.
         */
        fun isValidVideoId(videoId: String): Boolean = VIDEO_ID_REGEX.matches(videoId)

        /**
         * Computes the lowercase hex SHA-256 hash of videoId and returns the first 4 characters.
         */
        fun sha256Prefix(videoId: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val hashBytes = digest.digest(videoId.toByteArray(StandardCharsets.UTF_8))
            val hex = StringBuilder(PREFIX_LENGTH)
            for (i in 0 until 2) {
                val byte = hashBytes[i].toInt() and 0xFF
                hex.append(String.format("%02x", byte))
            }
            return hex.toString()
        }

        /**
         * Builds the full SponsorBlock GET URL with a 4-char hash prefix and URL-encoded
         * JSON array of sorted categories.
         */
        fun buildUrl(videoId: String, categories: Set<String>): String {
            val prefix = sha256Prefix(videoId)
            val categoriesArray = JSONArray()
            categories.sorted().forEach { categoriesArray.put(it) }
            val encodedCategories = URLEncoder.encode(
                categoriesArray.toString(),
                StandardCharsets.UTF_8.name()
            )
            return "$API_BASE_URL/$prefix?categories=$encodedCategories"
        }

        /**
         * Parses a SponsorBlock hash-prefix API JSON response and returns only valid segments
         * matching the exact [videoId] and [allowedCategories].
         */
        fun parseSegmentsForVideo(
            jsonBody: String,
            videoId: String,
            allowedCategories: Set<String>
        ): List<SponsorSegment> {
            val trimmed = jsonBody.trim()
            if (trimmed.isEmpty() || !trimmed.startsWith("[")) {
                return emptyList()
            }

            return try {
                val rootArray = JSONArray(trimmed)
                val result = mutableListOf<SponsorSegment>()

                for (i in 0 until rootArray.length()) {
                    val entry = rootArray.optJSONObject(i) ?: continue
                    val entryVideoId = entry.optString("videoID", "")
                    if (entryVideoId != videoId) continue

                    val segmentsArray = entry.optJSONArray("segments") ?: continue
                    for (j in 0 until segmentsArray.length()) {
                        val segObj = segmentsArray.optJSONObject(j) ?: continue
                        val category = segObj.optString("category", "")
                        if (category.isEmpty() || category !in allowedCategories) continue

                        val times = segObj.optJSONArray("segment") ?: continue
                        if (times.length() < 2) continue

                        val startTime = times.optDouble(0, Double.NaN)
                        val endTime = times.optDouble(1, Double.NaN)
                        if (startTime.isNaN() || endTime.isNaN() ||
                            !startTime.isFinite() || !endTime.isFinite()
                        ) {
                            continue
                        }
                        if (startTime < 0.0 || startTime >= endTime) continue

                        val actionType = segObj.optString("actionType", "skip")
                            .ifBlank { "skip" }

                        result.add(
                            SponsorSegment(
                                startTime = startTime,
                                endTime = endTime,
                                category = category,
                                actionType = actionType
                            )
                        )
                    }
                }

                result.sortedBy { it.startTime }
            } catch (_: JSONException) {
                emptyList()
            }
        }
    }
}
