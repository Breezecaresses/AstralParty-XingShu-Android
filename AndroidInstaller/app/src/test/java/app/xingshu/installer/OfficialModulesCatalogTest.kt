package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialModulesCatalogTest {
    @Test
    fun allOfficialModulesMatchExpectedIdsAndSafeFormat() {
        assertEquals(49, OfficialModulesCatalog.ALL.size)
        val expected = listOf(
            "hand-monitor",
            "hand-organizer",
            "action-assist",
            "friend-watch",
            "battle-stats",
            "shop-tracker",
            "chip-tracker",
            "defense-hint",
            "combat-card-points",
            "combat-detail-hud",
            "knockback-preview",
            "monster-route",
            "monster-fork-arrows",
            "landing-threat-count",
            "monster-status",
            "event-spawn-preview",
            "megath-damage",
            "skill-choice-showcase",
            "party-detector",
            "credit-guard",
            "player-combat-hud",
            "player-star-buffs",
            "select-map-name",
            "free-camera",
            "game-speed",
            "action-guard",
            "replay-player",
            "portrait-choice",
            "card-art-choice",
            "static-portraits",
            "lobby-background",
            "auto-thanks",
            "auto-praise",
            "auto-screenshot",
            "color-nickname",
            "lazy-helper",
            "voice-subtitle",
            "fps-unlock",
            "room-record-helper",
            "popup-skip-boost",
            "battle-profile",
            "skip-animation",
            "chip-price",
            "mission-panel",
            "hero-tools",
            "mutator-aid",
            "quick-phrases",
            "friend-chat",
            "original-artwork",
        )
        assertEquals(expected, OfficialModulesCatalog.ALL.map { it.id })
        assertEquals(49, OfficialModulesCatalog.ALL.map { it.id }.distinct().size)
        OfficialModulesCatalog.ALL.forEach { mod ->
            assertTrue("Unsafe id: ${mod.id}", OfficialModulesCatalog.isSafeId(mod.id))
            assertTrue(mod.name.isNotBlank())
            assertTrue(mod.description.isNotBlank())
            assertTrue(OfficialModulesCatalog.GROUPS.contains(mod.group))
            assertFalse("Active id must not be retired: ${mod.id}", OfficialModulesCatalog.RETIRED_IDS.contains(mod.id))
        }
    }

    @Test
    fun resolveActiveModulesOverridesFallbackAndMergesWorkshopEntries() {
        val remote = listOf(
            CoreRuntimeSpec.OfficialModuleSpec("hand-monitor", "手牌监视", "desc", "对局信息"),
            CoreRuntimeSpec.OfficialModuleSpec("party-detector", "组队开黑查询", "desc", "对局信息"),
            CoreRuntimeSpec.OfficialModuleSpec("future-mod", "未来新模块", "动态下发", "实验功能"),
            CoreRuntimeSpec.OfficialModuleSpec("monster-action", "已拆分的旧合集", "retired", "战术推演"),
            CoreRuntimeSpec.OfficialModuleSpec("auto-social", "已拆分的旧合集", "retired", "快捷与娱乐"),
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
        assertEquals(listOf("hand-monitor", "party-detector", "future-mod", "extra-tool", "original-artwork"), resolved.map { it.id })
        assertEquals("实验功能", resolved[2].group)
        assertEquals("扩展功能", resolved[3].group)
        assertEquals("操作与画面", resolved[4].group)
        assertEquals(listOf("全部", "对局信息", "实验功能", "扩展功能", "操作与画面"), OfficialModulesCatalog.groupsFor(resolved))
        assertEquals("hand-monitor,party-detector,future-mod,extra-tool,original-artwork", OfficialModulesCatalog.idsCsv(resolved))
    }

    @Test
    fun resolveActiveModulesExcludesDesktopOnlyAndNonAndroidWorkshopEntries() {
        val remote = listOf(
            CoreRuntimeSpec.OfficialModuleSpec("chip-price", "筹码价格", "desc", "战术推演"),
            CoreRuntimeSpec.OfficialModuleSpec("bring-to-front", "自动置前", "desktop only", "操作与画面"),
            CoreRuntimeSpec.OfficialModuleSpec("mission-panel", "任务面板", "desc", "对局信息"),
        )
        val wsDesktopOnly = AndroidWorkshopClient.WorkshopMod(
            "xingshu.launcher.bring-to-front",
            "bring-to-front",
            "自动置前",
            "星枢官方",
            "optimization",
            "操作与画面",
            "desktop only",
            "1",
            "1.0.0",
            "v1",
            "bring-to-front.xspkg",
            800L,
            "b".repeat(64),
            "https://astralparty-xingshu.lanxichaxu.cn/api/workshop/packages/bring-to-front.xspkg",
            "仅 PC",
            "xspkg",
            "",
            "",
            0L,
            "",
            true,
        )
        val wsNonAndroid = AndroidWorkshopClient.WorkshopMod(
            "xingshu.launcher.pc-only-future",
            "pc-only-future",
            "桌面专属",
            "星枢官方",
            "optimization",
            "操作与画面",
            "pc only",
            "1",
            "1.0.0",
            "v1",
            "pc-only-future.xspkg",
            800L,
            "c".repeat(64),
            "https://astralparty-xingshu.lanxichaxu.cn/api/workshop/packages/pc-only-future.xspkg",
            "仅 PC",
            "xspkg",
            "",
            "",
            0L,
            "",
            false,
        )
        val resolved = OfficialModulesCatalog.resolveActiveModules(remote, listOf(wsDesktopOnly, wsNonAndroid))
        assertEquals(listOf("chip-price", "mission-panel", "original-artwork"), resolved.map { it.id })
    }

    @Test
    fun csvSerializerDeduplicatesAndRejectsTraversal() {
        val fullCsv = OfficialModulesCatalog.allIdsCsv()
        assertEquals(OfficialModulesCatalog.ALL.size, fullCsv.split(",").size)
        val byId = OfficialModulesCatalog.ALL.associateBy { it.id }
        assertFalse(byId.getValue("hand-monitor").description.contains("剩余费用"))
        assertTrue(byId.getValue("action-assist").description.contains("点一下预览，再点一下自动走到目的地"))
        assertTrue(byId.getValue("action-assist").description.contains("命运的指引"))
        assertTrue(byId.getValue("action-assist").description.contains("自动离开卡牌、筹码、糖果和植物商店"))
        assertTrue(byId.getValue("hero-tools").description.contains("邦妮"))
        assertTrue(byId.getValue("hero-tools").description.contains("艾玛"))
        assertTrue(byId.getValue("hero-tools").description.contains("希罗"))
        assertFalse(ModuleReading.hasNewerDescription(byId.getValue("hero-tools")))
        assertTrue(byId.getValue("friend-chat").description.contains("本局聊天"))
        assertFalse(ModuleReading.hasNewerDescription(byId.getValue("friend-chat")))
        assertFalse(ModuleReading.hasNewerDescription(byId.getValue("auto-praise")))
        assertFalse(byId.containsKey("bring-to-front"))
        assertEquals(
            "hand-monitor,game-speed",
            OfficialModulesCatalog.toSafeCsv(listOf(" hand-monitor ", "../evil", "HAND-MONITOR", "game-speed")),
        )
        assertFalse(OfficialModulesCatalog.isSafeId("../bad"))
        assertFalse(OfficialModulesCatalog.isSafeId("a"))
    }

    @Test
    fun parsesAndValidatesXingShuModDeepLinkUris() {
        assertEquals("hand-monitor", AndroidWorkshopClient.parseModDeepLinkRef("xingshu://mod/hand-monitor"))
        assertEquals(
            "xingshu.launcher.landing-threat-count",
            AndroidWorkshopClient.parseModDeepLinkRef("XINGSHU://MOD/xingshu.launcher.landing-threat-count?version=1.0.0"),
        )
        assertEquals("nunnan-pack", AndroidWorkshopClient.parseModDeepLinkRef("xingshu://open/mod/nunnan-pack"))
        assertEquals(null, AndroidWorkshopClient.parseModDeepLinkRef("xingshu://open"))
        assertEquals(null, AndroidWorkshopClient.parseModDeepLinkRef("xingshu://mod/../evil"))
        assertEquals(null, AndroidWorkshopClient.parseModDeepLinkRef("https://example.com/mod/hand-monitor"))
    }
}
