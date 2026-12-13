package com.willykez.nexusforge.richcontent

object ChartKinds {
    val ALL = listOf("bar", "line", "pie", "area", "stacked", "hbar", "donut")
    /** Kinds drawn as slices of one series. */
    val SLICED = setOf("pie", "donut")
}

/** Numbers the chart renderers need, kept out of the drawing code so they can be tested. */
object ChartMath {
    /** Largest stacked total across labels (negative values are ignored: stacked bars are for magnitudes). */
    fun stackedMax(ds: ChartDataset): Double {
        val n = ds.labels.size
        return (0 until n).maxOfOrNull { i -> ds.series.sumOf { (it.values.getOrNull(i) ?: 0.0).coerceAtLeast(0.0) } }?.takeIf { it > 0 } ?: 1.0
    }

    fun max(ds: ChartDataset): Double = ds.series.maxOf { s -> s.values.maxOrNull() ?: 0.0 }.coerceAtLeast(0.0).takeIf { it > 0 } ?: 1.0

    /** Share of each value in the total, in percent (non-positive values count as 0). */
    fun percentages(values: List<Double>): List<Int> {
        val clean = values.map { it.coerceAtLeast(0.0) }
        val total = clean.sum().takeIf { it > 0 } ?: return values.map { 0 }
        return clean.map { Math.round(it / total * 100).toInt() }
    }

    /** Bar length as a fraction (0..1) of [max]. */
    fun fraction(value: Double, max: Double): Float = if (max <= 0) 0f else (value.coerceAtLeast(0.0) / max).toFloat().coerceIn(0f, 1f)
}

/** How many columns fit: never more than asked for, never narrower than [minWidthDp], at least one. */
object GridLayout {
    fun columnsFor(widthDp: Float, requested: Int, minWidthDp: Float = 150f): Int {
        val fit = (widthDp / minWidthDp.coerceAtLeast(60f)).toInt().coerceAtLeast(1)
        return minOf(requested.coerceIn(1, 6), fit)
    }

    /** Splits children into rows of [columns] cells. */
    fun <T> rows(items: List<T>, columns: Int): List<List<T>> = items.chunked(columns.coerceAtLeast(1))

    /** Default column count when none is given: 2 for two or four items, otherwise up to 3. */
    fun defaultCount(items: Int): Int = when { items <= 1 -> 1; items == 2 || items == 4 -> 2; else -> 3 }
}

/** Sorting and filtering for the `table` component. Numeric-looking cells sort as numbers, others case-insensitively. */
object TableOps {
    fun number(cell: String): Double? =
        cell.trim().removeSuffix("%").replace(",", "").replace(" ", "").removePrefix("$").removePrefix("€").removePrefix("£").toDoubleOrNull()

    fun sort(rows: List<List<String>>, column: Int, ascending: Boolean): List<List<String>> {
        if (column !in 0 until (rows.firstOrNull()?.size ?: 0)) return rows
        val numeric = rows.all { number(it[column]) != null || it[column].isBlank() } && rows.any { number(it[column]) != null }
        val cmp: Comparator<List<String>> =
            if (numeric) compareBy { number(it[column]) ?: Double.NEGATIVE_INFINITY }
            else compareBy(String.CASE_INSENSITIVE_ORDER) { it[column] }
        return rows.sortedWith(if (ascending) cmp else cmp.reversed())
    }

    fun filter(rows: List<List<String>>, query: String): List<List<String>> {
        val q = query.trim().lowercase()
        return if (q.isEmpty()) rows else rows.filter { r -> r.any { it.lowercase().contains(q) } }
    }

    /** "2:asc" ⇄ (column, ascending); anything unreadable means "unsorted". */
    fun decode(raw: String?): Pair<Int, Boolean>? {
        val p = raw?.split(":") ?: return null
        val c = p.getOrNull(0)?.toIntOrNull() ?: return null
        return c to (p.getOrNull(1) != "desc")
    }
    fun encode(column: Int, ascending: Boolean) = "$column:${if (ascending) "asc" else "desc"}"

    /** Header tap: new column → ascending; same column → flip; flipping a descending sort clears it. */
    fun nextSort(current: Pair<Int, Boolean>?, tapped: Int): Pair<Int, Boolean>? = when {
        current == null || current.first != tapped -> tapped to true
        current.second -> tapped to false
        else -> null
    }
}
