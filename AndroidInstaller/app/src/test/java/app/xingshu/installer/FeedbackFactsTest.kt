package app.xingshu.installer

import java.io.IOException
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Expected values follow the website's own tests, so one feedback reads the same everywhere. */
class FeedbackFactsTest {
    private val phone = "Xiaomi 23127PN0CC，安卓 15"
    private val good = FeedbackDraft(kind = "crash", title = "切后台回来窗口错位", detail = "从微信切回游戏后右侧偏移到屏幕外。")

    private fun item(id: String, status: String = "open", repliedAt: Long = 0L, title: String = "第 $id 条") = FeedbackItem(
        id = id, kind = "bug", platform = "android", modId = "", modName = "", appVersion = "", title = title, detail = "说明",
        contact = "", authorName = "", authorUid = 0L, authorOfficial = false, status = status, reply = "", repliedBy = "",
        repliedAt = repliedAt, upvotes = 0, voted = false, createdAt = 100L, canDelete = false, canManage = false,
    )

    @Test
    fun emptyDraftSaysWhatIsMissing() {
        assertEquals(setOf("kind", "title", "detail"), FeedbackFacts.troublesOf(FeedbackDraft()).keys)
        assertEquals(emptyMap<String, String>(), FeedbackFacts.troublesOf(good, phone))
        assertEquals(setOf("title"), FeedbackFacts.troublesOf(good.copy(title = "字".repeat(81))).keys)
        assertEquals(setOf("title"), FeedbackFacts.troublesOf(good.copy(title = " 两字 ")).keys)
        assertEquals(setOf("contact"), FeedbackFacts.troublesOf(good.copy(contact = "1".repeat(65))).keys)
    }

    @Test
    fun phoneLineCountsTowardsTheLimitOnlyWhenItGoesAlong() {
        val most = FeedbackFacts.detailMost(true, phone)
        val full = good.copy(detail = "字".repeat(most))
        assertEquals(emptyMap<String, String>(), FeedbackFacts.troublesOf(full, phone))
        assertEquals(FeedbackFacts.DETAIL_MOST, FeedbackFacts.bodyOf(full, "v1", phone, "g").getValue("detail").toString().length)
        val more = full.copy(detail = full.detail + "多")
        assertEquals("最多 $most 个字。", FeedbackFacts.troublesOf(more, phone)["detail"])
        assertEquals(emptyMap<String, String>(), FeedbackFacts.troublesOf(more.copy(attach = false), phone))
    }

    @Test
    fun bodyCarriesWhatTheServiceExpects() {
        val draft = good.copy(modId = FeedbackFacts.RUNTIME, modName = "星枢插件（游戏里的）", title = " ${good.title} ", contact = " 1 ", name = " 路人 ")
        assertEquals(
            mapOf(
                "kind" to "crash", "platform" to "android", "targetModId" to "system.runtime", "targetModName" to "星枢插件（游戏里的）",
                "appVersion" to "v0.4.0", "title" to good.title, "detail" to "${good.detail}\n\n手机：$phone", "contact" to "1",
                "guestId" to "guest-1", "guestName" to "路人",
            ),
            FeedbackFacts.bodyOf(draft, "v0.4.0", phone, "guest-1"),
        )
        val plain = FeedbackFacts.bodyOf(draft.copy(attach = false), "v0.4.0", phone, "")
        assertEquals("", plain["appVersion"])
        assertEquals(good.detail, plain["detail"])
        assertFalse("登录以后不带游客编号和昵称", plain.containsKey("guestId") || plain.containsKey("guestName"))
        assertEquals(HelpText.VERSION_MOST, FeedbackFacts.bodyOf(draft, "9".repeat(80), "", "").getValue("appVersion").toString().length)
    }

    @Test
    fun kindSuggestsAPlaceUntilOneIsPicked() {
        assertEquals(FeedbackFacts.RUNTIME, FeedbackFacts.withKind(FeedbackDraft(), "crash").modId)
        assertEquals(FeedbackFacts.LAUNCHER, FeedbackFacts.withKind(FeedbackDraft(kind = "crash", modId = FeedbackFacts.RUNTIME), "ux").modId)
        assertEquals("", FeedbackFacts.withKind(FeedbackDraft(kind = "crash", modId = FeedbackFacts.RUNTIME), "bug").modId)
        val picked = FeedbackDraft(modId = "a", modName = "甲", modPicked = true)
        assertEquals(picked.copy(kind = "crash"), FeedbackFacts.withKind(picked, "crash"))
        val given = FeedbackDraft(modId = "a", modName = "甲", modGiven = true)
        assertEquals("带来的也不被种类冲掉", given.copy(kind = "ux"), FeedbackFacts.withKind(given, "ux"))
    }

