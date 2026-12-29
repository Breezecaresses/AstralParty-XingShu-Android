package app.xingshu.installer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun XingShuMobileApp(controller: AppController) {
    XingShuTheme(
        themeId = controller.themeId,
        customHex = controller.customThemeHex,
        brightnessMode = controller.brightnessMode,
    ) {
        val xs = XsPalette
        val snackbarHostState = remember { SnackbarHostState() }
        val currentSnack = controller.snackbarMessage
        val currentSnackAction = controller.snackbarAction
        LaunchedEffect(currentSnack, currentSnackAction) {
            if (currentSnack != null) {
                val result = snackbarHostState.showSnackbar(
                    message = currentSnack,
                    actionLabel = currentSnackAction?.label,
                    duration = if (currentSnackAction == null) SnackbarDuration.Short else SnackbarDuration.Long,
                )
                controller.consumeSnackbar()
                if (result == SnackbarResult.ActionPerformed) currentSnackAction?.onAction?.invoke()
            }
        }

        val hasWallpaper = controller.wallpaperBitmap != null
        val config = LocalConfiguration.current
        val isTablet = config.screenWidthDp >= 600
        val isExpandedRail = config.screenWidthDp >= 780

        val onSelectTab: (NavTab) -> Unit = { tab ->
            controller.activeTab = tab
            if (tab == NavTab.WORKSHOP) {
                controller.refreshWorkshopIfStale(5_000L)
            } else if (tab == NavTab.CUSTOMIZE) {
                controller.refreshCustomizeStateAsync()
            }
        }

        val snackbarHost: @Composable () -> Unit = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = xs.raised,
                    contentColor = xs.onRaised,
                    actionColor = xs.yellow,
                    shape = RoundedCornerShape(14.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(xs.bg),
        ) {
            // Desktop Hub-aligned paper/night veil over optional user background image
            controller.wallpaperBitmap?.let { wall ->
                Image(
                    bitmap = wall,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                val veilAlpha = (1f - controller.wallpaperAlpha).coerceIn(0.68f, 0.94f)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(xs.bg.copy(alpha = veilAlpha)),
                )
            }

            if (isTablet) {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentColor = xs.text,
                    snackbarHost = snackbarHost,
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        XingShuTabletSideRail(
                            controller = controller,
                            expanded = isExpandedRail,
                            hasWallpaper = hasWallpaper,
                            onSelect = onSelectTab,
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 1160.dp)
                                    .fillMaxSize(),
                            ) {
                                ActiveScreenHost(controller = controller, onSelectTab = onSelectTab)
                            }
                        }
                    }
                }
            } else {
                Scaffold(
                    containerColor = Color.Transparent,
                    contentColor = xs.text,
                    snackbarHost = snackbarHost,
                    topBar = {
                        XingShuMobileTopBar(
                            controller = controller,
                            hasWallpaper = hasWallpaper,
                        )
                    },
                    bottomBar = {
                        XingShuBottomNavBar(
                            activeTab = controller.activeTab,
                            hasWallpaper = hasWallpaper,
                            hasCoreUpdate = controller.hasCoreFrameworkUpdate(),
                            onSelect = onSelectTab,
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        ActiveScreenHost(controller = controller, onSelectTab = onSelectTab)
                    }
                }
            }

            if (controller.showOnboardingWizard) {
                OnboardingGuideOverlay(controller = controller)
            }
        }

        // 1. Privilege Authorization Modal: Root / Wireless Debugging / Shizuku
        if (controller.showConnectSheet) {
            if (isTablet) {
                Dialog(
                    onDismissRequest = { controller.showConnectSheet = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = xs.surface,
                        contentColor = xs.text,
                        border = BorderStroke(1.dp, xs.outline),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                            .widthIn(max = 840.dp)
                            .heightIn(max = (config.screenHeightDp * 0.92f).dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "本地文件访问授权",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = xs.text,
                                )
                                IconButton(onClick = { controller.showConnectSheet = false }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = xs.text2)
                                }
                            }
                            Text(
                                text = "纯启动原版游戏无需授权；管理 ${controller.officialModules.size} 项官方模组、安装核心插件或使用自定义功能时，可任选 Root / 无线调试 / Shizuku：",
                                style = MaterialTheme.typography.bodySmall,
                                color = xs.text3,
                            )
                            HorizontalDivider(thickness = 1.dp, color = xs.line)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    RootAuthCard(controller)
                                    ShizukuAuthCard(controller)
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    WirelessAdbAuthCard(controller)
                                }
                            }
                        }
                    }
                }
            } else {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { controller.showConnectSheet = false },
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
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "本地文件访问授权",
                            style = MaterialTheme.typography.headlineSmall,
                            color = xs.text,
                        )
                        Text(
                            text = "纯启动原版游戏无需授权；需要安装/卸载星枢核心插件、管理 ${controller.officialModules.size} 项官方模组或使用自定义功能时，请任选一种授权通道：",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                        RootAuthCard(controller)
                        WirelessAdbAuthCard(controller)
                        ShizukuAuthCard(controller)
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }
            }
        }

        // 2. Conflict Backup Confirm Dialog
        val conflict = controller.conflictPrompt
        if (conflict != null) {
            XsDialog(
                title = "检测到同定位资源冲突",
                onDismissRequest = { controller.conflictPrompt = null },
                footer = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        XsButton(
                            text = "暂不安装",
                            onClick = { controller.conflictPrompt = null },
                            style = XsButtonStyle.Quiet,
                            compact = true,
                        )
                        XsButton(
                            text = "备份冲突并安装",
                            onClick = {
                                controller.conflictPrompt = null
                                controller.installOrRestoreCorePlugin(restore = false, conflictHash = conflict.hash)
                            },
                            style = XsButtonStyle.Primary,
                            compact = true,
                        )
                    }
                },
            ) {
                Text(
                    text = "目标渠道目录存在其他同定位插件（如旧版 APX）或非本版缓存。继续后将自动按 SHA-256 备份原文件，清理冲突并安装「星枢官方插件 Mod」。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = xs.text2,
                )
                XsNoteBanner(
                    message = conflict.summary,
                    tone = XsNoteTone.Attention,
                )
            }
        }

        // 3. Manual Core Bundle Replace Confirm Dialog
        val manualPrompt = controller.manualCorePrompt
        if (manualPrompt != null) {
            XsDialog(
                title = "确认手动替换核心插件",
                onDismissRequest = { controller.dismissManualCorePrompt() },
                footer = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        XsButton(
                            text = "取消",
                            onClick = { controller.dismissManualCorePrompt() },
                            style = XsButtonStyle.Quiet,
                            compact = true,
                        )
                        XsButton(
                            text = "确认替换",
                            onClick = { controller.confirmManualCoreReplace() },
                            style = XsButtonStyle.Primary,
                            compact = true,
                        )
                    }
                },
            ) {
                Text(
                    text = "即将用本地选择的 UnityFS 核心文件替换目标游戏缓存，替换前会自动备份当前文件。如需恢复，请先安装星枢插件，再点击「还原原版」；不能安装时，请用游戏自带的功能修复资源。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = xs.text2,
                )
                Surface(
                    color = xs.tile,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "目标渠道：${manualPrompt.channelLabel}（${manualPrompt.packageName}）\n"
                            + "文件名：${manualPrompt.fileName}\n"
                            + "体积：${PayloadDownloadManager.formatBytes(manualPrompt.sizeBytes)}\n"
                            + "SHA-256：${manualPrompt.sha256.take(16)}…",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = xs.tileFg,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                XsNoteBanner(
                    message = "请确认游戏已彻底退出后再继续替换。",
                    tone = XsNoteTone.Attention,
                )
            }
        }

        // 4. App Self-Update Dialog
        val upd = controller.availableUpdate
        if (controller.showUpdateModal && upd != null) {
            val verText = runCatching { upd.version() }.getOrDefault("")
            val notesText = runCatching { upd.notes() }.getOrDefault("")
            XsDialog(
                title = "发现新版星枢 v$verText",
                onDismissRequest = { if (!controller.updateDownloading) controller.showUpdateModal = false },
                footer = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        XsButton(
                            text = "稍后再说",
                            onClick = { controller.showUpdateModal = false },
                            enabled = !controller.updateDownloading,
                            style = XsButtonStyle.Quiet,
                            compact = true,
                        )
                        XsButton(
                            text = if (controller.updateDownloading) "正在更新…" else "下载并安装",
                            onClick = { controller.downloadAvailableUpdate() },
                            enabled = !controller.updateDownloading && !controller.updateVerifying,
                            loading = controller.updateDownloading || controller.updateVerifying,
                            style = XsButtonStyle.Primary,
                            compact = true,
                        )
                    }
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsTag("v${BuildConfig.VERSION_NAME}", tone = XsTagTone.Plain)
                    Text("→", color = xs.text3)
                    XsTag("v$verText", tone = XsTagTone.Attention)
                }
                if (notesText.isNotBlank()) {
                    Text(
                        text = notesText.take(600),
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text2,
                    )
                }
                if (controller.updateDownloading || controller.updateVerifying) {
                    Text(
                        text = controller.updateStatusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text2,
                    )
                    XsStepProgressBar(
                        progress = if (controller.updateVerifying) null else (controller.updateProgressPct / 100f).coerceIn(0f, 1f),
                        onDark = false,
                    )
                }
            }
        }

        // 5. QQ Quick Login Dialog
        if (controller.pendingQqHandoff.isNotEmpty()) {
            val session = controller.boundSession
            val selectedTok = controller.detectedTokens.getOrNull(controller.selectedTokenIndex)
            val nativeTok = selectedTok?.takeIf { it.nativeSupported }
                ?: controller.detectedTokens.firstOrNull { it.nativeSupported }
            XsDialog(
                title = "QQ 快速绑定授权",
                onDismissRequest = { controller.dismissQqHandoff() },
                footer = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        if (session == null && nativeTok == null) {
                            if (controller.isPrivilegeReady()) {
                                XsButton(
                                    text = if (controller.authBusy) "扫描中…" else "扫描日志",
                                    onClick = { controller.scanChannelTokens() },
                                    enabled = !controller.authBusy,
                                    style = XsButtonStyle.Outline,
                                    compact = true,
                                )
                            } else {
                                XsButton(
                                    text = if (controller.packetCaptureRunning) "停止抓包" else "通用抓包",
                                    onClick = { controller.togglePacketCapture() },
                                    enabled = !controller.authBusy,
                                    style = XsButtonStyle.Outline,
                                    compact = true,
                                )
                            }
                        } else {
                            XsButton(
                                text = "取消",
                                onClick = { controller.dismissQqHandoff() },
                                style = XsButtonStyle.Quiet,
                                compact = true,
                            )
                        }

                        if (session != null) {
                            XsButton(
                                text = "确认绑定 QQ",
                                onClick = { controller.bindQqWithCurrentSession() },
                                enabled = !controller.authBusy,
                                style = XsButtonStyle.Primary,
                                compact = true,
                            )
                        } else if (nativeTok != null) {
                            XsButton(
                                text = "使用票据绑定 QQ",
                                onClick = {
                                    val idx = controller.detectedTokens.indexOf(nativeTok)
                                    if (idx >= 0) controller.selectedTokenIndex = idx
                                    controller.bindQqHandoffWithSelectedToken()
                                },
                                enabled = !controller.authBusy,
                                style = XsButtonStyle.Primary,
                                compact = true,
                            )
                        } else {
                            XsButton(
                                text = "去登录星枢",
                                onClick = {
                                    controller.activeTab = NavTab.SETTINGS
                                    controller.startWebLogin()
                                },
                                style = XsButtonStyle.Primary,
                                compact = true,
                            )
                        }
                    }
                },
            ) {
                Text(
                    text = "请求来源：${controller.pendingQqRequester}",
                    style = MaterialTheme.typography.labelLarge,
                    color = xs.text,
                )
                if (session != null) {
                    Text(
                        text = "当前星枢账号：${session.nick} (UID ${session.uid})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = xs.text2,
                    )
                    Text(
                        text = "确认后即可将当前账号绑定至 QQ。",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                } else if (nativeTok != null) {
                    XsNoteBanner(
                        title = "已识别渠道票据",
                        message = "${nativeTok.displaySummary()}\n点击下方按钮可直接用该渠道账号绑定 QQ 并同步登录星枢。",
                        tone = XsNoteTone.Neutral,
                    )
                } else {
                    if (controller.authStatusText.isNotBlank()) {
                        XsNoteBanner(message = controller.authStatusText, tone = XsNoteTone.Neutral)
                    }
                    if (controller.packetCaptureStatusText.isNotBlank()) {
                        XsNoteBanner(message = controller.packetCaptureStatusText, tone = XsNoteTone.Attention)
                    }
                    Text(
                        text = "可使用免 Root「通用抓包取票」（全机型适用），或扫描渠道日志 / 网页授权登录星枢。",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
            }
        }
    }
}

