package app.xingshu.installer

import java.util.Locale

/**
 * Canonical catalog and dynamic resolver for modular official XingShu features that map 1:1 to
 * `xingshu/plugins/xingshu.launcher.<id>.module` markers inside the Android game data folder.
 */
object OfficialModulesCatalog {
    data class OfficialModule(
        val id: String,
        val name: String,
        val description: String,
        val group: String,
    )

    val ALL: List<OfficialModule> = listOf(
        OfficialModule("hand-monitor", "手牌监视", "局内手牌入口与已授权合作局队友同步", "对局信息"),
        OfficialModule("battle-stats", "对局统计", "局内统计挂件与对局数据", "对局信息"),
        OfficialModule("auto-social", "自动化社交", "整合局内快捷致谢、头像自动点赞与结算自动截图", "快捷与娱乐"),
        OfficialModule("defense-hint", "防御与卡牌点数提示", "本人防御/闪避所需点数参考，以及战斗卡牌打出后点数与加成明细", "战术推演"),
        OfficialModule("knockback-preview", "击飞预测", "局内击飞概率参考", "战术推演"),
        OfficialModule("monster-action", "怪物行动可视", "地图上实时显示怪物10格索敌推演、投掷点数、移动路径选择与主动技能冷却", "战术推演"),
        OfficialModule("free-camera", "自由镜头", "镜头移动、缩放与地图查看", "操作与画面"),
        OfficialModule("game-speed", "游戏变速", "独立的游戏内变速设置", "操作与画面"),
        OfficialModule("thinking-time", "思考时间", "局内本地计时显示调整", "操作与画面"),
        OfficialModule("action-guard", "战局守护", "本地战局状态监视与重连设置", "对局信息"),
        OfficialModule("replay-player", "局内录像", "游戏内回放播放面板", "对局信息"),
        OfficialModule("static-portraits", "立绘替换", "独立的立绘与动态资源显示设置", "操作与画面"),
        OfficialModule("select-map-name", "选人地图提示", "在选人界面右侧显示当前地图名称", "战术推演"),
        OfficialModule("player-star-buffs", "角色Buff显示", "在左侧角色头像⭐区域显示疾行与角色专属 Buff 图标，支持分类筛选", "对局信息"),
        OfficialModule("megath-damage", "游戏理解", "整合芬妮潜能二选一透视、梅加斯技能伤害、米米星币与治愈预测，以及全角色美工刀/标靶/星光叠加伤害计算（可拖动调节）", "战术推演"),
        OfficialModule("player-combat-hud", "角色状态头顶显示", "在棋盘玩家角色上方显示技能冷却、血量、攻防与最终移速（可调节位置）", "对局信息"),
        OfficialModule("credit-guard", "信誉分与车队", "局内显示星枢社区信誉分与拔线率，支持点赞、拉黑、星枢反馈、高信誉开房、自动跟房与组队", "对局信息"),
        OfficialModule("lazy-helper", "懒人助手", "大厅自动领取每日免费与星币商品、周常/活跃度/成就、通行证、邮件、活动签到与非自选随机箱", "快捷与娱乐"),
    )

    val GROUPS: List<String> = listOf("全部", "对局信息", "战术推演", "操作与画面", "快捷与娱乐")

    private val FALLBACK_BY_ID: Map<String, OfficialModule> = ALL.associateBy { it.id }

    val CANONICAL_IDS: Set<String> = ALL.map { it.id }.toSet()

    val RETIRED_IDS: Set<String> = setOf(
        "monster-targeting",
        "monster-cooldown",
        "battle-card-points",
        "card-points",
        "quick-thanks",
        "avatar-praise",
        "star-coin-shop",
        "settlement-capture",
        "settlement-screenshot",
        "custom-lobby-bg",
    )

    private val SAFE_ID = Regex("^[a-z0-9-]{2,48}$")

    fun isSafeId(id: String): Boolean = SAFE_ID.matches(id)

    fun inferGroup(id: String, categoryLabel: String = ""): String {
        FALLBACK_BY_ID[id]?.let { return it.group }
        val hint = categoryLabel.trim()
        if (hint in GROUPS && hint != "全部") return hint
        return "扩展功能"
    }

    internal fun resolveActiveModules(
        remote: List<CoreRuntimeSpec.OfficialModuleSpec>,
        workshopMods: List<AndroidWorkshopClient.WorkshopMod> = emptyList(),
    ): List<OfficialModule> {
        val base = if (remote.isNotEmpty()) {
            remote.map { spec ->
                val cleanId = spec.id.trim().lowercase(Locale.ROOT)
                OfficialModule(
                    id = cleanId,
                    name = spec.name,
                    description = spec.description,
                    group = spec.group.ifBlank { inferGroup(cleanId) },
                )
            }
        } else {
            ALL
        }

        val result = ArrayList<OfficialModule>(base.size + 4)
        val seen = LinkedHashSet<String>()
        for (mod in base) {
            val cleanId = mod.id.trim().lowercase(Locale.ROOT)
            if (!isSafeId(cleanId) || RETIRED_IDS.contains(cleanId)) continue
            if (seen.add(cleanId)) {
                result.add(if (cleanId == mod.id) mod else mod.copy(id = cleanId))
            }
        }

        for (ws in workshopMods) {
            if (!ws.id.startsWith("xingshu.launcher.")) continue
            val slug = ws.id.removePrefix("xingshu.launcher.").trim().lowercase(Locale.ROOT)
            if (!isSafeId(slug) || RETIRED_IDS.contains(slug) || !seen.add(slug)) continue
            result.add(
                OfficialModule(
                    id = slug,
                    name = ws.name.ifBlank { slug },
                    description = ws.description,
                    group = inferGroup(slug, ws.categoryLabel),
                )
            )
        }
        return result
    }

    fun groupsFor(modules: List<OfficialModule>): List<String> =
        listOf("全部") + modules.map { it.group.ifBlank { "扩展功能" } }.distinct()

    fun idsCsv(modules: List<OfficialModule>): String = toSafeCsv(modules.map { it.id })

    fun allIdsCsv(): String = ALL.joinToString(",") { it.id }

    fun toSafeCsv(ids: Collection<String>): String =
        ids.map { it.trim().lowercase(Locale.ROOT) }.filter { isSafeId(it) }.distinct().joinToString(",")
}
