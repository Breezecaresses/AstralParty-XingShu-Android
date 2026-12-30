package app.xingshu.installer

/**
 * Hides credentials and anything that identifies a person before a text goes into the diagnostic
 * bundle. Port of the desktop launcher's rules, so both bundles read the same way.
 * One player keeps one code (玩家A) in every file of the bundle.
 *
 * Patterns avoid `\w`, `\b` and a leading `[:` on purpose: the JVM used by unit tests and the ICU
 * engine on the phone disagree about them.
 */
internal class DiagnosticRedactor {
    private enum class Kind(val label: String) { PLAYER("玩家"), ROOM("房间"), WATCH("观战码"), REPLAY("回放") }

    private enum class Field { SECRET, HEADER, PLAYER, PLAYERS, NICK, ROOM, WATCH, REPLAY }

    /** Either a fixed [text] or a code of [kind] for [mark]. */
    private class Cover(val text: String = "", val kind: Kind? = null, val mark: String = "")

    private class Span(val start: Int, val end: Int, val cover: Cover)

    /** Non-overlapping spans of one line; whoever comes first wins. */
    private class Spans(val line: String) {
        val all = ArrayList<Span>()

        fun add(start: Int, end: Int, cover: Cover) {
            if (start >= end) return
            // A whole credential swallows the smaller pieces already found inside it.
            if (cover.text == GONE) all.removeAll { it.start >= start && it.end <= end && it.end - it.start != end - start }
            var from = start
            val free = ArrayList<Pair<Int, Int>>()
            for (s in all) {
                if (s.end <= from || s.start >= end) continue
                if (s.start > from) free.add(from to s.start)
                from = maxOf(from, s.end)
            }
            if (free.isEmpty() && from == start) {
                all.add(Span(start, end, cover))
            } else {
                // Partly covered already: the rest must not show either.
                if (from < end) free.add(from to end)
                for ((a, b) in free) {
                    if (line.substring(a, b).any { it.isLetterOrDigit() }) all.add(Span(a, b, Cover(GONE)))
                }
            }
            all.sortBy { it.start }
        }

        fun add(range: IntRange, cover: Cover) = add(range.first, range.last + 1, cover)

        fun gone(group: MatchGroup?) {
            if (group != null) add(group.range, Cover(GONE))
        }
    }

    private val same = HashMap<String, String>()
    private val codes = HashMap<Pair<Kind, String>, String>()
    private val used = HashMap<Kind, Int>()
    private val numbers = HashMap<String, Kind>()
    private val names = LinkedHashSet<String>()
    private val users = LinkedHashSet<String>()
    private val secrets = LinkedHashSet<String>()
    private var spreadNames: Regex? = null
    private var spreadUsers: Regex? = null
    private var stale = false

    /** How many places were covered so far. */
    var hidden = 0
        private set

    fun knowUser(name: String) {
        val clean = name.trim()
        if (standsOut(clean, 3) && clean.lowercase() !in COMMON_USERS && users.size < MAX_KNOWN && users.add(clean)) stale = true
    }

    /** An id of this phone or of this installation, hidden wherever it shows up. */
    fun knowSecret(value: String) {
        val clean = value.trim()
        if (clean.length >= 6 && !isBlankValue(clean)) secrets.add(clean)
    }

    /** The accounts signed in on this phone: their names may stand alone in a log line. */
    fun knowPlayer(id: String, vararg nicks: String) {
        val cleanId = id.trim()
        if (cleanId.length >= 4 && cleanId.all { it in '0'..'9' }) knowNumber(cleanId, Kind.PLAYER)
        for (nick in nicks) {
            val clean = nick.trim()
            if (clean.isEmpty() || !knowName(clean)) continue
            if (cleanId.isNotEmpty()) same.putIfAbsent(markOf("昵称", clean), markOf(Kind.PLAYER.label, cleanId))
        }
    }

    /** Reads every file once first, so an id or a name is recognised wherever it stands alone. */
    fun learn(text: String) {
        text.lineSequence().forEach { if (it.length <= MAX_LINE) scan(it, spread = false) }
    }

    fun hide(text: String): String {
        val out = StringBuilder(text.length)
        var at = 0
        while (at < text.length) {
            val newline = text.indexOf('\n', at)
            val whole = if (newline < 0) text.length else newline + 1
            var end = whole
            while (end > at && (text[end - 1] == '\n' || text[end - 1] == '\r')) end--
            val line = text.substring(at, end)
            if (line.length > MAX_LINE) {
                out.append(TOO_LONG).append(text, end, whole)
                at = whole
                continue
            }
            var from = 0
            for (span in scan(line, spread = true).all) {
                out.append(line, from, span.start)
                val kind = span.cover.kind
                out.append(if (kind == null) span.cover.text else codeOf(kind, span.cover.mark))
                hidden++
                from = span.end
            }
            out.append(line, from, line.length).append(text, end, whole)
            at = whole
        }
        return out.toString()
    }

