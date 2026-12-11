package com.baaz.ai

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow

class SpeechService : Service() {
    companion object {
        val events = MutableSharedFlow<ChatMessage>(extraBufferCapacity = 32)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var recognizer: SpeechRecognizer? = null
    private lateinit var tts: TtsManager
    private lateinit var gemini: GeminiClient
    private lateinit var executor: ActionExecutor
    private val history = mutableListOf<ChatMessage>()
    private var isRunning = false
    private var isSpeaking = false
    private var handledCurrentUtterance = false
    private var commandJob: Job? = null
    private var orbManager: JarvisOrbManager? = null

    private fun logToUi(role: ChatMessage.Role, text: String) {
        events.tryEmit(ChatMessage(role, text))
    }

    override fun onCreate() {
        super.onCreate()
        tts = TtsManager(this)
        executor = ActionExecutor(this)
        gemini = GeminiClient(this, executor)
        orbManager = JarvisOrbManager(this) {
            if (isRunning) {
                isRunning = false
                interruptSpeaking()
                recognizer?.stopListening()
                orbManager?.setListeningState(active = false)
                logToUi(ChatMessage.Role.SYSTEM, "Orb paused. Tap orb to resume.")
            } else {
                isRunning = true
                orbManager?.setListeningState(active = true)
                logToUi(ChatMessage.Role.SYSTEM, "Orb active. Bolun...")
                startListening()
            }
        }
        initRecognizer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        orbManager?.show()
        if (!isRunning) {
            isRunning = true
            orbManager?.setListeningState(active = true)
            logToUi(ChatMessage.Role.SYSTEM, "Mic active. Bolun...")
            startListening()
        }
        return START_STICKY
    }

    private fun interruptSpeaking() {
        if (isSpeaking) {
            isSpeaking = false
            tts.stop()
            orbManager?.setListeningState(active = isRunning, speaking = false)
        }
    }

    private fun startForegroundCompat() {
        val channelId = "baaz_listen"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Aniya listening", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Aniya AI is listening")
            .setContentText("Bolun Aamir Bhai...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, 1001, notification, type)
    }

    private fun initRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            logToUi(ChatMessage.Role.SYSTEM, "Error: Google Speech Recognition not available")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    handledCurrentUtterance = false
                }

                override fun onBeginningOfSpeech() {
                    // Barge-in: user bolna shuru kare toh purani voice turant roko
                    interruptSpeaking()
                }

                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                    if (partial.length > 2) {
                        interruptSpeaking()
                    }
                }

                override fun onError(error: Int) {
                    if (handledCurrentUtterance) return
                    if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        scope.launch {
                            delay(600L)
                            initRecognizer()
                            if (isRunning) startListening()
                        }
                        return
                    }
                    restartListening(300L)
                }

                override fun onResults(results: Bundle?) {
        val list = results?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)
        val first = list?.firstOrNull()?.trim().orEmpty()
        if (first.length < 2) { restartListening(); return }
                    if (handledCurrentUtterance) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                    if (text.length > 1) {
                        handledCurrentUtterance = true
                        interruptSpeaking()
                        logToUi(ChatMessage.Role.SYSTEM, "Heard: $text")
                        handleHeard(text)
                    } else {
                        restartListening(250L)
                    }
                }
            })
        }
    }

    private fun restartListening(delayMs: Long = 300L) {
        if (!isRunning) return
        scope.launch {
            delay(delayMs)
            if (isRunning) startListening()
        }
    }

    private fun startListening() {
        if (!isRunning) return
        try {
            if (recognizer == null) initRecognizer()
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            logToUi(ChatMessage.Role.SYSTEM, "Start error: ${e.message}")
            restartListening(800L)
        }
    }

    private fun isActionCommand(text: String): Boolean {
        val t = text.lowercase()
        val keywords = listOf(
            "open", "khulo", "kholo", "chalu", "ওপেন", "খোলো", "খুলো", "চালু",
            "close", "off", "band", "bondho", "বন্ধ", "অফ",
            "search", "সার্চ", "খোঁজ",
            "flashlight", "torch", "ফ্ল্যাশলাইট", "টর্চ",
            "volume", "ভলিউম", "সাউন্ড",
            "whatsapp", "message", "হোয়াটসঅ্যাপ", "মেসেজ",
            "call", "কল", "scroll", "স্ক্রল", "back", "ব্যাক", "home", "হোম", "battery", "ব্যাটারি"
        )
        return keywords.any { t.contains(it) }
    }

    private fun isStopCommand(text: String): Boolean {
        val t = text.trim().lowercase()
        val stopWords = listOf("stop", "chup", "ruko", "thamo", "থামো", "চুপ", "থাম", "বন্ধ করো")
        return stopWords.any { t == it || t == "aniya $it" || t == "তানিয়া $it" }
    }

    private fun handleHeard(raw: String) {
        if (isStopCommand(raw)) {
            commandJob?.cancel()
            interruptSpeaking()
            logToUi(ChatMessage.Role.BAAZ, "ঠিক আছে, থেমে গেছি।")
            restartListening(350L)
            return
        }

        val cleaned = raw.replace(
            Regex("(?i)(aniya|ania|aaniya|anyaa|aniyah|anaya|haniya|niya|aliya|taniya|hadiya|saniya|baniya|अनया|आनिया|अनिया|अन्य|हानियां|हानिया|निया|नियां|आलिया|আনিয়া|আনিয়া|আনায়া|অন্য|হানিয়া|নিয়া|তানিয়া|হাদিয়া|সানিয়া|বানিয়া)"),
            ""
        ).trim()

        if (WakeWordDetector.containsWakeWord(raw) && cleaned.length <= 2) {
            val wakeReply = "Aamir Jii , Boliye."
            logToUi(ChatMessage.Role.BAAZ, wakeReply)
            speakWithBargeIn(wakeReply, "bn")
            restartListening(500L)
            return
        }

        val finalCommand = if (cleaned.length > 2) cleaned else raw
        processCommand(finalCommand)
    }

    private fun speakWithBargeIn(text: String, lang: String) {
        isSpeaking = true
        orbManager?.setListeningState(active = true, speaking = true)
        tts.speak(text, lang)
        scope.launch {
            delay(2500L)
            if (isSpeaking) {
                isSpeaking = false
                orbManager?.setListeningState(active = isRunning, speaking = false)
            }
        }
    }

    private fun processCommand(command: String) {
        commandJob?.cancel()
        commandJob = scope.launch {
            logToUi(ChatMessage.Role.USER, command)
            history.add(ChatMessage(ChatMessage.Role.USER, command))

            val actionMode = isActionCommand(command)
            if (actionMode) {
                speakWithBargeIn("ঠিক আছে আমির ভাই", "bn")
                delay(650L)
            }

            val reply = withContext(Dispatchers.IO) {
                gemini.ask(command, history)
            }
            history.add(ChatMessage(ChatMessage.Role.BAAZ, reply))
            logToUi(ChatMessage.Role.BAAZ, reply)
            speakWithBargeIn(reply, detectLanguage(reply))
            // Barge-in ke liye turant mic wapas on karo
            restartListening(450L)
        }
    }

    private fun detectLanguage(text: String): String = when {
        text.any { it in '\u0980'..'\u09FF' } -> "bn"
        text.any { it in '\u0900'..'\u097F' } -> "hi"
        else -> "bn"
    }

    override fun onDestroy() {
        isRunning = false
        commandJob?.cancel()
        orbManager?.hide()
        recognizer?.destroy()
        tts.shutdown()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
