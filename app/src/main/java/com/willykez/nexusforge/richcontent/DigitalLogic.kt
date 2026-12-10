package com.willykez.nexusforge.richcontent

/** 1-to-4 demultiplexer. All outputs are computed locally from the three controls D, S1, S0. */
object Demux {
    data class Row(val d: Boolean, val s1: Boolean, val s0: Boolean, val y: List<Boolean>) {
        val selected: Int get() = (if (s1) 2 else 0) + (if (s0) 1 else 0)
        val activeOutput: Int? get() = y.indexOfFirst { it }.takeIf { it >= 0 }
    }

    val EQUATIONS = listOf(
        "Y0 = D · S1' · S0'",
        "Y1 = D · S1' · S0",
        "Y2 = D · S1 · S0'",
        "Y3 = D · S1 · S0"
    )

    fun outputs(d: Boolean, s1: Boolean, s0: Boolean): List<Boolean> = listOf(
        d && !s1 && !s0,
        d && !s1 && s0,
        d && s1 && !s0,
        d && s1 && s0
    )

    fun row(d: Boolean, s1: Boolean, s0: Boolean) = Row(d, s1, s0, outputs(d, s1, s0))

    /** All eight combinations in binary counting order of (D, S1, S0): 000, 001, … 111. */
    fun truthTable(): List<Row> = (0 until 8).map { n -> row(n and 4 != 0, n and 2 != 0, n and 1 != 0) }

    fun bits(s1: Boolean, s0: Boolean) = "${if (s1) 1 else 0}${if (s0) 1 else 0}"

    fun explain(d: Boolean, s1: Boolean, s0: Boolean): String {
        val sel = row(d, s1, s0).selected
        return if (d) "D = 1 and S1S0 = ${bits(s1, s0)} (binary $sel), so only Y$sel is 1; the other outputs stay 0."
        else "D = 0, so every output is 0 whatever S1S0 = ${bits(s1, s0)} selects (it would have routed D to Y$sel)."
    }

    /** What to tell the learner after one control changed. [name] is "D", "S1" or "S0". */
    fun describeChange(name: String, newValue: Boolean, d: Boolean, s1: Boolean, s0: Boolean): String =
        "$name changed to ${if (newValue) 1 else 0}. " + explain(d, s1, s0)

    /** Index in [truthTable] of a given input combination. */
    fun indexOf(d: Boolean, s1: Boolean, s0: Boolean) = (if (d) 4 else 0) + (if (s1) 2 else 0) + (if (s0) 1 else 0)
}

/** 4-to-1 multiplexer: Y = I[S1S0]. */
object Mux {
    data class Row(val s1: Boolean, val s0: Boolean, val selected: Int, val y: Boolean)

    fun output(i: List<Boolean>, s1: Boolean, s0: Boolean): Boolean = i.getOrElse((if (s1) 2 else 0) + (if (s0) 1 else 0)) { false }

    /** One row per select combination (00, 01, 10, 11) for the given data inputs. */
    fun truthTable(i: List<Boolean>): List<Row> = (0 until 4).map { n ->
        val s1 = n and 2 != 0; val s0 = n and 1 != 0
        Row(s1, s0, n, output(i, s1, s0))
    }

    const val EQUATION = "Y = I0·S1'·S0' + I1·S1'·S0 + I2·S1·S0' + I3·S1·S0"
}
