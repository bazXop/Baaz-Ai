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
    private var awaitingCommand = false
    private var isRunning = false
    private var handledCurrentUtterance = false
    private var resetJob: Job? = null

    private fun logToUi(role: ChatMessage.Role, text: String) {
        events.tryEmit(ChatMessage(role, text))
    }

    override fun onCreate() {
        super.onCreate()
        tts = TtsManager(this)
        executor = ActionExecutor(this)
        gemini = GeminiClient(this, executor)
        initRecognizer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        if (!isRunning) {
            isRunning = true
            logToUi(ChatMessage.Role.SYSTEM, "Mic active. Say 'Aniya'...")
            startListening()
        }
        return START_STICKY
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
            .setContentText("Say Aniya to wake me up")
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
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    if (handledCurrentUtterance || awaitingCommand) return
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (partial.isNotBlank() && WakeWordDetector.containsWakeWord(partial)) {
                        handledCurrentUtterance = true
                        recognizer?.cancel()
                        logToUi(ChatMessage.Role.SYSTEM, "Heard: $partial")
                        handleHeard(partial)
                    }
                }

                override fun onError(error: Int) {
                    if (handledCurrentUtterance) return
                    if (error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        scope.launch {
                            delay(700L)
                            initRecognizer()
                            if (isRunning) startListening()
                        }
                        return
                    }
                    restartListening(350L)
                }

                override fun onResults(results: Bundle?) {
                    if (handledCurrentUtterance) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) {
                        handledCurrentUtterance = true
                        logToUi(ChatMessage.Role.SYSTEM, "Heard: $text")
                        handleHeard(text)
                    } else {
                        restartListening(300L)
                    }
                }
            })
        }
    }

    private fun restartListening(delayMs: Long = 350L) {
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
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            logToUi(ChatMessage.Role.SYSTEM, "Start error: ${e.message}")
            restartListening(1000L)
        }
    }

    private fun handleHeard(raw: String) {
        if (WakeWordDetector.containsWakeWord(raw)) {
            val afterWake = raw.replace(Regex("(?i)\\b(aniya|ania|aaniya|anyaa|aniyah|anaya|haniya|niya|अनया|आनिया|अनिया|अन्य|हानियां|हानिया|निया|आलिया|আনিয়া|আনিয়া|আনায়া|অন্য|হানিয়া|নিয়া)\\b"), "").trim()
            if (afterWake.length > 2) {
                awaitingCommand = false
                resetJob?.cancel()
                processCommand(afterWake)
            } else {
                awaitingCommand = true
                val wakeReply = "Haa boliye Aamir Bhai"
                logToUi(ChatMessage.Role.BAAZ, wakeReply)
                tts.speak(wakeReply, "hi")
                resetJob?.cancel()
                resetJob = scope.launch {
                    delay(12000L)
                    awaitingCommand = false
                }
                restartListening(1700L)
            }
            return
        }

        if (awaitingCommand) {
            awaitingCommand = false
            resetJob?.cancel()
            processCommand(raw)
        } else {
            restartListening(300L)
        }
    }

    private fun processCommand(command: String) {
        scope.launch {
            logToUi(ChatMessage.Role.USER, command)
            history.add(ChatMessage(ChatMessage.Role.USER, command))
            val reply = withContext(Dispatchers.IO) {
                gemini.ask(command, history)
            }
            history.add(ChatMessage(ChatMessage.Role.BAAZ, reply))
            logToUi(ChatMessage.Role.BAAZ, reply)
            tts.speak(reply, detectLanguage(reply))
            restartListening(2500L)
        }
    }

    private fun detectLanguage(text: String): String = when {
        text.any { it in '\u0980'..'\u09FF' } -> "bn"
        text.any { it in '\u0900'..'\u097F' } -> "hi"
        Regex("\\b(hai|kya|nahi|haan|bolo|bhai|kar|raha|mera|tera)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "hi"
        else -> "en"
    }

    override fun onDestroy() {
        isRunning = false
        resetJob?.cancel()
        recognizer?.destroy()
        tts.shutdown()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
