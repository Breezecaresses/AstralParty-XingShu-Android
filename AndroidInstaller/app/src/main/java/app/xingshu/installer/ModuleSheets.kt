package app.xingshu.installer

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** The module's own glyph, or the first character of its name when it has none yet. */
@Composable
internal fun ModuleTile(
    module: OfficialModulesCatalog.OfficialModule,
    active: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    val glyph = ModuleGlyphs.of(module.id)
    if (glyph != null) {
        XsTileIcon(icon = glyph, modifier = modifier, size = size, active = active)
        return
    }
    val xs = XsPalette
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(if (active) xs.raised else xs.tile),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = module.name.take(1),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.Black),
            color = if (active) xs.yellow else xs.tileFg,
        )
    }
}

/** Shared frame of the bottom sheets on the modules page; [content] gets a function that slides it away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModsSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val xs = XsPalette
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.78f).dp),
        ) {
            content(close)
        }
    }
}

@Composable
private fun SheetTitle(
    title: String,
    subtitle: String?,
    onClose: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    tag: String? = null,
) {
    val xs = XsPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.Black,
                    ),
                    color = xs.text,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (tag != null) XsTag(tag, tone = XsTagTone.Attention)
            }
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = xs.text3)
            }
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = xs.text2)
        }
    }
}

/** One full-width choice inside a sheet: what it does, and what will change. */
@Composable
private fun SheetAction(
    title: String,
    note: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val xs = XsPalette
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .heightIn(min = 60.dp)
                .padding(horizontal = 20.dp, vertical = 13.dp)
                .alpha(if (enabled) 1f else 0.45f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = xs.text,
                )
                Text(text = note, style = MaterialTheme.typography.bodySmall, color = xs.text3)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = xs.text3,
                modifier = Modifier.size(20.dp),
            )
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = xs.line,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

/** Full text of one module. The arrows walk through [order], which is the list as shown on the page. */
@Composable
internal fun ModuleDetailSheet(
    module: OfficialModulesCatalog.OfficialModule,
    order: List<OfficialModulesCatalog.OfficialModule>,
    enabled: Boolean,
    locked: Boolean,
    error: String?,
    canWrite: Boolean,
    onToggle: (Boolean) -> Unit,
    onShow: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val xs = XsPalette
    val ids = remember(order) { order.map { it.id } }
    val previous = ModuleReading.neighbour(ids, module.id, -1)?.let { id -> order.firstOrNull { it.id == id } }
    val next = ModuleReading.neighbour(ids, module.id, 1)?.let { id -> order.firstOrNull { it.id == id } }
    val summary = remember(module) { ModuleReading.summaryOf(module) }
    val detail = remember(module) { ModuleReading.detailOf(module) }
    val newerDescription = remember(module) {
        if (ModuleReading.hasNewerDescription(module)) ModuleReading.splitDescription(module.description) else null
    }
    var showNewer by remember(module.id) { mutableStateOf(false) }
    val scroll = remember(module.id) { ScrollState(0) }

    ModsSheet(onDismiss = onDismiss) { close ->
        SheetTitle(
            title = module.name,
            subtitle = "${module.group} · ${if (enabled) "已启用" else "已停用"}",
            onClose = close,
            leading = { ModuleTile(module = module, active = enabled, size = 48.dp) },
            tag = if (module.id == OfficialModulesCatalog.NATIVE_ANTI_CENSOR_ID) "免框架" else null,
        )
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(scroll)
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
                    color = xs.text,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            DetailText(ModuleDetailText(detail.points.filter { it != summary }, detail.credits))
            if (newerDescription != null) {
                XsButton(
                    text = if (showNewer) "收起作者的说明" else "作者更新过说明，查看原文",
                    onClick = { showNewer = !showNewer },
                    style = XsButtonStyle.Quiet,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (showNewer) DetailText(newerDescription)
            }
        }
        if (!error.isNullOrBlank()) {
            XsNoteBanner(
                message = error,
                tone = XsNoteTone.Error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StepButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                label = previous?.let { "上一个：${it.name}" } ?: "已经是第一个",
                enabled = previous != null,
                onClick = { previous?.let { onShow(it.id) } },
            )
            XsButton(
                text = if (enabled) "停用此模组" else "启用此模组",
                onClick = {
                    // The connection sheet takes over when there is no access yet.
                    if (!canWrite) close()
                    onToggle(!enabled)
                },
                enabled = !locked,
                style = if (enabled) XsButtonStyle.Outline else XsButtonStyle.Primary,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            )
            StepButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                label = next?.let { "下一个：${it.name}" } ?: "已经是最后一个",
                enabled = next != null,
                onClick = { next?.let { onShow(it.id) } },
            )
        }
    }
}

