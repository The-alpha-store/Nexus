package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.willykez.nexusforge.richcontent.ComponentDispatcher
import com.willykez.nexusforge.richcontent.ComponentStateStore
import com.willykez.nexusforge.richcontent.RcComponent

/**
 * Compose-observable view of a [ComponentStateStore]. The store (owned by the ViewModel) is the source of truth,
 * so state survives recomposition, LazyColumn recycling and configuration changes; [stamps] only exists so that
 * composables which READ a key are recomposed when ANOTHER composable writes it (that is how a live summary
 * follows a slider that lives somewhere else in the same panel).
 */
class LiveState(val store: ComponentStateStore) {
    private val stamps = mutableStateMapOf<String, Long>()

    private fun touch(key: String) { stamps[key] }

    fun bool(key: String, default: Boolean = false): Boolean { touch(key); return store.get<Any>(key) as? Boolean ?: default }
    fun num(key: String, default: Double = 0.0): Double { touch(key); return (store.get<Any>(key) as? Number)?.toDouble() ?: default }
    fun str(key: String, default: String = ""): String { touch(key); return store.get<Any>(key) as? String ?: default }

    fun set(key: String, value: Any?) {
        store.set(key, value)
        stamps[key] = (stamps[key] ?: 0L) + 1L
    }

    /** Current value of an input or toggle button, or its schema default when the user has not touched it. */
    fun valueOf(scope: RcScope, c: RcComponent): Any {
        val key = scope.key(c.id)
        touch(key)
        val stored = store.get<Any>(key)
        return when (c.type) {
            "switch", "checkbox", "button" -> stored as? Boolean ?: ComponentDispatcher.defaultValue(c)
            "slider" -> (stored as? Number)?.toDouble() ?: ComponentDispatcher.defaultValue(c)
            else -> stored as? String ?: ComponentDispatcher.defaultValue(c)
        }
    }

    fun write(scope: RcScope, c: RcComponent, value: Any?) = set(scope.key(c.id), value)

    /** Forgets everything the user entered under [components] (used by form reset). */
    fun clear(scope: RcScope, components: List<RcComponent>) {
        for (c in components.flatMap { it.walk() }) {
            set(scope.key(c.id), null)
            set(scope.key(c.id, "sent"), null)
            set(scope.key(c.id, "step"), null)
            set(scope.key(c.id, "submitted"), null)
            set(scope.key(c.id, "quiz"), null)
        }
    }
}

/** Identifies the message and fence a component lives in; every state key is built from it. */
data class RcScope(val messageId: String, val fenceKey: String) {
    fun key(componentId: String, field: String = "value"): String = ComponentStateStore.key(messageId, fenceKey, componentId, field)
}

val LocalLiveState = staticCompositionLocalOf { LiveState(ComponentStateStore()) }
val LocalRcScope = compositionLocalOf { RcScope("", "c0") }

/** Validation errors by component id, provided by the enclosing form so controls can show them. */
val LocalFieldErrors = compositionLocalOf<Map<String, String>> { emptyMap() }

/** True inside a group / form / step / expandable: controls then draw flat instead of in their own card. */
val LocalInContainer = compositionLocalOf { false }

/** The stateful components a `summary` should report on when it names none. */
val LocalScopeComponents = compositionLocalOf<List<RcComponent>> { emptyList() }

@Composable
internal fun RcCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (LocalInContainer.current) {
        Column(modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    } else {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            modifier = modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}
