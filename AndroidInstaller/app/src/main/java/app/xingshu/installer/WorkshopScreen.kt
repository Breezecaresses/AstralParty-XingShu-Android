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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun WorkshopScreen(
    controller: AppController,
    embedded: Boolean = false,
) {
    val xs = XsPalette
    val context = LocalContext.current
    val cacheDir = remember(context) { PayloadDownloadManager.cacheDir(context) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf("popular") }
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

    val filteredMods = remember(allMods, installedSnapshot, searchQuery, kindFilter, sortMode) {
        val q = searchQuery.trim().lowercase()
        val matched = allMods.filter { mod ->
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
        when (sortMode) {
            "android_first" -> matched.sortedWith(compareByDescending<AndroidWorkshopClient.WorkshopMod> { it.androidInstallable }.thenByDescending { it.downloads })
            else -> matched.sortedByDescending { it.downloads }
        }
    }

    val filters = remember(allMods.size, updatableCount, installableCount, communityCount, xspkgCount) {
        buildList {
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
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!embedded) {
            item {
                Spacer(modifier = Modifier.height(if (isTablet) 16.dp else 12.dp))
                XsPageHeader(
                    title = "模组工坊",
                    subtitle = buildString {
                        append("共 ${allMods.size} 项（手机可直装 $installableCount 项）")
                        if (controller.workshopLastSyncTime.isNotEmpty()) {
                            append(" · 同步于 ${controller.workshopLastSyncTime}")
                        }
                    },
                    trailing = {
                        IconButton(
                            onClick = { controller.refreshWorkshopAsync(userInitiated = true) },
                            enabled = !controller.workshopLoading,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新工坊", tint = xs.text2)
                        }
                    },
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = buildString {
                            append("共 ${allMods.size} 项 · 手机可直装 $installableCount 项")
                            if (controller.workshopLastSyncTime.isNotEmpty()) append(" · ${controller.workshopLastSyncTime}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            onClick = { sortMode = if (sortMode == "popular") "android_first" else "popular" },
                            shape = RoundedCornerShape(8.dp),
                            color = xs.tile,
                        ) {
                            Text(
                                text = if (sortMode == "popular") "按热门" else "手机优先",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = xs.tileFg,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            )
                        }
                        IconButton(
                            onClick = { controller.refreshWorkshopAsync(userInitiated = true) },
                            enabled = !controller.workshopLoading,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新工坊", tint = xs.text2, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Platform Account Status Bar (only in standalone mode; in unified Hub shell account lives in top bar)
        if (!embedded) item {
            val pUser = controller.platformUser
            XsCard(
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val avatarInitial = (pUser?.displayName?.ifEmpty { pUser.username } ?: "星").take(1)
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (pUser != null) xs.yellow else xs.tile),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = avatarInitial,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = if (pUser != null) xs.onYellow else xs.tileFg,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (pUser != null) {
                                "${pUser.displayName.ifEmpty { pUser.username }} · UID ${pUser.uid}"
                            } else {
                                "星枢平台账号 · 未登录"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = xs.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (pUser != null) "已登录 · 表情表态跨端同步" else "免登录即可加表情 · 登录后跨设备同步",
                            style = MaterialTheme.typography.labelSmall,
                            color = xs.text3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (pUser != null) {
                        XsButton(
                            text = "退出",
                            onClick = { controller.platformLogout() },
                            style = XsButtonStyle.Quiet,
                            leadingIcon = Icons.Rounded.Logout,
                            compact = true,
                        )
                    } else {
                        XsButton(
                            text = "登录",
                            onClick = {
                                controller.pendingReactionAfterLogin = null
                                controller.platformAuthError = ""
                                controller.showPlatformLoginDialog = true
                            },
                            style = XsButtonStyle.Outline,
                            leadingIcon = Icons.Rounded.Login,
                            compact = true,
                        )
                    }
                }
            }
        }

        // Outlined Search + Borderless Pink-Dot Filter Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                XsSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "搜索工坊 Mod 名称、作者、平台或说明…",
                )
                XsFilterStrip(
                    items = filters,
                    selectedKey = kindFilter,
                    onSelect = { controller.workshopKindFilter = it },
                )
                if (controller.workshopLoading) {
                    XsStepProgressBar(progress = null, onDark = false)
                }
                if (controller.workshopError.isNotEmpty() && allMods.isNotEmpty()) {
                    XsNoteBanner(
                        message = "同步提示：${controller.workshopError}",
                        tone = XsNoteTone.Error,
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = xs.primaryBg)
                        Text(
                            text = "正在实时同步星枢工坊目录…",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                }
            }
        } else if (controller.workshopError.isNotEmpty() && controller.workshopMods.isEmpty()) {
            item {
                XsNoteBanner(
                    title = "工坊加载失败",
                    message = controller.workshopError,
                    tone = XsNoteTone.Error,
                    actionLabel = "重新加载",
                    onAction = { controller.refreshWorkshopAsync(userInitiated = true) },
                )
            }
        } else if (filteredMods.isEmpty()) {
            item {
                XsCard {
                    Text(
                        text = "没有找到匹配的工坊模组条目。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = xs.text3,
                    )
                }
            }
        } else if (isTablet) {
            val pairedMods = filteredMods.chunked(2)
            items(pairedMods, key = { pair -> pair.joinToString("_") { "${it.id}_${it.versionId}" } }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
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

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    // Detail Dialog (legacy standalone only; embedded Hub mode pushes full-screen SubPage.WorkshopDetail)
    val detailMod = if (!embedded) controller.workshopDetailMod else null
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
        val switchingVersion = detailIsInstalled && !detailHasUpdate && detailInstalled != null &&
            activeDetailMod.sha256.isNotEmpty() &&
            detailInstalled.sha256.isNotEmpty() &&
            !detailInstalled.sha256.equals(activeDetailMod.sha256, ignoreCase = true)

        XsDialog(
            title = activeDetailMod.name,
            maxWidth = 640.dp,
            scrollable = false,
            onDismissRequest = { controller.workshopDetailMod = null },
            footer = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    XsButton(
                        text = "关闭",
                        onClick = { controller.workshopDetailMod = null },
                        style = XsButtonStyle.Quiet,
                        compact = true,
                    )
                    if (activeDetailMod.androidInstallable) {
                        XsButton(
                            text = when {
                                detailHasUpdate -> "更新"
                                switchingVersion -> "切换版本"
                                detailIsInstalled -> "重新安装"
                                else -> "下载并安装"
                            },
                            onClick = {
                                controller.workshopDetailMod = null
                                controller.pendingWorkshopPromptMod = activeDetailMod
                            },
                            enabled = !controller.modTaskBusy && !controller.busy,
                            style = XsButtonStyle.Primary,
                            leadingIcon = if (detailHasUpdate) Icons.Rounded.SystemUpdateAlt else Icons.Rounded.Download,
                            compact = true,
                        )
                    } else {
                        XsButton(
                            text = "网页查看",
                            onClick = {
                                val url = detailMod.webDetailUrl()
                                controller.workshopDetailMod = null
                                controller.openExternalBrowser(url)
                            },
                            style = XsButtonStyle.Primary,
                            leadingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            compact = true,
                        )
                    }
                }
            },
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.54f).dp.coerceIn(180.dp, 460.dp))
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "作者：${activeDetailMod.author} · v${activeDetailMod.version} · ${activeDetailMod.downloads} 次下载",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
                if (detailHasUpdate && detailInstalled != null) {
                    val oldVer = if (detailInstalled.version.isNotBlank()) "v${detailInstalled.version}" else "旧版"
                    XsNoteBanner(
                        message = "检测到新版本：当前已装 $oldVer → 最新 v${activeDetailMod.version}",
                        tone = XsNoteTone.Attention,
                    )
                }
                if (versionOpts.size > 1) {
                    Text(
                        text = "选择手机端版本方案",
                        style = MaterialTheme.typography.labelLarge,
                        color = xs.text,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        versionOpts.forEach { opt ->
                            val isSel = selectedOpt?.versionId == opt.versionId && selectedOpt?.sha256 == opt.sha256
                            val isInstThis = detailInstalled != null && detailInstalled.sha256.equals(opt.sha256, ignoreCase = true)
                            Surface(
                                onClick = { selectedOpt = opt },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSel) xs.tile else xs.surface,
                                border = BorderStroke(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) xs.pinkText else xs.line,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (isSel) XsDot(size = 6.dp, color = xs.pink)
                                    Text(
                                        text = buildString {
                                            append(opt.displayChipLabel())
                                            if (opt.sizeBytes > 0L) append(" · ${PayloadDownloadManager.formatBytes(opt.sizeBytes)}")
                                            if (isInstThis) append("（已装）")
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = xs.text,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = buildString {
                        append("适用：")
                        append(
                            if (activeDetailMod.androidInstallable) activeDetailMod.platformLabel.ifEmpty { "手机端 (PE)" }
                            else "仅 PC 端（请在电脑端星枢或网页工坊下载）"
                        )
                        if (activeDetailMod.sizeBytes > 0L) {
                            append(" · 体积：${PayloadDownloadManager.formatBytes(activeDetailMod.sizeBytes)}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text2,
                )
                if (activeDetailMod.targetInfo.isNotBlank()) {
                    Text(
                        text = "目标路径：${activeDetailMod.targetInfo}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = xs.text3,
                    )
                }
                if (activeDetailMod.description.isNotBlank()) {
                    Text(
                        text = activeDetailMod.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text2,
                    )
                }
                if (activeDetailMod.notes.isNotBlank()) {
                    Text(
                        text = "更新说明：${activeDetailMod.notes}",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                Text(
                    text = "角色表情回应 (${detailMod.reactionTotal})",
                    style = MaterialTheme.typography.labelLarge,
                    color = xs.text,
                )
                EmoteReactionBar(mod = detailMod, controller = controller)
            }
        }
    }

    // Install / Update Confirmation Dialog (when embedded, hosted globally by XingShuMobileApp)
    val promptMod = if (!embedded) controller.pendingWorkshopPromptMod else null
    if (promptMod != null) {
        val promptInstalled = controller.findInstalledWorkshopMod(promptMod)
        val promptHasUpdate = controller.hasWorkshopModUpdate(promptMod)
        XsDialog(
            title = if (promptHasUpdate) "确认更新「${promptMod.name}」" else "确认安装「${promptMod.name}」",
            onDismissRequest = { controller.pendingWorkshopPromptMod = null },
            footer = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    XsButton(
                        text = "取消",
                        onClick = { controller.pendingWorkshopPromptMod = null },
                        style = XsButtonStyle.Quiet,
                        compact = true,
                    )
                    XsButton(
                        text = if (promptHasUpdate) "确认更新" else "确认安装",
                        onClick = {
                            controller.pendingWorkshopPromptMod = null
                            controller.downloadAndInstallWorkshopMod(promptMod)
                        },
                        style = XsButtonStyle.Primary,
                        compact = true,
                    )
                }
            },
        ) {
            if (promptMod.isPluginMod()) {
                XsNoteBanner(
                    title = "含可执行 C# 代码插件",
                    message = "该模组包含游戏内托管代码，仅在信任作者与来源时安装；安装前请先彻底退出游戏。",
                    tone = XsNoteTone.Attention,
                )
            }
            Text(
                text = when {
                    promptMod.isPluginMod() -> {
                        val verHint = if (promptHasUpdate && promptInstalled != null) {
                            val oldVer = if (promptInstalled.version.isNotBlank()) "v${promptInstalled.version}" else "旧版"
                            "检测到新版本（$oldVer → v${promptMod.version}）。"
                        } else ""
                        "${verHint}将下载并通过 SHA-256 与安全白名单校验，自动写入目标渠道 xingshu/plugins/ 独立目录（需安装星枢官方插件 Mod 核心框架并重启游戏生效）；随时可在「模组」页一键卸载。"
                    }
                    promptMod.isBundleMod() -> {
                        val verHint = if (promptMod.versionTitle.isNotBlank()) "（${promptMod.versionTitle}）" else ""
                        "将下载并通过 SHA-256 校验$verHint，先自动备份游戏原版资源，再原位写入模型/动画与立绘文件；安装前请先彻底退出游戏，随时可在「模组」页一键卸载并无损还原原版。"
                    }
                    promptHasUpdate && promptInstalled != null -> {
                        val oldVer = if (promptInstalled.version.isNotBlank()) "v${promptInstalled.version}" else "旧版"
                        "检测到工坊新版本（$oldVer → v${promptMod.version}）。将下载并通过 SHA-256 校验后覆盖更新目标渠道 modimg/ 目录；可随时在「模组」页一键卸载。"
                    }
                    promptMod.isXspkgModule() ->
                        "将下载并校验 SHA-256 后写入目标渠道 xingshu/plugins/ 目录（需在「模组」页安装星枢官方插件 Mod 后生效）。"
                    else ->
                        "将下载并解压资源写入目标渠道游戏目录；可随时在「模组」页一键卸载。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = xs.text2,
            )
        }
    }

    // Emote Picker Bottom Sheet (when embedded, hosted globally by XingShuMobileApp)
    val pickerMod = if (!embedded) controller.emotePickerMod else null
    if (pickerMod != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { controller.emotePickerMod = null },
            sheetState = sheetState,
            containerColor = xs.surface,
            contentColor = xs.text,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            tonalElevation = 0.dp,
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
    if (!embedded && controller.showPlatformLoginDialog) {
        PlatformLoginDialog(controller = controller)
    }
}

/**
 * Desktop/Web-aligned Reaction Strip (.xsd-emote):
 * Squared r=10..12dp tiles on --xs-tile, 1.5dp pinkText active border,
 * strictly preserving the 3-row (~118.dp) scroll cap, right-edge scrollbar thumb,
 * bottom fade scrim, and pinned "+ 加表情" button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmoteReactionBar(
    mod: AndroidWorkshopClient.WorkshopMod,
    controller: AppController,
) {
    val xs = XsPalette
    val viewerEmoteIds = controller.platformUserReactions[mod.id].orEmpty()
    val busy = controller.reactionBusyModId == mod.id
    val items = mod.reactions

    val addButton: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = xs.surface,
            border = BorderStroke(1.2.dp, xs.outline),
            shadowElevation = 0.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = !busy) {
                    controller.emotePickerMod = mod
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = xs.text)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = xs.text2,
                    )
                }
                Text(
                    text = "加表情",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = xs.text2,
                )
            }
        }
    }

    val renderPill: @Composable (PlatformAccountClient.ReactionEntry) -> Unit = { entry ->
        val selected = entry.emoteId in viewerEmoteIds
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = xs.tile,
            border = BorderStroke(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) xs.pinkText else xs.line,
            ),
            shadowElevation = 0.dp,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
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
                    color = if (selected) xs.pinkText else xs.text,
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

    val pillsScroll = rememberScrollState()
    val thumbColor = xs.outline.copy(alpha = 0.65f)
    val fadeSurface = xs.surface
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
                                colors = listOf(Color.Transparent, fadeSurface.copy(alpha = 0.90f)),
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
                    color = xs.text3,
                )
            }
        }
    }
}

@Composable
internal fun EmotePickerSheetContent(
    mod: AndroidWorkshopClient.WorkshopMod,
    controller: AppController,
    onPick: (String, String) -> Unit,
    onClose: () -> Unit,
) {
    val xs = XsPalette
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
    val groupItems = remember {
        listOf("featured" to "常用推荐") + GameEmoteCatalog.GROUPS.map { it.id to it.name }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "添加角色表情",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                    color = xs.text,
                )
                Text(
                    text = if (viewerEmoteIds.isNotEmpty()) {
                        "${mod.name} · 已添加 ${viewerEmoteIds.size} 个（可连续多选）"
                    } else {
                        "${mod.name} · 支持免登录连续添加多个表情"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (viewerEmoteIds.isNotEmpty()) {
                    XsButton(
                        text = "清空",
                        onClick = { onPick("", "clear") },
                        enabled = !busy,
                        style = XsButtonStyle.Quiet,
                        leadingIcon = Icons.Rounded.DeleteOutline,
                        compact = true,
                    )
                }
                XsButton(
                    text = "完成",
                    onClick = onClose,
                    style = XsButtonStyle.Primary,
                    compact = true,
                )
            }
        }

        XsFilterStrip(
            items = groupItems,
            selectedKey = selectedGroupId,
            onSelect = { selectedGroupId = it },
        )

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
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) xs.tile else xs.bg,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) xs.pinkText else xs.line,
                    ),
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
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
                            color = if (isSelected) xs.pinkText else xs.text2,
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
internal fun PlatformLoginDialog(controller: AppController) {
    val xs = XsPalette
    var modeTab by remember { mutableStateOf(0) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = xs.outlineStrong,
        unfocusedBorderColor = xs.outline,
        focusedTextColor = xs.text,
        unfocusedTextColor = xs.text,
        focusedLabelColor = xs.text2,
        unfocusedLabelColor = xs.text3,
        cursorColor = xs.pink,
    )

    XsDialog(
        title = "星枢平台账号",
        onDismissRequest = {
            if (!controller.platformAuthBusy) {
                controller.showPlatformLoginDialog = false
                controller.pendingReactionAfterLogin = null
            }
        },
        footer = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                XsButton(
                    text = "取消",
                    onClick = {
                        controller.showPlatformLoginDialog = false
                        controller.pendingReactionAfterLogin = null
                    },
                    enabled = !controller.platformAuthBusy,
                    style = XsButtonStyle.Quiet,
                    compact = true,
                )
                XsButton(
                    text = if (modeTab == 0) "登录" else "注册并登录",
                    onClick = {
                        if (modeTab == 0) {
                            controller.platformLogin(username, password)
                        } else {
                            controller.platformRegister(username, password, displayName)
                        }
                    },
                    enabled = !controller.platformAuthBusy,
                    loading = controller.platformAuthBusy,
                    style = XsButtonStyle.Primary,
                    compact = true,
                )
            }
        },
    ) {
        Text(
            text = "登录或注册星枢平台账号后，可将表情表态与收藏跨设备同步（未登录也可免登录直接为模组加表情）。",
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
        )
        XsSegmentedControl(
            items = listOf("登录", "注册"),
            selectedIndex = modeTab,
            onSelect = { modeTab = it },
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("用户名") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = tfColors,
            modifier = Modifier.fillMaxWidth(),
        )
        if (modeTab == 1) {
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("昵称（选填）") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = tfColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("密码") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = tfColors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        if (controller.platformAuthError.isNotBlank()) {
            XsNoteBanner(
                message = controller.platformAuthError,
                tone = XsNoteTone.Error,
            )
        }
    }
}

@Composable
private fun EmoteStickerView(
    emoteId: String,
    contentDescription: String,
    size: Dp,
    cornerRadius: Dp,
    controller: AppController,
) {
    val xs = XsPalette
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
                .background(xs.bg, RoundedCornerShape(cornerRadius)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Mood,
                contentDescription = contentDescription,
                modifier = Modifier.size((size.value * 0.72f).dp),
                tint = xs.text3,
            )
        }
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
    val xs = XsPalette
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
            PayloadDownloadManager.hasCachedFile(cacheDir, mod.sha256, mod.sizeBytes)
    }
    val progress = controller.modProgress
    val isDownloading = progress.modId == mod.id

    XsCard(
        modifier = modifier,
        onClick = {
            controller.workshopDetailMod = mod
            controller.openSubPage(SubPage.WorkshopDetail(mod.id))
        },
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isInstalled) xs.raised else xs.tile),
                contentAlignment = Alignment.Center,
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb,
                        contentDescription = mod.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    // Desktop Hub serif monogram fallback (.xs-glyph-char)
                    Text(
                        text = mod.name.trim().take(1).ifEmpty { "星" },
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Black,
                        ),
                        color = if (isInstalled) xs.yellow else xs.tileFg,
                    )
                }
                if (hasUpdate) {
                    XsCornerMark(
                        modifier = Modifier.align(Alignment.TopEnd),
                        size = 13.dp,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = mod.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = xs.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(mod.author.ifEmpty { "星枢社区" })
                        if (mod.version.isNotBlank()) append(" · v${mod.version}")
                        append(" · ${mod.downloads} 下载")
                        if (mod.sizeBytes > 0L) append(" · ${PayloadDownloadManager.formatBytes(mod.sizeBytes)}")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = xs.text3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (mod.categoryLabel.isNotBlank()) {
                XsTag(
                    text = mod.categoryLabel,
                    tone = workshopCategoryTagTone(mod.category, mod.categoryLabel),
                )
            }
            if (mod.isPluginMod()) {
                XsTag("含代码", tone = XsTagTone.Attention)
            }
            XsTag(
                text = if (mod.androidInstallable) mod.platformLabel.ifEmpty { "手机端 (PE)" } else "仅 PC 端",
                tone = XsTagTone.Plain,
            )
            if (hasUpdate) {
                XsTag("有更新", tone = XsTagTone.Attention)
            } else if (isInstalled) {
                XsTag("已安装", tone = XsTagTone.Ok)
            } else if (isCached) {
                XsTag("已缓存", tone = XsTagTone.Plain)
            }
        }

        if (mod.description.isNotBlank()) {
            Text(
                text = mod.description,
                style = MaterialTheme.typography.bodySmall,
                color = xs.text2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        EmoteReactionBar(mod = mod, controller = controller)

        if (isDownloading) {
            val frac = if (progress.total > 0L) (progress.received.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) else null
            val pctText = frac?.let { "${(it * 100f).toInt()}%" } ?: ""
            val speedText = if (progress.speed > 0L) " · ${PayloadDownloadManager.formatBytes(progress.speed)}/s" else ""
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = buildString {
                        append(progress.stage)
                        if (progress.total > 0L) {
                            append(" (${PayloadDownloadManager.formatBytes(progress.received)} / ${PayloadDownloadManager.formatBytes(progress.total)}")
                            if (pctText.isNotEmpty()) append(" · $pctText")
                            append(")")
                        }
                        append(speedText)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = xs.text2,
                )
                XsStepProgressBar(progress = frac, onDark = false)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            XsButton(
                text = "详情",
                onClick = {
                    controller.workshopDetailMod = mod
                    controller.openSubPage(SubPage.WorkshopDetail(mod.id))
                },
                style = XsButtonStyle.Outline,
                compact = true,
            )
            if (mod.androidInstallable) {
                XsButton(
                    text = when {
                        isDownloading -> "进行中…"
                        hasUpdate -> "更新"
                        isInstalled -> "重新安装"
                        isCached -> "本地秒装"
                        else -> "下载并安装"
                    },
                    onClick = { controller.pendingWorkshopPromptMod = mod },
                    enabled = !controller.modTaskBusy && !controller.busy,
                    loading = isDownloading,
                    style = if (hasUpdate) XsButtonStyle.Launch else XsButtonStyle.Primary,
                    leadingIcon = if (hasUpdate) Icons.Rounded.SystemUpdateAlt else Icons.Rounded.Download,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            } else {
                XsButton(
                    text = "网页查看",
                    onClick = { controller.openExternalBrowser(mod.webDetailUrl()) },
                    style = XsButtonStyle.Quiet,
                    leadingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
