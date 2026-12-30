package app.xingshu.installer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 1:1 mobile & tablet port of Desktop XingShu Hub `HomePage.tsx` + `ModBoard.tsx` + `CareerBlock.tsx`.
 * Calm editorial hierarchy: Status Headline -> Conditional To-Do List -> Fixed-Slot Interactive Mod Board -> My Record.
 * Persistent dark Launch Dock sits pinned above bottom nav (handled in XingShuMobileApp).
 */
@Composable
internal fun HomeScreen(
    controller: AppController,
    onOpenMods: (subTab: String) -> Unit,
    onOpenData: () -> Unit,
) {
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = if (isTablet) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(modifier = Modifier.height(if (isTablet) 14.dp else 10.dp))

        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(0.95f),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    HomeHeroStatement(controller)
                    HomeTodoSection(controller = controller, onOpenMods = onOpenMods)
                    HomeCareerCard(controller = controller, onOpenData = onOpenData)
                }
                Column(
                    modifier = Modifier.weight(1.15f),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    HomeModBoardCard(
                        controller = controller,
                        columns = 6,
                        onOpenMods = onOpenMods,
                    )
                }
            }
        } else {
            HomeHeroStatement(controller)
            HomeTodoSection(controller = controller, onOpenMods = onOpenMods)
            HomeModBoardCard(
                controller = controller,
                columns = 4,
                onOpenMods = onOpenMods,
            )
            HomeCareerCard(controller = controller, onOpenData = onOpenData)
        }

        // Extra breathing room so content scrolls cleanly above the persistent dark Launch Dock
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun HomeHeroStatement(controller: AppController) {
    val xs = XsPalette
    val channel = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()
    val hasCoreUpdate = controller.hasCoreFrameworkUpdate()
    val updatableMods = controller.workshopMods.count { controller.hasWorkshopModUpdate(it) }
    val enabledCount = controller.currentEnabledOfficialIds().size

    val headline = when {
        controller.channels.isEmpty() -> "先安装《吉星派对》。"
        channel?.running == true -> "游戏正在运行中。"
        !privReady -> "可以直接启动原版游戏。"
        hasCoreUpdate -> "星枢核心有新版本。"
        channel?.installState == "installed" && enabledCount > 0 ->
            "一切就绪，$enabledCount 个模组已经待命。"
        channel?.installState == "installed" ->
            "核心已就绪，点下面方格开启模组。"
        controller.speedEngine.bundleState == "speed_micro" ->
            "纯速微引擎已就绪（${String.format("%.1fx", controller.speedEngine.scale)}）。"
        else -> "星枢核心尚未安装。"
    }

    val subline = when {
        !privReady ->
            "如需安装官方插件或切换 ${controller.officialModules.size} 项模组，点击右上角完成 Root / 无线调试 / Shizuku 授权。"
        hasCoreUpdate ->
            "目标基线 ${CoreRuntimeSpec.shortVersionLabel(controller.coreSpec.runtimeVersion)} 已就绪，可直接在下方一键升级，也可进游戏大厅内免权限热更。"
        updatableMods > 0 ->
            "有 $updatableMods 个已装工坊模组发布了新版本，建议更新后再启动。"
        channel?.installState == "installed" -> {
            val ver = CoreRuntimeSpec.shortVersionLabel(
                controller.selectedInstalledCoreVersion().ifEmpty { controller.coreSpec.runtimeVersion }
            )
            "${channel.label} · 核心 $ver · 已装 ${controller.installedMods.size} 项外部资源"
        }
        else ->
            "纯启动器架构：未装核心时保持官方纯净原版，需要时随时一键装入并可无损还原。"
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = headline,
            style = MaterialTheme.typography.displayMedium.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Black,
                fontSize = 28.sp,
                lineHeight = 36.sp,
            ),
            color = xs.text,
        )
        Text(
            text = subline,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
            color = xs.text3,
        )
    }
}

private data class HomeTodoItem(
    val title: String,
    val detail: String,
    val actionLabel: String,
    val attention: Boolean,
    val onAction: () -> Unit,
)

