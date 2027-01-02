package app.xingshu.installer

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 1:1 mobile & tablet port of Desktop XingShu Hub `ModsPage.tsx` + `ModPresets.tsx` + unified Workshop.
 * Top segmented switcher: 我的模组 | 模组方案 | 模组工坊
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModsHubScreen(controller: AppController) {
    val xs = XsPalette
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val subTabs = listOf("official" to "我的模组", "presets" to "模组方案", "workshop" to "模组工坊")
    val activeIdx = subTabs.indexOfFirst { it.first == controller.modsSubTab }.let { if (it >= 0) it else 0 }

    var detailModule by remember { mutableStateOf<OfficialModulesCatalog.OfficialModule?>(null) }
    var detailOrder by remember { mutableStateOf<List<OfficialModulesCatalog.OfficialModule>>(emptyList()) }
    var showCreatePresetDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Unified Desktop Hub 3-mode switcher
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 10.dp),
        ) {
            XsSegmentedControl(
                items = subTabs.map { it.second },
                selectedIndex = activeIdx,
                onSelect = { idx ->
                    val next = subTabs[idx].first
                    controller.modsSubTab = next
                    if (next == "workshop") {
                        controller.refreshWorkshopIfStale(5_000L)
                    }
                },
            )
        }

        when (subTabs[activeIdx].first) {
            "official" -> MyModsListPane(
                controller = controller,
                isTablet = isTablet,
                onOpenDetail = { mod, listOrder ->
                    detailModule = mod
                    detailOrder = listOrder
                },
                onOpenCreatePreset = { showCreatePresetDialog = true },
            )
            "presets" -> ModPresetsPane(
                controller = controller,
                isTablet = isTablet,
                onOpenCreatePreset = { showCreatePresetDialog = true },
            )
            else -> WorkshopScreen(controller = controller, embedded = true)
        }
    }

    // Desktop Hub-aligned Module Detail BottomSheet (dark raised header + full description + quick deep links)
    val sheetMod = detailModule
    if (sheetMod != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isAntiCensor = sheetMod.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID
        val enabled = if (isAntiCensor) {
            controller.nativeAntiCensorEnabled
        } else {
            controller.officialModuleStates[sheetMod.id] == "enabled"
        }
        val group = ModCatalogMeta.groupOf(sheetMod)
        val slug = ModCatalogMeta.slug(sheetMod.id)
        val detailText = remember(sheetMod.id, sheetMod.description) { ModuleReading.detailOf(sheetMod) }
        val hasNewerOriginal = remember(sheetMod.id, sheetMod.description) { ModuleReading.hasNewerDescription(sheetMod) }
        var showOriginalDesc by remember(sheetMod.id) { mutableStateOf(false) }
        val orderIds = remember(detailOrder) { detailOrder.map { it.id } }
        val prevId = remember(orderIds, sheetMod.id) { ModuleReading.neighbour(orderIds, sheetMod.id, -1) }
        val nextId = remember(orderIds, sheetMod.id) { ModuleReading.neighbour(orderIds, sheetMod.id, +1) }

        ModalBottomSheet(
            onDismissRequest = { detailModule = null },
            sheetState = sheetState,
            modifier = Modifier.statusBarsPadding(),
            containerColor = xs.surface,
            contentColor = xs.text,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Dark raised header matching Desktop ModCard + prev/next quick stepper
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = xs.raised,
                    contentColor = xs.onRaised,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(xs.dock),
                            contentAlignment = Alignment.Center,
                        ) {
                            XsModGlyph(
                                moduleId = sheetMod.id,
                                fallbackTitle = sheetMod.name,
                                tint = xs.yellow,
                                size = 26.dp,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = sheetMod.name,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Black,
                                ),
                                color = xs.onRaised,
                            )
                            Text(
                                text = "官方模组 · ${group.label}" + if (isAntiCensor) " · 免核心框架" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = xs.onRaised2,
                            )
                        }
                        if (prevId != null || nextId != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    onClick = {
                                        prevId?.let { id -> detailOrder.firstOrNull { it.id == id }?.let { detailModule = it } }
                                    },
                                    enabled = prevId != null,
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (prevId != null) xs.dock else xs.dock.copy(alpha = 0.45f),
                                ) {
                                    Box(modifier = Modifier.padding(8.dp)) {
                                        XsVectorGlyph(
                                            paths = XsGlyphs.forPage("prev"),
                                            tint = if (prevId != null) xs.onRaised else xs.onRaised2.copy(alpha = 0.4f),
                                            size = 14.dp,
                                        )
                                    }
                                }
                                Surface(
                                    onClick = {
                                        nextId?.let { id -> detailOrder.firstOrNull { it.id == id }?.let { detailModule = it } }
                                    },
                                    enabled = nextId != null,
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (nextId != null) xs.dock else xs.dock.copy(alpha = 0.45f),
                                ) {
                                    Box(modifier = Modifier.padding(8.dp)) {
                                        XsVectorGlyph(
                                            paths = XsGlyphs.forPage("next"),
                                            tint = if (nextId != null) xs.onRaised else xs.onRaised2.copy(alpha = 0.4f),
                                            size = 14.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Enable switch row
                XsCard(
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (enabled) "已启用" else "未启用",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = xs.text,
                            )
                            Text(
                                text = if (isAntiCensor) "开启后纯净启动游戏即自动生效" else "下次启动游戏时生效",
                                style = MaterialTheme.typography.labelSmall,
                                color = xs.text3,
                            )
                        }
                        XsSwitch(
                            checked = enabled,
                            enabled = !controller.modTaskBusy && !controller.batchModsBusy && !controller.nativeAntiCensorBusy,
                            onCheckedChange = { next ->
                                if (isAntiCensor) controller.toggleNativeAntiCensor(next)
                                else controller.toggleOfficialModule(sheetMod.id, next)
                            },
                        )
                    }
                }

                // Readable mobile bullet-point description (from PR #1 ModuleTexts / ModuleReading)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = ModuleReading.summaryOf(sheetMod).ifBlank { ModCatalogMeta.shortBrief(sheetMod) },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        detailText.points.forEach { point ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 7.dp)
                                        .size(5.dp)
                                        .clip(RoundedCornerShape(1.5.dp))
                                        .background(xs.pink),
                                )
                                Text(
                                    text = point,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                    color = xs.text2,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    if (detailText.credits.isNotEmpty()) {
                        Text(
                            text = detailText.credits.joinToString("\n"),
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 17.sp),
                            color = xs.text3,
                        )
                    }
                    if (hasNewerOriginal) {
                        Text(
                            text = if (showOriginalDesc) "收起远端最新说明 ▲" else "查看远端更新原文 ▼",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = xs.pinkText,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showOriginalDesc = !showOriginalDesc }
                                .padding(vertical = 4.dp),
                        )
                        if (showOriginalDesc) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = xs.tile.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = sheetMod.description,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                    color = xs.text2,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }
                }

                // In-game hint
                ModCatalogMeta.inGameHint(sheetMod.id)?.let { hint ->
                    XsNoteBanner(message = hint, tone = XsNoteTone.Neutral)
                }

                // Deep links matching Desktop Hub ModDetail.tsx
                if (slug == "lobby-background") {
                    XsButton(
                        text = "前往「游戏外观 → 大厅背景」",
                        onClick = {
                            detailModule = null
                            controller.openSubPage(SubPage.GameLook("lobbybg"))
                        },
                        style = XsButtonStyle.Primary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (slug == "card-art-choice") {
                    XsButton(
                        text = "前往「游戏外观 → 自定义手牌」",
                        onClick = {
                            detailModule = null
                            controller.openSubPage(SubPage.GameLook("cards"))
                        },
                        style = XsButtonStyle.Primary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    // Create new preset dialog
    if (showCreatePresetDialog) {
        var presetName by remember { mutableStateOf("") }
        val tfColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = xs.outlineStrong,
            unfocusedBorderColor = xs.outline,
            focusedTextColor = xs.text,
            unfocusedTextColor = xs.text,
            cursorColor = xs.pink,
        )
        XsDialog(
            title = "保存当前为新方案",
            onDismissRequest = { showCreatePresetDialog = false },
            footer = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    XsButton(
                        text = "取消",
                        onClick = { showCreatePresetDialog = false },
                        style = XsButtonStyle.Quiet,
                        compact = true,
                    )
                    XsButton(
                        text = "保存方案",
                        onClick = {
                            controller.saveNewModPreset(presetName.ifBlank { "方案 ${controller.modPresets.size + 1}" })
                            showCreatePresetDialog = false
                        },
                        style = XsButtonStyle.Primary,
                        compact = true,
                    )
                }
            },
        ) {
            Text(
                text = "将当前已启用的 ${controller.currentEnabledOfficialIds().size} 项官方模组开关保存为一个可随时切换的方案。",
                style = MaterialTheme.typography.bodySmall,
                color = xs.text2,
            )
            OutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it.take(24) },
                label = { Text("方案名称") },
                placeholder = { Text("例如：日常合作 / 极简纯净") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = tfColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun MyModsListPane(
    controller: AppController,
    isTablet: Boolean,
    onOpenDetail: (OfficialModulesCatalog.OfficialModule, List<OfficialModulesCatalog.OfficialModule>) -> Unit,
    onOpenCreatePreset: () -> Unit,
) {
    val xs = XsPalette
    var selectedGroup by remember { mutableStateOf("all") }
    var statusFilter by remember { mutableStateOf(ModuleStatusFilter.ALL) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var confirmRemoveMod by remember { mutableStateOf<ManagedExternalMod?>(null) }

    val orderedMods = remember(controller.officialModules) {
        ModCatalogMeta.sortedStable(controller.officialModules)
    }
    val enabledSet = controller.currentEnabledOfficialIds()
    val filteredMods = remember(orderedMods, selectedGroup, statusFilter, controller.modSearchQuery, enabledSet) {
        val byStatusAndQuery = ModuleReading.visibleModules(
            modules = orderedMods,
            enabledIds = enabledSet,
            status = statusFilter,
            query = controller.modSearchQuery,
        )
        if (selectedGroup == "all") byStatusAndQuery
        else byStatusAndQuery.filter { ModCatalogMeta.groupOf(it).id == selectedGroup }
    }
    val managedExternal = controller.managedExternalMods()
    val enabledExternalCount = managedExternal.count { it.enabledInCurrentChannel }
    val groupFilters = remember(orderedMods) {
        buildList {
            add("all" to "全部 (${orderedMods.size})")
            ModCatalogMeta.Group.entries.forEach { g ->
                val count = orderedMods.count { ModCatalogMeta.groupOf(it) == g }
                add(g.id to "${g.label} ($count)")
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Compact Core Framework Status Strip + More Actions Menu
        item {
            CompactCoreFrameworkStrip(
                controller = controller,
                showMoreMenu = showMoreMenu,
                onToggleMoreMenu = { showMoreMenu = it },
                onOpenCreatePreset = onOpenCreatePreset,
            )
        }

        // 1b. Dedicated HarmonyOS quick banner when Huawei/HarmonyOS device is detected and privilege isn't connected
        if ((controller.harmonyDeviceInfo.isHarmonyOrHuawei || controller.selectedPackageName.contains("huawei", ignoreCase = true)) && !controller.isPrivilegeReady()) {
            item {
                XsNoteBanner(
                    title = if (controller.harmonyDeviceInfo.isHarmonyNextContainer) {
                        "纯血鸿蒙 5 / NEXT（卓易通）专属安装"
                    } else {
                        "检测到华为 / 鸿蒙环境"
                    },
                    message = if (controller.harmonyDeviceInfo.isHarmonyNextContainer) {
                        "卓易通无需无线调试或 Root：点击右侧打开鸿蒙引导，一键导出手动包并通过系统「文件管理」替换。"
                    } else {
                        "点击右侧查看华为 / 鸿蒙纯净模式放行、HarmonyOS 版本开启开发者选项及卓易通手动安装包引导。"
                    },
                    tone = XsNoteTone.Attention,
                    actionLabel = "鸿蒙引导",
                    onAction = { controller.openHarmonyGuide() },
                )
            }
        }

        // 2. Legacy retired modules cleanup banner if present
        if (controller.legacyModuleIds.isNotEmpty()) {
            item {
                XsNoteBanner(
                    title = "发现 ${controller.legacyModuleIds.size} 项旧版残留模块开关",
                    message = "属于历史版本已合并/重命名的开关文件，可一键清理。",
                    tone = XsNoteTone.Attention,
                    actionLabel = "一键清理",
                    onAction = { controller.cleanLegacyOfficialModules() },
                )
            }
        }

        // 3. Quick Preset Strip (when presets exist)
        if (controller.modPresets.isNotEmpty()) {
            item {
                val active = controller.activeModPreset()
                val drift = controller.activePresetDriftCount()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    controller.modPresets.forEach { preset ->
                        val selected = active?.id == preset.id
                        Surface(
                            onClick = { controller.applyModPreset(preset) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) xs.raised else xs.surface,
                            border = BorderStroke(1.dp, if (selected) xs.raised else xs.line),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (selected) XsDot(size = 6.dp, color = xs.yellow)
                                Text(
                                    text = preset.name + if (selected && drift > 0) " *" else "",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) xs.onRaised else xs.text2,
                                )
                            }
                        }
                    }
                    Surface(
                        onClick = onOpenCreatePreset,
                        shape = RoundedCornerShape(10.dp),
                        color = xs.tile,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = xs.tileFg, modifier = Modifier.size(14.dp))
                            Text("新方案", style = MaterialTheme.typography.labelMedium, color = xs.tileFg)
                        }
                    }
                }
            }
        }

        // 4. Search Box + Status Filter (All / Enabled / Disabled) + 4 Desktop Groups Filter
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                XsSearchField(
                    value = controller.modSearchQuery,
                    onValueChange = { controller.modSearchQuery = it },
                    placeholder = "搜索官方模组名称、说明或功能…",
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val enabledCount = enabledSet.size
                    val disabledCount = (orderedMods.size - enabledCount).coerceAtLeast(0)
                    listOf(
                        Triple(ModuleStatusFilter.ALL, "全部", orderedMods.size),
                        Triple(ModuleStatusFilter.ENABLED, "已启", enabledCount),
                        Triple(ModuleStatusFilter.DISABLED, "未启", disabledCount),
                    ).forEach { (st, lbl, cnt) ->
                        val active = statusFilter == st
                        Surface(
                            onClick = { statusFilter = st },
                            shape = RoundedCornerShape(9.dp),
                            color = if (active) xs.raised else xs.surface,
                            border = BorderStroke(1.dp, if (active) xs.raised else xs.line),
                        ) {
                            Text(
                                text = "$lbl $cnt",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (active) xs.onRaised else xs.text2,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
                XsFilterStrip(
                    items = groupFilters,
                    selectedKey = selectedGroup,
                    onSelect = { selectedGroup = it },
                )
            }
        }

        // 5. Official Modules Section
        item {
            val enabledCnt = controller.currentEnabledOfficialIds().size
            XsSectionHeader(
                title = if (selectedGroup == "all") "官方独立模组" else ModCatalogMeta.Group.entries.first { it.id == selectedGroup }.label,
                rightText = "已启 $enabledCnt / ${orderedMods.size}",
            )
        }

        if (filteredMods.isEmpty()) {
            item {
                XsCard {
                    Text(
                        text = "没有匹配的官方模组。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = xs.text3,
                    )
                }
            }
        } else if (isTablet) {
            val pairs = filteredMods.chunked(2)
            items(pairs, key = { it.joinToString("_") { m -> m.id } }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    pair.forEach { mod ->
                        OfficialModDesktopRow(
                            mod = mod,
                            controller = controller,
                            onClickDetail = { onOpenDetail(mod, filteredMods) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size < 2) Spacer(modifier = Modifier.weight(1f))
                }
            }
        } else {
            items(filteredMods, key = { it.id }) { mod ->
                OfficialModDesktopRow(
                    mod = mod,
                    controller = controller,
                    onClickDetail = { onOpenDetail(mod, filteredMods) },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
            }
        }

        // 6. Installed & Cached Community / Local Mods (with ON/OFF Switch + Live Progress + Cross-Channel Reuse)
        item {
            Spacer(modifier = Modifier.height(6.dp))
            XsSectionHeader(
                title = "社区与本地导入模组",
                rightText = if (managedExternal.isEmpty()) "0 项" else "已启 $enabledExternalCount / 共 ${managedExternal.size} 项",
            )
        }

        val staticPortraitDeps = controller.activeStaticPortraitDependentMods()
        if (controller.isPrivilegeReady() &&
            staticPortraitDeps.isNotEmpty() &&
            controller.officialModuleStates["static-portraits"] != "enabled"
        ) {
            item {
                val sampleName = staticPortraitDeps.first().name.ifBlank { staticPortraitDeps.first().id }
                XsNoteBanner(
                    title = "「立绘替换」未开启，卡面/皮肤模组不会生效",
                    message = "当前有 ${staticPortraitDeps.size} 个已装卡面/皮肤模组（如「$sampleName」）依赖官方模块「立绘替换」加载贴图。",
                    tone = XsNoteTone.Attention,
                    actionLabel = "立即开启",
                    onAction = { controller.toggleOfficialModule("static-portraits", true) },
                )
            }
        }

        val cachedOffCount = managedExternal.count { !it.enabledInCurrentChannel && it.hasLocalCache }
        if (cachedOffCount > 0) {
            item {
                val privReady = controller.isPrivilegeReady()
                XsNoteBanner(
                    title = "有 $cachedOffCount 个已下载模组尚未装入当前渠道",
                    message = if (privReady) {
                        "这些模组仅保存在本地缓存，尚未写入游戏目录；打开下方对应开关即可免下载秒装。"
                    } else {
                        "这些模组仅保存在本地缓存，尚未写入游戏目录；请先连接授权，再打开下方开关秒装。"
                    },
                    tone = XsNoteTone.Attention,
                    actionLabel = if (!privReady) "去授权" else null,
                    onAction = if (!privReady) { { controller.showConnectSheet = true } } else null,
                )
            }
        }

        if (managedExternal.isEmpty()) {
            item {
                XsCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "尚未下载外部模组包",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = xs.text,
                            )
                            Text(
                                text = "在「模组工坊」下载或本地导入后，会自动保存在本地库中，支持开关启停且切换官服渠道无需重新下载。",
                                style = MaterialTheme.typography.bodySmall,
                                color = xs.text3,
                            )
                        }
                        XsButton(
                            text = "导入",
                            onClick = { controller.requestImportLocalArchive() },
                            style = XsButtonStyle.Outline,
                            compact = true,
                        )
                    }
                }
            }
        } else {
            items(managedExternal, key = { "ext_${it.id}_${it.sha256}" }) { entry ->
                val matchedWs = controller.workshopMods.firstOrNull {
                    it.id.equals(entry.id, ignoreCase = true) ||
                        (entry.name.isNotBlank() && it.name.equals(entry.name, ignoreCase = true))
                }
                val hasUpdate = matchedWs != null && controller.hasWorkshopModUpdate(matchedWs)
                val progress = controller.modProgress
                val isBusyThis = controller.modTaskBusy && progress.modId.equals(entry.id, ignoreCase = true)
                val anyBusy = controller.modTaskBusy || controller.busy

                XsCard(
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = entry.name.ifBlank { entry.id },
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (entry.enabledInCurrentChannel) xs.text else xs.text2,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (hasUpdate) {
                                        XsTag("有更新", tone = XsTagTone.Attention)
                                    } else if (!entry.enabledInCurrentChannel && entry.hasLocalCache) {
                                        XsTag("已缓存", tone = XsTagTone.Plain)
                                    }
                                }
                                Text(
                                    text = buildString {
                                        if (entry.version.isNotBlank()) append("v${entry.version} · ")
                                        append(entry.typeSummary())
                                        if (entry.sizeBytes > 0L) {
                                            append(" · ${PayloadDownloadManager.formatBytes(entry.sizeBytes)}")
                                        }
                                        if (!entry.enabledInCurrentChannel) {
                                            append(
                                                if (entry.hasLocalCache) " · 当前渠道未启用（开启即秒装）"
                                                else " · 缓存已清理"
                                            )
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = xs.text3,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (hasUpdate && matchedWs != null) {
                                XsButton(
                                    text = if (isBusyThis) "更新中" else "更新",
                                    onClick = { controller.pendingWorkshopPromptMod = matchedWs },
                                    enabled = !anyBusy,
                                    loading = isBusyThis,
                                    style = XsButtonStyle.Primary,
                                    compact = true,
                                )
                            }
                            XsSwitch(
                                checked = entry.enabledInCurrentChannel,
                                enabled = !anyBusy && (entry.enabledInCurrentChannel || entry.hasLocalCache || (matchedWs != null && matchedWs.androidInstallable)),
                                onCheckedChange = { next ->
                                    controller.toggleExternalMod(entry, next)
                                },
                            )
                            IconButton(
                                onClick = { confirmRemoveMod = entry },
                                enabled = !anyBusy,
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "彻底删除",
                                    tint = if (anyBusy) xs.text3.copy(alpha = 0.4f) else xs.text3,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        if (isBusyThis) {
                            val frac = if (progress.total > 0L) {
                                (progress.received.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                            } else null
                            val pctText = frac?.let { "${(it * 100f).toInt()}%" } ?: ""
                            val detailText = buildString {
                                append(progress.stage.ifBlank { "正在处理模组…" })
                                if (progress.total > 0L) {
                                    append(" · ${PayloadDownloadManager.formatBytes(progress.received)} / ${PayloadDownloadManager.formatBytes(progress.total)}")
                                    if (pctText.isNotEmpty()) append(" ($pctText)")
                                }
                                if (progress.speed > 0L) {
                                    append(" · ${PayloadDownloadManager.formatBytes(progress.speed)}/s")
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = xs.text2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                XsStepProgressBar(progress = frac, onDark = false)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(22.dp)) }
    }

    val toRemove = confirmRemoveMod
    if (toRemove != null) {
        XsDialog(
            title = "彻底删除「${toRemove.name.ifBlank { toRemove.id }}」",
            onDismissRequest = { confirmRemoveMod = null },
            footer = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    XsButton(
                        text = "取消",
                        onClick = { confirmRemoveMod = null },
                        style = XsButtonStyle.Quiet,
                        compact = true,
                    )
                    XsButton(
                        text = "删除并清缓存",
                        onClick = {
                            confirmRemoveMod = null
                            controller.deleteExternalModPermanently(toRemove)
                        },
                        style = XsButtonStyle.Danger,
                        compact = true,
                    )
                }
            },
        ) {
            Text(
                text = if (toRemove.enabledInCurrentChannel) {
                    "将从当前游戏渠道移除此模组（如有原版备份自动还原），并同时删除本地复用缓存包。\n\n提示：如果只是想暂时关闭，或切换其他官服渠道继续复用，直接关闭右侧开关即可，无需删除。"
                } else {
                    "将从本地已下载模组库中删除此模组及其缓存安装包（下次使用需重新下载或导入）。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = xs.text2,
            )
        }
    }
}

@Composable
private fun CompactCoreFrameworkStrip(
    controller: AppController,
    showMoreMenu: Boolean,
    onToggleMoreMenu: (Boolean) -> Unit,
    onOpenCreatePreset: () -> Unit,
) {
    val xs = XsPalette
    val ch = controller.selectedChannel()
    val installed = ch?.installState == "installed"
    val upgrade = controller.hasCoreFrameworkUpdate()
    val targetVer = CoreRuntimeSpec.shortVersionLabel(controller.coreSpec.runtimeVersion)
    val installedVer = CoreRuntimeSpec.shortVersionLabel(controller.selectedInstalledCoreVersion())
    val rtProg = controller.runtimeProgress
    val blocked = if (installed || upgrade) null else HomeText.cannotInstall(controller.help.homeFacts())

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (upgrade) xs.noteBg else xs.surface,
        border = BorderStroke(1.dp, if (upgrade) xs.noteLine else xs.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                XsStatusSquare(ok = installed && !upgrade, size = 20.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            upgrade -> "星枢核心可更新 · $installedVer → $targetVer"
                            installed -> "星枢核心已安装 · ${installedVer.ifEmpty { targetVer }}"
                            blocked != null -> "星枢官方插件核心 · 暂时不能安装"
                            else -> "星枢官方插件核心 · 未安装"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (upgrade) xs.noteFg else xs.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (rtProg.active && rtProg.stage.isNotBlank()) {
                            rtProg.stage
                        } else {
                            blocked ?: "目标渠道：${ch?.label ?: "未检测"} · 游戏内已支持免权限直连热更"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (upgrade) xs.noteFg.copy(alpha = 0.8f) else xs.text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (upgrade || (!installed && blocked == null)) {
                    XsButton(
                        text = if (upgrade) "更新" else "安装",
                        onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                        enabled = !controller.busy,
                        loading = controller.busy && rtProg.active,
                        style = XsButtonStyle.Primary,
                        compact = true,
                    )
                }

                Box {
                    IconButton(
                        onClick = { onToggleMoreMenu(true) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            Icons.Rounded.MoreHoriz,
                            contentDescription = "更多操作",
                            tint = if (upgrade) xs.noteFg else xs.text2,
                        )
                    }
                    DropdownMenu(
                        expanded = showMoreMenu,
                        onDismissRequest = { onToggleMoreMenu(false) },
                        containerColor = xs.surface,
                    ) {
                        DropdownMenuItem(
                            text = { Text("从本地文件导入模组 (.zip / .xspkg)", color = xs.text) },
                            onClick = {
                                onToggleMoreMenu(false)
                                controller.requestImportLocalArchive()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("保存当前开关为新方案", color = xs.text) },
                            onClick = {
                                onToggleMoreMenu(false)
                                onOpenCreatePreset()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("一键启用全部官方模组", color = xs.text) },
                            onClick = {
                                onToggleMoreMenu(false)
                                controller.installAllOfficialModules(includeCore = !installed)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("停用全部官方模组", color = xs.text) },
                            onClick = {
                                onToggleMoreMenu(false)
                                controller.uninstallAllOfficialModules()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("手动选择本地 __data 替换核心", color = xs.text) },
                            onClick = {
                                onToggleMoreMenu(false)
                                controller.requestPickManualCoreBundle()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("华为 / 鸿蒙系统安装引导（含导出手动包）", color = xs.text) },
                            onClick = {
                                onToggleMoreMenu(false)
                                controller.openHarmonyGuide()
                            },
                        )
                        if (installed) {
                            DropdownMenuItem(
                                text = { Text("卸载星枢核心并还原原版", color = xs.pinkText) },
                                onClick = {
                                    onToggleMoreMenu(false)
                                    controller.installOrRestoreCorePlugin(restore = true)
                                },
                            )
                        }
                    }
                }
            }

            if (rtProg.active) {
                val frac = if (rtProg.total > 0L) (rtProg.received.toFloat() / rtProg.total.toFloat()).coerceIn(0f, 1f) else null
                XsStepProgressBar(progress = frac, onDark = false)
            }
        }
    }
}

@Composable
private fun OfficialModDesktopRow(
    mod: OfficialModulesCatalog.OfficialModule,
    controller: AppController,
    onClickDetail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    val isAntiCensor = mod.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID
    val enabled = if (isAntiCensor) {
        controller.nativeAntiCensorEnabled
    } else {
        controller.officialModuleStates[mod.id] == "enabled"
    }
    val busy = controller.modTaskBusy || controller.batchModsBusy || (isAntiCensor && controller.nativeAntiCensorBusy)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClickDetail)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (enabled) xs.cellOn else xs.tile),
            contentAlignment = Alignment.Center,
        ) {
            XsModGlyph(
                moduleId = mod.id,
                fallbackTitle = mod.name,
                tint = if (enabled) xs.yellow else xs.tileFg,
                size = 20.dp,
            )
        }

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
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                    ),
                    color = xs.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isAntiCensor) {
                    XsTag("免框架", tone = XsTagTone.Ok)
                }
            }
            Text(
                text = ModuleReading.summaryOf(mod).ifBlank { ModCatalogMeta.shortBrief(mod) },
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        XsSwitch(
            checked = enabled,
            enabled = !busy,
            onCheckedChange = { next ->
                if (isAntiCensor) controller.toggleNativeAntiCensor(next)
                else controller.toggleOfficialModule(mod.id, next)
            },
        )
    }
}

@Composable
private fun ModPresetsPane(
    controller: AppController,
    isTablet: Boolean,
    onOpenCreatePreset: () -> Unit,
) {
    val xs = XsPalette
    val orderedMods = remember(controller.officialModules) {
        ModCatalogMeta.sortedStable(controller.officialModules)
    }
    var renameTarget by remember { mutableStateOf<ModPreset?>(null) }
    var deleteTarget by remember { mutableStateOf<ModPreset?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "模组预设方案",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.text,
                        )
                        Text(
                            text = "把常用的官方模组组合存成方案（如「日常合作」「极简纯净」），主页棋盘一键切换。",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                    XsButton(
                        text = "保存当前",
                        onClick = onOpenCreatePreset,
                        style = XsButtonStyle.Primary,
                        leadingIcon = Icons.Rounded.Add,
                        compact = true,
                    )
                }
            }
        }

        if (controller.modPresets.isEmpty()) {
            item {
                XsCard(contentPadding = PaddingValues(20.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "还没有保存任何模组方案",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = xs.text,
                        )
                        Text(
                            text = "先按你的习惯打开想要的官方模组，再点上方「保存当前」即可创建第一个方案。",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                }
            }
        } else {
            items(controller.modPresets, key = { it.id }) { preset ->
                val isActive = controller.activePresetId == preset.id
                val matrix = remember(preset, orderedMods) {
                    ModPresetStore.groupMatrix(preset, orderedMods)
                }
                XsCard(
                    cornerRadius = 18.dp,
                    borderColor = if (isActive) xs.outlineStrong else xs.line,
                    contentPadding = PaddingValues(15.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (isActive) XsDot(size = 8.dp, color = xs.pink)
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = xs.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        XsTag("${preset.enabledIds.size} 项启用", tone = if (isActive) XsTagTone.Attention else XsTagTone.Plain)
                    }

                    XsPresetMiniMatrix(groups = matrix)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        XsButton(
                            text = if (isActive) "重新应用" else "应用方案",
                            onClick = { controller.applyModPreset(preset) },
                            enabled = !controller.batchModsBusy,
                            style = if (isActive) XsButtonStyle.Outline else XsButtonStyle.Primary,
                            compact = true,
                            modifier = Modifier.weight(1f),
                        )
                        if (isActive && controller.activePresetDriftCount() > 0) {
                            XsButton(
                                text = "覆写保存",
                                onClick = { controller.overwriteActiveModPreset() },
                                style = XsButtonStyle.Primary,
                                compact = true,
                            )
                        }
                        XsButton(
                            text = "重命名",
                            onClick = { renameTarget = preset },
                            style = XsButtonStyle.Quiet,
                            compact = true,
                        )
                        XsButton(
                            text = "删除",
                            onClick = { deleteTarget = preset },
                            style = XsButtonStyle.Quiet,
                            compact = true,
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(22.dp)) }
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.name) }
        XsDialog(
            title = "重命名方案",
            onDismissRequest = { renameTarget = null },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    XsButton("取消", onClick = { renameTarget = null }, style = XsButtonStyle.Quiet, compact = true)
                    XsButton(
                        "保存",
                        onClick = {
                            controller.renameModPreset(target.id, text)
                            renameTarget = null
                        },
                        style = XsButtonStyle.Primary,
                        compact = true,
                    )
                }
            },
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(24) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    deleteTarget?.let { target ->
        XsDialog(
            title = "删除方案「${target.name}」",
            onDismissRequest = { deleteTarget = null },
            footer = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    XsButton("取消", onClick = { deleteTarget = null }, style = XsButtonStyle.Quiet, compact = true)
                    XsButton(
                        "删除",
                        onClick = {
                            controller.deleteModPreset(target.id)
                            deleteTarget = null
                        },
                        style = XsButtonStyle.Danger,
                        compact = true,
                    )
                }
            },
        ) {
            Text("仅删除方案记录，不会卸载当前已启用的模组。", style = MaterialTheme.typography.bodySmall, color = xs.text2)
        }
    }
}

