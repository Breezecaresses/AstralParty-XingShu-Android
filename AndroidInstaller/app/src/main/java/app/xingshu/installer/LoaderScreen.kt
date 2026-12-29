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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun LoaderScreen(
    controller: AppController,
    onOpenMods: () -> Unit,
    onOpenCustomize: () -> Unit,
) {
    val xs = XsPalette
    val selected = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()
    val enabledModulesCount = controller.officialModuleStates.count { it.value == "enabled" }
    val coreState = selected?.installState ?: "unverified"
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = if (isTablet) 20.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Conversational Editorial Hero Statement matching Desktop Hub HomePage.tsx
        LoaderHeroStatement(
            controller = controller,
            selected = selected,
            privReady = privReady,
            coreState = coreState,
            enabledModulesCount = enabledModulesCount,
            isTablet = isTablet,
        )

        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1.06f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    LoaderLaunchDock(
                        controller = controller,
                        selected = selected,
                        coreState = coreState,
                        enabledModulesCount = enabledModulesCount,
                        onOpenMods = onOpenMods,
                    )
                    LoaderQuickModBoard(
                        controller = controller,
                        isTablet = true,
                        onOpenMods = onOpenMods,
                    )
                    LoaderSpeedEngineCard(controller, privReady, onOpenMods)
                }
                Column(
                    modifier = Modifier.weight(0.94f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    OnboardingChecklistCard(
                        controller = controller,
                        onOpenInstallCore = onOpenMods,
                    )
                    LoaderRuntimeEnvCard(controller, privReady, coreState, enabledModulesCount, onOpenMods)
                    LoaderCustomizeShortcutCard(onOpenCustomize)
                    LoaderRuntimeLogCard(controller)
                }
            }
        } else {
            LoaderLaunchDock(
                controller = controller,
                selected = selected,
                coreState = coreState,
                enabledModulesCount = enabledModulesCount,
                onOpenMods = onOpenMods,
            )
            OnboardingChecklistCard(
                controller = controller,
                onOpenInstallCore = onOpenMods,
            )
            LoaderQuickModBoard(
                controller = controller,
                isTablet = false,
                onOpenMods = onOpenMods,
            )
            LoaderRuntimeEnvCard(controller, privReady, coreState, enabledModulesCount, onOpenMods)
            LoaderSpeedEngineCard(controller, privReady, onOpenMods)
            LoaderCustomizeShortcutCard(onOpenCustomize)
            LoaderRuntimeLogCard(controller)
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun LoaderHeroStatement(
    controller: AppController,
    selected: ChannelEntry?,
    privReady: Boolean,
    coreState: String,
    enabledModulesCount: Int,
    isTablet: Boolean,
) {
    val xs = XsPalette
    val speed = controller.speedEngine
    val speedActive = speed.bundleState == "speed_micro" && speed.enabled
    val headline = when {
        selected == null -> "还没有发现游戏，先检查已安装渠道。"
        coreState == "conflict" -> "有件事需要你看一下。"
        coreState == "upgrade" -> "星枢核心有新版可以更新。"
        speedActive -> "极速引擎就绪，${String.format(Locale.US, "%.1fx", speed.scale)} 加速已待命。"
        coreState == "installed" && enabledModulesCount > 0 ->
            "一切就绪，$enabledModulesCount 个模组已经待命。"
        coreState == "installed" ->
            "星枢核心已就绪，可随时开启模组。"
        !privReady ->
            "纯净启动随时可用，授权后可开启模组。"
        else ->
            "准备就绪，随时启动吉星派对。"
    }
    val subline = when {
        selected == null -> "支持 TapTap / 官服、B站、小米、vivo、OPPO、4399 等主流渠道。"
        coreState == "upgrade" ->
            "当前 ${selected.installedRuntimeVersion.ifEmpty { "旧版星枢" }} → 最新 ${controller.coreSpec.runtimeVersion}"
        coreState == "conflict" ->
            "检测到同定位插件或异常缓存，前往模组页一键备份即可恢复。"
        else ->
            "${selected.label}${if (selected.versionName.isNotEmpty()) " · v${selected.versionName}" else ""} · ${controller.privilegeChipLabel()}"
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = headline,
            style = if (isTablet) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
            color = xs.text,
        )
        Text(
            text = subline,
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Desktop Hub .xs-dock persistent dark launch bar:
 * Always dark (--xs-dock #221E2E / #342E47), houses the SINGLE #FFC83D yellow Launch CTA
 * and the 20-square yellow launch/download progress strip.
 */
@Composable
private fun LoaderLaunchDock(
    controller: AppController,
    selected: ChannelEntry?,
    coreState: String,
    enabledModulesCount: Int,
    onOpenMods: () -> Unit,
) {
    val xs = XsPalette
    var showChannelPicker by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = xs.dock,
        contentColor = xs.onRaised,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top row: Brand mark + "吉星派对" + channel switcher pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                XsBrandMark(
                    size = 38.dp,
                    tint = xs.onRaised,
                    cutoutBg = xs.dock,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "吉星派对",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Serif,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.onRaised,
                            maxLines = 1,
                        )
                        if (controller.channels.size > 1) {
                            Surface(
                                onClick = { showChannelPicker = !showChannelPicker },
                                shape = RoundedCornerShape(6.dp),
                                color = Color.White.copy(alpha = 0.12f),
                            ) {
                                Text(
                                    text = if (showChannelPicker) "收起渠道" else "切换渠道",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = xs.yellow,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = buildString {
                            append(selected?.label ?: "未检测到游戏渠道")
                            if (!selected?.versionName.isNullOrEmpty()) append(" · ${selected?.versionName}")
                            append(" · ")
                            append(
                                when (coreState) {
                                    "installed" -> "已启 $enabledModulesCount 项模组"
                                    "upgrade" -> "核心有新版"
                                    "speed_micro" -> "极速模式"
                                    else -> "纯净原版"
                                }
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.onRaised2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Expandable channel chips (or always shown when 2..4 channels and expanded)
            AnimatedVisibility(visible = showChannelPicker || (controller.channels.size in 2..3 && selected == null)) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(controller.channels, key = { it.packageName }) { ch ->
                        val isSelected = ch.packageName == controller.selectedPackageName
                        Surface(
                            onClick = {
                                controller.selectChannel(ch.packageName)
                                showChannelPicker = false
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) xs.yellow else Color.White.copy(alpha = 0.10f),
                            border = if (isSelected) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isSelected) {
                                    XsDot(size = 6.dp, color = xs.onYellow)
                                }
                                Text(
                                    text = if (ch.versionName.isNotEmpty()) "${ch.label} ${ch.versionName}" else ch.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isSelected) xs.onYellow else xs.onRaised,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            // 20-square yellow launch/install step progress bar when working
            if (controller.runtimeProgress.active || controller.speedEngineBusy) {
                val prog = controller.runtimeProgress
                val frac = if (prog.active && prog.total > 0L) {
                    (prog.received.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f)
                } else {
                    null
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (prog.active) prog.stage else "正在更新极速引擎…",
                        style = MaterialTheme.typography.labelMedium,
                        color = xs.yellow,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    XsStepProgressBar(progress = frac, totalSteps = 20, onDark = true)
                }
            }

            // THE SINGLE YELLOW LAUNCH CTA
            XsButton(
                text = "启动游戏",
                onClick = { controller.launchSelectedGame() },
                style = XsButtonStyle.Launch,
                leadingIcon = Icons.Rounded.PlayArrow,
                modifier = Modifier.fillMaxWidth(),
            )

            // Secondary dark-dock utility row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = "管理核心与模组",
                    onClick = onOpenMods,
                    style = XsButtonStyle.OnDarkQuiet,
                    leadingIcon = Icons.Rounded.Extension,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "刷新",
                    onClick = { controller.scanPackagesAndInspect() },
                    enabled = !controller.busy,
                    style = XsButtonStyle.OnDarkQuiet,
                    leadingIcon = Icons.Rounded.Refresh,
                    compact = true,
                )
            }
        }
    }
}

/**
 * Interactive square Mod Board directly inspired by Desktop Hub HomePage ModBoard.tsx:
 * Dark square + yellow glyph when ON, soft lavender square when OFF, dashed "+ 全部模组" tile at end.
 */
@Composable
private fun LoaderQuickModBoard(
    controller: AppController,
    isTablet: Boolean,
    onOpenMods: () -> Unit,
) {
    val xs = XsPalette
    val activeModules = controller.officialModules
    val states = controller.officialModuleStates
    val enabledCount = activeModules.count { states[it.id] == "enabled" }
    val cols = if (isTablet) 4 else 4
    val maxPreview = if (isTablet) 7 else 7

    // Show enabled modules first, then fill with top official modules so the board stays informative
    val displayModules = remember(activeModules, states.toMap(), maxPreview) {
        val sorted = activeModules.sortedByDescending { if (states[it.id] == "enabled") 1 else 0 }
        sorted.take(maxPreview)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(
            title = "官方模组快捷板",
            rightText = "$enabledCount / ${activeModules.size}",
        )

        val slots: List<OfficialModulesCatalog.OfficialModule?> = displayModules + listOf(null)
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            slots.chunked(cols).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    rowItems.forEach { mod ->
                        if (mod != null) {
                            val isOn = states[mod.id] == "enabled"
                            val isNativeAntiCensor = mod.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID
                            val tileBusy = controller.busy || controller.batchModsBusy || (isNativeAntiCensor && controller.nativeAntiCensorBusy)
                            Surface(
                                onClick = {
                                    if (!tileBusy) {
                                        controller.toggleOfficialModule(mod.id, !isOn)
                                    }
                                },
                                enabled = !tileBusy,
                                shape = RoundedCornerShape(10.dp),
                                color = if (isOn) xs.cellOn else xs.cellOff,
                                contentColor = if (isOn) xs.cellOnFg else xs.cellOffFg,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    val glyph = ModuleGlyphs.of(mod.id)
                                    val glyphColor = if (isOn) xs.yellow else xs.cellOffGlyph
                                    if (glyph != null) {
                                        Icon(
                                            imageVector = glyph,
                                            contentDescription = null,
                                            tint = glyphColor,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    } else {
                                        // Modules added later have no glyph yet; the modules page does the same.
                                        Text(
                                            text = mod.name.take(1),
                                            style = MaterialTheme.typography.titleLarge.copy(
                                                fontSize = 17.sp,
                                                lineHeight = 24.sp,
                                                fontWeight = FontWeight.Black,
                                            ),
                                            color = glyphColor,
                                        )
                                    }
                                    Text(
                                        text = mod.name,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.sp,
                                            fontWeight = if (isOn) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        color = if (isOn) xs.cellOnFg else xs.cellOffFg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        } else {
                            // Dashed outline "+ 全部模组" board slot matching Desktop ModBoard
                            val dashColor = xs.outline
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .drawBehind {
                                        drawRoundRect(
                                            color = dashColor,
                                            style = Stroke(
                                                width = 1.4.dp.toPx(),
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f),
                                            ),
                                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                                        )
                                    }
                                    .clickable { onOpenMods() }
                                    .padding(6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "全部模组",
                                        tint = xs.text2,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "全部模组",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = xs.text2,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    repeat(cols - rowItems.size) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(74.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(xs.cellBlank),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoaderRuntimeEnvCard(
    controller: AppController,
    privReady: Boolean,
    coreState: String,
    enabledModulesCount: Int,
    onOpenMods: () -> Unit,
) {
    val xs = XsPalette
    val selected = controller.selectedChannel()
    val installedCoreVer = selected?.installedRuntimeVersion.orEmpty()
    val installedShortVer = compactCoreMetricTag(
        CoreRuntimeSpec.formatShortVersion(
            installedCoreVer.ifEmpty { controller.coreSpec.runtimeVersion },
        ),
    )
    val targetShortVer = compactCoreMetricTag(
        CoreRuntimeSpec.formatShortVersion(controller.coreSpec.runtimeVersion),
    )

    XsCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "当前运行环境",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Black),
                color = xs.text,
            )
            Surface(
                onClick = { controller.showConnectSheet = true },
                shape = RoundedCornerShape(8.dp),
                color = xs.tile,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    XsStatusSquare(ok = privReady, size = 15.dp)
                    Text(
                        text = if (privReady) controller.privilegeChipLabel() else "配置授权",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = xs.tileFg,
                    )
                }
            }
        }

        // 3 flat editorial metric cells
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusMetricTile(
                title = "核心插件",
                value = when (coreState) {
                    "installed" -> if (installedShortVer.isNotEmpty()) installedShortVer else "已安装"
                    "upgrade" -> "→$targetShortVer"
                    "speed_micro" -> "极速引擎"
                    "conflict" -> "存在冲突"
                    "vanilla" -> "纯净原版"
                    "unverified" -> if (privReady) "待检测" else "纯净可用"
                    else -> coreState
                },
                attention = coreState == "upgrade" || coreState == "conflict",
                modifier = Modifier.weight(1f),
            )
            StatusMetricTile(
                title = "官方模块",
                value = "$enabledModulesCount / ${controller.officialModules.size}",
                modifier = Modifier.weight(1f),
            )
            StatusMetricTile(
                title = "游戏账号",
                value = controller.boundSession?.let { "${it.uid}" } ?: "未登录",
                modifier = Modifier.weight(1f),
            )
        }

        if (coreState == "upgrade") {
            val installedDesc = installedCoreVer.ifEmpty { "旧版星枢" }
            XsNoteBanner(
                title = "星枢核心框架有新版可更新",
                message = "当前：$installedDesc → 最新：${controller.coreSpec.runtimeVersion}",
                tone = XsNoteTone.Attention,
                actionLabel = "立即更新核心",
                actionEnabled = !controller.busy && !controller.batchModsBusy,
                onAction = { controller.installOrRestoreCorePlugin(restore = false) },
            )
        }

        Text(
            text = "默认纯净启动原版；需开启悬浮球、${controller.officialModules.size} 项星枢功能或局内开房时，前往「模组」页按需安装核心插件。",
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
        )
    }
}

@Composable
private fun LoaderSpeedEngineCard(
    controller: AppController,
    privReady: Boolean,
    onOpenMods: () -> Unit,
) {
    val xs = XsPalette
    val speed = controller.speedEngine
    val busy = controller.speedEngineBusy || controller.busy
    val isFullFramework = speed.bundleState == "full_xingshu"
    val isPatched = speed.bundleState == "speed_micro"
    val isActive = isPatched && speed.enabled

    var sliderValue by remember { mutableFloatStateOf(speed.scale.coerceIn(1.0f, 10.0f)) }
    LaunchedEffect(speed.scale) {
        sliderValue = speed.scale.coerceIn(1.0f, 10.0f)
    }

    val presets = listOf(1.0f, 2.0f, 3.0f, 5.0f, 10.0f)
    val scaleLabel = String.format(Locale.US, "%.1fx", sliderValue)

    XsCard(
        borderColor = if (isActive) xs.outlineStrong else xs.line,
        borderWidth = if (isActive) 1.5.dp else 1.dp,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            XsTileIcon(
                icon = Icons.Rounded.Speed,
                size = 40.dp,
                active = isActive,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "极速引擎 · 纯加速",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val verTag = speed.catalogVersion.ifEmpty { speed.gameVersion }
                    if (verTag.isNotEmpty()) {
                        XsTag("v$verTag", tone = XsTagTone.Plain)
                    }
                }
                Text(
                    text = "免星枢框架 · 官方更新后本地自动适配",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            XsSwitch(
                checked = isActive,
                enabled = !busy && !isFullFramework,
                onCheckedChange = { wantEnable ->
                    if (!privReady) {
                        controller.showConnectSheet = true
                        controller.toast("请先连接授权后开启极速引擎")
                    } else {
                        controller.applySpeedEngine(
                            enabled = wantEnable,
                            scale = sliderValue,
                            protectThinking = speed.protectThinking,
                        )
                    }
                },
            )
        }

        if (controller.speedEngineBusy) {
            XsStepProgressBar(progress = null, onDark = false)
        }

        val statusLine = when {
            isFullFramework -> "当前已安装完整星枢核心框架（已自带游戏变速），独立极速引擎与之互斥；如需改用纯加速请先卸载星枢核心框架。"
            isActive && speed.runtimeAlive -> {
                val liveVal = String.format(Locale.US, "%.1fx", speed.runtimeScale)
                val timerHint = if (speed.protectedTimers > 0L) " · 已保护 ${speed.protectedTimers} 处倒计时" else ""
                "游戏运行中 · 当前实时加速 $liveVal$timerHint；拖动滑块或切档 0.25 秒即时生效。"
            }
            isActive -> "已开启并完成本地适配（$scaleLabel），点击上方「启动游戏」直接生效；局内随时切回本页实时调速。"
            isPatched -> "微内核已就绪但当前暂停（原速 1.0x）；拨开右上角开关随时恢复加速，无需重启游戏。"
            !privReady -> "连接 Root / 本机无线调试 / Shizuku 后即可一键开启；首次开启需先退出游戏，之后支持局内实时热调。"
            else -> "未开启。首次打开将自动备份当前版本官方热更包并在 1 秒内完成端侧适配（需先退出游戏），后续官方更新均可自动重新适配。"
        }

        Surface(
            color = if (isFullFramework) xs.noteBg else xs.tile,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isFullFramework) xs.noteFg else xs.tileFg,
                    modifier = Modifier.weight(1f),
                )
                if (privReady && !busy) {
                    IconButton(
                        onClick = { controller.refreshSpeedEngineStatusAsync() },
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新极速引擎状态",
                            tint = if (isFullFramework) xs.noteFg else xs.text2,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }

        if (isFullFramework) {
            XsButton(
                text = "前往模组页管理星枢核心框架",
                onClick = onOpenMods,
                style = XsButtonStyle.Outline,
                leadingIcon = Icons.Rounded.Extension,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (isActive) "实时倍速" else "预设倍速",
                        style = MaterialTheme.typography.labelLarge,
                        color = xs.text,
                    )
                    Text(
                        text = if (!isActive && isPatched) "$scaleLabel（已暂停）" else scaleLabel,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Black,
                        ),
                        color = if (isActive) xs.pinkText else xs.text,
                    )
                }

                XsSlider(
                    value = sliderValue,
                    onValueChange = { raw ->
                        sliderValue = ((raw * 2f).roundToInt() / 2f).coerceIn(1.0f, 10.0f)
                    },
                    onValueChangeFinished = {
                        val snapped = ((sliderValue * 2f).roundToInt() / 2f).coerceIn(1.0f, 10.0f)
                        sliderValue = snapped
                        controller.updateSpeedEnginePreferences(snapped, speed.protectThinking)
                    },
                    valueRange = 1.0f..10.0f,
                    steps = 17,
                    enabled = !busy,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    presets.forEach { preset ->
                        val selectedPreset = kotlin.math.abs(sliderValue - preset) < 0.05f
                        Surface(
                            onClick = {
                                if (!busy) {
                                    sliderValue = preset
                                    controller.updateSpeedEnginePreferences(preset, speed.protectThinking)
                                }
                            },
                            enabled = !busy,
                            shape = RoundedCornerShape(8.dp),
                            color = if (selectedPreset) xs.primaryBg else xs.tile,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = String.format(Locale.US, "%.1fx", preset),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selectedPreset) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selectedPreset) xs.primaryFg else xs.tileFg,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = xs.line)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "思考时间与房主倒计时原速保护",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = xs.text,
                    )
                    Text(
                        text = "高倍速下选人、出牌与房间保活维持真实墙钟，防止超时踢房",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                XsSwitch(
                    checked = speed.protectThinking,
                    enabled = !busy,
                    onCheckedChange = { checked ->
                        controller.updateSpeedEnginePreferences(sliderValue, checked)
                    },
                )
            }

            if (!privReady) {
                XsButton(
                    text = "连接授权后开启极速引擎",
                    onClick = { controller.showConnectSheet = true },
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.Usb,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (isPatched) {
                XsButton(
                    text = if (speed.gameRunning) "请先退出游戏后再还原纯净原版" else "卸载极速引擎并还原纯净原版",
                    onClick = { controller.restoreSpeedEngineVanilla() },
                    enabled = !busy && !speed.gameRunning,
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.Restore,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (speed.notice.isNotEmpty()) {
            XsNoteBanner(message = speed.notice, tone = XsNoteTone.Neutral)
        }
    }
}

@Composable
private fun LoaderCustomizeShortcutCard(onOpenCustomize: () -> Unit) {
    val xs = XsPalette
    XsCard(
        onClick = onOpenCustomize,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            XsTileIcon(
                icon = Icons.Rounded.AutoAwesome,
                size = 40.dp,
                active = false,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "自定义大厅与「纸 / 夜」外观",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = "动态大厅背景、卡牌与立绘、纸/夜配色与壁纸蒙版",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = xs.text3,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun LoaderRuntimeLogCard(controller: AppController) {
    val xs = XsPalette
    XsCard(
        cornerRadius = 18.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { controller.logExpanded = !controller.logExpanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = xs.text2,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "运行记录",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
            }
            Icon(
                imageVector = if (controller.logExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = "展开或收起日志",
                tint = xs.text3,
            )
        }
        Text(
            text = controller.statusText,
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
        )
        AnimatedVisibility(visible = controller.logExpanded) {
            Surface(
                color = xs.well,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (controller.logs.isEmpty()) {
                        Text(
                            text = "暂无操作记录。",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = xs.onRaised2,
                        )
                    } else {
                        controller.logs.take(15).forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                ),
                                color = xs.onRaised2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMetricTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    attention: Boolean = false,
) {
    val xs = XsPalette
    Surface(
        modifier = modifier,
        color = if (attention) xs.noteBg else xs.tile,
        shape = RoundedCornerShape(12.dp),
        border = if (attention) BorderStroke(1.dp, xs.noteLine) else null,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = if (attention) xs.noteFg else xs.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Black,
                ),
                color = if (attention) xs.noteFg else xs.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun compactCoreMetricTag(shortVer: String): String {
    val trimmed = shortVer.trim()
    if (trimmed.startsWith("preview", ignoreCase = true) && trimmed.length > 7) {
        return "p" + trimmed.substring(7)
    }
    return trimmed
}
