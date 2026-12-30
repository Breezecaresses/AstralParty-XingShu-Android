package app.xingshu.installer

import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId

/** What is already known when the feedback page is opened: only the kind and the place of the problem. */
data class FeedbackSeed(val kind: String = "", val modId: String = "")

data class FeedbackItem(
    val id: String,
    val kind: String,
    val platform: String,
    val modId: String,
    val modName: String,
    val appVersion: String,
    val title: String,
    val detail: String,
    val contact: String,
    val authorName: String,
    val authorUid: Long,
    val authorOfficial: Boolean,
    val status: String,
    val reply: String,
    val repliedBy: String,
    val repliedAt: Long,
    val upvotes: Int,
    val voted: Boolean,
    val createdAt: Long,
    val canDelete: Boolean,
    /** Only true for an administrator; the service decides by the token. */
    val canManage: Boolean,
)

data class FeedbackPage(
    val items: List<FeedbackItem>,
    val total: Int,
    val counts: Map<String, Int>,
    val page: Int,
    val hasMore: Boolean,
)

/** Something that can be picked for “哪个模组”. */
data class FeedbackTarget(val id: String, val name: String, val enabled: Boolean = false)

data class FeedbackDraft(
    val kind: String = "",
    val modId: String = "",
    val modName: String = "",
    /** Set once the player chose the place themselves; the kind no longer changes it then. */
    val modPicked: Boolean = false,
    /** The place came along with a link. It holds for that visit only, unless something gets written. */
    val modGiven: Boolean = false,
    val title: String = "",
    val detail: String = "",
    val contact: String = "",
    val name: String = "",
    val attach: Boolean = true,
)

/**
 * Half-written ones by account, the one written last first. [last] is whose is open. It is stored as
 * well: until the account behind a token was read, nothing else tells whose turn it is.
 */
data class FeedbackDrafts(val last: String = FeedbackFacts.GUEST, val by: Map<String, FeedbackDraft> = emptyMap()) {
    val current: FeedbackDraft get() = by[last] ?: FeedbackDraft()
}

/**
 * One feedback written on this phone. [status] and [repliedAt] are what was read last, the `seen`
 * ones are what the player looked at last. The service has no "written by me" query.
 */
data class FeedbackMine(
    val id: String,
    val title: String,
    val at: Long,
    val status: String,
    val repliedAt: Long,
    val seenStatus: String,
    val seenReply: Long,
) {
    /** An official reply or a new status the player has not looked at yet. */
    val hasNews: Boolean get() = status != seenStatus || repliedAt > seenReply
}

/** Rules, wording and parsing of the feedback page. Same limits and names as the website. */
internal object FeedbackFacts {
    const val PATH = "/api/workshop/feedback"
    const val PAGE_SIZE = 15
    const val MINE_MOST = 20
    const val DRAFTS_MOST = 3

    const val TITLE_LEAST = 3
    const val TITLE_MOST = 80
    const val DETAIL_LEAST = 6
    const val DETAIL_MOST = 1500
    const val CONTACT_MOST = 64
    const val NAME_MOST = 24

    /** Owner of everything written without signing in. */
    const val GUEST = "guest"

    const val LAUNCHER = "system.launcher"
    const val RUNTIME = "system.runtime"

    data class Kind(val id: String, val name: String, val hint: String)

    /** Names follow the website; the second line is only there to help choosing. */
    val KINDS = listOf(
        Kind("bug", "功能异常", "没有反应、显示不对"),
        Kind("crash", "闪退报错", "闪退、卡住、弹出报错"),
        Kind("compat", "不兼容", "更新以后不能用"),
        Kind("ux", "使用不便", "不好点、看不清、挡住了"),
        Kind("other", "其他", "上面都不是"),
    )

    val STATUSES = listOf("open" to "待处理", "investigating" to "排查中", "resolved" to "已修复", "closed" to "已关闭")

    /** Filters of “大家的反馈”. “我提交的” only knows what was written on this phone. */
    const val ALL = "all"
    const val MINE = "mine"
    val FILTERS = listOf(ALL to "全部", MINE to "我提交的") + STATUSES

    val SYSTEM_TARGETS = listOf(
        FeedbackTarget(LAUNCHER, "星枢启动器"),
        FeedbackTarget(RUNTIME, "星枢插件（游戏里的）"),
        FeedbackTarget("system.workshop", "星枢网页"),
    )

