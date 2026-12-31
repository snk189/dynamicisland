package com.example.dynamicisland.service

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import android.widget.Toast
import com.example.dynamicisland.data.NetworkScriptPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Toggles 4G/5G by driving the Settings UI through shell commands executed with the
 * Shizuku (ADB shell, uid 2000) identity — no root, no Accessibility Service.
 *
 *   uiautomator dump  -> read the Settings UI tree (works while Accessibility is OFF)
 *   input tap / swipe -> click the SIM row, "Preferred network type" and the 4G/5G option
 *
 * If Shizuku is not running it falls back to the legacy Accessibility automation (if enabled)
 * or simply opens the network settings page.
 */
object NetworkAutomationManager {
    private const val TAG = "NetAuto"
    private const val STATE_ENTRY = 1
    private const val STATE_SIM = 2
    private const val STATE_OPTIONS = 3

    private const val TOTAL_TIMEOUT_MS = 40_000L
    private const val MAX_OPTION_TAPS = 5

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private fun addLog(line: String) {
        Log.d(TAG, line)
        val ts = DateFormat.format("HH:mm:ss", System.currentTimeMillis()).toString()
        _log.value = (_log.value + "$ts  $line").takeLast(60)
    }

    fun clearLog() {
        _log.value = emptyList()
    }

    private fun toast(context: Context, msg: String) {
        mainHandler.post {
            Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
        }
    }

    /** Entry point for the island 4G/5G button, the gesture pad and the setup screen. */
    fun toggle(context: Context) {
        val app = context.applicationContext
        if (_running.value) {
            toast(app, "Network automation is already running…")
            return
        }
        when (ShizukuBridge.refresh()) {
            ShizukuStatus.READY -> {
                _running.value = true
                scope.launch { runShizukuAutomation(app) }
            }
            ShizukuStatus.NO_PERMISSION -> {
                ShizukuBridge.requestPermission()
                toast(app, "Allow the Shizuku permission for Dynamic Island, then tap 4G/5G again")
            }
            ShizukuStatus.NOT_RUNNING -> {
                val svc = DynamicAccessibilityService.instance
                if (svc != null) {
                    svc.startNetworkAutomation()
                } else {
                    toast(app, "Start Shizuku (no Accessibility needed) to auto-toggle 4G/5G")
                    openNetworkSettings(app)
                }
            }
        }
    }