    private fun markOf(what: String, value: String) = "$what|$value"

    private fun codeOf(kind: Kind, mark: String): String {
        val key = kind to (same[mark] ?: mark)
        return codes.getOrPut(key) {
            val index = used[kind] ?: 0
            used[kind] = index + 1
            kind.label + letters(index)
        }
    }

    private fun scan(line: String, spread: Boolean): Spans {
        val spans = Spans(line)
        if (line.none { it < '\u0080' && it.isLetterOrDigit() } && names.isEmpty() && users.isEmpty()) return spans
        // Players this line talks about. One id and one name means they are the same person.
        val ids = LinkedHashSet<String>()
        val nicks = LinkedHashSet<String>()

        for (m in COVERED.findAll(line)) spans.add(m.range, Cover(m.value))

        for (m in HOME.findAll(line)) {
            val name = m.groups[1]!!
            val after = line.getOrNull(name.range.last + 1)
            val full = after == '\\' || after == '/' || after == '"'
            val quoted = line.substring(0, m.range.first).trimEnd { it == ':' || it in 'a'..'z' || it in 'A'..'Z' }.endsWith('\'')
            val quote = name.value.indexOf('\'')
            // Without a separator behind it, the name ends at a space or a punctuation mark.
            val cut = when {
                full -> name.value
                quoted && quote >= 0 -> name.value.substring(0, quote)
                else -> name.value.takeWhile { it !in NAME_ENDS }
            }
            if (cut.isEmpty() || cut.lowercase() in PUBLIC_FOLDERS) continue
            val start = name.range.first
            spans.add(start, start + cut.length, Cover(USER))
            val plain = if (cut.startsWith("u") && cut.contains("\\u")) unescape("\\" + cut) else null
            // `/users/` inside a web address is not a home folder.
            if (!line.substring(0, start).takeLastWhile { !it.isWhitespace() }.contains("://")) knowUser(plain ?: cut)
        }

        for (secret in secrets) {
            var found = line.indexOf(secret, ignoreCase = true)
            while (found >= 0) {
                spans.add(found, found + secret.length, Cover(GONE))
                found = line.indexOf(secret, found + secret.length, ignoreCase = true)
            }
        }
        for (m in CHAT.findAll(line)) spans.gone(m.groups[1])
        for (m in ONEDRIVE.findAll(line)) spans.gone(m.groups[1])
        for (m in BEARER.findAll(line)) spans.gone(m.groups[1])
        if (line.contains("://")) for (m in URL_USER.findAll(line)) spans.gone(m.groups[1])
        if (line.contains('?') || line.contains('#')) {
            for (m in URL_QUERY.findAll(line)) hideQuery(spans, (m.groups[1] ?: m.groups[2])!!.range)
        }

        var at = 0
        while (at <= line.length) {
            val sign = (at until line.length).firstOrNull { line[it] in "=:：＝" } ?: break
            at = sign + if (line.startsWith("=>", sign)) 2 else 1
            while (at < line.length && line[at].isWhitespace()) at++
            val field = fieldOf(keyBefore(line, sign) ?: continue, line) ?: continue
            val value = valueAt(line, at, field)
            if (isBlankValue(line.substring(value.first, value.last + 1))) continue
            when (field) {
                Field.SECRET, Field.HEADER -> spans.add(value, Cover(GONE))
                Field.PLAYER -> players(spans, value, ids)
                Field.PLAYERS -> {
                    val list = NUMBER_LIST.find(line.substring(value.first))
                    val end = if (list == null) value.last else maxOf(value.last, value.first + list.range.last)
                    players(spans, value.first..end, ids)
                }
                Field.NICK -> nick(spans, value, nicks)
                Field.ROOM -> digits(spans, value, Kind.ROOM)
                Field.WATCH -> word(spans, value, Kind.WATCH)
                Field.REPLAY -> word(spans, value, Kind.REPLAY)
            }
        }

        for (m in SAID_PLAYER.findAll(line)) players(spans, m.groups[1]!!.range, ids)
        for (m in SAID_ROOM.findAll(line)) digits(spans, m.groups[1]!!.range, Kind.ROOM)
        for (m in SAID_REPLAY.findAll(line)) word(spans, m.groups[1]!!.range, Kind.REPLAY)
        for (m in SAID_WATCH.findAll(line)) word(spans, (m.groups[1] ?: m.groups[2])!!.range, Kind.WATCH)
        if (HAS_PLAYER.containsMatchIn(line)) {
            for (m in ID_CHANGE.findAll(line)) players(spans, m.groups[1]!!.range, ids)
        }
        if (line.contains("房间")) for (m in ROOM_PAIR.findAll(line)) digits(spans, m.groups[1]!!.range, Kind.ROOM)
        if (line.contains("Room")) for (m in ROOM_HASH.findAll(line)) digits(spans, m.groups[1]!!.range, Kind.ROOM)
        // This launcher writes “已同步登录：昵称 (UID 123)” when an account signs in.
        for (m in SIGNED_IN.findAll(line)) {
            nick(spans, m.groups[1]!!.range, nicks)
            val uid = m.groups[2]!!
            ids.add(markOf(Kind.PLAYER.label, uid.value))
            spans.add(uid.range, Cover(kind = Kind.PLAYER, mark = markOf(Kind.PLAYER.label, uid.value)))
        }
        val said = SAID_NICK.find(line) ?: SAID_NICK_SHORT.find(line) ?: LOGGED_IN.find(line)
        if (said != null) nick(spans, said.groups[1]!!.range, nicks)
        for (m in SAID_QQ.findAll(line)) spans.add(m.groups[1]!!.range, Cover(NUMBER))
        for (m in SAID_SERIAL.findAll(line)) spans.gone(m.groups[1] ?: m.groups[2])
        for (m in ADB_SERIAL.findAll(line)) spans.gone(m.groups[1] ?: m.groups[2] ?: m.groups[3])
        for (m in GAME_PLAYER.findAll(line)) players(spans, (m.groups[1] ?: m.groups[2])!!.range, ids)
        NEW_PLAYER.find(line)?.let { m ->
            nick(spans, m.groups[1]!!.range, nicks)
            players(spans, m.groups[2]!!.range, ids)
        }

        if (ids.size == 1 && nicks.size == 1 && same.size < MAX_KNOWN) {
            val id = ids.first()
            if (id !in same) same.putIfAbsent(nicks.first(), id)
        }

        for (m in JWT.findAll(line)) spans.add(m.range, Cover(GONE))
        for (m in LONG_WORD.findAll(line) + LONG_BASE64.findAll(line)) {
            if (looksRandom(m.value)) spans.add(m.range, Cover(GONE))
        }
        for (m in SDK_FOLDER.findAll(line)) spans.gone(m.groups[1])
        if (line.contains('@')) {
            // What follows the @ of a web address is a server, not a mailbox.
            val hosts = URL_USER.findAll(line).map { it.range }.toList()
            for (m in EMAIL.findAll(line)) {
                if (hosts.none { it.first <= m.range.last && m.range.first <= it.last }) spans.add(m.range, Cover(MAIL))
            }
        }
        for (m in IPV4.findAll(line)) if (isAddress(line, m.range.first, m.value)) spans.add(m.range, Cover(ADDRESS))
        if (line.contains(':')) for (m in IPV6.findAll(line)) spans.add(m.range, Cover(ADDRESS))

        if (spread) spreadKnown(spans)
        for (m in PHONE_NUMBER.findAll(line)) {
            if (standsAlone(line, m.range.first, m.range.last + 1)) spans.add(m.range, Cover(PHONE))
        }
        for (m in DIGITS.findAll(line)) {
            if (m.value.length in 15..20 && standsAlone(line, m.range.first, m.range.last + 1)) spans.add(m.range, Cover(NUMBER))
        }
        return spans
    }

