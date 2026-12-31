package com.example.dynamicisland.service

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import android.util.Log
import com.example.dynamicisland.IUserService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

enum class ShizukuStatus { NOT_RUNNING, NO_PERMISSION, READY }

/**
 * Single point of contact with Shizuku and the privileged user service.
 *
 * Shizuku is started by the user through Wireless Debugging (no root) and runs commands
 * with the ADB shell uid (2000). When Shizuku is not running or permission is not granted
 * every method fails gracefully and callers fall back to the old behaviour.
 */
object ShizukuBridge {
    private const val TAG = "ShizukuBridge"
    private const val REQUEST_CODE = 4815
    const val SHIZUKU_PACKAGE = "moe.shizuku.manager"
    private const val SERVICE_TAG = "di_net_auto"

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Mutex()

    @Volatile
    private var service: IUserService? = null

    @Volatile
    private var binding: CompletableDeferred<IUserService>? = null

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val s = if (binder != null && binder.pingBinder()) {
                try {
                    IUserService.Stub.asInterface(binder)
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
            service = s
            if (s != null) {
                binding?.let { if (it.isActive) it.complete(s) }
                binding = null
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
        }
    }

    fun init(app: Application) {
        Shizuku.addBinderReceivedListenerSticky({ refresh() }, mainHandler)
        Shizuku.addBinderDeadListener({
            service = null
            refresh()
        }, mainHandler)
        Shizuku.addRequestPermissionResultListener({ _, _ ->
            refresh()
        }, mainHandler)
        refresh()
    }

    /** Recomputed status; also clears a stale user-service connection. */
    fun refresh(): ShizukuStatus {
        val s = computeStatus()
        _status.value = s
        if (s != ShizukuStatus.READY) service = null
        return s
    }

    private fun computeStatus(): ShizukuStatus {
        return try {
            if (!Shizuku.pingBinder()) return ShizukuStatus.NOT_RUNNING
            if (Shizuku.isPreV11()) return ShizukuStatus.NOT_RUNNING
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.NO_PERMISSION
            }
        } catch (_: Throwable) {
            ShizukuStatus.NOT_RUNNING
        }
    }

    /** Shows the Shizuku "allow" dialog. Result arrives through the permission listener. */
    fun requestPermission(): Boolean {
        return try {
            if (Shizuku.pingBinder() && !Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE)
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun userServiceArgs(context: Context): Shizuku.UserServiceArgs {
        val versionCode = try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
        } catch (_: Throwable) {
            1
        }
        return Shizuku.UserServiceArgs(ComponentName(context.packageName, DiUserService::class.java.name))
            .daemon(false)
            .processNameSuffix("netauto")
            .debuggable(false)
            .version(versionCode)
            .tag(SERVICE_TAG)
    }

    /** Returns the connected user service, binding it on demand. Null if Shizuku is unavailable. */
    suspend fun awaitService(context: Context, timeoutMs: Long = 8_000L): IUserService? {
        if (refresh() != ShizukuStatus.READY) return null
        val existing = service
        if (existing != null && existing.asBinder().pingBinder()) return existing
        service = null
        val ctx = context.applicationContext
        return lock.withLock {
            val again = service
            if (again != null && again.asBinder().pingBinder()) return@withLock again
            val deferred = CompletableDeferred<IUserService>()
            binding = deferred
            try {
                Shizuku.bindUserService(userServiceArgs(ctx), conn)
                withTimeoutOrNull(timeoutMs) { deferred.await() }
            } catch (t: Throwable) {
                Log.w(TAG, "bindUserService failed", t)
                null
            } finally {
                if (binding === deferred) binding = null
            }
        }
    }

    suspend fun runCommand(context: Context, command: String): String {
        val svc = awaitService(context) ?: return "ERR:shizuku service unavailable"
        val result = withContext(Dispatchers.IO) {
            try {
                svc.runCommand(command)
            } catch (t: Throwable) {
                service = null
                "ERR:${t.javaClass.simpleName}: ${t.message}"
            }
        }
        return result
    }

    /** Dumps the current window hierarchy (uiautomator XML) or null on failure. */
    suspend fun dumpUi(context: Context): String? {
        val svc = awaitService(context) ?: return null
        val raw = withContext(Dispatchers.IO) {
            try {
                svc.dumpUi()
            } catch (t: Throwable) {
                service = null
                "ERR:${t.javaClass.simpleName}: ${t.message}"
            }
        }
        if (raw.startsWith("GZ:")) {
            return try {
                val bytes = Base64.decode(raw.substring(3), Base64.DEFAULT)
                GZIPInputStream(ByteArrayInputStream(bytes))
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            } catch (_: Throwable) {
                null
            }
        }
        if (raw.startsWith("ERR:")) {
            Log.w(TAG, raw)
            return null
        }
        return raw
    }
}
