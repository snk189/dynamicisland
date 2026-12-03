package com.example.dynamicisland.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.dynamicisland.data.IslandRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL

data class OtaUpdateInfo(
    val serverIp: String,
    val remoteVersionCode: Long,
    val remoteVersionName: String,
    val currentVersionCode: Long,
    val currentVersionName: String,
    val hasUpdate: Boolean,
    val notes: String = ""
)

object WifiOtaUpdater {
    const val OTA_PORT = 8765

    fun getCurrentVersion(context: Context): Pair<Long, String> {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
            code to (pInfo.versionName ?: "1.0")
        } catch (_: Exception) {
            1L to "1.0"
        }
    }

    fun getPhoneWifiIp(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback) continue
                val addrs = intf.inetAddresses
                for (addr in addrs) {
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        val host = addr.hostAddress ?: continue
                        if (host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")) {
                            return host
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun checkForUpdate(context: Context, preferredIp: String): Result<OtaUpdateInfo> =
        withContext(Dispatchers.IO) {
            try {
                val (curCode, curName) = getCurrentVersion(context)
                val direct = fetchVersionJson(preferredIp.trim(), 1200)
                val (resolvedIp, json) = if (direct != null) {
                    preferredIp.trim() to direct
                } else {
                    val discovered = scanSubnetForServer()
                        ?: return@withContext Result.failure(
                            Exception("Could not find laptop OTA server on Wi-Fi (port $OTA_PORT). Make sure ota_server.py is running.")
                        )
                    IslandRepository.updateSettings { it.copy(otaServerIp = discovered.first) }
                    discovered
                }

                val remoteCode = json.optLong("versionCode", 1L)
                val remoteName = json.optString("versionName", "1.0")
                val notes = json.optString("notes", "")
                Result.success(
                    OtaUpdateInfo(
                        serverIp = resolvedIp,
                        remoteVersionCode = remoteCode,
                        remoteVersionName = remoteName,
                        currentVersionCode = curCode,
                        currentVersionName = curName,
                        hasUpdate = remoteCode > curCode,
                        notes = notes
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private suspend fun scanSubnetForServer(): Pair<String, JSONObject>? = coroutineScope {
        val phoneIp = getPhoneWifiIp() ?: return@coroutineScope null
        val prefix = phoneIp.substringBeforeLast('.', "")
        if (prefix.isBlank()) return@coroutineScope null

        val jobs = (1..254).map { host ->
            async(Dispatchers.IO) {
                val ip = "$prefix.$host"
                if (ip == phoneIp) return@async null
                val json = fetchVersionJson(ip, 450)
                if (json != null) ip to json else null
            }
        }
        jobs.awaitAll().firstOrNull { it != null }
    }

    private fun fetchVersionJson(ip: String, timeoutMs: Int): JSONObject? {
        if (ip.isBlank()) return null
        return try {
            val url = URL("http://$ip:$OTA_PORT/version.json")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
            }
            if (conn.responseCode == 200) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                JSONObject(body)
            } else {
                conn.disconnect()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        serverIp: String,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "dynamic-island-update.apk")
            if (apkFile.exists()) apkFile.delete()

            val url = URL("http://${serverIp.trim()}:$OTA_PORT/app-debug.apk")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 15000
                requestMethod = "GET"
            }
            if (conn.responseCode != 200) {
                conn.disconnect()
                return@withContext Result.failure(Exception("HTTP ${conn.responseCode} fetching APK"))
            }

            val totalBytes = conn.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(apkFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            conn.disconnect()

            withContext(Dispatchers.Main) {
                triggerApkInstall(context, apkFile)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun triggerApkInstall(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            return
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }
}