@Composable
private fun HomeTodoSection(
    controller: AppController,
    onOpenMods: (String) -> Unit,
) {
    val xs = XsPalette
    val channel = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()
    val updatableMods = controller.workshopMods.count { controller.hasWorkshopModUpdate(it) }
    val availAppUpdate = controller.availableUpdate

    val todos = buildList {
        if (!privReady) {
            add(
                HomeTodoItem(
                    title = "连接本地文件访问授权",
                    detail = "支持 Root / 本机无线调试（免 Root）/ Shizuku，连接后即可装核心与开模组。",
                    actionLabel = "去授权",
                    attention = true,
                    onAction = { controller.showConnectSheet = true },
                )
            )
        } else if (controller.hasCoreFrameworkUpdate()) {
            add(
                HomeTodoItem(
                    title = "更新星枢核心至 ${CoreRuntimeSpec.shortVersionLabel(controller.coreSpec.runtimeVersion)}",
                    detail = "更新后自动保留全部模组开关与自定义外观配置。",
                    actionLabel = "一键更新",
                    attention = true,
                    onAction = { controller.installOrRestoreCorePlugin(restore = false) },
                )
            )
        } else if (channel != null && channel.installState != "installed" && controller.speedEngine.bundleState != "speed_micro") {
            add(
                HomeTodoItem(
                    title = "安装星枢官方插件核心",
                    detail = "启用 42 项官方模组的前置核心框架，安装前自动备份官方原版。",
                    actionLabel = "安装核心",
                    attention = true,
                    onAction = { controller.installOrRestoreCorePlugin(restore = false) },
                )
            )
        }

        if (updatableMods > 0) {
            add(
                HomeTodoItem(
                    title = "$updatableMods 个工坊模组有新版本",
                    detail = "打开工坊可更新队列一键核对并升级。",
                    actionLabel = "查看更新",
                    attention = true,
                    onAction = {
                        controller.workshopKindFilter = "updatable"
                        onOpenMods("workshop")
                    },
                )
            )
        }

        if (availAppUpdate != null) {
            val ver = runCatching { availAppUpdate.version() }.getOrDefault("")
            add(
                HomeTodoItem(
                    title = "星枢启动器有新版 v$ver",
                    detail = "点击查看更新说明并直接下载签名安装包。",
                    actionLabel = "查看更新",
                    attention = true,
                    onAction = { controller.showUpdateModal = true },
                )
            )
        }
    }

    if (todos.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(
            title = "等你处理",
            rightText = "${todos.size} 项",
        )
        XsCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
            todos.forEachIndexed { idx, item ->
                if (idx > 0) HorizontalDivider(thickness = 1.dp, color = xs.line)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    XsDot(
                        size = 8.dp,
                        color = if (item.attention) xs.yellow else xs.pink,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = xs.text,
                        )
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                    XsButton(
                        text = item.actionLabel,
                        onClick = item.onAction,
                        enabled = !controller.busy,
                        style = if (idx == 0) XsButtonStyle.Primary else XsButtonStyle.Outline,
                        compact = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeModBoardCard(
    controller: AppController,
    columns: Int,
    onOpenMods: (String) -> Unit,
) {
    val xs = XsPalette
    val haptic = LocalHapticFeedback.current
    val orderedMods = remember(controller.officialModules) {
        ModCatalogMeta.sortedStable(controller.officialModules)
    }
    val rowsPerPage = 3
    val pageCapacity = columns * rowsPerPage
    // Append one virtual "browse workshop" cell at the end
    val totalCells = orderedMods.size + 1
    val pageCount = ((totalCells + pageCapacity - 1) / pageCapacity).coerceAtLeast(1)
    var pageIndex by remember { mutableIntStateOf(0) }
    if (pageIndex >= pageCount) pageIndex = pageCount - 1

    var captionText by remember { mutableStateOf("轻点方格开关模组；位置固定不跳动，左右翻页查看全部 ${orderedMods.size} 项。") }
    val activePreset = controller.activeModPreset()
    val driftCount = controller.activePresetDriftCount()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Header + Preset quick chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "模组棋盘",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                ),
                color = xs.text,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "方案",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = xs.text2,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenMods("presets") }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
                Text(
                    text = "全部模组 >",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = xs.pinkText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenMods("official") }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }

        // Optional preset chips strip when user has saved presets
        if (controller.modPresets.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                controller.modPresets.forEach { preset ->
                    val selected = activePreset?.id == preset.id
                    Surface(
                        onClick = { controller.applyModPreset(preset) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) xs.raised else xs.surface,
                        border = BorderStroke(1.dp, if (selected) xs.raised else xs.line),
                        shadowElevation = 0.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (selected) XsDot(size = 6.dp, color = xs.yellow)
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) xs.onRaised else xs.text2,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Unsaved drift banner
        if (activePreset != null && driftCount > 0) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = xs.noteBg,
                border = BorderStroke(1.dp, xs.noteLine),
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
                        text = "相对方案「${activePreset.name}」有 $driftCount 处未保存改动",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = xs.noteFg,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "撤销",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = xs.noteFg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { controller.applyModPreset(activePreset) }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                    Text(
                        text = "保存",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = xs.pinkText,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { controller.overwriteActiveModPreset() }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }
        }

        // Fixed-position square mod board
        XsCard(
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(12.dp),
        ) {
            val start = pageIndex * pageCapacity
            val pageIndices = (0 until pageCapacity).map { start + it }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pageIndices.chunked(columns).forEach { rowIndices ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowIndices.forEach { cellIdx ->
                            when {
                                cellIdx < orderedMods.size -> {
                                    val mod = orderedMods[cellIdx]
                                    val isAntiCensor = mod.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID
                                    val enabled = if (isAntiCensor) {
                                        controller.nativeAntiCensorEnabled
                                    } else {
                                        controller.officialModuleStates[mod.id] == "enabled"
                                    }
                                    val canTap = !controller.modTaskBusy && !controller.batchModsBusy && !controller.nativeAntiCensorBusy
                                    val tileShape = RoundedCornerShape(14.dp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(tileShape)
                                            .background(if (enabled) xs.cellOn else xs.cellOff)
                                            .clickable(enabled = canTap) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                val nextState = !enabled
                                                captionText = "${mod.name}：${ModCatalogMeta.shortBrief(mod)}"
                                                if (isAntiCensor) {
                                                    controller.toggleNativeAntiCensor(nextState)
                                                } else {
                                                    controller.toggleOfficialModule(mod.id, nextState)
                                                }
                                            }
                                            .padding(horizontal = 5.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            XsModGlyph(
                                                moduleId = mod.id,
                                                fallbackTitle = mod.name,
                                                tint = if (enabled) xs.yellow else xs.cellOffGlyph,
                                                size = 21.dp,
                                            )
                                            Text(
                                                text = ModCatalogMeta.boardLabel(mod),
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.5.sp,
                                                    lineHeight = 13.sp,
                                                    fontWeight = if (enabled) FontWeight.Bold else FontWeight.Medium,
                                                ),
                                                color = if (enabled) xs.cellOnFg else xs.cellOffFg,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                cellIdx == orderedMods.size -> {
                                    // Final cell: Browse Workshop tile
                                    val tileShape = RoundedCornerShape(14.dp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(tileShape)
                                            .background(xs.bg)
                                            .border(1.5.dp, xs.outline.copy(alpha = 0.65f), tileShape)
                                            .clickable { onOpenMods("workshop") }
                                            .padding(6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            XsVectorGlyph(
                                                paths = XsGlyphs.forPage("more"),
                                                tint = xs.text2,
                                                size = 20.dp,
                                            )
                                            Text(
                                                text = "浏览工坊",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                color = xs.text2,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }

                                else -> {
                                    // Filler blank cell matching Desktop Hub `.xs-cell-blank`
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(xs.cellBlank),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Pagination + fixed caption line
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    onClick = { if (pageIndex > 0) pageIndex-- else pageIndex = pageCount - 1 },
                    shape = RoundedCornerShape(9.dp),
                    color = xs.tile,
                ) {
                    Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        XsVectorGlyph(paths = XsGlyphs.forPage("prev"), tint = xs.tileFg, size = 14.dp)
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (p in 0 until pageCount) {
                        val active = p == pageIndex
                        Box(
                            modifier = Modifier
                                .size(width = if (active) 16.dp else 7.dp, height = 7.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (active) xs.pink else xs.line)
                                .clickable { pageIndex = p },
                        )
                    }
                }

                Surface(
                    onClick = { if (pageIndex < pageCount - 1) pageIndex++ else pageIndex = 0 },
                    shape = RoundedCornerShape(9.dp),
                    color = xs.tile,
                ) {
                    Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        XsVectorGlyph(paths = XsGlyphs.forPage("next"), tint = xs.tileFg, size = 14.dp)
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = xs.line)
            Text(
                text = captionText,
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun HomeCareerCard(
    controller: AppController,
    onOpenData: () -> Unit,
) {
    val xs = XsPalette
    val bound = controller.boundSession
    val summary = controller.cloudSummary
    val career = controller.careerStats

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "我的战绩",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                ),
                color = xs.text,
            )
            Text(
                text = "数据中心 >",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = xs.pinkText,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenData)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }

        XsCard(
            onClick = {
                if (bound != null) onOpenData() else controller.openSubPage(SubPage.GameAccounts)
            },
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(16.dp),
        ) {
            if (bound != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = bound.nick.ifBlank { "UID ${bound.uid}" },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.text,
                        )
                        Text(
                            text = summary.ifBlank {
                                if (bound.platform.isNotBlank()) "已绑定 ${bound.platform} · UID ${bound.uid}"
                                else "UID ${bound.uid} · 已同步云端账号"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    XsTag(text = bound.platform.ifBlank { "已同步" }, tone = XsTagTone.Ok)
                }
                if (career.totalMatches > 0) {
                    val pct = (career.winRatio * 100f).toInt()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.text,
                        )
                        Text(
                            text = "${career.wins} 胜 / ${career.totalMatches} 场",
                            style = MaterialTheme.typography.labelMedium,
                            color = xs.text3,
                        )
                    }
                    XsWinRateCells(ratio = career.winRatio)
                } else {
                    Text(
                        text = "点此前往「数据」查看完整对战记录、回放复盘与全服排行。",
                        style = MaterialTheme.typography.labelSmall,
                        color = xs.text3,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    XsGlyphTile(paths = XsGlyphs.forPage("profile"), size = 42.dp)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "同步你的云端游戏战绩",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = xs.text,
                        )
                        Text(
                            text = "绑定游戏账号后可查看对战统计与回放，也可直接进数据页免登录查任意 UID。",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                }
            }
        }
    }
}
