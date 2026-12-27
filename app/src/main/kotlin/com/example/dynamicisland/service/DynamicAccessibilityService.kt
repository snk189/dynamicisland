package com.example.dynamicisland.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.data.NetworkScriptPrefs
import com.example.dynamicisland.ui.island.DynamicIslandOverlay
import com.example.dynamicisland.util.GestureStore
import com.example.dynamicisland.util.NotchDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class DynamicAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var instance: DynamicAccessibilityService? = null
            private set

        fun startNetworkToggle(context: Context) {
            val svc = instance
            if (svc == null) {
                val intents = listOf(
                    Intent(Settings.ACTION_DATA_ROAMING_SETTINGS),
                    Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
                    Intent(Settings.ACTION_WIRELESS_SETTINGS)
                )
                for (intent in intents) {
                    try {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                        Toast.makeText(
                            context,
                            "Opened Network Settings (enable Accessibility to auto-tap 4G/5G)",
                            Toast.LENGTH_SHORT
                        ).show()
                        return
                    } catch (_: Exception) {
                    }
                }
                return
            }
            svc.startNetworkAutomation()
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var networkPrefs: NetworkScriptPrefs
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var automationState = 0
    private var lastStepClickMs = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val timeoutRunnable = Runnable {
        if (automationState > 0) {
            Toast.makeText(this, "Network Automation failed or timed out.", Toast.LENGTH_SHORT).show()
        }
        automationState = 0
    }
    private val retryRunnable = object : Runnable {
        override fun run() {
            if (automationState in 1..3) {
                handleNetworkAutomation()
                if (automationState in 1..3) {
                    handler.postDelayed(this, 350L)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        instance = this
        IslandRepository.init(this)
        GestureStore.init(this)
        networkPrefs = NetworkScriptPrefs(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        if (!IslandRepository.notchGeometry.value.detected) {
            NotchDetector.detectFromContext(this)
        }

        val owner = OverlayLifecycleOwner().apply {
            performCreate()
            performResume()
        }
        lifecycleOwner = owner

        val notch = IslandRepository.notchGeometry.value
        val settings = IslandRepository.settings.value
        val density = resources.displayMetrics.density

        val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = (notch.centerX - notch.screenWidth / 2) + (settings.xOffsetDp * density).toInt()
            y = notch.topY + (settings.yOffsetDp * density).toInt()
            layoutInDisplayCutoutMode = cutoutMode
        }
        layoutParams = params

        val view = ComposeView(this).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    IslandRepository.setExpanded(false)
                }
                false
            }
            setContent {
                DynamicIslandOverlay()
            }
        }
        composeView = view

        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {
        }

        observeChanges()
    }

    private fun observeChanges() {
        serviceScope.launch {
            combine(
                IslandRepository.notchGeometry,
                IslandRepository.settings,
                IslandRepository.uiState
            ) { notch, settings, uiState -> Triple(notch, settings, uiState) }
                .collect { (notch, settings, uiState) ->
                    val view = composeView ?: return@collect
                    val params = layoutParams ?: return@collect

                    val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                    val shouldShow = !isLandscape && settings.serviceEnabled && !uiState.isHiddenForForegroundApp
                    view.visibility = if (shouldShow) View.VISIBLE else View.GONE

                    if (uiState.isGesturePadOpen) {
                        if (params.width != WindowManager.LayoutParams.MATCH_PARENT) {
                            params.width = WindowManager.LayoutParams.MATCH_PARENT
                            params.height = WindowManager.LayoutParams.MATCH_PARENT
                            params.x = 0
                            params.y = 0
                            try {
                                windowManager.updateViewLayout(view, params)
                            } catch (_: Exception) {
                            }
                        }
                    } else {
                        val density = resources.displayMetrics.density
                        val newX = (notch.centerX - notch.screenWidth / 2) + (settings.xOffsetDp * density).toInt()
                        val newY = (notch.topY + (settings.yOffsetDp * density).toInt() - 2).coerceAtLeast(0)
                        if (params.width != WindowManager.LayoutParams.WRAP_CONTENT || params.x != newX || params.y != newY) {
                            params.width = WindowManager.LayoutParams.WRAP_CONTENT
                            params.height = WindowManager.LayoutParams.WRAP_CONTENT
                            params.x = newX
                            params.y = newY
                            try {
                                windowManager.updateViewLayout(view, params)
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
        }
    }

    private fun startNetworkAutomation() {
        automationState = 1
        lastStepClickMs = 0L
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(retryRunnable)
        handler.postDelayed(timeoutRunnable, 12000L)
        handler.postDelayed(retryRunnable, 450L)

        val intent = Intent(Settings.ACTION_DATA_ROAMING_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            try {
                val fallback = Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                }
                startActivity(fallback)
            } catch (_: Exception) {
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = km?.isKeyguardLocked == true
        val pkg = event?.packageName?.toString()
        if (isLocked) {
            IslandRepository.setHiddenForForegroundApp(false)
        } else if (!pkg.isNullOrEmpty() && pkg != packageName && pkg != "com.android.systemui") {
            val muted = IslandRepository.settings.value.mutedPackages
            IslandRepository.setHiddenForForegroundApp(muted.contains(pkg))
        }

        if (automationState > 0) {
            handleNetworkAutomation()
        }

        // Real-time tracking: if user manually clicks 4G or 5G in Settings, sync state
        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED &&
            (pkg == "com.android.settings" || pkg == "com.android.phone")
        ) {
            val node = event.source
            if (node != null) {
                if (doesNodeContainText(node, networkPrefs.network5gName)) {
                    networkPrefs.is5GEnabled = true
                } else if (doesNodeContainText(node, networkPrefs.network4gName)) {
                    networkPrefs.is5GEnabled = false
                }
            }
        }
    }

    private fun findSettingsRoot(): AccessibilityNodeInfo? {
        val active = rootInActiveWindow
        if (active?.packageName?.toString() in setOf("com.android.settings", "com.android.phone")) {
            return active
        }
        return windows?.firstOrNull {
            it.root?.packageName?.toString() in setOf("com.android.settings", "com.android.phone")
        }?.root ?: active
    }

    private fun handleNetworkAutomation() {
        val now = System.currentTimeMillis()
        if (now - lastStepClickMs < 350L) return
        val rootNode = findSettingsRoot() ?: return

        val nextMode = !networkPrefs.is5GEnabled
        val targetText = if (nextMode) networkPrefs.network5gName else networkPrefs.network4gName

        when (automationState) {
            1 -> {
                if (clickNodeWithText(rootNode, targetText)) {
                    finishNetworkSwitch(nextMode)
                } else if (clickNodeWithText(rootNode, networkPrefs.networkMenuName)) {
                    lastStepClickMs = now
                    automationState = 3
                } else if (clickNodeWithText(rootNode, networkPrefs.simName)) {
                    lastStepClickMs = now
                    automationState = 2
                } else {
                    scrollForwardOnce(rootNode)
                    lastStepClickMs = now
                }
            }
            2 -> {
                if (clickNodeWithText(rootNode, targetText)) {
                    finishNetworkSwitch(nextMode)
                } else if (clickNodeWithText(rootNode, networkPrefs.networkMenuName)) {
                    lastStepClickMs = now
                    automationState = 3
                } else {
                    scrollForwardOnce(rootNode)
                    lastStepClickMs = now
                }
            }
            3 -> {
                if (clickNodeWithText(rootNode, targetText)) {
                    finishNetworkSwitch(nextMode)
                } else {
                    scrollForwardOnce(rootNode)
                    lastStepClickMs = now
                }
            }
        }
    }

    private fun finishNetworkSwitch(nextMode: Boolean) {
        networkPrefs.is5GEnabled = nextMode
        automationState = 4
        lastStepClickMs = System.currentTimeMillis()
        handler.removeCallbacks(timeoutRunnable)
        handler.removeCallbacks(retryRunnable)

        Toast.makeText(
            this,
            "Switched to ${if (nextMode) "5G" else "4G"} successfully!",
            Toast.LENGTH_SHORT
        ).show()

        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 400L)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 800L)
        handler.postDelayed({ automationState = 0 }, 1000L)
    }

    private fun scrollForwardOnce(node: AccessibilityNodeInfo): Boolean {
        if (node.isScrollable) {
            return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null && scrollForwardOnce(child)) return true
        }
        return false
    }

    private fun doesNodeContainText(node: AccessibilityNodeInfo?, text: String): Boolean {
        if (node == null || text.isBlank()) return false
        if (node.text?.toString()?.contains(text, ignoreCase = true) == true ||
            node.contentDescription?.toString()?.contains(text, ignoreCase = true) == true
        ) {
            return true
        }
        for (i in 0 until node.childCount) {
            if (doesNodeContainText(node.getChild(i), text)) return true
        }
        return false
    }

    private fun clickNodeWithText(node: AccessibilityNodeInfo, text: String): Boolean {
        val target = text.trim()
        if (target.isBlank()) return false
        if (node.text?.toString()?.contains(target, ignoreCase = true) == true ||
            node.contentDescription?.toString()?.contains(target, ignoreCase = true) == true
        ) {
            val rect = Rect()
            node.getBoundsInScreen(rect)

            var clickableNode: AccessibilityNodeInfo? = node
            while (clickableNode != null && !clickableNode.isClickable) {
                clickableNode = clickableNode.parent
            }
            val clicked = clickableNode != null && clickableNode.isClickable &&
                clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (clicked) return true

            if (!rect.isEmpty) {
                val path = Path().apply {
                    moveTo(rect.exactCenterX(), rect.exactCenterY())
                }
                val gestureBuilder = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
                dispatchGesture(gestureBuilder.build(), null, null)
                return true
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null && clickNodeWithText(child, target)) {
                return true
            }
        }
        return false
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        instance = null
        handler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        composeView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        composeView = null
        lifecycleOwner?.performDestroy()
        lifecycleOwner = null
    }
}
