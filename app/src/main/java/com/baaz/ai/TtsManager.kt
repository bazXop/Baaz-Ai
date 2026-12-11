package com.baaz.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.speech.tts.TextToSpeech
import com.google.gson.JsonObject
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLEncoder
import java.util.*
import java.util.concurrent.TimeUnit

class TtsManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var fallbackTts: TextToSpeech? = null
    private var ready = false
    private var mediaPlayer: MediaPlayer? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    init {
        fallbackTts = TextToSpeech(context, { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
            }
        }, "com.google.android.tts")
    }

    fun speak(text: String, lang: String) {
        val clean = text
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("www\\.\\S+"), "")
            .replace(Regex("[*#_`~<>\\[\\]{}|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isBlank()) return

        val profile = PrefsHelper.getSelectedVoice(context)
        val isMale = profile.endsWith("_male")

        scope.launch {
            if (speakElevenLabs(clean)) return@launch
            if (speakStreamElementsNeural(clean, profile)) return@launch
            if (speakGoogleNeuralMp3(clean, lang, profile)) return@launch
            withContext(Dispatchers.Main) {
                speakGoogleNeuralLocal(clean, lang, isMale)
            }
        }
    }

    private fun speakElevenLabs(text: String): Boolean {
        val key = PrefsHelper.getElevenKey(context).trim()
        if (!key.startsWith("sk_")) return false
        val voiceId = PrefsHelper.getVoiceId(context).trim()
        return try {
            val json = JsonObject().apply {
                addProperty("text", text)
                addProperty("model_id", "eleven_flash_v2_5")
                add("voice_settings", JsonObject().apply {
                    addProperty("stability", 0.35)
                    addProperty("similarity_boost", 0.85)
                    addProperty("style", 0.45)
                    addProperty("use_speaker_boost", true)
                })
            }
            val req = Request.Builder()
                .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128")
                .addHeader("xi-api-key", key)
                .addHeader("Content-Type", "application/json")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                val bytes = resp.body?.bytes()
                if (resp.isSuccessful && bytes != null && bytes.size > 1000) {
                    playMp3(bytes, speed = 1.04f, pitch = 1.0f)
                    true
                } else false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun speakStreamElementsNeural(text: String, profile: String): Boolean {
        val hasIndicScript = text.any { it in '\u0900'..'\u09FF' }
        if (hasIndicScript) return false

        val voiceName = when (profile) {
            "aniya_female" -> "Joanna"
            "aditi_female" -> "Aditi"
            "jarvis_male" -> "Matthew"
            "brian_male" -> "Brian"
            "joey_male" -> "Joey"
            else -> "Aditi"
        }

        val speed = when (profile) {
            "joey_male" -> 1.08f
            "brian_male" -> 1.02f
            else -> 1.04f
        }

        return try {
            val q = URLEncoder.encode(text.take(250), "UTF-8")
            val url = "https://api.streamelements.com/kappa/v2/speech?voice=$voiceName&text=$q"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                val bytes = resp.body?.bytes()
                if (resp.isSuccessful && bytes != null && bytes.size > 1000) {
                    playMp3(bytes, speed = speed, pitch = 1.0f)
                    true
                } else false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun speakGoogleNeuralMp3(text: String, lang: String, profile: String): Boolean {
        return try {
            val tl = when {
                text.any { it in '\u0980'..'\u09FF' } -> "bn"
                text.any { it in '\u0900'..'\u097F' } -> "hi"
                lang == "hi" -> "hi"
                lang == "bn" -> "bn"
                else -> "en-IN"
            }
            val pitch = when (profile) {
                "jarvis_male" -> 0.80f
                "brian_male" -> 0.85f
                "joey_male" -> 0.92f
                "aniya_female" -> 1.06f
                else -> 1.01f
            }
            val q = URLEncoder.encode(text.take(190), "UTF-8")
            val url = "https://translate.googleapis.com/translate_tts?ie=UTF-8&tl=$tl&client=tw-ob&q=$q"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                val bytes = resp.body?.bytes()
                if (resp.isSuccessful && bytes != null && bytes.size > 500) {
                    playMp3(bytes, speed = 1.06f, pitch = pitch)
                    true
                } else false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun playMp3(bytes: ByteArray, speed: Float = 1.05f, pitch: Float = 1.0f) {
        try {
            val tempFile = File(context.cacheDir, "aniya_voice_${System.currentTimeMillis()}.mp3")
            tempFile.writeBytes(bytes)
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener { tempFile.delete() }
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    playbackParams = PlaybackParams().setSpeed(speed).setPitch(pitch)
                }
                start()
            }
        } catch (_: Exception) {
        }
    }

    private fun speakGoogleNeuralLocal(text: String, lang: String, isMale: Boolean) {
        if (!ready) return
        val locale = when {
            text.any { it in '\u0980'..'\u09FF' } -> Locale("bn", "IN")
            text.any { it in '\u0900'..'\u097F' } -> Locale("hi", "IN")
            lang == "bn" -> Locale("bn", "IN")
            lang == "hi" -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }
        fallbackTts?.language = locale
        val voices = fallbackTts?.voices?.filter { it.locale.language == locale.language }.orEmpty()
        val bestVoice = voices
            .filter { it.name.contains("network", ignoreCase = true) || it.quality >= 400 }
            .maxByOrNull { it.quality }
            ?: voices.maxByOrNull { it.quality }

        if (bestVoice != null) {
            fallbackTts?.voice = bestVoice
        }
        fallbackTts?.setSpeechRate(1.06f)
        fallbackTts?.setPitch(if (isMale) 0.82f else 1.04f)
        fallbackTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "aniya_tts")
    }

    fun stop() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
        } catch (_: Exception) {}
        try {
            fallbackTts?.stop()
        } catch (_: Exception) {}
    }

    fun shutdown() {
        scope.cancel()
        stop()
        fallbackTts?.shutdown()
    }
}
