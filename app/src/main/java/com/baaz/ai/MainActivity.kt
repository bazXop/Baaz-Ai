package com.baaz.ai

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && !android.provider.Settings.canDrawOverlays(this)) {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")))
        }
        permLauncher.launch(requiredPerms)
        setContent {
            BaazTheme {
                Box(Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(R.drawable.user_photo),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.55f))
                    )
                    BaazScreen(
                        onStartService = { startService() },
                        onStopService = { stopService() }
                    )
                }
            }
        }
    }

    private fun startService() {
        ContextCompat.startForegroundService(this, Intent(this, SpeechService::class.java))
    }

    private fun stopService() {
        stopService(Intent(this, SpeechService::class.java))
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun BaazScreen(
        onStartService: () -> Unit,
        onStopService: () -> Unit
    ) {
        val ctx = LocalContext.current
        var apiKey by remember { mutableStateOf(PrefsHelper.getApiKey(ctx)) }
        var listening by remember { mutableStateOf(false) }
        var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
        var menuExpanded by remember { mutableStateOf(false) }
        var showSettingsDialog by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            SpeechService.events.collect { msg ->
                messages = (messages + msg).takeLast(20)
            }
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Aniya AI", fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    actions = {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Menu",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                onClick = {
                                    menuExpanded = false
                                    apiKey = PrefsHelper.getApiKey(ctx)
                                    showSettingsDialog = true
                                }
                            )
                        }
                    }
                )
            },
            containerColor = Color.Transparent
        ) { pad ->
            Column(
                modifier = Modifier
                    .padding(pad)
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            MaterialTheme.shapes.large
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (messages.isEmpty()) {
                        item {
                            Text(
                                text = "Tap MIC or turn on Background Listening, then say 'Aniya'...",
                                color = Color.LightGray,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                    items(messages) { m ->
                        val colour = when (m.role) {
                            ChatMessage.Role.USER -> MaterialTheme.colorScheme.primary
                            ChatMessage.Role.BAAZ -> MaterialTheme.colorScheme.secondary
                            ChatMessage.Role.SYSTEM -> Color.LightGray
                        }
                        Text(
                            text = when (m.role) {
                                ChatMessage.Role.USER -> "You: ${m.text}"
                                ChatMessage.Role.BAAZ -> "Aniya: ${m.text}"
                                ChatMessage.Role.SYSTEM -> m.text
                            },
                            color = colour,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                val transition = rememberInfiniteTransition(label = "glow")
                val pulse by transition.animateFloat(
                    initialValue = 0.9f,
                    targetValue = 1.15f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(900, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulse"
                )

                Button(
                    onClick = {
                        listening = !listening
                        if (listening) onStartService() else onStopService()
                    },
                    modifier = Modifier
                        .size(110.dp)
                        .scale(if (listening) pulse else 1f),
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0xFF7C4DFF), Color(0xFF00E5FF))
                                ),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (listening) "STOP" else "MIC",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Background Listening",
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = listening,
                        onCheckedChange = {
                            listening = it
                            if (it) onStartService() else onStopService()
                        }
                    )
                }

                Spacer(Modifier.height(12.dp))
            }
        }

        if (showSettingsDialog) {
            AlertDialog(
                onDismissRequest = { showSettingsDialog = false },
                title = { Text("API Settings") },
                text = {
                    Column {
                        Text(
                            text = "Inbuilt API key active hai. Nayi key lagane ke liye niche paste karein:",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            placeholder = { Text("Paste new Gemini API key") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            PrefsHelper.saveApiKey(ctx, apiKey.trim())
                            showSettingsDialog = false
                            Toast.makeText(ctx, "API Key Saved!", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSettingsDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun BaazTheme(content: @Composable () -> Unit) {
    val dark = darkColorScheme(
        primary = Color(0xFF7C4DFF),
        secondary = Color(0xFF00E5FF),
        background = Color(0xFF0B0F1A),
        surface = Color(0xFF121828),
        surfaceVariant = Color(0xFF1B2236),
        onBackground = Color(0xFFE3E7F0),
        onSurface = Color(0xFFE3E7F0)
    )
    MaterialTheme(colorScheme = dark, content = content)
    
    private fun showChoiceVoiceDialog() {
        val profiles = PrefsHelper.VOICE_PROFILES
        val labels = profiles.map { it.second }.toTypedArray()
        val currentId = PrefsHelper.getSelectedVoice(this@MainActivity)
        val checkedIdx = profiles.indexOfFirst { it.first == currentId }.coerceAtLeast(0)

        android.app.AlertDialog.Builder(this@MainActivity)
            .setTitle("Choice Voice")
            .setSingleChoiceItems(labels, checkedIdx) { dialog, which ->
                val chosen = profiles[which]
                PrefsHelper.saveSelectedVoice(this@MainActivity, chosen.first)
                val shortName = chosen.second.substringBefore(" (")
                TtsManager(this@MainActivity).speak("Aamir Ji, ab aapki voice " + shortName + " set ho gayi hai.", "en")
                dialog.dismiss()
            }
            .setNegativeButton("Close", null)
            .show()
    }

}