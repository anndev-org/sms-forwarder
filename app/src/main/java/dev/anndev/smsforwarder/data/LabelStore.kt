package dev.anndev.smsforwarder.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

/** The user's own names and spam marks for senders, keyed by [dev.anndev.smsforwarder.callerid.Sender.key]. */
class LabelStore(dir: File) {

    data class Label(
        val key: String,
        /** What the user typed as the sender (shown in the UI). */
        val display: String,
        val label: String,
        val spam: Boolean,
        val updatedAt: Long,
    )

    private val file = JsonFile(dir, "labels.json")
    private val lock = Any()
    private val map = LinkedHashMap<String, Label>()
    private val _all = MutableStateFlow<List<Label>>(emptyList())
    val all: StateFlow<List<Label>> = _all

    init {
        file.read()?.let { text ->
            runCatching {
                val root = JSONObject(text)
                root.keys().forEach { key ->
                    val o = root.getJSONObject(key)
                    map[key] = Label(
                        key = key,
                        display = o.optString("display", key),
                        label = o.optString("label"),
                        spam = o.optBoolean("spam"),
                        updatedAt = o.optLong("updatedAt"),
                    )
                }
            }
        }
        publish()
    }

    fun get(key: String): Label? = synchronized(lock) { map[key] }

    fun put(label: Label) = synchronized(lock) {
        map[label.key] = label
        save()
    }

    fun remove(key: String) = synchronized(lock) {
        map.remove(key)
        save()
    }

    private fun save() {
        val root = JSONObject()
        map.values.forEach {
            root.put(
                it.key,
                JSONObject().put("display", it.display).put("label", it.label)
                    .put("spam", it.spam).put("updatedAt", it.updatedAt),
            )
        }
        file.write(root.toString())
        publish()
    }

    private fun publish() {
        _all.value = map.values.sortedWith(compareByDescending<Label> { it.spam }.thenBy { it.label.lowercase() })
    }
}