    private fun players(spans: Spans, value: IntRange, ids: MutableSet<String>) {
        for (m in DIGITS.findAll(spans.line.substring(value.first, value.last + 1))) {
            val mark = markOf(Kind.PLAYER.label, m.value)
            ids.add(mark)
            knowNumber(m.value, Kind.PLAYER)
            spans.add(value.first + m.range.first, value.first + m.range.last + 1, Cover(kind = Kind.PLAYER, mark = mark))
        }
    }

    private fun digits(spans: Spans, value: IntRange, kind: Kind) {
        for (m in DIGITS.findAll(spans.line.substring(value.first, value.last + 1))) {
            knowNumber(m.value, kind)
            spans.add(value.first + m.range.first, value.first + m.range.last + 1, Cover(kind = kind, mark = markOf(kind.label, m.value)))
        }
    }

    /** Watch codes and replay ids may contain letters. A word without a digit (replay=False) is not one. */
    private fun word(spans: Spans, value: IntRange, kind: Kind) {
        val text = spans.line.substring(value.first, value.last + 1)
        val digit = text.any { it in '0'..'9' }
        if (text.length < 4 || COVERED.containsMatchIn(text)) return
        if (kind == Kind.REPLAY && !digit) return
        if (text.all { it in '0'..'9' }) {
            knowNumber(text, kind)
        } else if (standsOut(text, 5) && digit && numbers.size < MAX_KNOWN) {
            numbers[text] = kind
        }
        spans.add(value, Cover(kind = kind, mark = markOf(kind.label, text)))
    }

