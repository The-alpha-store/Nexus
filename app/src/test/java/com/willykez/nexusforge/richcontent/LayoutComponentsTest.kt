package com.willykez.nexusforge.richcontent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutComponentsTest {
    @Test fun columnsContainAnyChildren() {
        val c = ok("""{"type":"columns","count":2,"children":[{"type":"switch","label":"a"},{"type":"stats","items":[{"label":"x","value":"1"}]}]}""")
        assertEquals(listOf("switch", "stats"), c.children.map { it.type })
        assertEquals(2.0, c.num("count"))
    }

    @Test fun gridIsAnAliasOfColumns() {
        assertEquals("columns", ok("""{"type":"grid","children":[{"type":"text","markdown":"x"}]}""").type)
    }

    @Test fun columnsNeverGetNarrowerThanTheMinimumWidth() {
        assertEquals(3, GridLayout.columnsFor(900f, 3, 150f))
        assertEquals(2, GridLayout.columnsFor(330f, 3, 150f))
        assertEquals(1, GridLayout.columnsFor(200f, 3, 150f))
        assertEquals(1, GridLayout.columnsFor(10f, 4, 150f))
        assertEquals(2, GridLayout.columnsFor(2000f, 2, 150f))
    }

    @Test fun rowsAreChunkedByColumnCount() {
        assertEquals(listOf(listOf(1, 2), listOf(3, 4), listOf(5)), GridLayout.rows(listOf(1, 2, 3, 4, 5), 2))
        assertEquals(listOf(2, 2, 3, 3), listOf(2, 4, 3, 6).map { GridLayout.defaultCount(it) })
    }

    // ---- tabs ----------------------------------------------------------------------------------

    @Test fun tabsHoldTabChildren() {
        val t = ok("""{"type":"tabs","id":"t","children":[{"type":"tab","title":"One","children":[{"type":"switch","label":"a"}]},{"type":"tab","title":"Two","body":"hello"}]}""")
        assertEquals(listOf("One", "Two"), t.children.map { it.str("title") })
        assertEquals(listOf("switch"), t.children[0].children.map { it.type })
    }

    @Test fun legacyTabsListBecomesTabChildrenAndNestedFencesWork() {
        val t = ok("{\"type\":\"tabs\",\"tabs\":[{\"title\":\"A\",\"body\":\"text\\n```ui\\n{\\\"type\\\":\\\"checkbox\\\",\\\"label\\\":\\\"x\\\"}\\n```\"},{\"title\":\"B\",\"body\":\"b\"}]}")
        assertEquals(2, t.children.size)
        assertEquals(listOf("text", "checkbox"), t.children[0].children.map { it.type })
    }

    @Test fun tabOutsideTabsIsRejected() {
        val g = ok("""{"type":"group","children":[{"type":"tab","title":"x"}]}""")
        assertEquals("invalid", g.children[0].type)
    }

    @Test fun tabsOnlyAcceptTabs() {
        val t = ok("""{"type":"tabs","children":[{"type":"tab","title":"ok"},{"type":"switch","label":"no"}]}""")
        assertEquals(listOf("tab", "invalid"), t.children.map { it.type })
    }

    @Test fun controlsInDifferentTabsKeepDistinctIds() {
        val t = ok("""{"type":"tabs","children":[{"type":"tab","title":"A","children":[{"type":"switch","label":"s"}]},{"type":"tab","title":"B","children":[{"type":"switch","label":"s"}]}]}""")
        val ids = ComponentDispatcher.inputsIn(t).map { it.id }
        assertEquals(2, ids.toSet().size)
    }

    // ---- stats / timeline / chips -----------------------------------------------------------------

    @Test fun statsItems() {
        val m = ok("""{"type":"kpi","items":[{"label":"Pass rate","value":"82%","delta":"+4%","caption":"vs last term"},{"label":"Students","value":128},{"value":"x"}]}""").data as StatsModel
        assertEquals(2, m.items.size)
        assertEquals("+4%", m.items[0].delta)
        assertEquals("128", m.items[1].value)
    }

    @Test fun statsWithoutValidItemsIsInvalid() {
        invalid("""{"type":"stats","items":[{"label":"no value"}]}""")
    }

    @Test fun timelineItemsAcceptObjectsAndPlainStrings() {
        val m = ok("""{"type":"timeline","items":[{"title":"Design","time":"Jan","status":"Done","body":"wireframes"},"Build",{"body":"no title"}]}""").data as TimelineModel
        assertEquals(listOf("Design", "Build"), m.items.map { it.title })
        assertEquals("done", m.items[0].status)
    }

    @Test fun chipsRequireItems() {
        assertEquals(listOf("a", "b"), ok("""{"type":"tags","items":["a","b"],"tone":"info"}""").strings("items"))
        invalid("""{"type":"chips","items":[]}""")
    }

    // ---- table component -------------------------------------------------------------------------

    @Test fun tableFromHeadersAndArrayRows() {
        val t = ok("""{"type":"table","columns":["Name","Score"],"rows":[["Ann","90"],["Bob","75"]]}""").data as TableModel
        assertEquals(listOf("Name", "Score"), t.headers)
        assertEquals(listOf("left", "right"), t.align)           // numeric column right-aligned
    }

    @Test fun tableFromObjectRowsDerivesHeaders() {
        val t = ok("""{"type":"table","rows":[{"port":21,"proto":"FTP"},{"port":22,"proto":"SFTP"}]}""").data as TableModel
        assertEquals(listOf("port", "proto"), t.headers)
        assertEquals(listOf("21", "FTP"), t.rows[0])
    }

    @Test fun tableObjectColumnsAndExplicitAlignment() {
        val t = ok("""{"type":"table","columns":[{"key":"n","label":"Name","align":"center"},{"key":"s","label":"Score"}],"rows":[{"n":"Ann","s":9}]}""").data as TableModel
        assertEquals(listOf("center", "right"), t.align)
        assertEquals(listOf("Ann", "9"), t.rows[0])
    }

    @Test fun tableWithoutRowsIsInvalid() {
        invalid("""{"type":"table","columns":["a"],"rows":[]}""")
    }

    @Test fun sortingIsNumericWhenTheColumnIsNumeric() {
        val rows = listOf(listOf("a", "10"), listOf("b", "9"), listOf("c", "100%"), listOf("d", ""))
        assertEquals(listOf("d", "b", "a", "c"), TableOps.sort(rows, 1, true).map { it[0] })
        assertEquals(listOf("c", "a", "b", "d"), TableOps.sort(rows, 1, false).map { it[0] })
    }

    @Test fun sortingTextIgnoresCase() {
        val rows = listOf(listOf("banana"), listOf("Apple"), listOf("cherry"))
        assertEquals(listOf("Apple", "banana", "cherry"), TableOps.sort(rows, 0, true).map { it[0] })
    }

    @Test fun sortIgnoresAnOutOfRangeColumn() {
        val rows = listOf(listOf("b"), listOf("a"))
        assertEquals(rows, TableOps.sort(rows, 5, true))
    }

    @Test fun filterMatchesAnyCellCaseInsensitively() {
        val rows = listOf(listOf("Ann", "BSc"), listOf("Bob", "Diploma"))
        assertEquals(listOf(listOf("Bob", "Diploma")), TableOps.filter(rows, " dip"))
        assertEquals(rows, TableOps.filter(rows, ""))
    }

    @Test fun headerTapCyclesAscendingDescendingOff() {
        var s: Pair<Int, Boolean>? = null
        s = TableOps.nextSort(s, 1); assertEquals(1 to true, s)
        s = TableOps.nextSort(s, 1); assertEquals(1 to false, s)
        s = TableOps.nextSort(s, 1); assertNull(s)
        s = TableOps.nextSort(1 to false, 0); assertEquals(0 to true, s)
    }

    @Test fun sortStateRoundTripsAsAString() {
        assertEquals(2 to false, TableOps.decode(TableOps.encode(2, false)))
        assertNull(TableOps.decode("garbage"))
        assertNull(TableOps.decode(null))
    }

    @Test fun numbersUnderstandCurrencyPercentAndThousands() {
        assertEquals(1234.5, TableOps.number("$1,234.5"))
        assertEquals(82.0, TableOps.number("82%"))
        assertNull(TableOps.number("n/a"))
    }
}