@Composable
private fun StepButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val xs = XsPalette
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = xs.tile,
        contentColor = xs.tileFg,
        modifier = Modifier
            .size(48.dp)
            .alpha(if (enabled) 1f else 0.35f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = label, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
internal fun ModuleBatchSheet(
    enabledCount: Int,
    total: Int,
    coreState: String,
    statesKnown: Boolean,
    authorized: Boolean,
    busy: Boolean,
    onEnableAll: (includePlugin: Boolean) -> Unit,
    onDisableAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    val remaining = (total - enabledCount).coerceAtLeast(0)
    // The plugin only comes along when it can be installed as is; the other states need the card on the page.
    val pluginAction = when (coreState) {
        "upgrade" -> "更新星枢插件"
        "vanilla" -> "安装星枢插件"
        "speed_micro" -> "安装星枢插件并替换独立极速引擎"
        else -> null
    }
    val unknownNote = if (authorized) {
        "正在读取模组的启用状态。长时间没有结果时，请刷新模组列表"
    } else {
        "授权后才能读取模组的启用状态"
    }
    val enableNote = when {
        !statesKnown -> unknownNote
        pluginAction == null && remaining == 0 -> "全部模组都已启用"
        pluginAction == null -> "还有 $remaining 项未启用"
        remaining == 0 -> "${pluginAction}，完成后不能撤销"
        else -> "还有 $remaining 项未启用，同时$pluginAction，完成后不能撤销"
    }
    val disableNote = when {
        !statesKnown -> unknownNote
        enabledCount == 0 -> "当前没有已启用的模组"
        else -> "停用 $enabledCount 项，星枢插件保留，完成后可以撤销"
    }
    ModsSheet(onDismiss = onDismiss) { close ->
        SheetTitle(title = "批量操作", subtitle = null, onClose = close)
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp, bottom = 20.dp),
        ) {
            SheetAction(
                title = "全部启用",
                note = enableNote,
                enabled = !busy && statesKnown && (remaining > 0 || pluginAction != null),
                onClick = {
                    close()
                    onEnableAll(pluginAction != null)
                },
            )
            SheetAction(
                title = "全部停用",
                note = disableNote,
                enabled = !busy && statesKnown && enabledCount > 0,
                onClick = {
                    close()
                    onDisableAll()
                },
            )
        }
    }
}

@Composable
internal fun CorePluginSheet(
    controller: AppController,
    coreState: String,
    installedVersion: String,
    onDismiss: () -> Unit,
) {
    val xs = XsPalette
    val enabled = !controller.busy && !controller.batchModsBusy && !controller.nativeAntiCensorBusy
    val target = CoreRuntimeSpec.formatShortVersion(controller.coreSpec.runtimeVersion)
    // The installer refuses these; saying so here saves a download that cannot succeed.
    val blockedNote = when (coreState) {
        "version_mismatch" -> "当前的游戏版本不受支持，暂时不能操作"
        "no_catalog", "no_bundle" -> "游戏资源尚未准备好，请先打开游戏进入大厅一次"
        "bad_catalog", "incompatible" -> "无法识别当前的游戏文件，请先用游戏自带的功能修复资源"
        else -> null
    }
    ModsSheet(onDismiss = onDismiss) { close ->
        SheetTitle(
            title = "星枢插件",
            subtitle = when (coreState) {
                "installed" -> "已安装 ${installedVersion.ifEmpty { controller.coreSpec.runtimeVersion }}"
                "upgrade" -> "${installedVersion.ifEmpty { "旧版" }} → ${controller.coreSpec.runtimeVersion}"
                else -> "最新版 ${controller.coreSpec.runtimeVersion}（游戏 ${controller.coreSpec.gameVersion}）"
            },
            onClose = close,
        )
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp, bottom = 20.dp),
        ) {
            SheetAction(
                title = when (coreState) {
                    "installed" -> "重新校验安装"
                    "upgrade" -> "更新到 $target"
                    else -> "安装星枢插件"
                },
                note = blockedNote ?: when (coreState) {
                    "speed_micro" -> "会替换独立极速引擎。安装前请先完全退出游戏"
                    "installed" -> "检查文件是否完整，有新版时更新。操作前请先完全退出游戏"
                    "upgrade" -> "更新前请先完全退出游戏"
                    "conflict" -> "先备份原来的文件，再换成星枢插件。安装前请先完全退出游戏"
                    else -> "安装后随时可以还原成原版。安装前请先完全退出游戏"
                },
                enabled = enabled && blockedNote == null,
                onClick = {
                    close()
                    controller.installOrRestoreCorePlugin(restore = false)
                },
            )
            SheetAction(
                title = "手动替换插件文件",
                note = "选择本机的 __data 文件",
                enabled = enabled,
                onClick = {
                    close()
                    controller.requestPickManualCoreBundle()
                },
            )
            SheetAction(
                title = "还原原版",
                note = blockedNote ?: when (coreState) {
                    "conflict" -> "当前的插件文件不是星枢正式版时无法直接还原，请先安装星枢插件"
                    "speed_micro" -> "换回原版插件文件，独立极速引擎会一起移除"
                    else -> "换回原版插件文件。官方模组和外部插件会停止工作，重新安装后恢复；原版立绘反和谐不受影响"
                },
                enabled = enabled && blockedNote == null,
                onClick = {
                    close()
                    controller.installOrRestoreCorePlugin(restore = true)
                },
            )
            SheetAction(
                title = "重新检查状态",
                note = "检查插件文件和游戏版本",
                enabled = enabled,
                onClick = {
                    close()
                    if (controller.isPrivilegeReady()) {
                        controller.scanPackagesAndInspect(announce = true)
                    } else {
                        controller.showConnectSheet = true
                    }
                },
            )
            if (controller.selectedPackageName.contains("huawei", ignoreCase = true)) {
                Text(
                    text = "鸿蒙兼容目录：${GamePackageCatalog.harmonyCompatFilesHint(controller.selectedPackageName)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun DetailText(text: ModuleDetailText) {
    val xs = XsPalette
    text.points.forEach { point ->
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(
                modifier = Modifier
                    .padding(top = 9.dp)
                    .size(6.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(xs.outline),
            )
            Text(
                // Each point stands on its own line, so a leading "and" has nothing to lean on.
                text = point.removePrefix("以及"),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 24.sp),
                color = xs.text2,
                modifier = Modifier.weight(1f),
            )
        }
    }
    text.credits.forEach { credit ->
        Text(
            text = credit,
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