    private fun nick(spans: Spans, value: IntRange, nicks: MutableSet<String>) {
        val raw = spans.line.substring(value.first, value.last + 1)
        if (isBlankValue(raw) || COVERED.containsMatchIn(raw)) return
        // Escaped and plain spellings are the same name.
        val name = (unescape(raw) ?: raw).trim()
        knowName(name)
        val mark = markOf("昵称", name)
        nicks.add(mark)
        spans.add(value, Cover(kind = Kind.PLAYER, mark = mark))
    }

    private fun knowName(name: String): Boolean {
        if (!standsOut(name, 4) || name.lowercase() in COMMON_WORDS || names.size >= MAX_KNOWN) return false
        if (names.add(name)) stale = true
        return true
    }

    private fun knowNumber(number: String, kind: Kind) {
        // Short numbers are everywhere; they are only covered where the line says what they are.
        if (number.length >= 6 && numbers.size < MAX_KNOWN) numbers.putIfAbsent(number, kind)
    }

    /** Known ids, nicknames and user names that stand alone somewhere else. */
    private fun spreadKnown(spans: Spans) {
        val line = spans.line
        if (stale) {
            stale = false
            spreadNames = anyOf(names, anyCase = false)
            spreadUsers = anyOf(users, anyCase = true)
        }
        spreadUsers?.findAll(line)?.forEach { m ->
            if (wholeWord(line, m.range.first, m.range.last + 1)) spans.add(m.range, Cover(USER))
        }
        spreadNames?.findAll(line)?.forEach { m ->
            if (wholeWord(line, m.range.first, m.range.last + 1)) {
                spans.add(m.range, Cover(kind = Kind.PLAYER, mark = markOf("昵称", unescape(m.value) ?: m.value)))
            }
        }
        if (numbers.isEmpty()) return
        val found = DIGITS.findAll(line).filter { !isDecimal(line, it.range.first, it.range.last + 1) } + WORD_WITH_DIGIT.findAll(line)
        for (m in found) {
            val kind = numbers[m.value] ?: continue
            spans.add(m.range, Cover(kind = kind, mark = markOf(kind.label, m.value)))
        }
    }

