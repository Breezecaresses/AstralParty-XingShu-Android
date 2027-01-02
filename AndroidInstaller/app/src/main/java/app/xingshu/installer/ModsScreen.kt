package app.xingshu.installer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ModsScreen(
    controller: AppController,
    onOpenWorkshop: () -> Unit = {},
) {
    val xs = XsPalette
    var selectedGroup by remember { mutableStateOf("全部") }
    val activeModules = controller.officialModules
    val availableGroups = remember(activeModules) { OfficialModulesCatalog.groupsFor(activeModules) }
    val selected = controller.selectedChannel()
    val coreState = selected?.installState ?: "unverified"
    val enabledCount = activeModules.count { controller.officialModuleStates[it.id] == "enabled" }
    val hasAnyOfficial = controller.officialModuleStates.isNotEmpty() || controller.legacyModuleIds.isNotEmpty()
    val isLocalTab = controller.modsSubTab == "local" || controller.modsSubTab == "external"
    val visibleModules = remember(selectedGroup, activeModules) {
        if (selectedGroup == "全部") activeModules
        else activeModules.filter { it.group == selectedGroup }
    }
    val groupedModules = remember(visibleModules, selectedGroup) {
        if (selectedGroup != "全部") {
            listOf(selectedGroup to visibleModules)
        } else {
            val map = LinkedHashMap<String, MutableList<OfficialModulesCatalog.OfficialModule>>()
            for (m in visibleModules) {
                map.getOrPut(m.group) { mutableListOf() }.add(m)
            }
            map.entries.map { it.key to it.value.toList() }
        }
    }
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    LaunchedEffect(Unit) {
        controller.refreshWorkshopAsync(userInitiated = false)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(if (isTablet) 16.dp else 12.dp))
            XsPageHeader(
                title = "模组",
                subtitle = "已开启 $enabledCount / ${activeModules.size} 项官方功能 · 外部包 ${controller.installedMods.size} 项",
                trailing = {
                    IconButton(onClick = { controller.refreshInstalledModsAsync() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新模组列表",
                            tint = xs.text2,
                        )
                    }
                },
            )
        }

        // Progressive onboarding checklist card
        item {
            OnboardingChecklistCard(
                controller = controller,
                onOpenInstallCore = { controller.installOrRestoreCorePlugin(restore = false) },
            )
        }

        // Pinned Core Plugin Card with Desktop Hub dark raised top band (.xs-mcard[data-mine])
        item {
            CoreFrameworkCard(
                controller = controller,
                selected = selected,
                coreState = coreState,
                moduleCount = activeModules.size,
            )
        }

        // Compact Tinted Local Mod Import Ribbon (Desktop .xs-presets strip tint)
        item {
            Surface(
                color = xs.tile,
                contentColor = xs.tileFg,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, xs.line),
                shadowElevation = 0.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "本地 Mod 导入 (.zip / .xspkg)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = xs.text,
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
                                color = xs.text3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        XsButton(
                            text = "导入",
                            onClick = { controller.requestImportLocalArchive() },
                            enabled = !controller.modTaskBusy && !controller.busy,
                            style = XsButtonStyle.Primary,
                            leadingIcon = Icons.Rounded.FileUpload,
                            compact = true,
                        )
                        XsButton(
                            text = "工坊",
                            onClick = onOpenWorkshop,
                            style = XsButtonStyle.Outline,
                            leadingIcon = Icons.Rounded.Explore,
                            compact = true,
                        )
                    }

                    if (controller.modTaskBusy && controller.modProgress.stage.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                text = controller.modProgress.stage,
                                style = MaterialTheme.typography.bodySmall,
                                color = xs.text,
                            )
                            XsStepProgressBar(progress = null, onDark = false)
                        }
                    }
                }
            }
        }

        // Desktop Hub .xs-seg Sub-Tab Switcher
        item {
            XsSegmentedControl(
                items = listOf(
                    "官方模块 (${activeModules.size})",
                    "本地与外部 (${controller.installedMods.size})",
                ),
                selectedIndex = if (isLocalTab) 1 else 0,
                onSelect = { idx ->
                    controller.modsSubTab = if (idx == 0) "official" else "local"
                },
            )
        }

        if (!isLocalTab) {
            // Official Modules Batch Controls & Filter Strip
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        XsButton(
                            text = "一键装全 (${activeModules.size} 项)",
                            onClick = { controller.installAllOfficialModules(includeCore = true) },
                            enabled = !controller.busy && !controller.batchModsBusy,
                            style = XsButtonStyle.Primary,
                            leadingIcon = Icons.Rounded.CheckCircle,
                            compact = true,
                            modifier = Modifier.weight(1f),
                        )
                        XsButton(
                            text = "全部卸载",
                            onClick = { controller.uninstallAllOfficialModules() },
                            enabled = !controller.busy && !controller.batchModsBusy && hasAnyOfficial,
                            style = XsButtonStyle.Outline,
                            leadingIcon = Icons.Rounded.DeleteOutline,
                            compact = true,
                        )
                    }

                    XsFilterStrip(
                        items = availableGroups.map { it to it },
                        selectedKey = selectedGroup,
                        onSelect = { selectedGroup = it },
                    )

                    if (controller.legacyModuleIds.isNotEmpty()) {
                        XsNoteBanner(
                            title = "发现 ${controller.legacyModuleIds.size} 个旧版残留模块",
                            message = "${controller.legacyModuleIds.joinToString("、")}，可直接清理以免占数或冲突。",
                            tone = XsNoteTone.Attention,
                            actionLabel = "清理残留",
                            actionEnabled = !controller.busy && !controller.batchModsBusy,
                            onAction = { controller.cleanLegacyOfficialModules() },
                        )
                    }
                }
            }

            // Editorial Hairline Groups matching Desktop Hub mods.css (1.5dp ink rule + 1dp hairline rows)
            groupedModules.forEach { (groupName, groupMods) ->
                val groupOn = groupMods.count { controller.officialModuleStates[it.id] == "enabled" }
                item(key = "grp_hdr_$groupName") {
                    XsSectionHeader(
                        title = groupName,
                        rightText = "$groupOn / ${groupMods.size}",
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }

                if (isTablet) {
                    val pairs = groupMods.chunked(2)
                    items(pairs, key = { pair -> "row_${groupName}_${pair.joinToString("_") { it.id }}" }) { pair ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(20.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                pair.forEach { mod ->
                                    OfficialModuleHairlineRow(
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
                            HorizontalDivider(thickness = 1.dp, color = xs.line)
                        }
                    }
                } else {
                    items(groupMods, key = { "mod_${it.id}" }) { mod ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            OfficialModuleHairlineRow(
                                mod = mod,
                                checked = (controller.officialModuleStates[mod.id] ?: "not_installed") == "enabled",
                                controller = controller,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            HorizontalDivider(thickness = 1.dp, color = xs.line)
                        }
                    }
                }
            }
        } else {
            // Local & External Installed Mods Sub-Tab
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    XsSectionHeader(
                        title = "本地导入与社区 Mod 包",
                        rightText = "${controller.installedMods.size} 项",
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = buildString {
                                append("贴图 ${controller.totalModPngCount} 张")
                                if (controller.totalModBundleCount > 0) {
                                    append(" · 资源包 ${controller.totalModBundleCount} 个")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                        XsButton(
                            text = "导入本地包",
                            onClick = { controller.requestImportLocalArchive() },
                            enabled = !controller.modTaskBusy && !controller.busy,
                            style = XsButtonStyle.Outline,
                            leadingIcon = Icons.Rounded.FileUpload,
                            compact = true,
                        )
                    }
                }
            }

            if (controller.installedMods.isEmpty()) {
                item {
                    XsCard(containerColor = xs.surface) {
                        Text(
                            text = "暂无已安装的社区模组或本地导入 Mod；可从「工坊」下载或点击上方「导入本地包」选择 .zip（支持星枢外部插件 .dll、modimg 立绘包与安卓 AssetBundles 模型/动画整合包）或 .xspkg 文件。",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                }
            } else if (isTablet) {
                val pairedInstalled = controller.installedMods.chunked(2)
                items(pairedInstalled, key = { pair -> "inst_${pair.joinToString("_") { it.id }}" }) { pair ->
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
                items(controller.installedMods, key = { "inst_${it.id}" }) { entry ->
                    InstalledModCard(entry = entry, controller = controller, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun CoreFrameworkCard(
    controller: AppController,
    selected: ChannelEntry?,
    coreState: String,
    moduleCount: Int,
) {
    val xs = XsPalette
    val installedVer = selected?.installedRuntimeVersion.orEmpty()
    val installedShort = CoreRuntimeSpec.formatShortVersion(
        installedVer.ifEmpty { controller.coreSpec.runtimeVersion }
    )
    val targetShort = CoreRuntimeSpec.formatShortVersion(controller.coreSpec.runtimeVersion)
    val channelLabel = selected?.label ?: controller.selectedPackageName

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = xs.surface,
        contentColor = xs.text,
        border = BorderStroke(1.dp, xs.line),
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Signature dark raised top band (--xs-raised) mirroring Desktop Hub owned mod card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(xs.raised)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    XsBrandMark(
                        size = 36.dp,
                        tint = xs.yellow,
                        cutoutBg = xs.raised,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "星枢官方插件 Mod（核心框架）",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.onRaised,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when (coreState) {
                                "installed" -> "$channelLabel · ${installedVer.ifEmpty { controller.coreSpec.runtimeVersion }}（游戏 ${controller.coreSpec.gameVersion}）"
                                "upgrade" -> "$channelLabel · ${installedVer.ifEmpty { "旧版" }} → ${controller.coreSpec.runtimeVersion}"
                                "speed_micro" -> "$channelLabel · 当前已启用首页独立极速引擎"
                                else -> "$channelLabel · 目标 ${controller.coreSpec.runtimeVersion}（游戏 ${controller.coreSpec.gameVersion}）"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = xs.onRaised2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        onClick = { controller.inspectSelectedAsync() },
                        shape = RoundedCornerShape(6.dp),
                        color = when (coreState) {
                            "upgrade", "conflict" -> xs.yellow
                            "installed" -> Color.White.copy(alpha = 0.14f)
                            else -> Color.White.copy(alpha = 0.10f)
                        },
                    ) {
                        Text(
                            text = when (coreState) {
                                "installed" -> if (installedShort.isNotEmpty()) "已安装 $installedShort" else "已安装"
                                "upgrade" -> "有新版 $targetShort"
                                "speed_micro" -> "独立极速"
                                "conflict" -> "存在冲突"
                                "vanilla" -> "纯净原版"
                                else -> "检测状态"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (coreState == "upgrade" || coreState == "conflict") xs.onYellow else xs.onRaised,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (coreState == "upgrade") {
                    XsNoteBanner(
                        title = "检测到新版核心框架可更新",
                        message = "${installedVer.ifEmpty { "旧版星枢" }} → ${controller.coreSpec.runtimeVersion}",
                        tone = XsNoteTone.Attention,
                    )
                }

                Text(
                    text = "使用下方 $moduleCount 项官方功能或局内开房时按需安装，可随时无损还原原版。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )

                if (controller.runtimeProgress.active) {
                    val prog = controller.runtimeProgress
                    val frac = if (prog.total > 0L) (prog.received.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f) else null
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = "${prog.stage} (${PayloadDownloadManager.formatBytes(prog.received)} / ${PayloadDownloadManager.formatBytes(prog.total)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text,
                        )
                        XsStepProgressBar(progress = frac, onDark = false)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsButton(
                        text = when (coreState) {
                            "installed" -> "重新校验安装"
                            "upgrade" -> "更新至 $targetShort"
                            else -> "安装官方插件 Mod"
                        },
                        onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                        enabled = !controller.busy && !controller.batchModsBusy,
                        style = if (coreState == "upgrade") XsButtonStyle.Launch else XsButtonStyle.Primary,
                        leadingIcon = if (coreState == "upgrade") Icons.Rounded.SystemUpdateAlt else Icons.Rounded.Download,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = "还原原版",
                        onClick = { controller.installOrRestoreCorePlugin(restore = true) },
                        enabled = !controller.busy && !controller.batchModsBusy,
                        style = XsButtonStyle.Outline,
                        leadingIcon = Icons.Rounded.Restore,
                        compact = true,
                    )
                }

                XsButton(
                    text = "手动替换插件文件（选择本地 __data）",
                    onClick = { controller.requestPickManualCoreBundle() },
                    enabled = !controller.busy && !controller.batchModsBusy,
                    style = XsButtonStyle.Quiet,
                    leadingIcon = Icons.Rounded.FileUpload,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (controller.selectedPackageName.contains("huawei", ignoreCase = true) || controller.harmonyDeviceInfo.isHarmonyOrHuawei) {
                    XsButton(
                        text = "华为 / 鸿蒙专属安装引导（含卓易通导出手动包）",
                        onClick = { controller.openHarmonyGuide() },
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "鸿蒙兼容目录：${GamePackageCatalog.harmonyCompatFilesHint(controller.selectedPackageName)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
            }
        }
    }
}

@Composable
private fun OfficialModuleHairlineRow(
    mod: OfficialModulesCatalog.OfficialModule,
    checked: Boolean,
    controller: AppController,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    val isNativeAntiCensor = mod.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID
    val switchEnabled = !controller.busy && !controller.batchModsBusy && (!isNativeAntiCensor || !controller.nativeAntiCensorBusy)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        XsTileIcon(
            icon = if (isNativeAntiCensor) Icons.Rounded.Image else Icons.Rounded.Extension,
            size = 38.dp,
            active = checked,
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
                    text = mod.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = xs.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isNativeAntiCensor) {
                    XsTag("免框架", tone = XsTagTone.Attention)
                }
            }
            Text(
                text = mod.description,
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        XsSwitch(
            checked = checked,
            enabled = switchEnabled,
            onCheckedChange = { enable -> controller.toggleOfficialModule(mod.id, enable) },
        )
    }
}

@Composable
private fun InstalledModCard(
    entry: InstalledModEntry,
    controller: AppController,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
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
    val kindLabel = when {
        entry.isXspkgModule() -> "优化模块 (.xspkg)"
        entry.isPluginMod() -> "星枢外部插件 (${maxOf(1, entry.pluginCount)} 个插件)"
        entry.isSkinPack() -> "精细皮肤包 (${entry.declaredCount} 项)"
        entry.isBundleMod() && entry.modImgCount > 0 ->
            "全量整合包 (${entry.modImgCount} 立绘 · ${entry.bundleCount} 资源包)"
        entry.isBundleMod() -> "模型/动画包 (${entry.bundleCount} 资源包)"
        else -> "贴图包 (modimg)"
    }

    XsCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            XsTileIcon(
                icon = if (entry.isPluginMod()) Icons.Rounded.Extension else Icons.Rounded.Inventory2,
                size = 38.dp,
                active = true,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = entry.name.ifEmpty { entry.id },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (entry.isPluginMod()) {
                        XsTag("含代码", tone = XsTagTone.Attention)
                    } else if (entry.isSkinPack()) {
                        XsTag("精细皮肤", tone = XsTagTone.CatVoice)
                    }
                    if (hasUpdate && workshopMod != null) {
                        XsTag("可更新 v${workshopMod.version}", tone = XsTagTone.Attention)
                    }
                }
                Text(
                    text = "$kindLabel · v${entry.version} · 文件 ${entry.presentCount}/${maxOf(1, entry.declaredCount)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            if (hasUpdate && workshopMod != null) {
                XsButton(
                    text = "更新",
                    onClick = { controller.downloadAndInstallWorkshopMod(workshopMod) },
                    enabled = !controller.modTaskBusy && !controller.busy,
                    style = XsButtonStyle.Primary,
                    leadingIcon = Icons.Rounded.SystemUpdateAlt,
                    compact = true,
                )
            }
            XsButton(
                text = "卸载",
                onClick = { controller.removeInstalledMod(entry) },
                enabled = !controller.modTaskBusy && !controller.busy,
                style = XsButtonStyle.Outline,
                compact = true,
            )
        }
    }
}
