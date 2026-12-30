package app.xingshu.installer

/**
 * What the home page says about the game and the core. Headline, the line below it and the to-dos
 * all follow from one [Case], so they cannot contradict each other.
 */
internal object HomeText {
    enum class Case {
        NO_GAME,
        GAME_AHEAD,
        GAME_BEHIND,
        LOCKED,
        UPGRADE,
        READY,
        SPEED_ONLY,
        /** Another version than the core is made for, neither clearly older nor newer. */
        MISMATCH,
        /** Another version than the last known manifest says; the server may know better. */
        OFFLINE,
        CONFLICT,
        /** [HelpText.coreStateText] says what is wrong and what to do. */
        NOT_READY,
        VANILLA,
        UNKNOWN,
    }

    enum class Todo { AUTHORIZE, UPGRADE, INSTALL, RECHECK }

    data class Facts(
        val hasGame: Boolean,
        val gameVersion: String = "",
        val installState: String = "",
        val running: Boolean = false,
        val authorized: Boolean = false,
        val speedOnly: Boolean = false,
        /** Game version the core manifest is made for, and where that manifest came from. */
        val coreGameVersion: String = "",
        val coreSource: String = "",
    )

    fun caseOf(facts: Facts): Case {
        val state = facts.installState
        fun compare(which: (String, String, String, String) -> Boolean) =
            which(facts.gameVersion, facts.coreGameVersion, facts.coreSource, state)
        return when {
            !facts.hasGame -> Case.NO_GAME
            compare(HelpText::gameAhead) -> Case.GAME_AHEAD
            compare(HelpText::gameBehind) && !(facts.authorized && facts.speedOnly) -> Case.GAME_BEHIND
            !facts.authorized -> Case.LOCKED
            state == "upgrade" -> Case.UPGRADE
            state == "installed" -> Case.READY
            facts.speedOnly || state == "speed_micro" -> Case.SPEED_ONLY
            // The manifest moved on after the scan; only a new scan can tell.
            state == "version_mismatch" && facts.gameVersion == facts.coreGameVersion -> Case.UNKNOWN
            state == "version_mismatch" -> if (facts.coreSource == "remote") Case.MISMATCH else Case.OFFLINE
            state == "conflict" -> Case.CONFLICT
            state == "vanilla" -> Case.VANILLA
            state in setOf("incompatible", "bad_catalog", "no_catalog", "no_bundle") -> Case.NOT_READY
            else -> Case.UNKNOWN
        }
    }

    fun headline(facts: Facts, enabledMods: Int, speedScale: Double): String {
        val case = caseOf(facts)
        return when {
            case == Case.NO_GAME -> "先安装《吉星派对》。"
            case == Case.GAME_AHEAD -> "游戏更新到 ${facts.gameVersion} 了，星枢还没有跟上。"
            facts.running -> "游戏正在运行中。"
            case == Case.GAME_BEHIND -> "请先更新游戏。"
            case == Case.LOCKED -> "可以直接启动原版游戏。"
            case == Case.UPGRADE -> "星枢核心有新版本。"
            case == Case.READY && enabledMods > 0 -> "一切就绪，$enabledMods 个模组已经待命。"
            case == Case.READY -> "核心已就绪，点下面方格开启模组。"
            case == Case.SPEED_ONLY -> "纯速微引擎已就绪（${String.format("%.1fx", speedScale)}）。"
            case == Case.MISMATCH -> "这一版游戏还不能用星枢。"
            case == Case.OFFLINE -> "还不能确认游戏版本。"
            case == Case.NOT_READY -> "游戏资源还没有准备好。"
            case == Case.UNKNOWN -> "还没有确认星枢核心的状态。"
            else -> "星枢核心尚未安装。"
        }
    }

