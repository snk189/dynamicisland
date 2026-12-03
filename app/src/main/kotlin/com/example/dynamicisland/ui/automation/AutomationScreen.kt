package com.example.dynamicisland.ui.automation

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dynamicisland.automation.AutomationAction
import com.example.dynamicisland.automation.AutomationStep
import com.example.dynamicisland.automation.AutomationStore
import com.example.dynamicisland.automation.PhoneAutomation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

private data class AppEntry(val name: String, val packageName: String)

@Composable
fun AutomationScreen() {
    val context = LocalContext.current
    val automations by AutomationStore.automations.collectAsState()
    var isEditing by remember { mutableStateOf(false) }
    var editingTarget by remember { mutableStateOf<PhoneAutomation?>(null) }

    if (isEditing) {
        FullScreenAutomationEditor(
            initial = editingTarget,
            onBack = {
                isEditing = false
                editingTarget = null
            },
            onSave = { saved ->
                if (editingTarget != null) {
                    AutomationStore.updateAutomation(saved)
                } else {
                    AutomationStore.addAutomation(saved)
                }
                isEditing = false
                editingTarget = null
            }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "Phone Automations",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Text(
            text = "Run multi-step UI automations (like 4G ↔ 5G toggle) or bind them to any Gesture.",
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 13.sp
        )

        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                editingTarget = null
                isEditing = true
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Create Automation")
        }

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(automations, key = { it.id }) { auto ->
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
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = Color(0xFFFF9F0A),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = auto.name,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = auto.description.ifBlank { "${auto.steps.size} step(s)" },
                                color = Color.White.copy(alpha = 0.6f),
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = { AutomationStore.runAutomation(context, auto) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Run", tint = Color(0xFF34C759))
                        }
                        IconButton(onClick = {
                            editingTarget = auto
                            isEditing = true
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = Color.White.copy(alpha = 0.8f))
                        }
                        IconButton(onClick = { AutomationStore.removeAutomation(auto.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Color(0xFFFF3B30))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreenAutomationEditor(
    initial: PhoneAutomation?,
    onBack: () -> Unit,
    onSave: (PhoneAutomation) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial?.name ?: "New Automation") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var appsList by remember { mutableStateOf<List<AppEntry>>(emptyList()) }

    val steps = remember {
        mutableStateListOf<AutomationStep>().apply {
            if (initial != null && initial.steps.isNotEmpty()) {
                addAll(initial.steps)
            } else {
                add(AutomationStep(AutomationAction.OPEN_APP))
            }
        }
    }

    LaunchedEffect(Unit) {
        appsList = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            pm.queryIntentActivities(intent, 0)
                .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
                .distinctBy { it.packageName }
                .sortedBy { it.name.lowercase() }
        }
    }

    if (showRenameDialog) {
        var tempName by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Automation") },
            text = {
                OutlinedTextField(
                    value = tempName,
                    onValueChange = { tempName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (tempName.isNotBlank()) name = tempName.trim()
                    showRenameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF111113),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                title = { Text(name, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showRenameDialog = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename")
                    }
                    IconButton(
                        enabled = steps.isNotEmpty(),
                        onClick = {
                            onSave(
                                PhoneAutomation(
                                    id = initial?.id ?: UUID.randomUUID().toString(),
                                    name = name.ifBlank { "Custom Automation" },
                                    description = "${steps.size} step(s)",
                                    steps = steps.toList()
                                )
                            )
                        }
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = "Save", tint = Color(0xFF34C759))
                    }
                }
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = Color(0xFF111113)) {
                Button(
                    onClick = { steps.add(AutomationStep(AutomationAction.CLICK_TEXT)) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0A84FF)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Step")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }
            itemsIndexed(steps) { idx, step ->
                AutomationStepCard(
                    stepNumber = idx + 1,
                    step = step,
                    appsList = appsList,
                    canMoveUp = idx > 0,
                    canMoveDown = idx < steps.size - 1,
                    onUpdate = { updated -> steps[idx] = updated },
                    onDelete = { steps.removeAt(idx) },
                    onMoveUp = {
                        val s = steps.removeAt(idx)
                        steps.add(idx - 1, s)
                    },
                    onMoveDown = {
                        val s = steps.removeAt(idx)
                        steps.add(idx + 1, s)
                    }
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutomationStepCard(
    stepNumber: Int,
    step: AutomationStep,
    appsList: List<AppEntry>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onUpdate: (AutomationStep) -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    var actionExpanded by remember { mutableStateOf(false) }
    var appExpanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF161618)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Step $stepNumber",
                    color = Color(0xFF0A84FF),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move Up", tint = if (canMoveUp) Color.White else Color.Gray)
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move Down", tint = if (canMoveDown) Color.White else Color.Gray)
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete Step", tint = Color(0xFFFF3B30))
                }
            }

            // Action Selector Dropdown
            ExposedDropdownMenuBox(
                expanded = actionExpanded,
                onExpandedChange = { actionExpanded = !actionExpanded }
            ) {
                OutlinedTextField(
                    value = step.action.label,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Action") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = actionExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(
                    expanded = actionExpanded,
                    onDismissRequest = { actionExpanded = false }
                ) {
                    AutomationAction.entries.forEach { act ->
                        DropdownMenuItem(
                            text = { Text(act.label) },
                            onClick = {
                                onUpdate(step.copy(action = act))
                                actionExpanded = false
                            }
                        )
                    }
                }
            }

            // Context-specific inputs
            if (step.action == AutomationAction.OPEN_APP) {
                val selectedAppName = appsList.firstOrNull { it.packageName == step.searchText }?.name
                    ?: step.searchText.ifBlank { "Select App" }
                ExposedDropdownMenuBox(
                    expanded = appExpanded,
                    onExpandedChange = { appExpanded = !appExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedAppName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Target App") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = appExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = appExpanded,
                        onDismissRequest = { appExpanded = false }
                    ) {
                        appsList.forEach { app ->
                            DropdownMenuItem(
                                text = { Text(app.name) },
                                onClick = {
                                    onUpdate(step.copy(searchText = app.packageName))
                                    appExpanded = false
                                }
                            )
                        }
                    }
                }
            } else if (step.action == AutomationAction.CLICK_TEXT ||
                step.action == AutomationAction.TYPE_TEXT ||
                step.action == AutomationAction.SCROLL_TO_TEXT ||
                step.action == AutomationAction.HTTP_GET
            ) {
                OutlinedTextField(
                    value = step.searchText,
                    onValueChange = { onUpdate(step.copy(searchText = it)) },
                    label = {
                        Text(
                            if (step.action == AutomationAction.HTTP_GET) "Webhook URL (e.g. http://192.168.0.105:15234/cmd?action=start)"
                            else "Target UI Text"
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (step.action == AutomationAction.TYPE_TEXT) {
                OutlinedTextField(
                    value = step.typeText,
                    onValueChange = { onUpdate(step.copy(typeText = it)) },
                    label = { Text("Text to Type") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = step.delayMs.toString(),
                onValueChange = { raw ->
                    val parsed = raw.filter { it.isDigit() }.toLongOrNull() ?: 0L
                    onUpdate(step.copy(delayMs = parsed))
                },
                label = { Text("Delay After (ms)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
