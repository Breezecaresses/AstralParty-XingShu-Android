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

    const val NATIVE_ANTI_CENSOR_ID = "original-artwork"

    val NATIVE_ANTI_CENSOR_MODULE = OfficialModule(
        id = NATIVE_ANTI_CENSOR_ID,
        name = "原版立绘反和谐",
        description = "不依赖星枢核心框架，直写游戏原生配置（Temp/bootstrap.apc）并解锁设置内官方「直播模式」开关；点开后纯净启动即自动反和谐且局内随时切换",
        group = "操作与画面",
    )

    val ALL: List<OfficialModule> = listOf(
        OfficialModule("hand-monitor", "手牌监视", "局内实时查看合作局队友手牌与剩余费用，支持头像旁轻叠展开或独立悬浮窗停靠", "对局信息"),
        OfficialModule("battle-stats", "对局统计", "局内实时统计伤害、星币、购牌与筹码抉择记录，支持简明与详尽双视图切换", "对局信息"),
        OfficialModule("auto-social", "自动化社交", "整合收到赠牌/治疗自动快捷致谢、头像点选自动点赞、结算自动截图与彩色动态名字", "快捷与娱乐"),
        OfficialModule("defense-hint", "防御与卡牌点数提示", "结合双方攻防与等效血量（含赤红之毒/食品中毒与减伤）直白提示出牌或闪避建议，并显示战斗牌点数明细", "战术推演"),
        OfficialModule("knockback-preview", "击飞预测", "战斗前与战斗中结合骰点、攻防分布与标记易伤，实时计算击飞怪物概率与期望伤害", "战术推演"),
        OfficialModule("monster-action", "怪物行动可视", "地图上实时推演怪物 10 格索敌路径、服务端投骰步数、分支选路与主动技能冷却（灵感致谢原作者 一路走来 / Glyceryl6）", "战术推演"),
        OfficialModule("free-camera", "自由镜头", "局内自由拖拽平移与缩放棋盘视角，随时俯瞰全局路线与怪物分布", "操作与画面"),
        OfficialModule("game-speed", "游戏变速", "局内流畅倍速调节，并整合思考倒计时倍率与标点停留时间延长", "操作与画面"),
        OfficialModule("thinking-time", "思考时间", "延长局内本地行动计时与标点提示时长，在加速模式下也能从容决策", "操作与画面"),
        OfficialModule("action-guard", "战局守护", "持续监视局内动作响应与连接状态，异常卡住时自动保护并协助安全恢复", "对局信息"),
        OfficialModule("replay-player", "局内录像", "支持在游戏内随时加载并回放对局录像，方便复盘每轮出牌与事件细节", "对局信息"),
        OfficialModule("static-portraits", "立绘替换", "支持自定义角色立绘、卡面与动态素材显示设置，轻松适配社区资源包", "操作与画面"),
        OfficialModule("select-map-name", "选人地图提示", "在选人准备界面右侧醒目标注当前地图与模式名称，避免选错针对性角色", "战术推演"),
        OfficialModule("player-star-buffs", "角色Buff显示", "在角色头像星标区域清晰展示疾行、角色专属、攻防增益与减益状态，支持分类筛选", "对局信息"),
        OfficialModule("megath-damage", "游戏理解", "对照《吉星派对焚决 v1.3》核验：整合芬妮二选一透视、梅加斯轰炸、米米补货与治愈衰减，以及美工刀/箭袋飞镖/标靶/星光叠加伤害计算", "战术推演"),
        OfficialModule("player-combat-hud", "角色状态头顶显示", "在棋盘角色头顶与头像下方直观展示技能冷却、血量、攻防与移速，支持位置微调", "对局信息"),
        OfficialModule("credit-guard", "信誉分与车队", "房间与局内实时显示星枢社区信誉分与拔线率，支持点赞、拉黑、高信誉密码开房与自动跟房", "对局信息"),
        OfficialModule("lazy-helper", "懒人助手", "大厅空闲时按账号独立开关自动买每日免费/星币商品，并领取日常周常、通行证、邮件与非自选随机箱", "快捷与娱乐"),
        OfficialModule("hand-organizer", "手牌整理", "原生手牌筛选（全部/效果/战斗/可出）、6 维防误合合并与数量角标（×N）、视觉分类/费用排序与双皮肤悬浮栏（灵感致谢原作者 一路走来 / Glyceryl6）", "操作与画面"),
        OfficialModule("action-assist", "行动辅助", "使用遥控骰子或选点数技能时，在点数上方按岔路方向分色预览落点地块、移速修正真实步数、路线筛选胶囊栏与棋盘实时路线高亮", "战术推演"),
        NATIVE_ANTI_CENSOR_MODULE,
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
        if (seen.add(NATIVE_ANTI_CENSOR_ID)) {
            result.add(NATIVE_ANTI_CENSOR_MODULE)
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
