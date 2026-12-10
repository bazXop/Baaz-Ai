package com.baaz.ai
import android.content.Context
import android.content.SharedPreferences
object PrefsHelper {
    private const val PREFS = "baaz_prefs"
    private const val KEY_API = "gemini_api_key"
    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun getApiKey(ctx: Context): String =
        (prefs(ctx).getString(KEY_API, "") ?: "").ifBlank { BuildConfig.GEMINI_API_KEY }
    fun saveApiKey(ctx: Context, key: String) {
        prefs(ctx).edit().putString(KEY_API, key.trim()).apply()
    }
}