    @Test
    fun seedFillsOnlyWhatIsEmpty() {
        val seed = FeedbackSeed("crash", FeedbackFacts.LAUNCHER)
        assertEquals(
            FeedbackDraft(kind = "crash", modId = FeedbackFacts.LAUNCHER, modName = "星枢启动器", modGiven = true),
            FeedbackFacts.seeded(FeedbackDraft(), seed, "星枢启动器"),
        )
        val half = FeedbackDraft(kind = "ux", modId = "a", modName = "甲", modPicked = true, title = "写到一半")
        assertEquals(half, FeedbackFacts.seeded(half, seed, "星枢启动器"))
        assertEquals(half, FeedbackFacts.seeded(half, FeedbackSeed(), ""))
        assertEquals("不认识的种类不要", FeedbackDraft(), FeedbackFacts.seeded(FeedbackDraft(), FeedbackSeed("toString"), ""))
    }

    @Test
    fun aPlaceBroughtAlongIsDroppedUnlessSomethingWasWritten() {
        val given = FeedbackDraft(modId = "a", modName = "甲", modGiven = true)
        assertEquals(FeedbackDraft(), FeedbackFacts.withoutGiven(given))
        assertEquals("选过种类的换回它通常的位置", FeedbackFacts.LAUNCHER, FeedbackFacts.withoutGiven(given.copy(kind = "ux")).modId)
        for (kept in listOf(given.copy(title = "写了"), given.copy(detail = "写了"), FeedbackDraft(modId = "a", modName = "甲", modPicked = true))) {
            assertEquals(kept, FeedbackFacts.withoutGiven(kept))
        }
    }

    @Test
    fun aDraftIsOnlyOpenToItsWriter() {
        val drafts = FeedbackFacts.withDraft(FeedbackDrafts("u1"), good)
        val other = FeedbackFacts.draftsFor(drafts, "u2")
        assertEquals(FeedbackDraft(), other.current)
        assertEquals("退出以后也看不到", FeedbackDraft(), FeedbackFacts.draftsFor(drafts, FeedbackFacts.GUEST).current)
        assertEquals("同一个人回来还在", good, FeedbackFacts.draftsFor(other, "u1").current)
    }

    @Test
    fun aGuestDraftGoesToTheFirstToSignIn() {
        val guest = FeedbackFacts.withDraft(FeedbackDrafts(), good)
        val first = FeedbackFacts.draftsFor(guest, "u1")
        assertEquals(good, first.current)
        assertEquals(FeedbackDraft(), FeedbackFacts.draftsFor(first, "u2").current)

        val own = good.copy(title = "自己原来写的")
        val both = FeedbackDrafts(FeedbackFacts.GUEST, mapOf(FeedbackFacts.GUEST to good, "u1" to own))
        val back = FeedbackFacts.draftsFor(both, "u1")
        assertEquals("自己有写到一半的，两份都不动", own, back.current)
        assertEquals(both.by, back.by)

        val named = FeedbackFacts.withDraft(FeedbackDrafts(), FeedbackDraft(name = "路人"))
        assertEquals("只有昵称的不算写过", FeedbackDraft(), FeedbackFacts.draftsFor(named, "u1").current)
    }

    @Test
    fun onlyTheLatestThreeKeepADraft() {
        var drafts = FeedbackDrafts()
        for (who in listOf("u1", "u2", "u3", "u4")) drafts = FeedbackFacts.withDraft(FeedbackFacts.draftsFor(drafts, who), good.copy(title = who))
        assertEquals(listOf("u4", "u3", "u2"), drafts.by.keys.toList())
        drafts = FeedbackFacts.withDraft(FeedbackFacts.draftsFor(drafts, "u2"), good.copy(title = "又写了"))
        assertEquals("刚写过的排前面", listOf("u2", "u4", "u3"), drafts.by.keys.toList())
        drafts = FeedbackFacts.withDraft(FeedbackFacts.draftsFor(drafts, "u5"), FeedbackDraft(name = "路人"))
        assertEquals("只有昵称的不挤掉别人写的", listOf("u2", "u4", "u3"), drafts.by.keys.toList())
        drafts = FeedbackFacts.withDraft(FeedbackFacts.draftsFor(drafts, "u4"), FeedbackDraft())
        assertEquals("空的不留", listOf("u2", "u3"), drafts.by.keys.toList())
    }

