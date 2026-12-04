package com.example.dynamicisland.ui.island

import android.app.PendingIntent
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dynamicisland.MainActivity
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.service.DynamicAccessibilityService
import com.example.dynamicisland.model.ActiveIslandTab
import com.example.dynamicisland.model.CallActivity
import com.example.dynamicisland.model.IslandDisplayMode
import com.example.dynamicisland.model.IslandSettings
import com.example.dynamicisland.model.IslandThemeStyle
import com.example.dynamicisland.model.IslandUiState
import com.example.dynamicisland.model.MusicActivity
import com.example.dynamicisland.model.NotificationActivity
import com.example.dynamicisland.model.TimerActivity
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun DynamicIslandOverlay() {
    val uiState by IslandRepository.uiState.collectAsState()
    val settings by IslandRepository.settings.collectAsState()
    val notch by IslandRepository.notchGeometry.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) return
    if (uiState.isHiddenForForegroundApp) return

    if (uiState.isGesturePadOpen) {
        GesturePadOverlay()
        return
    }

    val primaryTab = uiState.primaryTab(settings)
    val secondaryTab = uiState.secondaryTab(primaryTab, settings)

    val mode = when {
        uiState.isExpanded -> IslandDisplayMode.EXPANDED
        primaryTab != null && !uiState.isCollapsedToPunchHole -> IslandDisplayMode.COMPACT
        settings.alwaysShowIdlePill -> IslandDisplayMode.IDLE_PILL
        else -> IslandDisplayMode.HIDDEN
    }

    if (mode == IslandDisplayMode.HIDDEN) return

    // Auto-collapse 3 seconds after last user inactivity
    LaunchedEffect(uiState.isExpanded, uiState.isCollapsedToPunchHole, primaryTab, uiState.interactionEpoch) {
        if (uiState.isExpanded || mode == IslandDisplayMode.COMPACT) {
            delay(3000L)
            IslandRepository.setExpanded(false)
            IslandRepository.setCollapsedToPunchHole(true)
        }
    }

    val notchWidthDp = with(density) { notch.width.toDp() }.coerceIn(24.dp, 48.dp)
    val notchHeightDp = with(density) { notch.height.toDp() }.coerceIn(20.dp, 30.dp)

    val targetWidth: Dp = when (mode) {
        IslandDisplayMode.HIDDEN -> 0.dp
        IslandDisplayMode.IDLE_PILL -> (notchWidthDp + 4.dp) * settings.widthScale
        IslandDisplayMode.COMPACT -> 204.dp * settings.widthScale
        IslandDisplayMode.EXPANDED -> 346.dp
    }

    val targetHeight: Dp = when (mode) {
        IslandDisplayMode.HIDDEN -> 0.dp
        IslandDisplayMode.IDLE_PILL -> notchHeightDp * settings.heightScale
        IslandDisplayMode.COMPACT -> (notchHeightDp.coerceAtLeast(32.dp)) * settings.heightScale
        IslandDisplayMode.EXPANDED -> when (primaryTab) {
            ActiveIslandTab.MUSIC,
            ActiveIslandTab.CALL -> {
                val bothCallAndMusic = uiState.call != null && uiState.music != null &&
                    settings.showCallPill && settings.showMusicPill
                if (bothCallAndMusic) 316.dp else if (primaryTab == ActiveIslandTab.MUSIC) 196.dp else 158.dp
            }
            ActiveIslandTab.NOTIFICATION -> 164.dp
            ActiveIslandTab.BATTERY,
            ActiveIslandTab.TIMER,
            ActiveIslandTab.BLUETOOTH -> 158.dp
            null -> 224.dp
        }
    }

    val targetCorner: Dp = when (mode) {
        IslandDisplayMode.EXPANDED -> 32.dp
        else -> 50.dp
    }

    val springSpec = spring<Dp>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    val animWidth by animateDpAsState(targetWidth, springSpec, label = "islandW")
    val animHeight by animateDpAsState(targetHeight, springSpec, label = "islandH")
    val animCorner by animateDpAsState(targetCorner, springSpec, label = "islandR")

    val glowTransition = rememberInfiniteTransition(label = "notchLights")
    val sweepAngle by glowTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1800, easing = androidx.compose.animation.core.LinearEasing)),
        label = "sweepAngle"
    )
    val musicLightA by glowTransition.animateColor(
        initialValue = Color(0xFF00E5FF),
        targetValue = Color(0xFFFF2D55),
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "musicLightA"
    )
    val musicLightB by glowTransition.animateColor(
        initialValue = Color(0xFFBF5AF2),
        targetValue = Color(0xFF00E676),
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "musicLightB"
    )
    val musicLightC by glowTransition.animateColor(
        initialValue = Color(0xFFFFEA00),
        targetValue = Color(0xFF2979FF),
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "musicLightC"
    )
    val callYellowA by glowTransition.animateColor(
        initialValue = Color(0xFFFFFF00),
        targetValue = Color(0xFFFFD600),
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "callYellowA"
    )
    val callYellowB by glowTransition.animateColor(
        initialValue = Color(0xFFFFF176),
        targetValue = Color(0xFFFFEA00),
        animationSpec = infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "callYellowB"
    )
    val callYellowC by glowTransition.animateColor(
        initialValue = Color(0xFFFFEE58),
        targetValue = Color(0xFFFDD835),
        animationSpec = infiniteRepeatable(tween(1000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "callYellowC"
    )
    val batteryGreenA by glowTransition.animateColor(
        initialValue = Color(0xFF00E676),
        targetValue = Color(0xFF00C853),
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "batteryGreenA"
    )
    val batteryGreenB by glowTransition.animateColor(
        initialValue = Color(0xFF69F0AE),
        targetValue = Color(0xFF2E7D32),
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "batteryGreenB"
    )
    val batteryGreenC by glowTransition.animateColor(
        initialValue = Color(0xFF00BFA5),
        targetValue = Color(0xFF4CAF50),
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "batteryGreenC"
    )

    val batteryLevel = uiState.battery?.level ?: 50
    val isBatteryFull = batteryLevel >= 100
    val isBatteryLow = batteryLevel < 20
    val batteryChargeBlueA = Color(0xFF00E5FF)
    val batteryChargeBlueB = Color(0xFF32ADE6)
    val batteryChargeBlueC = Color(0xFF64D2FF)
    val batteryAmberA = Color(0xFFFF9F0A)
    val batteryAmberB = Color(0xFFFFB300)
    val batteryAmberC = Color(0xFFFF6D00)

    val accentColor = when (primaryTab) {
        ActiveIslandTab.MUSIC -> musicLightA
        ActiveIslandTab.CALL -> callYellowA
        ActiveIslandTab.BATTERY -> when {
            isBatteryFull -> batteryGreenA
            isBatteryLow -> batteryAmberA
            else -> batteryChargeBlueA
        }
        ActiveIslandTab.BLUETOOTH -> Color(0xFF0A84FF)
        ActiveIslandTab.TIMER -> Color(0xFFFF9F0A)
        ActiveIslandTab.NOTIFICATION -> Color(0xFF5E5CE6)
        null -> Color(0xFF3A3A3C)
    }

    val ringColors = when {
        primaryTab == ActiveIslandTab.MUSIC && settings.showMusicGlow -> listOf(musicLightA, musicLightB, musicLightC, musicLightA)
        primaryTab == ActiveIslandTab.CALL && settings.showCallGlow -> listOf(callYellowA, callYellowB, callYellowC, callYellowA)
        primaryTab == ActiveIslandTab.BATTERY && settings.showBatteryGlow -> when {
            isBatteryFull -> listOf(batteryGreenA, batteryGreenB, batteryGreenC, batteryGreenA)
            isBatteryLow -> listOf(batteryAmberA, batteryAmberB, batteryAmberC, batteryAmberA)
            else -> listOf(batteryChargeBlueA, batteryChargeBlueB, batteryChargeBlueC, batteryChargeBlueA)
        }
        else -> null
    }

    val borderBrush: Brush = if (ringColors != null) {
        val rad = Math.toRadians(sweepAngle.toDouble())
        val dx = (kotlin.math.cos(rad) * 200f).toFloat()
        val dy = (kotlin.math.sin(rad) * 200f).toFloat()
        Brush.linearGradient(
            colors = ringColors,
            start = androidx.compose.ui.geometry.Offset(150f - dx, 60f - dy),
            end = androidx.compose.ui.geometry.Offset(150f + dx, 60f + dy)
        )
    } else when (settings.themeStyle) {
        IslandThemeStyle.APPLE_OLED -> Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.06f))
        )
        IslandThemeStyle.ADAPTIVE_GLOW -> Brush.linearGradient(
            listOf(accentColor.copy(alpha = 0.65f), Color.White.copy(alpha = 0.14f))
        )
        IslandThemeStyle.NEON_EDGE -> Brush.linearGradient(
            listOf(accentColor.copy(alpha = 0.95f), Color(0xFF0A84FF).copy(alpha = 0.85f))
        )
    }

    val shape = RoundedCornerShape(animCorner)

    val currentMode by rememberUpdatedState(mode)
    val currentExpanded by rememberUpdatedState(uiState.isExpanded)
    val currentSettings by rememberUpdatedState(settings)
    val currentPrimaryTab by rememberUpdatedState(primaryTab)
    val currentMusic by rememberUpdatedState(uiState.music)

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .background(Color.Transparent)
            .pointerInput(Unit) {
                var lastTapTime = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val downId = down.id
                    var totalDx = 0f
                    var totalDy = 0f
                    var lastX = down.position.x
                    var lastY = down.position.y
                    var isLongPress = false
                    var releaseConsumed = false
                    val downTime = System.currentTimeMillis()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == downId } ?: event.changes.firstOrNull()
                        if (change == null) break
                        if (!change.pressed) {
                            releaseConsumed = change.isConsumed
                            break
                        }
                        if (change.isConsumed) {
                            releaseConsumed = true
                            break
                        }
                        val dx = change.position.x - lastX
                        val dy = change.position.y - lastY
                        totalDx += dx
                        totalDy += dy
                        lastX = change.position.x
                        lastY = change.position.y

                        if (kotlin.math.abs(totalDx) > 35f || kotlin.math.abs(totalDy) > 35f) {
                            change.consume()
                        }
                        if (!isLongPress &&
                            kotlin.math.abs(totalDx) < 25f &&
                            kotlin.math.abs(totalDy) < 25f &&
                            System.currentTimeMillis() - downTime > 500L
                        ) {
                            isLongPress = true
                            if (currentSettings.hapticFeedback) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                            IslandRepository.executeGestureAction(context, currentSettings.longPressAction)
                        }
                    }

                    if (!isLongPress && !releaseConsumed) {
                        val absDx = kotlin.math.abs(totalDx)
                        val absDy = kotlin.math.abs(totalDy)
                        if (absDx > 45f && absDx > absDy &&
                            (currentMode == IslandDisplayMode.COMPACT || currentMode == IslandDisplayMode.IDLE_PILL)
                        ) {
                            val musicActive = currentMusic != null && currentSettings.showMusicPill
                            if (currentPrimaryTab == ActiveIslandTab.MUSIC ||
                                (currentMode == IslandDisplayMode.IDLE_PILL && musicActive)
                            ) {
                                if (totalDx < -45f) {
                                    if (currentSettings.hapticFeedback) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    }
                                    IslandRepository.onMediaNext?.invoke()
                                } else if (totalDx > 45f) {
                                    if (currentSettings.hapticFeedback) {
                                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                    }
                                    IslandRepository.onMediaPrevious?.invoke()
                                }
                            } else if (currentMode == IslandDisplayMode.COMPACT) {
                                if (totalDx > 60f) {
                                    IslandRepository.cycleActiveTab(1)
                                } else if (totalDx < -60f) {
                                    IslandRepository.dismissCurrentActivity()
                                }
                            }
                        } else if (absDx < 45f && absDy < 45f) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapTime < 280L) {
                                lastTapTime = 0L
                                if (currentSettings.hapticFeedback) {
                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                }
                                IslandRepository.executeGestureAction(context, currentSettings.doubleTapAction)
                            } else {
                                lastTapTime = now
                                if (currentSettings.hapticFeedback) {
                                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                                }
                                if (currentMode == IslandDisplayMode.IDLE_PILL) {
                                    IslandRepository.openFromPunchHole()
                                } else {
                                    IslandRepository.setExpanded(!currentExpanded)
                                }
                            }
                        }
                    }
                }
            }
            .padding(
                start = if (mode == IslandDisplayMode.IDLE_PILL) 24.dp else 0.dp,
                end = if (mode == IslandDisplayMode.IDLE_PILL) 24.dp else 0.dp,
                top = 8.dp,
                bottom = if (mode == IslandDisplayMode.IDLE_PILL) 20.dp else 0.dp
            )
    ) {
        Box(
            modifier = Modifier
                .width(animWidth)
                .height(animHeight)
                .shadow(
                    elevation = if (mode == IslandDisplayMode.EXPANDED) 20.dp else 8.dp,
                    shape = shape,
                    ambientColor = accentColor,
                    spotColor = accentColor
                )
                .clip(shape)
                .background(Color.Black)
                .border(
                    width = if (ringColors != null) settings.glowBorderWidthDp.dp else if (settings.themeStyle == IslandThemeStyle.NEON_EDGE) 2.dp else 1.dp,
                    brush = borderBrush,
                    shape = shape
                )
                .pointerInput(uiState.isExpanded, settings.doubleTapAction, settings.longPressAction) {
                    detectTapGestures(
                        onTap = {
                            if (settings.hapticFeedback) {
                                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            }
                            IslandRepository.setExpanded(!uiState.isExpanded)
                        },
                        onDoubleTap = {
                            if (settings.hapticFeedback) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                            IslandRepository.executeGestureAction(context, settings.doubleTapAction)
                        },
                        onLongPress = {
                            if (settings.hapticFeedback) {
                                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            }
                            IslandRepository.executeGestureAction(context, settings.longPressAction)
                        }
                    )
                }
        ) {
            AnimatedContent(
                targetState = mode to primaryTab,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                label = "islandContent"
            ) { (currentMode, tab) ->
                when (currentMode) {
                    IslandDisplayMode.HIDDEN -> Unit
                    IslandDisplayMode.IDLE_PILL -> IdlePillContent()
                    IslandDisplayMode.COMPACT -> CompactContent(
                        tab = tab,
                        uiState = uiState,
                        settings = settings,
                        accentColor = accentColor
                    )
                    IslandDisplayMode.EXPANDED -> ExpandedContent(
                        tab = tab,
                        uiState = uiState,
                        accentColor = accentColor,
                        onOpenSettings = {
                            IslandRepository.setExpanded(false)
                            val intent = Intent(context, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    )
                }
            }
        }

        // Split secondary mini-pill (Apple dual-activity)
        if (mode == IslandDisplayMode.COMPACT && secondaryTab != null) {
            Spacer(modifier = Modifier.width(6.dp))
            SecondaryMiniPill(
                tab = secondaryTab,
                uiState = uiState,
                height = animHeight,
                onClick = {
                    if (settings.hapticFeedback) {
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    }
                    IslandRepository.cycleActiveTab(1)
                }
            )
        }
    }
}

@Composable
private fun IdlePillContent() {
    Box(modifier = Modifier.fillMaxSize())
}

@Composable
private fun SecondaryMiniPill(
    tab: ActiveIslandTab,
    uiState: IslandUiState,
    height: Dp,
    onClick: () -> Unit
) {
    val icon = when (tab) {
        ActiveIslandTab.MUSIC -> Icons.Rounded.MusicNote
        ActiveIslandTab.CALL -> Icons.Rounded.Call
        ActiveIslandTab.TIMER -> Icons.Rounded.Timer
        ActiveIslandTab.NOTIFICATION -> Icons.Rounded.Notifications
        ActiveIslandTab.BATTERY -> Icons.Rounded.BatteryChargingFull
        ActiveIslandTab.BLUETOOTH -> Icons.Rounded.BluetoothAudio
    }
    val tint = when (tab) {
        ActiveIslandTab.CALL -> Color(0xFF34C759)
        ActiveIslandTab.TIMER -> Color(0xFFFF9F0A)
        ActiveIslandTab.MUSIC -> uiState.music?.accentColor ?: Color(0xFF1DB954)
        else -> Color.White
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(height)
            .clip(CircleShape)
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun CompactContent(
    tab: ActiveIslandTab?,
    uiState: IslandUiState,
    settings: IslandSettings,
    accentColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        when (tab) {
            ActiveIslandTab.MUSIC -> {
                val music = uiState.music
                if (music != null) {
                    BitmapOrIcon(
                        bitmap = music.albumArt,
                        fallbackIcon = Icons.Rounded.MusicNote,
                        tint = accentColor,
                        size = 22.dp,
                        isCircle = false
                    )
                    Spacer(Modifier.weight(1f))
                    if (settings.showVisualizer) {
                        AudioWaveformBars(isPlaying = music.isPlaying, color = accentColor)
                    } else {
                        Icon(
                            imageVector = if (music.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            ActiveIslandTab.CALL -> {
                val call = uiState.call
                if (call != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = null,
                            tint = Color(0xFF34C759),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = call.callerName,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(80.dp)
                        )
                    }
                    LiveCallTimerText(startTimeMs = call.startTimeMs, color = Color(0xFF34C759))
                }
            }
            ActiveIslandTab.NOTIFICATION -> {
                val notif = uiState.notification
                if (notif != null) {
                    BitmapOrIcon(
                        bitmap = notif.appIcon,
                        fallbackIcon = Icons.Rounded.Notifications,
                        tint = Color(0xFF5E5CE6),
                        size = 20.dp,
                        isCircle = true
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = notif.title,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            ActiveIslandTab.BATTERY -> {
                val bat = uiState.battery
                if (bat != null) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = Color(0xFF30D158),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${bat.level}%",
                        color = Color(0xFF30D158),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            ActiveIslandTab.BLUETOOTH -> {
                val bt = uiState.bluetooth
                if (bt != null) {
                    Icon(
                        imageVector = Icons.Rounded.BluetoothAudio,
                        contentDescription = null,
                        tint = Color(0xFF0A84FF),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = bt.deviceName,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            ActiveIslandTab.TIMER -> {
                val timer = uiState.timer
                if (timer != null) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = Color(0xFFFF9F0A),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = formatSeconds(timer.remainingSeconds),
                        color = Color(0xFFFF9F0A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            null -> Unit
        }
    }
}

@Composable
private fun ExpandedContent(
    tab: ActiveIslandTab?,
    uiState: IslandUiState,
    accentColor: Color,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val settings by IslandRepository.settings.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        when (tab) {
            ActiveIslandTab.MUSIC,
            ActiveIslandTab.CALL -> {
                val call = uiState.call
                val music = uiState.music
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (call != null && settings.showCallPill) {
                        ExpandedCallCard(call = call)
                    }
                    if (music != null && settings.showMusicPill) {
                        ExpandedMusicCard(music = music, accentColor = Color(0xFF00E5FF))
                    }
                }
            }
            ActiveIslandTab.NOTIFICATION -> {
                uiState.notification?.let { notif ->
                    ExpandedNotificationCard(notif = notif)
                }
            }
            ActiveIslandTab.TIMER -> {
                uiState.timer?.let { timer ->
                    ExpandedTimerCard(timer = timer)
                }
            }
            ActiveIslandTab.BATTERY -> {
                val bat = uiState.battery
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = Color(0xFF30D158),
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Charging", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${bat?.level ?: 100}% Battery", color = Color(0xFF30D158), fontSize = 13.sp)
                    }
                }
            }
            ActiveIslandTab.BLUETOOTH -> {
                val bt = uiState.bluetooth
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Icon(
                        imageVector = Icons.Rounded.BluetoothAudio,
                        contentDescription = null,
                        tint = Color(0xFF0A84FF),
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(bt?.deviceName ?: "Audio Device", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Connected", color = Color(0xFF0A84FF), fontSize = 13.sp)
                    }
                }
            }
            null -> {
                val nowTime = remember {
                    java.text.SimpleDateFormat("hh:mm", Locale.getDefault()).format(java.util.Date())
                }
                val nowAmPm = remember {
                    java.text.SimpleDateFormat("a", Locale.getDefault()).format(java.util.Date())
                }
                val nowDate = remember {
                    java.text.SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(java.util.Date())
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = nowTime,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            letterSpacing = (-0.5).sp
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = nowAmPm,
                            color = Color(0xFF64D2FF),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = nowDate.uppercase(Locale.getDefault()),
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF32ADE6).copy(alpha = 0.22f))
                                .border(0.75.dp, Color(0xFF32ADE6).copy(alpha = 0.5f), CircleShape)
                                .clickable {
                                    IslandRepository.setGesturePadOpen(true)
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Draw,
                                contentDescription = "Gesture Pad",
                                tint = Color(0xFF64D2FF),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E222D))
                                .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .clickable(onClick = onOpenSettings)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Settings",
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // Unified Master Volume Slider (Normal Quick Hub only)
                MasterVolumeSlider()

                // Cool Aurora Control Center Shortcuts (Normal Quick Hub only)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ControlCenterButton(
                        icon = if (uiState.isFlashlightOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                        label = if (uiState.isFlashlightOn) "On" else "Torch",
                        active = uiState.isFlashlightOn,
                        accentColor = Color(0xFFFFB300),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            IslandRepository.bumpInteraction()
                            IslandRepository.toggleFlashlight(context)
                        }
                    )
                    ControlCenterButton(
                        icon = Icons.Rounded.DoNotDisturbOn,
                        label = "DND",
                        active = uiState.isDndOn,
                        accentColor = Color(0xFFBF5AF2),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            IslandRepository.bumpInteraction()
                            IslandRepository.toggleDnd(context)
                        }
                    )
                    ControlCenterButton(
                        icon = Icons.Rounded.CellTower,
                        label = "4G/5G",
                        active = false,
                        accentColor = Color(0xFF30D158),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            IslandRepository.bumpInteraction()
                            IslandRepository.setExpanded(false)
                            DynamicAccessibilityService.startNetworkToggle(context)
                        }
                    )
                    ControlCenterButton(
                        icon = Icons.Rounded.Timer,
                        label = "25m",
                        active = uiState.timer != null,
                        accentColor = Color(0xFFFF9F0A),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            IslandRepository.bumpInteraction()
                            IslandRepository.startQuickTimer(1500, "25m Timer")
                        }
                    )
                    ControlCenterButton(
                        icon = Icons.Rounded.Draw,
                        label = "Draw",
                        active = false,
                        accentColor = Color(0xFF32ADE6),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            IslandRepository.setGesturePadOpen(true)
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExpandedMusicCard(music: MusicActivity, accentColor: Color) {
    val liveProgress = if (music.durationMs > 0L) {
        (music.positionMs.toFloat() / music.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(liveProgress) }
    val displayFraction = if (isDragging) dragFraction else liveProgress
    val displayPosMs = if (isDragging && music.durationMs > 0L) {
        (dragFraction * music.durationMs).toLong()
    } else {
        music.positionMs
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitmapOrIcon(
                bitmap = music.albumArt,
                fallbackIcon = Icons.Rounded.MusicNote,
                tint = accentColor,
                size = 52.dp,
                isCircle = false
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = music.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${music.artist} • ${music.appName}",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AudioWaveformBars(isPlaying = music.isPlaying, color = accentColor)
        }

        Spacer(Modifier.height(10.dp))

        if (music.durationMs > 0L) {
            RealtimeMusicScrubber(
                fraction = displayFraction,
                accentColor = accentColor,
                isPlaying = music.isPlaying,
                isDragging = isDragging,
                onDragStart = { f ->
                    IslandRepository.bumpInteraction()
                    isDragging = true
                    dragFraction = f
                },
                onDrag = { f ->
                    IslandRepository.bumpInteraction()
                    dragFraction = f
                },
                onDragEnd = {
                    val targetMs = (dragFraction * music.durationMs).toLong()
                    isDragging = false
                    IslandRepository.bumpInteraction()
                    IslandRepository.seekMusicLocally(targetMs)
                }
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatSeconds((displayPosMs / 1000L).toInt()),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 10.sp
                )
                Text(
                    text = formatSeconds((music.durationMs / 1000L).toInt()),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 10.sp
                )
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: App's exact custom actions (e.g. Like/Unlike/Heart/Thumbs) or built-in Heart
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (music.customActions.isNotEmpty()) {
                    music.customActions.take(2).forEach { ca ->
                        IconButton(
                            onClick = { IslandRepository.onMediaCustomAction?.invoke(ca.action, ca.extras) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            if (ca.icon != null && !ca.icon.isRecycled) {
                                Image(
                                    bitmap = ca.icon.asImageBitmap(),
                                    contentDescription = ca.name,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.FavoriteBorder,
                                    contentDescription = ca.name,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                } else {
                    IconButton(
                        onClick = { IslandRepository.toggleMusicLikeLocally() },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (music.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Like / Unlike",
                            tint = if (music.isLiked) Color(0xFFFF375F) else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Center: Prev / Play-Pause / Next
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconButton(
                    onClick = {
                        IslandRepository.bumpInteraction()
                        IslandRepository.onMediaPrevious?.invoke()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            IslandRepository.bumpInteraction()
                            IslandRepository.onMediaPlayPause?.invoke()
                        }
                ) {
                    Icon(
                        imageVector = if (music.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.Black,
                        modifier = Modifier.size(24.dp)
                    )
                }
                IconButton(
                    onClick = {
                        IslandRepository.bumpInteraction()
                        IslandRepository.onMediaNext?.invoke()
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }

            // Right: Open App
            IconButton(
                onClick = {
                    IslandRepository.onOpenApp?.invoke(music.packageName)
                    IslandRepository.setExpanded(false)
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = "Open Music App",
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun RealtimeMusicScrubber(
    fraction: Float,
    accentColor: Color,
    isPlaying: Boolean,
    isDragging: Boolean,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = fraction.coerceIn(0f, 1f)

    val waveTransition = rememberInfiniteTransition(label = "scrubberWave")
    val phase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1200, easing = androidx.compose.animation.core.LinearEasing)),
        label = "wavePhase"
    )

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / widthPx).coerceIn(0f, 1f)
                    onDragStart(f)
                    onDragEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        onDragStart((offset.x / widthPx).coerceIn(0f, 1f))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onDrag((change.position.x / widthPx).coerceIn(0f, 1f))
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val cy = size.height / 2f
            val splitX = w * clamped

            // Unplayed track
            drawLine(
                color = Color.White.copy(alpha = 0.22f),
                start = androidx.compose.ui.geometry.Offset(splitX, cy),
                end = androidx.compose.ui.geometry.Offset(w, cy),
                strokeWidth = 6f,
                cap = StrokeCap.Round
            )

            // Played animated sine-wave track
            if (splitX > 2f) {
                val amp = if (isPlaying && !isDragging) 6.5f else 0f
                val freq = 0.085f
                val activePhase = if (isPlaying) phase else 0f
                val wavePath = Path()
                var x = 0f
                while (x <= splitX) {
                    val y = cy + amp * kotlin.math.sin(x * freq - activePhase)
                    if (x == 0f) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                    x += 4f
                }
                val endY = cy + amp * kotlin.math.sin(splitX * freq - activePhase)
                wavePath.lineTo(splitX, endY)

                drawPath(
                    path = wavePath,
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color(0xFF00E5FF),
                            Color(0xFF5E5CE6),
                            Color(0xFFFF2D55),
                            Color(0xFFFFD60A)
                        )
                    ),
                    style = Stroke(width = if (isDragging) 9f else 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            // Glowing pill thumb
            val thumbRadius = if (isDragging) 14f else 10f
            drawCircle(
                color = accentColor.copy(alpha = 0.45f),
                radius = thumbRadius + 5f,
                center = androidx.compose.ui.geometry.Offset(splitX, cy)
            )
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = androidx.compose.ui.geometry.Offset(splitX, cy)
            )
        }
    }
}

@Composable
private fun ExpandedCallCard(call: CallActivity) {
    val context = LocalContext.current
    val settings by IslandRepository.settings.collectAsState()
    val uiState by IslandRepository.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BitmapOrIcon(
                bitmap = call.avatar,
                fallbackIcon = Icons.Rounded.Call,
                tint = Color(0xFF34C759),
                size = 42.dp,
                isCircle = true
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = call.callerName,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = call.callerSubtext,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!call.isIncoming) {
                        Spacer(Modifier.width(6.dp))
                        LiveCallTimerText(startTimeMs = call.startTimeMs, color = Color(0xFF34C759))
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Mute Mic
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (uiState.isCallMuted) Color.White else Color.White.copy(alpha = 0.16f))
                    .clickable {
                        IslandRepository.bumpInteraction()
                        IslandRepository.toggleCallMute(context, call)
                    }
            ) {
                Icon(
                    imageVector = if (uiState.isCallMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = "Mute Mic",
                    tint = if (uiState.isCallMuted) Color.Black else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Speaker
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (uiState.isCallSpeaker) Color.White else Color.White.copy(alpha = 0.16f))
                    .clickable {
                        IslandRepository.bumpInteraction()
                        IslandRepository.toggleCallSpeaker(context, call)
                    }
            ) {
                Icon(
                    imageVector = Icons.Rounded.VolumeUp,
                    contentDescription = "Speaker",
                    tint = if (uiState.isCallSpeaker) Color.Black else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (call.isIncoming) {
                // Answer
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34C759))
                        .clickable {
                            sendPendingIntent(call.answerIntent ?: call.contentIntent)
                            IslandRepository.updateCall(call.copy(isIncoming = false, isOngoing = true))
                        }
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = "Answer", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            // Cut / End Call
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFF3B30))
                    .clickable { IslandRepository.endCall(context, call) }
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = "Cut Call", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ExpandedNotificationCard(notif: NotificationActivity) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitmapOrIcon(
                bitmap = notif.appIcon,
                fallbackIcon = Icons.Rounded.Notifications,
                tint = Color(0xFF5E5CE6),
                size = 38.dp,
                isCircle = true
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = notif.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = notif.appName,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 11.sp
                )
            }
            IconButton(
                onClick = {
                    sendPendingIntent(notif.contentIntent)
                    IslandRepository.setExpanded(false)
                },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = { IslandRepository.muteApp(notif.packageName) },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Rounded.NotificationsOff, contentDescription = "Mute App", tint = Color(0xFFFF9F0A), modifier = Modifier.size(16.dp))
            }
            IconButton(
                onClick = { IslandRepository.dismissCurrentActivity() },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
            }
        }
        if (notif.text.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = notif.text,
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (notif.hasProgress) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (notif.progress.toFloat() / notif.maxProgress.toFloat()).coerceIn(0f, 1f) },
                color = Color(0xFF0A84FF),
                trackColor = Color.White.copy(alpha = 0.2f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun ExpandedTimerCard(timer: TimerActivity) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = null,
                tint = Color(0xFFFF9F0A),
                modifier = Modifier.size(32.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(timer.label, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Text(
                    text = formatSeconds(timer.remainingSeconds),
                    color = Color(0xFFFF9F0A),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Row {
            IconButton(onClick = { IslandRepository.toggleTimerPause() }) {
                Icon(
                    imageVector = if (timer.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Pause/Resume",
                    tint = Color.White
                )
            }
            IconButton(onClick = { IslandRepository.cancelTimer() }) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = Color(0xFFFF3B30))
            }
        }
    }
}

@Composable
private fun MasterVolumeSlider() {
    val context = LocalContext.current
    val settings by IslandRepository.settings.collectAsState()
    var volFraction by remember { mutableFloatStateOf(IslandRepository.getMasterVolumeFraction(context)) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val clamped = volFraction.coerceIn(0f, 1f)
    val isMuted = clamped <= 0.02f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(Color(0xFF181B24))
            .border(0.75.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(19.dp))
            .padding(horizontal = 10.dp)
    ) {
        Icon(
            imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
            contentDescription = "Mute All Volume",
            tint = if (isMuted) Color(0xFFFF453A) else Color(0xFF64D2FF),
            modifier = Modifier
                .size(18.dp)
                .clickable {
                    IslandRepository.bumpInteraction()
                    val next = if (isMuted) 0.6f else 0f
                    volFraction = next
                    IslandRepository.setMasterVolumeFraction(context, next)
                }
        )
        Spacer(Modifier.width(10.dp))
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        IslandRepository.bumpInteraction()
                        val f = (offset.x / widthPx).coerceIn(0f, 1f)
                        volFraction = f
                        IslandRepository.setMasterVolumeFraction(context, f)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            IslandRepository.bumpInteraction()
                            val f = (offset.x / widthPx).coerceIn(0f, 1f)
                            volFraction = f
                            IslandRepository.setMasterVolumeFraction(context, f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            IslandRepository.bumpInteraction()
                            val f = (change.position.x / widthPx).coerceIn(0f, 1f)
                            volFraction = f
                            IslandRepository.setMasterVolumeFraction(context, f)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clamped)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF32ADE6), Color(0xFF5E5CE6), Color(0xFFBF5AF2))
                            )
                        )
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "${(clamped * 100).toInt()}%",
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(32.dp)
        )
    }
}

@Composable
private fun ControlCenterButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (active) accentColor.copy(alpha = 0.28f) else Color(0xFF181B24)
            )
            .border(
                width = 1.dp,
                color = if (active) accentColor else accentColor.copy(alpha = 0.25f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accentColor else accentColor.copy(alpha = 0.9f),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun AudioWaveformBars(isPlaying: Boolean, color: Color) {
    val transition = rememberInfiniteTransition(label = "wave")
    val heights = listOf(
        transition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b1"
        ),
        transition.animateFloat(
            initialValue = 0.9f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b2"
        ),
        transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(290, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b3"
        ),
        transition.animateFloat(
            initialValue = 0.7f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(380, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b4"
        )
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.height(16.dp)
    ) {
        heights.forEach { anim ->
            val h = if (isPlaying) anim.value else 0.3f
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight(h)
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun BitmapOrIcon(
    bitmap: Bitmap?,
    fallbackIcon: ImageVector,
    tint: Color,
    size: Dp,
    isCircle: Boolean
) {
    val clipShape = if (isCircle) CircleShape else RoundedCornerShape(8.dp)
    if (bitmap != null && !bitmap.isRecycled) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(clipShape)
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(clipShape)
                .background(tint.copy(alpha = 0.22f))
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(size * 0.6f)
            )
        }
    }
}

@Composable
private fun LiveCallTimerText(startTimeMs: Long, color: Color) {
    var elapsedSec by remember(startTimeMs) {
        mutableLongStateOf(((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L))
    }
    LaunchedEffect(startTimeMs) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    Text(
        text = formatSeconds(elapsedSec.toInt()),
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
}

private fun formatSeconds(totalSec: Int): String {
    val m = (totalSec / 60).coerceAtLeast(0)
    val s = (totalSec % 60).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", m, s)
}

private fun sendPendingIntent(pi: PendingIntent?) {
    if (pi == null) return
    try {
        pi.send()
    } catch (_: Exception) {
    }
}
