package com.baaz.ai

import android.content.Context

object PrefsHelper {
    private const val PREF = "baaz_prefs"
    private const val KEY_API = "gemini_api_key"
    private const val KEY_ELEVEN = "elevenlabs_api_key"
    private const val KEY_VOICE_ID = "elevenlabs_voice_id"

    // Apni free Groq / Gemini / Ollama keys ko 2 hisson me tod kar yahan add kar sakte hain:
    private val BUILTIN_KEY_PAIRS = listOf(
        Pair("", ""),
        Pair("", ""),
        Pair("", "")
    )

    fun getAllAvailableKeys(ctx: Context): List<String> {
        val list = mutableListOf<String>()
        val userKey = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_API, "")?.trim().orEmpty()
        if (userKey.isNotBlank()) list.add(userKey)

        BUILTIN_KEY_PAIRS.forEach { (p1, p2) ->
            val joined = (p1 + p2).trim()
            if (joined.isNotBlank() && !joined.contains("APNI_KEY")) {
                list.add(joined)
            }
        }
        return list.distinct()
    }

    fun getApiKey(ctx: Context): String = getAllAvailableKeys(ctx).firstOrNull().orEmpty()

    fun saveApiKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_API, key.trim()).apply()
    }

    fun getElevenKey(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_ELEVEN, "")?.trim().orEmpty()

    fun saveElevenKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_ELEVEN, key.trim()).apply()
    }

    fun getVoiceId(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_VOICE_ID, "")?.trim()
            ?.ifBlank { "pNInz6obpgDQGcFmaJgB" } ?: "pNInz6obpgDQGcFmaJgB"

    fun saveVoiceId(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_VOICE_ID, id.trim()).apply()
    }

    private const val KEY_VOICE_GENDER = "voice_gender"

    fun getVoiceGender(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_VOICE_GENDER, "female") ?: "female"

    fun saveVoiceGender(ctx: Context, gender: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_VOICE_GENDER, gender).apply()
    }
}