    @Test
    fun submitBarStaysOnlyWhereThereIsRoomToWrite() {
        // Portrait, with and without a keyboard.
        assertTrue(FeedbackFacts.barStays(630, typing = false, alike = 3))
        assertTrue(FeedbackFacts.barStays(380, typing = true, alike = 3))
        assertTrue(FeedbackFacts.barStays(234, typing = true, alike = 1))
        // A phone on its side: a keyboard leaves about 80, similar ones fill the rest without one.
        assertFalse(FeedbackFacts.barStays(80, typing = true, alike = 0))
        assertTrue(FeedbackFacts.barStays(224, typing = false, alike = 0))
        assertFalse(FeedbackFacts.barStays(224, typing = false, alike = 3))
    }

    @Test
    fun alikeQueriesMatchTheWebsite() {
        mapOf(
            " 闪退 " to emptyList(),
            " 手牌监视挡住了 " to listOf("手牌监视挡住了"),
            "闪退！打开手牌监视以后，没有报错" to listOf("闪退！打开手牌监视以后，没有报错", "打开手牌监视以后"),
            "手牌监视 挡住了" to listOf("手牌监视 挡住了", "手牌监视"),
            "Hand monitor overlaps, badly" to listOf("Hand monitor overlaps, badly", "Hand monitor overlaps"),
            "闪退。。" to listOf("闪退。。"),
            "？！。…" to listOf("？！。…"),
        ).forEach { (title, words) -> assertEquals(title, words, FeedbackFacts.alikeQueries(title)) }
    }

    @Test
    fun targetsPutTheOnesInUseFirst() {
        val mods = listOf(FeedbackTarget("a", "手牌监视"), FeedbackTarget("b", "Card Art", true), FeedbackTarget("a", "重复"))
        assertEquals(
            listOf("system.launcher", "system.runtime", "system.workshop", "b", "a"),
            FeedbackFacts.targetsFor(mods, " ").map { it.id },
        )
        assertEquals(listOf("b"), FeedbackFacts.targetsFor(mods, "card").map { it.id })
        assertEquals(emptyList<FeedbackTarget>(), FeedbackFacts.targetsFor(mods, "没有"))
    }

    @Test
    fun listPathKeepsOnlyKnownFilters() {
        assertEquals("/api/workshop/feedback?page=1&limit=15", FeedbackFacts.listPath())
        assertEquals("/api/workshop/feedback?page=1&limit=15", FeedbackFacts.listPath(status = FeedbackFacts.MINE))
        assertEquals(
            "/api/workshop/feedback?status=open&q=%E6%89%8B%E7%89%8C%26a&page=2&limit=3&guestId=g1",
            FeedbackFacts.listPath("open", " 手牌&a ", 2, 3, "g1"),
        )
    }

    @Test
    fun parsesAPageAndToleratesOddFields() {
        val page = FeedbackFacts.parsePage(
            MiniJson.parseObject(
                """{"total":21,"page":1,"pageSize":15,"hasMore":true,"counts":{"all":21,"open":4},"items":[
                {"id":"f1","kind":"crash","platform":"pc","targetModName":"手牌监视","title":"标题","detail":"说明","status":"resolved",
                 "adminReply":"已修好","repliedBy":"官方","repliedAt":200,"upvotes":3,"viewerVoted":true,"createdAt":100,"canDelete":true},
                {"id":"f2","title":"乙","status":"没有的"},{"title":"没有编号"},null,7]}""",
            ),
        )
        assertEquals(listOf("f1", "f2"), page.items.map { it.id })
        assertEquals(21, page.counts["all"])
        assertTrue(page.hasMore)
        val first = page.items[0]
        assertEquals(listOf("resolved", "已修好", 3, true, true, false), listOf(first.status, first.reply, first.upvotes, first.voted, first.canDelete, first.canManage))
        assertEquals("open", page.items[1].status)
    }

    @Test
    fun onlyChineseReasonsAreShown() {
        assertEquals("提交太频繁，请稍后再试", FeedbackFacts.whyNot(IOException("提交太频繁，请稍后再试"), "没有成功"))
        assertEquals("没有成功", FeedbackFacts.whyNot(IOException("Unable to resolve host"), "没有成功"))
        assertEquals("没有成功", FeedbackFacts.whyNot(IOException("服务器返回 HTTP 502"), "没有成功"))
        assertEquals("没有成功", FeedbackFacts.whyNot(IOException(), "没有成功"))
    }

    @Test
    fun timeIsWrittenTheWayPeopleSayIt() {
        val now = 1_798_600_000L // 2026-12-30
        fun ago(seconds: Long) = FeedbackFacts.agoOf(seconds, now, ZoneOffset.ofHours(8))
        assertEquals("", ago(0))
        assertEquals("刚刚", ago(now + 30))
        assertEquals("59 分钟前", ago(now - 59 * 60))
        assertEquals("23 小时前", ago(now - 23 * 3600))
        assertEquals("12 月 28 日", ago(now - 2 * 86400))
        assertEquals("2025 年 12 月 30 日", ago(now - 365 * 86400))
    }

