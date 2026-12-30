package app.xingshu.installer

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page's state against a fake service; nothing here ever reaches the network. */
class FeedbackDeskTest {
    private class FakeApi : FeedbackApi {
        val all = ArrayList<FeedbackItem>()
        val calls = ArrayList<String>()
        val tokens = ArrayList<String>()
        var fail: Exception? = null

        private fun call(name: String) {
            calls.add(name)
            fail?.let { throw it }
        }

        override fun list(caller: FeedbackCaller, status: String, query: String, page: Int, limit: Int): FeedbackPage {
            call("list")
            val found = all.filter { (status == FeedbackFacts.ALL || status.isEmpty() || it.status == status) && it.title.contains(query) }
            val from = (page - 1) * limit
            return FeedbackPage(found.drop(from).take(limit), found.size, mapOf("all" to all.size), page, found.size > from + limit)
        }

        override fun create(caller: FeedbackCaller, draft: FeedbackDraft, version: String, phone: String): FeedbackItem {
            tokens.add(caller.token)
            call("create")
            return item("new${all.size}", draft.title).also { all.add(0, it) }
        }

        override fun vote(caller: FeedbackCaller, id: String): FeedbackVote {
            call("vote")
            return FeedbackVote(1, true)
        }

        override fun remove(caller: FeedbackCaller, id: String) {
            call("remove")
            all.removeAll { it.id == id }
        }

        override fun handle(caller: FeedbackCaller, id: String, status: String, reply: String): FeedbackHandled {
            call("handle")
            return FeedbackHandled(status, reply, "官方", 500)
        }
    }

    private companion object {
        fun item(id: String, title: String = "第 $id 条", status: String = "open", repliedAt: Long = 0L) = FeedbackItem(
            id = id, kind = "bug", platform = "android", modId = "", modName = "", appVersion = "", title = title, detail = "说明",
            contact = "", authorName = "", authorUid = 0L, authorOfficial = false, status = status, reply = "", repliedBy = "",
            repliedAt = repliedAt, upvotes = 0, voted = false, createdAt = 100L, canDelete = true, canManage = false,
        )
    }

    private val api = FakeApi()
    private val stored = HashMap<String, String>()
    private var caller = FeedbackCaller("", "g1", "guest")
    private val waiting = ArrayDeque<() -> Unit>()
    private var hold = false
    private val said = ArrayList<String>()
    private val expired = PlatformAccountClient.UnauthorizedException("会话已失效")

    private fun signIn(id: String?, token: String = "t-$id") {
        caller = FeedbackCaller(token, "g1", FeedbackFacts.whoOf(token, id))
    }

    private fun signOut() {
        caller = FeedbackCaller("", "g1", FeedbackFacts.GUEST)
    }

    private fun desk() = FeedbackDesk(
        api = api,
        shelf = object : FeedbackShelf {
            override fun read(key: String) = stored[key]
            override fun write(key: String, value: String) {
                stored[key] = value
            }
        },
        background = { task -> if (hold) waiting.add(task) else task() },
        ui = { it() },
        caller = { caller },
        versionText = { "v0.4.0" },
        phoneText = { "手机，安卓 15" },
        expire = { token, text ->
            if (caller.token == token) {
                signOut()
                if (text.isNotEmpty()) said.add(text)
            }
        },
    )

    private fun FeedbackDesk.fill(title: String = "手牌监视挡住了按钮") = edit {
        it.copy(kind = "bug", title = title, detail = "进游戏打开以后就一直挡着。", name = "路人")
    }

    @Test
    fun draftIsKeptWhenLeavingHalfway() {
        desk().fill()
        assertEquals("手牌监视挡住了按钮", desk().draft.title)
    }

    @Test
    fun unfinishedOneIsNotSent() {
        val desk = desk()
        desk.submit()
        assertTrue(desk.checked)
        assertEquals(emptyList<String>(), api.calls)
    }

    @Test
    fun failedSubmitKeepsEveryWord() {
        val desk = desk().apply { fill() }
        val before = desk.draft
        api.fail = IOException("Unable to resolve host")
        desk.submit()
        assertEquals("没有提交成功，写的内容还在。请检查网络后重试。", desk.sendError)
        assertEquals(before, desk.draft)
        assertEquals(before, desk().draft)
        assertFalse(desk.sent || desk.sending)
    }

