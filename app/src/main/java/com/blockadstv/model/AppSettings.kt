package com.blockadstv.model

import org.json.JSONArray
import org.json.JSONObject

data class AppSettings(
    val adBlockEnabled: Boolean = true,
    val sponsorBlockEnabled: Boolean = true,
    val toastEnabled: Boolean = true,
    val sbCategories: Set<String> = DEFAULT_SB_CATEGORIES,
    val customUserAgent: String = ""
) {
    /**
     * Serializes the JS-relevant subset of settings to match window.__blockAdsTvConfig:
     * { adBlockEnabled, sponsorBlockEnabled, toastEnabled, sbCategories }
     */
    fun toJsonObject(): JSONObject {
        val categoriesArray = JSONArray()
        sbCategories.sorted().forEach { categoriesArray.put(it) }
        return JSONObject().apply {
            put("adBlockEnabled", adBlockEnabled)
            put("sponsorBlockEnabled", sponsorBlockEnabled)
            put("toastEnabled", toastEnabled)
            put("sbCategories", categoriesArray)
        }
    }

    fun toJsonString(): String = toJsonObject().toString()

    companion object {
        const val CATEGORY_SPONSOR = "sponsor"
        const val CATEGORY_INTRO = "intro"
        const val CATEGORY_OUTRO = "outro"
        const val CATEGORY_SELFPROMO = "selfpromo"
        const val CATEGORY_INTERACTION = "interaction"
        const val CATEGORY_MUSIC_OFFTOPIC = "music_offtopic"

        val ALL_SB_CATEGORIES: List<String> = listOf(
            CATEGORY_SPONSOR,
            CATEGORY_INTRO,
            CATEGORY_OUTRO,
            CATEGORY_SELFPROMO,
            CATEGORY_INTERACTION,
            CATEGORY_MUSIC_OFFTOPIC
        )

        val DEFAULT_SB_CATEGORIES: Set<String> = ALL_SB_CATEGORIES.toSet()
    }
}