    fun kindName(id: String): String = KINDS.firstOrNull { it.id == id }?.name ?: "其他"
    fun statusName(id: String): String = STATUSES.firstOrNull { it.first == id }?.second ?: "待处理"
    fun platformName(id: String): String = when (id) {
        "pc" -> "电脑"
        "android" -> "安卓手机"
        "web" -> "网页"
        "both" -> "电脑和手机"
        else -> ""
    }

    // ---- Writing ----

    /** Where a problem of this kind usually sits. Empty means not sure, which the player can leave as is. */
    fun usualTarget(kind: String): FeedbackTarget? = when (kind) {
        "crash", "compat" -> SYSTEM_TARGETS[1]
        "ux" -> SYSTEM_TARGETS[0]
        else -> null
    }

    fun withKind(draft: FeedbackDraft, kind: String): FeedbackDraft {
        if (draft.modPicked || draft.modGiven) return draft.copy(kind = kind)
        val target = usualTarget(kind)
        return draft.copy(kind = kind, modId = target?.id.orEmpty(), modName = target?.name.orEmpty())
    }

    /** Fills in what is known. Whatever the player already chose or wrote stays. */
    fun seeded(draft: FeedbackDraft, seed: FeedbackSeed, modName: String): FeedbackDraft {
        val kind = seed.kind.takeIf { id -> KINDS.any { it.id == id } }
        var next = if (draft.kind.isEmpty() && kind != null) withKind(draft, kind) else draft
        if (!next.modPicked && seed.modId.isNotBlank() && modName.isNotBlank()) {
            next = next.copy(modId = seed.modId, modName = modName, modGiven = true)
        }
        return next
    }

    /** Drops the place an earlier link brought along when nothing was written since. */
    fun withoutGiven(draft: FeedbackDraft): FeedbackDraft =
        if (!draft.modGiven || draft.title.isNotBlank() || draft.detail.isNotBlank()) draft
        else withKind(draft.copy(modId = "", modName = "", modGiven = false), draft.kind)

    /** Whether anything would be lost with it. A nickname alone, or the place a link brought along, does not count. */
    fun begun(draft: FeedbackDraft): Boolean = withoutGiven(draft).copy(name = "") != FeedbackDraft()

    /** Whether the player typed something that would have to be typed again. */
    private fun typed(draft: FeedbackDraft): Boolean =
        draft.title.isNotBlank() || draft.detail.isNotBlank() || draft.contact.isNotBlank()

    /** The place a link brought along belongs to the open page, so it stays when somebody else's turn begins. */
    fun withPlaceOf(draft: FeedbackDraft, before: FeedbackDraft): FeedbackDraft =
        if (!before.modGiven || typed(before) || draft.modPicked || typed(draft)) draft
        else draft.copy(modId = before.modId, modName = before.modName, modGiven = true)

    /** Keeps [draft] for the one whose turn it is. Beyond [DRAFTS_MOST] the oldest goes, one with nothing in it first. */
    fun withDraft(drafts: FeedbackDrafts, draft: FeedbackDraft): FeedbackDrafts {
        val others = drafts.by - drafts.last
        var next = if (draft == FeedbackDraft()) others else mapOf(drafts.last to draft) + others
        while (next.size > DRAFTS_MOST) next = next - (next.keys.lastOrNull { !begun(next.getValue(it)) } ?: next.keys.last())
        return drafts.copy(by = next)
    }

    /**
     * Now it is [who]'s turn. One written without signing in goes to the first to sign in, unless
     * they have one of their own; then both stay where they are. A bare choice of the kind does not
     * hide what was typed.
     */
    fun draftsFor(drafts: FeedbackDrafts, who: String): FeedbackDrafts {
        val next = drafts.copy(last = who)
        val guest = drafts.by[GUEST]
        if (who == GUEST || guest == null || !begun(guest)) return next
        if (begun(next.current) && (typed(next.current) || !typed(guest))) return next
        return withDraft(next.copy(by = next.by - GUEST), guest)
    }

    /** The login ran out while writing: the open one goes on as written without signing in. */
    fun handedToGuest(drafts: FeedbackDrafts): FeedbackDrafts {
        val rest = FeedbackDrafts(GUEST, drafts.by - drafts.last)
        return if (typed(rest.current) && !typed(drafts.current)) rest else withDraft(rest, drafts.current)
    }

