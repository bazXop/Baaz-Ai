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
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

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
                "ক্যামেরা ওপেন করেছি"
            } catch (e: Exception) {
                "Camera error: ${e.message}"
            }
        }

        val aliases = when {
            query.contains("gallery") || query.contains("গ্যালারি") || query.contains("photo") ->
                listOf("photos", "gallery", "album", "coloros.gallery3d", "oplus.gallery")
            query.contains("youtube") || query.contains("ইউটিউব") ->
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
                    return "${pm.getApplicationLabel(match)} ওপেন করেছি"
                }
            }
        }

        val pkgMatch = apps.firstOrNull { app ->
            val label = pm.getApplicationLabel(app).toString().lowercase()
            aliases.any { label.contains(it) || app.packageName.lowercase().contains(it) }
        }
        if (pkgMatch != null) {
            return runRootShell("monkey -p ${pkgMatch.packageName} -c android.intent.category.LAUNCHER 1")
        }

        return "$appName অ্যাপটি খুঁজে পাইনি"
    }

    fun searchYouTube(query: String): String {
        return try {
            val ytIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(ytIntent)
            "ইউটিউবে $query সার্চ করছি"
        } catch (_: Exception) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webIntent)
            "ইউটিউবে $query সার্চ করছি"
        }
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
            "$contactOrNumber-কে হোয়াটসঅ্যাপে মেসেজ পাঠিয়েছি"
        } catch (e: Exception) {
            "WhatsApp error: ${e.message}"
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

    fun screenAction(action: String, target: String = ""): String {
        val acc = AniyaAccessibilityService.instance
        if (acc == null) {
            openAccessibilitySettings()
            return "স্ক্রিন কন্ট্রোলের জন্য Accessibility পারমিশন অন করুন"
        }
        return when (action.lowercase()) {
            "tap", "click" -> if (acc.clickByText(target)) "$target-এ ক্লিক করেছি" else "$target খুঁজে পাইনি"
            "scroll_down" -> { acc.scrollScreen(true); "নিচে স্ক্রল করেছি" }
            "scroll_up" -> { acc.scrollScreen(false); "উপরে স্ক্রল করেছি" }
            "back" -> { acc.goBack(); "ব্যাক করেছি" }
            "home" -> { acc.goHome(); "হোম স্ক্রিনে এসেছি" }
            else -> "অজানা অ্যাকশন"
        }
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun forceStop(appName: String): String {
        val acc = AniyaAccessibilityService.instance
        if (acc != null) {
            acc.goHome()
            return "$appName বন্ধ করে হোম স্ক্রিনে এসেছি"
        }
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(home)
        return "$appName বন্ধ করে হোম স্ক্রিনে ফিরে এসেছি"
    }

    fun runRootShell(cmd: String): String {
        val suPaths = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/data/adb/ksu/bin/su", "su")
        val suBin = suPaths.firstOrNull { it == "su" || File(it).exists() } ?: "su"
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf(suBin, "-c", cmd))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).readText()
            val err = BufferedReader(InputStreamReader(proc.errorStream)).readText()
            val code = proc.waitFor()
            if (code != 0 && out.isBlank()) {
                "Root permission নেই, তবে নন-রুট ফিচারগুলো চালু আছে"
            } else {
                (out + err).ifBlank { "কাজটি সম্পন্ন হয়েছে" }
            }
        } catch (_: Exception) {
            "Root permission নেই, তবে নন-রুট ফিচারগুলো চালু আছে"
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

    fun batteryStatus(): String {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return "ব্যাটারি এখন $pct পার্সেন্ট আছে"
    }
}
