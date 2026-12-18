package app.xingshu.installer

enum class OnboardingGuideStep(val index: Int, val shortTitle: String) {
    WELCOME(0, "开始之前"),
    SELECT_GAME(1, "选择游戏"),
    AUTHORIZE(2, "授权访问"),
    INSTALL_CORE(3, "核心插件"),
    ;

    companion object {
        fun fromIndex(index: Int): OnboardingGuideStep =
            entries.firstOrNull { it.index == index } ?: WELCOME
    }
}

enum class AuthGuideMethod(val id: String, val label: String) {
    WIRELESS_ADB("wireless", "无线调试"),
    SHIZUKU("shizuku", "Shizuku"),
    ROOT("root", "Root"),
    ;

    companion object {
        fun fromId(id: String?): AuthGuideMethod =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: WIRELESS_ADB
    }
}

data class OnboardingChecklistState(
    val shouldShow: Boolean,
    val privilegeDone: Boolean,
    val coreDone: Boolean,
    val remainingSteps: Int,
)

data class WirelessVendorTip(
    val brand: String,
    val splitGesture: String,
    val extraSetting: String,
)

object OnboardingGuidePolicy {
    fun shouldAutoShowOnFirstLaunch(
        completed: Boolean,
        privilegeReady: Boolean,
        previouslyPaired: Boolean,
        preferRoot: Boolean,
    ): Boolean {
        if (completed || privilegeReady || previouslyPaired || preferRoot) return false
        return true
    }

    /**
     * Auto-advance from step 3 (AUTHORIZE) to step 4 (INSTALL_CORE) when privilege
     * transitions from disconnected -> connected on that step, while avoiding bouncing
     * forward if the user was already connected and intentionally tapped "上一步".
     */
    fun shouldAutoAdvanceFromAuthorize(
        step: OnboardingGuideStep,
        wasConnectedOnEnter: Boolean,
        isConnectedNow: Boolean,
    ): Boolean {
        return step == OnboardingGuideStep.AUTHORIZE && !wasConnectedOnEnter && isConnectedNow
    }

    fun computeChecklistState(
        privilegeReady: Boolean,
        coreInstallState: String?,
    ): OnboardingChecklistState {
        val coreInstalled = coreInstallState.equals("installed", ignoreCase = true) ||
            coreInstallState.equals("upgrade", ignoreCase = true)
        val remaining = (if (privilegeReady) 0 else 1) + (if (coreInstalled) 0 else 1)
        return OnboardingChecklistState(
            shouldShow = remaining > 0,
            privilegeDone = privilegeReady,
            coreDone = coreInstalled,
            remainingSteps = remaining,
        )
    }

    fun filterChannels(
        channels: List<ChannelEntry>,
        query: String,
        recommendedOnly: Boolean,
    ): List<ChannelEntry> {
        val q = query.trim().lowercase()
        val base = if (recommendedOnly) {
            channels.filter { it.hasCatalog || it.packageName == GamePackageCatalog.DEFAULT_PACKAGE }
                .ifEmpty { channels }
        } else {
            channels
        }
        if (q.isEmpty()) return base
        return base.filter {
            it.label.lowercase().contains(q) ||
                it.packageName.lowercase().contains(q) ||
                it.platform.lowercase().contains(q)
        }
    }

    fun recommendedAuthMethod(
        useRoot: Boolean,
        rootConnected: Boolean,
        rootBinaryDetected: Boolean,
        rootManagerDetected: Boolean,
        useShizuku: Boolean,
        shizukuReady: Boolean,
    ): AuthGuideMethod {
        if (useRoot && rootConnected) return AuthGuideMethod.ROOT
        if (useShizuku && shizukuReady) return AuthGuideMethod.SHIZUKU
        if (rootBinaryDetected || rootManagerDetected) return AuthGuideMethod.ROOT
        return AuthGuideMethod.WIRELESS_ADB
    }

    fun wirelessVendorTips(): List<WirelessVendorTip> = listOf(
        WirelessVendorTip(
            brand = "小米 / 红米（HyperOS / MIUI）",
            splitGesture = "上滑停顿进入多任务 → 长按「设置」卡片 → 点击分屏图标，下半屏选择「星枢启动器」（或点击顶部「小窗应用」）。",
            extraSetting = "开发者选项中请同时打开「USB 调试」和「USB 调试（安全设置）」，否则无线调试连接后可能提示权限不足。",
        ),
        WirelessVendorTip(
            brand = "OPPO / 一加 / 真我（ColorOS）",
            splitGesture = "多任务界面点击卡片右上角「⋮」→ 选择「分屏」或「浮窗」，让无线调试弹窗与星枢同屏显示。",
            extraSetting = "开发者选项底部建议开启「禁止权限监控」，配对过程保持连接同一个 Wi-Fi。",
        ),
        WirelessVendorTip(
            brand = "vivo / iQOO（OriginOS）",
            splitGesture = "多任务界面点击应用卡片右上角小箭头 → 选择「分屏」或「小窗」，将星枢放到另一半屏填入 6 位配对码。",
            extraSetting = "需先打开「开发者选项 → USB 调试」与「无线调试」，系统弹窗期间不要切回桌面。",
        ),
        WirelessVendorTip(
            brand = "华为 / 荣耀（HarmonyOS / MagicOS）",
            splitGesture = "从屏幕边缘向内滑动停顿呼出侧边栏拖出「悬浮窗」，或在多任务界面右上角开启「分屏」。",
            extraSetting = "支持华为渠道包名 com.jxpd.feimo.huawei；鸿蒙兼容容器手动文件目录为「我的手机/兼容应用数据/android/data/com.jxpd.feimo.huawei/files/」。若重启手机后无线调试断开，重开开关点「一键连接」即可。",
        ),
    )
}
