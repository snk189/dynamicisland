package com.example.dynamicisland.ui.gestures

import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.util.CustomGesture
import com.example.dynamicisland.util.CustomGestureActionType
import com.example.dynamicisland.util.GesturePoint
import com.example.dynamicisland.util.GestureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GestureManagerScreen() {
    val gestures by GestureStore.gestures.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "Custom Gestures",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = "Double-tap the Dynamic Island to open the Gesture Pad, then draw any letter or custom shape.",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 13.sp
        )

        Spacer(Modifier.height(12.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF)),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Gesture")
            }
            OutlinedButton(
                onClick = { IslandRepository.setGesturePadOpen(true) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Test Pad")
            }
            IconButton(onClick = { GestureStore.resetDefaults() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Reset Defaults", tint = Color.White.copy(alpha = 0.7f))
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(gestures, key = { it.id }) { gesture ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF161618))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GestureThumbnail(points = gesture.points)
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = gesture.name,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            val desc = if (gesture.actionType == CustomGestureActionType.OPEN_APP) {
                                "Opens ${gesture.targetAppName.ifBlank { gesture.targetPackage }}"
                            } else {
                                gesture.actionType.label
                            }
                            Text(
                                text = desc,
                                color = Color(0xFF0A84FF),
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = { GestureStore.removeGesture(gesture.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Color(0xFFFF3B30))
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomGestureDialog(
            onDismiss = { showAddDialog = false },
            onSave = { newGesture ->
                GestureStore.addGesture(newGesture)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun GestureThumbnail(points: List<GesturePoint>) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (points.size >= 2) {
                val path = Path()
                points.forEachIndexed { idx, p ->
                    val x = (p.x + 0.5f) * size.width
                    val y = (p.y + 0.5f) * size.height
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = Color(0xFF64D2FF),
                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddCustomGestureDialog(
    onDismiss: () -> Unit,
    onSave: (CustomGesture) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var actionType by remember { mutableStateOf(CustomGestureActionType.TOGGLE_TORCH) }
    var selectedApp by remember { mutableStateOf<Pair<String, String>?>(null) }
    var appSearch by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { it.packageName to pm.getApplicationLabel(it).toString() }
                .sortedBy { it.second.lowercase() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Custom Gesture") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Gesture Name (e.g. T for Torch)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Draw Gesture Below:", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black)
                        .border(1.dp, Color(0xFF0A84FF).copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { currentStroke = listOf(it) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke = currentStroke + change.position
                                },
                                onDragEnd = {
                                    if (currentStroke.isNotEmpty()) strokes.add(currentStroke)
                                    currentStroke = emptyList()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        (strokes + listOf(currentStroke)).forEach { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts.first().x, pts.first().y)
                                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                                }
                                drawPath(
                                    path,
                                    color = Color(0xFF64D2FF),
                                    style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = { strokes.clear() },
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Text("Clear", fontSize = 11.sp)
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CustomGestureActionType.entries.forEach { t ->
                        FilterChip(
                            selected = actionType == t,
                            onClick = { actionType = t },
                            label = { Text(t.label, fontSize = 11.sp) }
                        )
                    }
                }

                if (actionType == CustomGestureActionType.OPEN_APP) {
                    OutlinedTextField(
                        value = appSearch,
                        onValueChange = { appSearch = it },
                        placeholder = { Text("Search app to open...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val filtered = installedApps.filter {
                        appSearch.isBlank() || it.second.contains(appSearch, ignoreCase = true)
                    }
                    LazyColumn(modifier = Modifier.height(110.dp)) {
                        items(filtered) { (pkg, label) ->
                            val isSel = selectedApp?.first == pkg
                            Text(
                                text = label,
                                color = if (isSel) Color(0xFF34C759) else Color.White,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedApp = pkg to label }
                                    .padding(vertical = 6.dp, horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = strokes.flatten().size >= 4 &&
                    (actionType != CustomGestureActionType.OPEN_APP || selectedApp != null),
                onClick = {
                    val pts = strokes.flatten().map { GesturePoint(it.x, it.y) }
                    onSave(
                        CustomGesture(
                            name = name.ifBlank { actionType.label },
                            actionType = actionType,
                            targetPackage = selectedApp?.first.orEmpty(),
                            targetAppName = selectedApp?.second.orEmpty(),
                            points = pts
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