class ChartKindsTest {
    private fun chart(json: String) = ok(json).data as ChartModel

    @Test fun newKindsAreAccepted() {
        for (k in listOf("area", "stacked", "hbar", "donut")) {
            val m = chart("""{"type":"chart","kind":"$k","labels":["a","b"],"series":[{"name":"x","values":[1,2]}]}""")
            assertEquals(k, m.kind)
        }
    }

    @Test fun kindAliasesWork() {
        assertEquals("area", chart("""{"type":"area_chart","labels":["a"],"series":[{"values":[1]}]}""").kind)
        assertEquals("donut", chart("""{"type":"donut_chart","data":{"A":1,"B":2}}""").kind)
        assertEquals("stacked", chart("""{"type":"stacked_chart","labels":["a"],"series":[{"values":[1]}]}""").kind)
    }

    @Test fun unknownKindFallsBackToBar() {
        assertEquals("bar", chart("""{"type":"chart","kind":"radar","labels":["a"],"series":[{"values":[1]}]}""").kind)
    }

    @Test fun stackedMaxSumsSeriesPerLabel() {
        val ds = ChartDataset("", listOf("a", "b"), listOf(ChartSeries("x", listOf(1.0, 5.0)), ChartSeries("y", listOf(2.0, 1.0))))
        assertEquals(6.0, ChartMath.stackedMax(ds))
        assertEquals(5.0, ChartMath.max(ds))
    }

    @Test fun percentagesIgnoreNegativesAndHandleZeroTotals() {
        assertEquals(listOf(75, 25), ChartMath.percentages(listOf(3.0, 1.0)))
        assertEquals(listOf(0, 100), ChartMath.percentages(listOf(-5.0, 4.0)))
        assertEquals(listOf(0, 0), ChartMath.percentages(listOf(0.0, 0.0)))
    }

    @Test fun barFractionIsClamped() {
        assertEquals(0.5f, ChartMath.fraction(5.0, 10.0))
        assertEquals(1f, ChartMath.fraction(50.0, 10.0))
        assertEquals(0f, ChartMath.fraction(-1.0, 10.0))
        assertEquals(0f, ChartMath.fraction(1.0, 0.0))
    }
}
