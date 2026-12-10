package com.baaz.ai
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*
class SpeechService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var recognizer: SpeechRecognizer? = null
    private lateinit var tts: TtsManager
    private lateinit var gemini: GeminiClient
    private lateinit var executor: ActionExecutor
    private val history = mutableListOf<ChatMessage>()
    private var awaitingCommand = false
    private var isRunning = false
    override fun onCreate() {
        super.onCreate()
        tts = TtsManager(this)
        executor = ActionExecutor(this)
        gemini = GeminiClient(this, executor)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        if (!isRunning) { isRunning = true; startListeningLoop() }
        return START_STICKY
    }
    private fun startForegroundCompat() {
        val channelId = "baaz_listen"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Baaz listening", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Baaz AI is listening")
            .setContentText("Say Baaz to wake me up")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true).build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        ServiceCompat.startForeground(this, 1001, notification, type)
    }
    private fun startListeningLoop() {
        scope.launch {
            while (isRunning) { listenOnce(); delay(400) }
        }
    }
    private fun listenOnce() {
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {}
                override fun onResults(results: android.os.Bundle?) {
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
                    handleHeard(text)
                }
                override fun onPartialResults(partialResults: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN,bn-IN,en-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            startListening(intent)
        }
    }
    private fun handleHeard(raw: String) {
        if (WakeWordDetector.containsWakeWord(raw) && !awaitingCommand) {
            awaitingCommand = true
            tts.speak("Haa boliye Aamir Bhai", "hi")
            scope.launch { delay(1500); awaitingCommand = false }
            return
        }
        if (awaitingCommand) { awaitingCommand = false; processCommand(raw) }
    }
    private fun processCommand(command: String) {
        scope.launch {
            history.add(ChatMessage(ChatMessage.Role.USER, command))
            val reply = gemini.ask(command, history)
            history.add(ChatMessage(ChatMessage.Role.BAAZ, reply))
            tts.speak(reply, detectLanguage(reply))
        }
    }
    private fun detectLanguage(text: String): String = when {
        text.any { it in '\u0980'..'\u09FF' } -> "bn"
        text.any { it in '\u0900'..'\u097F' } -> "hi"
        Regex("\\b(hai|kya|nahi|haan|bolo|bhai|kar|raha|mera|tera)\\b",
            RegexOption.IGNORE_CASE).containsMatchIn(text) -> "hi"
        else -> "en"
    }
    override fun onDestroy() {
        isRunning = false
        recognizer?.destroy(); tts.shutdown(); scope.cancel()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
