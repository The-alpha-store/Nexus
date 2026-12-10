package com.willykez.nexusforge.richcontent

/**
 * Where interactive state lives. It is owned by the ViewModel, NOT by composables, so state survives
 * recomposition, LazyColumn items scrolling out and back, streaming updates to the message text, and
 * configuration changes. Keys are `messageId/fenceKey/componentId/field`, which is why two identical
 * components in one message (or in two messages) never share state.
 *
 * Values are primitives (String, Boolean, Double, Int, Long). [version] increments on every change so a UI layer
 * can observe it; the Compose adapter (rememberStoredState) mirrors entries into snapshot state.
 */
class ComponentStateStore {
    private val values = HashMap<String, Any>()
    private val listeners = ArrayList<(String) -> Unit>()

    var version: Long = 0L
        private set

    @Synchronized fun <T : Any> get(key: String): T? {
        @Suppress("UNCHECKED_CAST")
        return values[key] as? T
    }

    @Synchronized fun set(key: String, value: Any?) {
        if (value == null) values.remove(key) else if (values[key] == value) return else values[key] = value
        version++
        val l = listeners.toList()
        l.forEach { it(key) }
    }

    @Synchronized fun contains(key: String) = values.containsKey(key)

    /** Every entry whose key starts with [prefix], keyed by the remainder. */
    @Synchronized fun snapshot(prefix: String): Map<String, Any> =
        values.filterKeys { it.startsWith(prefix) }.mapKeys { it.key.removePrefix(prefix) }

    @Synchronized fun clearPrefix(prefix: String) {
        val keys = values.keys.filter { it.startsWith(prefix) }
        if (keys.isNotEmpty()) { keys.forEach { values.remove(it) }; version++ }
    }

    fun clearMessage(messageId: String) = clearPrefix("$messageId/")

    @Synchronized fun addListener(l: (String) -> Unit) { listeners += l }
    @Synchronized fun removeListener(l: (String) -> Unit) { listeners -= l }

    companion object {
        fun key(messageId: String, fenceKey: String, componentId: String, field: String = "value") = "$messageId/$fenceKey/$componentId/$field"
        fun scopePrefix(messageId: String, fenceKey: String) = "$messageId/$fenceKey/"
    }
}
