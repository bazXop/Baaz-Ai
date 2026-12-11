package com.baaz.ai

import android.content.Context

object PrefsHelper {
    private const val PREF = "baaz_prefs"
    private const val KEY_API = "gemini_api_key"
    private const val KEY_ELEVEN = "elevenlabs_api_key"
    private const val KEY_VOICE_ID = "elevenlabs_voice_id"
    private const val KEY_VOICE_GENDER = "voice_gender"
    private const val KEY_SELECTED_VOICE = "selected_voice_profile"

    // 5 Online Professional Voices: 2 Female + 3 Male
    val VOICE_PROFILES = listOf(
        Pair("aniya_female", "Aniya (Female - Sweet & Natural)"),
        Pair("aditi_female", "Aditi (Female - Indian Warm)"),
        Pair("jarvis_male", "Jarvis (Male - Deep & Bold)"),
        Pair("brian_male", "Brian (Male - Classic Jarvis UK)"),
        Pair("joey_male", "Joey (Male - Energetic Young)")
    )

    private val BUILTIN_KEY_PAIRS = listOf(
        Pair("gsk_6QtaSwIEYjqSr6uyw8CZWGdyb3", "FY1IYcvZa9VenL4naKag8oGZeT"),
        Pair("", "")
    )

    fun getAllAvailableKeys(ctx: Context): List<String> {
        val list = mutableListOf<String>()
        val userKey = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_API, "")?.trim().orEmpty()
        if (userKey.isNotBlank()) list.add(userKey)

        BUILTIN_KEY_PAIRS.forEach { (p1, p2) ->
            val joined = (p1 + p2).trim()
            if (joined.isNotBlank() && !joined.contains("YAHAN_")) {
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

    fun getSelectedVoice(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_SELECTED_VOICE, "aditi_female") ?: "aditi_female"

    fun saveSelectedVoice(ctx: Context, profileId: String) {
        val gender = if (profileId.endsWith("_male")) "male" else "female"
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(KEY_SELECTED_VOICE, profileId)
            .putString(KEY_VOICE_GENDER, gender)
            .apply()
    }

    fun getVoiceGender(ctx: Context): String =
        if (getSelectedVoice(ctx).endsWith("_male")) "male" else "female"

    fun saveVoiceGender(ctx: Context, gender: String) {
        val profile = if (gender == "male") "jarvis_male" else "aditi_female"
        saveSelectedVoice(ctx, profile)
    }
}
