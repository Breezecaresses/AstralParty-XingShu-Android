package app.xingshu.installer

import java.util.Locale

/**
 * Mirrors Desktop Hub's 4 official module groups (`launcherModMeta.ts`) and concise copy (`modCopy.ts`),
 * keeping fixed stable ordering across the Home ModBoard, Mods list, and Preset matrix.
 */
object ModCatalogMeta {
    enum class Group(val id: String, val label: String) {
        INFO("info", "局内信息"),
        COMBAT("combat", "战斗推演"),
        UTILITY("utility", "互动效率"),
        MEDIA("media", "画面与控制"),
    }

    data class ModuleCopy(
        val group: Group,
        val boardLines: String? = null,
        val brief: String,
    )

    private val SPECS: Map<String, ModuleCopy> = linkedMapOf(
        // 局内信息
        "hand-monitor" to ModuleCopy(Group.INFO, null, "查看合作局队友的手牌"),
        "battle-stats" to ModuleCopy(Group.INFO, "对局伤害|统计", "统计各玩家的输出、承伤、治疗和星币"),
        "shop-tracker" to ModuleCopy(Group.INFO, "商店购牌|追踪", "显示商店货架、已购卡牌和队友转账"),
        "chip-tracker" to ModuleCopy(Group.INFO, "筹码选择|追踪", "显示全员的筹码三选一和刷新历史"),
        "skill-choice-showcase" to ModuleCopy(Group.INFO, "技能选牌|透视", "队友用技能选牌时，显示选项和结果"),
        "party-detector" to ModuleCopy(Group.INFO, "组队开黑|查询", "识别其他玩家中谁与谁组队"),
        "player-combat-hud" to ModuleCopy(Group.INFO, "角色状态|头顶显示", "在角色头顶显示血量、攻防和技能冷却"),
        "player-star-buffs" to ModuleCopy(Group.INFO, "角色Buff|显示", "在角色头像旁显示增益和减益状态"),
        "select-map-name" to ModuleCopy(Group.INFO, "选人地图|提示", "选人时显示本局的地图和模式"),
        "battle-profile" to ModuleCopy(Group.INFO, "局内查看|主页", "对局与选人时直接查看真人玩家个人主页，加好友、拉黑与查战绩"),
        "mission-panel" to ModuleCopy(Group.INFO, null, "在对局菜单、建房页和房间里查看活动任务还差多少"),
        "hero-tools" to ModuleCopy(Group.INFO, null, "为某个角色单独做的功能。邦妮：隐匿调查阶段；艾玛：发牌页面小眼睛隐藏；希罗：战斗中看进度"),
        "mutator-aid" to ModuleCopy(Group.INFO, null, "这一局的畸变会影响你当前的选择时，提前说明后果"),

        // 战斗推演
        "action-assist" to ModuleCopy(Group.COMBAT, null, "预览落点和路线，确认后自动前往"),
        "landing-threat-count" to ModuleCopy(Group.COMBAT, "落点受击|预警", "写出停在每个落点会被怪物打到的可能性"),
        "defense-hint" to ModuleCopy(Group.COMBAT, "防御闪避|提示助手", "计算进攻、防御和闪避的胜算，建议出哪张牌"),
        "combat-card-points" to ModuleCopy(Group.COMBAT, "战斗牌|点数提示", "战斗中显示双方出牌的点数"),
        "combat-detail-hud" to ModuleCopy(Group.COMBAT, "更详细的|进战数据", "被挑战和进战时显示双方关键Buff、充能气垫、护盾与反击"),
        "knockback-preview" to ModuleCopy(Group.COMBAT, null, "计算击飞怪物的概率和期望伤害"),
        "monster-route" to ModuleCopy(Group.COMBAT, "怪物|索敌路线", "推演怪物的追击目标和行走路线"),
        "monster-fork-arrows" to ModuleCopy(Group.COMBAT, "分叉路口|走向箭头", "在分叉路口标出各方向的优先顺序"),
        "monster-status" to ModuleCopy(Group.COMBAT, null, "在怪物头顶显示像素头像、技能冷却、击飞奖励与反击标识"),
        "event-spawn-preview" to ModuleCopy(Group.COMBAT, "事件刷怪|预警", "标出近 2 轮由事件出现的怪物和落点"),
        "megath-damage" to ModuleCopy(Group.COMBAT, "角色伤害|理解", "计算角色技能效果和叠加伤害"),
        "chip-price" to ModuleCopy(Group.COMBAT, null, "在棋盘的筹码商店下面标出买一枚要多少星币"),

        // 互动效率
        "friend-watch" to ModuleCopy(Group.UTILITY, "好友一键|观战", "从好友和房间列表直接进入观战"),
        "credit-guard" to ModuleCopy(Group.UTILITY, "信誉分|与车队", "显示信誉分和拔线率，支持拉黑和跟房"),
        "auto-thanks" to ModuleCopy(Group.UTILITY, "自动快捷|致谢", "收到赠牌、转账或治疗时自动致谢"),
        "quick-phrases" to ModuleCopy(Group.UTILITY, null, "一键喊“集火”，怪物和队友都行，短语列表里有更多句子可选"),
        "friend-chat" to ModuleCopy(Group.UTILITY, null, "对局里点左上角菜单就能和这局的人、好友聊天"),
        "auto-praise" to ModuleCopy(Group.UTILITY, "结算|自动点赞", "结算时自动为选中的玩家点赞"),
        "color-nickname" to ModuleCopy(Group.UTILITY, "彩色动态|名字", "修复彩色昵称显示不全，支持动态配色"),
        "lazy-helper" to ModuleCopy(Group.UTILITY, null, "在大厅自动领取奖励、购买每日商品"),
        "room-record-helper" to ModuleCopy(Group.UTILITY, "房间记录|助手", "记录一键建房模式与密码，支持缺人不补人机直接开局"),
        "popup-skip-boost" to ModuleCopy(Group.UTILITY, "弹窗跳过|加速", "启动自动跳过官方公告与首进大厅联动弹窗，快速进入游戏"),

        // 画面与控制
        "hand-organizer" to ModuleCopy(Group.MEDIA, null, "筛选、合并和排序自己的手牌"),
        "free-camera" to ModuleCopy(Group.MEDIA, null, "拖动和缩放棋盘视角"),
        "game-speed" to ModuleCopy(Group.MEDIA, null, "调节对局速度和思考时间"),
        "action-guard" to ModuleCopy(Group.MEDIA, null, "动作或连接卡住时，协助恢复操作"),
        "replay-player" to ModuleCopy(Group.MEDIA, null, "在游戏内回放对局录像"),
        "static-portraits" to ModuleCopy(Group.MEDIA, null, "使用自定义的角色立绘和卡面"),
        "portrait-choice" to ModuleCopy(Group.MEDIA, null, "给单个角色或单套皮肤指定立绘版本"),
        "card-art-choice" to ModuleCopy(Group.MEDIA, null, "给单张手牌或事件牌看图指定自定义卡面或强制原版"),
        "lobby-background" to ModuleCopy(Group.MEDIA, "自定义|大厅背景", "将大厅背景更换为自己的图片或视频"),
        "auto-screenshot" to ModuleCopy(Group.MEDIA, "结算|自动截图", "结算时自动保存战绩截图"),
        "voice-subtitle" to ModuleCopy(Group.MEDIA, "角色语音|字幕", "对局中显示角色语音中文字幕与可选日文对照"),
        "fps-unlock" to ModuleCopy(Group.MEDIA, null, "解除游戏帧率上限与垂直同步，支持多档位与 F10 切换"),
        "skip-animation" to ModuleCopy(Group.MEDIA, null, "跳过战斗演出、大招视频、技能特效与提示横幅，加快掷骰和走棋"),
        "original-artwork" to ModuleCopy(Group.MEDIA, null, "显示未和谐的原版立绘和卡面"),
    )