@Composable
private fun XingShuMobileTopBar(
    controller: AppController,
    hasWallpaper: Boolean,
) {
    val xs = XsPalette
    val privReady = controller.isPrivilegeReady()
    val channelName = controller.selectedChannel()?.label ?: "吉星派对"
    Surface(
        color = xs.bg.copy(alpha = if (hasWallpaper) 0.86f else 1f),
        contentColor = xs.text,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    XsBrandMark(
                        size = 28.dp,
                        tint = xs.text,
                        cutoutBg = xs.bg,
                    )
                    Text(
                        text = "星枢",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                        ),
                        color = xs.text,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(16.dp)
                            .background(xs.line),
                    )
                    Text(
                        text = channelName,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = xs.text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    onClick = { controller.showConnectSheet = true },
                    shape = RoundedCornerShape(10.dp),
                    color = if (privReady) xs.surface else xs.noteBg,
                    border = BorderStroke(1.dp, if (privReady) xs.line else xs.noteLine),
                    shadowElevation = 0.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        XsStatusSquare(ok = privReady, size = 16.dp)
                        Text(
                            text = controller.privilegeChipLabel(),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (privReady) xs.text else xs.noteFg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = xs.line)
        }
    }
}

@Composable
private fun ActiveScreenHost(
    controller: AppController,
    onSelectTab: (NavTab) -> Unit,
) {
    when (controller.activeTab) {
        NavTab.LAUNCH -> LoaderScreen(
            controller = controller,
            onOpenMods = { onSelectTab(NavTab.MODS) },
            onOpenCustomize = { onSelectTab(NavTab.CUSTOMIZE) },
        )
        NavTab.MODS -> ModsScreen(
            controller = controller,
            onOpenWorkshop = { onSelectTab(NavTab.WORKSHOP) },
        )
        NavTab.WORKSHOP -> WorkshopScreen(controller = controller)
        NavTab.CUSTOMIZE -> CustomizeScreen(controller = controller)
        NavTab.SETTINGS -> SettingsScreen(controller = controller)
    }
}

