package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModPresetAndCardArtTest {
    @Test
    fun modPresetRoundtripDriftAndMatrix() {
        val p1 = ModPresetStore.create("日常合作", setOf("hand-monitor", "action-assist", "xingshu.launcher.free-camera"), 1000L)
        val p2 = ModPresetStore.create("极简纯净", setOf("original-artwork"), 2000L)
        val json = ModPresetStore.toJson(listOf(p1, p2))
        val restored = ModPresetStore.parseJson(json)
        assertEquals(2, restored.size)
        assertEquals("日常合作", restored[0].name)
        assertTrue(restored[0].enabledIds.contains("free-camera"))

        val known = setOf("hand-monitor", "action-assist", "free-camera", "original-artwork")
        assertEquals(0, ModPresetStore.driftCount(restored[0], setOf("hand-monitor", "action-assist", "free-camera"), known))
        assertEquals(3, ModPresetStore.driftCount(restored[0], setOf("hand-monitor", "original-artwork"), known))

        val ordered = ModCatalogMeta.sortedStable(OfficialModulesCatalog.ALL)
        val matrix = ModPresetStore.groupMatrix(restored[0], ordered)
        assertEquals(4, matrix.size)
        assertEquals(OfficialModulesCatalog.ALL.size, matrix.sumOf { it.second.size })
    }

    @Test
    fun cardArtPolicyMatchesDesktopWireFormat() {
        var choices = CardArtPolicy.setCustom("", "UT_HandCard_10001_sfw.png", "我的 攻击.png", CardArtPolicy.CROP_FIT)
        choices = CardArtPolicy.setVanilla(choices, "UT_HandCard_10002")
        assertEquals(2, CardArtPolicy.countChoices(choices))
        assertTrue(choices.contains("UT_HandCard_10001=C:2:"))
        assertTrue(choices.contains("UT_HandCard_10002=V"))

        val e1 = CardArtPolicy.getEntry(choices, "UT_HandCard_10001")
        assertEquals(CardArtPolicy.MODE_CUSTOM, e1.mode)
        assertEquals(CardArtPolicy.CROP_FIT, e1.crop)
        assertEquals("我的 攻击.png", e1.file)

        val cleaned = CardArtPolicy.removeFileReferences(choices, "我的 攻击.png")
        assertEquals(1, CardArtPolicy.countChoices(cleaned))
        assertEquals(CardArtPolicy.MODE_FOLLOW, CardArtPolicy.getEntry(cleaned, "UT_HandCard_10001").mode)
        assertEquals(CardArtPolicy.MODE_VANILLA, CardArtPolicy.getEntry(cleaned, "UT_HandCard_10002").mode)

        assertEquals("", CardArtPolicy.sanitizeRelativeFile("../evil.png"))
        assertFalse(CardArtPolicy.matchesAutoBind("../10001.png", "UT_HandCard_10001", 10001, "攻击(中)"))
        assertTrue(CardArtPolicy.matchesAutoBind("攻击（中）.png", "UT_HandCard_10001", 10001, "攻击(中)"))
    }

    @Test
    fun allOfficialModulesHaveGlyphsAndStableOrder() {
        val ordered = ModCatalogMeta.sortedStable(OfficialModulesCatalog.ALL)
        assertEquals(OfficialModulesCatalog.ALL.size, ordered.size)
        for (m in ordered) {
            assertTrue("Missing vector glyph for ${m.id}", XsGlyphs.forModule(m.id) != null)
        }
    }

    @Test
    fun bundledCodexAssetParsesCleanly() {
        val assetFile = java.io.File("src/main/assets/codex_catalog.json")
        assertTrue("codex_catalog.json asset must exist", assetFile.isFile)
        val bundle = CodexCatalog.parse(assetFile.readText(Charsets.UTF_8))
        assertTrue("Expected >= 35 characters, got ${bundle.characters.size}", bundle.characters.size >= 35)
        assertTrue("Expected >= 70 cards, got ${bundle.cards.size}", bundle.cards.size >= 70)
        assertTrue("Expected >= 90 chips, got ${bundle.chips.size}", bundle.chips.size >= 90)
        assertTrue("Expected >= 25 maps, got ${bundle.maps.size}", bundle.maps.size >= 25)
    }

    @Test
    fun fastModuleShellEligibilityCommandAndOutputParsing() {
        assertTrue(FastModuleShell.canUseFastShell("hand-monitor", false))
        assertTrue(FastModuleShell.canUseFastShell("hand-monitor,battle-stats,free-camera", false))
        assertFalse(FastModuleShell.canUseFastShell("original-artwork", false))
        assertFalse(FastModuleShell.canUseFastShell("hand-monitor,original-artwork", false))
        assertFalse(FastModuleShell.canUseFastShell("hand-monitor", true))
        assertFalse(FastModuleShell.canUseFastShell("all", false))
        assertFalse(FastModuleShell.canUseFastShell("hand-monitor;rm -rf /", false))

        val cmd = FastModuleShell.buildToggleCommand("com.feimo.astralparty", "hand-monitor,battle-stats", true)
        assertTrue(cmd.contains("/sdcard/Android/data/com.feimo.astralparty/files"))
        assertTrue(cmd.contains("xingshu-module-v1:%s"))
        assertTrue(cmd.contains(FastModuleShell.MARKER_BEGIN))

        val sampleOut = "noise\n${FastModuleShell.MARKER_BEGIN}\n" +
            "E:xingshu.launcher.hand-monitor.module\n" +
            "E:xingshu.launcher.battle-stats.module\n" +
            "D:xingshu.launcher.free-camera.module\n" +
            "${FastModuleShell.MARKER_END}\n"
        val json = FastModuleShell.parseShellOutputToJson(sampleOut)
        assertTrue(json != null)
        val parsed = MiniJson.parseObject(json!!)
        assertEquals(true, parsed["ok"])
        assertEquals(true, parsed["nativeAntiCensorUnchanged"])
        assertEquals(2L, MiniJson.longField(parsed, "activeModuleCount", -1L))
        val mods = MiniJson.objectField(parsed, "officialModules")
        assertEquals("enabled", mods["hand-monitor"])
        assertEquals("disabled", mods["free-camera"])
        assertEquals(null, FastModuleShell.parseShellOutputToJson("incomplete output"))
    }

    @Test
    fun webPortalBootstrapInjectsTokensAndFormatsTimestamp() {
        val html = buildWebPortalBootstrapHtml(
            targetUrl = "https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/account",
            scheme = "dark",
            platformToken = "ptok_abc_123",
            cloudToken = "ctok_xyz_456",
            cloudUid = "1556514",
            bgHex = "#181523",
        )
        assertTrue(html.contains("xingshu.platform.token"))
        assertTrue(html.contains("ptok_abc_123"))
        assertTrue(html.contains("xingshu.web.cloudToken"))
        assertTrue(html.contains("ctok_xyz_456"))
        assertTrue(html.contains("window.location.replace(\"https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/account\")"))

        val formatted = MobileAuthHub.formatObservedAtLocal("2026-12-30T10:40:31.324768+00:00")
        assertTrue("Expected formatted timestamp without T/+00:00, got: $formatted", !formatted.contains("T") && formatted.contains(":"))
    }
}
