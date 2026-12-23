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
        OfficialModule("hand-organizer", "手牌整理", "原生手牌筛选（全部/效果/战斗/可出）、6 维防误合合并与数量角标（×N）、视觉分类/费用排序与双皮肤悬浮栏（灵感致谢原作者 一路走来 / Glyceryl6）", "操作与画面"),
        OfficialModule("action-assist", "行动辅助", "移动顶部目的地导航条与多岔口一键直达、镜头预览、遥控骰子/手牌悬浮分色落点预览、移速 Buff 徽章、隐藏升星提示与自动跳店/放怪", "战术推演"),
        OfficialModule("friend-watch", "好友一键观战", "好友与房间列表按需点击「观战」直进已开局房间（零后台串房探测），内置串房隔离与 RPC 异常护盾、自动跟随被点好友、房号/观战码直达与顶部安全退出条", "对局信息"),
        OfficialModule("battle-stats", "对局伤害统计", "局内实时统计各玩家输出、实际伤害、承伤、治疗、星币与星枢综合评分，支持自由缩放停靠", "对局信息"),
        OfficialModule("shop-tracker", "商店购牌追踪", "独立追踪 PVE/PVP/贩卖机/植物商店货架、已购卡牌与队友 ATM 转账记录；幽魂暗巷糖果机己方透视在售卡牌、森秋幻境植物商店展示可购卡池，他人逛店弹出原生选卡框", "对局信息"),
        OfficialModule("chip-tracker", "筹码选择追踪", "独立追踪全员蓝/紫/金筹码三选一与刷新历史，队友选筹码弹出多人同屏官方圆形徽章并支持自定义品质配色", "对局信息"),
        OfficialModule("defense-hint", "防御闪避提示助手", "结合双方攻防与等效血量（含毒伤与减伤），在选牌与掷骰阶段给出出牌防御或闪避建议", "战术推演"),
        OfficialModule("combat-card-points", "战斗牌点数提示", "战斗中实时显示双方原生出牌卡面、卡牌准确点数明细、双全力攻击提醒与实时判定骰", "战术推演"),
        OfficialModule("knockback-preview", "击飞预测", "结合骰点、攻防分布与标记易伤，纯粹计算击飞怪物概率与期望伤害（已与怪物状态彻底解耦）", "战术推演"),
        OfficialModule("monster-route", "怪物索敌路线", "基于全量 4.3 万次 PVE 实测重构：回合初/本格战后按红＞黄＞绿起步，途中分叉过滤身后目标按最近前方→同距1~4号位顺位逐岔口推演（适配罪证/锁定/隐匿/嘲讽，致谢 一路走来 / Glyceryl6）", "战术推演"),
        OfficialModule("monster-fork-arrows", "分叉路口走向箭头", "在棋盘每个分叉路口直接绘制高对比度红（第1优先）/ 黄（第2优先）/ 绿（第3优先）方向箭头与顺位序号，覆盖全官服地图并支持局内一键隐藏", "战术推演"),
        OfficialModule("landing-threat-count", "落点受击预警", "在寻路与遥控骰子的最终落点上实时显示有几只怪物能打到你，悬停落点展开每只威胁怪的步数与判定原因", "战术推演"),
        OfficialModule("monster-status", "怪物状态", "在怪物头顶独立显示实时血量、攻防、是否可反击与主动技能冷却，支持 4 项分别开关，不绑定击飞预测", "战术推演"),
        OfficialModule("event-spawn-preview", "事件刷怪预警", "独立标注未来 2 回合内地图事件刷怪点位，支持自定义顶部胶囊与横幅位置；卸载后彻底移除", "战术推演"),
        OfficialModule("megath-damage", "角色伤害理解", "对照《吉星派对焚决 v1.3》：梅加斯轰炸、米米补货与治愈衰减，以及美工刀/箭袋飞镖/标靶/星光全角色叠加伤害计算", "战术推演"),
        OfficialModule("skill-choice-showcase", "技能选牌透视", "队友发动艾玛三选一、芬妮事件二选一或奖励选牌时，居中弹出游戏原生卡框实时透视并高亮选定项", "对局信息"),
        OfficialModule("party-detector", "组队开黑查询", "在房间等待、选人与局内实时识别玩家是否组队及谁与谁同队（官方组队字段 + 近期同场战绩 + 同星社），分色标出 A组/B组", "对局信息"),
        OfficialModule("credit-guard", "信誉分与车队", "房间与局内实时显示星枢社区信誉分与拔线率，支持点赞、拉黑、高信誉密码开房与自动跟房", "对局信息"),
        OfficialModule("player-combat-hud", "角色状态头顶显示", "在棋盘角色头顶与头像下方直观展示技能冷却、血量、攻防与移速图标，支持位置微调", "对局信息"),
        OfficialModule("player-star-buffs", "角色Buff显示", "在角色头像星标区清晰展示疾行、专属、攻防增益与减益状态，支持分类筛选与位置调整", "对局信息"),
        OfficialModule("select-map-name", "选人地图提示", "在选人准备界面右侧醒目标注当前地图与模式名称，避免选错阵容角色", "战术推演"),
        OfficialModule("free-camera", "自由镜头", "局内自由拖拽平移与缩放棋盘视角，支持点击头像平滑跳转至角色位置并保持缩放", "操作与画面"),
        OfficialModule("game-speed", "游戏变速", "局内流畅倍速调节（托管/原生双引擎）、标点停留延长与内置真实时钟思考时间（1x~20x，默认贴合官服 ≤145s 上限确保跑满）", "操作与画面"),
        OfficialModule("action-guard", "战局守护", "持续监视局内动作响应与连接状态，异常卡住时自动保护并协助安全恢复", "对局信息"),
        OfficialModule("replay-player", "局内录像", "随时在游戏内加载并回放本地或云端对局录像，方便复盘每轮细节", "对局信息"),
        OfficialModule("static-portraits", "立绘替换", "自定义角色立绘、卡面与动态素材显示设置，适配社区立绘与卡面资源包", "操作与画面"),
        OfficialModule("lobby-background", "自定义大厅背景", "无损挂载自定义大厅视频/图片/USM/VKVLoop 素材，独立按需安装，不写死进核心框架", "操作与画面"),
        OfficialModule("auto-thanks", "自动快捷致谢", "收到队友赠牌、星币转账或治疗时自动触发原生快捷感谢表情与语音回应", "快捷与娱乐"),
        OfficialModule("auto-praise", "结算自动点赞", "头像旁点选标记，结算时自动为选中的真人玩家点赞，支持图标缩放与偏移微调", "快捷与娱乐"),
        OfficialModule("auto-screenshot", "结算自动截图", "对局结算战绩界面稳定后自动保存高清 PNG 战绩截图，每局仅保存一次", "操作与画面"),
        OfficialModule("color-nickname", "彩色动态名字", "修复彩色昵称截断并支持动态流光渐变、范围切换与粗体/斜体/下划线样式", "快捷与娱乐"),
        OfficialModule("lazy-helper", "懒人助手", "大厅空闲时按账号独立开关自动买每日免费/星币商品，并领取日常周常、通行证、邮件与非自选随机箱", "快捷与娱乐"),
        NATIVE_ANTI_CENSOR_MODULE,
    )

    val GROUPS: List<String> = listOf("全部", "对局信息", "战术推演", "操作与画面", "快捷与娱乐")

    private val FALLBACK_BY_ID: Map<String, OfficialModule> = ALL.associateBy { it.id }

    val CANONICAL_IDS: Set<String> = ALL.map { it.id }.toSet()

    val RETIRED_IDS: Set<String> = setOf(
        "monster-action",
        "auto-social",
        "monster-targeting",
        "monster-cooldown",
        "monster-skill-cd",
        "thinking-time",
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