    @Test
    fun sentOneIsFiledAndCanBeOpened() {
        val desk = desk().apply { fill() }
        desk.submit()
        assertTrue(desk.sent)
        assertEquals(FeedbackDraft(name = "路人"), desk.draft)
        assertFalse(desk.news)
        desk.openSent()
        assertEquals(FeedbackDesk.Pane.LIST to FeedbackFacts.MINE, desk.pane to desk.filter)
        assertEquals("手牌监视挡住了按钮", desk.detail()?.title)
        assertTrue(desk.stepBack())
        assertFalse(desk.stepBack())
        assertEquals("换一次启动也还在", listOf("new0"), desk().apply { syncOwner() }.mineRows.map { it.mine.id })
    }

    @Test
    fun doubleTapSendsOnce() {
        val desk = desk().apply { fill() }
        hold = true
        desk.submit()
        desk.submit()
        assertTrue(desk.sending)
        assertEquals(1, waiting.size)
        waiting.removeFirst()()
        assertEquals(listOf("create"), api.calls)
    }

    @Test
    fun phoneThatNeverWroteAsksNothing() {
        val desk = desk()
        desk.checkNews(1_000L)
        assertEquals(emptyList<String>(), api.calls)
    }

    @Test
    fun answerShowsAsNewsUntilItIsOpened() {
        val desk = desk().apply {
            fill()
            submit()
        }
        api.all[0] = api.all[0].copy(status = "resolved", reply = "已修好", repliedAt = 300)
        api.calls.clear()
        desk.checkNews(1_000L)
        assertTrue(desk.news)
        desk.checkNews(60_000L)
        assertEquals("半小时内不再问", listOf("list"), api.calls)

        desk.writeAnother()
        desk.open(null)
        assertEquals("有新进展时先看自己的", FeedbackFacts.MINE, desk.filter)
        desk.openDetail("new0")
        assertFalse(desk.news)
        assertEquals("已修好", desk.detail()?.reply)
        assertFalse(desk().apply { syncOwner() }.news)
    }

    @Test
    fun oneThatCannotBeReadSaysWhy() {
        val desk = desk().apply {
            fill()
            submit()
        }
        val again = desk()
        api.fail = IOException("timeout")
        again.readMine()
        // Nothing read yet in this run, only what the phone remembers.
        assertEquals(FeedbackDesk.Lost.FAILED, again.mineRows.single().lost)
        api.fail = null
        api.all.clear()
        again.readMine()
        assertEquals(FeedbackDesk.Lost.GONE, again.mineRows.single().lost)
        again.forget("new0")
        assertTrue(again.mineRows.isEmpty() && desk().apply { syncOwner() }.mineRows.isEmpty())
        assertEquals(1, desk.mineRows.size)
    }

    @Test
    fun accountsDoNotSeeEachOthers() {
        val desk = desk().apply {
            fill()
            submit()
        }
        caller = FeedbackCaller("t", "g1", "u1")
        desk.syncOwner()
        assertTrue(desk.mineRows.isEmpty())
        caller = FeedbackCaller("", "g1", "guest")
        desk.syncOwner()
        assertEquals(1, desk.mineRows.size)
    }

    @Test
    fun sentBeforeTheAccountIsKnownIsFiledLater() {
        caller = FeedbackCaller("t", "g1", null)
        val desk = desk().apply {
            fill()
            submit()
        }
        assertTrue(desk.sent && desk.mineRows.isEmpty())
        caller = FeedbackCaller("t", "g1", "u1")
        desk.syncOwner()
        assertEquals(listOf("new0"), desk.mineRows.map { it.mine.id })
    }

    @Test
    fun listLoadsPageByPageWithoutRepeats() {
        repeat(20) { api.all.add(item("i$it")) }
        val desk = desk().apply { showList() }
        assertEquals(15 to true, desk.items.size to desk.hasMore)
        api.all.add(0, item("刚写的"))
        desk.loadMore()
        assertEquals(20, desk.items.size)
        assertEquals(20, desk.items.map { it.id }.toSet().size)
        assertFalse(desk.hasMore)
    }

    @Test
    fun lateAnswerOfAnOldFilterIsDropped() {
        api.all.add(item("a"))
        api.all.add(item("b", status = "closed"))
        val desk = desk()
        hold = true
        desk.showList()
        desk.choose("closed")
        val old = waiting.removeFirst()
        waiting.removeFirst()()
        old()
        assertEquals(listOf("b"), desk.items.map { it.id })
        assertFalse(desk.loading)
    }

