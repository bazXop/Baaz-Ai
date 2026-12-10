#!/data/data/com.termux/files/usr/bin/bash
set -e
mkdir -p .github/workflows app/src/main/java/com/baaz/ai

# ---------- Root gradle ----------
cat > build.gradle.kts << 'EOF'
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
}
EOF

cat > settings.gradle.kts << 'EOF'
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Baaz AI"
include(":app")
EOF

cat > gradle.properties << 'EOF'
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
EOF

# ---------- App gradle ----------
cat > app/build.gradle.kts << 'EOF'
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.baaz.ai"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.baaz.ai"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.15" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
EOF

# ---------- Manifest ----------
cat > app/src/main/AndroidManifest.xml << 'EOF'
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.RECORD_AUDIO" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.CALL_PHONE" />
    <uses-permission android:name="android.permission.SEND_SMS" />
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-permission android:name="android.permission.FLASHLIGHT" />
    <uses-permission android:name="android.permission.ACCESS_WIFI_STATE" />
    <uses-permission android:name="android.permission.CHANGE_WIFI_STATE" />
    <uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />
    <uses-permission android:name="android.permission.BLUETOOTH_SCAN" />
    <uses-permission android:name="android.permission.WRITE_SETTINGS" tools:ignore="ProtectedPermissions" />
    <uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" tools:ignore="QueryAllPackagesPermission" />
    <application
        android:allowBackup="true"
        android:label="Baaz AI"
        android:supportsRtl="true"
        android:theme="@style/Theme.BaazAI">
        <activity android:name=".MainActivity" android:exported="true"
            android:theme="@style/Theme.BaazAI">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <service android:name=".SpeechService" android:exported="false"
            android:foregroundServiceType="microphone" />
    </application>
</manifest>
EOF

# ---------- Kotlin sources ----------
cat > app/src/main/java/com/baaz/ai/ChatMessage.kt << 'EOF'
package com.baaz.ai
data class ChatMessage(
    val role: Role,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    enum class Role { USER, BAAZ, SYSTEM }
}
EOF

cat > app/src/main/java/com/baaz/ai/PrefsHelper.kt << 'EOF'
package com.baaz.ai
import android.content.Context
import android.content.SharedPreferences
object PrefsHelper {
    private const val PREFS = "baaz_prefs"
    private const val KEY_API = "gemini_api_key"
    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun getApiKey(ctx: Context): String =
        prefs(ctx).getString(KEY_API, "") ?: ""
    fun saveApiKey(ctx: Context, key: String) {
        prefs(ctx).edit().putString(KEY_API, key.trim()).apply()
    }
}
EOF

cat > app/src/main/java/com/baaz/ai/TtsManager.kt << 'EOF'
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
EOF

cat > app/src/main/java/com/baaz/ai/WakeWordDetector.kt << 'EOF'
package com.baaz.ai
object WakeWordDetector {
    private val variants = listOf(
        "baaz", "baz", "baaj", "bazz", "baas", "baajh",
        "बाज़", "बाज", "বাজ", "বায"
    )
    fun containsWakeWord(heard: String): Boolean {
        val normalised = heard.lowercase()
            .replace(Regex("[^a-z\\u0900-\\u097F\\u0980-\\u09FF ]"), "").trim()
        if (normalised.isBlank()) return false
        return normalised.split("\\s+".toRegex()).any { token ->
            variants.any { v -> levenshtein(token, v) <= 2 || token.contains(v) }
        }
    }
    private fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[i][j] = minOf(dp[i-1][j]+1, dp[i][j-1]+1, dp[i-1][j-1]+cost)
        }
        return dp[a.length][b.length]
    }
}
EOF

