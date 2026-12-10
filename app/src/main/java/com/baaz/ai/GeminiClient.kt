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
            val url = if (apiKey.startsWith("AQ."))
            "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent?key=$apiKey"
        else
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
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
        if (root.has("error")) {
            val errMsg = root.getAsJsonObject("error")?.get("message")?.asString ?: "API Error"
            return "API Error: $errMsg"
        }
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
