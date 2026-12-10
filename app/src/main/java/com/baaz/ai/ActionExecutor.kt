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
            val label = info.applicationInfo!!.loadLabel(pm).toString().lowercase()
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
