package com.emotionalleaves.gamelibrary.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class Release(val version: String, val note: String, val apkUrl: String, val size: Long, val sha256: String?)

/** Pure parts, unit-tested. */
object UpdateCheck {
    fun parseVersion(tag: String): List<Int> = Regex("v?(\\d+(?:\\.\\d+)*)").find(tag.trim())?.groupValues?.get(1)?.split('.')?.map { it.toInt() } ?: listOf(0)

    fun isNewer(tag: String, current: String): Boolean {
        val a = parseVersion(tag); val b = parseVersion(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun oneLine(body: String): String = body.lines().map { it.trim().trimStart('-', '*', '#', ' ') }
        .firstOrNull { it.isNotBlank() && !it.lowercase().startsWith("sha-256") && !it.lowercase().startsWith("install") }?.take(140) ?: ""

    fun parse(json: String, current: String): Release? {
        val o = Json.parseToJsonElement(json) as? JsonObject ?: return null
        if ((o["draft"] as? JsonPrimitive)?.booleanOrNull == true || (o["prerelease"] as? JsonPrimitive)?.booleanOrNull == true) return null
        val tag = (o["tag_name"] as? JsonPrimitive)?.content ?: return null
        if (!isNewer(tag, current)) return null
        val asset = (o["assets"] as? JsonArray)?.map { it as JsonObject }
            ?.firstOrNull { (it["name"] as? JsonPrimitive)?.content?.endsWith(".apk") == true } ?: return null
        val digest = (asset["digest"] as? JsonPrimitive)?.content ?: ""
        return Release(
            tag.trimStart('v'), oneLine((o["body"] as? JsonPrimitive)?.content ?: ""),
            (asset["browser_download_url"] as? JsonPrimitive)?.content ?: return null,
            (asset["size"] as? JsonPrimitive)?.longOrNull ?: 0, digest.removePrefix("sha256:").takeIf { digest.startsWith("sha256:") },
        )
    }
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Self-update from GitHub Releases (public repo, no key). Downloads in the background, checks SHA-256,
 * then installs with Android's PackageInstaller: from Android 12, once this app installed an update itself,
 * later updates can install without a tap.
 */
class Updater(private val context: Context, private val current: String, private val repo: String) {
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun onWifi(): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }.getOrDefault(false)

    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url("https://api.github.com/repos/$repo/releases/latest")
                .header("Accept", "application/vnd.github+json").build()).execute().use { r ->
                if (!r.isSuccessful) null else UpdateCheck.parse(r.body?.string().orEmpty(), current)
            }
        }.getOrNull()?.also { if (_state.value is UpdateState.Idle) _state.value = UpdateState.Available(it) }
    }

    suspend fun download(release: Release): File? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "game-library-${release.version}.apk")
        _state.value = UpdateState.Downloading(release, 0)
        val ok = runCatching {
            http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                val total = r.body!!.contentLength().takeIf { it > 0 } ?: release.size
                val md = MessageDigest.getInstance("SHA-256")
                r.body!!.byteStream().use { input ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024); var done = 0L; var last = -1
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            o.write(buf, 0, n); md.update(buf, 0, n); done += n
                            val pct = if (total > 0) (done * 100 / total).toInt() else 0
                            if (pct != last) { last = pct; _state.value = UpdateState.Downloading(release, pct) }
                        }
                    }
                }
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                if (release.sha256 != null && !hex.equals(release.sha256, true)) error("checksum")
            }
            true
        }.getOrDefault(false)
        if (ok) { _state.value = UpdateState.Ready(release, out); out } else { out.delete(); _state.value = UpdateState.Failed("Download didn't finish. It'll try again later."); null }
    }

    fun canInstall() = context.packageManager.canRequestPackageInstalls()

    fun permissionIntent() = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun install(file: File): Boolean = runCatching {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("update.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val intent = Intent(context, UpdateInstallReceiver::class.java).setAction(ACTION).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
        true
    }.getOrDefault(false)

    fun dismiss() { _state.value = UpdateState.Idle }

    companion object { const val ACTION = "com.emotionalleaves.gamelibrary.UPDATE_STATUS" }
}

/** Android's answer to an install: if it needs a tap, open its confirmation over the app. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Updater.ACTION) return
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { context.startActivity(it) } }
        }
    }
}
