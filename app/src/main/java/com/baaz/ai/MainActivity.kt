package com.baaz.ai
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
        setContent { BaazTheme { Box(Modifier.fillMaxSize()) { Image(painter = painterResource(R.drawable.user_photo), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()); Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))); BaazScreen() } } }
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
            SpeechService.events.collect { msg -> messages = (messages + msg).takeLast(20) }; if (false) listOf(
                ChatMessage(ChatMessage.Role.SYSTEM, "Say Baaz to wake me up.")
            )
        }
        Scaffold(
            topBar = { TopAppBar(title = { Text("Aniya AI", fontWeight = FontWeight.Bold) }) },
            containerColor = Color.Transparent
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
