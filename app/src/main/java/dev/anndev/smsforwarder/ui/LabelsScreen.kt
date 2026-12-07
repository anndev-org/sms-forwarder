package dev.anndev.smsforwarder.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.callerid.PhoneNumbers
import dev.anndev.smsforwarder.data.LabelStore
import dev.anndev.smsforwarder.telephony.SimInfo

@Composable
fun LabelsScreen(modifier: Modifier = Modifier) {
    val labels by Graph.labels.all.collectAsState()
    var editing by remember { mutableStateOf<LabelStore.Label?>(null) }
    var adding by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        if (labels.isEmpty()) {
            Text(
                "Give senders your own names, or mark them as spam. Labels show up in Discord, and " +
                    "spam numbers can be blocked from calling.\n\nTip: tap an entry in Activity to label it.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(labels, key = { it.key }) { l ->
                    Card(Modifier.fillMaxWidth().clickable { editing = l }) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            val sender = PhoneNumbers.displayForKey(l.key, l.display)
                            Column(Modifier.weight(1f)) {
                                Text(l.label.ifBlank { sender }, style = MaterialTheme.typography.titleMedium)
                                Text(sender, style = MaterialTheme.typography.bodySmall)
                            }
                            if (l.spam) {
                                AssistChip(
                                    onClick = { editing = l },
                                    label = { Text("Spam") },
                                    colors = AssistChipDefaults.assistChipColors(
                                        labelColor = MaterialTheme.colorScheme.error,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { adding = true },
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Add") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (adding) LabelDialog(onDismiss = { adding = false })
    editing?.let { l -> LabelDialog(existing = l, onDismiss = { editing = null }) }
}

/**
 * Add / edit / delete a label. Opened from the Labels tab (new or [existing]) or from an
 * Activity entry ([initialSender], which may already have a label).
 */
@Composable
fun LabelDialog(
    existing: LabelStore.Label? = null,
    initialSender: String? = null,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val region = remember { SimInfo.region(ctx) }
    val current = existing ?: initialSender?.let { Graph.labels.get(PhoneNumbers.keyFor(it, region)) }

    var sender by remember {
        mutableStateOf(
            current?.let { PhoneNumbers.displayForKey(it.key, it.display) }
                ?: initialSender?.let { PhoneNumbers.displayForKey(PhoneNumbers.keyFor(it, region), it) }
                ?: "",
        )
    }
    var name by remember { mutableStateOf(current?.label.orEmpty()) }
    var spam by remember { mutableStateOf(current?.spam ?: false) }
    val senderLocked = current != null || initialSender != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (current == null) "Label a sender" else "Edit label") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = sender,
                    onValueChange = { sender = it },
                    label = { Text("Number or sender name") },
                    singleLine = true,
                    enabled = !senderLocked,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Your name for it") },
                    placeholder = { Text("e.g. Bank, Delivery, Scam") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Spam", style = MaterialTheme.typography.bodyLarge)
                        Text("Flagged in Discord; calls can be blocked", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = spam, onCheckedChange = { spam = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = sender.isNotBlank() && (name.isNotBlank() || spam),
                onClick = {
                    Graph.labels.put(
                        LabelStore.Label(
                            key = current?.key ?: PhoneNumbers.keyFor(sender, region),
                            display = sender.trim(),
                            label = name.trim(),
                            spam = spam,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = { Graph.labels.remove(current.key); onDismiss() }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
