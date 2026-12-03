package com.example.dynamicisland.automation

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import com.example.dynamicisland.service.DynamicAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class AutomationAction(val label: String) {
    OPEN_APP("Open App"),
    CLICK_TEXT("Click Text"),
    TYPE_TEXT("Type Text"),
    SCROLL_TO_TEXT("Scroll to Text"),
    TOGGLE_4G_5G("Toggle 4G / 5G"),
    OPEN_RADIO_INFO("Direct 4G/5G Radio Info"),
    HTTP_GET("HTTP Webhook (vol_control)"),
    RINGER_SILENT("Mute (Silent)"),
    RINGER_VIBRATE("Vibrate Mode"),
    RINGER_NORMAL("Ring (Unmute)"),
    BACK("Press Back"),
    HOME("Go Home"),
    WAIT("Wait")
}

data class AutomationStep(
    val action: AutomationAction,
    val searchText: String = "",
    val typeText: String = "",
    val delayMs: Long = 800L
)

data class PhoneAutomation(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val steps: List<AutomationStep>
)

object AutomationStore {
    private const val PREFS = "dynamic_island_automations"
    private const val KEY_JSON = "automations_json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var prefs: SharedPreferences? = null
    private val _automations = MutableStateFlow<List<PhoneAutomation>>(emptyList())
    val automations: StateFlow<List<PhoneAutomation>> = _automations.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs?.getString(KEY_JSON, null)
        if (raw == null) {
            save(defaultAutomations())
        } else {
            val existing = parseJson(raw).toMutableList()
            val existingIds = existing.map { it.id }.toSet()
            val missingPresets = defaultAutomations().filter { it.id !in existingIds }
            if (missingPresets.isNotEmpty()) {
                existing.addAll(missingPresets)
                save(existing)
            } else {
                _automations.value = existing
            }
        }
    }

    fun addAutomation(automation: PhoneAutomation) {
        save(_automations.value + automation)
    }

    fun updateAutomation(automation: PhoneAutomation) {
        save(_automations.value.map { if (it.id == automation.id) automation else it })
    }

    fun removeAutomation(id: String) {
        save(_automations.value.filterNot { it.id == id })
    }

    fun runById(context: Context, id: String) {
        val target = _automations.value.firstOrNull { it.id == id } ?: return
        runAutomation(context, target)
    }

    fun runToggle4g5g(context: Context) {
        val toggleAuto = _automations.value.firstOrNull {
            it.steps.any { s -> s.action == AutomationAction.TOGGLE_4G_5G }
        } ?: defaultAutomations().first()
        runAutomation(context, toggleAuto)
    }

    fun runAutomation(context: Context, automation: PhoneAutomation) {
        val service = DynamicAccessibilityService.instance
        if (service == null) {
            // Fallback for 4G/5G toggle even if Accessibility is off: open Mobile Network settings
            if (automation.steps.any { it.action == AutomationAction.TOGGLE_4G_5G }) {
                openMobileNetworkSettings(context)
            }
            CoroutineScope(Dispatchers.Main).launch {
                Toast.makeText(
                    context,
                    "Enable Accessibility for full UI automation",
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }

        scope.launch {
            for (step in automation.steps) {
                executeStep(step, service)
                delay(step.delayMs.coerceAtLeast(150L))
            }
        }
    }

    private suspend fun executeStep(step: AutomationStep, service: AccessibilityService) {
        when (step.action) {
            AutomationAction.OPEN_APP -> {
                try {
                    val launch = service.packageManager.getLaunchIntentForPackage(step.searchText)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        service.startActivity(launch)
                    }
                } catch (_: Exception) {
                }
            }
            AutomationAction.CLICK_TEXT -> {
                val node = findWithRetry(step.searchText, service)
                if (node != null) {
                    val clickable = NodeFinder.findClickableAncestor(node) ?: node
                    clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            }
            AutomationAction.TYPE_TEXT -> {
                val node = findWithRetry(step.searchText, service)
                if (node != null) {
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, step.typeText)
                    }
                    node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                }
            }
            AutomationAction.SCROLL_TO_TEXT -> {
                repeat(8) {
                    val root = service.rootInActiveWindow ?: return@repeat
                    if (NodeFinder.findNodeByText(root, step.searchText) != null) return
                    NodeFinder.findScrollableAncestor(root)
                        ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    delay(450L)
                }
            }
            AutomationAction.TOGGLE_4G_5G -> {
                executeToggle4g5g(service)
            }
            AutomationAction.OPEN_RADIO_INFO -> {
                openRadioInfo(service)
            }
            AutomationAction.HTTP_GET -> {
                executeHttpGet(service, step.searchText)
            }
            AutomationAction.RINGER_SILENT -> setRinger(service, AudioManager.RINGER_MODE_SILENT)
            AutomationAction.RINGER_VIBRATE -> setRinger(service, AudioManager.RINGER_MODE_VIBRATE)
            AutomationAction.RINGER_NORMAL -> setRinger(service, AudioManager.RINGER_MODE_NORMAL)
            AutomationAction.BACK -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            AutomationAction.HOME -> service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            AutomationAction.WAIT -> Unit
        }
    }

    private fun setRinger(context: Context, mode: Int) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.ringerMode = mode
        } catch (_: Exception) {
        }
    }

    private suspend fun executeToggle4g5g(service: AccessibilityService) {
        openMobileNetworkSettings(service)
        delay(900L)

        // Scroll & click Preferred network type / Network mode
        val prefLabels = listOf("Preferred network type", "Network mode", "Preferred network")
        var clickedMenu = false
        for (attempt in 0..4) {
            val root = service.rootInActiveWindow
            if (root != null) {
                for (label in prefLabels) {
                    val node = NodeFinder.findNodeByText(root, label)
                    if (node != null) {
                        val clickable = NodeFinder.findClickableAncestor(node) ?: node
                        clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                        clickedMenu = true
                        break
                    }
                }
                if (clickedMenu) break
                NodeFinder.findScrollableAncestor(root)
                    ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            delay(400L)
        }

        if (!clickedMenu) return
        delay(650L)

        // Toggle between 5G and 4G / LTE
        val root = service.rootInActiveWindow ?: return
        val prefIs5g = NodeFinder.findNodeByText(root, "5G")
        val prefIs4g = NodeFinder.findNodeByText(root, "4G") ?: NodeFinder.findNodeByText(root, "LTE")
        val targetNode = if (prefIs5g?.isChecked == true) prefIs4g else prefIs5g
        if (targetNode != null) {
            val clickable = NodeFinder.findClickableAncestor(targetNode) ?: targetNode
            clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            withContext(Dispatchers.Main) {
                Toast.makeText(service, "Toggled 4G / 5G", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun executeHttpGet(context: Context, urlStr: String) {
        if (urlStr.isBlank()) return
        scope.launch(Dispatchers.IO) {
            try {
                val url = java.net.URL(urlStr)
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 3000
                    readTimeout = 3000
                }
                val code = conn.responseCode
                conn.disconnect()
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Webhook sent (HTTP $code)", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Webhook failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openRadioInfo(context: Context) {
        val intents = listOf(
            Intent().setClassName("com.android.phone", "com.android.phone.settings.RadioInfo"),
            Intent().setClassName("com.android.settings", "com.android.settings.RadioInfo"),
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
        )
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    private fun openMobileNetworkSettings(context: Context) {
        val candidates = listOf(
            Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
            Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        )
        for (intent in candidates) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun findWithRetry(text: String, service: AccessibilityService): AccessibilityNodeInfo? {
        repeat(6) {
            val root = service.rootInActiveWindow
            if (root != null) {
                val found = NodeFinder.findNodeByText(root, text)
                if (found != null) return found
            }
            delay(450L)
        }
        return null
    }

    private fun save(list: List<PhoneAutomation>) {
        _automations.value = list
        val arr = JSONArray()
        list.forEach { a ->
            val stepsArr = JSONArray()
            a.steps.forEach { s ->
                stepsArr.put(
                    JSONObject()
                        .put("action", s.action.name)
                        .put("searchText", s.searchText)
                        .put("typeText", s.typeText)
                        .put("delayMs", s.delayMs)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("description", a.description)
                    .put("steps", stepsArr)
            )
        }
        prefs?.edit()?.putString(KEY_JSON, arr.toString())?.apply()
    }

    private fun parseJson(raw: String): List<PhoneAutomation> {
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                val sArr = obj.getJSONArray("steps")
                val steps = (0 until sArr.length()).map { j ->
                    val s = sArr.getJSONObject(j)
                    val actName = s.optString("action", AutomationAction.WAIT.name)
                    val act = AutomationAction.entries.firstOrNull { it.name == actName }
                        ?: AutomationAction.WAIT
                    AutomationStep(
                        action = act,
                        searchText = s.optString("searchText", ""),
                        typeText = s.optString("typeText", ""),
                        delayMs = s.optLong("delayMs", 800L)
                    )
                }
                PhoneAutomation(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    name = obj.optString("name", "Automation"),
                    description = obj.optString("description", ""),
                    steps = steps
                )
            }
        } catch (_: Exception) {
            defaultAutomations()
        }
    }

    private fun defaultAutomations(): List<PhoneAutomation> = listOf(
        PhoneAutomation(
            id = "preset_4g_5g",
            name = "Toggle 4G / 5G (Editable Steps)",
            description = "Opens Mobile Network settings, clicks Preferred network type, toggles 4G/5G",
            steps = listOf(
                AutomationStep(AutomationAction.TOGGLE_4G_5G, delayMs = 600L)
            )
        ),
        PhoneAutomation(
            id = "preset_4g_5g_custom",
            name = "Network Mode Setup (Custom Steps)",
            description = "Customizable step-by-step 4G/5G switcher for your phone's Settings text",
            steps = listOf(
                AutomationStep(AutomationAction.OPEN_APP, searchText = "com.android.settings", delayMs = 800L),
                AutomationStep(AutomationAction.CLICK_TEXT, searchText = "SIM", delayMs = 700L),
                AutomationStep(AutomationAction.CLICK_TEXT, searchText = "Preferred network type", delayMs = 700L),
                AutomationStep(AutomationAction.CLICK_TEXT, searchText = "5G", delayMs = 500L)
            )
        ),
        PhoneAutomation(
            id = "preset_vol_control_webhook",
            name = "PC Remote Trigger (vol_control)",
            description = "Sends HTTP GET to laptop port 15234 (from vol_control_app)",
            steps = listOf(
                AutomationStep(AutomationAction.HTTP_GET, searchText = "http://192.168.0.105:15234/cmd?action=start", delayMs = 300L)
            )
        )
    )
}
