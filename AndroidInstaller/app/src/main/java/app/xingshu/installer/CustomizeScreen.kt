package app.xingshu.installer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private data class CustomizeNavItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val badge: String? = null,
)

private val CUSTOMIZE_SECTIONS = listOf(
    CustomizeNavItem("lobbybg", "主页背景", Icons.Rounded.Home, "已内置"),
    CustomizeNavItem("appearance", "纸/夜外观", Icons.Rounded.ColorLens),
    CustomizeNavItem("cards", "卡牌", Icons.Rounded.Style),
    CustomizeNavItem("audio", "音效", Icons.Rounded.AudioFile),
    CustomizeNavItem("character", "角色", Icons.Rounded.Face),
    CustomizeNavItem("resource", "资源包", Icons.Rounded.Inventory2),
    CustomizeNavItem("fonts", "字体", Icons.Rounded.FontDownload, "调试"),
    CustomizeNavItem("home_debug", "主界面调试", Icons.Rounded.BugReport, "调试"),
)

@Composable
internal fun CustomizeScreen(controller: AppController) {
    val xs = XsPalette
    LaunchedEffect(
        controller.selectedPackageName,
        controller.useRoot,
        controller.rootConnected,
        controller.useShizuku,
        controller.adbConnected,
    ) {
        if (controller.isPrivilegeReady()) {
            controller.refreshCustomizeStateAsync(userInitiated = false)
        }
    }
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val filterItems = remember {
        CUSTOMIZE_SECTIONS.map { sec ->
            sec.key to (if (sec.badge != null) "${sec.label}·${sec.badge}" else sec.label)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = if (isTablet) 20.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        XsPageHeader(
            title = "自定义",
            subtitle = "管理大厅动态背景、社区素材包与「纸 / 夜」界面外观",
        )

        XsFilterStrip(
            items = filterItems,
            selectedKey = controller.customizeSection,
            onSelect = { controller.customizeSection = it },
        )

        if (controller.customizeLoading || controller.customizeBusy) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (controller.customizeProgressText.isNotBlank()) {
                    Text(
                        text = controller.customizeProgressText,
                        style = MaterialTheme.typography.labelMedium,
                        color = xs.text,
                    )
                }
                XsStepProgressBar(progress = null, onDark = false)
            }
        }

        when (controller.customizeSection) {
            "lobbybg" -> LobbyBgSection(controller)
            "cards" -> ModPackBridgeSection(
                controller = controller,
                title = "游戏自定义 · 卡牌卡面",
                subtitle = "通过工坊卡牌替换包或本地 .zip/.modimg 贴图包替换对局卡牌立绘；装入游戏 modimg/ 后随游戏自动生效。",
                workshopFilterKey = "card",
                matchKeywords = listOf("卡牌", "卡面", "card"),
            )
            "audio" -> ModPackBridgeSection(
                controller = controller,
                title = "游戏自定义 · 语音与音效",
                subtitle = "管理社区语音包与音效包，可前往工坊挑选或从手机本地导入压缩包并统一在「模组」页卸载。",
                workshopFilterKey = "audio",
                matchKeywords = listOf("音效", "语音", "音乐", "audio"),
            )
            "character" -> ModPackBridgeSection(
                controller = controller,
                title = "游戏自定义 · 角色立绘与皮肤",
                subtitle = "替换角色立绘与服装皮肤，支持 PE 手机端专用皮肤整合包一键校验装入。",
                workshopFilterKey = "character",
                matchKeywords = listOf("角色", "皮肤", "立绘", "character"),
            )
            "resource" -> ModPackBridgeSection(
                controller = controller,
                title = "游戏自定义 · 外部资源包汇总",
                subtitle = "管理已装入当前渠道 modimg/ 与 xingshu/plugins/ 的全部外部资源包，随时查看贴图数量与卸载还原。",
                workshopFilterKey = "community",
                matchKeywords = emptyList(),
            )
            "fonts" -> FontsDebugSection(controller)
            "home_debug" -> HomeUiDebugSection(controller)
            else -> AppearanceSection(controller)
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun PrivilegeRequiredBanner(controller: AppController, actionText: String) {
    if (controller.isPrivilegeReady()) return
    XsNoteBanner(
        title = "需要本地目录访问授权",
        message = "当前未连接 Root / 无线调试 / Shizuku，$actionText 需要游戏目录读写权限。",
        tone = XsNoteTone.Attention,
        actionLabel = "连接授权",
        onAction = { controller.showConnectSheet = true },
    )
}

@Composable
internal fun LobbyBgSection(controller: AppController) {
    val xs = XsPalette
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val cfg = controller.lobbyBgConfig
    val selectedName = cfg.selectedFile
    val selectedEntry = controller.lobbyBgFiles.firstOrNull { it.name == selectedName }
    val previewBmp = if (selectedName.isNotEmpty()) controller.lobbyBgPreviews[selectedName] else null

    var brightnessDraft by remember(cfg.brightness) { mutableFloatStateOf(cfg.brightness) }
    var speedDraft by remember(cfg.speed) { mutableFloatStateOf(cfg.speed) }
    var volumeDraft by remember(cfg.volume) { mutableFloatStateOf(cfg.volume) }

    PrivilegeRequiredBanner(controller, "同步与修改游戏主页背景")

    XsCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "主页背景",
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Black),
                        color = xs.text,
                    )
                    XsTag("已内置", tone = XsTagTone.Ok)
                }
                Text(
                    text = "直接读写游戏目录 lobbybg/；手机端选择 MP4/MOV/WebM 时将自动硬件转码为手机专享 .xsvid 动态背景（支持最长 5 分钟完整视频与伴音，无需 Unity VideoPlayer，进大厅流畅播放）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
            }
            IconButton(
                onClick = { controller.refreshCustomizeStateAsync(userInitiated = true) },
                enabled = !controller.customizeLoading,
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新大厅背景列表", tint = xs.text2)
            }
        }

        // 16:9 Preview Frame
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = xs.tile,
            border = BorderStroke(1.dp, xs.line),
            shadowElevation = 0.dp,
            modifier = (if (isTablet) Modifier.widthIn(max = 480.dp).fillMaxWidth() else Modifier.fillMaxWidth())
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (previewBmp != null) {
                    Image(
                        bitmap = previewBmp,
                        contentDescription = selectedName,
                        contentScale = when (cfg.fillMode) {
                            "contain" -> ContentScale.Fit
                            "stretch" -> ContentScale.FillBounds
                            else -> ContentScale.Crop
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        XsTileIcon(
                            icon = if (selectedEntry?.kind == "video" || selectedEntry?.kind == "usm") Icons.Rounded.Movie else Icons.Rounded.Home,
                            size = 44.dp,
                            active = selectedName.isNotBlank(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = when {
                                selectedName.isBlank() -> "当前使用游戏原版默认背景"
                                selectedEntry?.kind == "usm" -> "$selectedName（CRI USM 视频）"
                                else -> "$selectedName（进游戏大厅后实时播放）"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = xs.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (selectedName.isBlank()) "点击下方导入图片或视频作为大厅背景"
                            else "手机端导入新素材后将自动生成缩略图预览",
                            style = MaterialTheme.typography.labelSmall,
                            color = xs.text3,
                        )
                    }
                }

                // Squared bottom status pill inside preview
                Surface(
                    color = xs.raised.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        XsDot(
                            size = 6.dp,
                            color = if (cfg.enabled && selectedName.isNotBlank()) xs.yellow else xs.outline,
                        )
                        Text(
                            text = if (cfg.enabled && selectedName.isNotBlank()) "已启用 · $selectedName"
                            else if (selectedName.isNotBlank()) "已暂停 · $selectedName"
                            else "默认原版大厅",
                            style = MaterialTheme.typography.labelSmall,
                            color = xs.onRaised,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Import Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XsButton(
                text = "选择视频 / USM",
                onClick = { controller.requestPickLobbyBgVideo() },
                enabled = !controller.customizeBusy,
                style = XsButtonStyle.Outline,
                leadingIcon = Icons.Rounded.Movie,
                compact = true,
                modifier = Modifier.weight(1f),
            )
            XsButton(
                text = "选择图片",
                onClick = { controller.requestPickLobbyBgImage() },
                enabled = !controller.customizeBusy,
                style = XsButtonStyle.Primary,
                leadingIcon = Icons.Rounded.Image,
                compact = true,
                modifier = Modifier.weight(1f),
            )
        }

        HorizontalDivider(thickness = 1.dp, color = xs.line)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("启用自定义大厅背景", style = MaterialTheme.typography.titleSmall, color = xs.text)
                Text(
                    text = if (selectedName.isNotBlank()) "当前素材：$selectedName" else "尚未选中素材（若开启且列表非空将自动加载首个）",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            XsSwitch(
                checked = cfg.enabled,
                enabled = !controller.customizeBusy,
                onCheckedChange = { enabled ->
                    val nextSelected = if (enabled && cfg.selectedFile.isBlank() && controller.lobbyBgFiles.isNotEmpty()) {
                        controller.lobbyBgFiles.first().name
                    } else cfg.selectedFile
                    controller.saveLobbyBgConfig(
                        cfg.copy(enabled = enabled, selectedFile = nextSelected),
                        if (enabled) "已启用自定义大厅背景" else "已暂停自定义大厅背景",
                    )
                },
            )
        }

        XsButton(
            text = "恢复游戏默认大厅背景",
            onClick = { controller.resetLobbyBgToDefault() },
            enabled = !controller.customizeBusy && (cfg.enabled || cfg.selectedFile.isNotBlank()),
            style = XsButtonStyle.Quiet,
            leadingIcon = Icons.Rounded.Restore,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // Saved media library list
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(
            title = "游戏目录已有背景素材",
            rightText = "${controller.lobbyBgFiles.size} 项",
        )
        if (controller.lobbyBgFiles.isEmpty()) {
            XsCard {
                Text(
                    text = "lobbybg 目录中暂无背景图片或视频，可点击上方按钮从手机导入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
            }
        } else {
            XsCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) {
                controller.lobbyBgFiles.forEachIndexed { idx, entry ->
                    val isSelected = cfg.selectedFile == entry.name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) xs.tile else Color.Transparent)
                            .clickable(enabled = !controller.customizeBusy) {
                                controller.selectLobbyBgFile(entry.name)
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        XsTileIcon(
                            icon = if (entry.kind == "image") Icons.Rounded.Image else Icons.Rounded.Movie,
                            size = 34.dp,
                            active = isSelected,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = xs.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${entry.kind.uppercase()} · ${PayloadDownloadManager.formatBytes(entry.sizeBytes)}${if (isSelected) " · 当前选用" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = xs.text3,
                            )
                        }
                        if (isSelected) {
                            XsDot(size = 8.dp, color = xs.pink)
                        }
                        IconButton(
                            enabled = !controller.customizeBusy,
                            onClick = { controller.deleteLobbyBgFile(entry.name) },
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除素材", tint = xs.text3)
                        }
                    }
                    if (idx < controller.lobbyBgFiles.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = xs.line)
                    }
                }
            }
        }
    }

    // Playback & Layout Parameters
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "显示与播放参数")
        XsCard(contentPadding = PaddingValues(16.dp)) {
            Text("画面缩放模式", style = MaterialTheme.typography.labelLarge, color = xs.text)
            val fillModes = listOf("cover" to "等比填满", "contain" to "完整显示", "stretch" to "拉伸填充")
            val fillIdx = fillModes.indexOfFirst { it.first == cfg.fillMode }.coerceAtLeast(0)
            XsSegmentedControl(
                items = fillModes.map { it.second },
                selectedIndex = fillIdx,
                onSelect = { i -> controller.saveLobbyBgConfig(cfg.copy(fillMode = fillModes[i].first)) },
            )

            LobbySwitchRow(
                title = "同步替换二级界面背景（选角/房间/商店）",
                checked = cfg.syncSubPanels,
                enabled = !controller.customizeBusy,
                onCheckedChange = { controller.saveLobbyBgConfig(cfg.copy(syncSubPanels = it)) },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            LobbySwitchRow(
                title = "每次返回大厅随机切换",
                checked = cfg.randomOnLobby,
                enabled = !controller.customizeBusy,
                onCheckedChange = { controller.saveLobbyBgConfig(cfg.copy(randomOnLobby = it)) },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            LobbySwitchRow(
                title = "关闭原版大厅背景音乐（进对局自动恢复）",
                checked = cfg.muteVanillaBgm,
                enabled = !controller.customizeBusy,
                onCheckedChange = { controller.saveLobbyBgConfig(cfg.copy(muteVanillaBgm = it)) },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            LobbySwitchRow(
                title = "自定义视频静音（关闭静音即播放伴音）",
                checked = cfg.muted,
                enabled = !controller.customizeBusy,
                onCheckedChange = { controller.saveLobbyBgConfig(cfg.copy(muted = it)) },
            )

            HorizontalDivider(thickness = 1.dp, color = xs.line)

            SliderSettingRow(
                label = "画面亮度",
                valueText = "${(brightnessDraft * 100).roundToInt()}%",
                value = brightnessDraft,
                range = 0.30f..1.00f,
                onValueChange = { brightnessDraft = it },
                onValueChangeFinished = {
                    val v = (brightnessDraft * 100f).roundToInt() / 100f
                    controller.saveLobbyBgConfig(cfg.copy(brightness = v))
                },
            )
            SliderSettingRow(
                label = "视频播放倍速",
                valueText = String.format("%.2fx", speedDraft),
                value = speedDraft,
                range = 0.50f..2.00f,
                onValueChange = { speedDraft = it },
                onValueChangeFinished = {
                    val v = (speedDraft * 20f).roundToInt() / 20f
                    controller.saveLobbyBgConfig(cfg.copy(speed = v))
                },
            )
            SliderSettingRow(
                label = "自定义视频音量",
                valueText = "${(volumeDraft * 100).roundToInt()}%",
                value = volumeDraft,
                range = 0.00f..1.00f,
                onValueChange = { volumeDraft = it },
                onValueChangeFinished = {
                    val v = (volumeDraft * 100f).roundToInt() / 100f
                    controller.saveLobbyBgConfig(cfg.copy(volume = v))
                },
            )
        }
    }
}

@Composable
private fun LobbySwitchRow(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val xs = XsPalette
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = xs.text,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        )
        XsSwitch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val xs = XsPalette
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = xs.text)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = xs.pinkText,
            )
        }
        XsSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = range,
        )
    }
}

