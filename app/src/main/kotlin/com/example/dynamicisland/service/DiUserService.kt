package com.example.dynamicisland.service

import android.content.Context
import android.util.Base64
import androidx.annotation.Keep
import com.example.dynamicisland.IUserService
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import kotlin.system.exitProcess

/**
 * Privileged helper process started by Shizuku with the shell (ADB, uid 2000) identity.
 *
 * This is NOT a regular Android Service: Shizuku instantiates it reflectively through
 * app_process, so it must keep both constructors and implement IUserService.Stub.
 *
 * It can only run /system/bin commands with the same privileges as `adb shell`
 * (e.g. `uiautomator dump`, `input tap`). No root, no Accessibility Service required.
 */
class DiUserService : IUserService.Stub {

    @Keep
    constructor() : super()

    @Keep
    constructor(context: Context) : super()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exit() {
        destroy()
    }

    override fun runCommand(command: String): String {
        return try {
            exec(command).first
        } catch (t: Throwable) {
            "ERR:${t.javaClass.simpleName}: ${t.message}"
        }
    }

    override fun dumpUi(): String {
        return try {
            exec("/system/bin/rm -f $DUMP_PATH")
            val (out, _) = exec("$UIAUTOMATOR dump $DUMP_PATH")
            val file = File(DUMP_PATH)
            if (!file.exists() || file.length() == 0L) {
                return "ERR:uiautomator dump failed: ${out.take(400)}"
            }
            val bytes = file.readBytes()
            exec("/system/bin/rm -f $DUMP_PATH")
            if (bytes.size <= COMPRESS_THRESHOLD) {
                String(bytes, Charsets.UTF_8)
            } else {
                "GZ:" + Base64.encodeToString(gzip(bytes), Base64.NO_WRAP)
            }
        } catch (t: Throwable) {
            "ERR:${t.javaClass.simpleName}: ${t.message}"
        }
    }

    private fun exec(command: String): Pair<String, Int> {
        val pb = ProcessBuilder("/system/bin/sh", "-c", command)
        pb.redirectErrorStream(true)
        pb.environment().apply {
            // uiautomator / input are shell scripts around app_process; make sure the
            // environment they rely on exists even if the Shizuku server was started oddly.
            putIfAbsent("ANDROID_ROOT", "/system")
            putIfAbsent("ANDROID_DATA", "/data")
            if (get("PATH").isNullOrBlank()) {
                put("PATH", "/product/bin:/apex/com.android.runtime/bin:/apex/com.android.art/bin:/system_ext/bin:/system/bin:/system/xbin:/vendor/bin")
            }
        }
        val p = pb.start()
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val code = p.waitFor()
        return out to code
    }

    private fun gzip(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    companion object {
        private const val DUMP_PATH = "/data/local/tmp/di_ui_dump.xml"
        private const val UIAUTOMATOR = "/system/bin/uiautomator"
        private const val COMPRESS_THRESHOLD = 80_000
    }
}
