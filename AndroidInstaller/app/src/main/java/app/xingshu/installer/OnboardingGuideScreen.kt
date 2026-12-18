package app.xingshu.installer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Full-screen / tablet-centered 4-step first-run onboarding wizard with detailed
 * Wireless Debugging split-screen & floating-window pairing guide, plus Shizuku / Root setup.
 */
@Composable
internal fun OnboardingGuideOverlay(controller: AppController) {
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
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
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
                    .padding(horizontal = if (isTablet) 32.dp else 22.dp),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                // Eyebrow + step progress pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "首次使用 · ${step.index + 1} / ${OnboardingGuideStep.entries.size}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        OnboardingGuideStep.entries.forEach { s ->
                            val active = s.index == step.index
                            val done = s.index < step.index
                            Box(
                                modifier = Modifier
                                    .width(if (active) 22.dp else 8.dp)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            active -> MaterialTheme.colorScheme.primary
                                            done -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                            else -> MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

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

                // Pinned bottom navigation matching calm editorial layout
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
    Text(
        text = "开始之前",
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
        text = "星枢核心插件与模组需要写入游戏私有目录，安卓系统要求通过本机无线调试、Shizuku 或 Root 权限才能访问；若只纯净启动原版游戏，也可跳过授权。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(modifier = Modifier.height(4.dp))

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NumberedGuideRow(
            number = 1,
            text = "选一个目标游戏（支持 TapTap / 官服、B站、小米、vivo、OPPO、4399 等渠道服）",
        )
        NumberedGuideRow(
            number = 2,
            text = "授权本机无线调试（免 Root / 含详细分屏配对指引）、Shizuku 或 Root",
        )
        NumberedGuideRow(
            number = 3,
            text = "按需安装星枢核心插件与 ${controller.officialModules.size} 项官方模块，然后完全退出并重启游戏",
        )
    }

    Spacer(modifier = Modifier.height(4.dp))

    Text(
        text = "同一时间只管理一个目标游戏。配置完成后可以随时在「启动」页或设置中切换渠道，各渠道服的模组和配置互不影响。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun OnboardingSelectGameBody(controller: AppController) {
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
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
        text = "核心插件与模组会装进游戏自己的私有目录，所以先确认要管理的是哪个渠道服。这一步先选一个，之后可随时切换。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // Current selected summary card
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "正在管理",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = selected?.label ?: "吉星派对",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = controller.selectedPackageName,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("搜索渠道名或包名") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = recommendedOnly,
            onClick = { recommendedOnly = true },
            label = { Text("推荐渠道") },
        )
        FilterChip(
            selected = !recommendedOnly,
            onClick = { recommendedOnly = false },
            label = { Text("全部已安装 (${controller.channels.size})") },
        )
        Spacer(modifier = Modifier.weight(1f))
        TextButton(
            onClick = { controller.scanPackagesAndInspect() },
            enabled = !controller.busy,
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("重扫")
        }
    }

    if (filtered.isEmpty()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "暂未扫描到匹配的《吉星派对》安装包。请先在手机安装官服或对应渠道服，再点上方「重扫」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp),
            )
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            filtered.forEach { ch ->
                val isSelected = ch.packageName == controller.selectedPackageName
                val isDefault = ch.packageName == GamePackageCatalog.DEFAULT_PACKAGE
                Surface(
                    onClick = { controller.selectChannel(ch.packageName) },
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_xingshu_brand),
                            contentDescription = null,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = ch.label,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isSelected) {
                                    Text(
                                        text = "当前",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Text(
                                text = ch.packageName,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isDefault) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = "默认",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        if (ch.versionName.isNotBlank()) {
                            Text(
                                text = ch.versionName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val selectedMethod = AuthGuideMethod.fromId(controller.onboardingAuthMethod)
    val privReady = controller.isPrivilegeReady()

    Text(
        text = "授权访问",
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
        text = "写游戏私有目录需要借设备上的高权限身份，三种方式任选其一（未 Root 手机推荐直接使用「无线调试」，无需额外安装其他软件）：",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // 3-channel selector pills
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AuthGuideMethod.entries.forEach { method ->
            val active = method == selectedMethod
            Surface(
                onClick = { controller.onboardingAuthMethod = method.id },
                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                shape = CircleShape,
                border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (method == AuthGuideMethod.WIRELESS_ADB) "无线调试" else method.label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    // Live privilege banner
    if (privReady) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "已授权连接（${controller.privilegeChipLabel()}），现在可以直接点击下方「下一步」继续。",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    } else {
        Text(
            text = "还没有可用的提权：可以先往下走，但暂无法安装核心插件与功能模组。",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.error,
        )
    }

    when (selectedMethod) {
        AuthGuideMethod.WIRELESS_ADB -> WirelessSplitScreenGuideSection(controller)
        AuthGuideMethod.SHIZUKU -> ShizukuGuideSection(controller)
        AuthGuideMethod.ROOT -> RootGuideSection(controller)
    }
}

@Composable
private fun WirelessSplitScreenGuideSection(controller: AppController) {
    var showAlreadyPaired by remember { mutableStateOf(false) }
    var vendorTipsExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Quick mode toggle: first-time split-screen pairing vs already paired reconnect
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !showAlreadyPaired,
                onClick = { showAlreadyPaired = false },
                label = { Text("首次分屏配对教程") },
                leadingIcon = { Icon(Icons.Rounded.Splitscreen, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
            FilterChip(
                selected = showAlreadyPaired,
                onClick = { showAlreadyPaired = true },
                label = { Text("已配对，直接连接") },
                leadingIcon = { Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(16.dp)) },
            )
        }

        // Inline wireless status/error banner (always visible inside wizard/dialog!)
        if (controller.wirelessStatusMessage.isNotBlank()) {
            Surface(
                color = if (controller.wirelessStatusError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = controller.wirelessStatusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (controller.wirelessStatusError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
        }

        if (!showAlreadyPaired) {
            // Step 1: Developer Options
            GuideStepCard(
                stepNumber = 1,
                title = "开启手机「开发者选项」",
                description = "打开系统「设置 → 关于手机」，连续点击「版本号 / 系统版本」7 次，直到弹出「您现在处于开发者模式」。需要连接 Wi-Fi（无需插电脑数据线）。",
                actionLabel = "打开系统设置",
                onAction = { controller.openSystemSettings() },
            )

            // Step 2: Split-screen / Floating window visual guide
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StepNumberBadge(2)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "分屏或小窗同屏打开「无线调试」与「星枢」",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "关键防踩坑：切出配对码弹窗会立即导致 6 位码失效！",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Text(
                        text = "先点下方按钮打开「开发者选项 → 无线调试」，然后上滑进入系统多任务界面，选择「分屏」或「悬浮小窗」，让系统「无线调试」和「星枢启动器」上下同时显示在屏幕上。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // Visual Split-Screen Illustration Card
                    SplitScreenPairingDiagram()

                    FilledTonalButton(
                        onClick = { controller.openWirelessSettings() },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("打开开发者选项 → 找到「无线调试」")
                    }
                }
            }

            // Step 3: Trigger pairing dialog & enter code
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StepNumberBadge(3)
                        Text(
                            text = "点击「使用配对码配对设备」并填入下方",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = "在另一半屏的「无线调试」中开启总开关 → 点「使用配对码配对设备」。把弹窗里「IP 地址和端口」冒号后面的 5 位数字填进「配对端口」，大字 6 位数字填进「6 位配对码」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (controller.discoveredPairingPort >= 1024) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "已自动侦测到系统配对端口：${controller.discoveredPairingPort}，直接输入 6 位配对码即可。",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = controller.pairingPortInput,
                            onValueChange = { controller.pairingPortInput = it.filter(Char::isDigit).take(5) },
                            label = { Text("5 位配对端口") },
                            placeholder = { Text("如 37891") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = controller.pairingCodeInput,
                            onValueChange = { controller.pairingCodeInput = it.filter(Char::isDigit).take(6) },
                            label = { Text("6 位配对码") },
                            placeholder = { Text("6 位数字") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Button(
                        onClick = { controller.pairAndConnectLocalAdb() },
                        enabled = !controller.busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        if (controller.busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("正在配对并连接无线调试…")
                        } else {
                            Text("配对并自动连接", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            // Already paired direct reconnect card
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "已配对设备 · 快速重连",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            controller.discoveredConnectPort >= 1024 ->
                                "已自动发现无线调试连接端口：${controller.discoveredConnectPort}，直接点击下方按钮连接即可。"
                            else ->
                                "打开系统「开发者选项 → 无线调试」总开关后直接点连接（手机重启后只需重开开关，无需重新配对）。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = controller.connectionPortInput,
                        onValueChange = { controller.connectionPortInput = it.filter(Char::isDigit).take(5) },
                        label = { Text("连接端口（自动发现时可留空）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { controller.openWirelessSettings() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("开无线调试", maxLines = 1)
                        }
                        Button(
                            onClick = { controller.connectLocalAdb() },
                            enabled = !controller.busy,
                            modifier = Modifier.weight(1.3f),
                        ) {
                            Text(if (controller.busy) "连接中…" else "一键连接无线调试", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Expandable OEM Brand Split-Screen & Permission Tips
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vendorTipsExpanded = !vendorTipsExpanded }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "小米 / OPPO / vivo / 华为 分屏与权限避坑指南",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        if (vendorTipsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AnimatedVisibility(visible = vendorTipsExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        OnboardingGuidePolicy.wirelessVendorTips().forEach { tip ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = tip.brand,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "分屏方式：${tip.splitGesture}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "权限提示：${tip.extraSetting}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SplitScreenPairingDiagram() {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "分屏 / 小窗同屏示意图",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
            )
            // Top half: System Wireless Debugging Dialog
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "上半屏 · 系统设置 → 无线调试（使用配对码配对设备）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "WLAN 配对码",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "482916",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.5.sp,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "IP 地址和端口（取冒号后 5 位）",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "192.168.1.8:37891",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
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
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = "分屏分隔线（切勿切走上半屏）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            }

            // Bottom half: XingShu Launcher inputs
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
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
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "端口: 37891",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "配对码: 482916",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary,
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
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Shizuku 授权步骤",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            NumberedGuideRow(1, "先安装并打开 Shizuku 应用，在 Shizuku 内完成「通过无线调试启动」（同样建议分屏操作）。")
            NumberedGuideRow(2, "确认 Shizuku 首页显示「Shizuku 正在运行」。")
            NumberedGuideRow(3, "回到这里点击下方按钮，在弹窗中选择「始终允许」（若小窗下未弹窗，建议切全屏或打开 Shizuku 手动允许星枢）。")
            if (controller.shizukuStatusMessage.isNotBlank()) {
                Surface(
                    color = if (controller.shizukuStatusError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = controller.shizukuStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (controller.shizukuStatusError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { controller.connectShizuku() },
                    enabled = !controller.busy && !controller.bindingShizuku,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = when {
                            controller.useShizuku && controller.remoteBinder != null -> "Shizuku 已连接 · 重新检查"
                            controller.bindingShizuku -> "正在连接 Shizuku…"
                            else -> "授权 Shizuku"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (controller.shizukuInstalled && !(controller.useShizuku && controller.remoteBinder != null)) {
                    OutlinedButton(
                        onClick = { controller.openShizukuApp() },
                        enabled = !controller.busy,
                        modifier = Modifier.heightIn(min = 46.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("打开 Shizuku")
                    }
                }
            }
        }
    }
}

@Composable
private fun RootGuideSection(controller: AppController) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.AdminPanelSettings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Root（Magisk / KernelSU / 模拟器）",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
                Surface(
                    color = if (controller.rootStatusError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = controller.rootStatusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (controller.rootStatusError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }

            if (controller.rootManagerPackage != null && !(controller.useRoot && controller.rootConnected)) {
                FilledTonalButton(
                    onClick = { controller.openRootManager() },
                    enabled = !controller.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("打开 ${controller.rootManagerLabel ?: "Root 管理器"} 放行")
                }
            }

            Button(
                onClick = { controller.connectRoot() },
                enabled = !controller.busy && !controller.rootConnecting,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                if (controller.rootConnecting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("正在请求 Root 权限…")
                } else {
                    Text(
                        text = if (controller.useRoot && controller.rootConnected) "Root 已连接 · 重新验证" else "请求 Root (su) 权限",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingInstallCoreBody(controller: AppController) {
    val selected = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()
    val coreState = selected?.installState ?: "unverified"
    val coreInstalled = coreState == "installed"

    Text(
        text = "安装星枢核心插件",
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onBackground,
    )

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "安装目标",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "${selected?.label ?: "吉星派对"}（${controller.selectedPackageName}）",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }

    Text(
        text = "会写入星枢核心框架（${controller.coreSpec.runtimeVersion}），用于承载 ${controller.officialModules.size} 项官方功能模块与自定义外观，并自动保留官方原版备份，随时可无损还原。已有的用户配置保留。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (controller.runtimeProgress.active) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (controller.runtimeProgress.total > 0L) {
                LinearProgressIndicator(
                    progress = {
                        (controller.runtimeProgress.received.toFloat() / controller.runtimeProgress.total.toFloat())
                            .coerceIn(0f, 1f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = controller.runtimeProgress.stage.ifBlank { "正在下载并校验核心插件…" },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }

    when {
        coreInstalled -> {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "当前目标游戏已安装星枢核心插件（${selected?.installedRuntimeVersion?.ifBlank { controller.coreSpec.runtimeVersion } ?: controller.coreSpec.runtimeVersion}），随时可以启动游戏！",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Button(
                onClick = { controller.completeOnboardingWizard() },
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
            ) {
                Text("完成并进入星枢", fontWeight = FontWeight.Bold)
            }
        }
        privReady -> {
            Button(
                onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                enabled = !controller.busy,
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
            ) {
                Text(
                    text = if (coreState == "upgrade") "更新至最新核心插件" else "安装星枢核心插件",
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        else -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "尚未完成访问授权，暂无法写入游戏目录。你可以返回上一步完成无线调试/Shizuku/Root 授权，或先进入主页纯净启动原版游戏。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
            FilledTonalButton(
                onClick = { controller.onboardingStep = OnboardingGuideStep.AUTHORIZE.index },
                shape = CircleShape,
                modifier = Modifier.heightIn(min = 46.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
            ) {
                Text("返回上一步完成授权", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    Text(
        text = "安装前请先完全退出游戏。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            .padding(top = 10.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (step) {
                OnboardingGuideStep.WELCOME -> {
                    Button(
                        onClick = { controller.onboardingStep = OnboardingGuideStep.SELECT_GAME.index },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp),
                    ) {
                        Text("开始", fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { controller.completeOnboardingWizard() }) {
                        Text("跳过引导")
                    }
                }
                OnboardingGuideStep.SELECT_GAME -> {
                    Button(
                        onClick = { controller.onboardingStep = OnboardingGuideStep.AUTHORIZE.index },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    ) {
                        Text("下一步", fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { controller.onboardingStep = OnboardingGuideStep.WELCOME.index }) {
                        Text("上一步")
                    }
                }
                OnboardingGuideStep.AUTHORIZE -> {
                    Button(
                        onClick = { controller.onboardingStep = OnboardingGuideStep.INSTALL_CORE.index },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    ) {
                        Text("下一步", fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { controller.onboardingStep = OnboardingGuideStep.SELECT_GAME.index }) {
                        Text("上一步")
                    }
                }
                OnboardingGuideStep.INSTALL_CORE -> {
                    Button(
                        onClick = { controller.completeOnboardingWizard() },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    ) {
                        Text("进入主页", fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { controller.onboardingStep = OnboardingGuideStep.AUTHORIZE.index }) {
                        Text("上一步")
                    }
                }
            }
        }
        TextButton(
            onClick = { controller.deferOnboardingWizard() },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text("稍后再说", style = MaterialTheme.typography.labelLarge)
        }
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
    val selected = controller.selectedChannel()
    val state = OnboardingGuidePolicy.computeChecklistState(
        privilegeReady = controller.isPrivilegeReady(),
        coreInstallState = selected?.installState,
    )
    if (!state.shouldShow) return

    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "开始前还差几步",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(
                    onClick = { controller.openOnboardingWizard(step = OnboardingGuideStep.WELCOME.index) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("完整引导", style = MaterialTheme.typography.labelLarge)
                }
            }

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
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (state.privilegeDone) {
                            "已连接：${controller.privilegeChipLabel()}，可以正常读写游戏目录。"
                        } else {
                            "尚未建立本地访问授权：推荐打开详细「无线调试分屏配对教程」，也可改用 Shizuku 或 Root。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!state.privilegeDone) {
                        Button(
                            onClick = {
                                controller.openOnboardingWizard(
                                    step = OnboardingGuideStep.AUTHORIZE.index,
                                    authMethod = AuthGuideMethod.WIRELESS_ADB.id,
                                )
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            Text("去授权（含分屏教程）", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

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
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            state.coreDone -> "已安装星枢核心框架，可随时开启或管理官方模块。"
                            state.privilegeDone -> "授权已就绪，点击下方一键安装核心插件（安装前请完全退出游戏）。"
                            else -> "完成第 1 步授权之后即可检测和一键安装核心插件。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.privilegeDone && !state.coreDone) {
                        Button(
                            onClick = onOpenInstallCore,
                            enabled = !controller.busy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            Text("安装星枢核心插件", fontWeight = FontWeight.SemiBold)
                        }
                    }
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
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StepNumberBadge(stepNumber)
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun NumberedGuideRow(number: Int, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        StepNumberBadge(number)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun StepNumberBadge(number: Int, completed: Boolean = false) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(
                if (completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (completed) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = "已完成",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(15.dp),
            )
        } else {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