    /** Appended to the text because the version field has no room for it. */
    fun phoneNote(phone: String): String = if (phone.isBlank()) "" else "\n\n手机：$phone"

    /** Characters left for the player once the phone line is counted in. */
    fun detailMost(attach: Boolean, phone: String): Int = DETAIL_MOST - if (attach) phoneNote(phone).length else 0

    /** What is still wrong, by field. Empty when it can be sent. */
    fun troublesOf(draft: FeedbackDraft, phone: String = ""): Map<String, String> = buildMap {
        val title = draft.title.trim()
        val detail = draft.detail.trim()
        val most = detailMost(draft.attach, phone)
        if (draft.kind.isEmpty()) put("kind", "请先选一项。")
        if (title.length < TITLE_LEAST) put("title", "至少写 $TITLE_LEAST 个字。")
        else if (title.length > TITLE_MOST) put("title", "最多 $TITLE_MOST 个字。")
        if (detail.length < DETAIL_LEAST) put("detail", "至少写 $DETAIL_LEAST 个字说明怎么出现的。")
        else if (detail.length > most) put("detail", "最多 $most 个字。")
        if (draft.contact.trim().length > CONTACT_MOST) put("contact", "最多 $CONTACT_MOST 个字。")
    }

    /** Request body. [guestId] is empty when signed in; the service then goes by the token. */
    fun bodyOf(draft: FeedbackDraft, version: String, phone: String, guestId: String): Map<String, Any> = buildMap {
        put("kind", draft.kind.ifEmpty { "other" })
        put("platform", "android")
        put("targetModId", draft.modId.trim())
        put("targetModName", draft.modName.trim())
        put("appVersion", if (draft.attach) version.trim().take(HelpText.VERSION_MOST) else "")
        put("title", draft.title.trim())
        put("detail", draft.detail.trim() + if (draft.attach) phoneNote(phone) else "")
        put("contact", draft.contact.trim())
        if (guestId.isNotEmpty()) {
            put("guestId", guestId)
            if (draft.name.isNotBlank()) put("guestName", draft.name.trim().take(NAME_MOST))
        }
    }

    /**
     * Words to look for similar feedback with, in this order: the whole sentence, then its longest
     * part between punctuation marks. Spaces only split Chinese; an English title would be left
     * with a single word.
     */
    fun alikeQueries(title: String): List<String> {
        val whole = title.trim()
        if (whole.length < TITLE_LEAST) return emptyList()
        val parts = whole.split(if (HAN.containsMatchIn(whole)) MARKS_AND_SPACES else MARKS).map { it.trim() }
        val longest = parts.maxByOrNull { it.length }.orEmpty()
        return if (longest != whole && longest.length >= TITLE_LEAST) listOf(whole, longest) else listOf(whole)
    }

    private val HAN = Regex("""\p{IsHan}""")
    private val MARKS = Regex("""[\p{P}\p{S}]+""")
    private val MARKS_AND_SPACES = Regex("""[\p{P}\p{S}\s]+""")

    /** System entries first, then switched-on mods, then the rest. Matches names only. */
    fun targetsFor(mods: List<FeedbackTarget>, query: String): List<FeedbackTarget> {
        val word = query.trim()
        val all = SYSTEM_TARGETS + mods.distinctBy { it.id }.sortedByDescending { it.enabled }
        return if (word.isEmpty()) all else all.filter { it.name.contains(word, ignoreCase = true) }
    }

    /**
     * Whether the submit bar can stay fixed below the form. [room] is what form and bar share, in dp.
     * In landscape, above a keyboard, a fixed bar would leave nothing to write in.
     */
    fun barStays(room: Int, typing: Boolean, alike: Int): Boolean {
        val bar = if (typing) 95 + (if (alike > 0) 52 else 0) else 113 + (if (alike > 0) 28 + 52 * alike else 0)
        return room - bar >= 80
    }

    // ---- Reading ----

    fun listPath(status: String = "", query: String = "", page: Int = 1, limit: Int = PAGE_SIZE, guestId: String = ""): String {
        val params = ArrayList<String>()
        fun add(name: String, value: String) = params.add("$name=${URLEncoder.encode(value, "UTF-8")}")
        if (STATUSES.any { it.first == status }) add("status", status)
        if (query.isNotBlank()) add("q", query.trim())
        add("page", page.toString())
        add("limit", limit.toString())
        if (guestId.isNotEmpty()) add("guestId", guestId)
        return "$PATH?${params.joinToString("&")}"
    }

