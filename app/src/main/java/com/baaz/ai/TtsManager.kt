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
import okio.ByteString
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

class TtsManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var fallbackTts: TextToSpeech? = null
    private var ready = false
    private var mediaPlayer: MediaPlayer? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()

    init {
        fallbackTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                fallbackTts?.setPitch(1.02f)
                fallbackTts?.setSpeechRate(1.08f)
            }
        }
    }

    fun speak(text: String, lang: String) {
        val clean = text
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("www\\.\\S+"), "")
            .replace(Regex("[*#_`~<>\\[\\]{}|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isBlank()) return

        val isMale = PrefsHelper.getVoiceGender(context) == "male"

        scope.launch {
            if (speakElevenLabs(clean)) return@launch
            // 1. ChatGPT-style ultra-realistic keyless human voice (Nova / Onyx)
            if (speakPollinationsNeural(clean, isMale)) return@launch
            // 2. Microsoft Expressive Neural human voice (Tanishaa/Swara & Madhur/Bashkar)
            if (speakEdgeNeural(clean, lang, isMale)) return@launch
            // 3. Google Neural MP3 fallback
            if (speakGoogleNeuralMp3(clean, lang, isMale)) return@launch
            // 4. Offline on-device neural fallback
            withContext(Dispatchers.Main) {
                speakFallback(clean, lang, isMale)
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
                    addProperty("speed", 1.05)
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
                    playMp3(bytes, speed = 1.03f, pitch = 1.0f)
                    true
                } else false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun speakPollinationsNeural(text: String, isMale: Boolean): Boolean {
        return try {
            val voice = if (isMale) "onyx" else "nova"
            val prompt = URLEncoder.encode(
                "Read aloud in a warm, natural, realistic human voice with natural emotion and pauses. Say ONLY these exact words: $text",
                "UTF-8"
            )
            val url = "https://text.pollinations.ai/$prompt?model=openai-audio&voice=$voice"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                val bytes = resp.body?.bytes()
                if (resp.isSuccessful && bytes != null && bytes.size > 1500) {
                    playMp3(bytes, speed = 1.04f, pitch = 1.0f)
                    true
                } else false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun generateSecMsGec(): String {
        val trustedToken = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
        val unixSeconds = System.currentTimeMillis() / 1000L
        val winSeconds = unixSeconds + 11644473600L
        val rounded = winSeconds - (winSeconds % 300L)
        val ticks = rounded * 10_000_000L
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$ticks$trustedToken".toByteArray(Charsets.US_ASCII))
        return digest.joinToString("") { "%02X".format(it) }
    }

    private suspend fun speakEdgeNeural(text: String, lang: String, isMale: Boolean): Boolean =
        withTimeoutOrNull(6500L) {
            suspendCancellableCoroutine { cont ->
                val voice = when {
                    isMale && lang == "hi" -> "hi-IN-MadhurNeural"
                    isMale -> "bn-IN-BashkarNeural"
                    lang == "hi" -> "hi-IN-SwaraNeural"
                    else -> "bn-IN-TanishaaNeural"
                }
                val xmlLang = if (lang == "hi") "hi-IN" else "bn-IN"
                val reqId = UUID.randomUUID().toString().replace("-", "")
                val secMsGec = generateSecMsGec()
                val timestamp = SimpleDateFormat(
                    "EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'",
                    Locale.US
                ).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())

                val url = "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1" +
                    "?TrustedClientToken=6A5AA1D4EAFF4E9FB37E23D68491D6F4" +
                    "&Sec-MS-GEC=$secMsGec" +
                    "&Sec-MS-GEC-Version=1-131.0.2903.51" +
                    "&ConnectionId=$reqId"

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
                    .addHeader(
                        "User-Agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0"
                    )
                    .build()

                val audioBuffer = ByteArrayOutputStream()
                var finished = false

                fun completeOnce(result: Boolean) {
                    if (!finished) {
                        finished = true
                        if (cont.isActive) cont.resumeWith(Result.success(result))
                    }
                }

                val ws = client.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        val jsonPayload = """{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":false,"wordBoundaryEnabled":false},"outputFormat":"audio-24khz-96kbitrate-mono-mp3"}}}}"""
                        val configMsg = "X-Timestamp:$timestamp\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n$jsonPayload"
                        webSocket.send(configMsg)

                        val escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        val pitchTag = if (isMale) "-1Hz" else "+1Hz"
                        val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='$xmlLang'>" +
                            "<voice name='$voice'><prosody pitch='$pitchTag' rate='+8%'>$escaped</prosody></voice></speak>"
                        val ssmlMsg = "X-RequestId:$reqId\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:$timestamp\r\nPath:ssml\r\n\r\n$ssml"
                        webSocket.send(ssmlMsg)
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        val raw = bytes.toByteArray()
                        if (raw.size > 2) {
                            val headerLen = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
                            val offset = 2 + headerLen
                            if (offset < raw.size) {
                                audioBuffer.write(raw, offset, raw.size - offset)
                            }
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (text.contains("Path:turn.end")) {
                            webSocket.close(1000, "done")
                            val mp3Bytes = audioBuffer.toByteArray()
                            if (mp3Bytes.isNotEmpty()) {
                                playMp3(mp3Bytes, speed = 1.05f, pitch = 1.0f)
                                completeOnce(true)
                            } else {
                                completeOnce(false)
                            }
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        completeOnce(false)
                    }
                })

                cont.invokeOnCancellation { ws.cancel() }
            }
        } ?: false

    private fun speakGoogleNeuralMp3(text: String, lang: String, isMale: Boolean): Boolean {
        return try {
            val tl = if (lang == "hi") "hi" else "bn"
            val q = URLEncoder.encode(text.take(180), "UTF-8")
            val url = "https://translate.googleapis.com/translate_tts?ie=UTF-8&tl=$tl&client=gtx&q=$q"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                val bytes = resp.body?.bytes()
                if (resp.isSuccessful && bytes != null && bytes.size > 400) {
                    playMp3(bytes, speed = 1.08f, pitch = if (isMale) 0.88f else 1.02f)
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

    private fun speakFallback(text: String, lang: String, isMale: Boolean) {
        if (!ready) return
        val locale = when (lang) {
            "bn" -> Locale("bn", "IN")
            "hi" -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }
        fallbackTts?.language = locale
        val bestVoice = fallbackTts?.voices
            ?.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
            ?.maxByOrNull { it.quality }
        if (bestVoice != null) {
            fallbackTts?.voice = bestVoice
        }
        fallbackTts?.setSpeechRate(1.08f)
        fallbackTts?.setPitch(if (isMale) 0.88f else 1.03f)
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
