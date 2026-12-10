package com.baaz.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class ActionExecutor(private val context: Context) {

    fun openApp(appName: String): String {
        val query = appName.trim().lowercase()
        val pm = context.packageManager

        if (query.contains("camera") || query.contains("ক্যামেরা")) {
            val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(camIntent)
                "এই নিন, ক্যামেরা ওপেন হয়ে গেছে"
            } catch (_: Exception) {
                "ক্যামেরা ওপেন করতে পারিনি"
            }
        }

        val aliases = when {
            query.contains("gallery") || query.contains("গ্যালারি") || query.contains("photo") ->
                listOf("photos", "gallery", "album", "coloros.gallery3d", "oplus.gallery")
            query.contains("youtube") || query.contains("yt") || query.contains("ইউটিউব") ->
                listOf("youtube")
            query.contains("whatsapp") || query.contains("হোয়াটসঅ্যাপ") ->
                listOf("whatsapp")
            query.contains("chrome") || query.contains("ক্রোম") ->
                listOf("chrome")
            query.contains("setting") || query.contains("সেটিং") ->
                listOf("settings")
            query.contains("bgmi") || query.contains("pubg") ->
                listOf("pubg.imobile", "battlegrounds")
            else -> listOf(query)
        }

        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        for (alias in aliases) {
            val match = apps.firstOrNull { app ->
                val label = pm.getApplicationLabel(app).toString().lowercase()
                val pkg = app.packageName.lowercase()
                (label.contains(alias) || pkg.contains(alias)) && pm.getLaunchIntentForPackage(app.packageName) != null
            }
            if (match != null) {
                val launch = pm.getLaunchIntentForPackage(match.packageName)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launch != null) {
                    context.startActivity(launch)
                    return "এই নিন, ${pm.getApplicationLabel(match)} ওপেন হয়ে গেছে"
                }
            }
        }

        return "$appName অ্যাপটি খুঁজে পাইনি"
    }

    fun searchYouTube(query: String): String {
        val cleanQuery = query.trim()
        val searchUri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(cleanQuery)}")
        return try {
            val ytIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
                setPackage("com.google.android.youtube")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(ytIntent)
            "এই নিন, ইউটিউবে $cleanQuery সার্চ হয়ে গেছে"
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, searchUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
            "এই নিন, ইউটিউবে $cleanQuery সার্চ হয়ে গেছে"
        }
    }

    fun forceStop(appName: String): String {
        val query = appName.trim().lowercase()
        val pm = context.packageManager
        val aliases = when {
            query.contains("youtube") || query.contains("yt") || query.contains("ইউটিউব") -> listOf("youtube")
            query.contains("gallery") || query.contains("গ্যালারি") -> listOf("photos", "gallery", "album")
            query.contains("whatsapp") || query.contains("হোয়াটসঅ্যাপ") -> listOf("whatsapp")
            query.contains("bgmi") || query.contains("pubg") -> listOf("pubg.imobile", "battlegrounds")
            else -> listOf(query)
        }
        val match = pm.getInstalledApplications(0).firstOrNull { app ->
            val label = pm.getApplicationLabel(app).toString().lowercase()
            val pkg = app.packageName.lowercase()
            aliases.any { label.contains(it) || pkg.contains(it) }
        }

        if (match != null) {
            val rootRes = runRootShell("am force-stop ${match.packageName}")
            if (!rootRes.startsWith("NO_ROOT")) {
                return "এই নিন, ${pm.getApplicationLabel(match)} পুরোপুরি বন্ধ হয়ে গেছে"
            }
        }

        val acc = AniyaAccessibilityService.instance
        if (acc != null) {
            acc.goHome()
            return "এই নিন, অ্যাপটি বন্ধ করে হোম স্ক্রিনে এসেছি"
        }

        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(home)
        return "এই নিন, বন্ধ করে হোম স্ক্রিনে ফিরে এসেছি"
    }

    fun sendWhatsAppMessage(contactOrNumber: String, message: String): String {
        val acc = AniyaAccessibilityService.instance
        if (acc == null) {
            openAccessibilitySettings()
            return "হোয়াটসঅ্যাপে মেসেজ পাঠাতে Accessibility পারমিশন অন করুন"
        }

        val phone = resolvePhoneNumber(contactOrNumber)
            ?: return "$contactOrNumber নম্বর বা কন্টাক্ট খুঁজে পাইনি"
        val cleanPhone = phone.replace(Regex("[^0-9+]"), "").let {
            if (it.startsWith("+")) it.substring(1) else if (it.length == 10) "91$it" else it
        }

        return try {
            val uri = Uri.parse("https://api.whatsapp.com/send?phone=$cleanPhone&text=${Uri.encode(message)}")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            acc.sendWhatsAppSequence(message)
            "এই নিন, $contactOrNumber-কে মেসেজ পাঠানো হয়ে গেছে"
        } catch (_: Exception) {
            "হোয়াটসঅ্যাপে মেসেজ পাঠাতে সমস্যা হয়েছে"
        }
    }

    private fun resolvePhoneNumber(input: String): String? {
        if (input.count { it.isDigit() } >= 7) return input
        return try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$input%"),
                null
            )
            cursor?.use {
                if (it.moveToFirst()) it.getString(1) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun readCurrentScreen(): String {
        val acc = AniyaAccessibilityService.instance
        if (acc == null) {
            openAccessibilitySettings()
            return "স্ক্রিন পড়ার জন্য Accessibility পারমিশন অন করুন"
        }
        val content = acc.readScreenText()
        return if (content.isBlank()) "স্ক্রিনে কোনো লেখা খুঁজে পাইনি" else "SCREEN_CONTENT: $content"
    }

    fun replyCurrentChat(message: String): String {
        val acc = AniyaAccessibilityService.instance
        if (acc == null) {
            openAccessibilitySettings()
            return "রিপ্লাই পাঠাতে Accessibility পারমিশন অন করুন"
        }
        return if (acc.replyOnCurrentScreen(message)) {
            "এই নিন, রিপ্লাই পাঠিয়ে দিয়েছি"
        } else {
            "স্ক্রিনে কোনো মেসেজ বক্স খুঁজে পাইনি"
        }
    }

    fun screenAction(action: String, target: String = ""): String {
        val acc = AniyaAccessibilityService.instance
        if (acc == null) {
            openAccessibilitySettings()
            return "স্ক্রিন কন্ট্রোলের জন্য Accessibility পারমিশন অন করুন"
        }
        return when (action.lowercase()) {
            "tap", "click" -> if (acc.clickByText(target)) "এই নিন, $target-এ ক্লিক হয়ে গেছে" else "$target খুঁজে পাইনি"
            "scroll_down" -> { acc.scrollScreen(true); "এই নিন, নিচে স্ক্রল হয়ে গেছে" }
            "scroll_up" -> { acc.scrollScreen(false); "এই নিন, উপরে স্ক্রল হয়ে গেছে" }
            "back" -> { acc.goBack(); "এই নিন, ব্যাক হয়ে গেছে" }
            "home" -> { acc.goHome(); "এই নিন, হোম স্ক্রিনে এসেছি" }
            else -> "কাজটি সম্পন্ন হয়েছে"
        }
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun runRootShell(cmd: String): String {
        val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/adb/ksu/bin/su", "su")
        val suBin = suPaths.firstOrNull { it == "su" || File(it).exists() } ?: "su"
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf(suBin, "-c", cmd))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).readText()
            val err = BufferedReader(InputStreamReader(proc.errorStream)).readText()
            val code = proc.waitFor()
            if (code != 0 && out.isBlank()) "NO_ROOT" else (out + err).ifBlank { "হয়ে গেছে" }
        } catch (_: Exception) {
            "NO_ROOT"
        }
    }

    fun setVolume(level: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((level.coerceIn(0, 100) / 100.0) * max).toInt()
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
    }

    fun toggleFlashlight(on: Boolean): Boolean {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return false
            cm.setTorchMode(id, on)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun makeCall(number: String) {
        val resolved = resolvePhoneNumber(number) ?: number
        val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$resolved")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun webSearch(query: String): String {
        val q = query.trim()
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()

        val lower = q.lowercase()
        if (lower.contains("weather") || lower.contains("mausam") || lower.contains("temperature") || lower.contains("আবহাওয়া") || lower.contains("তাপমাত্রা")) {
            val city = q.replace(Regex("(?i)(weather|mausam|temperature|forecast|today|ajker|aaj|ka|in|at|of|আবহাওয়া|তাপমাত্রা|কেমন|আজকের)"), "").trim()
                .ifBlank { "Guwahati" }
            try {
                val req = Request.Builder()
                    .url("https://wttr.in/${Uri.encode(city)}?format=%l:+%C,+%t,+Humidity+%h")
                    .addHeader("User-Agent", "curl/7.81.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string()?.trim().orEmpty()
                    if (resp.isSuccessful && body.isNotBlank() && !body.contains("Unknown location")) {
                        return "Live weather: $body"
                    }
                }
            } catch (_: Exception) {}
        }

        return try {
            val url = "https://html.duckduckgo.com/html/?q=${Uri.encode(q)}"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/130.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                val snippetRegex = Regex("""<a class="result__snippet"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                val snippets = snippetRegex.findAll(html)
                    .map { it.groupValues[1].replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim() }
                    .filter { it.isNotBlank() }
                    .take(3)
                    .toList()
                if (snippets.isNotEmpty()) {
                    "Live search results: " + snippets.joinToString(" | ")
                } else {
                    "কোনো লাইভ তথ্য খুঁজে পাওয়া যায়নি"
                }
            }
        } catch (_: Exception) {
            "ইন্টারনেট সার্চ করতে সমস্যা হয়েছে"
        }
    }

    fun activateRoutine(mode: String): String {
        val m = mode.lowercase()
        return if (m.contains("game") || m.contains("gaming") || m.contains("bgmi") || m.contains("গেমিং")) {
            setVolume(85)
            toggleFlashlight(false)
            runRootShell("settings put system screen_brightness 255")
            openApp("BGMI")
            "গেমিং মোড অন করেছি, ভলিউম বাড়িয়ে বিজিএমআই চালু করছি আমির ভাই"
        } else {
            setVolume(0)
            toggleFlashlight(false)
            runRootShell("settings put system screen_brightness 15")
            val acc = AniyaAccessibilityService.instance
            acc?.goHome()
            "গুড নাইট আমির ভাই, ভলিউম জিরো এবং ফ্ল্যাশলাইট অফ করে দিয়েছি"
        }
    }

    fun batteryStatus(): String {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return "ব্যাটারি এখন $pct পার্সেন্ট আছে"
    }
}