@Composable
private fun ModPackBridgeSection(
    controller: AppController,
    title: String,
    subtitle: String,
    workshopFilterKey: String,
    matchKeywords: List<String>,
) {
    val xs = XsPalette
    val externalMods = controller.installedMods.filter { !it.isXspkgModule() }
    val matchedMods = if (matchKeywords.isEmpty()) {
        externalMods
    } else {
        externalMods.filter { m ->
            val lower = m.name.lowercase()
            matchKeywords.any { kw -> lower.contains(kw.lowercase()) }
        }
    }

    XsCard(contentPadding = PaddingValues(16.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Black),
            color = xs.text,
        )
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = xs.text3)

        Surface(
            color = xs.tile,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = buildString {
                        append("当前渠道外部包：${externalMods.size} 项（贴图 ${controller.totalModPngCount} 张")
                        if (controller.totalModBundleCount > 0) {
                            append(" · 资源包 ${controller.totalModBundleCount} 个")
                        }
                        append("）")
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = xs.text,
                )
                Text(
                    text = if (matchedMods.isNotEmpty()) {
                        "命中分类包：${matchedMods.joinToString("、") { it.name }}"
                    } else {
                        "尚未识别到对应分类资源包，可前往实时工坊下载或从手机本地导入。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (matchedMods.isNotEmpty()) xs.pinkText else xs.text3,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XsButton(
                text = "工坊挑包",
                onClick = { controller.openWorkshopCategory(workshopFilterKey) },
                style = XsButtonStyle.Primary,
                leadingIcon = Icons.Rounded.Storefront,
                compact = true,
                modifier = Modifier.weight(1f),
            )
            XsButton(
                text = "本地导入",
                onClick = { controller.onPickLocalArchiveRequest?.invoke() },
                style = XsButtonStyle.Outline,
                leadingIcon = Icons.Rounded.UploadFile,
                compact = true,
                modifier = Modifier.weight(1f),
            )
        }
        XsButton(
            text = "前往「模组」管理与卸载",
            onClick = {
                controller.clearSubPages()
                controller.modsSubTab = "official"
                controller.activeTab = NavTab.MODS
            },
            style = XsButtonStyle.Quiet,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun FontsDebugSection(controller: AppController) {
    val xs = XsPalette
    val tuning = controller.customizeTuning
    var fontFamilyInput by remember(tuning.selectedFontFamily) { mutableStateOf(tuning.selectedFontFamily.orEmpty()) }
    var fontCjkOnly by remember(tuning.fontCjkOnly) { mutableStateOf(tuning.fontCjkOnly) }
    var fontReplaceHeadings by remember(tuning.fontReplaceHeadings) { mutableStateOf(tuning.fontReplaceHeadings) }
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = xs.outlineStrong,
        unfocusedBorderColor = xs.outline,
        focusedTextColor = xs.text,
        unfocusedTextColor = xs.text,
        focusedLabelColor = xs.text2,
        unfocusedLabelColor = xs.text3,
        cursorColor = xs.pink,
    )

    PrivilegeRequiredBanner(controller, "导入自定义字体与保存字体配置")

    XsCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "游戏字体",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Black),
                color = xs.text,
            )
            XsTag("调试", tone = XsTagTone.Attention)
        }
        Text(
            text = "支持导入 .ttf / .otf / .ttc 字体文件至游戏 xingshu/fonts/ 目录，并持久化到 xingshu_customize_debug.json。",
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
        )

        XsButton(
            text = "导入自定义字体 (.ttf / .otf / .ttc)",
            onClick = { controller.requestPickCustomFont() },
            enabled = !controller.customizeBusy,
            style = XsButtonStyle.Outline,
            leadingIcon = Icons.Rounded.UploadFile,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (controller.customFontFiles.isNotEmpty()) {
            Text("已导入字体文件 (${controller.customFontFiles.size})", style = MaterialTheme.typography.labelLarge, color = xs.text)
            controller.customFontFiles.forEach { f ->
                val selected = tuning.selectedFontFile == f.name
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) xs.tile else xs.bg,
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) xs.pinkText else xs.line,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !controller.customizeBusy) {
                            controller.saveCustomizeTuning(
                                tuning.copy(selectedFontFile = f.name),
                                "已选用字体文件：${f.name}",
                            )
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (selected) XsDot(size = 7.dp, color = xs.pink)
                        Text(
                            text = "${f.name} (${PayloadDownloadManager.formatBytes(f.sizeBytes)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = fontFamilyInput,
            onValueChange = { fontFamilyInput = it },
            label = { Text("自定义字体族名称（选填）") },
            placeholder = { Text("例如 Noto Sans SC / Microsoft YaHei") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = tfColors,
            modifier = Modifier.fillMaxWidth(),
        )

        LobbySwitchRow(
            title = "仅替换中文/CJK 字符",
            checked = fontCjkOnly,
            enabled = !controller.customizeBusy,
            onCheckedChange = { fontCjkOnly = it },
        )
        HorizontalDivider(thickness = 1.dp, color = xs.line)
        LobbySwitchRow(
            title = "同时替换界面标题文字",
            checked = fontReplaceHeadings,
            enabled = !controller.customizeBusy,
            onCheckedChange = { fontReplaceHeadings = it },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XsButton(
                text = "恢复默认",
                enabled = !controller.customizeBusy,
                style = XsButtonStyle.Outline,
                compact = true,
                onClick = {
                    fontFamilyInput = ""
                    fontCjkOnly = false
                    fontReplaceHeadings = true
                    controller.saveCustomizeTuning(
                        tuning.copy(selectedFontFamily = null, selectedFontFile = null, fontCjkOnly = false, fontReplaceHeadings = true),
                        "已恢复默认游戏字体。",
                    )
                },
            )
            XsButton(
                text = "保存字体配置",
                enabled = !controller.customizeBusy,
                style = XsButtonStyle.Primary,
                compact = true,
                modifier = Modifier.weight(1f),
                onClick = {
                    controller.saveCustomizeTuning(
                        tuning.copy(
                            selectedFontFamily = fontFamilyInput.trim().ifEmpty { null },
                            fontCjkOnly = fontCjkOnly,
                            fontReplaceHeadings = fontReplaceHeadings,
                        ),
                        "已保存字体调试配置。",
                    )
                },
            )
        }
    }
}

