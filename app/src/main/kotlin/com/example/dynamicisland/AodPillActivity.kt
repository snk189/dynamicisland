package com.example.dynamicisland

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.model.BatteryActivity
import com.example.dynamicisland.model.IslandUiState
import com.example.dynamicisland.model.TimerActivity
import com.example.dynamicisland.ui.island.DynamicIslandOverlay
import java.util.Locale

class AodPillActivity : ComponentActivity(), SensorEventListener {
    private var sensorManager: SensorManager? = null
    private var proximitySensors: List<Sensor> = emptyList()
    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var isProximityNear by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        IslandRepository.init(this)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        proximitySensors = sensorManager?.getSensorList(Sensor.TYPE_PROXIMITY).orEmpty()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm != null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            proximityWakeLock = pm.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "DynamicIsland:AodProximity"
            ).apply { setReferenceCounted(false) }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        updateBrightness(near = false)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setContent {
            val notch by IslandRepository.notchGeometry.collectAsState()
            val settings by IslandRepository.settings.collectAsState()
            val uiState by IslandRepository.uiState.collectAsState()
            val density = LocalDensity.current

            val showBattery = uiState.battery != null && (uiState.battery!!.isCharging || uiState.battery!!.level < 20)
            val activeTimer = uiState.timer

            val xOffPx = (notch.centerX - notch.screenWidth / 2) + (settings.xOffsetDp * density.density).toInt()
            val yOffPx = (notch.topY + (settings.yOffsetDp * density.density).toInt() - 2).coerceAtLeast(0)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .then(
                        if (isProximityNear) {
                            Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        event.changes.forEach { it.consume() }
                                        if (event.changes.none { it.pressed }) break
                                    }
                                }
                            }
                        } else {
                            Modifier.pointerInput(Unit) {
                                detectTapGestures(
                                    onDoubleTap = { finish() },
                                    onTap = { finish() }
                                )
                            }
                        }
                    )
            ) {
                if (isProximityNear) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset { IntOffset(xOffPx, yOffPx) }
                    ) {
                        ProximityLockGuardPill()
                    }
                } else if (activeTimer != null) {
                    Box(
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        LockScreenMinimalTimer(
                            timer = activeTimer,
                            battery = uiState.battery.takeIf { showBattery }
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset { IntOffset(xOffPx, yOffPx) }
                    ) {
                        if (showBattery) {
                            LockScreenEnlargedPill(uiState)
                        } else {
                            DynamicIslandOverlay()
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        proximitySensors.forEach { sensor ->
            sensorManager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_FASTEST)
        }
        try {
            if (proximityWakeLock?.isHeld == false) {
                proximityWakeLock?.acquire(10 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    override fun onPause() {
        super.onPause()
        sensorManager?.unregisterListener(this)
        try {
            if (proximityWakeLock?.isHeld == true) {
                proximityWakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_PROXIMITY) {
            val maxRange = event.sensor.maximumRange
            val threshold = if (maxRange > 0f) minOf(maxRange, 5f) else 1f
            val near = event.values[0] < threshold
            if (isProximityNear != near) {
                isProximityNear = near
                updateBrightness(near)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun updateBrightness(near: Boolean) {
        if (near) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        window.attributes = window.attributes.apply {
            screenBrightness = if (near) 0.0f else 0.09f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
    }
}

@Composable
private fun ProximityLockGuardPill() {
    val shape = RoundedCornerShape(30.dp)
    Row(
        modifier = Modifier
            .width(260.dp)
            .clip(shape)
            .background(Color(0xFF0A0A0C))
            .border(1.dp, Color(0xFFFF9F0A).copy(alpha = 0.45f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = Color(0xFFFF9F0A),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Pocket Guard • Touch Locked",
            color = Color.White.copy(alpha = 0.78f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun LockScreenMinimalTimer(
    timer: TimerActivity,
    battery: BatteryActivity?
) {
    val hrs = timer.remainingSeconds / 3600
    val mins = (timer.remainingSeconds % 3600) / 60
    val secs = timer.remainingSeconds % 60
    val timeText = if (hrs > 0) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { IslandRepository.toggleTimerPause() },
                    onDoubleTap = { IslandRepository.cancelTimer() },
                    onLongPress = { IslandRepository.resetTimer() }
                )
            }
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Text(
            text = timeText,
            color = if (timer.isRunning) Color.White else Color.White.copy(alpha = 0.45f),
            fontWeight = FontWeight.Bold,
            fontSize = if (hrs > 0) 40.sp else 52.sp,
            letterSpacing = 1.sp
        )
        if (!timer.isRunning) {
            Text(
                text = "PAUSED",
                color = Color.White.copy(alpha = 0.6f),
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.5.sp
            )
        }
        if (battery != null) {
            Text(
                text = "${battery.level}%",
                color = Color.White.copy(alpha = 0.65f),
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun LockScreenEnlargedPill(uiState: IslandUiState) {
    val battery = uiState.battery ?: return

    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .width(276.dp)
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.09f), shape)
            .pointerInput(Unit) {
                detectTapGestures { /* Keep lock-screen pill open when tapping inside */ }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        val batColor = when {
            battery.level < 20 -> Color(0xFFFF3B30).copy(alpha = 0.78f)
            battery.level >= 100 -> Color(0xFF00E676).copy(alpha = 0.75f)
            battery.isCharging -> Color(0xFF00E5FF).copy(alpha = 0.75f)
            else -> Color(0xFF64D2FF).copy(alpha = 0.75f)
        }
        val statusLabel = when {
            battery.level >= 100 -> "Charged"
            battery.isCharging -> "Charging"
            else -> "Battery"
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Rounded.BatteryChargingFull,
                contentDescription = null,
                tint = batColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = statusLabel,
                        color = Color.White.copy(alpha = 0.65f),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "${battery.level}%",
                        color = batColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { (battery.level / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = batColor,
                    trackColor = Color.White.copy(alpha = 0.10f)
                )
            }
        }
    }
}
