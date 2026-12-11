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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class GeminiClient(
    private val context: Context,
    private val executor: ActionExecutor
) {
    private val gson = Gson()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val toolsJson: JsonArray = gson.fromJson("""
        [
          {"name":"open_app","description":"Open an installed Android app by name (Gallery, YouTube, Camera, WhatsApp, Chrome, Settings, BGMI).","parameters":{"type":"OBJECT","properties":{"app_name":{"type":"STRING"}},"required":["app_name"]}},
          {"name":"search_youtube","description":"Search for a song, video, or query on YouTube app.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING"}},"required":["query"]}},
          {"name":"web_search","description":"Search live internet for current weather, live cricket/football scores, breaking news, prices, or real-time facts.","parameters":{"type":"OBJECT","properties":{"query":{"type":"STRING"}},"required":["query"]}},
          {"name":"force_stop_app","description":"Close or stop an app (YouTube, Gallery, WhatsApp, BGMI).","parameters":{"type":"OBJECT","properties":{"app_name":{"type":"STRING"}},"required":["app_name"]}},
          {"name":"send_whatsapp","description":"Send a WhatsApp message to a contact name or phone number.","parameters":{"type":"OBJECT","properties":{"contact":{"type":"STRING"},"message":{"type":"STRING"}},"required":["contact","message"]}},
          {"name":"screen_action","description":"Control phone screen: tap, scroll_down, scroll_up, back, home.","parameters":{"type":"OBJECT","properties":{"action":{"type":"STRING"},"target":{"type":"STRING"}},"required":["action"]}},
          {"name":"read_screen","description":"Read and summarize text currently visible on the phone screen.","parameters":{"type":"OBJECT","properties":{}}},
          {"name":"reply_screen","description":"Type and send a reply directly into the currently open chat screen without needing a contact name.","parameters":{"type":"OBJECT","properties":{"message":{"type":"STRING"}},"required":["message"]}},
          {"name":"run_root_command","description":"Run a rooted shell command.","parameters":{"type":"OBJECT","properties":{"command":{"type":"STRING"}},"required":["command"]}},
          {"name":"set_volume","description":"Set media volume 0-100.","parameters":{"type":"OBJECT","properties":{"level":{"type":"INTEGER"}},"required":["level"]}},
          {"name":"toggle_flashlight","description":"Turn flashlight on or off.","parameters":{"type":"OBJECT","properties":{"on":{"type":"BOOLEAN"}},"required":["on"]}},
          {"name":"make_call","description":"Place a phone call.","parameters":{"type":"OBJECT","properties":{"number":{"type":"STRING"}},"required":["number"]}},
          {"name":"read_battery","description":"Read battery status.","parameters":{"type":"OBJECT","properties":{}}},
          {"name":"run_routine","description":"Activate multi-action autopilot routines: gaming (sets high volume, max brightness, opens BGMI) or sleep (mutes volume, turns off flashlight, dims screen).","parameters":{"type":"OBJECT","properties":{"mode":{"type":"STRING"}},"required":["mode"]}}
        ]
    """.trimIndent(), JsonArray::class.java)

    suspend fun ask(prompt: String, history: List<ChatMessage>): String =
        withContext(Dispatchers.IO) {
            val cleaned = prompt.trim()
            if (cleaned.length < 2) return@withContext ""
            val low = cleaned.lowercase()
            if (low == "baaz" || low == "baz" || low == "aniya" || low == "আনিয়া" || low == "বাজ") {
                return@withContext "hm, Aamir Ji. Boliye"
            }

            val quick = tryFastLocalCommand(cleaned)
            if (quick != null) return@withContext quick

            val keys = PrefsHelper.getAllAvailableKeys(context)
            for (apiKey in keys) {
                val res = when {
                    apiKey.startsWith("gsk_") -> askOpenAiCompatible(
                        url = "https://api.groq.com/openai/v1/chat/completions",
                        model = "llama-3.3-70b-versatile",
                        apiKey = apiKey,
                        prompt = cleaned,
                        history = history
                    )
                    apiKey.startsWith("AIza") -> askGemini(apiKey, cleaned, history)
                    else -> askOpenAiCompatible(
                        url = "https://ollama.com/v1/chat/completions",
                        model = "gpt-oss:120b",
                        apiKey = apiKey,
                        prompt = cleaned,
                        history = history
                    )
                }
                if (!res.isNullOrBlank()) return@withContext res
            }

            // Keyless Free Public Fallbacks (POST + GET)
            askOpenAiCompatible(
                url = "https://text.pollinations.ai/openai",
                model = "openai",
                apiKey = "",
                prompt = cleaned,
                history = history,
                allowTools = false
            ) ?: askPollinationsGet(cleaned)
                ?: "Aamir Ji, abhi internet slow hai ya server busy hai, ek baar phir boliye."
        }

    private fun askPollinationsGet(prompt: String): String? {
        return try {
            val sys = "You are Aniya, personal AI assistant for Aamir Ji. Reply in 1-2 short sentences in natural Hinglish (English letters only). Never say Bhai."
            val q = URLEncoder.encode(prompt, "UTF-8")
            val s = URLEncoder.encode(sys, "UTF-8")
            val url = "https://text.pollinations.ai/$q?system=$s"
            val req = Request.Builder().url(url).build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string()?.trim()
                if (!body.isNullOrBlank() && body.length < 500 && !body.startsWith("{")) body else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun tryFastLocalCommand(raw: String): String? {
        val t = raw.trim().lowercase()
        val isYt = t.contains("youtube") || t.contains("yt") || t.contains("ইউটিউব")
        val isClose = t.contains("off") || t.contains("close") || t.contains("band") || t.contains("bondho") || t.contains("বন্ধ") || t.contains("অফ")
        val isOpen = t.contains("open") || t.contains("khulo") || t.contains("kholo") || t.contains("chalu") || t.contains("ওপেন") || t.contains("খোলো") || t.contains("খুলো") || t.contains("চালু")
        val isYtSearch = isYt && (t.contains("search") || t.contains("সার্চ") || t.contains("খোঁজ"))

        if (t.contains("male voice") || t.contains("jarvis voice") || t.contains("ছেলের গলা") || t.contains("পুরুষ ভয়েস")) {
            PrefsHelper.saveVoiceGender(context, "male")
            return "Thik hai Aamir Ji, Jarvis male voice set kar di hai."
        }
        if (t.contains("female voice") || t.contains("aniya voice") || t.contains("মেয়ের গলা") || t.contains("মহিলা ভয়েস")) {
            PrefsHelper.saveVoiceGender(context, "female")
            return "Thik hai Aamir Ji, Aniya female voice set kar di hai."
        }
        if (isYtSearch) {
            val cleanedQuery = raw.replace(
                Regex("(?i)(youtube|yt|ইউটিউবে|ইউটিউব|search|করো|কর|সার্চ|খোঁজ|please)"),
                ""
            ).trim()
            if (cleanedQuery.isNotBlank()) return executor.searchYouTube(cleanedQuery)
        }
        if (isYt && isClose) return executor.forceStop("YouTube")
        if (isYt && isOpen) return executor.openApp("YouTube")
        if (t.contains("gaming mode") || t.contains("গেমিং মোড") || t.contains("game mode")) return executor.activateRoutine("gaming")
        if (t.contains("ঘুমাতে") || t.contains("sone ja") || t.contains("sleep mode") || t.contains("good night")) return executor.activateRoutine("sleep")
        if (t.contains("flashlight on") || t.contains("torch on") || t.contains("ফ্ল্যাশলাইট অন") || t.contains("টর্চ অন")) {
            executor.toggleFlashlight(true)
            return "Flashlight on kar di hai, Aamir Ji."
        }
        if (t.contains("flashlight off") || t.contains("torch off") || t.contains("ফ্ল্যাশলাইট অফ") || t.contains("টর্চ অফ") || t.contains("ফ্ল্যাশলাইট বন্ধ")) {
            executor.toggleFlashlight(false)
            return "Flashlight off kar di hai, Aamir Ji."
        }
        if (t.contains("battery") || t.contains("ব্যাটারি")) return executor.batteryStatus()
        if (t.contains("স্ক্রিনে কী") || t.contains("read screen") || t.contains("screen poro")) {
            val screen = executor.readCurrentScreen()
            if (!screen.startsWith("SCREEN_CONTENT:")) return screen
        }
        return null
    }

    private suspend fun askOpenAiCompatible(
        url: String,
        model: String,
        apiKey: String,
        prompt: String,
        history: List<ChatMessage>,
        allowTools: Boolean = true
    ): String? {
        val messages = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", "You are Aniya, a sweet personal AI assistant for Aamir Ji (in Guwahati, Assam). Always address the user respectfully as Aamir Ji and never say Bhai. STRICT RULES: 1) NEVER output URLs, links, markdown, or code blocks. 2) Use tools whenever asked to open/close apps, search YouTube, search live internet/weather, read screen, reply to chat, run routines, or control phone. 3) Keep spoken replies very short (1-2 sentences) in natural Hinglish (English letters only).")
            })
            history.takeLast(4).forEach { msg ->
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

        val body = JsonObject().apply {
            addProperty("model", model)
            add("messages", messages)
            if (allowTools) {
                val toolsArr = JsonArray().apply {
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
                add("tools", toolsArr)
                addProperty("tool_choice", "auto")
            }
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody("application/json".toMediaType()))
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        return try {
            http.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string() ?: return@use null
                val root = gson.fromJson(raw, JsonObject::class.java)
                if (root.has("error")) return@use null
                val msg = root.getAsJsonArray("choices")?.get(0)?.asJsonObject?.getAsJsonObject("message")
                    ?: return@use null
                val toolCalls = msg.getAsJsonArray("tool_calls")
                if (toolCalls != null && toolCalls.size() > 0) {
                    val fn = toolCalls[0].asJsonObject.getAsJsonObject("function")
                    val name = fn.get("name").asString
                    val argsStr = fn.get("arguments")?.asString ?: "{}"
                    val args = gson.fromJson(argsStr, JsonObject::class.java) ?: JsonObject()
                    val toolResult = executeTool(name, args)
                    if (name == "read_screen" && toolResult.startsWith("SCREEN_CONTENT:")) {
                        return@use askOpenAiCompatible(
                            url = url,
                            model = model,
                            apiKey = apiKey,
                            prompt = "User asked: '$prompt'. Based on this current screen text: [$toolResult], give a short 1-2 sentence natural Hinglish spoken summary (English letters only) for Aamir Ji without any URLs.",
                            history = emptyList(),
                            allowTools = false
                        ) ?: toolResult.removePrefix("SCREEN_CONTENT:").take(200)
                    }
                    if (name == "web_search") {
                        return@use askOpenAiCompatible(
                            url = url,
                            model = model,
                            apiKey = apiKey,
                            prompt = "User asked: '$prompt'. Based on these live results: [$toolResult], give a short 1-sentence natural Hinglish spoken answer (English letters only) for Aamir Ji without any URLs.",
                            history = emptyList(),
                            allowTools = false
                        ) ?: toolResult
                    }
                    return@use toolResult
                }
                msg.get("content")?.takeIf { !it.isJsonNull }?.asString
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun askGemini(apiKey: String, prompt: String, history: List<ChatMessage>): String? {
        val contents = JsonArray()
        history.takeLast(4).forEach { msg ->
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
                if (!response.isSuccessful) return@use null
                val raw = response.body?.string() ?: return@use null
                handleGeminiResponse(gson.fromJson(raw, JsonObject::class.java))
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun handleGeminiResponse(root: JsonObject): String? {
        if (root.has("error")) return null
        val candidates = root.getAsJsonArray("candidates") ?: return null
        if (candidates.size() == 0) return null
        val parts = candidates[0].asJsonObject.getAsJsonObject("content")
            ?.getAsJsonArray("parts") ?: return null
        for (part in parts) {
            val obj = part.asJsonObject
            if (obj.has("functionCall")) {
                val fc = obj.getAsJsonObject("functionCall")
                return executeTool(fc.get("name").asString, fc.getAsJsonObject("args") ?: JsonObject())
            }
            if (obj.has("text")) return obj.get("text").asString
        }
        return null
    }

    private suspend fun executeTool(name: String, args: JsonObject): String = when (name) {
        "open_app" -> executor.openApp(args.get("app_name").asString)
        "search_youtube" -> executor.searchYouTube(args.get("query").asString)
        "web_search" -> executor.webSearch(args.get("query").asString)
        "force_stop_app" -> executor.forceStop(args.get("app_name").asString)
        "send_whatsapp" -> executor.sendWhatsAppMessage(args.get("contact").asString, args.get("message").asString)
        "screen_action" -> executor.screenAction(args.get("action").asString, args.get("target")?.asString ?: "")
        "read_screen" -> executor.readCurrentScreen()
        "reply_screen" -> executor.replyCurrentChat(args.get("message").asString)
        "run_root_command" -> executor.runRootShell(args.get("command").asString)
        "set_volume" -> { executor.setVolume(args.get("level").asInt); "Volume set ho gaya hai, Aamir Ji." }
        "toggle_flashlight" -> if (executor.toggleFlashlight(args.get("on").asBoolean)) "Flashlight update ho gayi hai, Aamir Ji." else "Flashlight on nahi ho payi, Aamir Ji."
        "make_call" -> { executor.makeCall(args.get("number").asString); "Call laga rahi hoon, Aamir Ji." }
        "read_battery" -> executor.batteryStatus()
        "run_routine" -> executor.activateRoutine(args.get("mode").asString)
        else -> "Ho gaya, Aamir Ji."
    }
}
