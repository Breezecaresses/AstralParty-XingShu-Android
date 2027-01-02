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
        OfficialModule("hand-monitor", "手牌监视", "局内实时查看合作局队友的手牌：点击左侧玩家栏的卡背即可展开牌面，也可以使用独立的悬浮窗", "对局信息"),
        OfficialModule("hand-organizer", "手牌整理", "在手牌上方显示手牌张数，以及攻、守、效各有几张，点击其中一类可以只看这一类；支持合并相同的牌、按类型排列，面板有书签、横条、浮标三种样式可选。只改变显示，不改变手牌的实际顺序（灵感致谢原作者 一路走来 / Glyceryl6）", "操作与画面"),
        OfficialModule("action-assist", "行动辅助", "全面行动寻路辅助：移动顶部目的地导航条（点一下预览，再点一下自动走到目的地）、镜头选点预览、遥控骰子/命运的指引手牌悬浮与选点分色落点预览、移动按钮旁的移动速度加成、隐藏升星提示，以及星币不够时自动离开卡牌、筹码、糖果和植物商店（默认开启，买得起任何一样时不会离开；可在星枢面板的「自动跳过」里关闭）", "战术推演"),
        OfficialModule("friend-watch", "好友一键观战", "好友与房间列表按需点击「观战」直进已开局房间（零后台串房探测），内置串房隔离与 RPC 异常护盾、自动跟随被点好友、房号/观战码直达与顶部安全退出条", "对局信息"),
        OfficialModule("battle-stats", "对局伤害统计", "局内实时统计各玩家输出、实际伤害、承伤、治疗、星币、转账（含商店代付与角色技能转账）与星枢综合评分；领奖台、赛跑、左栏拉开三种样式可切换，大小和位置可调，结算后可查看本局战报并保存图片", "对局信息"),
        OfficialModule("shop-tracker", "商店购牌追踪", "独立追踪 PVE/PVP/贩卖机/植物商店完整货架、已购卡牌与队友 ATM 转账记录；幽魂暗巷糖果机己方进店透视在售卡牌、森秋幻境植物商店展示可购卡池与建筑效果，他人逛店时在其手牌旁或屏幕右侧列出货架并标出购买的卡牌，弹窗可拖动、可调透明度，电脑上单击右键、手机上点“×”即可关闭", "对局信息"),
        OfficialModule("chip-tracker", "筹码选择追踪", "独立追踪全员蓝/紫/金筹码三选一与刷新历史，队友选筹码时在其手牌旁或屏幕右侧列出可选的筹码，选完后标出选中的那个，弹窗可拖动、可调透明度，电脑上单击右键、手机上点“×”即可关闭；记录窗口支持自定义品质配色", "对局信息"),
        OfficialModule("defense-hint", "防御闪避提示助手", "结合双方攻防点数与等效血量（含赤红之毒/食品中毒与减伤），自己进攻时建议出哪张攻击牌，被攻击时建议出哪张防御牌、选防御还是闪避，写出各有多大机会，并给建议出的手牌描上绿边；战斗界面有贴着原版、顶上记分牌、手边一条三种样式可切换，大小可调，后两种还可调位置", "战术推演"),
        OfficialModule("combat-card-points", "战斗牌点数提示", "战斗中实时展示双方原生出牌卡面、卡牌准确点数明细、收窄后数值、全力攻击的加成提示与实时判定骰；战斗界面有贴着原版、顶上记分牌、手边一条三种样式可切换，大小和位置可调", "战术推演"),
        OfficialModule("combat-detail-hud", "更详细的进战数据", "被挑战确认与战斗中，以游戏原生 Buff/筹码/技能/反击图标徽章（悬停或按住看完整描述）或详细卡片展示双方摩西精密/破绽、充能与气垫、鼠鼠护盾、反击与怪物标记等关键状态，并支持战斗角色额外 Buff 特效与按名字排除过滤；战斗界面有贴着原版、顶上记分牌、手边一条三种样式可切换，大小和位置可调（灵感致谢 BattleBuffDisplay 原作者 一路走来 / Glyceryl6）", "战术推演"),
        OfficialModule("knockback-preview", "击飞预测", "战斗前与战斗中结合骰点、攻防分布与标记易伤，纯粹计算击飞怪物概率与期望伤害（已与怪物状态彻底解耦），怪物的骰子按统计出来的不均匀比例计算；战斗界面有贴着原版、顶上记分牌、手边一条三种样式可切换，大小和位置可调", "战术推演"),
        OfficialModule("monster-route", "怪物索敌路线", "基于全量 4.3 万次 PVE 实测重构：回合初/本格战后按红＞黄＞绿起步，途中分叉过滤身后目标按最近前方→同距1~4号位顺位逐岔口推演（适配罪证/锁定/隐匿/嘲讽，致谢 一路走来 / Glyceryl6）", "战术推演"),
        OfficialModule("monster-fork-arrows", "分叉路口走向箭头", "在棋盘每个分叉路口直接绘制红（1）/黄（2）/绿（3）优先走向箭头与序号，自动适配全部 23 张官方地图及自由镜头缩放，对局中可用屏幕右侧的“提示”按钮收起，另有独立设置页", "战术推演"),
        OfficialModule("landing-threat-count", "落点受击预警", "在寻路与遥控骰子的最终落点上实时显示有几只怪物能打到你，悬停落点展开每只威胁怪的步数与判定原因", "战术推演"),
        OfficialModule("monster-status", "怪物状态", "在怪物名上方显示它自己的像素头像与编号、主动技能冷却、预计击飞奖励和反击图标，4 项可分别开关，不绑定击飞预测", "战术推演"),
        OfficialModule("event-spawn-preview", "事件刷怪预警", "预告近 2 轮由地图事件出现的怪物：落点上显示半透明像素小人，并写明剩余轮数和名称，顶部另有一条汇总；玩家倒下、触发事件等使进度变化时随之更新，透明度和大小可以调整", "战术推演"),
        OfficialModule("megath-damage", "角色伤害理解", "在攻击力后面写出筹码还会加多少，点一下可以只留这个数字；其他筹码的效果、梅加斯轰炸和米米补货的预测放在屏幕右边", "战术推演"),
        OfficialModule("skill-choice-showcase", "技能选牌透视", "队友发动艾玛「可能性」三选一、芬妮「潜能激发」事件二选一或奖励选牌时，在其手牌旁或屏幕右侧列出可选项，选完后标出选定项，弹窗可拖动、可调透明度，电脑上单击右键、手机上点“×”即可关闭", "对局信息"),
        OfficialModule("party-detector", "组队开黑查询", "在房间、选人和对局里标出谁和谁是一起组队的（组队/可能组队/同星社，同色为同组），同时识别同房玩家是否使用星枢（星枢在线/星枢用户）或检测到协议特征的其他模组/插件启动器", "对局信息"),
        OfficialModule("credit-guard", "信誉分与车队", "房间与局内实时显示星枢社区信誉分与拔线率，支持点赞、拉黑、高信誉密码开房与自动跟房", "对局信息"),
        OfficialModule("player-combat-hud", "角色状态头顶显示", "在棋盘角色头顶和左侧玩家栏显示技能冷却、攻防与移速，头顶还显示血量；支持调整大小和位置", "对局信息"),
        OfficialModule("player-star-buffs", "角色Buff显示", "在左侧玩家栏显示每位玩家的 Buff 图标，并标出美工刀、肾上腺素等关键筹码；可以选择显示哪些，也可以调整大小和位置", "对局信息"),
        OfficialModule("select-map-name", "选人地图提示", "在选人准备界面右侧醒目标注当前地图与模式名称，避免选错阵容角色", "战术推演"),
        OfficialModule("free-camera", "自由镜头", "局内自由拖拽平移与缩放棋盘视角，支持点击头像平滑跳转至角色位置并保持缩放", "操作与画面"),
        OfficialModule("game-speed", "游戏变速", "局内流畅倍速调节（托管/原生双引擎）、标点停留延长与内置真实时钟思考时间（1x~20x，默认贴合官服 ≤145s 上限确保跑满）", "操作与画面"),
        OfficialModule("action-guard", "战局守护", "持续监视局内动作响应与连接状态，异常卡住时自动保护并协助安全恢复", "对局信息"),
        OfficialModule("replay-player", "局内录像", "随时在游戏内加载并回放本地或云端对局录像，方便复盘每轮细节", "对局信息"),
        OfficialModule("portrait-choice", "立绘版本", "给单个角色或单套皮肤指定用纯真天使还是正常版立绘，官方改过的旧版也能选，其他的仍按游戏的设置显示。旧版图片在查看或选用时从吉星派对 bwiki 下载。其他玩家看到的不变", "操作与画面"),
        OfficialModule("card-art-choice", "自定义手牌", "给单张手牌或事件牌指定自定义图片或强制恢复原版卡面；支持局内看图点选、原版与自定义同屏对比、自动裁剪适配与局内实时刷新。其他玩家看到的不变", "操作与画面"),
        OfficialModule("static-portraits", "立绘替换", "自定义角色立绘、卡面与动态素材显示设置，适配社区立绘与卡面资源包", "操作与画面"),
        OfficialModule("lobby-background", "自定义大厅背景", "无损挂载自定义大厅视频/图片/USM/VKVLoop 素材，独立按需安装，不写死进核心框架", "操作与画面"),
        OfficialModule("auto-thanks", "自动快捷致谢", "收到队友赠牌、星币转账或治疗时自动触发原生快捷感谢表情与语音回应", "快捷与娱乐"),
        OfficialModule("auto-praise", "结算自动点赞", "对局中按 Esc 或点左上角的菜单，在“这局的人”里选择结算时为哪些真人玩家点赞；图标可以换成“祝”", "快捷与娱乐"),
        OfficialModule("auto-screenshot", "结算自动截图", "对局结算战绩界面稳定后自动保存高清 PNG 战绩截图，每局仅保存一次", "操作与画面"),
        OfficialModule("color-nickname", "彩色动态名字", "修复局内与统计界面彩色昵称截断；提供「动态流光」与「自定义炫彩」双模式，内置 55 种纯色、49 组渐变、6 种特效、11 档字号、3 种渐变方向、6 种花字与分段字号/透明度，支持按账号 UID 独立保存自定义本地显示名并全界面零闪烁生效", "快捷与娱乐"),
        OfficialModule("lazy-helper", "懒人助手", "回到大厅空闲时按账号独立开关自动购买每日免费与星币商品，并领取游戏里能点到的周常、成就、通行证、邮件、活动签到与非自选随机箱；没有开放的不会领", "快捷与娱乐"),
        OfficialModule("voice-subtitle", "角色语音字幕", "对局中角色说话时在画面上显示中文台词，可选底部字幕、底部对话条、头顶气泡与右侧发言 4 种样式，支持 30%–100% 不透明度、可选日文双语对照、自动避让手牌与窗口及 F6 实时调整条（作者致谢：南瓜马车；台词按 CC BY-SA 4.0 许可提供）", "操作与画面"),
        OfficialModule("fps-unlock", "帧率解锁", "解除游戏帧率上限与垂直同步限制，可选 90 / 120 / 144 / 240 / 不限，选关闭即恢复游戏默认设置；支持 F10 与悬浮球快捷切换，不读取或修改任何对局数据（作者致谢：南瓜马车）", "操作与画面"),
        OfficialModule("room-record-helper", "房间记录助手", "跨重启记忆并预填充建房模式、地图、难度、思考时间、剧情跳过与 1–6 位纯数字密码；提供最多 4 组「一键快捷建房」漫画预设条，并内置自定义房间房主「缺人不补人机直接开局」开关与等待房原生切换行（灵感致谢：AutoDifficulty / NoBotMod）", "快捷与娱乐"),
        OfficialModule("popup-skip-boost", "弹窗跳过加速", "冷启动一次性状态机：通过原生关闭回调自动跳过官方登录公告、等待 SDK 静默登录就绪后自动点击「开始游戏」，并在首进大厅时通用清理联动与推荐弹窗；完成后永久停机且绝不关闭信誉警告、支付与匹配确认弹窗（灵感致谢：AutoDismiss）", "快捷与娱乐"),
        OfficialModule("battle-profile", "局内查看主页", "对局、观战、回放与选人阶段直接打开任意真人玩家的官方个人主页，支持一键加好友、修改备注、拉黑、复制 UID 与查看生涯战绩；入口在对局菜单（Esc）的玩家名单和玩家属性窗里；局内自动隐藏播放回放、跳转进度与聊天等易中断战局的危险按钮", "对局信息"),
        OfficialModule("skip-animation", "跳过动画", "跳过或快进局内的冗长演出：进出战斗的过场、战斗对拼、大招与Boss合体视频、技能视频、开局和怪物登场、升星、掷骰走棋和镜头移动；打出的牌、骰子点数和事件结果会留出看清的时间。不改变全局倍速与思考倒计时，有只快进长的、全部快进、直接跳过三档，15 项演出可以逐项选择，也可以不跳过自己的战斗", "操作与画面"),
        OfficialModule("chip-price", "筹码价格", "在地图的筹码商店下面标出你现在买一枚筹码要多少星币，星币不够时写出还差多少；每买一枚涨价和活动减价都会算进去，价格牌大小可以调整", "战术推演"),
        OfficialModule("mission-panel", "任务面板", "在三处查看当前活动的任务进度：对局菜单（电脑按 Esc，手机点左上角的菜单），建房页“怪物信息”旁边的“任务”页签，以及等人的房间里房间号旁边的“任务”按钮。每条任务用一排格子表示次数，黄色是以前刷的，粉色是这一局打到的，空格是还差的，带星的格子有奖励；当前地图、模式或难度推进不了的会变灰，并写明原因，例如“要选极限”。只显示当前活动的任务，只读取进度，不代替玩家完成；电脑和手机都能用", "对局信息"),
        OfficialModule("hero-tools", "角色专属", "为某一个角色单独做的功能都放在这里，每一项各有开关，不玩那个角色时不会显示。邦妮的事件进度：合作模式里玩邦妮时，在左下角立绘旁边显示“隐匿调查”进行到了哪个阶段，以及击倒下一只调查目标后会推进到哪个阶段；场上还没有调查目标时会提醒先指定。鼠标停在上面，或在手机上点一下，可以查看每个阶段的效果。四瓣花、旗子楼梯、案件剪报三种样式可以切换，大小可调；看回放和观战时显示正在看的那位邦妮，其他角色不显示。艾玛的发牌页面可隐藏：玩樱羽艾玛发动技能选牌时，在页面右下角加上和商店、选筹码相同的小眼睛按钮，点击可以收起发牌页面、自由拖动查看棋盘上的怪物和队友状态，再点一下恢复选牌；超时或关闭时自动还原。希罗的战斗中看进度：合作模式里玩希罗，战斗时在画面顶部显示全队进度走到哪、接下来几格会刷新哪些怪物，以及这时倒下会推进到哪里，方便决定要不要在这场战斗里倒下；“从头开始”就绪时，同时说明起身后进度减 1。审判庭、反驳之刃两种样式可以切换，大小可调，没有启用刷怪预警也能用。以上功能均不代替玩家操作；电脑和手机都能用", "对局信息"),
        OfficialModule("mutator-aid", "畸变辅助", "这一局的畸变会影响你当前的选择时，提前说明后果。共十三种，可以分别启用：强制会费（没买牌就离开卡牌商店，会扣几枚星币）、抢断（哪条路会经过队友、损失生命，会被击倒时用红色警告）、晕船（最终点数 9 点以上，回合结束时会在脚下留下“谜之物体”，这一步自己不扣血；之后停在上面的人受到 3 点伤害）、狂风（最终点数 11 点以上，主动技能冷却减少 1 回合）、复制卡牌（现在用效果牌会多得一张，还是随机丢一张）、竞选募款（两边谁领先、每人能拿多少星币）、海盗王的号令（首领主动技能快要放出时，所有怪物会回复生命，需要同时启用“怪物状态”）、暴雨（生命不高于 3 点时，提醒用效果牌会受伤）、神秘宝藏（在宝藏桶头顶写还要打中几次）、意外之财（转账时有机会多得几枚星币）、套利（在卡牌商店和筹码商店里，按现在的星币，回合结束能得几枚）、接力棒（在你手上，或者下一个轮到你时，说明这轮结束后传给谁）、检查作业（哪张手牌变成了临时牌）。有详细（纸条，一句完整的话）和简化（图标和数字）两种样式；电脑和手机都能用", "对局信息"),
        OfficialModule("quick-phrases", "快捷短语", "合作对局里和队友说话更快，发出去的都是游戏自带的话，队友没装星枢也看得到。一键集火：电脑上鼠标指着怪物或队友按一下 R（可以改），直接喊“集火”和名字，指着自己喊“请求治疗”；手机上按住怪物或角色约半秒，弹出游戏自带的标记轮盘，不用先点标记按钮再拖过去；队友的标记轮盘正中多一个“集火”。更多短语：在游戏的短语列表后面，接上房间、结算和其他地图才有的句子，原来的次序不变，可以往下翻", "快捷与娱乐"),
        OfficialModule("friend-chat", "局内聊天", "对局里聊天：按 Esc 或点左上角的菜单，上面有“本局聊天”和“好友聊天”两页。“本局聊天”里能看到这局说过的短语、表情和标记，也能直接发；装了星枢的玩家之间还能打字，不用加好友，也能单独私聊，合作和对战都可以。“好友聊天”里能和全部好友聊，发文字和聊天表情，对方没装星枢也能收到。轮到你操作时会切回对局，没打完的字会留着。有新消息时左上角会提示，直播时可以不显示名字和内容。电脑和手机都能用；看回放和新手教学时不显示", "快捷与娱乐"),
        NATIVE_ANTI_CENSOR_MODULE,
    )

    val GROUPS: List<String> = listOf("全部", "对局信息", "战术推演", "操作与画面", "快捷与娱乐")

    private val FALLBACK_BY_ID: Map<String, OfficialModule> = ALL.associateBy { it.id }

    val CANONICAL_IDS: Set<String> = ALL.map { it.id }.toSet()

    val DESKTOP_ONLY_IDS: Set<String> = setOf(
        "bring-to-front",
    )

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
            if (!isSafeId(cleanId) || RETIRED_IDS.contains(cleanId) || DESKTOP_ONLY_IDS.contains(cleanId)) continue
            if (seen.add(cleanId)) {
                result.add(if (cleanId == mod.id) mod else mod.copy(id = cleanId))
            }
        }

        for (ws in workshopMods) {
            if (!ws.id.startsWith("xingshu.launcher.") || !ws.androidInstallable) continue
            val slug = ws.id.removePrefix("xingshu.launcher.").trim().lowercase(Locale.ROOT)
            if (!isSafeId(slug) || RETIRED_IDS.contains(slug) || DESKTOP_ONLY_IDS.contains(slug) || !seen.add(slug)) continue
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
