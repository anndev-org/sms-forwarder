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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.data.ActivityLog
import dev.anndev.smsforwarder.data.ActivityLog.Status
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("d MMM, HH:mm")

@Composable
fun ActivityScreen(modifier: Modifier = Modifier) {
    val entries by Graph.log.all.collectAsState()
    var labelFor by remember { mutableStateOf<String?>(null) }

    if (entries.isEmpty()) {
        Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Nothing yet. Incoming SMS and calls show up here with their caller ID and whether " +
                    "they reached Discord.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Tap an entry to name the sender or mark it as spam.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { Graph.log.clear() }) { Text("Clear") }
            }
        }
        items(entries, key = { it.id }) { e -> EntryCard(e, onClick = { labelFor = e.sender }) }
    }

    labelFor?.let { sender -> LabelDialog(initialSender = sender, onDismiss = { labelFor = null }) }
}

@Composable
private fun EntryCard(e: ActivityLog.Entry, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        // The warning check covers entries logged before the spam flag existed.
                        e.blocked || e.spam || "On your spam list" in e.warnings -> "🚫"
                        e.kind == ActivityLog.Kind.CALL -> "📞"
                        e.isCode -> "🔐"
                        else -> "📩"
                    } + "  " + e.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                AssistChip(onClick = onClick, label = { Text(e.status.label()) })
            }
            Text(
                listOfNotNull(
                    Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault()).format(timeFormat),
                    e.sim,
                    e.details.ifBlank { null },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
            if (e.preview.isNotBlank()) {
                Text(e.preview, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            e.warnings.forEach {
                Text("⚠ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            e.statusNote?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun Status.label() = when (this) {
    Status.QUEUED -> "Sending…"
    Status.SENT -> "Sent"
    Status.RETRYING -> "Retrying"
    Status.FAILED -> "Failed"
    Status.DELETED -> "Sent · deleted"
    Status.BLOCKED -> "Blocked"
    Status.SKIPPED -> "Not sent"
}