/**
 * Full-screen Workshop Mod Detail sub-page (replaces cramped 460dp modal dialog).
 * Mirrors Desktop `ModPage.tsx`: large cover art, version selector, safety audit note, prose, reactions, sticky CTA.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkshopModDetailScreen(
    controller: AppController,
    modId: String,
) {
    val xs = XsPalette
    val context = LocalContext.current
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val mod = controller.workshopMods.firstOrNull { it.id.equals(modId, ignoreCase = true) }
        ?: controller.workshopDetailMod?.takeIf { it.id.equals(modId, ignoreCase = true) }

    if (mod == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("未找到该模组信息，请返回刷新工坊。", style = MaterialTheme.typography.bodyMedium, color = xs.text3)
        }
        return
    }

    val previewUrl = mod.previewUrl
    LaunchedEffect(previewUrl) {
        if (previewUrl.isNotBlank()) controller.requestWorkshopThumbnail(previewUrl)
    }
    val thumb = if (previewUrl.isNotBlank()) controller.thumbnails[previewUrl] else null
    val detailInstalled = controller.findInstalledWorkshopMod(mod)
    val detailIsInstalled = detailInstalled != null ||
        (mod.isXspkgModule() && controller.officialModuleStates.containsKey(mod.id))
    val versionOpts = mod.androidVersions
    var selectedOpt by remember(mod.id, mod.sha256) {
        mutableStateOf(
            if (versionOpts.isNotEmpty()) {
                versionOpts.firstOrNull { detailInstalled != null && it.sha256.equals(detailInstalled.sha256, ignoreCase = true) }
                    ?: versionOpts.first()
            } else null
        )
    }
    val activeMod = remember(mod, selectedOpt) {
        if (selectedOpt != null) mod.withSelectedVersion(selectedOpt) else mod
    }
    val hasUpdate = controller.hasWorkshopModUpdate(mod)
    val switchingVersion = detailIsInstalled && !hasUpdate && detailInstalled != null &&
        activeMod.sha256.isNotEmpty() && detailInstalled.sha256.isNotEmpty() &&
        !detailInstalled.sha256.equals(activeMod.sha256, ignoreCase = true)
    val isDownloading = controller.modProgress.modId == mod.id

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Cover image banner
            if (thumb != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(xs.raised),
                ) {
                    Image(
                        bitmap = thumb,
                        contentDescription = activeMod.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Title & Meta
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = activeMod.name,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Black,
                    ),
                    color = xs.text,
                )
                Text(
                    text = "作者：${activeMod.author.ifBlank { "星枢社区" }} · ${activeMod.downloads} 次下载" +
                        if (activeMod.sizeBytes > 0L) " · ${PayloadDownloadManager.formatBytes(activeMod.sizeBytes)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    XsTag(activeMod.categoryLabel.ifBlank { "模组" }, tone = workshopCategoryTagTone(activeMod.category, activeMod.categoryLabel))
                    if (activeMod.version.isNotBlank()) XsTag("v${activeMod.version}", tone = XsTagTone.Plain)
                    if (activeMod.androidInstallable) XsTag("手机可直装", tone = XsTagTone.Ok) else XsTag("仅电脑端", tone = XsTagTone.Plain)
                    if (activeMod.isPluginMod()) XsTag("含 C# 代码", tone = XsTagTone.Attention)
                    if (detailIsInstalled) XsTag(if (hasUpdate) "已装 · 可更新" else "已安装", tone = if (hasUpdate) XsTagTone.Attention else XsTagTone.Ok)
                }
            }

            // Multi-version selector
            if (versionOpts.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    XsSectionHeader(title = "选择版本 (${versionOpts.size})")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        versionOpts.forEach { opt ->
                            val picked = selectedOpt?.versionId == opt.versionId
                            Surface(
                                onClick = { selectedOpt = opt },
                                shape = RoundedCornerShape(10.dp),
                                color = if (picked) xs.raised else xs.surface,
                                border = BorderStroke(1.dp, if (picked) xs.raised else xs.line),
                            ) {
                                Text(
                                    text = opt.title.ifBlank { "v${opt.version}" },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium),
                                    color = if (picked) xs.onRaised else xs.text2,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (activeMod.isPluginMod()) {
                XsNoteBanner(
                    title = "含可执行 C# 代码插件",
                    message = "该模组会在游戏进程中运行托管代码，请仅在信任作者与来源时安装；安装前需先彻底退出游戏。",
                    tone = XsNoteTone.Attention,
                )
            }

            // Description
            XsCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    text = "模组介绍",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = activeMod.description.ifBlank { "暂无详细介绍。" },
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                    color = xs.text2,
                )
                if (activeMod.notes.isNotBlank()) {
                    HorizontalDivider(thickness = 1.dp, color = xs.line)
                    Text(
                        text = "本版更新说明：${activeMod.notes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
            }

            // Emote Reactions
            XsCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    text = "角色表情回应 (${mod.reactionTotal})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                EmoteReactionBar(mod = mod, controller = controller)
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        // Sticky bottom action bar
        Surface(
            color = xs.surface,
            border = BorderStroke(1.dp, xs.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isDownloading) {
                    val p = controller.modProgress
                    val frac = if (p.total > 0L) (p.received.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) else null
                    val pctText = frac?.let { "${(it * 100f).toInt()}%" } ?: ""
                    val stageLine = buildString {
                        append(p.stage.ifBlank { "正在下载并校验…" })
                        if (p.total > 0L) {
                            append(" · ${PayloadDownloadManager.formatBytes(p.received)} / ${PayloadDownloadManager.formatBytes(p.total)}")
                            if (pctText.isNotEmpty()) append(" ($pctText)")
                        }
                        if (p.speed > 0L) {
                            append(" · ${PayloadDownloadManager.formatBytes(p.speed)}/s")
                        }
                    }
                    Text(text = stageLine, style = MaterialTheme.typography.labelSmall, color = xs.text2)
                    XsStepProgressBar(progress = frac, onDark = false)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    XsButton(
                        text = "网页打开",
                        onClick = {
                            val webUrl = "https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/mod/${activeMod.slug.ifBlank { activeMod.id }}"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))) }
                        },
                        style = XsButtonStyle.Outline,
                        compact = true,
                    )
                    if (activeMod.androidInstallable) {
                        val isCachedLocally = remember(activeMod.sha256, activeMod.sizeBytes, controller.cacheBytes) {
                            activeMod.sha256.isNotBlank() &&
                                PayloadDownloadManager.hasCachedFile(
                                    PayloadDownloadManager.cacheDir(context),
                                    activeMod.sha256,
                                    activeMod.sizeBytes,
                                )
                        }
                        val ctaText = when {
                            isDownloading -> "安装中…"
                            hasUpdate -> "立即更新"
                            switchingVersion -> "切换版本"
                            detailIsInstalled -> "重新安装"
                            isCachedLocally -> "本地缓存秒装"
                            else -> "一键安装到手机"
                        }
                        XsButton(
                            text = ctaText,
                            onClick = { controller.pendingWorkshopPromptMod = activeMod },
                            enabled = !isDownloading && !controller.modTaskBusy,
                            loading = isDownloading,
                            style = XsButtonStyle.Primary,
                            compact = true,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        XsButton(
                            text = "此模组仅支持电脑端安装",
                            onClick = { },
                            enabled = false,
                            style = XsButtonStyle.Outline,
                            compact = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