    private val ORDER_INDEX: Map<String, Int> = SPECS.keys.withIndex().associate { it.value to it.index }

    fun slug(id: String): String = id.removePrefix("xingshu.launcher.").trim().lowercase(Locale.ROOT)

    fun groupOf(module: OfficialModulesCatalog.OfficialModule): Group {
        val s = slug(module.id)
        SPECS[s]?.let { return it.group }
        return when (module.group.trim()) {
            "战术推演", "战斗推演" -> Group.COMBAT
            "快捷与娱乐", "互动效率" -> Group.UTILITY
            "操作与画面", "画面与控制" -> Group.MEDIA
            else -> Group.INFO
        }
    }

    fun shortBrief(module: OfficialModulesCatalog.OfficialModule): String {
        return SPECS[slug(module.id)]?.brief ?: module.description
    }

    fun boardLabel(module: OfficialModulesCatalog.OfficialModule): String {
        val raw = SPECS[slug(module.id)]?.boardLines
        if (raw != null && raw.replace("|", "") == module.name) {
            return raw.replace("|", "\n")
        }
        return module.name
    }

    fun inGameHint(moduleId: String): String? = when (slug(moduleId)) {
        "lobby-background" -> "可在「工具 → 游戏外观 → 大厅背景」导入本地图片或视频，也会在游戏内实时同步。"
        "card-art-choice" -> "可在「工具 → 游戏外观 → 自定义手牌」或进入游戏后点击悬浮球，在功能中心「自定义手牌」中单卡配置。"
        "original-artwork" -> "不依赖星枢核心框架，开启后纯净启动游戏即生效，并解锁游戏设置内的官方「直播模式」开关。"
        else -> "启用后下次启动游戏生效；如需微调样式、位置或开关，进游戏后点击悬浮球在功能中心调整。"
    }

    /** Stable fixed ordering by Desktop 4 groups so toggling never jumps tiles under a finger. */
    fun sortedStable(modules: List<OfficialModulesCatalog.OfficialModule>): List<OfficialModulesCatalog.OfficialModule> {
        return modules.sortedWith(
            compareBy<OfficialModulesCatalog.OfficialModule>(
                { groupOf(it).ordinal },
                { ORDER_INDEX[slug(it.id)] ?: Int.MAX_VALUE },
                { it.id },
            )
        )
    }
}
