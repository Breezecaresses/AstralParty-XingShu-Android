package app.xingshu.installer

import app.xingshu.installer.GameVersionCheck.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameVersionCheckTest {
    private fun channel(pkg: String, version: String, state: String = "installed") =
        ChannelEntry(pkg, pkg, "", version, hasCatalog = true, running = false, installState = state, resolvedRel = "", installedRuntimeVersion = "p", installedSha256 = "s")

    private val channels = listOf(channel("a", "3.3.0"), channel("b", "3.3.0"), channel("c", "3.3.0"))

    @Test
    fun onlyRealChangesAreFound() {
        val system = mapOf("a" to "3.4.0", "b" to "3.3.0")
        assertEquals("读不到的不动", mapOf("a" to "3.4.0"), GameVersionCheck.changed(channels, emptyMap()) { system[it] })
        assertEquals(emptyMap<String, String>(), GameVersionCheck.changed(channels, emptyMap()) { " " })
        assertEquals("写法不同的扫过一次就够", emptyMap<String, String>(), GameVersionCheck.changed(channels, mapOf("a" to "3.4.0")) { system[it] })
        assertEquals("又更新了还要再扫", mapOf("a" to "3.4.0"), GameVersionCheck.changed(channels, mapOf("a" to "3.3.9")) { system[it] })
    }

    @Test
    fun whatHappensNext() {
        val changed = mapOf("a" to "3.4.0")
        assertEquals(Step.NOTHING, GameVersionCheck.stepFor(emptyMap(), authorized = true, busy = false))
        assertEquals(Step.RESCAN, GameVersionCheck.stepFor(changed, authorized = true, busy = false))
        assertEquals(Step.UPDATE_VERSIONS, GameVersionCheck.stepFor(changed, authorized = false, busy = false))
        assertEquals("正忙着，下次再查", Step.NOTHING, GameVersionCheck.stepFor(changed, authorized = true, busy = true))
    }

    @Test
    fun withoutAuthorizationTheOldStateNoLongerCounts() {
        val next = GameVersionCheck.updated(channels, mapOf("a" to "3.4.0"))
        val unknown = channel("a", "3.4.0", "unverified").copy(installedRuntimeVersion = "", installedSha256 = "")
        assertEquals(listOf(unknown, channel("b", "3.3.0"), channel("c", "3.3.0")), next)
        assertNull("版本信息里不能还写着旧插件", HelpText.pluginVersion(next[0].installState, next[0].installedRuntimeVersion))
    }

    @Test
    fun aNewManifestNeedsOneNewScan() {
        val old = CoreRuntimeSpec.embedded()
        fun read(game: String) = CoreRuntimeSpec.parseAndValidate(old.toCanonicalJson().replace("\"gameVersion\":\"${old.gameVersion}\"", "\"gameVersion\":\"$game\""), "remote")
        val new = read("9.9.0")
        val waiting = listOf(channel("a", "9.9.0", "version_mismatch"))
        assertTrue("还没有扫过", GameVersionCheck.outdated(null, old, waiting))
        assertFalse(GameVersionCheck.outdated(old, old, waiting))
        assertFalse("重新下载到同样的内容不用再扫", GameVersionCheck.outdated(old, read(old.gameVersion), waiting))
        assertTrue("星枢跟上了", GameVersionCheck.outdated(old, new, waiting))
        assertTrue("原来能装的也要再看", GameVersionCheck.outdated(old, new, channels))
        assertTrue("版本明明一样却说不同", GameVersionCheck.outdated(new, new, waiting))
        assertFalse("扫过就不再扫", GameVersionCheck.outdated(new, new, listOf(channel("a", "9.9.0", "vanilla"), channel("b", "3.3.0", "version_mismatch"))))
    }
}