    @Test
    fun failedReadCanBeRetried() {
        api.all.add(item("a"))
        api.fail = IOException("timeout")
        val desk = desk().apply { showList() }
        assertEquals("没有读到反馈，请检查网络后重试。", desk.loadError)
        api.fail = null
        desk.reload()
        assertEquals("" to 1, desk.loadError to desk.items.size)
    }

    @Test
    fun meTooDeleteAndReplyUpdateWhatIsShown() {
        api.all.add(item("a"))
        val desk = desk().apply {
            showList()
            openDetail("a")
        }
        desk.vote("a")
        assertEquals(1 to true, desk.detail()?.upvotes to desk.detail()?.voted)
        desk.startHandling(desk.detail())
        desk.saveHandling("resolved", "已修好")
        assertEquals("resolved" to "已修好", desk.detail()?.status to desk.detail()?.reply)
        assertNull(desk.handling)
        api.fail = IOException("没有权限")
        desk.delete("a")
        assertEquals("没有权限", desk.actionError)
        api.fail = null
        desk.delete("a")
        assertTrue(desk.items.isEmpty())
        assertNull(desk.detailId)
    }

    @Test
    fun similarOnesDisappearWithTheTitle() {
        api.all.add(item("a", "手牌监视挡住了按钮"))
        val desk = desk().apply { fill("手牌监视挡住") }
        desk.lookAlike()
        assertEquals(listOf("a"), desk.alike.map { it.id })
        desk.edit { it.copy(title = "") }
        desk.lookAlike()
        assertTrue(desk.alike.isEmpty())
    }

    @Test
    fun answerIsShownEvenWhenTheOldListIsStillLoaded() {
        val desk = desk().apply {
            fill()
            submit()
            showList()
        }
        api.all[0] = api.all[0].copy(status = "resolved", reply = "已修好", repliedAt = 300)
        desk.choose(FeedbackFacts.MINE)
        assertTrue(desk.news)
        desk.openDetail("new0")
        assertEquals("已修好", desk.detail()?.reply)
        assertEquals("清单上那一行也换新", "resolved", desk.items.single().status)
        assertFalse(desk.news)
    }

    @Test
    fun sentOneCanBeOpenedBeforeTheAccountIsKnown() {
        signIn(null, "t")
        val desk = desk().apply {
            open(null)
            fill()
            submit()
            openSent()
        }
        assertEquals("手牌监视挡住了按钮", desk.detail()?.title)
        assertFalse(desk.ownerKnown)
        signIn("u1", "t")
        desk.accountChanged()
        assertTrue(desk.ownerKnown)
        assertEquals("账号只是读到了，正看着的不收起", "new0", desk.detailId)
        assertEquals(listOf("new0"), desk.mineRows.map { it.mine.id })
    }

    @Test
    fun sentWithOneLoginIsNeverFiledUnderAnother() {
        signIn(null, "t")
        val desk = desk().apply {
            open(null)
            fill()
            submit()
        }
        signOut()
        desk.accountChanged()
        assertTrue(desk.mineRows.isEmpty())
        signIn("u2")
        desk.accountChanged()
        assertTrue(desk.mineRows.isEmpty())
        signIn("u1", "t")
        desk.accountChanged()
        assertEquals(1, desk.mineRows.size)
    }

    @Test
    fun sentWhileSwitchingAccountsGoesToTheSender() {
        signIn("u1")
        val desk = desk().apply {
            open(null)
            fill()
        }
        hold = true
        desk.submit()
        signIn("u2")
        desk.accountChanged()
        desk.edit { it.copy(title = "乙写的标题") }
        waiting.removeFirst()()
        assertFalse(desk.sending || desk.sent)
        assertEquals("乙写到一半的不能没了", "乙写的标题", desk.draft.title)
        assertTrue(desk.mineRows.isEmpty())
        signIn("u1")
        desk.accountChanged()
        assertEquals(1, desk.mineRows.size)
    }

    @Test
    fun expiredLoginLetsThePlayerSendAgainWithoutOne() {
        signIn("u1")
        val desk = desk().apply {
            open(null)
            fill()
        }
        api.fail = expired
        desk.submit()
        assertEquals("登录已过期，已按没有登录继续，再点一次提交即可。", desk.sendError)
        assertEquals("不自动重发", listOf("t-u1"), api.tokens)
        assertEquals("手牌监视挡住了按钮", desk.draft.title)
        assertEquals(emptyList<String>(), said)
        desk.open(null)
        assertEquals("重新打开也还在", "手牌监视挡住了按钮", desk.draft.title)
        api.fail = null
        desk.submit()
        assertTrue(desk.sent)
        assertEquals(listOf("t-u1", ""), api.tokens)
    }

