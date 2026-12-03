package com.example.dynamicisland.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.dynamicisland.automation.AutomationStore
import com.example.dynamicisland.data.IslandRepository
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
    }

    private lateinit var windowManager: WindowManager
    private var composeView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @SuppressLint("ClickableViewAccessibility")
    override fun onServiceConnected() {
        super.onServiceConnected()
        isRunning = true
        instance = this
        IslandRepository.init(this)
        GestureStore.init(this)
        AutomationStore.init(this)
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

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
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

                    val shouldShow = settings.serviceEnabled && !uiState.isHiddenForForegroundApp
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
                        val newY = (notch.topY + (settings.yOffsetDp * density).toInt()).coerceAtLeast(0)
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui") return
        val muted = IslandRepository.settings.value.mutedPackages
        IslandRepository.setHiddenForForegroundApp(muted.contains(pkg))
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        instance = null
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
