package com.baaz.ai

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.MediaStore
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

    fun forceStop(appName: String): String {
        val query = appName.trim().lowercase()
        val pm = context.packageManager
        val aliases = when {
            query.contains("youtube") || query.contains("ইউটিউব") -> listOf("youtube")
            query.contains("gallery") || query.contains("গ্যালারি") -> listOf("photos", "gallery", "album")
            query.contains("whatsapp") -> listOf("whatsapp")
            query.contains("bgmi") || query.contains("pubg") -> listOf("pubg.imobile", "battlegrounds")
            else -> listOf(query)
        }
        val apps = pm.getInstalledApplications(0)
        val match = apps.firstOrNull { app ->
            val label = pm.getApplicationLabel(app).toString().lowercase()
            val pkg = app.packageName.lowercase()
            aliases.any { label.contains(it) || pkg.contains(it) }
        } ?: return "$appName অ্যাপটি খুঁজে পাইনি"

        val res = runRootShell("am force-stop ${match.packageName}")
        return if (res.startsWith("Root error")) {
            val home = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(home)
            "${pm.getApplicationLabel(match)} বন্ধ করে হোম স্ক্রিনে ফিরে এসেছি"
        } else {
            "${pm.getApplicationLabel(match)} বন্ধ করে দিয়েছি"
        }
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
                "Root error: KernelSU অ্যাপে গিয়ে Aniya AI-কে Superuser পারমিশন দিন"
            } else {
                (out + err).ifBlank { "কাজটি সম্পন্ন হয়েছে" }
            }
        } catch (_: Exception) {
            "Root error: KernelSU অ্যাপে গিয়ে Aniya AI-কে Superuser পারমিশন দিন"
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
        val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")).apply {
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