cat > app/src/main/java/com/baaz/ai/ActionExecutor.kt << 'EOF'
package com.baaz.ai
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.InputStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
class ActionExecutor(private val context: Context) {
    suspend fun runRootShell(command: String): String = withContext(Dispatchers.IO) {
        try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            os.writeBytes("$command\n"); os.writeBytes("exit\n"); os.flush()
            val exitCode = process.waitFor()
            val stream = if (exitCode == 0) process.inputStream else process.errorStream
            val output = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            os.close(); process.destroy(); output
        } catch (e: Exception) { "root_error: ${e.message}" }
    }
    suspend fun tap(x: Int, y: Int) = runRootShell("input tap $x $y")
    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Int = 300) =
        runRootShell("input swipe $x1 $y1 $x2 $y2 $ms")
    suspend fun typeText(text: String) =
        runRootShell("input text \"${text.replace("\"", "\\\"")}\"")
    suspend fun keyEvent(key: Int) = runRootShell("input keyevent $key")
    suspend fun dumpUi(): String =
        runRootShell("uiautomator dump /sdcard/baaz_ui.xml && cat /sdcard/baaz_ui.xml")
    suspend fun openApp(packageOrName: String): String {
        val pkg = resolvePackage(packageOrName) ?: return "app_not_found: $packageOrName"
        return runRootShell("am start -n $pkg").ifBlank { "Opened $pkg" }
    }
    suspend fun forceStop(packageOrName: String): String {
        val pkg = resolvePackage(packageOrName) ?: return "app_not_found: $packageOrName"
        return runRootShell("am force-stop $pkg").ifBlank { "Force-stopped $pkg" }
    }
    private fun resolvePackage(input: String): String? {
        val q = input.trim().lowercase()
        val known = mapOf(
            "whatsapp" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "instagram" to "com.instagram.android",
            "bgmi" to "com.pubg.imobile",
            "pubg" to "com.pubg.imobile",
            "facebook" to "com.facebook.katana",
            "telegram" to "org.telegram.messenger",
            "spotify" to "com.spotify.music",
            "gmail" to "com.google.android.gm"
        )
        known[q]?.let { return it }
        val pm = context.packageManager
        return pm.getInstalledPackages(0).firstOrNull { info ->
            val label = info.applicationInfo.loadLabel(pm).toString().lowercase()
            label.contains(q) || info.packageName.lowercase().contains(q)
        }?.packageName
    }
    fun toggleFlashlight(on: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cm.setTorchMode(cm.cameraIdList.first(), on); true
        } catch (e: Exception) { false }
    }
    fun setVolume(level: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, level.coerceIn(0, max), 0)
    }
    fun setBrightness(value: Int) {
        try {
            Settings.System.putInt(context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(0, 255))
        } catch (_: Exception) { }
    }
    fun makeCall(number: String) {
        context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    suspend fun batteryStatus(): String = runRootShell("dumpsys battery")
    suspend fun ramStatus(): String = runRootShell("cat /proc/meminfo")
}
EOF

