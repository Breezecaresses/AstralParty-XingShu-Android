package app.xingshu.installer

import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopScreen(controller: AppController) {
    val context = LocalContext.current
    val cacheDir = remember(context) { PayloadDownloadManager.cacheDir(context) }
    var searchQuery by remember { mutableStateOf("") }
    val kindFilter = controller.workshopKindFilter
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    LaunchedEffect(Unit) {
        controller.refreshWorkshopAsync(userInitiated = false)
        if (controller.platformToken.isNotBlank() && controller.platformUser == null) {
            controller.refreshPlatformAccountAsync()
        }
    }

    val allMods = controller.workshopMods.toList()
    val installedSnapshot = controller.installedMods.toList()
    val installableCount = remember(allMods) { allMods.count { it.androidInstallable } }
    val communityCount = remember(allMods) { allMods.count { !it.isXspkgModule() } }
    val xspkgCount = remember(allMods) { allMods.count { it.isXspkgModule() } }
    val updatableCount = remember(allMods, installedSnapshot) {
        allMods.count { controller.hasWorkshopModUpdate(it) }
    }

    val filteredMods = remember(allMods, installedSnapshot, searchQuery, kindFilter) {
        val q = searchQuery.trim().lowercase()
        allMods.filter { mod ->
            val kindOk = when (kindFilter) {
                "updatable" -> controller.hasWorkshopModUpdate(mod)
                "android" -> mod.androidInstallable
                "community" -> !mod.isXspkgModule()
                "xspkg" -> mod.isXspkgModule()
                "card" -> mod.category.equals("card", ignoreCase = true) || mod.categoryLabel.contains("卡牌")
                "character" -> mod.category.equals("character", ignoreCase = true) || mod.categoryLabel.contains("角色")
                "audio" -> mod.category.equals("audio", ignoreCase = true) || mod.categoryLabel.contains("音效") || mod.categoryLabel.contains("语音")
                else -> true
            }
            val queryOk = q.isEmpty() ||
                mod.name.lowercase().contains(q) ||
                mod.author.lowercase().contains(q) ||
                mod.description.lowercase().contains(q) ||
                mod.categoryLabel.lowercase().contains(q) ||
                mod.platformLabel.lowercase().contains(q)
            kindOk && queryOk
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 24.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Platform Account Status Bar for Emote Reactions
        item {
            Spacer(modifier = Modifier.height(4.dp))
            OutlinedCard(
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                ),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = if (controller.platformUser != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    val pUser = controller.platformUser
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (pUser != null) {
                                "${pUser.displayName.ifEmpty { pUser.username }} · UID ${pUser.uid}"
                            } else {
                                "星枢平台账号 · 未登录"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (pUser != null) "已登录，点击工坊卡片底部「加表情」可添加多个角色表情并跨端同步" else "免登录即可为模组添加多个角色表情；登录后可跨设备同步",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (pUser != null) {
                        TextButton(onClick = { controller.platformLogout() }) {
                            Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("退出")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = {
                                controller.pendingReactionAfterLogin = null
                                controller.platformAuthError = ""
                                controller.showPlatformLoginDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("登录 / 注册")
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("搜索工坊 Mod 名称、作者、平台或说明…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "清空搜索")
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val filters = buildList {
                            add("all" to "全部 (${allMods.size})")
                            if (updatableCount > 0) {
                                add("updatable" to "可更新 ($updatableCount)")
                            }
                            add("android" to "手机可装 ($installableCount)")
                            add("community" to "社区模组 ($communityCount)")
                            add("xspkg" to "官方优化 ($xspkgCount)")
                            add("card" to "卡牌替换")
                            add("character" to "角色皮肤")
                            add("audio" to "语音/音效")
                        }
                        items(filters, key = { it.first }) { (key, text) ->
                            FilterChip(
                                selected = kindFilter == key,
                                onClick = { controller.workshopKindFilter = key },
                                label = { Text(text, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    IconButton(
                        onClick = { controller.refreshWorkshopAsync(userInitiated = true) },
                        enabled = !controller.workshopLoading,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新工坊")
                    }
                }

                if (controller.workshopLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                Text(
                    text = buildString {
                        append("实时工坊 · 共 ${allMods.size} 项（手机可直装 $installableCount 项）")
                        if (controller.workshopLastSyncTime.isNotEmpty()) {
                            append(" · 同步于 ${controller.workshopLastSyncTime}")
                        }
                        if (controller.workshopLoading) {
                            append(" · 同步中…")
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (controller.workshopError.isNotEmpty() && allMods.isNotEmpty()) {
                    Text(
                        text = "同步提示：${controller.workshopError}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        if (controller.workshopLoading && controller.workshopMods.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("正在实时同步星枢工坊目录…", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        } else if (controller.workshopError.isNotEmpty() && controller.workshopMods.isEmpty()) {
            item {
                OutlinedCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("工坊加载失败", style = MaterialTheme.typography.titleMedium)
                        Text(controller.workshopError, style = MaterialTheme.typography.bodySmall)
                        FilledTonalButton(onClick = { controller.refreshWorkshopAsync(userInitiated = true) }) {
                            Text("重新加载")
                        }
                    }
                }
            }
        } else if (filteredMods.isEmpty()) {
            item {
                OutlinedCard {
                    Text(
                        text = "没有找到匹配的工坊模组条目。",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else if (isTablet) {
            val pairedMods = filteredMods.chunked(2)
            items(pairedMods, key = { pair -> pair.joinToString("_") { "${it.id}_${it.versionId}" } }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    pair.forEach { mod ->
                        WorkshopModCard(
                            mod = mod,
                            controller = controller,
                            cacheDir = cacheDir,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size < 2) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        } else {
            items(filteredMods, key = { "${it.id}_${it.versionId}" }) { mod ->
                WorkshopModCard(
                    mod = mod,
                    controller = controller,
                    cacheDir = cacheDir,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item { Spacer(modifier = Modifier.height(14.dp)) }
    }

    // Detail dialog
    val detailMod = controller.workshopDetailMod
    if (detailMod != null) {
        val detailInstalled = controller.findInstalledWorkshopMod(detailMod)
        val detailIsInstalled = detailInstalled != null ||
            (detailMod.isXspkgModule() && controller.officialModuleStates.containsKey(detailMod.id))
        val versionOpts = detailMod.androidVersions
        var selectedOpt by remember(detailMod.id, detailMod.sha256) {
            mutableStateOf(
                if (versionOpts.isNotEmpty()) {
                    versionOpts.firstOrNull { detailInstalled != null && it.sha256.equals(detailInstalled.sha256, ignoreCase = true) }
                        ?: versionOpts.first()
                } else null
            )
        }
        val activeDetailMod = remember(detailMod, selectedOpt) {
            if (selectedOpt != null) detailMod.withSelectedVersion(selectedOpt) else detailMod
        }
        val detailHasUpdate = controller.hasWorkshopModUpdate(detailMod)
        val switchingVersion = detailIsInstalled && !detailHasUpdate && detailInstalled != null
            && activeDetailMod.sha256.isNotEmpty()
            && detailInstalled.sha256.isNotEmpty()
            && !detailInstalled.sha256.equals(activeDetailMod.sha256, ignoreCase = true)
        AlertDialog(
            onDismissRequest = { controller.workshopDetailMod = null },
            modifier = Modifier.widthIn(max = 680.dp),
            title = { Text(activeDetailMod.name) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("作者：${activeDetailMod.author} · 版本：v${activeDetailMod.version} · ${activeDetailMod.downloads} 次下载")
                    if (detailHasUpdate && detailInstalled != null) {
                        val oldVer = if (detailInstalled.version.isNotBlank()) "v${detailInstalled.version}" else "旧版"
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = "检测到新版本：当前已装 $oldVer -> 最新 v${activeDetailMod.version}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (versionOpts.size > 1) {
                        Text(
                            text = "选择手机端版本方案",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            versionOpts.forEach { opt ->
                                val isSel = selectedOpt?.versionId == opt.versionId && selectedOpt?.sha256 == opt.sha256
                                val isInstThis = detailInstalled != null && detailInstalled.sha256.equals(opt.sha256, ignoreCase = true)
                                FilterChip(
                                    selected = isSel,
                                    onClick = { selectedOpt = opt },
                                    label = {
                                        Text(
                                            buildString {
                                                append(opt.displayChipLabel())
                                                if (opt.sizeBytes > 0L) {
                                                    append(" · ${PayloadDownloadManager.formatBytes(opt.sizeBytes)}")
                                                }
                                                if (isInstThis) append("（已装）")
                                            },
                                            maxLines = 1,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    Text(
                        buildString {
                            append("适用：")
                            append(
                                if (activeDetailMod.androidInstallable) activeDetailMod.platformLabel.ifEmpty { "手机端 (PE)" }
                                else "仅 PC 端（请在电脑端星枢或网页工坊下载）"
                            )
                            if (activeDetailMod.sizeBytes > 0L) {
                                append(" · 体积：${PayloadDownloadManager.formatBytes(activeDetailMod.sizeBytes)}")
                            }
                        }
                    )
                    if (activeDetailMod.targetInfo.isNotBlank()) {
                        Text("目标路径：${activeDetailMod.targetInfo}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (activeDetailMod.description.isNotBlank()) {
                        Text(activeDetailMod.description, style = MaterialTheme.typography.bodySmall)
                    }
                    if (activeDetailMod.notes.isNotBlank()) {
                        Text("更新说明：${activeDetailMod.notes}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "角色表情回应 (${detailMod.reactionTotal})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                    EmoteReactionBar(mod = detailMod, controller = controller)
                }
            },
            dismissButton = {
                TextButton(onClick = { controller.workshopDetailMod = null }) {
                    Text("关闭")
                }
            },
            confirmButton = {
                if (activeDetailMod.androidInstallable) {
                    Button(
                        onClick = {
                            controller.workshopDetailMod = null
                            controller.pendingWorkshopPromptMod = activeDetailMod
                        },
                        enabled = !controller.modTaskBusy && !controller.busy,
                    ) {
                        Text(
                            when {
                                detailHasUpdate -> "更新"
                                switchingVersion -> "切换版本"
                                detailIsInstalled -> "重新安装"
                                else -> "下载并安装"
                            }
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            val url = detailMod.webDetailUrl()
                            controller.workshopDetailMod = null
                            controller.openExternalBrowser(url)
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("网页查看")
                    }
                }
            },
        )
    }

    // Install / Update confirmation dialog
    val promptMod = controller.pendingWorkshopPromptMod
    if (promptMod != null) {
        val promptInstalled = controller.findInstalledWorkshopMod(promptMod)
        val promptHasUpdate = controller.hasWorkshopModUpdate(promptMod)
        AlertDialog(
            onDismissRequest = { controller.pendingWorkshopPromptMod = null },
            title = {
                Text(if (promptHasUpdate) "确认更新「${promptMod.name}」" else "确认安装「${promptMod.name}」")
            },
            text = {
                Text(
                    when {
                        promptMod.isPluginMod() -> {
                            val verHint = if (promptHasUpdate && promptInstalled != null) {
                                val oldVer = if (promptInstalled.version.isNotBlank()) "v${promptInstalled.version}" else "旧版"
                                "检测到新版本（$oldVer -> v${promptMod.version}）。"
                            } else ""
                            "${verHint}将下载并通过 SHA-256 与安全白名单校验，自动写入目标渠道 xingshu/plugins/ 独立目录（需安装星枢官方插件 Mod 核心框架并重启游戏生效）；安装前请先彻底退出游戏，随时可在「模组」页一键卸载。"
                        }
                        promptMod.isBundleMod() -> {
                            val verHint = if (promptMod.versionTitle.isNotBlank()) "（${promptMod.versionTitle}）" else ""
                            "将下载并通过 SHA-256 校验$verHint，先自动备份游戏原版资源，再原位写入模型/动画与立绘文件；安装前请先彻底退出游戏，随时可在「模组」页一键卸载并无损还原原版。"
                        }
                        promptHasUpdate && promptInstalled != null -> {
                            val oldVer = if (promptInstalled.version.isNotBlank()) "v${promptInstalled.version}" else "旧版"
                            "检测到工坊新版本（$oldVer -> v${promptMod.version}）。将下载并通过 SHA-256 校验后覆盖更新目标渠道 modimg/ 目录；可随时在「模组」页一键卸载。"
                        }
                        promptMod.isXspkgModule() ->
                            "将下载并校验 SHA-256 后写入目标渠道 xingshu/plugins/ 目录（需在「模组」页安装星枢官方插件 Mod 后生效）。"
                        else ->
                            "将下载并解压资源写入目标渠道游戏目录；可随时在「模组」页一键卸载。"
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { controller.pendingWorkshopPromptMod = null }) {
                    Text("取消")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.pendingWorkshopPromptMod = null
                        controller.downloadAndInstallWorkshopMod(promptMod)
                    },
                ) {
                    Text(if (promptHasUpdate) "确认更新" else "确认安装")
                }
            },
        )
    }

    // Emote Picker Bottom Sheet
    val pickerMod = controller.emotePickerMod
    if (pickerMod != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { controller.emotePickerMod = null },
            sheetState = sheetState,
        ) {
            EmotePickerSheetContent(
                mod = pickerMod,
                controller = controller,
                onPick = { emoteId, action ->
                    controller.toggleModReaction(pickerMod, emoteId, action)
                    if (action == "clear") {
                        controller.emotePickerMod = null
                    }
                },
                onClose = { controller.emotePickerMod = null },
            )
        }
    }

    // XingShu Platform Account Login / Register Dialog
    if (controller.showPlatformLoginDialog) {
        PlatformLoginDialog(controller = controller)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmoteReactionBar(
    mod: AndroidWorkshopClient.WorkshopMod,
    controller: AppController,
) {
    val viewerEmoteIds = controller.platformUserReactions[mod.id].orEmpty()
    val busy = controller.reactionBusyModId == mod.id
    val items = mod.reactions

    val addButton: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.52f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = !busy) {
                    controller.emotePickerMod = mod
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = "加表情",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    val renderPill: @Composable (PlatformAccountClient.ReactionEntry) -> Unit = { entry ->
        val selected = entry.emoteId in viewerEmoteIds
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                width = 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = !busy) {
                    controller.toggleModReaction(mod, entry.emoteId, "toggle")
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                EmoteStickerView(
                    emoteId = entry.emoteId,
                    contentDescription = GameEmoteCatalog.displayName(entry.emoteId),
                    size = 24.dp,
                    cornerRadius = 6.dp,
                    controller = controller,
                )
                Text(
                    text = entry.count.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    if (items.size <= 4) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.forEach { renderPill(it) }
            addButton()
        }
        return
    }

    // Cap reactions list to 3 rows (~118.dp) with vertical scrolling matching Desktop Hub,
    // and keep "+ 加表情" always reachable directly below.
    val pillsScroll = rememberScrollState()
    val thumbColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    val fadeSurface = MaterialTheme.colorScheme.surface
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 118.dp)
                .drawWithContent {
                    drawContent()
                    val maxVal = pillsScroll.maxValue
                    if (maxVal > 0 && size.height > 12f) {
                        val totalH = size.height + maxVal.toFloat()
                        val thumbH = (size.height * (size.height / totalH)).coerceIn(22f, size.height * 0.7f)
                        val progress = (pillsScroll.value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                        val thumbY = progress * (size.height - thumbH)
                        val barW = 3.dp.toPx()
                        drawRoundRect(
                            color = thumbColor,
                            topLeft = Offset(size.width - barW, thumbY),
                            size = Size(barW, thumbH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                        )
                    }
                },
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(pillsScroll)
                    .padding(end = if (pillsScroll.maxValue > 0) 8.dp else 0.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.forEach { renderPill(it) }
            }
            if (pillsScroll.canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(16.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, fadeSurface.copy(alpha = 0.88f)),
                            ),
                        ),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            addButton()
            if (pillsScroll.maxValue > 0) {
                Text(
                    text = "共 ${items.size} 种表情 · 可上下滑动",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmotePickerSheetContent(
    mod: AndroidWorkshopClient.WorkshopMod,
    controller: AppController,
    onPick: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    var selectedGroupId by remember { mutableStateOf("featured") }
    val viewerEmoteIds = controller.platformUserReactions[mod.id].orEmpty()
    val busy = controller.reactionBusyModId == mod.id
    val displayEmotes = remember(selectedGroupId) {
        if (selectedGroupId == "featured") {
            GameEmoteCatalog.FEATURED
        } else {
            GameEmoteCatalog.GROUPS.firstOrNull { it.id == selectedGroupId }?.emotes ?: emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("添加角色表情", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    text = if (viewerEmoteIds.isNotEmpty()) {
                        "${mod.name} · 已添加 ${viewerEmoteIds.size} 个（可连续多选）"
                    } else {
                        "${mod.name} · 支持免登录连续添加多个表情"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (viewerEmoteIds.isNotEmpty()) {
                    TextButton(enabled = !busy, onClick = { onPick("", "clear") }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("清空")
                    }
                }
                TextButton(onClick = onClose) {
                    Text("完成")
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "featured") {
                FilterChip(
                    selected = selectedGroupId == "featured",
                    onClick = { selectedGroupId = "featured" },
                    label = { Text("常用推荐", maxLines = 1, softWrap = false) },
                )
            }
            items(GameEmoteCatalog.GROUPS, key = { it.id }) { group ->
                FilterChip(
                    selected = selectedGroupId == group.id,
                    onClick = { selectedGroupId = group.id },
                    label = { Text(group.name, maxLines = 1, softWrap = false) },
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            gridItems(displayEmotes, key = { it.id }) { emote ->
                val isSelected = emote.id in viewerEmoteIds
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !busy) { onPick(emote.id, "toggle") },
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        EmoteStickerView(
                            emoteId = emote.id,
                            contentDescription = emote.name,
                            size = 46.dp,
                            cornerRadius = 8.dp,
                            controller = controller,
                        )
                        Text(
                            text = if (emote.animated) "${emote.name.replace("（动态）", "")}·动" else emote.name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun PlatformLoginDialog(controller: AppController) {
    var modeTab by remember { mutableStateOf(0) } // 0=login, 1=register
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {
            if (!controller.platformAuthBusy) {
                controller.showPlatformLoginDialog = false
                controller.pendingReactionAfterLogin = null
            }
        },
        title = { Text("星枢平台账号") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "登录或注册星枢平台账号后，可将表情表态与收藏跨设备同步（未登录也可免登录直接为模组加表情）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TabRow(selectedTabIndex = modeTab) {
                    Tab(selected = modeTab == 0, onClick = { modeTab = 0 }, text = { Text("登录") })
                    Tab(selected = modeTab == 1, onClick = { modeTab = 1 }, text = { Text("注册") })
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("用户名") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (modeTab == 1) {
                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it },
                        label = { Text("昵称（选填）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (controller.platformAuthError.isNotBlank()) {
                    Text(
                        text = controller.platformAuthError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !controller.platformAuthBusy,
                onClick = {
                    controller.showPlatformLoginDialog = false
                    controller.pendingReactionAfterLogin = null
                },
            ) {
                Text("取消")
            }
        },
        confirmButton = {
            Button(
                enabled = !controller.platformAuthBusy,
                onClick = {
                    if (modeTab == 0) {
                        controller.platformLogin(username, password)
                    } else {
                        controller.platformRegister(username, password, displayName)
                    }
                },
            ) {
                if (controller.platformAuthBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(if (modeTab == 0) "登录" else "注册并登录")
            }
        },
    )
}

@Composable
private fun EmoteStickerView(
    emoteId: String,
    contentDescription: String,
    size: Dp,
    cornerRadius: Dp,
    controller: AppController,
) {
    LaunchedEffect(emoteId) {
        controller.requestEmoteBitmap(emoteId)
    }
    val meta = remember(emoteId) { GameEmoteCatalog.findById(emoteId) }
    val emoteFile = controller.emoteFiles[emoteId]
    val fallbackBmp = controller.emoteBitmaps[emoteId]
    val shouldAnimate = Build.VERSION.SDK_INT >= 28 && (meta?.animated == true) && emoteFile != null

    val animDrawable by produceState<Drawable?>(initialValue = null, key1 = emoteId, key2 = emoteFile, key3 = shouldAnimate) {
        value = if (!shouldAnimate || emoteFile == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    val src = ImageDecoder.createSource(emoteFile)
                    ImageDecoder.decodeDrawable(src) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    if (Build.VERSION.SDK_INT >= 28 && animDrawable is AnimatedImageDrawable) {
        val anim = animDrawable as AnimatedImageDrawable
        DisposableEffect(anim) {
            anim.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
            anim.start()
            onDispose {
                try { anim.stop() } catch (_: Exception) { }
            }
        }
        AndroidView(
            factory = { ctx ->
                ImageView(ctx).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    adjustViewBounds = true
                    setImageDrawable(anim)
                }
            },
            update = { iv ->
                if (iv.drawable !== anim) {
                    iv.setImageDrawable(anim)
                }
                if (!anim.isRunning) {
                    anim.start()
                }
            },
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius)),
        )
    } else if (fallbackBmp != null) {
        Image(
            bitmap = fallbackBmp,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius)),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Mood,
                contentDescription = contentDescription,
                modifier = Modifier.size((size.value * 0.72f).dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BadgeChip(label: String, highlighted: Boolean = false) {
    Surface(
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkshopModCard(
    mod: AndroidWorkshopClient.WorkshopMod,
    controller: AppController,
    cacheDir: File,
    modifier: Modifier = Modifier,
) {
    val previewUrl = mod.previewUrl
    LaunchedEffect(previewUrl) {
        if (previewUrl.isNotBlank()) {
            controller.requestWorkshopThumbnail(previewUrl)
        }
    }
    val thumb = if (previewUrl.isNotBlank()) controller.thumbnails[previewUrl] else null
    val installedList = controller.installedMods.toList()
    val installedEntry = remember(mod.id, mod.fileName, installedList) {
        controller.findInstalledWorkshopMod(mod)
    }
    val isInstalled = installedEntry != null ||
        (mod.isXspkgModule() && controller.officialModuleStates.containsKey(mod.id))
    val hasUpdate = remember(mod.id, mod.version, mod.sha256, mod.androidInstallable, installedEntry) {
        installedEntry != null &&
            mod.androidInstallable &&
            AndroidWorkshopClient.hasModUpdate(
                installedEntry.version,
                installedEntry.sha256,
                mod.version,
                mod.sha256,
                installedEntry.isXspkgModule() || mod.isXspkgModule(),
            )
    }
    val isCached = remember(mod.sha256, mod.sizeBytes, controller.cacheBytes) {
        mod.androidInstallable &&
            mod.sha256.isNotBlank() &&
            PayloadDownloadManager.getCachedIfValid(cacheDir, mod.sha256, mod.sizeBytes) != null
    }
    val progress = controller.modProgress
    val isDownloading = progress.modId == mod.id

    OutlinedCard(
        onClick = { controller.workshopDetailMod = mod },
        modifier = modifier,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        ),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(64.dp),
                ) {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb,
                            contentDescription = mod.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (mod.isXspkgModule()) Icons.Rounded.AutoFixHigh else Icons.Rounded.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = mod.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(mod.author.ifEmpty { "星枢社区" })
                            if (mod.version.isNotBlank()) append(" · v${mod.version}")
                            append(" · ${mod.downloads} 次下载")
                            if (mod.sizeBytes > 0L) append(" · ${PayloadDownloadManager.formatBytes(mod.sizeBytes)}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (mod.categoryLabel.isNotBlank()) {
                    BadgeChip(mod.categoryLabel)
                }
                BadgeChip(
                    if (mod.androidInstallable) mod.platformLabel.ifEmpty { "手机端 (PE)" }
                    else "仅 PC 端"
                )
                if (hasUpdate) {
                    BadgeChip("有更新", highlighted = true)
                } else if (isInstalled) {
                    BadgeChip("已安装")
                } else if (isCached) {
                    BadgeChip("已缓存")
                }
            }

            if (mod.description.isNotBlank()) {
                Text(
                    text = mod.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            EmoteReactionBar(mod = mod, controller = controller)

            if (isDownloading) {
                val frac = if (progress.total > 0L) (progress.received.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) else 0f
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${progress.stage} (${PayloadDownloadManager.formatBytes(progress.received)} / ${PayloadDownloadManager.formatBytes(progress.total)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (progress.total > 0L) {
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { controller.workshopDetailMod = mod },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("详情")
                }
                if (mod.androidInstallable) {
                    Button(
                        onClick = { controller.pendingWorkshopPromptMod = mod },
                        enabled = !controller.modTaskBusy && !controller.busy,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(
                            imageVector = if (hasUpdate) Icons.Rounded.SystemUpdateAlt else Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            when {
                                hasUpdate -> "更新"
                                isInstalled -> "重新安装"
                                else -> "下载并安装"
                            }
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = { controller.openExternalBrowser(mod.webDetailUrl()) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("网页查看")
                    }
                }
            }
        }
    }
}
