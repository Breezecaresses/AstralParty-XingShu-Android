package app.xingshu.installer

/**
 * Pure wording and decisions behind "写反馈", "检查与反馈" and the update-day notice on the home page.
 * Nothing here may contain an account: the version text is public once a feedback is sent.
 */
internal object HelpText {
    data class QqGroup(val label: String, val number: String)

    /** Same three groups as the desktop launcher and the website. */
    val QQ_GROUPS = listOf(
        QqGroup("一群", "1080908767"),
        QqGroup("二群", "1022045661"),
        QqGroup("测试群", "540929823"),
    )

    /** Longest version text the feedback service accepts. */
    const val VERSION_MOST = 48

    /** `TapTap / 官服` -> `TapTap`, `B站 (哔哩哔哩)` -> `B站`. Never the package name. */
    fun shortChannel(label: String): String =
        label.substringBefore(" / ").substringBefore(" (").substringBefore("（").trim()

    /**
     * Installed plugin for display. Null means it could not be told (no authorization yet, or files
     * nobody knows); only a verified original game counts as "not installed", which is empty.
     */
    fun pluginVersion(installState: String, installedRuntimeVersion: String): String? = when {
        installedRuntimeVersion.isNotBlank() -> CoreRuntimeSpec.shortVersionLabel(installedRuntimeVersion)
        installState == "vanilla" || installState == "speed_micro" -> ""
        else -> null
    }

    private fun pluginText(plugin: String?) = when {
        plugin == null -> "插件未知"
        plugin.isBlank() -> "无插件"
        else -> plugin.trim()
    }

    /** `v0.4.0 / r9.05 / 游戏 3.4.0 / TapTap`, spelled like the desktop launcher's. */
    fun versionShort(launcher: String, plugin: String?, game: String, channel: String): String =
        listOf(
            "v${launcher.trim()}",
            pluginText(plugin),
            if (game.isBlank()) "" else "游戏 ${game.trim()}",
            shortChannel(channel),
        ).filter { it.isNotBlank() }.joinToString(" / ").take(VERSION_MOST).trimEnd(' ', '/')

    /** The line shown on the page and copied by "复制"; roomier than the one in the form. */
    fun versionLine(launcher: String, plugin: String?, game: String, channel: String): String =
        listOf(
            "启动器 ${launcher.trim()}",
            if (plugin == null) "插件版本未读到" else if (plugin.isBlank()) "未安装插件" else "插件 ${plugin.trim()}",
            if (game.isBlank()) "" else "游戏 ${game.trim()}",
            shortChannel(channel),
        ).filter { it.isNotBlank() }.joinToString("，")

    /** Phone and system, kept out of the version field because it has no room for them. */
    fun phoneText(manufacturer: String, model: String, androidRelease: String): String {
        val maker = manufacturer.trim()
        val name = model.trim()
        val phone = if (maker.isEmpty() || name.startsWith(maker, ignoreCase = true)) name else "$maker $name"
        return listOf(phone.take(60), if (androidRelease.isBlank()) "" else "安卓 ${androidRelease.trim().take(12)}")
            .filter { it.isNotBlank() }
            .joinToString("，")
    }

    /** What an [ChannelEntry.installState] means for the player. */
    fun coreStateText(installState: String): String = when (installState) {
        "vanilla" -> "当前为官方纯净原版（按需安装）"
        "speed_micro" -> "正在使用纯速微引擎，没有安装星枢插件"
        "version_mismatch" -> "游戏版本和星枢支持的版本不同，暂时不能安装"
        "conflict" -> "同一位置有其他插件或改动过的文件，安装前需要先备份整理"
        "incompatible", "bad_catalog" -> "游戏资源和星枢支持的不一致，请先用游戏自带的功能修复资源"
        "no_catalog", "no_bundle" -> "没有找到游戏资源，请先打开游戏更新资源并进入大厅一次"
        else -> "授权后才能确认是否已安装"
    }

    private fun numbersOf(version: String): List<Int> =
        version.split(Regex("""[^0-9]+""")).filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: 0 }

    /** Whether game version [a] is newer than [b], compared only as far as [b] is written. */
    fun newerGame(a: String, b: String): Boolean {
        val left = numbersOf(a)
        val right = numbersOf(b)
        if (left.isEmpty() || right.isEmpty()) return false
        for (i in right.indices) {
            val x = left.getOrElse(i) { 0 }
            if (x != right[i]) return x > right[i]
        }
        return false
    }

    /**
     * True only when it is certain that the game moved on and XingShu has not: the game version was
     * read from the system, and the supported version came from the server in this session. The
     * manifest baked into the app and the one cached on disk may simply be old, so they stay silent.
     */
    fun gameAhead(gameVersion: String, coreGameVersion: String, coreSource: String, installState: String): Boolean =
        coreSource == "remote" &&
            (installState == "version_mismatch" || installState == "unverified") &&
            newerGame(gameVersion, coreGameVersion)

    /** The other way round, just as certain: XingShu needs a newer game than the one on this phone. */
    fun gameBehind(gameVersion: String, coreGameVersion: String, coreSource: String, installState: String): Boolean =
        coreSource == "remote" &&
            (installState == "version_mismatch" || installState == "unverified") &&
            newerGame(coreGameVersion, gameVersion)

    /** `xingshu://feedback`, sent by the button inside the game. Anything behind it is ignored. */
    fun isFeedbackLink(rawUri: String?): Boolean {
        val text = rawUri?.trim().orEmpty()
        val scheme = text.indexOf("://")
        if (scheme < 0 || !text.substring(0, scheme).equals("xingshu", ignoreCase = true)) return false
        return text.substring(scheme + 3).takeWhile { it != '/' && it != '?' && it != '#' }.equals("feedback", ignoreCase = true)
    }
}