cat > app/src/main/java/com/baaz/ai/GeminiClient.kt << 'EOF'
package com.baaz.ai
import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
class GeminiClient(private val context: Context, private val executor: ActionExecutor) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS).build()
    private val gson = Gson()
    private val toolsJson: JsonArray = gson.fromJson("""
        [
          {"name":"open_app","description":"Open an installed Android app by name.","parameters":{"type":"OBJECT","properties":{"app_name":{"type":"STRING"}},"required":["app_name"]}},
          {"name":"force_stop_app","description":"Force-stop an app.","parameters":{"type":"OBJECT","properties":{"app_name":{"type":"STRING"}},"required":["app_name"]}},
          {"name":"run_root_command","description":"Run any rooted shell command.","parameters":{"type":"OBJECT","properties":{"command":{"type":"STRING"}},"required":["command"]}},
          {"name":"set_volume","description":"Set media volume 0-100.","parameters":{"type":"OBJECT","properties":{"level":{"type":"INTEGER"}},"required":["level"]}},
          {"name":"toggle_flashlight","description":"Turn flashlight on or off.","parameters":{"type":"OBJECT","properties":{"on":{"type":"BOOLEAN"}},"required":["on"]}},
          {"name":"make_call","description":"Place a phone call.","parameters":{"type":"OBJECT","properties":{"number":{"type":"STRING"}},"required":["number"]}},
          {"name":"read_battery","description":"Read battery status.","parameters":{"type":"OBJECT","properties":{}}}
        ]
    """.trimIndent(), JsonArray::class.java)

    suspend fun ask(prompt: String, history: List<ChatMessage>): String =
        withContext(Dispatchers.IO) {
            val apiKey = PrefsHelper.getApiKey(context)
            if (apiKey.isBlank()) return@withContext "Please save your Gemini API key in Settings."
            val contents = JsonArray()
            history.takeLast(6).forEach { msg ->
                contents.add(JsonObject().apply {
                    addProperty("role", if (msg.role == ChatMessage.Role.USER) "user" else "model")
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", msg.text) })
                    })
                })
            }
            contents.add(JsonObject().apply {
                addProperty("role", "user")
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", prompt) })
                })
            })
            val body = JsonObject().apply {
                add("contents", contents)
                add("tools", JsonArray().apply {
                    add(JsonObject().apply { add("function_declarations", toolsJson) })
                })
            }
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val request = Request.Builder().url(url)
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            try {
                http.newCall(request).execute().use { response ->
                    val raw = response.body?.string() ?: return@withContext "Empty response"
                    handleResponse(gson.fromJson(raw, JsonObject::class.java))
                }
            } catch (e: Exception) { "Network error: ${e.message}" }
        }

    private suspend fun handleResponse(root: JsonObject): String {
        val candidates = root.getAsJsonArray("candidates") ?: return "No answer."
        if (candidates.size() == 0) return "No answer."
        val parts = candidates[0].asJsonObject.getAsJsonObject("content")
            ?.getAsJsonArray("parts") ?: return "No answer."
        for (part in parts) {
            val obj = part.asJsonObject
            if (obj.has("functionCall")) {
                val fc = obj.getAsJsonObject("functionCall")
                return "Action result: ${executeTool(fc.get("name").asString, fc.getAsJsonObject("args") ?: JsonObject())}"
            }
            if (obj.has("text")) return obj.get("text").asString
        }
        return "Done."
    }

    private suspend fun executeTool(name: String, args: JsonObject): String = when (name) {
        "open_app" -> executor.openApp(args.get("app_name").asString)
        "force_stop_app" -> executor.forceStop(args.get("app_name").asString)
        "run_root_command" -> executor.runRootShell(args.get("command").asString)
        "set_volume" -> { executor.setVolume(args.get("level").asInt); "Volume set" }
        "toggle_flashlight" -> {
            executor.toggleFlashlight(args.get("on").asBoolean)
            "Flashlight ${if (args.get("on").asBoolean) "on" else "off"}"
        }
        "make_call" -> { executor.makeCall(args.get("number").asString); "Calling ${args.get("number").asString}" }
        "read_battery" -> executor.batteryStatus()
        else -> "Unknown tool: $name"
    }
}
EOF

cat > app/src/main/java/com/baaz/ai/SpeechService.kt << 'EOF'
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
EOF

