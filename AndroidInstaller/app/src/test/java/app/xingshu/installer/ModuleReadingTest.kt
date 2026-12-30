package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleReadingTest {
    private fun module(id: String, name: String = id, description: String = "说明", group: String = "对局信息") =
        OfficialModulesCatalog.OfficialModule(id, name, description, group)

    @Test
    fun everyBundledModuleHasAShortSummaryAndAGlyph() {
        OfficialModulesCatalog.ALL.forEach { mod ->
            assertTrue("Missing summary: ${mod.id}", ModuleReading.hasOwnText(mod.id))
            assertTrue("Summary too long: ${mod.id}", ModuleReading.summaryOf(mod).length <= 40)
            assertTrue("Missing glyph: ${mod.id}", XsGlyphs.forModule(mod.id)?.isNotEmpty() == true)
        }
    }

    @Test
    fun summaryFallsBackToTheFirstPointForModulesAddedLater() {
        assertEquals("动态下发", ModuleReading.summaryOf(module("future-mod", description = "动态下发；第二句")))
        assertEquals("", ModuleReading.summaryOf(module("future-mod", description = "")))
        val long = "在很长的第一句话里先说清楚这个模组要做什么事情，然后又接着写了许多补充说明和各种各样的选项"
        assertEquals(long, ModuleReading.summaryOf(module("future-mod", description = "$long；第二句")))
    }

    @Test
    fun descriptionIsSplitAtSentencesButNotInsideBrackets() {
        val text = ModuleReading.splitDescription("显示手牌张数；支持三种样式（书签；横条；浮标）。只改变显示（灵感致谢原作者 某某）")
        assertEquals(listOf("显示手牌张数", "支持三种样式（书签；横条；浮标）", "只改变显示"), text.points)
        assertEquals(listOf("灵感致谢原作者 某某"), text.credits)
    }

    @Test
    fun longPointsAreSplitAtCommasAndShortClausesStayTogether() {
        val clause = "这是一段刚好用来凑够长度的说明文字"
        val text = ModuleReading.splitDescription("$clause，$clause，并且$clause，很短，$clause")
        assertEquals(listOf(clause, "$clause，并且$clause，很短", clause), text.points)
    }

    @Test
    fun splittingNeverLosesWords() {
        OfficialModulesCatalog.ALL.forEach { mod ->
            val text = ModuleReading.splitDescription(mod.description)
            val kept = (text.points + text.credits).joinToString("").filterNot { it in "；。，（）\n " }
            val original = mod.description.filterNot { it in "；。，（）\n " }
            assertEquals(mod.id, original.toList().sorted(), kept.toList().sorted())
            assertTrue(mod.id, text.points.isNotEmpty())
        }
    }

    @Test
    fun ourOwnWordingStaysShortAndNamesNoKeyboardKeys() {
        val keys = Regex("F\\d{1,2}|[A-Z] ?键|快捷键|滚轮|鼠标|悬停|Ctrl|Shift|Alt")
        OfficialModulesCatalog.ALL.forEach { mod ->
            val text = ModuleReading.detailOf(mod)
            assertTrue(mod.id, text.points.isNotEmpty())
            text.points.forEach { point ->
                assertTrue("Too long: $point", point.length <= 60)
                assertFalse("Not on a phone: $point", keys.containsMatchIn(point))
                assertFalse("Ends with a full stop: $point", point.endsWith("。"))
            }
            assertEquals(mod.id, text.points.distinct(), text.points)
        }
    }

    @Test
    fun aDescriptionWeHaveNotSeenIsOfferedNextToOurWording() {
        val known = OfficialModulesCatalog.ALL.first { it.id == "monster-route" }
        assertFalse(ModuleReading.hasNewerDescription(known))
        assertFalse(ModuleReading.hasNewerDescription(known.copy(description = " ")))
        val changed = known.copy(description = "作者改过的新说明")
        assertTrue(ModuleReading.hasNewerDescription(changed))
        assertEquals(ModuleReading.detailOf(known), ModuleReading.detailOf(changed))
        val added = module("future-mod", description = "第一句；第二句")
        assertFalse(ModuleReading.hasNewerDescription(added))
        assertEquals(listOf("第一句", "第二句"), ModuleReading.detailOf(added).points)
    }

    @Test
    fun searchFindsBothOurWordingAndTheOriginalDescription() {
        val mod = OfficialModulesCatalog.ALL.first { it.id == "monster-route" }.copy(description = "原文里才有的词")
        fun found(query: String) =
            ModuleReading.visibleModules(listOf(mod), emptySet(), ModuleStatusFilter.ALL, query).isNotEmpty()
        assertTrue(found("原文里才有的词"))
        assertTrue(found(ModuleReading.detailOf(mod).points.first().take(6)))
    }

    @Test
    fun filterAndSearchWorkTogether() {
        val list = listOf(
            module("a-1", "手牌监视", "查看队友的牌"),
            module("b-2", "Buff 显示", "显示状态图标"),
            module("c-3", "手牌整理", "按类型排列", "操作与画面"),
        )
        fun ids(status: ModuleStatusFilter, query: String) =
            ModuleReading.visibleModules(list, setOf("a-1"), status, query).map { it.id }
        assertEquals(listOf("a-1", "b-2", "c-3"), ids(ModuleStatusFilter.ALL, "  "))
        assertEquals(listOf("a-1"), ids(ModuleStatusFilter.ENABLED, ""))
        assertEquals(listOf("b-2", "c-3"), ids(ModuleStatusFilter.DISABLED, ""))
        assertEquals(listOf("c-3"), ids(ModuleStatusFilter.DISABLED, "手牌"))
        assertEquals(listOf("b-2"), ids(ModuleStatusFilter.ALL, "BUFF 图标"))
        assertEquals(listOf("c-3"), ids(ModuleStatusFilter.ALL, "画面"))
        assertEquals(emptyList<String>(), ids(ModuleStatusFilter.ENABLED, "没有这个词"))
    }

    @Test
    fun neighbourFollowsTheGroupedOrderOnScreen() {
        val list = listOf(
            module("a-1", group = "对局信息"),
            module("b-2", group = "操作与画面"),
            module("c-3", group = "对局信息"),
        )
        val groups = ModuleReading.grouped(list)
        assertEquals(listOf("对局信息", "操作与画面"), groups.map { it.first })
        val order = groups.flatMap { it.second }.map { it.id }
        assertEquals(listOf("a-1", "c-3", "b-2"), order)
        assertEquals("c-3", ModuleReading.neighbour(order, "a-1", 1))
        assertEquals("c-3", ModuleReading.neighbour(order, "b-2", -1))
        assertNull(ModuleReading.neighbour(order, "a-1", -1))
        assertNull(ModuleReading.neighbour(order, "b-2", 1))
        assertNull(ModuleReading.neighbour(order, "gone", 1))
    }

    @Test
    fun restorePlanOnlyTouchesWhatTheBatchChanged() {
        val afterEnableAll = ModuleReading.restorePlan(before = setOf("a-1"), now = setOf("a-1", "b-2", "c-3"))
        assertEquals(emptyList<String>(), afterEnableAll.enable)
        assertEquals(listOf("b-2", "c-3"), afterEnableAll.disable)
        val afterDisableAll = ModuleReading.restorePlan(before = setOf("c-3", "a-1", "../bad"), now = emptySet())
        assertEquals(listOf("a-1", "c-3"), afterDisableAll.enable)
        assertTrue(afterDisableAll.disable.isEmpty())
        assertFalse(afterDisableAll.isEmpty)
        assertTrue(ModuleReading.restorePlan(setOf("a-1"), setOf("a-1")).isEmpty)
    }

    @Test
    fun enabledIdsSkipsDisabledRetiredAndUnsafeEntries() {
        val retired = OfficialModulesCatalog.RETIRED_IDS.first()
        val states = mapOf("hand-monitor" to "enabled", "game-speed" to "disabled", retired to "enabled", "../bad" to "enabled", " Shop-Tracker " to " Enabled ")
        assertEquals(setOf("hand-monitor", "shop-tracker"), ModuleReading.enabledIds(states))
    }

    @Test
    fun versionsAreComparedByNumberNotByText() {
        assertTrue(ModuleReading.compareVersions("2.10.0", "2.9.3") > 0)
        assertTrue(ModuleReading.compareVersions("2.9", "2.9.1") < 0)
        assertEquals(0, ModuleReading.compareVersions("2.9", "2.9.0"))
        assertEquals(0, ModuleReading.compareVersions("", "2.9.0"))
        assertEquals(0, ModuleReading.compareVersions("2.9-beta", "2.9.0"))
    }

    @Test
    fun theWholeCatalogFitsIntoOneInstallerCall() {
        assertTrue(OfficialModulesCatalog.allIdsCsv().matches(Regex(InstallerEngine.MODULE_IDS_PATTERN)))
    }
}
