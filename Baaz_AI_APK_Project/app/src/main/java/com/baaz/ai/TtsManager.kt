package com.baaz.ai
import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale
class TtsManager(context: Context) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) { ready = true; tts.setSpeechRate(1.05f) }
    }
    fun speak(text: String, languageTag: String) {
        if (!ready) return
        val locale = when {
            languageTag.startsWith("bn") -> Locale("bn", "IN")
            languageTag.startsWith("hi") -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }
        if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "baaz-${System.currentTimeMillis()}")
    }
    fun stop() { tts.stop() }
    fun shutdown() { tts.stop(); tts.shutdown() }
}
