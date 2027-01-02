package app.xingshu.installer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Full-screen / tablet-centered 4-step first-run onboarding wizard in XingShu UI v2 ("纸 / 夜") style,
 * with detailed Wireless Debugging split-screen pairing guide, Shizuku, and Root setup.
 */
@Composable
internal fun OnboardingGuideOverlay(controller: AppController) {
    val xs = XsPalette
    val step = OnboardingGuideStep.fromIndex(controller.onboardingStep)
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val scrollState = rememberScrollState()
    val privReady = controller.isPrivilegeReady()
    var authStepEnteredConnected by remember { mutableStateOf(false) }

    LaunchedEffect(step) {
        scrollState.scrollTo(0)
        if (step == OnboardingGuideStep.AUTHORIZE) {
            authStepEnteredConnected = controller.isPrivilegeReady()
        }
    }

    LaunchedEffect(step, privReady) {
        if (step == OnboardingGuideStep.AUTHORIZE && !privReady) {
            authStepEnteredConnected = false
        } else if (OnboardingGuidePolicy.shouldAutoAdvanceFromAuthorize(step, authStepEnteredConnected, privReady)) {
            delay(450L)
            if (OnboardingGuideStep.fromIndex(controller.onboardingStep) == OnboardingGuideStep.AUTHORIZE
                && controller.isPrivilegeReady()
            ) {
                controller.onboardingStep = OnboardingGuideStep.INSTALL_CORE.index
            }
        }
    }

    Surface(
        color = xs.bg,
        contentColor = xs.text,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = if (isTablet) 760.dp else 560.dp)
                    .fillMaxSize()
                    .padding(horizontal = if (isTablet) 32.dp else 20.dp),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                // Eyebrow + Desktop Hub squared step indicators
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        XsBrandMark(size = 22.dp, tint = xs.text, cutoutBg = xs.bg)
                        Text(
                            text = "首次使用 · ${step.index + 1} / ${OnboardingGuideStep.entries.size}",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = xs.text2,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        OnboardingGuideStep.entries.forEach { s ->
                            val active = s.index == step.index
                            val done = s.index < step.index
                            Box(
                                modifier = Modifier
                                    .width(if (active) 24.dp else 10.dp)
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        when {
                                            active -> xs.pink
                                            done -> xs.primaryBg
                                            else -> xs.line
                                        }
                                    ),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Scrollable step content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when (step) {
                        OnboardingGuideStep.WELCOME -> OnboardingWelcomeBody(controller)
                        OnboardingGuideStep.SELECT_GAME -> OnboardingSelectGameBody(controller)
                        OnboardingGuideStep.AUTHORIZE -> OnboardingAuthorizeBody(controller)
                        OnboardingGuideStep.INSTALL_CORE -> OnboardingInstallCoreBody(controller)
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                HorizontalDivider(thickness = 1.dp, color = xs.line)

                OnboardingBottomBar(
                    step = step,
                    controller = controller,
                )
            }
        }
    }
}

