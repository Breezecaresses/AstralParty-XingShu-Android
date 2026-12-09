package app.xingshu.installer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun LoaderScreen(
    controller: AppController,
    onOpenMods: () -> Unit,
    onOpenCustomize: () -> Unit,
) {
    val selected = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()
    val enabledModulesCount = controller.officialModuleStates.count { it.value == "enabled" }
    val coreState = selected?.installState ?: "unverified"
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 24.dp else 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1.05f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LoaderHeroCard(controller, selected, onOpenMods)
                    LoaderSpeedEngineCard(controller, privReady, onOpenMods)
                    LoaderCustomizeShortcutCard(onOpenCustomize)
                }
                Column(
                    modifier = Modifier.weight(0.95f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OnboardingChecklistCard(
                        controller = controller,
                        onOpenInstallCore = onOpenMods,
                    )
                    LoaderRuntimeEnvCard(controller, privReady, coreState, enabledModulesCount, onOpenMods)
                    LoaderRuntimeLogCard(controller)
                }
            }
        } else {
            LoaderHeroCard(controller, selected, onOpenMods)
            LoaderSpeedEngineCard(controller, privReady, onOpenMods)
            OnboardingChecklistCard(
                controller = controller,
                onOpenInstallCore = onOpenMods,
            )
            LoaderRuntimeEnvCard(controller, privReady, coreState, enabledModulesCount, onOpenMods)
            LoaderCustomizeShortcutCard(onOpenCustomize)
            LoaderRuntimeLogCard(controller)
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun LoaderHeroCard(
    controller: AppController,
    selected: ChannelEntry?,
    onOpenMods: () -> Unit,
) {
    // Pure Vanilla Launcher Hero Card
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_xingshu_brand),
                    contentDescription = "星枢启动器",
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(14.dp)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "吉星派对 · 纯净启动台",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = selected?.let { "${it.label} (${it.packageName})" } ?: "尚未选择游戏渠道",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (controller.channels.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(controller.channels, key = { it.packageName }) { ch ->
                        val isSelected = ch.packageName == controller.selectedPackageName
                        FilterChip(
                            selected = isSelected,
                            onClick = { controller.selectChannel(ch.packageName) },
                            label = {
                                Text(
                                    text = if (ch.versionName.isNotEmpty()) "${ch.label} ${ch.versionName}" else ch.label,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Rounded.SportsEsports, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                        )
                    }
                }
            }

            Button(
                onClick = { controller.launchSelectedGame() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(15.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "启动游戏",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onOpenMods,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("星枢官方插件 / 模组", maxLines = 1, softWrap = false)
                }
                FilledTonalButton(
                    onClick = { controller.scanPackagesAndInspect() },
                    enabled = !controller.busy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("刷新", maxLines = 1, softWrap = false)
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
    val selected = controller.selectedChannel()
    // Compact Status Overview Card
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "当前运行环境",
                    style = MaterialTheme.typography.titleMedium,
                )
                AssistChip(
                    onClick = { controller.showConnectSheet = true },
                    label = { Text(if (privReady) controller.privilegeChipLabel() else "配置授权") },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.Usb,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            val installedCoreVer = selected?.installedRuntimeVersion.orEmpty()
            val installedShortVer = CoreRuntimeSpec.formatShortVersion(
                installedCoreVer.ifEmpty { controller.coreSpec.runtimeVersion }
            )
            val targetShortVer = CoreRuntimeSpec.formatShortVersion(controller.coreSpec.runtimeVersion)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusMetricTile(
                    title = "星枢官方插件",
                    value = when (coreState) {
                        "installed" -> if (installedShortVer.isNotEmpty()) "已安装 $installedShortVer" else "已安装"
                        "upgrade" -> if (installedCoreVer.isNotEmpty()) {
                            "有新版 ($installedShortVer→$targetShortVer)"
                        } else {
                            "有新版 (→$targetShortVer)"
                        }
                        "speed_micro" -> "独立极速引擎"
                        "conflict" -> "存在冲突"
                        "vanilla" -> "未安装 · 纯净"
                        "unverified" -> if (privReady) "待检测" else "纯净可用"
                        else -> coreState
                    },
                    modifier = Modifier.weight(1f),
                )
                StatusMetricTile(
                    title = "官方功能模组",
                    value = "$enabledModulesCount / ${controller.officialModules.size} 项",
                    modifier = Modifier.weight(1f),
                )
                StatusMetricTile(
                    title = "游戏账号",
                    value = controller.boundSession?.let { "UID ${it.uid}" } ?: "未登录",
                    modifier = Modifier.weight(1f),
                )
            }

            if (coreState == "upgrade") {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.SystemUpdateAlt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "星枢核心框架有新版可更新",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        val installedDesc = installedCoreVer.ifEmpty { "旧版星枢" }
                        Text(
                            text = "当前已安装：$installedDesc -> 最新版本：${controller.coreSpec.runtimeVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                                enabled = !controller.busy && !controller.batchModsBusy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("立即更新核心", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onOpenMods,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("前往模组页", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            if (controller.runtimeProgress.active) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val prog = controller.runtimeProgress
                    val frac = if (prog.total > 0L) (prog.received.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f) else 0f
                    Text(
                        text = prog.stage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (prog.total > 0L) {
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "默认纯净启动原版；需开启悬浮球、${controller.officialModules.size} 项星枢功能或局内开房时，前往「模组」页按需安装核心插件。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LoaderSpeedEngineCard(
    controller: AppController,
    privReady: Boolean,
    onOpenMods: () -> Unit,
) {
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

    OutlinedCard(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
        ),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        shape = RoundedCornerShape(13.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = if (isActive) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .padding(8.dp)
                                .size(22.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "极速引擎 · 纯加速",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val verTag = speed.catalogVersion.ifEmpty { speed.gameVersion }
                            if (verTag.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f),
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = "v$verTag",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = "免星枢框架 · 官方更新后本地自动适配",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = isActive,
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
                    enabled = !busy && !isFullFramework,
                )
            }

            if (controller.speedEngineBusy) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
            }

            // Live status strip
            val statusContainerColor = when {
                isFullFramework -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                isActive && speed.runtimeAlive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.90f)
                isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f)
            }
            val statusContentColor = when {
                isFullFramework -> MaterialTheme.colorScheme.onTertiaryContainer
                isActive -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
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
                color = statusContainerColor,
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = statusLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = statusContentColor,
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
                                tint = statusContentColor,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }

            if (isFullFramework) {
                FilledTonalButton(
                    onClick = onOpenMods,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("前往模组页管理星枢核心框架")
                }
            } else {
                // Target multiplier readout + slider
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isActive) "实时倍速" else "预设倍速",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (!isActive && isPatched) "$scaleLabel（已暂停）" else scaleLabel,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }

                    Slider(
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

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        items(presets) { preset ->
                            val selectedPreset = kotlin.math.abs(sliderValue - preset) < 0.05f
                            FilterChip(
                                selected = selectedPreset,
                                onClick = {
                                    sliderValue = preset
                                    controller.updateSpeedEnginePreferences(preset, speed.protectThinking)
                                },
                                enabled = !busy,
                                label = {
                                    Text(
                                        text = String.format(Locale.US, "%.1fx", preset),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = if (selectedPreset) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

                // Real-clock protection toggle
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
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "高倍速下选人、出牌与房间保活维持真实墙钟，防止超时踢房",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = speed.protectThinking,
                        onCheckedChange = { checked ->
                            controller.updateSpeedEnginePreferences(sliderValue, checked)
                        },
                        enabled = !busy,
                    )
                }

                if (!privReady) {
                    FilledTonalButton(
                        onClick = { controller.showConnectSheet = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Usb, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("连接授权后开启极速引擎")
                    }
                } else if (isPatched) {
                    OutlinedButton(
                        onClick = { controller.restoreSpeedEngineVanilla() },
                        enabled = !busy && !speed.gameRunning,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (speed.gameRunning) "请先退出游戏后再还原纯净原版" else "卸载极速引擎并还原纯净原版")
                    }
                }
            }

            if (speed.notice.isNotEmpty()) {
                Text(
                    text = speed.notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun LoaderCustomizeShortcutCard(onOpenCustomize: () -> Unit) {
    // Quick Customize Banner
    OutlinedCard(
        onClick = onOpenCustomize,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("个性化主题与壁纸", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "支持动态深浅色、6 套星枢色板、自定义 Hex 与相册背景",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            TextButton(onClick = onOpenCustomize) {
                Text("设置")
            }
        }
    }
}

@Composable
private fun LoaderRuntimeLogCard(controller: AppController) {
    // Collapsible Runtime Log Card
    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("运行状态", style = MaterialTheme.typography.titleMedium)
                }
                IconButton(onClick = { controller.logExpanded = !controller.logExpanded }) {
                    Icon(
                        if (controller.logExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "展开或收起日志",
                    )
                }
            }
            Text(
                text = controller.statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AnimatedVisibility(visible = controller.logExpanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (controller.logs.isEmpty()) {
                        Text("暂无操作记录。", style = MaterialTheme.typography.bodySmall)
                    } else {
                        controller.logs.take(15).forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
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
private fun StatusMetricTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
