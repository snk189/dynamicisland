package com.example.dynamicisland.ui.gestures

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.dynamicisland.automation.AutomationStore
import com.example.dynamicisland.data.IslandRepository
import com.example.dynamicisland.util.CustomGesture
import com.example.dynamicisland.util.CustomGestureActionType
import com.example.dynamicisland.util.GesturePoint
import com.example.dynamicisland.util.GestureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

private data class AppPickerItem(
    val packageName: String,
    val label: String,
    val icon: Bitmap?
)

private enum class PickerMode {
    NONE,
    APP,
    AUTOMATION
}

@Composable
fun GestureManagerScreen() {
    val gestures by GestureStore.gestures.collectAsState()
    var editingGesture by remember { mutableStateOf<CustomGesture?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }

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
                onClick = {
                    editingGesture = null
                    isCreatingNew = true
                },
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
                            val desc = when (gesture.actionType) {
                                CustomGestureActionType.OPEN_APP -> "Opens ${gesture.targetAppName.ifBlank { gesture.targetPackage }}"
                                CustomGestureActionType.RUN_AUTOMATION -> "Runs ${gesture.targetAutomationName.ifBlank { "Automation" }}"
                                else -> gesture.actionType.label
                            }
                            Text(
                                text = desc,
                                color = Color(0xFF0A84FF),
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = {
                            editingGesture = gesture
                            isCreatingNew = false
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = Color.White.copy(alpha = 0.8f))
                        }
                        IconButton(onClick = { GestureStore.removeGesture(gesture.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Color(0xFFFF3B30))
                        }
                    }
                }
            }
        }
    }

    if (isCreatingNew || editingGesture != null) {
        GestureEditorDialog(
            initial = editingGesture,
            onDismiss = {
                isCreatingNew = false
                editingGesture = null
            },
            onSave = { saved ->
                if (editingGesture != null) {
                    GestureStore.updateGesture(saved)
                } else {
                    GestureStore.addGesture(saved)
                }
                isCreatingNew = false
                editingGesture = null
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
private fun GestureEditorDialog(
    initial: CustomGesture?,
    onDismiss: () -> Unit,
    onSave: (CustomGesture) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var actionType by remember { mutableStateOf(initial?.actionType ?: CustomGestureActionType.TOGGLE_TORCH) }
    var selectedPkg by remember { mutableStateOf(initial?.targetPackage ?: "") }
    var selectedAppName by remember { mutableStateOf(initial?.targetAppName ?: "") }
    var selectedAutoId by remember { mutableStateOf(initial?.targetAutomationId ?: "") }
    var selectedAutoName by remember { mutableStateOf(initial?.targetAutomationName ?: "") }
    var pickerMode by remember { mutableStateOf(PickerMode.NONE) }

    var appSearch by remember { mutableStateOf("") }
    var installedApps by remember { mutableStateOf<List<AppPickerItem>>(emptyList()) }
    val automations by AutomationStore.automations.collectAsState()

    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var keepExistingPoints by remember { mutableStateOf(initial != null) }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { info ->
                    val label = pm.getApplicationLabel(info).toString()
                    val icon = try {
                        drawableToBitmap(pm.getApplicationIcon(info), 84)
                    } catch (_: Exception) {
                        null
                    }
                    AppPickerItem(info.packageName, label, icon)
                }
                .sortedBy { it.label.lowercase() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color(0xFF141416),
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.9f)
        ) {
            if (pickerMode == PickerMode.APP) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { pickerMode = PickerMode.NONE }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Text("Choose App", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = appSearch,
                        onValueChange = { appSearch = it },
                        placeholder = { Text("Search app...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val filtered = installedApps.filter {
                        appSearch.isBlank() ||
                            it.label.contains(appSearch, ignoreCase = true) ||
                            it.packageName.contains(appSearch, ignoreCase = true)
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            val isSel = selectedPkg == app.packageName
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSel) Color(0xFF0A84FF).copy(alpha = 0.24f) else Color(0xFF1E1E22))
                                    .clickable {
                                        selectedPkg = app.packageName
                                        selectedAppName = app.label
                                        pickerMode = PickerMode.NONE
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                if (app.icon != null) {
                                    Image(
                                        bitmap = app.icon.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        color = Color.White.copy(alpha = 0.5f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isSel) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = Color(0xFF34C759))
                                }
                            }
                        }
                    }
                }
            } else if (pickerMode == PickerMode.AUTOMATION) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { pickerMode = PickerMode.NONE }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }
                        Text("Choose Automation", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(automations, key = { it.id }) { auto ->
                            val isSel = selectedAutoId == auto.id
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSel) Color(0xFF0A84FF).copy(alpha = 0.24f) else Color(0xFF1E1E22))
                                    .clickable {
                                        selectedAutoId = auto.id
                                        selectedAutoName = auto.name
                                        pickerMode = PickerMode.NONE
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(auto.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Text(auto.description.ifBlank { "${auto.steps.size} step(s)" }, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
                                }
                                if (isSel) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = Color(0xFF34C759))
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (initial != null) "Edit Gesture" else "Create Custom Gesture",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Gesture Name (e.g. I for Instagram)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (keepExistingPoints) "Current shape (draw to replace):" else "Draw gesture below:",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                        TextButton(onClick = {
                            strokes.clear()
                            keepExistingPoints = false
                        }) {
                            Text("Clear", fontSize = 12.sp)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black)
                            .border(1.dp, Color(0xFF0A84FF).copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = {
                                        keepExistingPoints = false
                                        currentStroke = listOf(it)
                                    },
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
                            if (keepExistingPoints && initial != null && initial.points.size >= 2) {
                                val pad = 28f
                                val w = size.width - pad * 2
                                val h = size.height - pad * 2
                                val path = Path()
                                initial.points.forEachIndexed { idx, p ->
                                    val x = pad + (p.x + 0.5f) * w
                                    val y = pad + (p.y + 0.5f) * h
                                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                }
                                drawPath(
                                    path,
                                    color = Color(0xFF64D2FF).copy(alpha = 0.75f),
                                    style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                )
                            } else {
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
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CustomGestureActionType.entries.forEach { t ->
                            FilterChip(
                                selected = actionType == t,
                                onClick = {
                                    actionType = t
                                    if (t == CustomGestureActionType.OPEN_APP) pickerMode = PickerMode.APP
                                    if (t == CustomGestureActionType.RUN_AUTOMATION) pickerMode = PickerMode.AUTOMATION
                                },
                                label = { Text(t.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    if (actionType == CustomGestureActionType.OPEN_APP) {
                        OutlinedButton(
                            onClick = { pickerMode = PickerMode.APP },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (selectedAppName.isNotBlank()) "App: $selectedAppName (Tap to change)" else "Choose App...")
                        }
                    } else if (actionType == CustomGestureActionType.RUN_AUTOMATION) {
                        OutlinedButton(
                            onClick = { pickerMode = PickerMode.AUTOMATION },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (selectedAutoName.isNotBlank()) "Automation: $selectedAutoName (Tap to change)" else "Choose Automation...")
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    val hasValidShape = (keepExistingPoints && initial != null) || strokes.flatten().size >= 4
                    val hasValidTarget = when (actionType) {
                        CustomGestureActionType.OPEN_APP -> selectedPkg.isNotBlank()
                        CustomGestureActionType.RUN_AUTOMATION -> selectedAutoId.isNotBlank()
                        else -> true
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            enabled = hasValidShape && hasValidTarget,
                            onClick = {
                                val pts = if (keepExistingPoints && initial != null) {
                                    initial.points
                                } else {
                                    strokes.flatten().map { GesturePoint(it.x, it.y) }
                                }
                                onSave(
                                    CustomGesture(
                                        id = initial?.id ?: UUID.randomUUID().toString(),
                                        name = name.ifBlank {
                                            when (actionType) {
                                                CustomGestureActionType.OPEN_APP -> selectedAppName
                                                CustomGestureActionType.RUN_AUTOMATION -> selectedAutoName
                                                else -> actionType.label
                                            }
                                        },
                                        actionType = actionType,
                                        targetPackage = if (actionType == CustomGestureActionType.OPEN_APP) selectedPkg else "",
                                        targetAppName = if (actionType == CustomGestureActionType.OPEN_APP) selectedAppName else "",
                                        targetAutomationId = if (actionType == CustomGestureActionType.RUN_AUTOMATION) selectedAutoId else "",
                                        targetAutomationName = if (actionType == CustomGestureActionType.RUN_AUTOMATION) selectedAutoName else "",
                                        points = pts
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34C759)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (initial != null) "Update" else "Save")
                        }
                    }
                }
            }
        }
    }
}

private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return Bitmap.createScaledBitmap(drawable.bitmap, sizePx, sizePx, true)
    }
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, sizePx, sizePx)
    drawable.draw(canvas)
    return bitmap
}
