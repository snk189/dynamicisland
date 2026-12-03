package com.example.dynamicisland.ui.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dynamicisland.service.VolumeRemoteService

@Composable
fun NetworkControlScreen() {
    val context = LocalContext.current
    val isServiceRunning by VolumeRemoteService.isRunning.collectAsState()
    var ipText by remember { mutableStateOf(VolumeRemoteService.getSavedIp(context)) }
    var portText by remember { mutableStateOf(VolumeRemoteService.getSavedPort(context).toString()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Network & Remote",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )

        // Volume Remote Control (vol_control_app)
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Laptop, contentDescription = null, tint = Color(0xFF0A84FF))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "PC Remote Control (vol_control)",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                }
                Text(
                    text = "Volume Up sends ?action=start • Volume Down sends ?action=stop (even when screen is locked).",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ipText,
                        onValueChange = { ipText = it },
                        label = { Text("Laptop IP") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { c -> c.isDigit() } },
                        label = { Text("Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        val port = portText.toIntOrNull() ?: 15234
                        VolumeRemoteService.saveTarget(context, ipText, port)
                        if (isServiceRunning) {
                            VolumeRemoteService.stop(context)
                        } else {
                            VolumeRemoteService.start(context)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isServiceRunning) Color(0xFFFF3B30) else Color(0xFF34C759)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isServiceRunning) "STOP BACKGROUND SERVICE" else "START BACKGROUND SERVICE",
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            val port = portText.toIntOrNull() ?: 15234
                            VolumeRemoteService.saveTarget(context, ipText, port)
                            VolumeRemoteService.sendCommand(context, "start")
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Send Start")
                    }
                    OutlinedButton(
                        onClick = {
                            val port = portText.toIntOrNull() ?: 15234
                            VolumeRemoteService.saveTarget(context, ipText, port)
                            VolumeRemoteService.sendCommand(context, "stop")
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Send Stop")
                    }
                }
            }
        }

        // 4G / 5G Network Switcher
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CellTower, contentDescription = null, tint = Color(0xFFFF9F0A))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "4G / 5G Network Setup",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                }
                Text(
                    text = "Quickly open Radio Info (force NR/LTE) or Mobile Network settings. Also available as a Custom Gesture!",
                    color = Color.White.copy(alpha = 0.65f),
                    fontSize = 12.sp
                )

                Button(
                    onClick = { VolumeRemoteService.openRadioInfo(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.SettingsEthernet, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Direct 4G / 5G Radio Info")
                }

                OutlinedButton(
                    onClick = { VolumeRemoteService.openMobileNetworkSettings(context) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Mobile Network Settings")
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
