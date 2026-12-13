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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.model.IslandUiState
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
            val showEnlarged = showBattery || uiState.timer != null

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
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(xOffPx, yOffPx) }
                ) {
                    if (isProximityNear) {
                        ProximityLockGuardPill()
                    } else if (showEnlarged) {
                        LockScreenEnlargedPill(uiState)
                    } else {
                        DynamicIslandOverlay()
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
            screenBrightness = if (near) 0.0f else 0.25f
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
private fun LockScreenEnlargedPill(uiState: IslandUiState) {
    val timer = uiState.timer
    val battery = uiState.battery

    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .width(276.dp)
            .clip(shape)
            .background(Color(0xFF0A0A0C))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
            .pointerInput(Unit) {
                detectTapGestures { /* Keep lock-screen pill open when tapping inside */ }
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (timer != null) {
            val hrs = timer.remainingSeconds / 3600
            val mins = (timer.remainingSeconds % 3600) / 60
            val secs = timer.remainingSeconds % 60
            val timeText = if (hrs > 0) {
                String.format(Locale.getDefault(), "%d:%02d:%02d", hrs, mins, secs)
            } else {
                String.format(Locale.getDefault(), "%02d:%02d", mins, secs)
            }
            val rawProgress = if (timer.totalSeconds > 0) {
                (timer.remainingSeconds.toFloat() / timer.totalSeconds.toFloat()).coerceIn(0f, 1f)
            } else 0f
            val animProgress by animateFloatAsState(
                targetValue = rawProgress,
                animationSpec = tween(durationMillis = 450),
                label = "timerDialProgress"
            )
            val dialColor = if (timer.isRunning) Color(0xFFFF9F0A) else Color(0xFFFF9F0A).copy(alpha = 0.45f)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Circular Diminishing Dial (tap number to add +1m)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .clickable { IslandRepository.addTimerSeconds(60) }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                        val stroke = 5.5.dp.toPx()
                        drawArc(
                            color = Color.White.copy(alpha = 0.12f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = dialColor,
                            startAngle = -90f,
                            sweepAngle = 360f * animProgress,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = timeText,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (hrs > 0) 14.sp else 17.sp
                        )
                        Text(
                            text = if (timer.isRunning) "+1m tap" else "PAUSED",
                            color = Color(0xFFFF9F0A),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 9.sp
                        )
                    }
                }

                // Timer Label & Controls (Pause/Resume, Reset, Stop/Close, +5m)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = timer.label,
                            color = Color.White.copy(alpha = 0.9f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFFF9F0A).copy(alpha = 0.18f))
                                .border(0.75.dp, Color(0xFFFF9F0A).copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                .clickable { IslandRepository.addTimerSeconds(300) }
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "+5m",
                                color = Color(0xFFFF9F0A),
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LockTimerControlButton(
                            icon = if (timer.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (timer.isRunning) "Pause" else "Resume",
                            tint = Color(0xFFFF9F0A),
                            bgColor = Color(0xFFFF9F0A).copy(alpha = 0.22f),
                            onClick = { IslandRepository.toggleTimerPause() }
                        )
                        LockTimerControlButton(
                            icon = Icons.Rounded.Replay,
                            contentDescription = "Reset",
                            tint = Color.White,
                            bgColor = Color.White.copy(alpha = 0.14f),
                            onClick = { IslandRepository.resetTimer() }
                        )
                        LockTimerControlButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = "Stop",
                            tint = Color(0xFFFF453A),
                            bgColor = Color(0xFFFF453A).copy(alpha = 0.22f),
                            onClick = { IslandRepository.cancelTimer() }
                        )
                    }
                }
            }
        }

        if (battery != null && (battery.isCharging || battery.level < 20 || timer != null)) {
            val batColor = when {
                battery.level >= 100 -> Color(0xFF00E676)
                battery.level < 20 -> Color(0xFFFF9F0A)
                battery.isCharging -> Color(0xFF00E5FF)
                else -> Color(0xFF64D2FF)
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
                            text = if (battery.isCharging) "Charging" else "Battery",
                            color = Color.White.copy(alpha = 0.85f),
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
                        trackColor = Color.White.copy(alpha = 0.14f)
                    )
                }
            }
        }
    }
}

@Composable
private fun LockTimerControlButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    bgColor: Color,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}
