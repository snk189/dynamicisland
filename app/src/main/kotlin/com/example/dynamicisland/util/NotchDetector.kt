package com.example.dynamicisland.util

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.DisplayCutout
import android.view.WindowInsets
import android.view.WindowManager
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.model.NotchGeometry

object NotchDetector {

    fun detectFromActivity(activity: Activity): NotchGeometry {
        val wm = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val (screenW, screenH) = getScreenSize(activity, wm)
        val statusBarHeight = getStatusBarHeight(activity)

        val cutout: DisplayCutout? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.window.decorView.rootWindowInsets?.displayCutout
                ?: wm.currentWindowMetrics.windowInsets.displayCutout
        } else {
            activity.window.decorView.rootWindowInsets?.displayCutout
        }

        val geometry = buildGeometry(activity, cutout, screenW, screenH, statusBarHeight)
        IslandRepository.updateNotchGeometry(geometry)
        return geometry
    }

    fun detectFromContext(context: Context): NotchGeometry {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val (screenW, screenH) = getScreenSize(context, wm)
        val statusBarHeight = getStatusBarHeight(context)

        val cutout: DisplayCutout? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.windowInsets.displayCutout
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            @Suppress("DEPRECATION")
            wm.defaultDisplay.cutout
        } else {
            null
        }

        val geometry = buildGeometry(context, cutout, screenW, screenH, statusBarHeight)
        IslandRepository.updateNotchGeometry(geometry)
        return geometry
    }

    private fun buildGeometry(
        context: Context,
        cutout: DisplayCutout?,
        screenW: Int,
        screenH: Int,
        statusBarHeight: Int
    ): NotchGeometry {
        val density = context.resources.displayMetrics.density
        val topRect: Rect? = cutout?.boundingRects?.firstOrNull { rect ->
            rect.width() > 0 && rect.height() > 0 && rect.top <= statusBarHeight + (16 * density)
        }

        if (topRect != null) {
            val type = when {
                topRect.centerX() < screenW * 0.35f -> "Punch-Hole (Left)"
                topRect.centerX() > screenW * 0.65f -> "Punch-Hole (Right)"
                topRect.width() > screenW * 0.25f -> "Wide Notch / Pill"
                else -> "Punch-Hole (Center)"
            }
            val pillHeightPx = (26 * density).toInt()
            val computedTopY = if (topRect.top <= (4 * density).toInt()) {
                (topRect.bottom - pillHeightPx).coerceAtLeast((8 * density).toInt())
            } else {
                topRect.top
            }
            return NotchGeometry(
                detected = true,
                centerX = topRect.centerX(),
                topY = computedTopY,
                width = topRect.width().coerceAtLeast((28 * density).toInt()),
                height = topRect.height().coerceAtLeast((24 * density).toInt()),
                screenWidth = screenW,
                screenHeight = screenH,
                statusBarHeight = statusBarHeight,
                cutoutType = type
            )
        }

        val safeTop = cutout?.safeInsetTop ?: statusBarHeight
        val fallbackTop = ((safeTop * 0.16f).toInt()).coerceAtLeast((8 * density).toInt())
        return NotchGeometry(
            detected = false,
            centerX = screenW / 2,
            topY = fallbackTop,
            width = (36 * density).toInt(),
            height = (26 * density).toInt(),
            screenWidth = screenW,
            screenHeight = screenH,
            statusBarHeight = statusBarHeight,
            cutoutType = "No Cutout (Centered Status Bar)"
        )
    }

    private fun getScreenSize(context: Context, wm: WindowManager): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun getStatusBarHeight(context: Context): Int {
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) {
            context.resources.getDimensionPixelSize(resId)
        } else {
            (24 * context.resources.displayMetrics.density).toInt()
        }
    }
}
