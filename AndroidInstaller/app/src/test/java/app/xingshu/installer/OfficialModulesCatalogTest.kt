package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialModulesCatalogTest {
    @Test
    fun allOfficialModulesMatchExpectedIdsAndSafeFormat() {
        assertEquals(21, OfficialModulesCatalog.ALL.size)
        val expected = listOf(
            "hand-monitor",
            "battle-stats",
            "auto-social",
            "defense-hint",
            "knockback-preview",
            "monster-action",
            "free-camera",
            "game-speed",
            "thinking-time",
            "action-guard",
            "replay-player",
            "static-portraits",
            "select-map-name",
            "player-star-buffs",
            "megath-damage",
            "player-combat-hud",
            "credit-guard",
            "lazy-helper",
            "hand-organizer",
            "action-assist",
            "original-artwork",
        )
        assertEquals(expected, OfficialModulesCatalog.ALL.map { it.id })
        assertEquals(21, OfficialModulesCatalog.ALL.map { it.id }.distinct().size)
        OfficialModulesCatalog.ALL.forEach { mod ->
            assertTrue("Unsafe id: ${mod.id}", OfficialModulesCatalog.isSafeId(mod.id))
            assertTrue(mod.name.isNotBlank())
            assertTrue(mod.description.isNotBlank())
            assertTrue(OfficialModulesCatalog.GROUPS.contains(mod.group))
        }
    }

    @Test
    fun resolveActiveModulesOverridesFallbackAndMergesWorkshopEntries() {
        val remote = listOf(
            CoreRuntimeSpec.OfficialModuleSpec("hand-monitor", "手牌监视", "desc", "对局信息"),
            CoreRuntimeSpec.OfficialModuleSpec("future-mod", "未来新模块", "动态下发", "实验功能"),
            CoreRuntimeSpec.OfficialModuleSpec("star-coin-shop", "已退役模块", "retired", "快捷与娱乐"),
        )
        val wsExtra = AndroidWorkshopClient.WorkshopMod(
            "xingshu.launcher.extra-tool",
            "extra-tool",
            "工坊新模块",
            "星枢官方",
            "optimization",
            "功能优化",
            "动态同步自工坊",
            "1",
            "1.0.0",
            "v1",
            "extra-tool.xspkg",
            800L,
            "a".repeat(64),
            "https://astralparty-xingshu.lanxichaxu.cn/api/workshop/packages/extra-tool.xspkg",
            "全平台",
            "xspkg",
            "",
            "",
            0L,
        )

        val resolved = OfficialModulesCatalog.resolveActiveModules(remote, listOf(wsExtra))
        assertEquals(listOf("hand-monitor", "future-mod", "extra-tool", "original-artwork"), resolved.map { it.id })
        assertEquals("实验功能", resolved[1].group)
        assertEquals("扩展功能", resolved[2].group)
        assertEquals("操作与画面", resolved[3].group)
        assertEquals(listOf("全部", "对局信息", "实验功能", "扩展功能", "操作与画面"), OfficialModulesCatalog.groupsFor(resolved))
        assertEquals("hand-monitor,future-mod,extra-tool,original-artwork", OfficialModulesCatalog.idsCsv(resolved))
    }

    @Test
    fun csvSerializerDeduplicatesAndRejectsTraversal() {
        val fullCsv = OfficialModulesCatalog.allIdsCsv()
        assertEquals(21, fullCsv.split(",").size)
        assertEquals(
            "hand-monitor,game-speed",
            OfficialModulesCatalog.toSafeCsv(listOf(" hand-monitor ", "../evil", "HAND-MONITOR", "game-speed")),
        )
        assertFalse(OfficialModulesCatalog.isSafeId("../bad"))
        assertFalse(OfficialModulesCatalog.isSafeId("a"))
    }
}