@Composable
internal fun HomeUiDebugSection(controller: AppController) {
    val xs = XsPalette
    val tuning = controller.customizeTuning
    val hd = tuning.homeUiDebug
    var hideVanillaBgAnim by remember(hd.hideVanillaBgAnim) { mutableStateOf(hd.hideVanillaBgAnim) }
    var compactLobbyBadges by remember(hd.compactLobbyBadges) { mutableStateOf(hd.compactLobbyBadges) }
    var showDebugOutline by remember(hd.showDebugOutline) { mutableStateOf(hd.showDebugOutline) }
    var hideLobbyAds by remember(hd.hideLobbyAds) { mutableStateOf(hd.hideLobbyAds) }
    var customHudOpacity by remember(hd.customHudOpacity) { mutableIntStateOf(hd.customHudOpacity) }

    PrivilegeRequiredBanner(controller, "读写主界面调试配置")

    XsCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "主界面调试",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.Black),
                color = xs.text,
            )
            XsTag("调试", tone = XsTagTone.Attention)
        }
        Text(
            text = "与桌面端共用 xingshu_customize_debug.json 结构，可精简大厅视觉元素或调节 HUD 透明度。",
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
        )

        LobbySwitchRow(
            title = "隐藏原版大厅背景动画",
            checked = hideVanillaBgAnim,
            enabled = !controller.customizeBusy,
            onCheckedChange = { hideVanillaBgAnim = it },
        )
        HorizontalDivider(thickness = 1.dp, color = xs.line)
        LobbySwitchRow(
            title = "精简大厅角标与徽章",
            checked = compactLobbyBadges,
            enabled = !controller.customizeBusy,
            onCheckedChange = { compactLobbyBadges = it },
        )
        HorizontalDivider(thickness = 1.dp, color = xs.line)
        LobbySwitchRow(
            title = "显示界面调试线框",
            checked = showDebugOutline,
            enabled = !controller.customizeBusy,
            onCheckedChange = { showDebugOutline = it },
        )
        HorizontalDivider(thickness = 1.dp, color = xs.line)
        LobbySwitchRow(
            title = "隐藏大厅活动推广横幅",
            checked = hideLobbyAds,
            enabled = !controller.customizeBusy,
            onCheckedChange = { hideLobbyAds = it },
        )

        HorizontalDivider(thickness = 1.dp, color = xs.line)

        SliderSettingRow(
            label = "自定义 HUD 不透明度",
            valueText = "${customHudOpacity}%",
            value = customHudOpacity.toFloat(),
            range = 40f..100f,
            onValueChange = { customHudOpacity = it.roundToInt().coerceIn(40, 100) },
            onValueChangeFinished = { },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XsButton(
                text = "恢复默认",
                enabled = !controller.customizeBusy,
                style = XsButtonStyle.Outline,
                compact = true,
                onClick = { controller.resetHomeUiDebug() },
            )
            XsButton(
                text = "保存主界面配置",
                enabled = !controller.customizeBusy,
                style = XsButtonStyle.Primary,
                compact = true,
                modifier = Modifier.weight(1f),
                onClick = {
                    controller.saveCustomizeTuning(
                        tuning.copy(
                            homeUiDebug = HomeUiDebugState(
                                hideVanillaBgAnim = hideVanillaBgAnim,
                                compactLobbyBadges = compactLobbyBadges,
                                showDebugOutline = showDebugOutline,
                                customHudOpacity = customHudOpacity,
                                hideLobbyAds = hideLobbyAds,
                            )
                        ),
                        "已保存主界面调试配置。",
                    )
                },
            )
        }
    }
}

