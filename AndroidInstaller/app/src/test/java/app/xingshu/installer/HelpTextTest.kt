package app.xingshu.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpTextTest {
    @Test
    fun versionTextsFollowTheDesktopLauncher() {
        assertEquals("v0.4.0 / preview9.11 / 游戏 3.4.0 / TapTap", HelpText.versionShort("0.4.0", "preview9.11", "3.4.0", "TapTap / 官服"))
        assertEquals("v0.4.0 / 无插件 / 游戏 3.4.0 / B站", HelpText.versionShort("0.4.0", "", "3.4.0", "B站 (哔哩哔哩)"))
        assertEquals("v0.4.0 / 插件未知", HelpText.versionShort("0.4.0", null, "", ""))
        assertEquals("启动器 0.4.0，插件 r9.05，游戏 3.4.0，TapTap", HelpText.versionLine("0.4.0", "r9.05", "3.4.0", "TapTap / 官服"))
        assertEquals("启动器 0.4.0，插件版本未读到", HelpText.versionLine("0.4.0", null, "", ""))
        assertEquals("启动器 0.4.0，未安装插件", HelpText.versionLine("0.4.0", "", "", ""))
        val long = HelpText.versionShort("0.4.0-preview20261230", "preview9.11-hotfix-20261230", "3.4.0.1234", "TapTap")
        assertTrue(long.length <= HelpText.VERSION_MOST)
        assertEquals("安卓渠道", HelpText.shortChannel("安卓渠道 (com.example.game)"))
    }

    @Test
    fun onlyAVerifiedOriginalGameCountsAsNotInstalled() {
        assertEquals("preview9.11", HelpText.pluginVersion("installed", "1.0.0-android-preview9.11"))
        assertEquals("", HelpText.pluginVersion("vanilla", ""))
        assertEquals("", HelpText.pluginVersion("speed_micro", ""))
        listOf("", "unverified", "version_mismatch", "no_catalog", "conflict", "incompatible").forEach { assertNull(it, HelpText.pluginVersion(it, "")) }
    }

    @Test
    fun phoneTextDoesNotRepeatTheMaker() {
        assertEquals("Xiaomi 23127PN0CC，安卓 15", HelpText.phoneText("Xiaomi", "23127PN0CC", "15"))
        assertEquals("OnePlus 12，安卓 14", HelpText.phoneText("oneplus", "OnePlus 12", "14"))
        assertEquals("", HelpText.phoneText("", "", ""))
    }

    @Test
    fun newerGameComparesNumbersNotLetters() {
        assertTrue(HelpText.newerGame("3.4.0", "3.3.0"))
        assertTrue(HelpText.newerGame("3.10.0", "3.9.0"))
        assertFalse(HelpText.newerGame("3.3.0", "3.3.0"))
        assertFalse(HelpText.newerGame("3.2.9", "3.3.0"))
        assertFalse("多一段的说不准是不是更新", HelpText.newerGame("3.3.0.234", "3.3.0"))
        assertFalse(HelpText.newerGame("", "3.3.0"))
        assertFalse(HelpText.newerGame("3.4.0", ""))
    }

    @Test
    fun updateNoticeStaysSilentUnlessItIsCertain() {
        assertTrue(HelpText.gameAhead("3.4.0", "3.3.0", "remote", "version_mismatch"))
        assertTrue("没有授权也看得到系统里的版本", HelpText.gameAhead("3.4.0", "3.3.0", "remote", "unverified"))
        assertFalse("内置的 3.3.0 不是真的支持到哪一版", HelpText.gameAhead("3.4.0", "3.3.0", "embedded", "version_mismatch"))
        assertFalse("上次存下的可能已经过时", HelpText.gameAhead("3.4.0", "3.3.0", "cache", "version_mismatch"))
        assertFalse("已经跟上", HelpText.gameAhead("3.4.0", "3.4.0", "remote", "installed"))
        assertFalse("游戏比星枢旧", HelpText.gameAhead("3.2.0", "3.3.0", "remote", "version_mismatch"))
        assertFalse("没有读到版本", HelpText.gameAhead("", "3.3.0", "remote", "unverified"))
        assertFalse(HelpText.gameAhead("3.4.0", "3.3.0", "remote", "installed"))
    }

    @Test
    fun tooOldAGameIsJustAsCertain() {
        assertTrue(HelpText.gameBehind("3.2.0", "3.3.0", "remote", "version_mismatch"))
        assertTrue(HelpText.gameBehind("3.2.0", "3.3.0", "remote", "unverified"))
        assertFalse(HelpText.gameBehind("3.2.0", "3.3.0", "cache", "version_mismatch"))
        assertFalse(HelpText.gameBehind("3.4.0", "3.3.0", "remote", "version_mismatch"))
        assertFalse(HelpText.gameBehind("", "3.3.0", "remote", "unverified"))
    }

    @Test
    fun feedbackLinkIgnoresEverythingBehindIt() {
        listOf(
            "xingshu://feedback", "XINGSHU://Feedback/", "xingshu://feedback?mod=x&title=y", " xingshu://feedback#a ", "xingshu://feedback/anything",
        ).forEach { assertTrue(it, HelpText.isFeedbackLink(it)) }
        listOf(
            null, "", "xingshu://feedbacks", "xingshu://mod/feedback", "xingshu://open", "https://feedback", "xingshu-installer://feedback", "feedback", "xingshu:feedback",
        ).forEach { assertFalse(it.toString(), HelpText.isFeedbackLink(it)) }
        assertNull("还是模组页的地址归模组页", AndroidWorkshopClient.parseModDeepLinkRef("xingshu://feedback"))
    }

    @Test
    fun groupsAreTheThreePublicOnes() {
        assertEquals(listOf("1080908767", "1022045661", "540929823"), HelpText.QQ_GROUPS.map { it.number })
    }
}