    @Test
    fun otherRequestsNoticeAnExpiredLoginToo() {
        api.all.add(item("a"))
        for (ask in listOf<(FeedbackDesk) -> Unit>({ it.reload() }, { it.vote("a") }, { it.delete("a") })) {
            signIn("u1")
            said.clear()
            val desk = desk().apply {
                open(null)
                showList()
                openDetail("a")
            }
            hold = true
            api.fail = expired
            ask(desk)
            waiting.removeFirst()()
            api.fail = null
            assertEquals("", caller.token)
            assertEquals(listOf("登录已过期，已按没有登录继续。"), said)
            assertEquals("换成没有登录的样子再读一次", 1, waiting.size)
            waiting.removeFirst()()
            assertEquals(listOf("a"), desk.items.map { it.id })
            hold = false
        }
    }

    @Test
    fun onlyAnExpiredLoginSignsOut() {
        signIn("u1")
        val desk = desk().apply {
            open(null)
            fill()
        }
        api.fail = IOException("没有权限")
        desk.submit()
        assertEquals("t-u1" to "没有权限", caller.token to desk.sendError)
        signOut()
        api.fail = expired
        desk.submit()
        assertEquals("没登录时谈不上过期", "会话已失效", desk.sendError)
    }

    @Test
    fun oldLoginExpiringDoesNotSignOutTheNewOne() {
        signIn("u1")
        val desk = desk().apply { open(null) }
        hold = true
        desk.showList()
        signIn("u2")
        api.fail = expired
        waiting.removeFirst()()
        assertEquals("t-u2", caller.token)
    }

    @Test
    fun answerOfAnAdministratorSurvivesAnExpiredLogin() {
        api.all.add(item("a").copy(canManage = true))
        signIn("admin")
        val desk = desk().apply {
            open(null)
            showList()
            startHandling(items[0])
        }
        api.fail = expired
        desk.saveHandling("resolved", "写了很久的回复")
        assertEquals("a", desk.handling?.id)
        assertEquals("登录已过期。请先复制写好的回复，重新登录以后再保存。", desk.handleError)
        assertFalse(desk.handleBusy)
    }

    @Test
    fun switchingAccountsClearsWhatTheOtherOneSaw() {
        api.all.add(item("a").copy(contact = "10001", canManage = true))
        signIn("admin")
        val desk = desk().apply {
            open(null)
            fill()
            lookAlike()
            showList()
            openDetail("a")
            startHandling(detail())
        }
        hold = true
        desk.reload()
        val late = waiting.removeFirst()
        api.all[0] = item("a")
        signOut()
        desk.accountChanged()
        assertNull(desk.detailId)
        assertNull(desk.handling)
        assertTrue(desk.items.isEmpty() && desk.alike.isEmpty() && desk.counts.isEmpty())
        val asked = api.calls.size
        late()
        assertEquals("过期的读取不再发出去", asked, api.calls.size)
        waiting.removeFirst()()
        assertEquals("按现在的账号重新读", listOf("" to false), desk.items.map { it.contact to it.canManage })
    }

    @Test
    fun placeFromTheGameLastsForOneVisit() {
        val seed = FeedbackSeed(modId = FeedbackFacts.RUNTIME)
        desk().open(seed, "星枢插件（游戏里的）")
        val again = desk().apply { open(FeedbackSeed()) }
        assertEquals("", again.draft.modId)
        again.edit { FeedbackFacts.withKind(it, "ux") }
        assertEquals(FeedbackFacts.LAUNCHER, again.draft.modId)

        val writing = desk().apply { open(seed, "星枢插件（游戏里的）") }
        writing.edit { it.copy(title = "写了标题") }
        assertEquals("写了字的留着", FeedbackFacts.RUNTIME, desk().apply { open(null) }.draft.modId)
    }

    @Test
    fun answerThatCouldNotBeReadStaysNews() {
        desk().apply {
            fill()
            submit()
        }
        api.all[0] = api.all[0].copy(reply = "已修好", repliedAt = 300)
        desk().checkNews(1_000L)
        val desk = desk().apply { syncOwner() }
        assertTrue(desk.news)
        api.fail = IOException("timeout")
        desk.open(null)
        desk.openDetail("new0")
        assertTrue("没看到内容不算看过", desk.news)
        api.fail = null
        desk.readMine()
        assertEquals("已修好", desk.detail()?.reply)
        assertFalse(desk.news)
    }