    @Test
    fun mineKeepsTrackOfNews() {
        var list = FeedbackFacts.withMine(emptyList(), item("a"))
        assertEquals(listOf(FeedbackMine("a", "第 a 条", 100, "open", 0, "open", 0)), list)
        assertFalse("刚写好的没有新动静", list[0].hasNews)
        list = FeedbackFacts.withMine(list, item("b"))
        assertEquals("同一条不记两遍", listOf("a", "b"), FeedbackFacts.withMine(list, item("a")).map { it.id })
        assertSame("什么都没变，不用再存", list, FeedbackFacts.mergedMine(list, listOf(item("a"), item("别人的", "closed"))))

        val moved = FeedbackFacts.mergedMine(list, listOf(item("a", "investigating"), item("b", repliedAt = 200)))
        assertEquals(listOf(true, true), moved.map { it.hasNews })
        val seen = FeedbackFacts.seenMine(moved, "a")
        assertEquals(listOf("b" to true, "a" to false), seen.map { it.id to it.hasNews })
        assertSame("看过的不用再存", seen, FeedbackFacts.seenMine(seen, "a"))
        val cleared = FeedbackFacts.mergedMine(FeedbackFacts.seenMine(moved, "b"), listOf(item("b")))
        assertFalse("回复撤掉了，不算新回复", cleared[0].hasNews)

        var many = list
        repeat(30) { many = FeedbackFacts.withMine(many, item("$it")) }
        assertEquals(FeedbackFacts.MINE_MOST to "29", many.size to many[0].id)
        assertEquals(
            "已经有结果的不再专门去问",
            listOf("a"),
            FeedbackFacts.leftToAsk(FeedbackFacts.withMine(list, item("c", "closed")), listOf(item("b"))).map { it.id },
        )
    }

    @Test
    fun storedListSurvivesDamage() {
        val list = FeedbackFacts.mergedMine(FeedbackFacts.withMine(emptyList(), item("a")), listOf(item("a", "resolved", 300)))
        assertEquals(list, FeedbackFacts.keptMine(FeedbackFacts.mineToJson(list)))
        for (bad in listOf(null, "", "{", "{}", "\"a\"", "null", """[null, 1, {"id":""}, {"id":"a"}]""")) {
            assertEquals(bad.toString(), emptyList<FeedbackMine>(), FeedbackFacts.keptMine(bad))
        }
        assertEquals(
            listOf(FeedbackMine("a", "甲", 0, "open", 0, "open", 0)),
            FeedbackFacts.keptMine("""[{"id":"a","title":"甲","status":"没有的","at":"昨天"},{"id":"a","title":"乙"}]"""),
        )
    }

    @Test
    fun storedDraftsSurviveDamage() {
        val draft = good.copy(modId = "a", modName = "甲", modPicked = true, detail = "第一行\n\"第二行\"", contact = "1", name = "路人", attach = false, modGiven = true)
        val drafts = FeedbackDrafts("u2", linkedMapOf("u1" to draft, FeedbackFacts.GUEST to good))
        assertEquals(drafts, FeedbackFacts.keptDrafts(FeedbackFacts.draftsToJson(drafts)))
        for (bad in listOf(null, "", "{", "[]", "null", """{"last":"","drafts":"x"}""", """{"drafts":[1,{"title":"没有主人"}]}""")) {
            assertEquals(bad.toString(), FeedbackDrafts(), FeedbackFacts.keptDrafts(bad))
        }
    }

    @Test
    fun theOldSingleDraftIsTakenOver() {
        assertEquals(FeedbackDrafts("u1", mapOf("u1" to FeedbackDraft(kind = "ux", title = "旧的"))), FeedbackFacts.keptOldDraft("""{"kind":"ux","title":"旧的","by":"u1"}"""))
        assertEquals("旧的", FeedbackFacts.keptOldDraft("""{"kind":"没有的","title":"旧的"}""").by.getValue(FeedbackFacts.GUEST).title)
        for (bad in listOf("", "{", "[]", """{"kind":"没有的"}""")) assertEquals(bad, FeedbackDrafts(), FeedbackFacts.keptOldDraft(bad))
    }

    @Test
    fun ownerIsUnknownUntilTheAccountWasRead() {
        assertEquals("guest", FeedbackFacts.whoOf("", null))
        assertNull(FeedbackFacts.whoOf("t", null))
        assertEquals("u1", FeedbackFacts.whoOf("t", "u1"))
    }
}
