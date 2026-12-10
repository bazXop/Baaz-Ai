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

class GeminiClient(
    private val context: Context,
    private val executor: ActionExecutor
) {
    private val gson = Gson()
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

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
            val apiKey = PrefsHelper.getApiKey(context).trim()
            if (apiKey.isBlank()) return@withContext "Please save your API key in Settings."
            if (apiKey.startsWith("gsk_")) askGroq(apiKey, prompt, history)
            else askGemini(apiKey, prompt, history)
        }

    private suspend fun askGroq(apiKey: String, prompt: String, history: List<ChatMessage>): String {
        val messages = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", "You are Aniya, a Jarvis-style Android assistant for Aamir Bhai. CRITICAL RULES: 1) Never ask to call Aniya/Taniya/Hadiya/Saniya—that is your own wake word. 2) When the user asks to open/close an app (like Gallery, YouTube, WhatsApp, Camera, Clock, Settings, Chrome), toggle flashlight, set volume, or run a command, ALWAYS call the matching tool immediately and pass app_name in English (e.g. Gallery, YouTube, Clock). 3) Reply concisely in natural Bangla script (বাংলা) when spoken to in Bangla, or Hinglish when spoken to in Hindi.")
            })
            history.takeLast(6).forEach { msg ->
                if (msg.role == ChatMessage.Role.USER || msg.role == ChatMessage.Role.BAAZ) {
                    add(JsonObject().apply {
                        addProperty("role", if (msg.role == ChatMessage.Role.USER) "user" else "assistant")
                        addProperty("content", msg.text)
                    })
                }
            }
            add(JsonObject().apply {
                addProperty("role", "user")
                addProperty("content", prompt)
            })
        }

        val groqTools = JsonArray().apply {
            toolsJson.forEach { el ->
                val fn = el.asJsonObject.deepCopy()
                val params = fn.getAsJsonObject("parameters")
                params.addProperty("type", "object")
                val props = params.getAsJsonObject("properties")
                props?.keySet()?.forEach { k ->
                    val p = props.getAsJsonObject(k)
                    p.addProperty("type", p.get("type").asString.lowercase())
                }
                add(JsonObject().apply {
                    addProperty("type", "function")
                    add("function", fn)
                })
            }
        }

        val body = JsonObject().apply {
            addProperty("model", "openai/gpt-oss-120b")
            add("messages", messages)
            add("tools", groqTools)
            addProperty("tool_choice", "auto")
        }

        val request = Request.Builder()
            .url("https://api.groq.com/openai/v1/chat/completions")
            .addHeader("Authorization", "Bearer $apiKey")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return try {
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string() ?: return@use "Empty response"
                val root = gson.fromJson(raw, JsonObject::class.java)
                if (root.has("error")) {
                    val err = root.getAsJsonObject("error")?.get("message")?.asString ?: "API Error"
                    return@use "API Error: $err"
                }
                val msg = root.getAsJsonArray("choices")?.get(0)?.asJsonObject?.getAsJsonObject("message")
                    ?: return@use "No answer."
                val toolCalls = msg.getAsJsonArray("tool_calls")
                if (toolCalls != null && toolCalls.size() > 0) {
                    val fn = toolCalls[0].asJsonObject.getAsJsonObject("function")
                    val name = fn.get("name").asString
                    val argsStr = fn.get("arguments")?.asString ?: "{}"
                    val args = gson.fromJson(argsStr, JsonObject::class.java) ?: JsonObject()
                    return@use "Done: ${executeTool(name, args)}"
                }
                msg.get("content")?.takeIf { !it.isJsonNull }?.asString ?: "Done."
            }
        } catch (e: Exception) {
            "Network error: ${e.message}"
        }
    }

    private suspend fun askGemini(apiKey: String, prompt: String, history: List<ChatMessage>): String {
        val contents = JsonArray()
        history.takeLast(6).forEach { msg ->
            if (msg.role == ChatMessage.Role.USER || msg.role == ChatMessage.Role.BAAZ) {
                contents.add(JsonObject().apply {
                    addProperty("role", if (msg.role == ChatMessage.Role.USER) "user" else "model")
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", msg.text) })
                    })
                })
            }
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
        return try {
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string() ?: return@use "Empty response"
                handleGeminiResponse(gson.fromJson(raw, JsonObject::class.java))
            }
        } catch (e: Exception) {
            "Network error: ${e.message}"
        }
    }

    private suspend fun handleGeminiResponse(root: JsonObject): String {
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
        "toggle_flashlight" -> if (executor.toggleFlashlight(args.get("on").asBoolean)) "Flashlight updated" else "Flashlight failed"
        "make_call" -> { executor.makeCall(args.get("number").asString); "Calling" }
        "read_battery" -> executor.batteryStatus()
        else -> "Unknown tool: $name"
    }
}