    @Test
    fun deletedOneDoesNotKeepTheDotOn() {
        desk().apply {
            fill()
            submit()
        }
        api.all[0] = api.all[0].copy(status = "closed")
        desk().checkNews(1_000L)
        api.all.clear()
        val desk = desk()
        hold = true
        desk.open(null)
        desk.openDetail("new0")
        assertTrue(desk.news)
        waiting.removeFirst()()
        assertEquals(FeedbackDesk.Lost.GONE, desk.mineRows.single().lost)
        assertFalse(desk.news)
    }

    @Test
    fun leavingThePageMeansNotLookingAnyMore() {
        val desk = desk().apply {
            fill()
            submit()
            openSent()
            leave()
        }
        api.all[0] = api.all[0].copy(reply = "已修好", repliedAt = 300)
        desk.checkNews(1_000L)
        assertTrue(desk.news)
    }

    @Test
    fun unfinishedDraftIsNotLeftToAnotherAccount() {
        signIn("u1")
        desk().apply {
            open(null)
            fill()
            edit { it.copy(contact = "10001") }
        }
        signIn(null, "t-u1")
        assertEquals("账号还没有读到时不清", "10001", desk().apply { open(null) }.draft.contact)
        signIn("u2")
        assertEquals(FeedbackDraft(), desk().apply { open(null) }.draft)

        signOut()
        desk().apply {
            open(null)
            fill()
        }
        signIn("u2")
        assertEquals("没登录写的可以接着写", "手牌监视挡住了按钮", desk().apply { open(null) }.draft.title)
    }

    @Test
    fun signingOutKeepsTheDraftForItsWriter() {
        signIn("u1")
        val desk = desk().apply {
            open(null)
            fill()
            edit { it.copy(contact = "10001") }
        }
        signOut()
        desk.accountChanged()
        assertEquals(FeedbackDraft(), desk.draft)
        desk.fill("没登录写的")
        signIn("u2")
        desk.accountChanged()
        assertEquals("第一个登录的接着写", "没登录写的", desk.draft.title)
        signOut()
        desk.accountChanged()
        assertEquals(FeedbackDraft(), desk.draft)
        signIn("u1")
        desk.accountChanged()
        assertEquals("手牌监视挡住了按钮" to "10001", desk.draft.title to desk.draft.contact)
        assertEquals("换一次启动也还在", desk.draft, desk().draft)
    }

    @Test
    fun oldFormatIsReadOnce() {
        stored["feedbackDraft"] = """{"kind":"ux","title":"旧版写的","by":"u1"}"""
        signIn("u2")
        val desk = desk().apply { open(null) }
        assertEquals(FeedbackDraft(), desk.draft)
        signIn("u1")
        desk.accountChanged()
        assertEquals("旧版写的", desk.draft.title)
        assertEquals("", stored["feedbackDraft"])
        assertEquals("旧版写的", desk().draft.title)
    }

    @Test
    fun sentWhileSigningOutIsNotLeftAsADraft() {
        signIn("u1")
        val desk = desk().apply {
            open(null)
            fill()
        }
        hold = true
        desk.submit()
        signOut()
        desk.accountChanged()
        waiting.removeFirst()()
        signIn("u1")
        desk.accountChanged()
        assertEquals("已经提交上的不能再当成没写完", FeedbackDraft(), desk.draft)
    }

    @Test
    fun loginRunningOutWithoutThePageKeepsTheDraft() {
        signIn("u1")
        desk().apply {
            open(null)
            fill()
        }
        val desk = desk()
        desk.loginExpired()
        desk.loginExpired()
        signOut()
        desk.syncOwner()
        assertEquals("手牌监视挡住了按钮", desk.draft.title)
    }

    @Test
    fun answersAreLookedForOnceTheAccountIsKnown() {
        signIn("u1")
        desk().apply {
            open(null)
            fill()
            submit()
        }
        api.all[0] = api.all[0].copy(reply = "已修好", repliedAt = 300)
        api.calls.clear()
        signIn(null, "t-u1")
        val desk = desk()
        desk.checkNews(1_000L)
        assertEquals("还不知道是谁", emptyList<String>(), api.calls)
        signIn("u1")
        desk.syncOwner()
        desk.checkNews(2_000L)
        assertTrue(desk.news)
        repeat(3) {
            desk.syncOwner()
            desk.checkNews(60_000L)
        }
        assertEquals("同一个人半小时内只问一次", listOf("list"), api.calls)
        signOut()
        desk.syncOwner()
        assertFalse("退出以后不再亮着", desk.news)
    }

