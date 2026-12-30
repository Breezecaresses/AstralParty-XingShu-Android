package app.xingshu.installer

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.SocketTimeoutException

/** Where the draft and “我提交的” are kept. */
internal interface FeedbackShelf {
    fun read(key: String): String?
    fun write(key: String, value: String)
}

/**
 * State of the feedback page: the draft, the public list, and what was written on this phone.
 * [background] runs a request off the UI thread and [ui] comes back to it; tests run both in place.
 * [submitting] is the same for sending one, so that it never waits behind a queue of reads.
 */
@Stable
internal class FeedbackDesk(
    private val api: FeedbackApi,
    private val shelf: FeedbackShelf,
    private val background: (() -> Unit) -> Unit,
    private val ui: (() -> Unit) -> Unit,
    private val caller: () -> FeedbackCaller,
    private val versionText: () -> String,
    private val phoneText: () -> String,
    private val submitting: (() -> Unit) -> Unit = background,
    /** Signs out if the given token is still the current one, and shows the text unless it is empty. */
    private val expire: (token: String, said: String) -> Unit = { _, _ -> },
) {
    enum class Pane { WRITE, LIST }
    enum class Lost { FAILED, GONE }

    /** One entry of “我提交的”. Without [item] only what this phone remembers can be shown. */
    data class MineRow(val mine: FeedbackMine, val item: FeedbackItem?, val lost: Lost?)

    var pane by mutableStateOf(Pane.WRITE)
        private set

    // Writing
    private var drafts = readDrafts()
    var draft by mutableStateOf(drafts.current)
        private set
    var checked by mutableStateOf(false)
        private set
    var sending by mutableStateOf(false)
        private set
    var sendError by mutableStateOf("")
        private set
    var sent by mutableStateOf(false)
        private set
    var sentItem by mutableStateOf<FeedbackItem?>(null)
        private set
    /** False until “已提交” was really on screen: the player may have left while it was being sent. */
    private var sentSeen = false
    val alike = mutableStateListOf<FeedbackItem>()

    // Reading
    var filter by mutableStateOf(FeedbackFacts.ALL)
        private set
    var query by mutableStateOf("")
        private set
    val items = mutableStateListOf<FeedbackItem>()
    val counts = mutableStateMapOf<String, Int>()
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var hasMore by mutableStateOf(false)
        private set
    var loadError by mutableStateOf("")
        private set
    var moreError by mutableStateOf("")
        private set
    private var pageNo = 0

    // One of them opened
    var detailId by mutableStateOf<String?>(null)
        private set
    var voting by mutableStateOf<String?>(null)
        private set
    var deleting by mutableStateOf(false)
        private set
    var confirmDelete by mutableStateOf(false)
    var actionError by mutableStateOf("")
        private set
    /** The one an administrator is answering. */
    var handling by mutableStateOf<FeedbackItem?>(null)
        private set
    var handleBusy by mutableStateOf(false)
        private set
    var handleError by mutableStateOf("")
        private set

    // Written on this phone
    private var mine by mutableStateOf<List<FeedbackMine>>(emptyList())
    private var mineOwner by mutableStateOf<String?>(null)
    /** Sent while the account was not known yet, with the token it was sent with; filed as soon as it is. */
    private val unfiled = ArrayList<Pair<String, FeedbackItem>>()
    private val known = mutableStateMapOf<String, FeedbackItem>()
    private val lost = mutableStateMapOf<String, Lost>()

    // Read by the request threads: a request that was overtaken while it waited is not sent at all.
    @Volatile private var listTurn = 0
    @Volatile private var alikeTurn = 0
    @Volatile private var mineTurn = 0
    private var lastNewsCheck = 0L

    /** The token everything on this page was read with. Null before the first look. */
    private var readWith: String? = null
    private var listStale = false
    private var mineStale = false

    val mineRows: List<MineRow> get() = mine.map { MineRow(it, known[it.id], lost[it.id]) }
    val news: Boolean get() = mine.any { it.hasNews }
    val signedIn: Boolean get() = caller().token.isNotBlank()
    /** False while a token is there but its account could not be read, so “我提交的” cannot be told. */
    val ownerKnown: Boolean get() = mineOwner != null

    fun phone(): String = phoneText()
    fun version(): String = versionText()

    // ---- Opening and leaving ----

    /** Without a [seed] the page starts on the player's own ones when there is something new. */
    fun open(seed: FeedbackSeed?, modName: String = "") {
        syncOwner()
        closeDetail()
        handling = null
        if (seed == null && news) {
            filter = FeedbackFacts.MINE
            showList()
            return
        }
        pane = Pane.WRITE
        // Sent after the player had left: say so before showing an empty form.
        if (sent && !sentSeen && seed?.modId.isNullOrBlank()) return
        if (sent) writeAnother()
        val clean = FeedbackFacts.withoutGiven(draft)
        keep(if (seed == null) clean else FeedbackFacts.seeded(clean, seed, modName))
    }

    /** The page was left for another one. What arrives from now on has not been looked at. */
    fun leave() = closeDetail()

    /** One step back inside the page. False when the page itself should close. */
    fun stepBack(): Boolean {
        if (detailId == null) return false
        if (confirmDelete) confirmDelete = false else closeDetail()
        return true
    }

    private fun closeDetail() {
        detailId = null
        confirmDelete = false
        actionError = ""
    }

    /** “写反馈”: an empty form after one was sent, but only once the player saw that it was. */
    fun showWrite() {
        if (sent && sentSeen) writeAnother()
        pane = Pane.WRITE
        closeDetail()
    }

    fun sentShown() {
        sentSeen = true
    }

    fun showList() {
        pane = Pane.LIST
        closeDetail()
        if (filter == FeedbackFacts.MINE) readMine() else reload()
    }

    // ---- Writing ----

    fun edit(change: (FeedbackDraft) -> FeedbackDraft) {
        keep(change(draft))
        sendError = ""
    }

    private fun keep(next: FeedbackDraft) {
        if (next == draft) return
        draft = next
        store(FeedbackFacts.withDraft(drafts, next))
    }

    private fun store(next: FeedbackDrafts) {
        drafts = next
        shelf.write(KEY_DRAFTS, FeedbackFacts.draftsToJson(next))
    }

    private fun readDrafts(): FeedbackDrafts {
        val kept = shelf.read(KEY_DRAFTS)
        if (kept != null) return FeedbackFacts.keptDrafts(kept)
        val old = shelf.read(KEY_OLD_DRAFT).orEmpty()
        if (old.isEmpty()) return FeedbackDrafts()
        return FeedbackFacts.keptOldDraft(old).also {
            shelf.write(KEY_DRAFTS, FeedbackFacts.draftsToJson(it))
            shelf.write(KEY_OLD_DRAFT, "")
        }
    }

    fun troubles(): Map<String, String> = FeedbackFacts.troublesOf(draft, phoneText())

    /** Back to an empty form after one was sent. */
    fun writeAnother() {
        sent = false
        sentItem = null
        checked = false
        sendError = ""
        pane = Pane.WRITE
    }

    fun submit() {
        if (sending) return
        checked = true
        if (troubles().isNotEmpty()) return
        val from = caller()
        val body = draft
        val writer = drafts.last
        val version = versionText()
        val phone = phoneText()
        sending = true
        sendError = ""
        submitting {
            val result = runCatching { api.create(from, body, version, phone) }
            ui {
                sending = false
                // After switching accounts the form may already belong to someone else.
                val ours = caller().token == from.token || (draft.title == body.title && draft.detail == body.detail)
                result.onSuccess { item ->
                    if (!ours) {
                        // Or the writer would find it unsent on coming back.
                        if (drafts.by[writer] == body) store(drafts.copy(by = drafts.by - writer))
                        if (item != null) file(item, from)
                        return@onSuccess
                    }
                    sent = true
                    sentSeen = false
                    sentItem = item
                    checked = false
                    alikeTurn++
                    alike.clear()
                    // The nickname stays, nobody wants to type it twice.
                    keep(FeedbackDraft(name = body.name))
                    if (item != null) file(item, from)
                }.onFailure {
                    // The draft is untouched, so nothing has to be written again.
                    val expired = expired(it, from, "")
                    if (!ours) return@onFailure
                    sendError = when {
                        expired -> "登录已过期，已按没有登录继续，再点一次提交即可。"
                        it is SocketTimeoutException -> "没有等到答复，可能已经提交上了。请先到“大家的反馈”里看一眼，没有再重试。"
                        else -> FeedbackFacts.whyNot(it, "没有提交成功，写的内容还在。请检查网络后重试。")
                    }
                }
            }
        }
    }

    fun openSent() {
        val item = sentItem
        writeAnother()
        filter = FeedbackFacts.MINE
        showList()
        if (item != null) openDetail(item.id)
    }

    /** Looks for similar ones while the title is being written. Silent when it fails. */
    fun lookAlike() {
        val turn = ++alikeTurn
        val words = FeedbackFacts.alikeQueries(draft.title)
        if (words.isEmpty()) {
            alike.clear()
            return
        }
        val from = caller()
        background {
            val result = runCatching {
                words.firstNotNullOfOrNull { word ->
                    if (turn != alikeTurn) return@background
                    api.list(from, query = word, limit = ALIKE_MOST).items.takeIf { it.isNotEmpty() }
                }.orEmpty()
            }
            ui {
                if (turn != alikeTurn || sent) return@ui
                val found = result.getOrElse {
                    expired(it, from)
                    return@ui
                }
                alike.clear()
                alike.addAll(found.take(ALIKE_MOST))
                remember(found)
            }
        }
    }

    // ---- Reading ----

    fun choose(next: String) {
        if (filter == next) return
        filter = next
        if (next == FeedbackFacts.MINE) readMine() else reload()
    }

    /** Only takes the word; the page calls [reload] once typing pauses. */
    fun search(next: String) {
        query = next
    }

    fun reload() {
        val turn = ++listTurn
        val from = caller()
        val status = filter
        val words = query
        listStale = false
        loading = true
        loadingMore = false
        loadError = ""
        moreError = ""
        items.clear()
        hasMore = false
        background {
            if (turn != listTurn) return@background
            val result = runCatching { api.list(from, status = status, query = words) }
            ui {
                if (turn != listTurn) return@ui
                loading = false
                result.onSuccess { take(it) }
                    .onFailure { if (!expired(it, from)) loadError = FeedbackFacts.whyNot(it, "没有读到反馈，请检查网络后重试。") }
            }
        }
    }

    fun loadMore() {
        if (loading || loadingMore || !hasMore) return
        val turn = listTurn
        val from = caller()
        val status = filter
        val words = query
        val next = pageNo + 1
        loadingMore = true
        moreError = ""
        background {
            if (turn != listTurn) return@background
            val result = runCatching { api.list(from, status = status, query = words, page = next) }
            ui {
                if (turn != listTurn) return@ui
                loadingMore = false
                result.onSuccess { take(it) }
                    .onFailure { if (!expired(it, from)) moreError = FeedbackFacts.whyNot(it, "后面的没有读到，请稍后重试。") }
            }
        }
    }

    private fun take(page: FeedbackPage) {
        // New ones push old ones to the next page, so the same one may come twice.
        items.addAll(page.items.filter { item -> items.none { it.id == item.id } })
        counts.clear()
        counts.putAll(page.counts)
        pageNo = page.page
        hasMore = page.hasMore && page.items.isNotEmpty()
        remember(page.items)
    }

    // ---- One of them ----

    fun detail(): FeedbackItem? = detailId?.let { id ->
        items.firstOrNull { it.id == id } ?: known[id] ?: alike.firstOrNull { it.id == id }
    }

    fun openDetail(id: String) {
        closeDetail()
        detailId = id
        // Without its content there was no answer to look at yet; [remember] makes up for it later.
        if (detail() != null || lost[id] == Lost.GONE) saveMine(FeedbackFacts.seenMine(mine, id))
    }

    fun vote(id: String) {
        if (voting != null) return
        val from = caller()
        voting = id
        actionError = ""
        background {
            val result = runCatching { api.vote(from, id) }
            ui {
                if (caller().token != from.token) return@ui
                voting = null
                result.onSuccess { vote -> patch(id) { it.copy(upvotes = vote.upvotes, voted = vote.voted) } }
                    .onFailure { if (!expired(it, from)) actionError = FeedbackFacts.whyNot(it, "操作失败，请稍后重试。") }
            }
        }
    }

    fun delete(id: String) {
        if (deleting) return
        val from = caller()
        deleting = true
        actionError = ""
        background {
            val result = runCatching { api.remove(from, id) }
            ui {
                if (caller().token != from.token) return@ui
                deleting = false
                confirmDelete = false
                result.onSuccess {
                    items.removeAll { it.id == id }
                    alike.removeAll { it.id == id }
                    forget(id)
                    if (detailId == id) closeDetail()
                }.onFailure { if (!expired(it, from)) actionError = FeedbackFacts.whyNot(it, "删除失败，请稍后重试。") }
            }
        }
    }

    fun startHandling(item: FeedbackItem?) {
        if (handleBusy) return
        handling = item
        handleError = ""
    }

    fun saveHandling(status: String, reply: String) {
        val item = handling ?: return
        if (handleBusy) return
        val from = caller()
        handleBusy = true
        handleError = ""
        background {
            val result = runCatching { api.handle(from, item.id, status, reply) }
            ui {
                if (caller().token != from.token) return@ui
                handleBusy = false
                result.onSuccess { done ->
                    patch(item.id) {
                        it.copy(status = done.status, reply = done.reply, repliedBy = done.repliedBy, repliedAt = done.repliedAt)
                    }
                    handling = null
                }.onFailure {
                    if (expired(it, from, "")) {
                        // A guest cannot answer, but what was written must not be lost.
                        handling = item
                        handleError = "登录已过期。请先复制写好的回复，重新登录以后再保存。"
                    } else {
                        handleError = FeedbackFacts.whyNot(it, "没有保存成功，请稍后重试。")
                    }
                }
            }
        }
    }

    private fun patch(id: String, change: (FeedbackItem) -> FeedbackItem) {
        for (list in listOf(items, alike)) {
            val at = list.indexOfFirst { it.id == id }
            if (at >= 0) list[at] = change(list[at])
        }
        known[id]?.let { known[id] = change(it) }
        sentItem?.let { if (it.id == id) sentItem = change(it) }
    }

    // ---- Accounts ----

    /**
     * Loads the list of whoever is signed in now, so nobody sees what someone else wrote or may
     * manage. An account that merely became known keeps everything the player is looking at.
     */
    fun syncOwner() {
        val now = caller()
        if (now.token != readWith) {
            if (readWith != null) clearAll()
            readWith = now.token
        }
        if (now.who != mineOwner) {
            mineOwner = now.who
            mineTurn++
            mineStale = true
            lastNewsCheck = 0L
            lost.clear()
            mine = if (now.who == null) emptyList() else FeedbackFacts.keptMine(shelf.read(KEY_MINE + now.who))
        }
        if (now.who != null && now.who != drafts.last) {
            val before = draft
            store(FeedbackFacts.draftsFor(drafts, now.who))
            draft = drafts.current
            keep(FeedbackFacts.withPlaceOf(draft, before))
            if (draft != before) checked = false
        }
        if (now.who != null && unfiled.isNotEmpty()) {
            val ready = unfiled.filter { it.first == now.token }
            unfiled.removeAll(ready)
            ready.forEach { saveMine(FeedbackFacts.withMine(mine, it.second)) }
        }
    }

    /** Called by the open page whenever the login changes: also reads again what is on screen. */
    fun accountChanged() {
        syncOwner()
        if (pane != Pane.LIST) return
        if (filter == FeedbackFacts.MINE) {
            if (mineStale) readMine()
        } else if (listStale) {
            reload()
        }
    }

    /** The login ran out by itself: the same player goes on writing, now without one. */
    fun loginExpired() {
        if (drafts.last != FeedbackFacts.GUEST && FeedbackFacts.begun(draft)) store(FeedbackFacts.handedToGuest(drafts))
    }

    /** True when [error] says that the login behind [from] is no longer valid. Nothing is sent again. */
    private fun expired(error: Throwable, from: FeedbackCaller, said: String = "登录已过期，已按没有登录继续。"): Boolean {
        if (from.token.isBlank() || error !is PlatformAccountClient.UnauthorizedException) return false
        if (caller().token == from.token) {
            loginExpired()
            expire(from.token, said)
        }
        accountChanged()
        return true
    }

    private fun clearAll() {
        listTurn++
        alikeTurn++
        mineTurn++
        listStale = true
        mineStale = true
        items.clear()
        alike.clear()
        counts.clear()
        known.clear()
        lost.clear()
        pageNo = 0
        loading = false
        loadingMore = false
        hasMore = false
        loadError = ""
        moreError = ""
        sendError = ""
        sent = false
        sentItem = null
        voting = null
        deleting = false
        handling = null
        handleBusy = false
        handleError = ""
        closeDetail()
    }

    // ---- 我提交的 ----

    private fun saveMine(next: List<FeedbackMine>) {
        val who = mineOwner ?: return
        if (next === mine) return
        mine = next
        shelf.write(KEY_MINE + who, FeedbackFacts.mineToJson(next))
    }

    /** Puts one that was sent by [from] on that account's list, whoever is signed in by now. */
    private fun file(item: FeedbackItem, from: FeedbackCaller) {
        syncOwner()
        if (from.token == readWith) known[item.id] = item
        if (from.who != null && from.who != mineOwner) {
            val list = FeedbackFacts.withMine(FeedbackFacts.keptMine(shelf.read(KEY_MINE + from.who)), item)
            shelf.write(KEY_MINE + from.who, FeedbackFacts.mineToJson(list))
            return
        }
        if (mineOwner != null && (from.who != null || from.token == readWith)) saveMine(FeedbackFacts.withMine(mine, item))
        else unfiled.add(from.token to item)
    }

    fun forget(id: String) {
        known.remove(id)
        lost.remove(id)
        if (mine.any { it.id == id }) saveMine(mine.filter { it.id != id })
    }

    private fun remember(read: List<FeedbackItem>) {
        // Every copy on screen, or an answer would count as seen while the old text is shown.
        for (list in listOf(items, alike)) {
            for (item in read) {
                val at = list.indexOfFirst { it.id == item.id }
                if (at >= 0 && list[at] != item) list[at] = item
            }
        }
        val own = read.filter { item -> mine.any { it.id == item.id } }
        for (item in own) {
            known[item.id] = item
            lost.remove(item.id)
        }
        saveMine(FeedbackFacts.mergedMine(mine, own))
        // The one being looked at right now is not news.
        detailId?.let { saveMine(FeedbackFacts.seenMine(mine, it)) }
    }

    /** Reads the current state of everything written here, one by one: the service cannot be asked by id. */
    fun readMine() {
        syncOwner()
        mineStale = false
        val turn = ++mineTurn
        lost.clear()
        val from = caller()
        for (one in mine) askFor(one, from, turn, quiet = false)
    }

    private fun askFor(one: FeedbackMine, from: FeedbackCaller, turn: Int, quiet: Boolean) = background {
        if (turn != mineTurn) return@background
        val result = runCatching { api.list(from, query = one.title, limit = ASK_MOST).items.firstOrNull { it.id == one.id } }
        ui {
            if (turn != mineTurn) return@ui
            val item = result.getOrNull()
            if (item != null) {
                remember(listOf(item))
                return@ui
            }
            val error = result.exceptionOrNull()
            if (error != null && expired(error, from)) return@ui
            if (quiet) return@ui
            lost[one.id] = if (error != null) Lost.FAILED else Lost.GONE
            // Nothing more will come for this one; otherwise the dot would stay on.
            if (error == null && detailId == one.id) saveMine(FeedbackFacts.seenMine(mine, one.id))
        }
    }

    /**
     * Asks whether one of the player's own got an answer. A phone that never wrote anything sends
     * no request at all; coming back to the app asks again only after half an hour.
     */
    fun checkNews(nowMs: Long) {
        syncOwner()
        if (mine.isEmpty()) return
        if (lastNewsCheck != 0L && nowMs - lastNewsCheck < NEWS_PAUSE_MS) return
        lastNewsCheck = nowMs
        val from = caller()
        val turn = mineTurn
        background {
            if (turn != mineTurn) return@background
            val result = runCatching { api.list(from) }
            ui {
                if (turn != mineTurn) return@ui
                val page = result.getOrElse {
                    expired(it, from)
                    return@ui
                }
                remember(page.items)
                FeedbackFacts.leftToAsk(mine, page.items).forEach { askFor(it, from, turn, quiet = true) }
            }
        }
    }

    private companion object {
        const val KEY_DRAFTS = "feedbackDrafts"
        const val KEY_OLD_DRAFT = "feedbackDraft"
        const val KEY_MINE = "feedbackMine."
        const val ALIKE_MOST = 3
        const val ASK_MOST = 10
        const val NEWS_PAUSE_MS = 30 * 60_000L
    }
}
