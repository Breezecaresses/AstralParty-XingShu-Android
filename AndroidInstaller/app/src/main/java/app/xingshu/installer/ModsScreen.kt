package app.xingshu.installer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Title, checklist, plugin, leftovers, tabs and the filter bar: always emitted, so group jumps can count on them. */
private const val ITEMS_BEFORE_FILTER_BAR = 5
private const val ITEMS_BEFORE_ROWS = ITEMS_BEFORE_FILTER_BAR + 1

private sealed interface ModuleListEntry {
    val group: String

    data class GroupTitle(override val group: String) : ModuleListEntry

    data class ModuleLine(
        override val group: String,
        val modules: List<OfficialModulesCatalog.OfficialModule>,
    ) : ModuleListEntry
}

/** A switch is written within a moment; only show things as busy when it takes longer than that. */
@Composable
private fun busyForAWhile(busy: Boolean): Boolean {
    val shown by produceState(initialValue = false, busy) {
        value = false
        if (busy) {
            delay(280)
            value = true
        }
    }
    return shown
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ModsScreen(
    controller: AppController,
    onOpenWorkshop: () -> Unit = {},
) {
    val modules = controller.officialModules
    val selected = controller.selectedChannel()
    val coreState = selected?.installState ?: "unverified"
    val enabledCount = modules.count { controller.isModuleOn(it.id) }
    // Without access (or before the first read) "0 enabled" would only be a guess.
    val statesKnown = controller.isPrivilegeReady() && controller.officialModulesRevision > 0
    val isLocalTab = controller.modsSubTab == "local" || controller.modsSubTab == "external"
    val configuration = LocalConfiguration.current
    val isTablet = configuration.screenWidthDp >= 600
    val sidePadding = if (isTablet) 28.dp else 16.dp
    // Next to the side rail, two columns of full summaries need more room than two cards do.
    val columns = if (configuration.screenWidthDp >= 760) 2 else 1

    var status by remember { mutableStateOf(ModuleStatusFilter.ALL) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var detailId by remember { mutableStateOf<String?>(null) }
    var showBatch by remember { mutableStateOf(false) }
    var showCore by remember { mutableStateOf(false) }

    // Not keyed on the switch states: a module switched off under "已启用" stays in place until the
    // filter changes, so the next row does not slide under the finger.
    val shownModules = remember(modules, status, query, controller.officialModulesRevision) {
        val enabledIds = modules.map { it.id }.filter { controller.isModuleOn(it) }.toSet()
        ModuleReading.visibleModules(modules, enabledIds, status, query)
    }
    val groups = remember(shownModules) { ModuleReading.grouped(shownModules) }
    val orderOnScreen = remember(groups) { groups.flatMap { it.second } }
    val entries = remember(groups, columns) {
        buildList<ModuleListEntry> {
            for ((group, list) in groups) {
                add(ModuleListEntry.GroupTitle(group))
                list.chunked(columns).forEach { add(ModuleListEntry.ModuleLine(group, it)) }
            }
        }
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var filterBarHeight by remember { mutableIntStateOf(0) }
    val slack = with(LocalDensity.current) { 30.dp.roundToPx() }
    // Room below a short result keeps the filter bar at the top instead of sliding away under the finger.
    val keepRoomBelow = searching || entries.size * 60 < configuration.screenHeightDp * 0.8f
    // The group just jumped to stays highlighted even when the page ends before it reaches the top.
    var jumpedTo by remember(entries) { mutableStateOf<String?>(null) }
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) {
        if (dragged) jumpedTo = null
    }
    val currentGroup by remember(entries, slack, keepRoomBelow) {
        derivedStateOf {
            jumpedTo?.let { return@derivedStateOf it }
            val atEnd = !keepRoomBelow && !listState.canScrollForward && listState.canScrollBackward
            val index = if (atEnd) {
                entries.lastIndex
            } else {
                val top = listState.layoutInfo.visibleItemsInfo
                    .lastOrNull { it.index >= ITEMS_BEFORE_ROWS && it.offset <= filterBarHeight + slack }
                // The blank space after the last row still belongs to the last group.
                ((top?.index ?: ITEMS_BEFORE_ROWS) - ITEMS_BEFORE_ROWS).coerceAtMost(entries.lastIndex)
            }
            entries.getOrNull(index)?.group ?: entries.firstOrNull()?.group
        }
    }
    val filterBarPinned by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > ITEMS_BEFORE_FILTER_BAR ||
                (listState.firstVisibleItemIndex == ITEMS_BEFORE_FILTER_BAR && listState.firstVisibleItemScrollOffset > 0)
        }
    }

    val switchesLocked = busyForAWhile(controller.moduleSwitchesLocked)

    LaunchedEffect(Unit) {
        controller.refreshWorkshopAsync(userInitiated = false)
    }
    LaunchedEffect(status, query) {
        // Start the new result from its top instead of somewhere in the middle.
        jumpedTo = null
        if (filterBarPinned) listState.scrollToItem(ITEMS_BEFORE_FILTER_BAR)
    }
    LaunchedEffect(searching) {
        // Results need the space above the keyboard.
        if (searching) {
            jumpedTo = null
            listState.animateScrollToItem(ITEMS_BEFORE_FILTER_BAR)
        }
    }
    BackHandler(enabled = searching && !isLocalTab) {
        searching = false
        query = ""
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = sidePadding),
    ) {
        item(key = "mods_title") {
            XsPageHeader(
                title = "模组",
                modifier = Modifier.padding(top = if (isTablet) 16.dp else 12.dp),
                trailing = {
                    IconButton(onClick = { controller.refreshInstalledModsAsync() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新模组列表",
                            tint = XsPalette.text2,
                        )
                    }
                },
            )
        }

        // Once access is granted, the plugin card below covers what is left of the checklist.
        item(key = "mods_checklist") {
            if (!controller.isPrivilegeReady()) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    OnboardingChecklistCard(
                        controller = controller,
                        onOpenInstallCore = { controller.installOrRestoreCorePlugin(restore = false) },
                    )
                }
            }
        }

        item(key = "mods_core") {
            CorePluginStatus(
                controller = controller,
                selected = selected,
                coreState = coreState,
                onManage = { showCore = true },
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        item(key = "mods_legacy") {
            if (!isLocalTab && controller.legacyModuleIds.isNotEmpty()) {
                XsNoteBanner(
                    title = "发现 ${controller.legacyModuleIds.size} 个旧版残留模组",
                    message = "${controller.legacyModuleIds.joinToString("、")}。清理后可以避免和新版冲突。",
                    tone = XsNoteTone.Attention,
                    actionLabel = "清理残留",
                    actionEnabled = !controller.busy && !controller.batchModsBusy && !controller.nativeAntiCensorBusy,
                    onAction = { controller.cleanLegacyOfficialModules() },
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        item(key = "mods_tabs") {
            XsSegmentedControl(
                items = listOf(
                    "官方模组 ${modules.size}",
                    "本地与外部 ${controller.installedMods.size}",
                ),
                selectedIndex = if (isLocalTab) 1 else 0,
                onSelect = { idx ->
                    controller.modsSubTab = if (idx == 0) "official" else "local"
                    searching = false
                    query = ""
                },
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            )
        }

        if (!isLocalTab) {
            stickyHeader(key = "mods_filter") {
                ModuleFilterBar(
                    groups = groups.map { it.first }.ifEmpty { ModuleReading.grouped(modules).map { it.first } },
                    currentGroup = currentGroup,
                    onJump = { group ->
                        val at = entries.indexOfFirst { it is ModuleListEntry.GroupTitle && it.group == group }
                        if (at >= 0) {
                            jumpedTo = group
                            scope.launch { listState.animateScrollToItem(ITEMS_BEFORE_ROWS + at, -filterBarHeight) }
                        }
                    },
                    searching = searching,
                    query = query,
                    onQueryChange = { query = it },
                    onSearching = { on ->
                        searching = on
                        if (!on) query = ""
                    },
                    status = status,
                    onStatusChange = { status = it },
                    enabledCount = enabledCount.takeIf { statesKnown },
                    total = modules.size,
                    onBatch = { showBatch = true },
                    pinned = filterBarPinned,
                    bleed = sidePadding,
                    modifier = Modifier.onSizeChanged { filterBarHeight = it.height },
                )
            }

            items(
                items = entries,
                key = { entry ->
                    when (entry) {
                        is ModuleListEntry.GroupTitle -> "group_${entry.group}"
                        is ModuleListEntry.ModuleLine -> "line_${entry.modules.joinToString("_") { it.id }}"
                    }
                },
                contentType = { it is ModuleListEntry.GroupTitle },
            ) { entry ->
                when (entry) {
                    is ModuleListEntry.GroupTitle -> {
                        val all = modules.filter { it.group.ifBlank { "扩展功能" } == entry.group }
                        XsSectionHeader(
                            title = entry.group,
                            rightText = if (statesKnown) {
                                "已启用 ${all.count { controller.isModuleOn(it.id) }} / ${all.size}"
                            } else {
                                "${all.size} 项"
                            },
                            modifier = Modifier.padding(top = 16.dp),
                        )
                    }
                    is ModuleListEntry.ModuleLine -> Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            entry.modules.forEach { module ->
                                ModuleRow(
                                    module = module,
                                    checked = controller.isModuleOn(module.id),
                                    switchEnabled = !switchesLocked,
                                    onOpen = {
                                        controller.clearModuleToggleError()
                                        detailId = module.id
                                    },
                                    onToggle = { controller.toggleOfficialModule(module.id, it) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (entry.modules.size < columns) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = XsPalette.line)
                    }
                }
            }

            if (entries.isEmpty()) {
                item(key = "mods_none") {
                    Text(
                        text = when {
                            !controller.isPrivilegeReady() && status == ModuleStatusFilter.ENABLED ->
                                "授权后才能读取模组的启用状态。"
                            !statesKnown && status == ModuleStatusFilter.ENABLED -> "正在读取模组的启用状态。长时间没有结果时，请点右上角的刷新。"
                            query.isBlank() && status == ModuleStatusFilter.ENABLED -> "当前没有已启用的模组。"
                            query.isBlank() && status == ModuleStatusFilter.DISABLED -> "全部模组都已启用。"
                            else -> "没有符合条件的模组。\n请更换搜索词，或查看“全部”。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = XsPalette.text3,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                    )
                }
            }
        } else {
            item(key = "local_head") {
                LocalModsHeader(controller = controller, onOpenWorkshop = onOpenWorkshop)
            }
            items(
                items = controller.installedMods.chunked(if (isTablet) 2 else 1),
                key = { pair -> "inst_${pair.joinToString("_") { it.id }}" },
            ) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    pair.forEach { entry ->
                        InstalledModCard(entry = entry, controller = controller, modifier = Modifier.weight(1f))
                    }
                    if (isTablet && pair.size < 2) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        item(key = "mods_end") {
            Spacer(
                modifier = if (!isLocalTab && keepRoomBelow) {
                    Modifier.fillParentMaxHeight(0.85f)
                } else {
                    Modifier.height(24.dp)
                },
            )
        }
    }

    modules.firstOrNull { it.id == detailId }?.let { module ->
        ModuleDetailSheet(
            module = module,
            order = orderOnScreen,
            enabled = controller.isModuleOn(module.id),
            locked = switchesLocked,
            error = controller.moduleToggleError?.message,
            canWrite = controller.isPrivilegeReady(),
            onToggle = { controller.toggleOfficialModule(module.id, it) },
            onShow = { id ->
                controller.clearModuleToggleError()
                detailId = id
            },
            onDismiss = { detailId = null },
        )
    }
    if (showBatch) {
        ModuleBatchSheet(
            enabledCount = enabledCount,
            total = modules.size,
            coreState = coreState,
            statesKnown = statesKnown,
            authorized = controller.isPrivilegeReady(),
            busy = controller.busy || controller.batchModsBusy || controller.nativeAntiCensorBusy,
            onEnableAll = { includePlugin ->
                controller.installAllOfficialModules(includeCore = includePlugin)
                // The download progress is shown with the plugin, near the top of the page.
                if (includePlugin) {
                    jumpedTo = null
                    scope.launch { listState.animateScrollToItem(0) }
                }
            },
            onDisableAll = { controller.uninstallAllOfficialModules() },
            onDismiss = { showBatch = false },
        )
    }
    if (showCore) {
        CorePluginSheet(
            controller = controller,
            coreState = coreState,
            installedVersion = selected?.installedRuntimeVersion.orEmpty(),
            onDismiss = { showCore = false },
        )
    }
}

/** Group jumps or the search box on top, enabled / disabled filter and batch actions below. */
@Composable
private fun ModuleFilterBar(
    groups: List<String>,
    currentGroup: String?,
    onJump: (String) -> Unit,
    searching: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearching: (Boolean) -> Unit,
    status: ModuleStatusFilter,
    onStatusChange: (ModuleStatusFilter) -> Unit,
    enabledCount: Int?,
    total: Int,
    onBatch: () -> Unit,
    pinned: Boolean,
    bleed: Dp,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    val barColor = xs.bg
    val lineColor = xs.line
    val groupStrip = rememberLazyListState()
    LaunchedEffect(currentGroup, groups, searching) {
        val at = groups.indexOf(currentGroup)
        if (!searching && at >= 0) groupStrip.animateScrollToItem(at)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                // Reaches the edges of the screen, or a wallpaper would show on both sides of the bar.
                if (!pinned) return@drawBehind
                val side = bleed.toPx()
                val hairline = 1.dp.toPx()
                val width = size.width + side * 2
                drawRect(barColor, topLeft = Offset(-side, 0f), size = Size(width, size.height))
                drawRect(lineColor, topLeft = Offset(-side, size.height - hairline), size = Size(width, hairline))
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (searching) {
                XsSearchField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = "搜索名字或说明",
                    focusOnShow = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onSearching(false) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭搜索", tint = xs.text2)
                }
            } else {
                LazyRow(
                    state = groupStrip,
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(groups, key = { _, group -> group }) { _, group ->
                        FilterLabel(
                            text = group,
                            active = group == currentGroup,
                            withDot = true,
                            onClick = { onJump(group) },
                        )
                    }
                }
                IconButton(onClick = { onSearching(true) }) {
                    Icon(Icons.Rounded.Search, contentDescription = "搜索模组", tint = xs.text2)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                items(
                    listOf(
                        ModuleStatusFilter.ALL to "全部",
                        ModuleStatusFilter.ENABLED to if (enabledCount == null) "已启用" else "已启用 $enabledCount",
                        ModuleStatusFilter.DISABLED to if (enabledCount == null) "未启用" else "未启用 ${total - enabledCount}",
                    ),
                    key = { it.first.name },
                ) { (key, label) ->
                    FilterLabel(
                        text = label,
                        active = key == status,
                        withDot = false,
                        onClick = { onStatusChange(key) },
                    )
                }
            }
            Text(
                text = "批量操作",
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                color = xs.text2,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBatch)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 8.dp, vertical = 13.dp),
            )
        }
    }
}

/** 44dp to tap; the highlighted patch inside is a little lower so two rows do not stick together. */
@Composable
private fun FilterLabel(
    text: String,
    active: Boolean,
    withDot: Boolean,
    onClick: () -> Unit,
) {
    val xs = XsPalette
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = active, role = Role.Tab, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active && !withDot) xs.tile else Color.Transparent)
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (active && withDot) XsDot(size = 7.dp, color = xs.pink)
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (active) xs.text else xs.text3,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Tap the row to read about the module; only the switch turns it on or off. */
@Composable
private fun ModuleRow(
    module: OfficialModulesCatalog.OfficialModule,
    checked: Boolean,
    switchEnabled: Boolean,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    val summary = remember(module) { ModuleReading.summaryOf(module) }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClickLabel = "查看说明", onClick = onOpen)
                .heightIn(min = 62.dp)
                .padding(top = 11.dp, bottom = 11.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ModuleTile(module = module, active = checked)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = module.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = xs.text,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (module.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID) {
                        XsTag("免框架", tone = XsTagTone.Attention)
                    }
                }
                if (summary.isNotEmpty()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                        color = xs.text3,
                        maxLines = if (ModuleReading.hasOwnText(module.id)) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        XsSwitch(
            checked = checked,
            enabled = switchEnabled,
            onCheckedChange = onToggle,
            modifier = Modifier
                .defaultMinSize(minWidth = 52.dp, minHeight = 44.dp)
                .semantics {
                    contentDescription = "启用${module.name}"
                    toggleableState = ToggleableState(checked)
                },
        )
    }
}

/** One line while everything is fine; a card with the next step when the plugin needs attention. */
@Composable
private fun CorePluginStatus(
    controller: AppController,
    selected: ChannelEntry?,
    coreState: String,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val installed = selected?.installedRuntimeVersion.orEmpty()
    val target = CoreRuntimeSpec.formatShortVersion(controller.coreSpec.runtimeVersion)
    val enabled = !controller.busy && !controller.batchModsBusy && !controller.nativeAntiCensorBusy
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            coreState == "installed" -> CorePluginLine(
                ready = true,
                note = "已安装 ${CoreRuntimeSpec.formatShortVersion(installed.ifEmpty { controller.coreSpec.runtimeVersion })}",
                onManage = onManage,
            )
            !controller.isPrivilegeReady() -> CorePluginLine(
                ready = false,
                note = when (coreState) {
                    "upgrade" -> "有新版本，授权后可以更新"
                    else -> "授权后才能检查"
                },
                onManage = onManage,
            )
            coreState == "vanilla" || coreState == "speed_micro" -> CorePluginCard(
                title = if (coreState == "vanilla") "尚未安装星枢插件" else "正在使用独立极速引擎",
                message = if (coreState == "vanilla") {
                    "下面的模组要靠它运行，标着“免框架”的除外。安装前请先完全退出游戏，安装后随时可以还原成原版。"
                } else {
                    "下面的模组要靠星枢插件运行，标着“免框架”的除外。安装会替换独立极速引擎，安装前请先完全退出游戏。"
                },
                onManage = onManage,
            ) {
                XsButton(
                    text = "安装插件并启用全部模组",
                    onClick = { controller.installAllOfficialModules(includeCore = true) },
                    enabled = enabled,
                    leadingIcon = Icons.Rounded.Download,
                    modifier = Modifier.fillMaxWidth(),
                )
                XsButton(
                    text = "只安装插件",
                    onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                    enabled = enabled,
                    style = XsButtonStyle.Outline,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            coreState == "upgrade" -> CorePluginCard(
                title = "星枢插件有新版本",
                message = "${installed.ifEmpty { "旧版" }} → ${controller.coreSpec.runtimeVersion}。更新前请先完全退出游戏。",
                onManage = onManage,
            ) {
                XsButton(
                    text = "更新到 $target",
                    onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                    enabled = enabled,
                    leadingIcon = Icons.Rounded.SystemUpdateAlt,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            coreState == "conflict" -> CorePluginCard(
                title = "当前的插件文件不是星枢正式版",
                message = "可能是其他插件，也可能是手动替换的文件。安装时会先备份原来的文件，再换成星枢插件。安装前请先完全退出游戏。",
                onManage = onManage,
            ) {
                XsButton(
                    text = "安装星枢插件",
                    onClick = { controller.installOrRestoreCorePlugin(restore = false) },
                    enabled = enabled,
                    leadingIcon = Icons.Rounded.Download,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> CorePluginCard(
                title = when (coreState) {
                    "version_mismatch" -> "游戏版本和星枢插件不匹配"
                    "no_catalog", "no_bundle" -> "游戏资源还没有准备好"
                    "bad_catalog", "incompatible" -> "无法识别当前的游戏文件"
                    else -> "尚未检查星枢插件"
                },
                message = when (coreState) {
                    "version_mismatch" -> {
                        val supported = controller.coreSpec.gameVersion
                        val current = selected?.versionName.orEmpty()
                        val next = when {
                            ModuleReading.compareVersions(current, supported) > 0 -> "请等待星枢适配，适配后可以在这里更新。"
                            ModuleReading.compareVersions(current, supported) < 0 -> "请先更新游戏，再回到这里检查。"
                            else -> "版本一致后才能安装。"
                        }
                        "星枢插件目前支持游戏 $supported，当前安装的是 $current。$next"
                    }
                    "no_catalog", "no_bundle" ->
                        "请先打开游戏更新资源，进入大厅一次，完全退出后再回到这里检查。"
                    "bad_catalog", "incompatible" ->
                        "请先用游戏自带的功能修复资源，完全退出后再回到这里检查。"
                    else -> "检查后才能确认是否已安装、是否需要更新。"
                },
                onManage = onManage,
            ) {
                XsButton(
                    text = "重新检查",
                    onClick = { controller.scanPackagesAndInspect(announce = true) },
                    enabled = enabled,
                    leadingIcon = Icons.Rounded.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        val progress = controller.runtimeProgress
        if (progress.active) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "${progress.stage}（${PayloadDownloadManager.formatBytes(progress.received)} / ${PayloadDownloadManager.formatBytes(progress.total)}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = XsPalette.text,
                )
                XsStepProgressBar(
                    progress = if (progress.total > 0L) {
                        (progress.received.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        null
                    },
                    onDark = false,
                )
            }
        }
    }
}

@Composable
private fun CorePluginLine(ready: Boolean, note: String, onManage: () -> Unit) {
    val xs = XsPalette
    Surface(
        onClick = onManage,
        shape = RoundedCornerShape(14.dp),
        color = xs.surface,
        contentColor = xs.text,
        border = BorderStroke(1.dp, xs.line),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (ready) {
                XsStatusSquare(ok = true, size = 16.dp)
            } else {
                XsDot(size = 8.dp, color = xs.outline)
            }
            Text(
                text = "星枢插件",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = xs.text,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "管理",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = xs.text2,
                maxLines = 1,
                softWrap = false,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = xs.text2,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun CorePluginCard(
    title: String,
    message: String,
    onManage: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val xs = XsPalette
    XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            XsDot(size = 11.dp, color = xs.yellow, borderColor = xs.text)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Black),
                color = xs.text,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "管理",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = xs.text2,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onManage)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
        Text(text = message, style = MaterialTheme.typography.bodySmall, color = xs.text2)
        actions()
    }
}

/** Import and workshop entries, plus what is installed so far. */
@Composable
private fun LocalModsHeader(controller: AppController, onOpenWorkshop: () -> Unit) {
    val xs = XsPalette
    val empty = controller.installedMods.isEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (empty) {
                "暂无外部模组。可以导入本机的 .zip 或 .xspkg 文件，也可以去工坊挑选。"
            } else {
                buildString {
                    append("外部模组 ${controller.installedMods.size} 项 · 贴图 ${controller.totalModPngCount} 张")
                    if (controller.totalModBundleCount > 0) append(" · 资源包 ${controller.totalModBundleCount} 个")
                }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = xs.text2,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            XsButton(
                text = "导入文件",
                onClick = { controller.requestImportLocalArchive() },
                enabled = !controller.modTaskBusy && !controller.busy,
                leadingIcon = Icons.Rounded.FileUpload,
                modifier = Modifier.weight(1f),
            )
            XsButton(
                text = "去工坊",
                onClick = onOpenWorkshop,
                style = XsButtonStyle.Outline,
                leadingIcon = Icons.Rounded.Explore,
                modifier = Modifier.weight(1f),
            )
        }
        if (empty) {
            Text(
                text = "压缩包里可以是星枢外部插件（.dll）、立绘贴图，或者安卓版的模型和动画。",
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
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
