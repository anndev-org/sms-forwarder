package dev.anndev.smsforwarder.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Recent events shown in the app (last [MAX] entries). Codes are masked here: the phone
 * already has the SMS, there is no need for a second copy of the code.
 */
class ActivityLog(dir: File) {

    enum class Kind { SMS, CALL }
    enum class Status { QUEUED, SENT, RETRYING, FAILED, DELETED, BLOCKED, SKIPPED }

    data class Entry(
        val id: String,
        val time: Long,
        val kind: Kind,
        val sender: String,
        val displayName: String,
        val details: String,
        val preview: String,
        val sim: String?,
        val status: Status,
        val statusNote: String? = null,
        val warnings: List<String> = emptyList(),
        val isCode: Boolean = false,
        val discordMessageId: String? = null,
        val blocked: Boolean = false,
        /** Sender is on the user's spam list (at the time of the event). */
        val spam: Boolean = false,
    )

    private val file = JsonFile(dir, "activity.json")
    private val lock = Any()
    private val entries = ArrayDeque<Entry>()
    private val _all = MutableStateFlow<List<Entry>>(emptyList())
    val all: StateFlow<List<Entry>> = _all

    init {
        file.read()?.let { text ->
            runCatching {
                val arr = JSONArray(text)
                for (i in 0 until arr.length()) entries.addLast(arr.getJSONObject(i).toEntry())
            }
        }
        publish()
    }

    fun add(entry: Entry): String = synchronized(lock) {
        entries.addFirst(entry)
        while (entries.size > MAX) entries.removeLast()
        save()
        entry.id
    }

    fun update(id: String, change: (Entry) -> Entry) = synchronized(lock) {
        val i = entries.indexOfFirst { it.id == id }
        if (i >= 0) {
            entries[i] = change(entries[i])
            save()
        }
    }

    fun findByDiscordId(messageId: String): Entry? = synchronized(lock) {
        entries.firstOrNull { it.discordMessageId == messageId }
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        save()
    }

    private fun save() {
        file.write(JSONArray().apply { entries.forEach { put(it.toJson()) } }.toString())
        publish()
    }

    private fun publish() {
        _all.value = entries.toList()
    }

    companion object {
        const val MAX = 200
        fun newId(): String = UUID.randomUUID().toString()

        private fun Entry.toJson() = JSONObject()
            .put("id", id).put("time", time).put("kind", kind.name).put("sender", sender)
            .put("displayName", displayName).put("details", details).put("preview", preview)
            .put("sim", sim).put("status", status.name).put("statusNote", statusNote)
            .put("warnings", JSONArray(warnings)).put("isCode", isCode)
            .put("discordMessageId", discordMessageId).put("blocked", blocked).put("spam", spam)

        private fun JSONObject.toEntry() = Entry(
            id = getString("id"),
            time = getLong("time"),
            kind = Kind.valueOf(getString("kind")),
            sender = optString("sender"),
            displayName = optString("displayName"),
            details = optString("details"),
            preview = optString("preview"),
            sim = optStringOrNull("sim"),
            status = runCatching { Status.valueOf(getString("status")) }.getOrDefault(Status.FAILED),
            statusNote = optStringOrNull("statusNote"),
            warnings = optJSONArray("warnings")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(),
            isCode = optBoolean("isCode"),
            discordMessageId = optStringOrNull("discordMessageId"),
            blocked = optBoolean("blocked"),
            spam = optBoolean("spam"),
        )

        private fun JSONObject.optStringOrNull(key: String): String? =
            if (isNull(key)) null else optString(key).ifBlank { null }
    }
}