    internal companion object {
        private const val GONE = "[已遮]"
        private const val USER = "<用户>"
        private const val MAIL = "<邮箱>"
        private const val PHONE = "<手机号>"
        private const val ADDRESS = "<IP>"
        private const val NUMBER = "<编号>"

        private const val MAX_KNOWN = 4000

        /** A line longer than this is slow to check and nobody reads it, so it is left out as a whole. */
        const val MAX_LINE = 64 * 1024
        const val TOO_LONG = "[这一行太长，没有带上]"

        /** Written by [HelpCenter] in front of the system's build name. */
        const val SYSTEM_VERSION = "系统版本："

        private const val W = """\p{L}\p{N}_"""
        private const val B = """(?<![\p{L}\p{N}_])"""
        private const val E = """(?![\p{L}\p{N}_])"""

        private val COVERED = Regex("""\[已遮]|<用户>|<邮箱>|<手机号>|<IP>|<编号>""")

        // Backslashes, slashes, doubled backslashes inside JSON and the \u5f20 spelling are all accepted.
        private val HOME = Regex("""(?i)[\\/](?:users|documents and settings)[\\/]+((?:\\u[0-9a-f]{4}|[^\\/:*?"<>|\r\n]++)+)""")
        // The folder of a work or school account carries the name of the organisation.
        private val ONEDRIVE = Regex("""(?i)OneDrive - ([^\\/:*?"<>|\r\n]+)""")
        private val BEARER = Regex("""(?i)$B(?:bearer|basic)\s+([A-Za-z0-9+/=._~\-]{6,})""")
        private val URL_QUERY = Regex("""://[^\s?#"'<>]+[?#]([^\s"'<>\\]+)|[$W/]\?([$W.\-%\[\]]+=[^\s"'<>\\]+)""")
        private val URL_USER = Regex("""://([^\s/?#@"'<>]+)@""")
        private val NUMBER_LIST = Regex("""^\s*-?\d+(?:\([^()]*\))?(?:\s*[,|/]\s*-?\d+(?:\([^()]*\))?)*""")
        private val NEXT_FIELD = Regex("""\s+[$W.]+\s*[=:]""")

        private val SAID_PLAYER = Regex(
            """(?i)(?:玩家|队友|好友|账号|小号|主号|用户|player|(?<![a-z0-9_])uid|dispatched for)(?:编号|id|无效)?[\s#:：(（=\-]*(\d{5,})""",
        )
        private val SAID_NICK = Regex("""玩家\s*-?\d+\s*[(（](.*?)[)）]\s*(?:处于|bot|Bot|手牌|成功)""")
        private val SAID_NICK_SHORT = Regex("""玩家\s*-?\d+\s*[(（]([^()（）=]+)[)）]""")
        private val LOGGED_IN = Regex("""logged in as '(.*?)' \(""")
        private val SIGNED_IN = Regex("""(?:登录星枢平台账号|已同步登录)[：:]\s*(.+?)\s*\(UID\s*(\d+)\)""")
        private val SAID_ROOM = Regex("""(?i)(?:房间号?|房号|room)(?:编号|id)?[\s#:：(（=\-]*(\d{5,})""")
        private val ROOM_PAIR = Regex("""(?:收到|权威)=(\d{4,})""")
        private val ROOM_HASH = Regex("""#(\d{5,9})""")
        private val SAID_WATCH = Regex("""观战码[\s:：]*([A-Za-z0-9]{4,16})|观战[(（]([A-Za-z0-9]{4,16})[)）]""")
        private val ID_CHANGE = Regex("""$B(?:old|new)=(?:Some\()?(\d{4,})""")
        private val SAID_REPLAY = Regex("""(?i)(?:回放|replay)s?(?:编号|id)?[\s#:：=/\\]*(\d{6,})""")
        private val SAID_SERIAL = Regex("""(?i)(?:--serial|\s-s)\s+"?([$W.:\-]{4,})|serialno\]\s*:\s*\[([^\]]+)\]""")
        // How adb itself puts it: errors, names of wireless connections, the device list.
        private val ADB_SERIAL = Regex(
            """(?i)${B}device '([^']{4,})'|$B(adb-[$W\-]+)\._adb-tls""" +
                """|^\s*([$W.:\-]{6,})(?:\t(?:device|unauthorized|offline|recovery)$E|\s+device (?:product|usb|model|transport_id):)""",
        )
        // Lines the game itself may print. Chat must never leave the phone.
        private val CHAT = Regex("""(?i)${B}SendMsg\s*=+(.*)$""")
        private val NEW_PLAYER = Regex("""初始化玩家(.+)_(\d{4,})""")
        private val GAME_PLAYER = Regex("""当前角色Id(\d{4,})|$B(\d{5,})player\[""")
        // Group numbers are public, personal ones are not.
        private val SAID_QQ = Regex("""(?i)(?<![a-z0-9_])qq\s*(?:号码?|账号|帐号)?[\s:：=(（]*([1-9]\d{4,11})""")

        // Credentials that no name gives away.
        private val JWT = Regex("""${B}eyJ[A-Za-z0-9_\-]{6,}\.[A-Za-z0-9_\-]+(?:\.[A-Za-z0-9_\-]*)?""")
        private val LONG_WORD = Regex("""[A-Za-z0-9_\-]{28,}=*""")
        private val LONG_BASE64 = Regex("""[A-Za-z0-9+/]{60,}=*""")
        private val SDK_FOLDER = Regex("""(?i)BnSdk[\\/]+(?:[$W]+[\\/]+)?([0-9a-f]{16,})""")
        private val EMAIL = Regex("""[A-Za-z0-9._%+\-]{1,64}@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)*\.[A-Za-z]{2,}""")
        private val IPV4 = Regex("""\d{1,3}(?:\.\d{1,3}){3,}""")
        private val IPV6 = Regex(
            """(?i)$B(?:[0-9a-f]{1,4}:){5,7}[0-9a-f]{1,4}$E""" +
                """|$B(?:fe80|f[cd][0-9a-f]{2}|2[0-9a-f]{3})(?::[0-9a-f]{1,4})*::(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4})*)?""",
        )
        private val IS_VERSION = Regex(
            "(?i)(?:version|versions|版本|(?<![a-z0-9_])ver|(?<![a-z0-9_])v|driver|build|sdk|assembly)[$W.]*['\"]?\\s*[=:：]?\\s*['\"]?v?$",
        )
        private val PHONE_NUMBER = Regex("""(?:\+?86[- ]?)?1[3-9]\d(?:\d{8}|[- ]\d{4}[- ]\d{4})""")
        private val DIGITS = Regex("""\d{4,}""")
        private val WORD_WITH_DIGIT = Regex("""[A-Za-z]+[0-9][A-Za-z0-9]*|[0-9]+[A-Za-z][A-Za-z0-9]*""")
        private val HAS_PLAYER = Regex("""(?i)player_?id|${B}uid$E|RuntimeIdentity""")
        // PID is a player id in some lines and a process id in others.
        private val PROCESS = Regex("""(?i)hello|hostname|process|tcp|gate|trust|conn=|进程""")

        private const val NAME_ENDS = " ,;)']}，。；）"

        // Words this common would make a log unreadable. They are still covered where the line says whose name it is.
        private val COMMON_WORDS = setOf(
            "玩家", "房间", "队友", "己方", "手牌", "回放", "观战", "星枢", "启动器", "游戏", "模组", "插件", "日志",
            "home", "battle", "login", "name", "player", "true", "false", "null", "none", "room", "info", "warn", "error",
            "debug", "steam", "launcher", "xingshu", "runtime", "bilibili", "taptap", "unity", "android", "shizuku", "root",
        )
        private val COMMON_USERS = setOf(
            "user", "users", "admin", "administrator", "public", "default", "all users", "guest", "owner", "test", "home",
            "root", "system", "steam", "game", "games", "windows", "desktop", "local", "temp", "data", "program", "player",
            "xingshu", "用户", "游戏",
        )
        private val PUBLIC_FOLDERS = setOf("public", "default", "all users", "default user", "%username%", "%userprofile%")

        private val SECRET_PARTS = listOf(
            "token", "secret", "password", "passwd", "credential", "apikey", "accesskey", "privatekey", "sessionkey",
            "authkey", "signature", "openid", "unionid", "authcode", "csrf", "deviceid", "machineid", "androidid",
            "hardwareid", "macaddress", "uniqueidentifier", "machineguid", "installationid",
        )
        private val SECRET_ENDS = listOf("challenge", "ticket", "sessionid", "serial", "serialno", "serialnumber")
        private val SECRET_NAMES = setOf("pwd", "sign", "sig", "sid", "auth", "nonce", "otp", "jwt", "udid", "oaid", "imei", "meid", "hwid", "ssaid")
        private val KEPT_QUERY = setOf("v", "ver", "version", "platform", "channel", "lang", "locale", "page", "limit")
        private val BLANKS = setOf(
            "", "null", "<null>", "none", "nil", "true", "false", "undefined", "unknown", "未选择", "0", "-1", "-", "无", "空", "未知",
        )

        private fun isAlnum(c: Char?) = c != null && (c in '0'..'9' || c in 'a'..'z' || c in 'A'..'Z')
        private fun isDigit(c: Char?) = c != null && c in '0'..'9'
        private fun isAscii(text: String) = text.all { it < '\u0080' }

        /** Unlikely to be mistaken when it stands alone: two characters in Chinese, longer in ASCII. */
        private fun standsOut(name: String, ascii: Int): Boolean {
            val long = name.codePointCount(0, name.length)
            if (!isAscii(name)) return long >= 2
            return long >= if (name.all { it in '0'..'9' }) 6 else ascii
        }

        internal fun letters(index: Int): String {
            val out = StringBuilder()
            var left = index
            while (true) {
                out.append('A' + left % 26)
                if (left < 26) break
                left = left / 26 - 1
            }
            return out.reverse().toString()
        }

        private fun anyOf(names: Collection<String>, anyCase: Boolean): Regex? {
            if (names.isEmpty()) return null
            val all = ArrayList<String>()
            for (name in names) {
                all.add(Regex.escape(name))
                if (isAscii(name)) continue
                // Spellings inside JSON and web addresses.
                all.add("(?i:" + name.map { if (it < '\u0080') Regex.escape(it.toString()) else String.format("\\\\u%04x", it.code) }.joinToString("") + ")")
                all.add(
                    "(?i:" + name.toByteArray(Charsets.UTF_8).joinToString("") { b ->
                        val c = (b.toInt() and 0xff).toChar()
                        if (isAlnum(c)) c.toString() else String.format("%%%02x", b.toInt() and 0xff)
                    } + ")",
                )
            }
            all.sortByDescending { it.length }
            return Regex(all.joinToString("|"), if (anyCase) setOf(RegexOption.IGNORE_CASE) else emptySet())
        }

        /** ASCII names must not continue into another letter or digit. Chinese has no such boundary. */
        private fun wholeWord(line: String, start: Int, end: Int): Boolean =
            !(isAlnum(line.getOrNull(start)) && isAlnum(line.getOrNull(start - 1))) &&
                !(isAlnum(line.getOrNull(end - 1)) && isAlnum(line.getOrNull(end)))

        private fun isDecimal(line: String, start: Int, end: Int): Boolean =
            (line.getOrNull(start - 1) == '.' && isDigit(line.getOrNull(start - 2))) ||
                (line.getOrNull(end) == '.' && isDigit(line.getOrNull(end + 1)))

        private fun standsAlone(line: String, start: Int, end: Int) = wholeWord(line, start, end) && !isDecimal(line, start, end)

        private fun isBlankValue(value: String) = value.trim().lowercase() in BLANKS

        /** Decodes JSON escapes; null when [raw] is not a valid JSON string body. */
        private fun unescape(raw: String): String? {
            if (!raw.contains('\\')) return if (raw.contains('"')) null else raw
            return runCatching { MiniJson.parse("\"$raw\"") as? String }.getOrNull()
        }

        /**
         * The word in front of the sign at [sign], or null. Read backwards from the sign: a pattern
         * that looks for the word first takes quadratic time on a long run of letters.
         */
        private fun keyBefore(line: String, sign: Int): String? {
            var end = sign
            while (end > 0 && line[end - 1].isWhitespace()) end--
            if (end > 0 && line[end - 1] in "\"'") {
                end--
                while (end > 0 && line[end - 1] == '\\') end--
            }
            var start = end
            while (start > 0 && (isWordPart(line[start - 1]) || line[start - 1] in ".-")) start--
            while (start < end && !line[start].isLetter() && line[start] != '_') start++
            return if (start < end) line.substring(start, end) else null
        }

        private fun isWordPart(c: Char) = c == '_' || c.isLetter() || c.category in NUMBERS

        private val NUMBERS = setOf(CharCategory.DECIMAL_DIGIT_NUMBER, CharCategory.LETTER_NUMBER, CharCategory.OTHER_NUMBER)

        /** What the word in front of an equals sign or a colon is about. */
        private fun fieldOf(key: String, line: String): Field? {
            val word = key.substringAfterLast('.')
            if (word.isEmpty()) return null
            // Chinese sentences run straight into an English key; only the half next to the sign counts.
            val ascii = word.last() < '\u0080'
            val name = word.takeLastWhile { (it < '\u0080') == ascii }.filter { it != '_' && it != '-' }.lowercase()
            fun ends(vararg all: String) = all.any { name.endsWith(it) }

            if (!ascii) {
                return when {
                    ends("口令", "密码", "令牌", "凭证", "验证码", "校验码", "授权码", "序列号", "个性签名", "设备号", "设备编号", "配对码") ||
                        name == "设备" || name == "目标设备" -> Field.SECRET
                    ends("昵称", "玩家名", "用户名", "名字") -> Field.NICK
                    ends("玩家编号", "玩家", "账号", "小号", "主号", "申请人") -> Field.PLAYER
                    ends("房间号", "房间编号", "房间", "房号") -> Field.ROOM
                    ends("观战码", "房间码", "邀请码") -> Field.WATCH
                    ends("回放编号", "回放") -> Field.REPLAY
                    else -> null
                }
            }
            if (name.contains("publickeytoken") || name.contains("cancellationtoken")) return null
            if (name.contains("cookie") || name.contains("authorization")) return Field.HEADER
            if (SECRET_PARTS.any { name.contains(it) } || SECRET_ENDS.any { name.endsWith(it) } || name in SECRET_NAMES) return Field.SECRET
            if (ends("spectatorcode", "watchcode", "invitecode", "joincode", "roomcode") || (name == "code" && line.contains("WatchJoin"))) return Field.WATCH
            if (ends("replayid", "recordid", "matchid", "battleid")) return Field.REPLAY
            if (ends("displayname", "nickname", "playername", "username", "accountname", "friendname") || name == "nick" ||
                (name == "name" && HAS_PLAYER.containsMatchIn(line))
            ) {
                return Field.NICK
            }
            if (ends("roomid", "roomids", "room", "roomno", "roomnumber")) return Field.ROOM
            if (ends("playerids", "players", "roster", "roomplayer", "uids", "userids", "friendids", "memberids")) return Field.PLAYERS
            if (ends("guid", "uuid") || name in setOf("gamepid", "sessionpid", "payloadpid", "actualpid")) return null
            if (name == "pid") return if (PROCESS.containsMatchIn(line)) null else Field.PLAYER
            if (ends(
                    "playerid", "player", "uid", "userid", "accountid", "account", "roleid", "friendid", "memberid", "observerid",
                    "steamid", "steamid64", "localpid", "expectedpid", "livepid", "followfriend", "follow",
                    "sender", "recipient", "teammate",
                ) || name == "qq"
            ) {
                return Field.PLAYER
            }
            return null
        }

        /** Where the value that starts at [from] ends. */
        private fun valueAt(line: String, from: Int, field: Field): IntRange {
            val start = if (line.startsWith("Some(", from)) from + 5 else from
            var quoteAt = start
            while (line.getOrNull(quoteAt) == '\\') quoteAt++
            val slashes = quoteAt - start
            val quote = line.getOrNull(quoteAt)
            if (quote == '"' || quote == '\'') {
                return quoteAt + 1 until closingQuote(line, quoteAt + 1, slashes, quote)
            }
            if (field == Field.HEADER) return start until line.length
            val open = line.getOrNull(start)
            // Curly braces hold keys of their own; everything but a credential is looked at key by key.
            if (open == '[' || open == '(' || (open == '{' && field == Field.SECRET)) {
                val close = line.indexOf(if (open == '[') ']' else if (open == '{') '}' else ')', start)
                return start until if (close < 0) line.length else close
            }
            val end = if (field == Field.NICK) {
                // A name may contain spaces; it ends at the next punctuation mark or the next key.
                val stop = (start until line.length).firstOrNull { line[it] in ",;|)]}\"，；。）" } ?: line.length
                NEXT_FIELD.find(line.substring(start, stop))?.let { start + it.range.first } ?: stop
            } else {
                (start until line.length).firstOrNull { line[it].isWhitespace() || line[it] in ",;&|)]}\"'\\<，；。）" } ?: line.length
            }
            return start until end
        }

        private fun closingQuote(line: String, from: Int, slashes: Int, quote: Char): Int {
            for (at in from until line.length) {
                if (line[at] != quote) continue
                var before = 0
                while (at - 1 - before >= from && line[at - 1 - before] == '\\') before++
                if ((slashes == 0 && before % 2 == 1) || (slashes > 0 && before != slashes)) continue
                // A nickname may contain an apostrophe: more letters behind it means it is not the end.
                val next = line.getOrNull(at + 1)
                if (quote == '\'' && next != null && !next.isWhitespace() && next !in ",;)]}.，。；") continue
                return at - slashes
            }
            // No closing quote: rather cover too much.
            return line.length
        }

        /** Query parameters: harmless readable ones stay, of the others only the name does. */
        private fun hideQuery(spans: Spans, query: IntRange) {
            val text = spans.line.substring(query.first, query.last + 1).trimEnd { it in "),.;]}），。" }
            var at = query.first
            for (pair in text.split('&')) {
                val start = at
                at += pair.length + 1
                val cut = pair.indexOf('=')
                val name = if (cut < 0) "" else pair.substring(0, cut)
                val value = pair.substring(cut + 1)
                if (name.length > 32) {
                    spans.add(start, start + pair.length, Cover(GONE))
                    continue
                }
                val simple = value.length <= 24 && value.all { isAlnum(it) || it in "._-" }
                if (value.isEmpty() || (simple && name.lowercase() in KEPT_QUERY)) continue
                spans.add(start + pair.length - value.length, start + pair.length, Cover(GONE))
            }
        }

        /** A long run that keeps switching between cases and digits. Fingerprints and class names do not. */
        private fun looksRandom(text: String): Boolean = text.split('_', '-', '/').any { piece ->
            fun sort(c: Char) = if (c in '0'..'9') 0 else if (c in 'A'..'Z') 1 else 2
            val turns = piece.zipWithNext().count { (a, b) -> sort(a) != sort(b) }
            piece.length >= 16 && turns * 20 >= piece.length * 9 &&
                piece.count { it in '0'..'9' } >= 2 && piece.count { it in 'A'..'Z' } >= 2 && piece.count { it in 'a'..'z' } >= 2
        }

        private fun isAddress(line: String, start: Int, text: String): Boolean {
            val parts = text.split('.')
            val small = parts.mapNotNull { it.toIntOrNull() }.filter { it < 256 }
            if (parts.size != 4 || small.size != 4 || isDigit(line.getOrNull(start + text.length)) || small[0] == 0 || small[0] == 127) return false
            val left = line.substring(0, start)
            // Several makers write their system version like PHB110_14.0.0.201.
            if (left.contains(SYSTEM_VERSION) && !left.substringAfterLast(SYSTEM_VERSION).contains('，')) return false
            if (isAlnum(left.lastOrNull()) || left.endsWith('.') || IS_VERSION.containsMatchIn(left)) return false
            // 3.3.0.234 is most likely a version, unless it sits in an address or carries a port.
            val short = parts.take(3).all { it.length == 1 }
            return !short || left.endsWith("//") || line.getOrNull(start + text.length) == ':' || small.all { it == small[0] }
        }
    }
}
