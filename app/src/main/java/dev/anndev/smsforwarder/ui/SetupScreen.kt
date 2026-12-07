package dev.anndev.smsforwarder.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.anndev.smsforwarder.Graph
import dev.anndev.smsforwarder.discord.DiscordWebhook
import dev.anndev.smsforwarder.discord.MessageFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Readiness(
    val sms: Boolean,
    val contacts: Boolean,
    val phoneState: Boolean,
    val callerIdRole: Boolean,
    val battery: Boolean,
) {
    companion object {
        fun read(ctx: Context) = Readiness(
            sms = ctx.granted(Manifest.permission.RECEIVE_SMS),
            contacts = ctx.granted(Manifest.permission.READ_CONTACTS),
            phoneState = ctx.granted(Manifest.permission.READ_PHONE_STATE),
            callerIdRole = ctx.getSystemService(RoleManager::class.java)
                .isRoleHeld(RoleManager.ROLE_CALL_SCREENING),
            battery = ctx.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(ctx.packageName),
        )

        private fun Context.granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
fun SetupScreen(resumeTick: Int, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val settings = Graph.settings
    val scope = rememberCoroutineScope()

    var refresh by remember { mutableIntStateOf(0) }
    val ready = remember(resumeTick, refresh) { Readiness.read(ctx) }

    var url by rememberSaveable { mutableStateOf(settings.webhookUrl) }
    var savedUrl by rememberSaveable { mutableStateOf(settings.webhookUrl) }
    var showUrl by rememberSaveable { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    // Permissions asked once already; Android won't show the dialog again after a denial,
    // so the second tap goes to the app's settings page instead.
    var asked by rememberSaveable { mutableStateOf(setOf<String>()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refresh++ }
    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { refresh++ }

    fun request(vararg permissions: String) {
        if (permissions.any { it in asked }) {
            ctx.startActivity(appSettingsIntent(ctx))
        } else {
            asked = asked + permissions
            permissionLauncher.launch(arrayOf(*permissions))
        }
    }

    val normalized = DiscordWebhook.normalize(url)
    val webhookSaved = DiscordWebhook.normalize(savedUrl) != null

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StatusCard(webhookSaved, ready)

        Section("Discord") {
            Text(
                "In Discord: channel ⚙ → Integrations → Webhooks → New Webhook → Copy Webhook URL. " +
                    "Then paste it here.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; testResult = null },
                label = { Text("Webhook URL") },
                singleLine = true,
                visualTransformation = if (showUrl) VisualTransformation.None else PasswordVisualTransformation(),
                isError = url.isNotBlank() && normalized == null,
                supportingText = {
                    when {
                        url.isNotBlank() && normalized == null -> Text("That isn't a Discord webhook URL")
                        url.isNotBlank() && url.trim() != savedUrl -> Text("Not saved yet")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    val clip = ctx.getSystemService(ClipboardManager::class.java).primaryClip
                    clip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.let { url = it.trim(); testResult = null }
                }) { Text("Paste") }
                TextButton(onClick = { showUrl = !showUrl }) { Text(if (showUrl) "Hide" else "Show") }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = normalized != null && !testing,
                    onClick = {
                        val target = normalized ?: return@Button
                        settings.webhookUrl = target
                        url = target
                        savedUrl = target
                        testing = true
                        scope.launch {
                            val r = withContext(Dispatchers.IO) {
                                DiscordWebhook(Graph.http, target).send(MessageFormatter.test())
                            }
                            testing = false
                            testResult = when (r) {
                                is DiscordWebhook.Result.Ok -> true to "Saved. Test message sent — check your Discord channel."
                                is DiscordWebhook.Result.Retry -> false to "Saved, but the test failed: ${r.reason}. Check the connection and try again."
                                is DiscordWebhook.Result.Fail -> false to "Saved, but Discord refused it: ${r.reason}"
                            }
                        }
                    },
                ) {
                    if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text("Save & test")
                }
            }
            testResult?.let { (ok, msg) ->
                Text(
                    msg,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        Section("Permissions") {
            PermissionRow("Read incoming SMS", "Required — this is what gets forwarded", ready.sms) {
                request(Manifest.permission.RECEIVE_SMS)
            }
            PermissionRow("Contacts", "Show contact names instead of numbers", ready.contacts) {
                request(Manifest.permission.READ_CONTACTS)
            }
            PermissionRow("Phone / SIM info", "Show which SIM a message arrived on", ready.phoneState) {
                request(Manifest.permission.READ_PHONE_STATE)
            }
            PermissionRow(
                "Caller ID & spam app",
                "Report incoming calls and block numbers on your spam list",
                ready.callerIdRole,
            ) {
                val rm = ctx.getSystemService(RoleManager::class.java)
                roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
            }
            PermissionRow(
                "Unrestricted battery",
                "So Android doesn't delay forwarding while the phone sleeps",
                ready.battery,
            ) {
                ctx.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
                )
            }
            Text(
                "On Xiaomi phones also turn on Autostart: App info → Autostart.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { ctx.startActivity(appSettingsIntent(ctx)) }) { Text("Open App info") }
        }

        Section("Forwarding") {
            var forwardSms by remember { mutableStateOf(settings.forwardSms) }
            var reportCalls by remember { mutableStateOf(settings.reportCalls) }
            var blockSpam by remember { mutableStateOf(settings.blockSpamCalls) }
            var deleteAfter by remember { mutableIntStateOf(settings.codeDeleteMinutes) }

            SwitchRow("Forward SMS", "From both SIMs", forwardSms) {
                forwardSms = it; settings.forwardSms = it
            }
            SwitchRow(
                "Report incoming calls",
                if (ready.callerIdRole) "Posts caller ID when a call rings" else "Needs the Caller ID & spam app role",
                reportCalls,
                enabled = ready.callerIdRole,
            ) { reportCalls = it; settings.reportCalls = it }
            SwitchRow(
                "Block calls from your spam list",
                "Rejected silently; still shown in the call log",
                blockSpam,
                enabled = ready.callerIdRole,
            ) { blockSpam = it; settings.blockSpamCalls = it }

            Text("Delete code messages from Discord after", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 5, 15, 60, 0).forEach { minutes ->
                    FilterChip(
                        selected = deleteAfter == minutes,
                        onClick = { deleteAfter = minutes; settings.codeDeleteMinutes = minutes },
                        label = { Text(if (minutes == 0) "Keep" else "$minutes min") },
                    )
                }
            }
        }

        Section("Privacy") {
            Text(
                "Messages are stored in Discord as readable text — protect your Discord account with " +
                    "2FA and keep the channel private. Codes are hidden behind a spoiler and deleted " +
                    "automatically. The webhook URL can post to your channel but can't read it; if it " +
                    "leaks, delete the webhook in Discord and paste a new one here. Caller ID runs on " +
                    "this phone only: no numbers are sent anywhere except the Discord message itself.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun StatusCard(webhookSaved: Boolean, ready: Readiness) {
    val ok = webhookSaved && ready.sms
    val (title, body) = when {
        ok -> "Forwarding is on" to buildString {
            append("New SMS go to your Discord channel.")
            if (!ready.callerIdRole) append(" Calls aren't reported until you allow the Caller ID role.")
        }
        !webhookSaved && !ready.sms -> "Not set up yet" to "Add your Discord webhook and allow reading SMS."
        !webhookSaved -> "Almost there" to "Add your Discord webhook below."
        else -> "Almost there" to "Allow reading SMS below."
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, onGrant: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        if (granted) {
            Icon(Icons.Filled.CheckCircle, contentDescription = "Allowed", tint = MaterialTheme.colorScheme.primary)
        } else {
            FilledTonalButton(onClick = onGrant) { Text("Allow") }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked && enabled, onCheckedChange = onChange, enabled = enabled)
    }
}

private fun appSettingsIntent(ctx: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