@Composable
internal fun AppearanceSection(controller: AppController) {
    val xs = XsPalette
    var hexInput by remember(controller.customThemeHex) { mutableStateOf(controller.customThemeHex) }
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = xs.outlineStrong,
        unfocusedBorderColor = xs.outline,
        focusedTextColor = xs.text,
        unfocusedTextColor = xs.text,
        focusedLabelColor = xs.text2,
        unfocusedLabelColor = xs.text3,
        cursorColor = xs.pink,
    )

    // Live Desktop-Synced "纸 / 夜" Mini Preview Card
    Surface(
        color = xs.dock,
        contentColor = xs.onRaised,
        shape = RoundedCornerShape(22.dp),
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                XsBrandMark(size = 36.dp, tint = xs.onRaised, cutoutBg = xs.dock)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "星枢 UI v2 · 纸 / 夜",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Black,
                        ),
                        color = xs.onRaised,
                    )
                    Text(
                        text = "当前：${if (xs.isDark) "夜（深色）" else "纸（浅色）"} · 与电脑版星枢 Hub 同步",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.onRaised2,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = xs.yellow,
                ) {
                    Text(
                        text = "启动",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = xs.onYellow,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                XsDot(size = 8.dp, color = xs.pink)
                Text(
                    text = "选中指示标",
                    style = MaterialTheme.typography.labelSmall,
                    color = xs.onRaised2,
                )
                Spacer(modifier = Modifier.width(8.dp))
                XsDot(size = 8.dp, color = xs.yellow)
                Text(
                    text = "主启动 / 更新提醒",
                    style = MaterialTheme.typography.labelSmall,
                    color = xs.onRaised2,
                )
            }
        }
    }

    // Scheme Selector: System / Paper (Light) / Night (Dark)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "配色方案（纸 / 夜）")
        val modes = ThemeBrightnessMode.entries
        val curIdx = modes.indexOf(controller.brightnessMode).coerceAtLeast(0)
        XsSegmentedControl(
            items = modes.map { it.labelZh },
            selectedIndex = curIdx,
            onSelect = { idx -> controller.selectBrightnessMode(modes[idx]) },
        )
    }

    // Accent Marker Tint (Desktop Default Pink + Optional Legacy/Custom Accents)
    val swatchCols = if (LocalConfiguration.current.screenWidthDp >= 600) 6 else 3
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "指示标点缀色")
        XsCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = "默认使用电脑版同款「洋红 + 奶油黄」纸/夜配色；如需自定义选中点缀色，可在下方切换或填入 Hex。",
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePalette.PRESETS.toList().chunked(swatchCols).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowPresets.forEach { preset ->
                            val selected = controller.themeId == preset.id
                            val swatchColor = if (preset.id == "azure") Color(0xFFD81F68) else Color(preset.primary)
                            val labelText = if (preset.id == "azure") "桌面原版" else preset.nameZh
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) xs.tile else Color.Transparent)
                                    .clickable { controller.selectThemePreset(preset.id) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(swatchColor)
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) xs.text else xs.line,
                                            shape = RoundedCornerShape(10.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = labelText,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) xs.text else xs.text3,
                                    maxLines = 1,
                                )
                            }
                        }
                        repeat(swatchCols - rowPresets.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { hexInput = it.take(7) },
                    label = { Text("自定义点缀 Hex") },
                    placeholder = { Text("#D81F68") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = tfColors,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "应用",
                    onClick = { controller.applyCustomHexColor(hexInput) },
                    style = XsButtonStyle.Primary,
                )
            }
        }
    }

    // Custom Background Wallpaper with Desktop Hub Paper/Night Veil
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "背景图与纸面蒙版")
        XsCard(contentPadding = PaddingValues(16.dp)) {
            Text(
                text = if (controller.wallpaperBitmap != null) {
                    "已启用相册自定义背景；默认叠加纸/夜色面纱保证文字可读性，下方滑块可调节透出强度。"
                } else {
                    "支持从手机相册选择任意图片作为底图，自动叠加电脑版同款纸/夜色蒙版。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
            )

            if (controller.wallpaperBitmap != null) {
                SliderSettingRow(
                    label = "背景图模糊程度",
                    valueText = "${controller.wallpaperBlur.roundToInt()}%",
                    value = controller.wallpaperBlur,
                    range = 0f..100f,
                    onValueChange = { controller.updateWallpaperBlur(it) },
                    onValueChangeFinished = { },
                )
                SliderSettingRow(
                    label = "背景图透出强度",
                    valueText = "${(controller.wallpaperAlpha * 100).roundToInt()}%",
                    value = controller.wallpaperAlpha,
                    range = 0.08f..0.72f,
                    onValueChange = { controller.updateWallpaperAlpha(it) },
                    onValueChangeFinished = { },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = "选择相册图片",
                    onClick = { controller.requestPickWallpaper() },
                    style = XsButtonStyle.Primary,
                    leadingIcon = Icons.Rounded.Image,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "恢复默认",
                    onClick = { controller.clearWallpaper() },
                    enabled = controller.wallpaperBitmap != null,
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.Restore,
                    compact = true,
                )
            }
        }
    }
}