    @Suppress("UNCHECKED_CAST")
    fun parseItem(raw: Any?): FeedbackItem? {
        val map = raw as? Map<String, Any> ?: return null
        val id = MiniJson.stringField(map, "id")
        if (id.isBlank()) return null
        fun text(key: String) = MiniJson.stringField(map, key)
        val status = text("status")
        return FeedbackItem(
            id = id,
            kind = text("kind"),
            platform = text("platform"),
            modId = text("targetModId"),
            modName = text("targetModName"),
            appVersion = text("appVersion"),
            title = text("title"),
            detail = text("detail"),
            contact = text("contact"),
            authorName = text("authorName"),
            authorUid = MiniJson.longField(map, "authorUid", 0L),
            authorOfficial = MiniJson.boolField(map, "authorIsOfficial", false),
            status = if (STATUSES.any { it.first == status }) status else "open",
            reply = text("adminReply"),
            repliedBy = text("repliedBy"),
            repliedAt = MiniJson.longField(map, "repliedAt", 0L),
            upvotes = MiniJson.longField(map, "upvotes", 0L).toInt(),
            voted = MiniJson.boolField(map, "viewerVoted", false),
            createdAt = MiniJson.longField(map, "createdAt", 0L),
            canDelete = MiniJson.boolField(map, "canDelete", false),
            canManage = MiniJson.boolField(map, "canManage", false),
        )
    }

    fun parsePage(map: Map<String, Any>): FeedbackPage {
        val counts = MiniJson.objectField(map, "counts").orEmpty()
        return FeedbackPage(
            items = MiniJson.listField(map, "items").mapNotNull { parseItem(it) },
            total = MiniJson.longField(map, "total", 0L).toInt(),
            counts = counts.keys.associateWith { MiniJson.longField(counts, it, 0L).toInt() },
            page = MiniJson.longField(map, "page", 1L).toInt(),
            hasMore = MiniJson.boolField(map, "hasMore", false),
        )
    }

    /** The service explains itself in Chinese; anything else is a network library talking. */
    fun whyNot(error: Throwable, otherwise: String): String =
        error.message?.trim()?.takeIf { HAN.containsMatchIn(it) && !it.contains("HTTP") } ?: otherwise

    fun agoOf(seconds: Long, nowSeconds: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (seconds <= 0L) return ""
        val minutes = maxOf(0L, (nowSeconds - seconds) / 60)
        if (minutes < 1) return "刚刚"
        if (minutes < 60) return "$minutes 分钟前"
        if (minutes < 60 * 24) return "${minutes / 60} 小时前"
        val day = Instant.ofEpochSecond(seconds).atZone(zone)
        val year = if (day.year == Instant.ofEpochSecond(nowSeconds).atZone(zone).year) "" else "${day.year} 年 "
        return "$year${day.monthValue} 月 ${day.dayOfMonth} 日"
    }

    // ---- 我提交的 ----

    /** Whose list it is. Null while a token is there but its account is not known yet. */
    fun whoOf(token: String, userId: String?): String? = when {
        token.isBlank() -> GUEST
        userId.isNullOrBlank() -> null
        else -> userId
    }

    fun mineOf(item: FeedbackItem) =
        FeedbackMine(item.id, item.title, item.createdAt, item.status, item.repliedAt, item.status, item.repliedAt)

    fun withMine(list: List<FeedbackMine>, item: FeedbackItem): List<FeedbackMine> =
        (listOf(mineOf(item)) + list.filter { it.id != item.id }).take(MINE_MOST)

    /** Takes over what was read. Returns the same list when nothing changed, so it is not saved again. */
    fun mergedMine(list: List<FeedbackMine>, items: List<FeedbackItem>): List<FeedbackMine> {
        var changed = false
        val next = list.map { mine ->
            val item = items.firstOrNull { it.id == mine.id }
            if (item == null || (item.title == mine.title && item.status == mine.status && item.repliedAt == mine.repliedAt)) {
                mine
            } else {
                changed = true
                mine.copy(title = item.title, status = item.status, repliedAt = item.repliedAt)
            }
        }
        return if (changed) next else list
    }

    fun seenMine(list: List<FeedbackMine>, id: String): List<FeedbackMine> =
        if (list.none { it.id == id && it.hasNews }) list
        else list.map { if (it.id == id) it.copy(seenStatus = it.status, seenReply = it.repliedAt) else it }

