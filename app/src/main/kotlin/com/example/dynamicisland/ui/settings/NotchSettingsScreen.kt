package com.example.dynamicisland.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.model.GestureAction
import com.example.dynamicisland.model.IslandThemeStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotchSettingsScreen() {
    val settings by IslandRepository.settings.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Notch & Style",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        // Notch Fine-Tuning
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Notch Position & Size", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    OutlinedButton(
                        onClick = {
                            IslandRepository.updateSettings {
                                it.copy(xOffsetDp = 0f, yOffsetDp = 0f, widthScale = 1f, heightScale = 1f)
                            }
                        }
                    ) {
                        Text("Reset", fontSize = 12.sp)
                    }
                }

                SliderRow(
                    label = "Horizontal Offset (${settings.xOffsetDp.roundToInt()} dp)",
                    value = settings.xOffsetDp,
                    range = -120f..120f
                ) { v -> IslandRepository.updateSettings { it.copy(xOffsetDp = v) } }

                SliderRow(
                    label = "Vertical Offset (${settings.yOffsetDp.roundToInt()} dp)",
                    value = settings.yOffsetDp,
                    range = -20f..60f
                ) { v -> IslandRepository.updateSettings { it.copy(yOffsetDp = v) } }

                SliderRow(
                    label = "Width Scale (${String.format("%.2f", settings.widthScale)}x)",
                    value = settings.widthScale,
                    range = 0.75f..1.35f
                ) { v -> IslandRepository.updateSettings { it.copy(widthScale = v) } }

                SliderRow(
                    label = "Height Scale (${String.format("%.2f", settings.heightScale)}x)",
                    value = settings.heightScale,
                    range = 0.8f..1.35f
                ) { v -> IslandRepository.updateSettings { it.copy(heightScale = v) } }
            }
        }

        // Theme Style
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Island Visual Theme", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                IslandThemeStyle.entries.forEach { style ->
                    FilterChip(
                        selected = settings.themeStyle == style,
                        onClick = { IslandRepository.updateSettings { it.copy(themeStyle = style) } },
                        label = { Text(style.label) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(4.dp))
                SliderRow(
                    label = "Glow Border Thickness (${String.format("%.1f", settings.glowBorderWidthDp)} dp)",
                    value = settings.glowBorderWidthDp,
                    range = 1.0f..4.5f
                ) { v -> IslandRepository.updateSettings { it.copy(glowBorderWidthDp = v) } }

                ToggleRow("Music Alternating Neon Glow", settings.showMusicGlow) { v ->
                    IslandRepository.updateSettings { it.copy(showMusicGlow = v) }
                }
                ToggleRow("Call Alternating Yellow Glow", settings.showCallGlow) { v ->
                    IslandRepository.updateSettings { it.copy(showCallGlow = v) }
                }
                ToggleRow("Charging Alternating Green Glow", settings.showBatteryGlow) { v ->
                    IslandRepository.updateSettings { it.copy(showBatteryGlow = v) }
                }
            }
        }

        // Gesture Automations
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Gesture Automations", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(
                    text = "Single Tap expands/collapses. Customize Double Tap & Long Press:",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )

                Text("Double Tap Action", color = Color(0xFF0A84FF), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GestureAction.entries.forEach { action ->
                        FilterChip(
                            selected = settings.doubleTapAction == action,
                            onClick = { IslandRepository.updateSettings { it.copy(doubleTapAction = action) } },
                            label = { Text(action.label, fontSize = 12.sp) }
                        )
                    }
                }

                Text("Long Press Action", color = Color(0xFF0A84FF), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GestureAction.entries.forEach { action ->
                        FilterChip(
                            selected = settings.longPressAction == action,
                            onClick = { IslandRepository.updateSettings { it.copy(longPressAction = action) } },
                            label = { Text(action.label, fontSize = 12.sp) }
                        )
                    }
                }
            }
        }

        // Behavior & Categories
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Behavior & Features", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)

                ToggleRow("Auto-Check Wi-Fi Updates on Open", settings.autoCheckUpdates) { v ->
                    IslandRepository.updateSettings { it.copy(autoCheckUpdates = v) }
                }

                ToggleRow("Always Show Idle Pill at Notch", settings.alwaysShowIdlePill) { v ->
                    IslandRepository.updateSettings { it.copy(alwaysShowIdlePill = v) }
                }
                ToggleRow("OLED Screen-Off Pill (Charging / Call)", settings.showOnScreenOff) { v ->
                    IslandRepository.updateSettings { it.copy(showOnScreenOff = v) }
                }
                ToggleRow("Live Music Waveform", settings.showVisualizer) { v ->
                    IslandRepository.updateSettings { it.copy(showVisualizer = v) }
                }
                ToggleRow("Haptic Feedback", settings.hapticFeedback) { v ->
                    IslandRepository.updateSettings { it.copy(hapticFeedback = v) }
                }
                ToggleRow("Music & Media Pill", settings.showMusicPill) { v ->
                    IslandRepository.updateSettings { it.copy(showMusicPill = v) }
                }
                ToggleRow("Phone Calls Pill", settings.showCallPill) { v ->
                    IslandRepository.updateSettings { it.copy(showCallPill = v) }
                }
                ToggleRow("Notifications Pill", settings.showNotificationPill) { v ->
                    IslandRepository.updateSettings { it.copy(showNotificationPill = v) }
                }
                ToggleRow("Charging & Battery Pill", settings.showChargingPill) { v ->
                    IslandRepository.updateSettings { it.copy(showChargingPill = v) }
                }
                ToggleRow("Bluetooth Audio Pill", settings.showBluetoothPill) { v ->
                    IslandRepository.updateSettings { it.copy(showBluetoothPill = v) }
                }

                Spacer(Modifier.height(6.dp))
                SliderRow(
                    label = "Auto-Collapse Delay (${settings.autoCollapseSeconds}s)",
                    value = settings.autoCollapseSeconds.toFloat(),
                    range = 3f..15f
                ) { v -> IslandRepository.updateSettings { it.copy(autoCollapseSeconds = v.roundToInt()) } }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
