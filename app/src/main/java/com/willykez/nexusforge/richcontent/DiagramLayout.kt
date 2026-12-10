package com.willykez.nexusforge.richcontent

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Longest-path layering for flow and network diagrams. Edges that would form a cycle are ignored for layering. */
object DiagramLayout {
    fun layers(m: DiagramModel): List<List<DNode>> {
        val level = HashMap<String, Int>().apply { m.nodes.forEach { put(it.id, 0) } }
        repeat(m.nodes.size) {
            var changed = false
            for (e in m.edges) {
                val want = (level[e.from] ?: 0) + 1
                if (want > (level[e.to] ?: 0) && want < m.nodes.size) { level[e.to] = want; changed = true }
            }
            if (!changed) return@repeat
        }
        return m.nodes.groupBy { level[it.id] ?: 0 }.toSortedMap().values.toList()
    }
}

/** Date picker values travel as ISO yyyy-MM-dd strings; the picker itself speaks UTC milliseconds. */
object RcDates {
    fun toIso(utcMillis: Long): String = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate().toString()
    fun toMillis(iso: String): Long? = try { LocalDate.parse(iso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() } catch (e: Exception) { null }
}
