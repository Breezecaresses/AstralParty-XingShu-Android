package app.xingshu.installer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ModsScreen(
    controller: AppController,
    onOpenWorkshop: () -> Unit = {},
) {
    var selectedGroup by remember { mutableStateOf("全部") }
    val activeModules = controller.officialModules
    val availableGroups = remember(activeModules) { OfficialModulesCatalog.groupsFor(activeModules) }
    val selected = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()
    val coreState = selected?.installState ?: "unverified"
    val enabledCount = activeModules.count { controller.officialModuleStates[it.id] == "enabled" }
    val hasAnyOfficial = controller.officialModuleStates.isNotEmpty() || controller.legacyModuleIds.isNotEmpty()
    val visibleModules = remember(selectedGroup, activeModules) {
        if (selectedGroup == "全部") activeModules
        else activeModules.filter { it.group == selectedGroup }
    }
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    LaunchedEffect(Unit) {
        controller.refreshWorkshopAsync(userInitiated = false)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 24.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(4.dp))
        }

        // Progressive onboarding checklist card ("开始前还差几步")
        item {
            OnboardingChecklistCard(
                controller = controller,
                onOpenInstallCore = { controller.installOrRestoreCorePlugin(restore = false) },
            )
        }

        // Pinned Core Plugin Card: 星枢官方插件 Mod
        item {
            OutlinedCard(
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                ),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "星枢官方插件 Mod（核心框架）",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val installedVer = selected?.installedRuntimeVersion.orEmpty()
                        val installedShort = CoreRuntimeSpec.formatShortVersion(
                            installedVer.ifEmpty { controller.coreSpec.runtimeVersion }
                        )
                        val targetShort = CoreRuntimeSpec.formatShortVersion(controller.coreSpec.runtimeVersion)
                        AssistChip(
                            onClick = { controller.inspectSelectedAsync() },
                            colors = if (coreState == "upgrade") {
                                AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    labelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            } else {
                                AssistChipDefaults.assistChipColors()
                            },
                            label = {
                                Text(
                                    text = when (coreState) {
                                        "installed" -> if (installedShort.isNotEmpty()) "已安装 $installedShort" else "已安装"
                                        "upgrade" -> "有新版 $targetShort"
                                        "speed_micro" -> "独立极速引擎"
                                        "conflict" -> "冲突"
                                        "vanilla" -> "纯净原版"
                                        else -> "未检测"
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                        )
                    }

                    val channelLabel = selected?.label ?: controller.selectedPackageName
                    val installedVerText = selected?.installedRuntimeVersion.orEmpty()
                    Text(
                        text = when (coreState) {
                            "installed" -> {
                                val shownVer = installedVerText.ifEmpty { controller.coreSpec.runtimeVersion }
                                "目标：$channelLabel · 当前版本：$shownVer（已是最新 · 游戏 ${controller.coreSpec.gameVersion}）"
                            }
                            "upgrade" -> {
                                val fromVer = installedVerText.ifEmpty { "旧版星枢" }
                                "目标：$channelLabel · 当前已安装：$fromVer -> 最新版：${controller.coreSpec.runtimeVersion}"
                            }
                            "speed_micro" -> "目标：$channelLabel · 当前已启用首页独立极速引擎（免星枢框架）；点击下方按钮可切换完整星枢框架或还原纯净原版"
                            else -> "目标：$channelLabel · 最新核心：${controller.coreSpec.runtimeVersion}（游戏 ${controller.coreSpec.gameVersion}）"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (coreState == "upgrade") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (coreState == "upgrade") {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.90f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.SystemUpdateAlt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "检测到新版核心框架可更新：${installedVerText.ifEmpty { "旧版星枢" }} -> ${controller.coreSpec.runtimeVersion}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                    Text(
                        text = "使用下方 ${activeModules.size} 项官方功能或局内开房时按需安装，可随时无损还原原版",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    if (controller.runtimeProgress.active) {
                        val prog = controller.runtimeProgress
                        val frac = if (prog.total > 0L) (prog.received.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f) else 0f
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${prog.stage} (${PayloadDownloadManager.formatBytes(prog.received)} / ${PayloadDownloadManager.formatBytes(prog.total)})",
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                            enabled = !controller.busy && !controller.batchModsBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when (coreState) {
                                    "installed" -> "重新校验安装"
                                    "upgrade" -> "立即更新至 ${CoreRuntimeSpec.formatShortVersion(controller.coreSpec.runtimeVersion)}"
                                    else -> "安装官方插件 Mod"
                                },
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        OutlinedButton(
                            onClick = { controller.installOrRestoreCorePlugin(restore = true) },
                            enabled = !controller.busy && !controller.batchModsBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.height(42.dp),
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("还原原版", maxLines = 1, softWrap = false)
                        }
                    }

                    FilledTonalButton(
                        onClick = { controller.requestPickManualCoreBundle() },
                        enabled = !controller.busy && !controller.batchModsBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp),
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("手动替换插件文件（选择本地 __data）", maxLines = 1, softWrap = false)
                    }

                    if (controller.selectedPackageName.contains("huawei", ignoreCase = true)) {
                        Text(
                            text = "鸿蒙兼容目录：${GamePackageCatalog.harmonyCompatFilesHint(controller.selectedPackageName)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Compact First-Screen Local Mod Import Bar
        item {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.24f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "本地 Mod 导入 (.zip / .xspkg)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    append("外部包 ${controller.installedMods.size} 项 · 贴图 ${controller.totalModPngCount} 张")
                                    if (controller.totalModBundleCount > 0) {
                                        append(" · 资源包 ${controller.totalModBundleCount} 个")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = { controller.requestImportLocalArchive() },
                            enabled = !controller.modTaskBusy && !controller.busy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("导入", maxLines = 1, softWrap = false)
                        }
                        FilledTonalButton(
                            onClick = onOpenWorkshop,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("工坊", maxLines = 1, softWrap = false)
                        }
                    }

                    if (controller.modTaskBusy && controller.modProgress.stage.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = controller.modProgress.stage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        // High-Contrast Sub-Tab Switcher: Official Modules vs Local & External Mods
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val officialSelected = controller.modsSubTab != "local"
                    Surface(
                        onClick = { controller.modsSubTab = "official" },
                        color = if (officialSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "官方模块 (${activeModules.size})",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (officialSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (officialSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                    val localSelected = controller.modsSubTab == "local"
                    Surface(
                        onClick = { controller.modsSubTab = "local" },
                        color = if (localSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "本地与外部 Mod (${controller.installedMods.size})",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (localSelected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (localSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        if (controller.modsSubTab != "local") {
            // Compact Batch One-Click Card: 19 Official Modules
            item {
            OutlinedCard(
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                ),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "星枢官方功能模组（${activeModules.size} 项）",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "已开启 $enabledCount / ${activeModules.size} 项 · 一键装卸或下方逐项开关",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButtonBtn(onClick = { controller.refreshInstalledModsAsync() })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { controller.installAllOfficialModules(includeCore = true) },
                            enabled = !controller.busy && !controller.batchModsBusy,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("一键装全 (${activeModules.size} 项)", maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = { controller.uninstallAllOfficialModules() },
                            enabled = !controller.busy && !controller.batchModsBusy && hasAnyOfficial,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(38.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("全部卸载", maxLines = 1, softWrap = false)
                        }
                    }

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(availableGroups) { grp ->
                            FilterChip(
                                selected = selectedGroup == grp,
                                onClick = { selectedGroup = grp },
                                label = { Text(grp, maxLines = 1, softWrap = false) },
                            )
                        }
                    }

                    if (controller.legacyModuleIds.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "检测到 ${controller.legacyModuleIds.size} 个旧版残留功能模块（${controller.legacyModuleIds.joinToString("、")}），可直接清理以免占数或冲突。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { controller.cleanLegacyOfficialModules() },
                                    enabled = !controller.busy && !controller.batchModsBusy,
                                ) {
                                    Text("清理残留")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Individual Official Modules Switches (2-column grid on tablets)
        if (isTablet) {
            val pairedModules = visibleModules.chunked(2)
            items(pairedModules, key = { pair -> pair.joinToString("_") { it.id } }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    pair.forEach { mod ->
                        OfficialModuleCard(
                            mod = mod,
                            checked = (controller.officialModuleStates[mod.id] ?: "not_installed") == "enabled",
                            controller = controller,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size < 2) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(visibleModules, key = { it.id }) { mod ->
                OfficialModuleCard(
                    mod = mod,
                    checked = (controller.officialModuleStates[mod.id] ?: "not_installed") == "enabled",
                    controller = controller,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        } else {
        // Community & Local Installed Packs Header
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "本地导入与社区 Mod 包",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = buildString {
                            append("当前 modimg 贴图 ${controller.totalModPngCount} 张")
                            if (controller.totalModBundleCount > 0) {
                                append(" · 已替换资源包 ${controller.totalModBundleCount} 个")
                            }
                            append(" · 已安装外部包 ${controller.installedMods.size} 项")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = { controller.requestImportLocalArchive() },
                    enabled = !controller.modTaskBusy && !controller.busy,
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导入本地包")
                }
            }
        }

        if (controller.installedMods.isEmpty()) {
            item {
                OutlinedCard(
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    ),
                ) {
                    Text(
                        text = "暂无已安装的社区模组或本地导入 Mod；可从「工坊」下载或点击上方「导入本地包」选择 .zip（支持星枢外部插件 .dll、modimg 立绘包与安卓 AssetBundles 模型/动画整合包）或 .xspkg 文件。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else if (isTablet) {
            val pairedInstalled = controller.installedMods.chunked(2)
            items(pairedInstalled, key = { pair -> pair.joinToString("_") { it.id } }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    pair.forEach { entry ->
                        InstalledModCard(entry = entry, controller = controller, modifier = Modifier.weight(1f))
                    }
                    if (pair.size < 2) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(controller.installedMods, key = { it.id }) { entry ->
                InstalledModCard(entry = entry, controller = controller, modifier = Modifier.fillMaxWidth())
            }
        }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }
}

@Composable
private fun OfficialModuleCard(
    mod: OfficialModulesCatalog.OfficialModule,
    checked: Boolean,
    controller: AppController,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(
        modifier = modifier,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        val isNativeAntiCensor = mod.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(40.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        if (isNativeAntiCensor) Icons.Rounded.Image else Icons.Rounded.Extension,
                        contentDescription = null,
                        tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = mod.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        color = if (isNativeAntiCensor) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = if (isNativeAntiCensor) "免框架" else mod.group,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isNativeAntiCensor) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = mod.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = checked,
                enabled = !controller.busy && !controller.batchModsBusy && (!isNativeAntiCensor || !controller.nativeAntiCensorBusy),
                onCheckedChange = { enable -> controller.toggleOfficialModule(mod.id, enable) },
            )
        }
    }
}

@Composable
private fun InstalledModCard(
    entry: InstalledModEntry,
    controller: AppController,
    modifier: Modifier = Modifier,
) {
    val workshopMod = remember(entry.id, controller.workshopMods.size) {
        controller.workshopMods.firstOrNull { it.id == entry.id }
    }
    val hasUpdate = remember(entry.id, entry.version, entry.sha256, workshopMod) {
        workshopMod != null &&
            workshopMod.androidInstallable &&
            AndroidWorkshopClient.hasModUpdate(
                entry.version,
                entry.sha256,
                workshopMod.version,
                workshopMod.sha256,
                entry.isXspkgModule() || workshopMod.isXspkgModule(),
            )
    }
    OutlinedCard(
        modifier = modifier,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.name.ifEmpty { entry.id },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasUpdate && workshopMod != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = "可更新 v${workshopMod.version}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                val kindLabel = when {
                    entry.isXspkgModule() -> "优化模块 (.xspkg)"
                    entry.isPluginMod() ->
                        "星枢外部插件 (${maxOf(1, entry.pluginCount)} 个插件)"
                    entry.isBundleMod() && entry.modImgCount > 0 ->
                        "全量整合包 (${entry.modImgCount} 立绘 · ${entry.bundleCount} 资源包)"
                    entry.isBundleMod() ->
                        "模型/动画包 (${entry.bundleCount} 资源包)"
                    else -> "贴图包 (modimg)"
                }
                Text(
                    text = "$kindLabel · v${entry.version} · 文件 ${entry.presentCount}/${maxOf(1, entry.declaredCount)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (hasUpdate && workshopMod != null) {
                Button(
                    onClick = { controller.downloadAndInstallWorkshopMod(workshopMod) },
                    enabled = !controller.modTaskBusy && !controller.busy,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("更新")
                }
            }
            OutlinedButton(
                onClick = { controller.removeInstalledMod(entry) },
                enabled = !controller.modTaskBusy && !controller.busy,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("卸载")
            }
        }
    }
}

@Composable
private fun IconButtonBtn(onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick = onClick) {
        Icon(Icons.Rounded.Refresh, contentDescription = "刷新列表")
    }
}