    @Test
    fun theNextAccountDoesNotWaitForTheOneBefore() {
        val desk = desk()
        for (who in listOf("u1", "u2")) {
            signIn(who)
            desk.open(null)
            desk.fill()
            desk.submit()
        }
        api.calls.clear()
        desk.checkNews(1_000L)
        signIn("u1")
        desk.syncOwner()
        desk.checkNews(60_000L)
        assertEquals(listOf("list", "list"), api.calls)
    }

    @Test
    fun expiredLoginDoesNotAskForNewsInCircles() {
        signIn("u1")
        val desk = desk().apply {
            open(null)
            fill()
            submit()
        }
        api.calls.clear()
        api.fail = expired
        repeat(3) { desk.checkNews(1_000L + it) }
        assertEquals("" to listOf("list"), caller.token to api.calls)
    }

    @Test
    fun sentIsShownToThoseWhoLeftMeanwhile() {
        val desk = desk().apply {
            open(null)
            fill()
        }
        hold = true
        desk.submit()
        desk.leave()
        waiting.removeFirst()()
        desk.open(null)
        assertTrue("重新打开先说已提交", desk.sent)
        desk.showList()
        desk.showWrite()
        assertTrue(desk.sent)
        desk.sentShown()
        desk.showWrite()
        assertFalse("看过以后才是空表", desk.sent)
    }

    @Test
    fun timeoutDoesNotClaimThatNothingWasSent() {
        val desk = desk().apply { fill() }
        api.fail = java.net.SocketTimeoutException("Read timed out")
        desk.submit()
        assertEquals("没有等到答复，可能已经提交上了。请先到“大家的反馈”里看一眼，没有再重试。", desk.sendError)
        assertEquals("手牌监视挡住了按钮", desk.draft.title)
    }

    @Test
    fun overtakenReadsAreNotSentAtAll() {
        val desk = desk().apply { fill() }
        hold = true
        repeat(3) { desk.lookAlike() }
        desk.showList()
        desk.choose("closed")
        desk.search("乙")
        desk.reload()
        while (waiting.isNotEmpty()) waiting.removeFirst()()
        assertEquals("一次找相似的，一次读清单", listOf("list", "list"), api.calls)
    }

    @Test
    fun aBareKindDoesNotHideWhatWasTyped() {
        val d = desk()
        signIn("u1"); d.open(null); d.edit { FeedbackFacts.withKind(it, "bug") }
        signOut(); d.accountChanged(); d.open(null); d.fill("没登录时写的")
        signIn("u1"); d.accountChanged()
        assertEquals("没登录时写的", d.draft.title)
        signIn("u2"); d.accountChanged()
        assertEquals("已经归 u1 了", "", d.draft.title)
    }

    @Test
    fun runningOutKeepsWhatWasTypedWithoutSigningIn() {
        val typed = FeedbackDraft(kind = "bug", title = "没登录时写的")
        val drafts = FeedbackDrafts("u1", mapOf("u1" to FeedbackDraft(kind = "ux"), FeedbackFacts.GUEST to typed))
        assertEquals(typed, FeedbackFacts.handedToGuest(drafts).current)
    }

    @Test
    fun thePlaceFromTheGameSurvivesTheAccount() {
        val seed = FeedbackSeed(modId = FeedbackFacts.RUNTIME)
        val guest = desk()
        guest.open(seed, "插件")
        signIn("u1"); guest.accountChanged()
        assertEquals("登录以后", FeedbackFacts.RUNTIME, guest.draft.modId)

        stored.clear(); signIn(null, "t-u1")
        val late = desk()
        late.open(seed, "插件")
        signIn("u1"); late.syncOwner()
        assertEquals("账号后来才读到", FeedbackFacts.RUNTIME, late.draft.modId)
        late.loginExpired(); signOut(); late.syncOwner()
        assertEquals("登录过期以后", FeedbackFacts.RUNTIME, late.draft.modId)
        late.open(null)
        assertEquals("下次正常打开就不带了", "", late.draft.modId)
    }
}
