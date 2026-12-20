package com.blockadstv.model

import org.json.JSONArray
import org.json.JSONObject

data class SponsorSegment(
    val startTime: Double,
    val endTime: Double,
    val category: String,
    val actionType: String = "skip"
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("startTime", startTime)
        put("endTime", endTime)
        put("category", category)
        put("actionType", actionType)
    }

    companion object {
        fun listToJsonArray(segments: List<SponsorSegment>): JSONArray {
            val array = JSONArray()
            segments.forEach { array.put(it.toJsonObject()) }
            return array
        }
    }
}