    /** Ones that are not on the first page and may still change; the settled ones are read when the page opens. */
    fun leftToAsk(mine: List<FeedbackMine>, items: List<FeedbackItem>): List<FeedbackMine> =
        mine.filter { one -> (one.status == "open" || one.status == "investigating") && items.none { it.id == one.id } }

    fun mineToJson(list: List<FeedbackMine>): String = MiniJson.stringify(
        list.map {
            linkedMapOf<String, Any>(
                "id" to it.id, "title" to it.title, "at" to it.at, "status" to it.status,
                "repliedAt" to it.repliedAt, "seenStatus" to it.seenStatus, "seenReply" to it.seenReply,
            )
        },
    )

    /** Reads what was stored. It may be damaged or half written; what makes no sense is dropped. */
    @Suppress("UNCHECKED_CAST")
    fun keptMine(text: String?): List<FeedbackMine> {
        val raw = runCatching { MiniJson.parse(text.orEmpty()) }.getOrNull() as? List<*> ?: return emptyList()
        val out = ArrayList<FeedbackMine>()
        for (one in raw) {
            val map = one as? Map<String, Any> ?: continue
            val id = map["id"] as? String ?: continue
            val title = map["title"] as? String ?: continue
            if (id.isEmpty() || out.any { it.id == id }) continue
            fun step(key: String, otherwise: String) = STATUSES.firstOrNull { it.first == map[key] }?.first ?: otherwise
            val status = step("status", "open")
            out.add(
                FeedbackMine(
                    id, title, MiniJson.longField(map, "at", 0L), status, MiniJson.longField(map, "repliedAt", 0L),
                    step("seenStatus", status), MiniJson.longField(map, "seenReply", 0L),
                ),
            )
        }
        return out.take(MINE_MOST)
    }

    // ---- Draft ----

    private fun draftToMap(who: String, draft: FeedbackDraft) = linkedMapOf<String, Any>(
        "by" to who, "kind" to draft.kind, "modId" to draft.modId, "modName" to draft.modName, "modPicked" to draft.modPicked,
        "title" to draft.title, "detail" to draft.detail, "contact" to draft.contact, "name" to draft.name,
        "attach" to draft.attach, "modGiven" to draft.modGiven,
    )

    fun draftsToJson(drafts: FeedbackDrafts): String = MiniJson.stringify(
        linkedMapOf<String, Any>("last" to drafts.last, "drafts" to drafts.by.map { (who, draft) -> draftToMap(who, draft) }),
    )

    /** Reads what was stored; what is damaged is dropped. */
    @Suppress("UNCHECKED_CAST")
    fun keptDrafts(text: String?): FeedbackDrafts {
        val map = runCatching { MiniJson.parseObject(text.orEmpty()) }.getOrNull() ?: return FeedbackDrafts()
        val by = LinkedHashMap<String, FeedbackDraft>()
        for (one in map["drafts"] as? List<*> ?: emptyList<Any>()) {
            val raw = one as? Map<String, Any> ?: continue
            val who = MiniJson.stringField(raw, "by")
            if (who.isNotEmpty() && who !in by && by.size < DRAFTS_MOST) by[who] = draftOf(raw)
        }
        return FeedbackDrafts(MiniJson.stringField(map, "last").ifEmpty { GUEST }, by)
    }

    /** The single draft earlier versions kept. Without an owner it counts as written without signing in. */
    fun keptOldDraft(text: String?): FeedbackDrafts {
        val map = runCatching { MiniJson.parseObject(text.orEmpty()) }.getOrNull() ?: return FeedbackDrafts()
        return withDraft(FeedbackDrafts(MiniJson.stringField(map, "by").ifEmpty { GUEST }), draftOf(map))
    }

    private fun draftOf(map: Map<String, Any>): FeedbackDraft {
        fun read(key: String) = MiniJson.stringField(map, key)
        return FeedbackDraft(
            kind = read("kind").takeIf { id -> KINDS.any { it.id == id } }.orEmpty(),
            modId = read("modId"),
            modName = read("modName"),
            modPicked = MiniJson.boolField(map, "modPicked", false),
            title = read("title"),
            detail = read("detail"),
            contact = read("contact"),
            name = read("name"),
            attach = MiniJson.boolField(map, "attach", true),
            modGiven = MiniJson.boolField(map, "modGiven", false),
        )
    }
}
