package app.xingshu.installer

import java.io.IOException
import java.net.URLEncoder

/** Who is asking: the platform token when signed in, a random id of this phone otherwise. */
data class FeedbackCaller(val token: String, val guestId: String, val who: String?) {
    /** A signed-in player never sends the guest id along. */
    val guest: String get() = if (token.isBlank()) guestId else ""
}

data class FeedbackHandled(val status: String, val reply: String, val repliedBy: String, val repliedAt: Long)

data class FeedbackVote(val upvotes: Int, val voted: Boolean)

/** The calls of the feedback page. Tests use a fake one: nothing may be written to the live list. */
internal interface FeedbackApi {
    @Throws(Exception::class)
    fun list(caller: FeedbackCaller, status: String = "", query: String = "", page: Int = 1, limit: Int = FeedbackFacts.PAGE_SIZE): FeedbackPage

    @Throws(Exception::class)
    fun create(caller: FeedbackCaller, draft: FeedbackDraft, version: String, phone: String): FeedbackItem?

    @Throws(Exception::class)
    fun vote(caller: FeedbackCaller, id: String): FeedbackVote

    @Throws(Exception::class)
    fun remove(caller: FeedbackCaller, id: String)

    /** Administrators only: progress and official reply. An empty reply clears it. */
    @Throws(Exception::class)
    fun handle(caller: FeedbackCaller, id: String, status: String, reply: String): FeedbackHandled
}

/** `/api/workshop/feedback`, the list the website and the desktop launcher use as well. */
internal class FeedbackClient : FeedbackApi {
    override fun list(caller: FeedbackCaller, status: String, query: String, page: Int, limit: Int): FeedbackPage =
        FeedbackFacts.parsePage(send("GET", FeedbackFacts.listPath(status, query, page, limit, caller.guest), caller, null))

    override fun create(caller: FeedbackCaller, draft: FeedbackDraft, version: String, phone: String): FeedbackItem? =
        FeedbackFacts.parseItem(
            send("POST", FeedbackFacts.PATH, caller, FeedbackFacts.bodyOf(draft, version, phone, caller.guest))["item"],
        )

    override fun vote(caller: FeedbackCaller, id: String): FeedbackVote {
        val body = if (caller.guest.isEmpty()) emptyMap() else mapOf("guestId" to caller.guest)
        val map = send("POST", "${pathOf(id)}/vote", caller, body)
        return FeedbackVote(MiniJson.longField(map, "upvotes", 0L).toInt(), MiniJson.boolField(map, "viewerVoted", false))
    }

    override fun remove(caller: FeedbackCaller, id: String) {
        val query = if (caller.guest.isEmpty()) "" else "?guestId=${URLEncoder.encode(caller.guest, "UTF-8")}"
        send("DELETE", pathOf(id) + query, caller, null)
    }

    override fun handle(caller: FeedbackCaller, id: String, status: String, reply: String): FeedbackHandled {
        val map = send("PATCH", pathOf(id), caller, mapOf("status" to status, "adminReply" to reply.trim()))
        return FeedbackHandled(
            status = MiniJson.stringField(map, "status").ifEmpty { status },
            reply = MiniJson.stringField(map, "adminReply"),
            repliedBy = MiniJson.stringField(map, "repliedBy"),
            repliedAt = MiniJson.longField(map, "repliedAt", 0L),
        )
    }

    private fun pathOf(id: String): String {
        if (id.isBlank()) throw IOException("反馈编号无效")
        return "${FeedbackFacts.PATH}/${URLEncoder.encode(id, "UTF-8").replace("+", "%20")}"
    }

    private fun send(method: String, path: String, caller: FeedbackCaller, body: Map<String, Any>?): Map<String, Any> =
        PlatformAccountClient.requestJson(method, path, caller.token.ifBlank { null }, body?.let { MiniJson.stringify(it) })
}
