package com.example.dynamicisland.ui.automation

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.dynamicisland.automation.AutomationAction
import com.example.dynamicisland.automation.AutomationStep
import com.example.dynamicisland.automation.AutomationStore
import com.example.dynamicisland.automation.PhoneAutomation
import java.util.UUID

@Composable
fun AutomationScreen() {
    val context = LocalContext.current
    val automations by AutomationStore.automations.collectAsState()
    var isCreating by remember { mutableStateOf(false) }
    var editingAutomation by remember { mutableStateOf<PhoneAutomation?>(null) }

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
                editingAutomation = null
                isCreating = true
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
                            editingAutomation = auto
                            isCreating = false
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

    if (isCreating || editingAutomation != null) {
        AutomationEditorDialog(
            initial = editingAutomation,
            onDismiss = {
                isCreating = false
                editingAutomation = null
            },
            onSave = { auto ->
                if (editingAutomation != null) {
                    AutomationStore.updateAutomation(auto)
                } else {
                    AutomationStore.addAutomation(auto)
                }
                isCreating = false
                editingAutomation = null
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationEditorDialog(
    initial: PhoneAutomation?,
    onDismiss: () -> Unit,
    onSave: (PhoneAutomation) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var selectedAction by remember { mutableStateOf(AutomationAction.OPEN_APP) }
    var searchText by remember { mutableStateOf("") }
    var typeText by remember { mutableStateOf("") }
    val steps = remember {
        mutableStateListOf<AutomationStep>().apply {
            if (initial != null) addAll(initial.steps)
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
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.88f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initial != null) "Edit Automation" else "New Automation",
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
                    label = { Text("Automation Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AutomationAction.entries.forEach { act ->
                        FilterChip(
                            selected = selectedAction == act,
                            onClick = { selectedAction = act },
                            label = { Text(act.label, fontSize = 11.sp) }
                        )
                    }
                }

                if (selectedAction == AutomationAction.OPEN_APP ||
                    selectedAction == AutomationAction.CLICK_TEXT ||
                    selectedAction == AutomationAction.TYPE_TEXT ||
                    selectedAction == AutomationAction.SCROLL_TO_TEXT
                ) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        label = {
                            Text(
                                if (selectedAction == AutomationAction.OPEN_APP) "Package Name (e.g. com.whatsapp)"
                                else "Target UI Text"
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (selectedAction == AutomationAction.TYPE_TEXT) {
                    OutlinedTextField(
                        value = typeText,
                        onValueChange = { typeText = it },
                        label = { Text("Text to Type") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                OutlinedButton(
                    onClick = {
                        steps.add(
                            AutomationStep(
                                action = selectedAction,
                                searchText = searchText.trim(),
                                typeText = typeText
                            )
                        )
                        searchText = ""
                        typeText = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Add Step (${steps.size})")
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(steps.indices.toList()) { idx ->
                        val s = steps[idx]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${idx + 1}. ${s.action.label} ${s.searchText}".trim(),
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { steps.removeAt(idx) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove step", tint = Color(0xFFFF3B30), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Button(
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
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34C759)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (initial != null) "Update Automation" else "Save Automation")
                }
            }
        }
    }
}
