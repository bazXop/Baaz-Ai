package com.baaz.ai

import android.content.Context

object PrefsHelper {
    private const val PREF = "baaz_prefs"
    private const val KEY_API = "gemini_api_key"
    private const val KEY_ELEVEN = "elevenlabs_api_key"
    private const val KEY_VOICE_ID = "elevenlabs_voice_id"

    fun getApiKey(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    fun saveApiKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_API, key.trim()).apply()
    }

    fun getElevenKey(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_ELEVEN, "") ?: ""

    fun saveElevenKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_ELEVEN, key.trim()).apply()
    }

    fun getVoiceId(ctx: Context): String =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_VOICE_ID, "pNInz6obpgDQGcFmaJgB")
            ?.ifBlank { "pNInz6obpgDQGcFmaJgB" } ?: "pNInz6obpgDQGcFmaJgB"

    fun saveVoiceId(ctx: Context, id: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_VOICE_ID, id.trim()).apply()
    }
}
