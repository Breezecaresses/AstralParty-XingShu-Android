package app.xingshu.installer

/**
 * Desktop Hub v2-aligned 4 primary tabs + pushable full-screen sub-page routes.
 */
enum class NavTab(val label: String, val glyphKey: String) {
    HOME("主页", "home"),
    MODS("模组", "mods"),
    DATA("数据", "ranking"),
    TOOLS("工具", "more"),
}

sealed class SubPage(val title: String) {
    data object Settings : SubPage("设置")
    data class GameLook(val initialTab: String = "lobbybg") : SubPage("游戏外观")
    data object SpeedEngine : SubPage("纯速微引擎")
    data object Diagnostics : SubPage("检查与反馈")
    /** Null [seed]: just open the page. Otherwise start writing with what is already known. */
    data class Feedback(val seed: FeedbackSeed? = null) : SubPage("问题反馈")
    data object GameAccounts : SubPage("游戏账号")
    data object InstallRecords : SubPage("安装记录与备份")
    data object UiDebug : SubPage("界面与字体调试")
    data class Codex(val book: String) : SubPage(
        when (book) {
            "characters" -> "角色图鉴"
            "cards" -> "卡牌图鉴"
            "chips" -> "筹码图鉴"
            "maps" -> "地图与场地"
            else -> "图鉴"
        }
    )
    data class WorkshopDetail(val modId: String) : SubPage("模组详情")
    data class WebPortal(val pageTitle: String, val url: String) : SubPage(pageTitle)
}

data class SnackbarAction(
    val label: String,
    val onAction: () -> Unit,
)

data class HotHeroItem(
    val heroId: Int,
    val name: String,
    val picks: Int,
    val pickRatePct: Float,
    val winRatePct: Float,
)

data class CareerStatsSummary(
    val nick: String = "",
    val level: Int = 0,
    val totalMatches: Int = 0,
    val wins: Int = 0,
    val observedAt: String = "",
) {
    val winRatio: Float
        get() = if (totalMatches > 0) (wins.toFloat() / totalMatches.toFloat()).coerceIn(0f, 1f) else 0f
}
