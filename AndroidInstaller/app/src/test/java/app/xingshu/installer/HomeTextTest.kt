package app.xingshu.installer

import app.xingshu.installer.HomeText.Case
import app.xingshu.installer.HomeText.Todo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTextTest {
    private val fine = HomeText.Facts(
        hasGame = true, gameVersion = "3.3.0", installState = "installed", authorized = true, coreGameVersion = "3.3.0", coreSource = "remote",
    )
    private val locked = fine.copy(authorized = false, installState = "unverified")
    private val other = fine.copy(installState = "version_mismatch")

    private fun headline(facts: HomeText.Facts) = HomeText.headline(facts, enabledMods = 2, speedScale = 3.0)
    private fun subline(facts: HomeText.Facts, updates: Int = 0) = HomeText.subline(facts, 42, updates, "preview9.12", "渠道和核心")

    private fun check(facts: HomeText.Facts, case: Case, title: String, vararg todos: Todo) {
        assertEquals(case, HomeText.caseOf(facts))
        assertEquals(title, headline(facts))
        assertEquals(title, todos.toList(), HomeText.todosOf(facts))
    }

    @Test
    fun everyStateHasOneStory() {
        check(HomeText.Facts(hasGame = false), Case.NO_GAME, "先安装《吉星派对》。", Todo.RECHECK, Todo.AUTHORIZE)
        check(HomeText.Facts(hasGame = false, authorized = true), Case.NO_GAME, "先安装《吉星派对》。", Todo.RECHECK)
        check(locked, Case.LOCKED, "可以直接启动原版游戏。", Todo.AUTHORIZE)
        check(fine.copy(installState = "vanilla"), Case.VANILLA, "星枢核心尚未安装。", Todo.INSTALL)
        check(fine, Case.READY, "一切就绪，2 个模组已经待命。")
        check(fine.copy(installState = "upgrade"), Case.UPGRADE, "星枢核心有新版本。", Todo.UPGRADE)
        check(other.copy(gameVersion = "3.4.0"), Case.GAME_AHEAD, "游戏更新到 3.4.0 了，星枢还没有跟上。")
        check(other.copy(gameVersion = "3.2.0"), Case.GAME_BEHIND, "请先更新游戏。")
        check(other.copy(gameVersion = "3.3.0.1"), Case.MISMATCH, "这一版游戏还不能用星枢。")
        for (source in listOf("cache", "embedded")) {
            check(other.copy(gameVersion = "3.4.0", coreSource = source), Case.OFFLINE, "还不能确认游戏版本。", Todo.RECHECK)
            check(other.copy(gameVersion = "3.2.0", coreSource = source), Case.OFFLINE, "还不能确认游戏版本。", Todo.RECHECK)
        }
        check(fine.copy(installState = "conflict"), Case.CONFLICT, "星枢核心尚未安装。", Todo.INSTALL)
        check(fine.copy(installState = "speed_micro", speedOnly = true), Case.SPEED_ONLY, "纯速微引擎已就绪（3.0x）。")
        for (state in listOf("incompatible", "bad_catalog", "no_catalog", "no_bundle")) {
            check(fine.copy(installState = state), Case.NOT_READY, "游戏资源还没有准备好。", Todo.RECHECK)
        }
        check(fine.copy(installState = "unverified"), Case.UNKNOWN, "还没有确认星枢核心的状态。", Todo.RECHECK)
    }

    @Test
    fun sameVersionIsNeverCalledUnsupported() {
        for (source in listOf("remote", "cache", "embedded")) {
            val facts = other.copy(gameVersion = "3.4.0", coreGameVersion = "3.4.0", coreSource = source)
            check(facts, Case.UNKNOWN, "还没有确认星枢核心的状态。", Todo.RECHECK)
            assertFalse(subline(facts).contains("不能安装"))
            assertEquals("模组页也能装", null, HomeText.cannotInstall(facts))
        }
    }

    @Test
    fun withoutAuthorizationAnUnsupportedGameAsksForNothing() {
        // Authorizing would not help before XingShu or the game caught up.
        check(locked.copy(gameVersion = "3.4.0"), Case.GAME_AHEAD, "游戏更新到 3.4.0 了，星枢还没有跟上。")
        check(locked.copy(gameVersion = "3.2.0"), Case.GAME_BEHIND, "请先更新游戏。")
        check(locked.copy(gameVersion = "3.4.0", coreSource = "cache"), Case.LOCKED, "可以直接启动原版游戏。", Todo.AUTHORIZE)
    }

    @Test
    fun runningGameKeepsTheLineAboutTheCore() {
        val behind = other.copy(gameVersion = "3.2.0", running = true)
        assertEquals("游戏正在运行中。", headline(behind))
        assertEquals("星枢支持的是游戏 3.3.0，手机上是 3.2.0。更新游戏以后，才能安装星枢核心。", subline(behind))
        assertEquals("游戏更新到 3.4.0 了，星枢还没有跟上。", headline(other.copy(gameVersion = "3.4.0", running = true)))
    }

    @Test
    fun installingIsOnlyMentionedWhereItWorks() {
        for (facts in listOf(other.copy(gameVersion = "3.4.0"), other.copy(gameVersion = "3.2.0"), other.copy(gameVersion = "3.4.0", coreSource = "cache"), fine.copy(installState = "no_catalog"))) {
            assertFalse(subline(facts).contains("一键装入"))
            assertFalse(Todo.INSTALL in HomeText.todosOf(facts))
            assertEquals("模组有更新时也不盖住", subline(facts), subline(facts, updates = 3))
        }
        assertTrue(subline(fine, updates = 3).contains("3 个"))
        assertEquals("渠道和核心", subline(fine))
        assertTrue("没有连上服务器时不叫人更新游戏", !subline(other.copy(gameVersion = "3.2.0", coreSource = "cache")).contains("更新"))
    }

    @Test
    fun theModsPageAgreesWithTheHomePage() {
        assertEquals("请等待星枢更新，游戏可以照常玩", HomeText.cannotInstall(other.copy(gameVersion = "3.4.0")))
        assertEquals("请先更新游戏", HomeText.cannotInstall(locked.copy(gameVersion = "3.2.0")))
        val states = listOf("vanilla", "conflict", "version_mismatch", "incompatible", "no_catalog")
        for (facts in states.map { fine.copy(gameVersion = "3.4.0", coreSource = "cache", installState = it) }) {
            assertEquals(facts.installState, HomeText.cannotInstall(facts) == null, Todo.INSTALL in HomeText.todosOf(facts))
        }
        assertEquals("没授权时仍可点，点了会先请玩家授权", null, HomeText.cannotInstall(locked))
    }
}