    /** [ready] is the line about the installed core, [target] the version it can be updated to. */
    fun subline(facts: Facts, moduleCount: Int, updatableMods: Int, target: String, ready: String): String {
        val case = caseOf(facts)
        val versions = "星枢支持的是游戏 ${facts.coreGameVersion}，手机上是 ${facts.gameVersion}"
        return when {
            case == Case.NO_GAME -> "没有在这台手机上找到游戏。装好以后点击“重新检查”。"
            case == Case.GAME_AHEAD -> "请等待星枢更新。在此之前游戏可以照常玩，只是不载入需要插件的模组。"
            case == Case.GAME_BEHIND -> "$versions。更新游戏以后，才能安装星枢核心。"
            case == Case.LOCKED -> "如需安装官方插件或切换 $moduleCount 项模组，点击右上角完成 Root / 无线调试 / Shizuku 授权。"
            case == Case.UPGRADE -> "目标基线 $target 已就绪，可直接在下方一键升级，也可进游戏大厅内免权限热更。"
            case == Case.MISMATCH -> "$versions，暂时不能安装星枢核心。游戏可以照常玩。"
            case == Case.OFFLINE -> "没有连上星枢服务器，还不知道支不支持手机上的游戏 ${facts.gameVersion}。游戏可以照常玩。"
            case == Case.CONFLICT -> "同一位置有其他插件或改动过的文件，安装前会先问你要不要备份。"
            case == Case.NOT_READY -> "${HelpText.coreStateText(facts.installState)}。"
            case == Case.UNKNOWN -> "正在读取时请稍候。一直停在这里，请点击“重新检查”。"
            updatableMods > 0 -> "有 $updatableMods 个已装工坊模组发布了新版本，建议更新后再启动。"
            case == Case.READY -> ready
            else -> "纯启动器架构：未装核心时保持官方纯净原版，需要时随时一键装入并可无损还原。"
        }
    }

    /** Only what really works in this case; mod and launcher updates are listed on their own. */
    fun todosOf(facts: Facts): List<Todo> = when (caseOf(facts)) {
        // Authorized scanning also finds channels the launcher does not know by name.
        Case.NO_GAME -> if (facts.authorized) listOf(Todo.RECHECK) else listOf(Todo.RECHECK, Todo.AUTHORIZE)
        Case.LOCKED -> listOf(Todo.AUTHORIZE)
        Case.UPGRADE -> listOf(Todo.UPGRADE)
        Case.VANILLA, Case.CONFLICT -> listOf(Todo.INSTALL)
        Case.OFFLINE, Case.NOT_READY, Case.UNKNOWN -> listOf(Todo.RECHECK)
        Case.GAME_AHEAD, Case.GAME_BEHIND, Case.READY, Case.SPEED_ONLY, Case.MISMATCH -> emptyList()
    }

    /** Why installing the core cannot work right now, for the one line on the mods page. Null when it can. */
    fun cannotInstall(facts: Facts): String? = when (caseOf(facts)) {
        Case.GAME_AHEAD -> "请等待星枢更新，游戏可以照常玩"
        Case.GAME_BEHIND -> "请先更新游戏"
        Case.MISMATCH -> "暂不支持这一版游戏，游戏可以照常玩"
        Case.OFFLINE -> "没有连上星枢服务器，还不能确认游戏版本"
        Case.NOT_READY -> "游戏资源还没有准备好，请到主页查看"
        else -> null
    }

    fun recheckDetail(facts: Facts): String = when (caseOf(facts)) {
        Case.NO_GAME -> "装好游戏以后，再找一次。"
        Case.OFFLINE -> "连上网络以后，再确认一次支不支持这个版本。"
        Case.NOT_READY -> "按上面说的处理好以后，再检查一次。"
        else -> "重新读取游戏版本和核心状态。"
    }

    fun authorizeDetail(facts: Facts): String =
        "支持 Root / 本机无线调试（免 Root）/ Shizuku，" +
            if (facts.hasGame) "连接后即可装核心与开模组。" else "连接后能找到更多渠道的游戏。"

    fun installDetail(facts: Facts): String =
        if (caseOf(facts) == Case.CONFLICT) "会先列出冲突的文件，确认备份以后才安装。"
        else "启用 42 项官方模组的前置核心框架，安装前自动备份官方原版。"
}