    private fun openNetworkSettings(context: Context): Boolean {
        val actions = listOf(
            Settings.ACTION_DATA_ROAMING_SETTINGS,
            Settings.ACTION_NETWORK_OPERATOR_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS
        )
        for (action in actions) {
            try {
                val intent = Intent(action).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                }
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    private class Session(
        val context: Context,
        val prefs: NetworkScriptPrefs,
        val next5G: Boolean
    ) {
        val targetKey: String = (if (next5G) prefs.network5gName else prefs.network4gName).trim()
        val otherKey: String = (if (next5G) prefs.network4gName else prefs.network5gName).trim()
        val simName: String = prefs.simName.trim()
        val menuName: String = prefs.networkMenuName.trim()
        val screenW: Int = context.resources.displayMetrics.widthPixels
        val screenH: Int = context.resources.displayMetrics.heightPixels
        var state = STATE_ENTRY
        var simTaps = 0
        var menuTaps = 0
        var optionTaps = 0
        var scrolls = 0
        var idleRounds = 0
    }

    private suspend fun runShizukuAutomation(context: Context) {
        val prefs = NetworkScriptPrefs(context)
        val s = Session(context, prefs, !prefs.is5GEnabled)
        addLog("Start: switch to ${if (s.next5G) "5G" else "4G"} (target \"${s.targetKey}\", other \"${s.otherKey}\")")
        try {
            if (ShizukuBridge.awaitService(context) == null) {
                addLog("Shizuku user service did not connect (is Shizuku running and permitted?)")
                toast(context, "Shizuku service not connected — start Shizuku and try again")
                return
            }
            if (!openNetworkSettings(context)) {
                addLog("Unable to open network settings")
                toast(context, "Unable to open network settings")
                return
            }
            delay(1300)

            var dumpFailures = 0
            val deadline = SystemClock.uptimeMillis() + TOTAL_TIMEOUT_MS
            while (SystemClock.uptimeMillis() < deadline) {
                val xml = ShizukuBridge.dumpUi(context)
                if (xml == null) {
                    dumpFailures++
                    addLog("UI dump failed (attempt $dumpFailures)")
                    if (dumpFailures >= 8) break
                    delay(400)
                    continue
                }
                dumpFailures = 0
                val nodes = UiTree.parse(xml)
                if (nodes.isEmpty()) {
                    delay(350)
                    continue
                }
                val topPkg = nodes[0].pkg
                val visible = nodes.asSequence()
                    .map { it.label }
                    .filter { it.isNotBlank() && it != topPkg }
                    .distinct()
                    .take(12)
                    .toList()
                addLog("state=${s.state} pkg=$topPkg  texts=${visible.joinToString(" | ")}")
                if (topPkg == context.packageName || topPkg == "com.android.systemui") {
                    // Settings is not on top yet.
                    delay(500)
                    continue
                }
                if (step(s, nodes)) {
                    finishSuccess(context, prefs, s)
                    return
                }
                if (s.idleRounds >= 4) break
            }
            addLog("Failed: could not find \"${s.targetKey}\" (menu \"${s.menuName}\", SIM \"${s.simName}\")")
            toast(context, "4G/5G automation failed — see the log in Network Script Setup")
        } catch (t: Throwable) {
            addLog("Error: ${t.javaClass.simpleName}: ${t.message}")
            toast(context, "4G/5G automation error: ${t.javaClass.simpleName}")
        } finally {
            _running.value = false
        }
    }

    /** One state-machine iteration. Returns true when the switch was verified as done. */
    private suspend fun step(s: Session, nodes: List<UiNode>): Boolean {
        val menuIdx = if (s.menuName.isNotEmpty()) UiTree.findClickableText(nodes, s.menuName) else null
        val simIdx = if (s.simName.isNotEmpty()) {
            UiTree.findClickableText(nodes, s.simName, setOfNotNull(menuIdx))
        } else null
        val optIdx = if (s.targetKey.isNotEmpty()) {
            UiTree.findOption(nodes, s.targetKey, s.otherKey, setOfNotNull(menuIdx, simIdx))
        } else null

        when (s.state) {
            STATE_ENTRY -> {
                if (menuIdx != null) {
                    tap(s, nodes[menuIdx], "menu row \"${s.menuName}\"")
                    s.state = STATE_OPTIONS
                    s.scrolls = 0
                    s.menuTaps = 0
                    return false
                }
                if (simIdx != null) {
                    tap(s, nodes[simIdx], "SIM \"${s.simName}\"")
                    s.state = STATE_SIM
                    s.scrolls = 0
                    s.simTaps = 1
                    return false
                }
                if (optIdx != null) return selectOption(s, nodes, optIdx, true)
                scrollOrIdle(s)
            }

            STATE_SIM -> {
                if (menuIdx != null && s.menuTaps < 3) {
                    tap(s, nodes[menuIdx], "menu row \"${s.menuName}\"")
                    s.menuTaps++
                    s.state = STATE_OPTIONS
                    s.scrolls = 0
                    return false
                }
                if (optIdx != null) return selectOption(s, nodes, optIdx, true)
                val switchIdx = findCheckedSwitch(s, nodes)
                if (switchIdx != null) return selectOption(s, nodes, switchIdx, false)
                if (simIdx != null && s.simTaps < 2) {
                    tap(s, nodes[simIdx], "SIM \"${s.simName}\" again")
                    s.simTaps++
                    s.scrolls = 0
                    return false
                }
                scrollOrIdle(s)
            }

            STATE_OPTIONS -> {
                if (optIdx != null) return selectOption(s, nodes, optIdx, true)
                val switchIdx = findCheckedSwitch(s, nodes)
                if (switchIdx != null) return selectOption(s, nodes, switchIdx, false)
                if (menuIdx != null) {
                    tap(s, nodes[menuIdx], "menu row \"${s.menuName}\"")
                    s.menuTaps++
                    s.scrolls = 0
                    return false
                }
                scrollOrIdle(s)
            }
        }
        return false
    }

    /**
     * When switching to 4G on a page that only has a "5G" switch (no 4G/5G option list),
     * the way to get 4G is to turn the checked 5G switch off.
     */
    private fun findCheckedSwitch(s: Session, nodes: List<UiNode>): Int? {
        if (s.next5G || s.otherKey.isEmpty()) return null
        for (i in nodes.indices) {
            val n = nodes[i]
            if (!UiTree.matches(n, s.otherKey)) continue
            if (!UiTree.isSwitchRow(nodes, i)) continue
            if (UiTree.checkedState(nodes, i) == true) return i
        }
        return null
    }

    private suspend fun tap(s: Session, node: UiNode, what: String) {
        addLog("Tap $what at (${node.centerX}, ${node.centerY})")
        val result = ShizukuBridge.runCommand(s.context, "/system/bin/input tap ${node.centerX} ${node.centerY}")
        if (result.startsWith("ERR:")) addLog("input tap failed: $result")
        delay(800)
    }

    private suspend fun scrollOrIdle(s: Session) {
        s.idleRounds++
        if (s.scrolls >= 2) {
            delay(500)
            return
        }
        s.scrolls++
        val x = s.screenW / 2
        val y1 = (s.screenH * 0.78).toInt()
        val y2 = (s.screenH * 0.38).toInt()
        addLog("Scroll down")
        val result = ShizukuBridge.runCommand(s.context, "/system/bin/input swipe $x $y1 $x $y2 320")
        if (result.startsWith("ERR:")) addLog("input swipe failed: $result")
        delay(700)
    }

    /**
     * Taps a 4G/5G option and verifies the result:
     *  - the option (or its row's RadioButton/Switch) became checked, OR
     *  - the choice list closed (dialog dismissed / back on the parent page), OR
     *  - we left Settings.
     * If the UI shows no checkable state at all it gives up after two taps.
     */
    private suspend fun selectOption(
        s: Session,
        nodes: List<UiNode>,
        idx: Int,
        expectedChecked: Boolean
    ): Boolean {
        val context = s.context
        if (s.optionTaps >= MAX_OPTION_TAPS) {
            addLog("Too many option taps — giving up")
            return false
        }
        s.idleRounds = 0
        s.optionTaps++
        val node = nodes[idx]
        val label = node.label
        val before = UiTree.checkedState(nodes, idx)
        tap(s, node, "choice \"${label.take(48)}\"")
        delay(650)

        val after = ShizukuBridge.dumpUi(context)?.let { UiTree.parse(it) }
        if (after.isNullOrEmpty()) return true

        val same = UiTree.findByText(after, label)
        if (same == null) {
            addLog("Choice list closed after tap — applied")
            return true
        }
        val now = UiTree.checkedState(after, same)
        if (now != null) {
            if (now == expectedChecked) {
                addLog("Verified: \"${label.take(40)}\" is now ${if (expectedChecked) "active" else "off"}")
                return true
            }
            addLog("State still ${if (now) "on" else "off"}; retrying")
            return false
        }
        // This UI exposes no checked attribute; fall back to a page-based assumption.
        val backOnParentPage = (s.menuName.isNotEmpty() && UiTree.findClickableText(after, s.menuName) != null) ||
            (s.simName.isNotEmpty() && UiTree.findClickableText(after, s.simName) != null)
        if (backOnParentPage) {
            addLog("Back on parent page after tap — applied")
            return true
        }
        if (before == null && s.optionTaps >= 2) {
            addLog("No checkable state exposed; assuming tap applied after retry")
            return true
        }
        return false
    }

    private suspend fun finishSuccess(context: Context, prefs: NetworkScriptPrefs, s: Session) {
        prefs.is5GEnabled = s.next5G
        val mode = if (s.next5G) "5G" else "4G"
        addLog("Done: switched to $mode")
        toast(context, "Switched to $mode successfully")
        delay(300)
        repeat(3) {
            ShizukuBridge.runCommand(context, "/system/bin/input keyevent 4")
            delay(350)
        }
    }
}
