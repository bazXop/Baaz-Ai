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
import java.io.InputStreamReader

class ActionExecutor(private val context: Context) {

    fun openApp(appName: String): String {
        val query = appName.trim().lowercase()
        val pm = context.packageManager

        // Direct system intents for Camera & Gallery
        if (query.contains("camera") || query.contains("ক্যামেরা")) {
            val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(camIntent)
                "Camera opened"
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
                    return "Opened ${pm.getApplicationLabel(match)}"
                }
            }
        }

        // Root monkey fallback
        val pkgMatch = apps.firstOrNull { app ->
            val label = pm.getApplicationLabel(app).toString().lowercase()
            aliases.any { label.contains(it) || app.packageName.lowercase().contains(it) }
        }
        if (pkgMatch != null) {
            runRootShell("monkey -p ${pkgMatch.packageName} -c android.intent.category.LAUNCHER 1")
            return "Launched ${pkgMatch.packageName}"
        }

        return "App not found: $appName"
    }

    fun forceStop(appName: String): String {
        val pm = context.packageManager
        val match = pm.getInstalledApplications(0).firstOrNull {
            pm.getApplicationLabel(it).toString().contains(appName, ignoreCase = true)
        } ?: return "App not found"
        return runRootShell("am force-stop ${match.packageName}")
    }

    fun runRootShell(cmd: String): String {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).readText()
            val err = BufferedReader(InputStreamReader(proc.errorStream)).readText()
            proc.waitFor()
            (out + err).ifBlank { "Executed: $cmd" }
        } catch (e: Exception) {
            "Root shell error: ${e.message}"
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
        return "Battery is at $pct percent"
    }
}