cat > app/src/main/java/com/baaz/ai/MainActivity.kt << 'EOF'
package com.baaz.ai
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
class MainActivity : ComponentActivity() {
    private val requiredPerms = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT)
            add(Manifest.permission.BLUETOOTH_SCAN)
        }
    }.toTypedArray()
    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        permLauncher.launch(requiredPerms)
        setContent { BaazTheme { BaazScreen() } }
    }
    private fun startService() {
        ContextCompat.startForegroundService(this, Intent(this, SpeechService::class.java))
    }
    private fun stopService() { stopService(Intent(this, SpeechService::class.java)) }
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun BaazScreen() {
        val ctx = LocalContext.current
        var apiKey by remember { mutableStateOf(PrefsHelper.getApiKey(ctx)) }
        var listening by remember { mutableStateOf(false) }
        var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(500)
            if (messages.isEmpty()) messages = listOf(
                ChatMessage(ChatMessage.Role.SYSTEM, "Say Baaz to wake me up.")
            )
        }
        Scaffold(
            topBar = { TopAppBar(title = { Text("Baaz AI", fontWeight = FontWeight.Bold) }) },
            containerColor = MaterialTheme.colorScheme.background
        ) { pad ->
            Column(
                modifier = Modifier.padding(pad).fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            MaterialTheme.shapes.large).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages) { m ->
                        val colour = when (m.role) {
                            ChatMessage.Role.USER -> MaterialTheme.colorScheme.primary
                            ChatMessage.Role.BAAZ -> MaterialTheme.colorScheme.secondary
                            ChatMessage.Role.SYSTEM -> Color.Gray
                        }
                        Text(
                            text = when (m.role) {
                                ChatMessage.Role.USER -> "You: ${m.text}"
                                ChatMessage.Role.BAAZ -> "Baaz: ${m.text}"
                                ChatMessage.Role.SYSTEM -> m.text
                            },
                            color = colour, style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                val transition = rememberInfiniteTransition(label = "glow")
                val pulse by transition.animateFloat(
                    initialValue = 0.9f, targetValue = 1.15f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(900, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ), label = "pulse"
                )
                val scale = if (listening) pulse else 1f
                Button(
                    onClick = {
                        listening = !listening
                        if (listening) startService() else stopService()
                    },
                    modifier = Modifier.size(120.dp).scale(scale),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize()
                            .background(Brush.radialGradient(listOf(Color(0xFF7C4DFF), Color(0xFF00E5FF))), CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Text(if (listening) "STOP" else "MIC", color = Color.White, fontWeight = FontWeight.Bold) }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Background Listening", color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = listening, onCheckedChange = {
                        listening = it
                        if (it) startService() else stopService()
                    })
                }
                Spacer(Modifier.height(24.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Gemini API Key", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            placeholder = { Text("Paste your API key here") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { PrefsHelper.saveApiKey(ctx, apiKey) },
                            modifier = Modifier.fillMaxWidth()) { Text("Save Key") }
                    }
                }
            }
        }
    }
}
@Composable
fun BaazTheme(content: @Composable () -> Unit) {
    val dark = darkColorScheme(
        primary = Color(0xFF7C4DFF), secondary = Color(0xFF00E5FF),
        background = Color(0xFF0B0F1A), surface = Color(0xFF121828),
        surfaceVariant = Color(0xFF1B2236), onBackground = Color(0xFFE3E7F0),
        onSurface = Color(0xFFE3E7F0)
    )
    MaterialTheme(colorScheme = dark, content = content)
}
EOF

# ---------- Workflow ----------
cat > .github/workflows/build.yml << 'EOF'
name: Build Baaz AI APK
on:
  push:
    branches: [ main ]
  workflow_dispatch:
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
      - name: Set up Gradle
        uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: 8.13
      - name: Build debug APK
        run: gradle :app:assembleDebug --no-daemon
      - name: Rename APK
        run: |
          mkdir -p out
          cp app/build/outputs/apk/debug/app-debug.apk out/Baaz-AI.apk
      - name: Upload APK artifact
        uses: actions/upload-artifact@v4
        with:
          name: Baaz-AI-apk
          path: out/Baaz-AI.apk
EOF

# ---------- README ----------
cat > README.md << 'EOF'
# Baaz AI
Jarvis-like Android voice assistant (Hinglish / Bangla / English).
Wake word: "Baaz" → replies "Haa boliye Aamir Bhai".
Powered by Google Gemini 2.5 Flash with function calling + root automation.
EOF

# ---------- Theme (required by manifest) ----------
mkdir -p app/src/main/res/values
cat > app/src/main/res/values/themes.xml << 'EOF'
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.BaazAI" parent="android:Theme.Material.NoActionBar">
        <item name="android:statusBarColor">#0B0F1A</item>
        <item name="android:navigationBarColor">#0B0F1A</item>
    </style>
</resources>
EOF

echo "✅ Project files created successfully!"