@Composable
private fun RootAuthCard(controller: AppController) {
    val xs = XsPalette
    val active = controller.useRoot && controller.rootConnected
    XsCard(
        containerColor = xs.bg,
        borderColor = if (active) xs.outlineStrong else xs.line,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            XsTileIcon(
                icon = Icons.Rounded.AdminPanelSettings,
                size = 36.dp,
                active = active,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Root 超级用户授权",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = "模拟器 / 已 Root 设备",
                    style = MaterialTheme.typography.labelSmall,
                    color = xs.text3,
                )
            }
            if (active) XsTag("已连接", tone = XsTagTone.Ok)
        }
        Text(
            text = when {
                active ->
                    "当前已获取 Root (su) 超级用户授权，可直接高速读写游戏目录。"
                controller.rootManagerLabel != null && !controller.rootBinaryDetected ->
                    "检测到已安装 ${controller.rootManagerLabel}（KernelSU/APatch 会在授权前隐藏 su）。点下方请求授权，或先在 ${controller.rootManagerLabel} →「超级用户」开启「星枢启动器」开关。"
                controller.rootBinaryDetected ->
                    "已检测到系统 su，点击下方按钮并允许超级用户授权即可完成连接。"
                else ->
                    "未探测到公开 su：若使用 KernelSU/Magisk 可点击尝试拉起授权；电脑模拟器也可在「设置 → 开启手机 Root 权限」后使用。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = xs.text2,
        )
        if (controller.rootStatusMessage.isNotBlank()) {
            XsNoteBanner(
                message = controller.rootStatusMessage,
                tone = if (controller.rootStatusError) XsNoteTone.Error else XsNoteTone.Neutral,
            )
        }
        if (controller.rootManagerPackage != null && !active) {
            XsButton(
                text = "打开 ${controller.rootManagerLabel ?: "Root 管理器"} 授权",
                onClick = { controller.openRootManager() },
                enabled = !controller.busy,
                style = XsButtonStyle.Outline,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        XsButton(
            text = when {
                controller.rootConnecting -> "正在请求 Root (su) 授权…"
                active -> "重新验证 Root 授权"
                else -> "请求 Root (su) 权限"
            },
            onClick = { controller.connectRoot() },
            enabled = !controller.busy && !controller.rootConnecting,
            loading = controller.rootConnecting,
            style = XsButtonStyle.Primary,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WirelessAdbAuthCard(controller: AppController) {
    val xs = XsPalette
    val active = !controller.useRoot && !controller.useShizuku && controller.adbConnected
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = xs.outlineStrong,
        unfocusedBorderColor = xs.outline,
        focusedTextColor = xs.text,
        unfocusedTextColor = xs.text,
        focusedLabelColor = xs.text2,
        unfocusedLabelColor = xs.text3,
        cursorColor = xs.pink,
    )
    XsCard(
        containerColor = xs.bg,
        borderColor = if (active) xs.outlineStrong else xs.line,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            XsTileIcon(
                icon = Icons.Rounded.Usb,
                size = 36.dp,
                active = active,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "本机无线调试",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = "免 Root · 推荐手机端",
                    style = MaterialTheme.typography.labelSmall,
                    color = xs.text3,
                )
            }
            XsButton(
                text = "开发者选项",
                onClick = { controller.openWirelessSettings() },
                style = XsButtonStyle.Outline,
                compact = true,
                leadingIcon = Icons.Rounded.Settings,
            )
        }
        Text(
            text = when {
                active -> "当前已连接本机无线调试 (${controller.connectedHost})。"
                controller.discoveredConnectPort >= 1024 -> "已自动探测到无线调试端口：${controller.discoveredConnectPort}"
                else -> "打开系统「开发者选项 → 无线调试」开关；首次配对建议使用分屏/小窗，避免切出配对码弹窗导致失效。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (active || controller.discoveredConnectPort >= 1024) xs.text else xs.text2,
        )
        if (controller.wirelessStatusMessage.isNotBlank()) {
            XsNoteBanner(
                message = controller.wirelessStatusMessage,
                tone = if (controller.wirelessStatusError) XsNoteTone.Error else XsNoteTone.Neutral,
            )
        }
        XsButton(
            text = "查看无线调试分屏配对图文教程",
            onClick = {
                controller.openOnboardingWizard(
                    step = OnboardingGuideStep.AUTHORIZE.index,
                    authMethod = AuthGuideMethod.WIRELESS_ADB.id,
                )
            },
            style = XsButtonStyle.Quiet,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = controller.connectionPortInput,
            onValueChange = { controller.connectionPortInput = it.filter(Char::isDigit).take(5) },
            label = { Text("无线调试连接端口（自动发现时可留空）") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = tfColors,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        XsButton(
            text = "连接本机无线调试",
            onClick = { controller.connectLocalAdb() },
            enabled = !controller.busy,
            style = XsButtonStyle.Primary,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
        HorizontalDivider(thickness = 1.dp, color = xs.line)
        Text(
            text = "首次配对（已配对过可跳过）",
            style = MaterialTheme.typography.labelMedium,
            color = xs.text3,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = controller.pairingPortInput,
                onValueChange = { controller.pairingPortInput = it.filter(Char::isDigit).take(5) },
                label = { Text("配对端口") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = tfColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = controller.pairingCodeInput,
                onValueChange = { controller.pairingCodeInput = it.filter(Char::isDigit).take(6) },
                label = { Text("6 位配对码") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = tfColors,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        XsButton(
            text = "配对并自动连接",
            onClick = { controller.pairAndConnectLocalAdb() },
            enabled = !controller.busy,
            style = XsButtonStyle.Outline,
            compact = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ShizukuAuthCard(controller: AppController) {
    val xs = XsPalette
    val active = controller.useShizuku && controller.remoteBinder != null
    XsCard(
        containerColor = xs.bg,
        borderColor = if (active) xs.outlineStrong else xs.line,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            XsTileIcon(
                icon = Icons.Rounded.Security,
                size = 36.dp,
                active = active,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Shizuku 服务授权",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = if (active && controller.shizukuModeLabel.isNotBlank()) controller.shizukuModeLabel else "后台特权服务",
                    style = MaterialTheme.typography.labelSmall,
                    color = xs.text3,
                )
            }
            if (active) XsTag("已连接", tone = XsTagTone.Ok)
        }
        Text(
            text = when {
                active ->
                    "Shizuku 特权服务已连接${if (controller.shizukuModeLabel.isNotBlank()) "（${controller.shizukuModeLabel}）" else ""}。"
                controller.shizukuBinderAlive ->
                    "已检测到后台 Shizuku 服务在线，点击下方按钮一键授权连接（兼容 HyperOS / Android 15–17 直连回退）。"
                else ->
                    "如果你已经在系统后台启动了 Shizuku，可直接一键绑定；小窗模式下若未弹出授权窗建议切回全屏操作。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = xs.text2,
        )
        if (controller.shizukuStatusMessage.isNotBlank()) {
            XsNoteBanner(
                message = controller.shizukuStatusMessage,
                tone = if (controller.shizukuStatusError) XsNoteTone.Error else XsNoteTone.Neutral,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            XsButton(
                text = when {
                    controller.bindingShizuku -> "正在连接…"
                    active -> "重新检查 Shizuku"
                    else -> "连接 Shizuku 服务"
                },
                onClick = { controller.connectShizuku() },
                enabled = !controller.busy && !controller.bindingShizuku,
                loading = controller.bindingShizuku,
                style = XsButtonStyle.Primary,
                compact = true,
                modifier = Modifier.weight(1f),
            )
            if (controller.shizukuInstalled && !active) {
                XsButton(
                    text = "打开 Shizuku",
                    onClick = { controller.openShizukuApp() },
                    enabled = !controller.busy,
                    style = XsButtonStyle.Outline,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun XingShuTabletSideRail(
    controller: AppController,
    expanded: Boolean,
    hasWallpaper: Boolean,
    onSelect: (NavTab) -> Unit,
) {
    val xs = XsPalette
    val haptic = LocalHapticFeedback.current
    val railWidth = if (expanded) 204.dp else 82.dp
    val privReady = controller.isPrivilegeReady()

    Row(modifier = Modifier.fillMaxHeight()) {
        Surface(
            color = xs.surface.copy(alpha = if (hasWallpaper) 0.90f else 1f),
            contentColor = xs.text,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Desktop Hub wordmark header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (expanded) 6.dp else 0.dp, vertical = 4.dp),
                ) {
                    XsBrandMark(
                        size = 32.dp,
                        tint = xs.text,
                        cutoutBg = xs.surface,
                    )
                    if (expanded) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "星枢",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.Black,
                                ),
                                color = xs.text,
                                maxLines = 1,
                            )
                            Text(
                                text = controller.selectedChannel()?.label ?: "吉星派对",
                                style = MaterialTheme.typography.labelSmall,
                                color = xs.text3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = xs.line)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    NavTab.entries.forEach { tab ->
                        val selected = tab == controller.activeTab
                        val icon = when (tab) {
                            NavTab.LAUNCH -> if (selected) Icons.Rounded.PlayCircle else Icons.Outlined.PlayCircle
                            NavTab.MODS -> if (selected) Icons.Rounded.GridView else Icons.Outlined.GridView
                            NavTab.WORKSHOP -> if (selected) Icons.Rounded.Explore else Icons.Outlined.Explore
                            NavTab.CUSTOMIZE -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
                            NavTab.SETTINGS -> if (selected) Icons.Rounded.Tune else Icons.Outlined.Tune
                        }
                        val bg = if (selected) xs.tile else Color.Transparent
                        val fg = if (selected) xs.text else xs.text3

                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(tab)
                            },
                            color = bg,
                            shape = RoundedCornerShape(10.dp),
                            shadowElevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                            ) {
                                if (expanded) {
                                    Box(
                                        modifier = Modifier.width(10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            XsDot(size = 8.dp, color = xs.pink)
                                        }
                                    }
                                }
                                Box {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) xs.text else xs.text3,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    if (!expanded && selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .offset(x = (-4).dp, y = (-3).dp),
                                        ) {
                                            XsDot(size = 6.dp, color = xs.pink)
                                        }
                                    }
                                    if (tab == NavTab.MODS && controller.hasCoreFrameworkUpdate()) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 4.dp, y = (-3).dp),
                                        ) {
                                            XsDot(size = 7.dp, color = xs.yellow, borderColor = xs.onYellow)
                                        }
                                    }
                                }
                                if (expanded) {
                                    Text(
                                        text = tab.label,
                                        color = fg,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontSize = 14.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom pinned privilege tile
                Surface(
                    onClick = { controller.showConnectSheet = true },
                    color = if (privReady) xs.bg else xs.noteBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (privReady) xs.line else xs.noteLine),
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (expanded) Arrangement.spacedBy(8.dp) else Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        XsStatusSquare(ok = privReady, size = 18.dp)
                        if (expanded) {
                            Text(
                                text = controller.privilegeChipLabel(),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (privReady) xs.text else xs.noteFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        VerticalDivider(thickness = 1.dp, color = xs.line)
    }
}

@Composable
private fun XingShuBottomNavBar(
    activeTab: NavTab,
    hasWallpaper: Boolean,
    hasCoreUpdate: Boolean = false,
    onSelect: (NavTab) -> Unit,
) {
    val xs = XsPalette
    val haptic = LocalHapticFeedback.current
    Surface(
        color = xs.surface.copy(alpha = if (hasWallpaper) 0.94f else 1f),
        contentColor = xs.text,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    val interactionSource = remember { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (pressed) 0.92f else 1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        label = "xsTabScale",
                    )
                    val icon = when (tab) {
                        NavTab.LAUNCH -> if (selected) Icons.Rounded.PlayCircle else Icons.Outlined.PlayCircle
                        NavTab.MODS -> if (selected) Icons.Rounded.GridView else Icons.Outlined.GridView
                        NavTab.WORKSHOP -> if (selected) Icons.Rounded.Explore else Icons.Outlined.Explore
                        NavTab.CUSTOMIZE -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
                        NavTab.SETTINGS -> if (selected) Icons.Rounded.Tune else Icons.Outlined.Tune
                    }
                    val fg = if (selected) xs.text else xs.text3
                    val wash = when {
                        pressed -> xs.press
                        selected -> xs.tile.copy(alpha = 0.72f)
                        else -> Color.Transparent
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .padding(horizontal = 2.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(wash)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(tab)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.scale(pressScale),
                        ) {
                            Box {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = tab.label,
                                    tint = fg,
                                    modifier = Modifier.size(21.dp),
                                )
                                if (tab == NavTab.MODS && hasCoreUpdate) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-2).dp),
                                    ) {
                                        XsDot(size = 7.dp, color = xs.yellow, borderColor = xs.onYellow)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (selected) {
                                    XsDot(size = 6.dp, color = xs.pink)
                                }
                                Text(
                                    text = tab.label,
                                    color = fg,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