@Composable
private fun OnboardingWelcomeBody(controller: AppController) {
    val xs = XsPalette
    Text(
        text = "开始之前",
        style = MaterialTheme.typography.displaySmall,
        color = xs.text,
    )
    Text(
        text = "星枢核心插件与模组需要写入游戏私有目录，安卓系统要求通过本机无线调试、Shizuku 或 Root 权限才能访问；若只纯净启动原版游戏，也可跳过授权。",
        style = MaterialTheme.typography.bodyMedium,
        color = xs.text2,
    )

    XsCard(contentPadding = PaddingValues(16.dp)) {
        NumberedGuideRow(
            number = 1,
            text = "选一个目标游戏（支持 TapTap / 官服、B站、小米、vivo、OPPO、4399 等渠道服）",
        )
        HorizontalDivider(thickness = 1.dp, color = xs.line)
        NumberedGuideRow(
            number = 2,
            text = "授权本机无线调试（免 Root / 含详细分屏配对指引）、Shizuku 或 Root",
        )
        HorizontalDivider(thickness = 1.dp, color = xs.line)
        NumberedGuideRow(
            number = 3,
            text = "按需安装星枢核心插件与 ${controller.officialModules.size} 项官方模块，然后完全退出并重启游戏",
        )
    }

    Text(
        text = "同一时间只管理一个目标游戏。配置完成后可以随时在「启动」页或设置中切换渠道，各渠道服的模组和配置互不影响。",
        style = MaterialTheme.typography.bodySmall,
        color = xs.text3,
    )

    if (controller.harmonyDeviceInfo.isHarmonyOrHuawei) {
        XsNoteBanner(
            title = if (controller.harmonyDeviceInfo.isHarmonyNextContainer) {
                "检测到纯血鸿蒙 5 / NEXT（卓易通）环境"
            } else {
                "检测到华为 / 鸿蒙设备（${controller.harmonyDeviceInfo.versionLabel.ifBlank { "HarmonyOS" }}）"
            },
            message = if (controller.harmonyDeviceInfo.isHarmonyNextContainer) {
                "卓易通无需无线调试或 Root 授权，可直接进入「鸿蒙专属引导」一键导出手动安装包并通过系统文件管理完成安装。"
            } else {
                "华为 / 鸿蒙系统有专属纯净模式放行、HarmonyOS 版本开发者选项及纯血鸿蒙卓易通手动包引导，推荐优先查看。"
            },
            tone = XsNoteTone.Attention,
            actionLabel = "鸿蒙引导",
            onAction = { controller.openHarmonyGuide() },
        )
    } else {
        XsButton(
            text = "华为 / 鸿蒙手机（含纯血鸿蒙 5 / NEXT）？查看鸿蒙单独引导",
            onClick = { controller.openHarmonyGuide() },
            style = XsButtonStyle.Quiet,
            leadingIcon = Icons.Rounded.PhoneAndroid,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun OnboardingSelectGameBody(controller: AppController) {
    val xs = XsPalette
    var searchQuery by remember { mutableStateOf("") }
    var recommendedOnly by remember { mutableStateOf(true) }
    val selected = controller.selectedChannel()
    val filtered = OnboardingGuidePolicy.filterChannels(
        channels = controller.channels.toList(),
        query = searchQuery,
        recommendedOnly = recommendedOnly,
    )

    Text(
        text = "选择目标游戏",
        style = MaterialTheme.typography.displaySmall,
        color = xs.text,
    )
    Text(
        text = "核心插件与模组会装进游戏自己的私有目录，所以先确认要管理的是哪个渠道服。这一步先选一个，之后可随时切换。",
        style = MaterialTheme.typography.bodyMedium,
        color = xs.text2,
    )

    // Current selected summary band
    Surface(
        color = xs.raised,
        contentColor = xs.onRaised,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsDot(size = 7.dp, color = xs.yellow)
                Text(
                    text = "正在管理 · ${selected?.label ?: "吉星派对"}",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.onRaised,
                )
            }
            Text(
                text = controller.selectedPackageName,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = xs.onRaised2,
            )
        }
    }

    XsSearchField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = "搜索渠道名或包名",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            XsFilterStrip(
                items = listOf(
                    "rec" to "推荐渠道",
                    "all" to "全部已安装 (${controller.channels.size})",
                ),
                selectedKey = if (recommendedOnly) "rec" else "all",
                onSelect = { recommendedOnly = it == "rec" },
            )
        }
        XsButton(
            text = "重扫",
            onClick = { controller.scanPackagesAndInspect() },
            enabled = !controller.busy,
            style = XsButtonStyle.Quiet,
            leadingIcon = Icons.Rounded.Refresh,
            compact = true,
        )
    }

    if (filtered.isEmpty()) {
        XsCard {
            Text(
                text = "暂未扫描到匹配的《吉星派对》安装包。请先在手机安装官服或对应渠道服，再点上方「重扫」。",
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            filtered.forEach { ch ->
                val isSelected = ch.packageName == controller.selectedPackageName
                val isDefault = ch.packageName == GamePackageCatalog.DEFAULT_PACKAGE
                XsCard(
                    onClick = { controller.selectChannel(ch.packageName) },
                    containerColor = if (isSelected) xs.tile else xs.surface,
                    borderColor = if (isSelected) xs.pinkText else xs.line,
                    borderWidth = if (isSelected) 1.5.dp else 1.dp,
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) xs.raised else xs.tile),
                            contentAlignment = Alignment.Center,
                        ) {
                            XsBrandMark(
                                size = 24.dp,
                                tint = if (isSelected) xs.yellow else xs.text,
                                cutoutBg = if (isSelected) xs.raised else xs.tile,
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = ch.label,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = xs.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isSelected) XsTag("当前", tone = XsTagTone.Pink)
                                if (isDefault) XsTag("默认", tone = XsTagTone.Plain)
                            }
                            Text(
                                text = ch.packageName,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = xs.text3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (ch.versionName.isNotBlank()) {
                            Text(
                                text = ch.versionName,
                                style = MaterialTheme.typography.labelMedium,
                                color = xs.text3,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingAuthorizeBody(controller: AppController) {
    val xs = XsPalette
    val selectedMethod = AuthGuideMethod.fromId(controller.onboardingAuthMethod)
    val privReady = controller.isPrivilegeReady()

    Text(
        text = "授权访问",
        style = MaterialTheme.typography.displaySmall,
        color = xs.text,
    )
    Text(
        text = "写游戏私有目录需要借设备上的高权限身份；普通安卓机推荐直接使用「无线调试」（免 Root），华为与纯血鸿蒙 5 / NEXT（卓易通）请直接切换至「鸿蒙引导」：",
        style = MaterialTheme.typography.bodyMedium,
        color = xs.text2,
    )

    val methods = AuthGuideMethod.entries
    XsFilterStrip(
        items = methods.map { it.id to it.label },
        selectedKey = selectedMethod.id,
        onSelect = { id -> controller.onboardingAuthMethod = id },
    )

    if (privReady) {
        Surface(
            color = xs.okBg,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, xs.okBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                XsStatusSquare(ok = true, size = 20.dp)
                Text(
                    text = "已授权连接（${controller.privilegeChipLabel()}），现在可以直接点击下方「下一步」继续。",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = xs.okFg,
                )
            }
        }
    } else if (selectedMethod != AuthGuideMethod.HARMONY_OS) {
        XsNoteBanner(
            message = "还没有可用的提权：可以先往下走，但暂无法安装核心插件与功能模组。",
            tone = XsNoteTone.Attention,
        )
    }

    when (selectedMethod) {
        AuthGuideMethod.WIRELESS_ADB -> WirelessSplitScreenGuideSection(controller)
        AuthGuideMethod.SHIZUKU -> ShizukuGuideSection(controller)
        AuthGuideMethod.ROOT -> RootGuideSection(controller)
        AuthGuideMethod.HARMONY_OS -> HarmonyGuideSection(controller)
    }
}

@Composable
private fun WirelessSplitScreenGuideSection(controller: AppController) {
    val xs = XsPalette
    var showAlreadyPaired by remember { mutableStateOf(false) }
    var vendorTipsExpanded by remember { mutableStateOf(false) }
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = xs.outlineStrong,
        unfocusedBorderColor = xs.outline,
        focusedTextColor = xs.text,
        unfocusedTextColor = xs.text,
        focusedLabelColor = xs.text2,
        unfocusedLabelColor = xs.text3,
        cursorColor = xs.pink,
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        XsFilterStrip(
            items = listOf(
                "pair" to "首次分屏配对教程",
                "reconnect" to "已配对，直接连接",
            ),
            selectedKey = if (showAlreadyPaired) "reconnect" else "pair",
            onSelect = { showAlreadyPaired = it == "reconnect" },
        )

        if (controller.wirelessStatusMessage.isNotBlank()) {
            XsNoteBanner(
                message = controller.wirelessStatusMessage,
                tone = if (controller.wirelessStatusError) XsNoteTone.Error else XsNoteTone.Neutral,
            )
        }

        if (!showAlreadyPaired) {
            GuideStepCard(
                stepNumber = 1,
                title = "开启手机「开发者选项」",
                description = "打开系统「设置 → 关于手机」，连续点击「版本号 / 系统版本」7 次，直到弹出「您现在处于开发者模式」。需要连接 Wi-Fi（无需插电脑数据线）。",
                actionLabel = "打开系统设置",
                onAction = { controller.openSystemSettings() },
            )

            XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StepNumberBadge(2)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "分屏或小窗同屏打开「无线调试」与「星枢」",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = xs.text,
                        )
                        Text(
                            text = "关键防踩坑：切出配对码弹窗会立即导致 6 位码失效！",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = xs.pinkText,
                        )
                    }
                }

                Text(
                    text = "先点下方按钮打开「开发者选项 → 无线调试」，然后上滑进入系统多任务界面，选择「分屏」或「悬浮小窗」，让系统「无线调试」和「星枢启动器」上下同时显示在屏幕上。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text2,
                )

                SplitScreenPairingDiagram()

                XsButton(
                    text = "打开开发者选项 → 找到「无线调试」",
                    onClick = { controller.openWirelessSettings() },
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.OpenInNew,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StepNumberBadge(3)
                    Text(
                        text = "点击「使用配对码配对设备」并填入下方",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                }
                Text(
                    text = "在另一半屏的「无线调试」中开启总开关 → 点「使用配对码配对设备」。把弹窗里「IP 地址和端口」冒号后面的 5 位数字填进「配对端口」，大字 6 位数字填进「6 位配对码」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text2,
                )

                if (controller.discoveredPairingPort >= 1024) {
                    XsNoteBanner(
                        message = "已自动侦测到系统配对端口：${controller.discoveredPairingPort}，直接输入 6 位配对码即可。",
                        tone = XsNoteTone.Neutral,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = controller.pairingPortInput,
                        onValueChange = { controller.pairingPortInput = it.filter(Char::isDigit).take(5) },
                        label = { Text("5 位配对端口") },
                        placeholder = { Text("如 37891") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = tfColors,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = controller.pairingCodeInput,
                        onValueChange = { controller.pairingCodeInput = it.filter(Char::isDigit).take(6) },
                        label = { Text("6 位配对码") },
                        placeholder = { Text("6 位数字") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = tfColors,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                XsButton(
                    text = if (controller.busy) "正在配对并连接无线调试…" else "配对并自动连接",
                    onClick = { controller.pairAndConnectLocalAdb() },
                    enabled = !controller.busy,
                    loading = controller.busy,
                    style = XsButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
                Text(
                    text = "已配对设备 · 快速重连",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = when {
                        controller.discoveredConnectPort >= 1024 ->
                            "已自动发现无线调试连接端口：${controller.discoveredConnectPort}，直接点击下方按钮连接即可。"
                        else ->
                            "打开系统「开发者选项 → 无线调试」总开关后直接点连接（手机重启后只需重开开关，无需重新配对）。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text2,
                )
                OutlinedTextField(
                    value = controller.connectionPortInput,
                    onValueChange = { controller.connectionPortInput = it.filter(Char::isDigit).take(5) },
                    label = { Text("连接端口（自动发现时可留空）") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = tfColors,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XsButton(
                        text = "开无线调试",
                        onClick = { controller.openWirelessSettings() },
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = if (controller.busy) "连接中…" else "一键连接无线调试",
                        onClick = { controller.connectLocalAdb() },
                        enabled = !controller.busy,
                        loading = controller.busy,
                        style = XsButtonStyle.Primary,
                        compact = true,
                        modifier = Modifier.weight(1.3f),
                    )
                }
            }
        }

        // Expandable OEM Brand Split-Screen & Permission Tips
        XsCard(cornerRadius = 16.dp, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { vendorTipsExpanded = !vendorTipsExpanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = xs.text2, modifier = Modifier.size(18.dp))
                Text(
                    text = "小米 / OPPO / vivo / 华为 分屏与权限避坑指南",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = xs.text,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (vendorTipsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = xs.text3,
                )
            }
            AnimatedVisibility(visible = vendorTipsExpanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HorizontalDivider(thickness = 1.dp, color = xs.line)
                    OnboardingGuidePolicy.wirelessVendorTips().forEach { tip ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = tip.brand,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = xs.pinkText,
                            )
                            Text(
                                text = "分屏方式：${tip.splitGesture}",
                                style = MaterialTheme.typography.bodySmall,
                                color = xs.text,
                            )
                            Text(
                                text = "权限提示：${tip.extraSetting}",
                                style = MaterialTheme.typography.bodySmall,
                                color = xs.text3,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SplitScreenPairingDiagram() {
    val xs = XsPalette
    Surface(
        color = xs.bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, xs.line),
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = "分屏 / 小窗同屏示意图",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = xs.text2,
            )
            // Top half: System Wireless Debugging Dialog
            Surface(
                color = xs.surface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, xs.line),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "上半屏 · 系统设置 → 无线调试（使用配对码配对设备）",
                        style = MaterialTheme.typography.labelSmall,
                        color = xs.text3,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("WLAN 配对码", style = MaterialTheme.typography.labelSmall, color = xs.text3)
                            Text(
                                text = "482916",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.5.sp,
                                ),
                                color = xs.pinkText,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("IP 地址和端口（取冒号后 5 位）", style = MaterialTheme.typography.labelSmall, color = xs.text3)
                            Text(
                                text = "192.168.1.8:37891",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = xs.text,
                            )
                        }
                    }
                }
            }

            // Split bar divider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = xs.outline)
                Surface(
                    color = xs.noteBg,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = "分屏分隔线（切勿切走上半屏）",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = xs.noteFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                HorizontalDivider(modifier = Modifier.weight(1f), color = xs.outline)
            }

            // Bottom half: XingShu Launcher inputs
            Surface(
                color = xs.raised,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "下半屏 · 星枢",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.yellow,
                    )
                    Surface(
                        color = xs.surface,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "端口: 37891",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = xs.text,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        color = xs.surface,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "配对码: 482916",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = xs.pinkText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuGuideSection(controller: AppController) {
    val xs = XsPalette
    XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
        Text(
            text = "Shizuku 授权步骤",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = xs.text,
        )
        NumberedGuideRow(1, "先安装并打开 Shizuku 应用，在 Shizuku 内完成「通过无线调试启动」（同样建议分屏操作）。")
        NumberedGuideRow(2, "确认 Shizuku 首页显示「Shizuku 正在运行」。")
        NumberedGuideRow(3, "回到这里点击下方按钮，在弹窗中选择「始终允许」（若小窗下未弹窗，建议切全屏或打开 Shizuku 手动允许星枢）。")
        if (controller.shizukuStatusMessage.isNotBlank()) {
            XsNoteBanner(
                message = controller.shizukuStatusMessage,
                tone = if (controller.shizukuStatusError) XsNoteTone.Error else XsNoteTone.Neutral,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XsButton(
                text = when {
                    controller.useShizuku && controller.remoteBinder != null -> "Shizuku 已连接 · 重新检查"
                    controller.bindingShizuku -> "正在连接 Shizuku…"
                    else -> "授权 Shizuku"
                },
                onClick = { controller.connectShizuku() },
                enabled = !controller.busy && !controller.bindingShizuku,
                loading = controller.bindingShizuku,
                style = XsButtonStyle.Primary,
                modifier = Modifier.weight(1f),
            )
            if (controller.shizukuInstalled && !(controller.useShizuku && controller.remoteBinder != null)) {
                XsButton(
                    text = "打开 Shizuku",
                    onClick = { controller.openShizukuApp() },
                    enabled = !controller.busy,
                    style = XsButtonStyle.Outline,
                )
            }
        }
    }
}

@Composable
private fun RootGuideSection(controller: AppController) {
    val xs = XsPalette
    XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XsTileIcon(
                icon = Icons.Rounded.AdminPanelSettings,
                size = 34.dp,
                active = controller.useRoot && controller.rootConnected,
            )
            Text(
                text = "Root（Magisk / KernelSU / 模拟器）",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = xs.text,
            )
        }
        NumberedGuideRow(
            1,
            if (controller.rootManagerLabel != null && !controller.rootBinaryDetected) {
                "检测到 ${controller.rootManagerLabel}：KernelSU / APatch 授权前会隐藏 su，请先进入「超级用户」页手动打开「星枢启动器」放行开关。"
            } else {
                "已 Root 手机或电脑模拟器（如 MuMu 需在设置中开启 Root 权限）可直接授权 su。"
            },
        )
        NumberedGuideRow(2, "点击下方按钮并允许超级用户授权，即刻完成高速直连。")

        if (controller.rootStatusMessage.isNotBlank()) {
            XsNoteBanner(
                message = controller.rootStatusMessage,
                tone = if (controller.rootStatusError) XsNoteTone.Error else XsNoteTone.Neutral,
            )
        }

        if (controller.rootManagerPackage != null && !(controller.useRoot && controller.rootConnected)) {
            XsButton(
                text = "打开 ${controller.rootManagerLabel ?: "Root 管理器"} 放行",
                onClick = { controller.openRootManager() },
                enabled = !controller.busy,
                style = XsButtonStyle.Outline,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        XsButton(
            text = when {
                controller.rootConnecting -> "正在请求 Root 权限…"
                controller.useRoot && controller.rootConnected -> "Root 已连接 · 重新验证"
                else -> "请求 Root (su) 权限"
            },
            onClick = { controller.connectRoot() },
            enabled = !controller.busy && !controller.rootConnecting,
            loading = controller.rootConnecting,
            style = XsButtonStyle.Primary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun HarmonyAuthGuideCard(controller: AppController) {
    val xs = XsPalette
    val info = controller.harmonyDeviceInfo
    XsCard(
        borderColor = if (info.isHarmonyOrHuawei) xs.pinkText else xs.line,
        borderWidth = if (info.isHarmonyOrHuawei) 1.5.dp else 1.dp,
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            XsTileIcon(
                icon = Icons.Rounded.PhoneAndroid,
                size = 36.dp,
                active = info.isHarmonyOrHuawei,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "华为 / 鸿蒙系统专属引导",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    if (info.isHarmonyOrHuawei) {
                        XsTag("当前设备", tone = XsTagTone.Pink)
                    }
                }
                Text(
                    text = if (info.isHarmonyNextContainer) {
                        "检测到纯血鸿蒙 5 / NEXT（卓易通）：无需无线调试或 Root，支持一键导出手动安装包用文件管理替换。"
                    } else {
                        "涵盖鸿蒙 2–4 纯净模式放行 / 智慧多窗配对，以及纯血鸿蒙 5 / NEXT（卓易通）零权限手动包一键导出。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
            }
        }
        XsButton(
            text = "打开华为 / 鸿蒙单独引导",
            onClick = { controller.openHarmonyGuide() },
            style = if (info.isHarmonyOrHuawei) XsButtonStyle.Primary else XsButtonStyle.Outline,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun HarmonyGuideSection(controller: AppController) {
    val xs = XsPalette
    val gens = HarmonyGuideGeneration.entries
    val selectedGen = HarmonyGuideGeneration.fromId(controller.harmonyGuideGen)
    val info = controller.harmonyDeviceInfo

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (info.versionLabel.isNotBlank()) {
            XsNoteBanner(
                title = "已识别当前环境：${info.versionLabel}",
                message = if (info.isHarmonyNextContainer) {
                    "已默认切至「纯血鸿蒙 5 / NEXT」路线；如实际为鸿蒙 2–4 可在下方切换。"
                } else {
                    "请先在系统「设置 → 关于手机」核对鸿蒙大版本号，按对应代际选择下方指引。"
                },
                tone = XsNoteTone.Neutral,
            )
        }

        XsSegmentedControl(
            items = gens.map { it.label },
            selectedIndex = gens.indexOf(selectedGen).coerceAtLeast(0),
            onSelect = { idx -> controller.harmonyGuideGen = gens[idx].id },
        )

        when (selectedGen) {
            HarmonyGuideGeneration.COMPAT_2_TO_4 -> Harmony2To4GuideCards(controller)
            HarmonyGuideGeneration.NEXT_5_PLUS -> HarmonyNextContainerGuideCards(controller)
        }
    }
}

@Composable
private fun Harmony2To4GuideCards(controller: AppController) {
    val xs = XsPalette
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GuideStepCard(
            stepNumber = 1,
            title = "放行纯净模式与外部来源安装包",
            description = "更新星枢启动器 APK 时，若系统提示安全风险，可点击「了解风险 → 继续安装」；若按钮置灰，请前往「设置 → 系统和更新 → 纯净模式」关闭「增强防护」，并在「安全 → 更多安全设置」开启「外部来源应用下载」。",
            actionLabel = "打开系统设置",
            onAction = { controller.openSystemSettings() },
        )

        XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StepNumberBadge(2)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "连点「HarmonyOS 版本」7 次并打开华为 ADB 开关",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    Text(
                        text = "华为手机不是点「版本号」，而是点「HarmonyOS 版本」",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = xs.pinkText,
                    )
                }
            }
            Text(
                text = "在「设置 → 关于手机」连续点击「HarmonyOS 版本」7 次，再进入「设置 → 系统和更新 → 开发人员选项」，务必同时开启：\n• 「USB 调试」\n• 「仅充电模式下允许 ADB 调试」（不开启会被系统拦截读写）",
                style = MaterialTheme.typography.bodySmall,
                color = xs.text2,
            )
            XsButton(
                text = "打开「开发人员选项」",
                onClick = { controller.openWirelessSettings() },
                style = XsButtonStyle.Outline,
                leadingIcon = Icons.Rounded.OpenInNew,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StepNumberBadge(3)
                Text(
                    text = "按机型是否有「无线调试」选择安装方式",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
            }
            NumberedGuideRow(
                1,
                "有「无线调试」开关（HarmonyOS 3.1 / 4.x 等）：从屏幕左/右边缘向内滑动并停顿，呼出华为「智慧多窗」侧边栏，把「星枢启动器」拖成悬浮窗或分屏，再点击下方按钮直接去无线调试配对。",
            )
            NumberedGuideRow(
                2,
                "没有「无线调试」开关（部分老版 HarmonyOS 2 / 3.0）：系统底层未提供无线配对，请用数据线连接电脑，打开 Windows 版星枢 Hub →「工具 → 安卓手机安装」一键写入游戏目录。",
            )
            XsButton(
                text = "前往「无线调试」完成分屏配对",
                onClick = { controller.onboardingAuthMethod = AuthGuideMethod.WIRELESS_ADB.id },
                style = XsButtonStyle.Primary,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        XsNoteBanner(
            title = "渠道与后续热更新说明",
            message = "自动支持华为应用市场渠道（com.jxpd.feimo.huawei）与 TapTap 官服（com.feimo.astralparty）。首次装好核心插件后，游戏大厅内已内置免权限热更新，以后出新版本无需再次开启无线调试。",
            tone = XsNoteTone.Neutral,
        )
    }
}

@Composable
private fun HarmonyNextContainerGuideCards(controller: AppController) {
    val xs = XsPalette
    val activePkg = if (GamePackageCatalog.isValidPackageName(controller.harmonyTargetPackage)) {
        controller.harmonyTargetPackage
    } else {
        GamePackageCatalog.HUAWEI_DEFAULT_PACKAGE
    }
    val relPath = controller.coreSpec.bundleRelativePath
    val bundleDirPath = GamePackageCatalog.harmonyCompatBundleDir(activePkg, relPath)
    val filesRootPath = GamePackageCatalog.harmonyCompatFilesHint(activePkg)
    val pluginsPath = GamePackageCatalog.harmonyCompatPluginsPath(activePkg)
    val shortVer = CoreRuntimeSpec.shortVersionLabel(controller.coreSpec.runtimeVersion)
    val moduleCount = HarmonyManualBundleBuilder.modularOfficialIds(
        controller.officialModules.ifEmpty { OfficialModulesCatalog.ALL }
    ).size
    val zipName = HarmonyManualBundleBuilder.suggestedZipFileName(controller.coreSpec.runtimeVersion)

    val pkgOptions = buildList {
        add(GamePackageCatalog.HUAWEI_DEFAULT_PACKAGE to "华为渠道")
        add(GamePackageCatalog.DEFAULT_PACKAGE to "TapTap / 官服")
        val sel = controller.selectedPackageName
        if (GamePackageCatalog.isValidPackageName(sel)
            && sel != GamePackageCatalog.HUAWEI_DEFAULT_PACKAGE
            && sel != GamePackageCatalog.DEFAULT_PACKAGE
        ) {
            add(sel to GamePackageCatalog.classifyPackage(sel).label)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        XsNoteBanner(
            title = "纯血鸿蒙 5 / 6 / NEXT（卓易通）无需无线调试",
            message = "卓易通兼容容器没有无线调试 / Shizuku / Root 权限，无需强行配对！鸿蒙自带的「文件管理」可直接读写兼容应用目录，按下方步骤纯手机 1 分钟完成安装。",
            tone = XsNoteTone.Attention,
        )

        // Channel selector chips for dynamic paths & README
        XsCard(cornerRadius = 16.dp, contentPadding = PaddingValues(14.dp)) {
            Text(
                text = "选择你的《吉星派对》渠道包名",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = xs.text,
            )
            XsFilterStrip(
                items = pkgOptions,
                selectedKey = activePkg,
                onSelect = { controller.harmonyTargetPackage = it },
            )
            Text(
                text = "当前包名：$activePkg（下方路径与导出的说明文档会自动同步）",
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = xs.text3,
            )
        }

        // One-click zero-permission HarmonyOS manual bundle ZIP export card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = xs.surface,
            border = BorderStroke(1.5.dp, xs.outlineStrong.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(xs.raised)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "一键导出鸿蒙手动安装包 (.zip)",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.onRaised,
                        )
                        Text(
                            text = "自动打包经 SHA-256 校验的核心 __data（$shortVer）+ 全部 $moduleCount 项官方模块开关（xingshu/plugins/*.module），免存储/ADB 权限。",
                            style = MaterialTheme.typography.labelSmall,
                            color = xs.onRaised2,
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (controller.harmonyExporting && controller.runtimeProgress.active) {
                        val prog = controller.runtimeProgress
                        val frac = if (prog.total > 0L) {
                            (prog.received.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f)
                        } else null
                        Text(
                            text = prog.stage.ifBlank { "正在下载并校验星枢核心…" },
                            style = MaterialTheme.typography.labelSmall,
                            color = xs.text2,
                        )
                        XsStepProgressBar(progress = frac, onDark = false)
                    }

                    if (controller.harmonyExportStatus.isNotBlank()) {
                        if (!controller.harmonyExportError && controller.harmonyExportPath.isNotBlank()) {
                            Surface(
                                color = xs.okBg,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, xs.okBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = controller.harmonyExportStatus,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = xs.okFg,
                                    )
                                    XsButton(
                                        text = "复制压缩包文件名",
                                        onClick = { controller.copyTextToClipboard("压缩包文件名", zipName) },
                                        style = XsButtonStyle.Outline,
                                        leadingIcon = Icons.Rounded.ContentCopy,
                                        compact = true,
                                    )
                                }
                            }
                        } else {
                            XsNoteBanner(
                                message = controller.harmonyExportStatus,
                                tone = if (controller.harmonyExportError) XsNoteTone.Error else XsNoteTone.Neutral,
                            )
                        }
                    }

                    XsButton(
                        text = if (controller.harmonyExporting) "正在下载校验并导出压缩包…" else "一键导出鸿蒙手动安装包 (.zip)",
                        onClick = { controller.exportHarmonyManualBundle(activePkg) },
                        enabled = !controller.harmonyExporting && !controller.busy,
                        loading = controller.harmonyExporting,
                        style = XsButtonStyle.Primary,
                        leadingIcon = Icons.Rounded.Download,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Copyable dynamic paths card
        XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
            Text(
                text = "鸿蒙「文件管理」目标路径（可一键复制）",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = xs.text,
            )
            HarmonyCopyPathBlock(
                label = "① 核心 __data 替换目录（进入后替换同名 __data）",
                path = bundleDirPath,
                onCopy = { controller.copyTextToClipboard("核心替换目录", bundleDirPath) },
            )
            HarmonyCopyPathBlock(
                label = "② 模块目录复制目标（把解压出的 xingshu 文件夹粘贴到此目录，形成 xingshu/plugins/*.module）",
                path = filesRootPath,
                onCopy = { controller.copyTextToClipboard("files 目录路径", filesRootPath) },
            )
            Text(
                text = "校验参考：游戏 ${controller.coreSpec.gameVersion} · 资源 ${controller.coreSpec.resourceVersion} · SHA-256 ${controller.coreSpec.patchSha256.take(16)}…\n复制完成后模块目录应位于：$pluginsPath",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = xs.text3,
            )
        }

        // 5-step pure-HarmonyOS File Manager walkthrough
        XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
            Text(
                text = "纯手机 5 步替换操作（鸿蒙自带「文件管理」）",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = xs.text,
            )
            NumberedGuideRow(1, "先打开《吉星派对》，完成官方资源更新并进入大厅一次，然后彻底划掉游戏后台。")
            NumberedGuideRow(2, "点击上方「一键导出鸿蒙手动安装包 (.zip)」，打开鸿蒙自带「文件管理」，在「我的手机/兼容应用数据/Download/XingShu/」（或「我的手机/Download/XingShu/」）找到压缩包并原地解压。")
            NumberedGuideRow(3, "打开上面「① 核心替换目录」，先把原有的 __data 复制一份到其他文件夹留作原版备份，再用解压出的 __data 覆盖同名文件。")
            NumberedGuideRow(4, "把解压出的整个 xingshu 文件夹复制到上面「② files 目录」并选择合并覆盖（若漏掉这一步，进游戏只会有悬浮球而没有功能模块开关）。")
            NumberedGuideRow(5, "重新启动《吉星派对》，进入大厅即可看到星枢悬浮球；后续出新版核心时，在游戏大厅弹窗直接点击即可免权限热更新，无需再手动替换！")
        }
    }
}

@Composable
private fun HarmonyCopyPathBlock(
    label: String,
    path: String,
    onCopy: () -> Unit,
) {
    val xs = XsPalette
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = xs.bg,
        border = BorderStroke(1.dp, xs.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = xs.text2,
            )
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = xs.text,
            )
            XsButton(
                text = "复制路径",
                onClick = onCopy,
                style = XsButtonStyle.Quiet,
                leadingIcon = Icons.Rounded.ContentCopy,
                compact = true,
            )
        }
    }
}

@Composable
private fun OnboardingInstallCoreBody(controller: AppController) {
    val xs = XsPalette
    val selected = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()
    val coreState = selected?.installState ?: "unverified"
    val coreInstalled = coreState == "installed"

    Text(
        text = "安装星枢核心插件",
        style = MaterialTheme.typography.displaySmall,
        color = xs.text,
    )

    XsCard(contentPadding = PaddingValues(14.dp)) {
        Text("安装目标", style = MaterialTheme.typography.labelMedium, color = xs.text3)
        Text(
            text = "${selected?.label ?: "吉星派对"}（${controller.selectedPackageName}）",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = xs.text,
        )
    }

    Text(
        text = "会写入星枢核心框架（${controller.coreSpec.runtimeVersion}），用于承载 ${controller.officialModules.size} 项官方功能模块与自定义外观，并自动保留官方原版备份，随时可无损还原。已有的用户配置保留。",
        style = MaterialTheme.typography.bodyMedium,
        color = xs.text2,
    )

    if (controller.runtimeProgress.active) {
        val frac = if (controller.runtimeProgress.total > 0L) {
            (controller.runtimeProgress.received.toFloat() / controller.runtimeProgress.total.toFloat()).coerceIn(0f, 1f)
        } else null
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = controller.runtimeProgress.stage.ifBlank { "正在下载并校验核心插件…" },
                style = MaterialTheme.typography.labelMedium,
                color = xs.text,
            )
            XsStepProgressBar(progress = frac, onDark = false)
        }
    }

    when {
        coreInstalled -> {
            Surface(
                color = xs.okBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, xs.okBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    XsStatusSquare(ok = true, size = 20.dp)
                    Text(
                        text = "当前目标游戏已安装星枢核心插件（${selected?.installedRuntimeVersion?.ifBlank { controller.coreSpec.runtimeVersion } ?: controller.coreSpec.runtimeVersion}），随时可以启动游戏！",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = xs.okFg,
                    )
                }
            }
            XsButton(
                text = "完成并进入星枢",
                onClick = { controller.completeOnboardingWizard() },
                style = XsButtonStyle.Launch,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        privReady -> {
            XsButton(
                text = if (coreState == "upgrade") "更新至最新核心插件" else "安装星枢核心插件",
                onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                enabled = !controller.busy,
                style = XsButtonStyle.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        else -> {
            XsNoteBanner(
                message = "尚未完成访问授权，暂无法写入游戏目录。你可以返回上一步完成无线调试/Shizuku/Root 授权，或先进入主页纯净启动原版游戏。",
                tone = XsNoteTone.Error,
                actionLabel = "返回上一步完成授权",
                onAction = { controller.onboardingStep = OnboardingGuideStep.AUTHORIZE.index },
            )
        }
    }

    Text(
        text = "安装前请先完全退出游戏。",
        style = MaterialTheme.typography.bodySmall,
        color = xs.text3,
    )
}

@Composable
private fun OnboardingBottomBar(
    step: OnboardingGuideStep,
    controller: AppController,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (step) {
                OnboardingGuideStep.WELCOME -> {
                    XsButton(
                        text = "开始配置",
                        onClick = { controller.onboardingStep = OnboardingGuideStep.SELECT_GAME.index },
                        style = XsButtonStyle.Primary,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = "跳过引导",
                        onClick = { controller.completeOnboardingWizard() },
                        style = XsButtonStyle.Quiet,
                    )
                }
                OnboardingGuideStep.SELECT_GAME -> {
                    XsButton(
                        text = "上一步",
                        onClick = { controller.onboardingStep = OnboardingGuideStep.WELCOME.index },
                        style = XsButtonStyle.Outline,
                    )
                    XsButton(
                        text = "下一步",
                        onClick = { controller.onboardingStep = OnboardingGuideStep.AUTHORIZE.index },
                        style = XsButtonStyle.Primary,
                        modifier = Modifier.weight(1f),
                    )
                }
                OnboardingGuideStep.AUTHORIZE -> {
                    XsButton(
                        text = "上一步",
                        onClick = { controller.onboardingStep = OnboardingGuideStep.SELECT_GAME.index },
                        style = XsButtonStyle.Outline,
                    )
                    XsButton(
                        text = "下一步",
                        onClick = { controller.onboardingStep = OnboardingGuideStep.INSTALL_CORE.index },
                        style = XsButtonStyle.Primary,
                        modifier = Modifier.weight(1f),
                    )
                }
                OnboardingGuideStep.INSTALL_CORE -> {
                    XsButton(
                        text = "上一步",
                        onClick = { controller.onboardingStep = OnboardingGuideStep.AUTHORIZE.index },
                        style = XsButtonStyle.Outline,
                    )
                    XsButton(
                        text = "进入主页",
                        onClick = { controller.completeOnboardingWizard() },
                        style = XsButtonStyle.Primary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        XsButton(
            text = "稍后再说",
            onClick = { controller.deferOnboardingWizard() },
            style = XsButtonStyle.Quiet,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Persistent inline checklist card ("开始前还差几步") shown on Launch / Mods screens
 * whenever privilege authorization or core framework installation is not yet complete.
 */
@Composable
internal fun OnboardingChecklistCard(
    controller: AppController,
    onOpenInstallCore: () -> Unit,
) {
    val xs = XsPalette
    val selected = controller.selectedChannel()
    val state = OnboardingGuidePolicy.computeChecklistState(
        privilegeReady = controller.isPrivilegeReady(),
        coreInstallState = selected?.installState,
    )
    if (!state.shouldShow) return

    XsCard(
        borderColor = xs.outlineStrong.copy(alpha = 0.45f),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "开始前还差几步",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Black),
                color = xs.text,
            )
            XsButton(
                text = "完整引导",
                onClick = { controller.openOnboardingWizard(step = OnboardingGuideStep.WELCOME.index) },
                style = XsButtonStyle.Quiet,
                compact = true,
            )
        }

        HorizontalDivider(thickness = 1.dp, color = xs.line)

        // Step 1: Privilege
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            StepNumberBadge(number = 1, completed = state.privilegeDone)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "授权无线调试 / Shizuku / Root",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = if (state.privilegeDone) {
                        "已连接：${controller.privilegeChipLabel()}，可以正常读写游戏目录。"
                    } else {
                        "尚未建立本地访问授权：推荐打开详细「无线调试分屏配对教程」，也可改用 Shizuku 或 Root。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
                if (!state.privilegeDone) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        XsButton(
                            text = "去授权（含分屏教程）",
                            onClick = {
                                controller.openOnboardingWizard(
                                    step = OnboardingGuideStep.AUTHORIZE.index,
                                    authMethod = AuthGuideMethod.WIRELESS_ADB.id,
                                )
                            },
                            style = XsButtonStyle.Primary,
                            compact = true,
                        )
                        XsButton(
                            text = "鸿蒙单独引导",
                            onClick = { controller.openHarmonyGuide() },
                            style = XsButtonStyle.Outline,
                            compact = true,
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = xs.line)

        // Step 2: Core plugin
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            StepNumberBadge(number = 2, completed = state.coreDone)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "安装星枢核心插件",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = when {
                        state.coreDone -> "已安装星枢核心框架，可随时开启或管理官方模块。"
                        state.privilegeDone -> "授权已就绪，点击下方一键安装核心插件（安装前请完全退出游戏）。"
                        else -> "完成第 1 步授权之后即可检测和一键安装核心插件。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
                if (state.privilegeDone && !state.coreDone) {
                    XsButton(
                        text = "安装星枢核心插件",
                        onClick = onOpenInstallCore,
                        enabled = !controller.busy,
                        style = XsButtonStyle.Primary,
                        compact = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideStepCard(
    stepNumber: Int,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val xs = XsPalette
    XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(14.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StepNumberBadge(stepNumber)
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = xs.text,
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = xs.text2,
        )
        XsButton(
            text = actionLabel,
            onClick = onAction,
            style = XsButtonStyle.Outline,
            leadingIcon = Icons.Rounded.Settings,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun NumberedGuideRow(number: Int, text: String) {
    val xs = XsPalette
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        StepNumberBadge(number)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = xs.text,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun StepNumberBadge(number: Int, completed: Boolean = false) {
    val xs = XsPalette
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(shape)
            .background(if (completed) xs.primaryBg else xs.tile)
            .then(
                if (!completed) Modifier.border(1.dp, xs.line, shape)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (completed) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已完成",
                tint = xs.primaryFg,
                modifier = Modifier.size(15.dp),
            )
        } else {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = xs.tileFg,
            )
        }
    }
}
