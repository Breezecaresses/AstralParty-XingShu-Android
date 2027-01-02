package app.xingshu.installer

import android.os.Build
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.draw.blur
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

        val currentSubPage = controller.currentSubPage
        // The guide covers everything; the page below it must not close unseen.
        BackHandler(enabled = currentSubPage != null && !controller.showOnboardingWizard) {
            controller.popSubPage()
        }

        val hasWallpaper = controller.wallpaperBitmap != null
        val config = LocalConfiguration.current
        val isTablet = config.screenWidthDp >= 600
        val isExpandedRail = config.screenWidthDp >= 780

        val onSelectTab: (NavTab) -> Unit = { tab ->
            controller.selectPrimaryTab(tab)
        }

        val showLaunchDock = currentSubPage == null && (
            controller.activeTab == NavTab.HOME ||
                (controller.activeTab == NavTab.MODS && controller.modsSubTab != "workshop")
            )

        // Sits on the edge of whatever is at the bottom. The mods page keeps its own full-width bar there.
        val showCat = controller.help.catVisible && currentSubPage == null &&
            (controller.activeTab == NavTab.HOME || controller.activeTab == NavTab.TOOLS)
        val cat: @Composable (Modifier) -> Unit = { place ->
            FeedbackCat(
                news = controller.help.feedback.news,
                animationsOff = controller.help::animationsOff,
                onOpen = { controller.help.openFeedback() },
                // The launch bar has 8dp of air above its card; go down through it, or the kitten floats.
                modifier = place.padding(end = 18.dp).offset(y = if (showLaunchDock) 8.dp else 0.dp),
            )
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
            // Desktop Hub-aligned paper/night veil + blur over optional user background image
            controller.wallpaperBitmap?.let { wall ->
                val blurDp = ((controller.wallpaperBlur / 100f) * 24f).dp
                val imageModifier = if (Build.VERSION.SDK_INT >= 31 && controller.wallpaperBlur > 0f) {
                    Modifier.fillMaxSize().blur(blurDp)
                } else {
                    Modifier.fillMaxSize()
                }
                Image(
                    bitmap = wall,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = imageModifier,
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
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 1160.dp)
                                    .fillMaxSize(),
                            ) {
                                if (currentSubPage != null) {
                                    XingShuSubPageHeaderBar(
                                        title = currentSubPage.title,
                                        hasWallpaper = hasWallpaper,
                                        includeStatusBar = false,
                                        onBack = { controller.popSubPage() },
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) {
                                    ActiveScreenHost(controller = controller)
                                    if (showCat) cat(Modifier.align(Alignment.BottomEnd))
                                }
                                if (showLaunchDock) {
                                    LaunchDockHost(controller = controller)
                                }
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
                        if (currentSubPage != null) {
                            XingShuSubPageHeaderBar(
                                title = currentSubPage.title,
                                hasWallpaper = hasWallpaper,
                                includeStatusBar = true,
                                onBack = { controller.popSubPage() },
                            )
                        } else {
                            XingShuMobileTopBar(
                                controller = controller,
                                hasWallpaper = hasWallpaper,
                            )
                        }
                    },
                    bottomBar = {
                        if (currentSubPage == null) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (showLaunchDock) {
                                    LaunchDockHost(controller = controller)
                                }
                                XingShuBottomNavBar(
                                    activeTab = controller.activeTab,
                                    hasWallpaper = hasWallpaper,
                                    hasCoreUpdate = controller.hasCoreFrameworkUpdate(),
                                    onSelect = onSelectTab,
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        ActiveScreenHost(controller = controller)
                        if (showCat) cat(Modifier.align(Alignment.BottomEnd))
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
                                    HarmonyAuthGuideCard(controller)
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
                        HarmonyAuthGuideCard(controller)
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
            val notesText = formatUpdateNotesForDisplay(runCatching { upd.notes() }.getOrDefault(""))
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
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsTag("v${BuildConfig.VERSION_NAME}", tone = XsTagTone.Plain)
                    Text("→", color = xs.text3)
                    XsTag("v$verText", tone = XsTagTone.Attention)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "浏览器下载",
                        style = MaterialTheme.typography.labelMedium,
                        color = xs.pinkText,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !controller.updateDownloading) {
                                controller.openUpdateInBrowser()
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
                if (notesText.isNotBlank()) {
                    Text(
                        text = notesText,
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
                                    controller.openSubPage(SubPage.GameAccounts)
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

        // 6. Global Workshop Install / Update Confirm Dialog
        val promptMod = controller.pendingWorkshopPromptMod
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

        // 7. Global Emote Picker Sheet
        val pickerMod = controller.emotePickerMod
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

        // 8. Global XingShu Platform Account Login / Register Dialog
        if (controller.showPlatformLoginDialog) {
            PlatformLoginDialog(controller = controller)
        }

        // 9. Unified Account Menu Sheet (Desktop Topbar Account Popover port)
        if (controller.showAccountMenu) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { controller.showAccountMenu = false },
                sheetState = sheetState,
                modifier = Modifier.statusBarsPadding(),
                containerColor = xs.surface,
                contentColor = xs.text,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                tonalElevation = 0.dp,
            ) {
                UnifiedAccountMenuSheetContent(
                    controller = controller,
                    onDismiss = { controller.showAccountMenu = false },
                )
            }
        }

        // 10. Channel Picker Bottom Sheet (Desktop Dock "更改" channel picker)
        if (controller.showChannelSheet) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { controller.showChannelSheet = false },
                sheetState = sheetState,
                modifier = Modifier.statusBarsPadding(),
                containerColor = xs.surface,
                contentColor = xs.text,
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                tonalElevation = 0.dp,
            ) {
                ChannelPickerSheetContent(
                    controller = controller,
                    onDismiss = { controller.showChannelSheet = false },
                )
            }
        }

        // 11. Diagnostic bundle: what goes in, then send or keep it
        BundleDialog(controller)
    }
}

@Composable
private fun LaunchDockHost(controller: AppController) {
    val ch = controller.selectedChannel()
    val enabledCount = controller.currentEnabledOfficialIds().size + controller.installedMods.size
    val activePreset = controller.activeModPreset()
    val statusSummary = when {
        controller.runtimeProgress.active -> controller.runtimeProgress.stage.ifBlank { "正在处理核心插件…" }
        ch == null -> "未检测到游戏 · 点击选择渠道"
        ch.installState == "installed" && activePreset != null ->
            "方案「${activePreset.name}」· 载入 $enabledCount 个模组"
        ch.installState == "installed" ->
            "星枢核心已就绪 · 启用 $enabledCount 个模组"
        ch.installState == "upgrade" ->
            "星枢核心有更新 · 仍可直接启动游戏"
        else ->
            "原版通道 · 可直接启动游戏"
    }
    val progressFrac = if (controller.runtimeProgress.active) {
        val p = controller.runtimeProgress
        if (p.total > 0L) (p.received.toFloat() / p.total.toFloat()).coerceIn(0f, 1f) else null
    } else null

    XsBottomLaunchDock(
        channelLabel = ch?.label ?: "未检测渠道",
        channelVersion = ch?.versionName.orEmpty(),
        statusSummary = statusSummary,
        isLaunchingOrBusy = controller.busy || controller.runtimeProgress.active,
        progressFraction = progressFrac,
        launchLabel = if (controller.busy) "处理中…" else "启动游戏",
        onChangeChannel = { controller.showChannelSheet = true },
        onLaunch = { controller.launchSelectedGame() },
    )
}

@Composable
private fun XingShuMobileTopBar(
    controller: AppController,
    hasWallpaper: Boolean,
) {
    val xs = XsPalette
    val privReady = controller.isPrivilegeReady()
    val channelName = controller.selectedChannel()?.label ?: "吉星派对"
    val accountName = controller.boundSession?.nick?.takeIf { it.isNotBlank() }
        ?: controller.platformUser?.let { it.displayName.ifBlank { it.username } }
    val loggedIn = accountName != null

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
                    .height(56.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    XsBrandMark(
                        size = 26.dp,
                        tint = xs.text,
                        cutoutBg = xs.bg,
                    )
                    Text(
                        text = "星枢",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Serif,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Black,
                        ),
                        color = xs.text,
                        maxLines = 1,
                    )
                    Surface(
                        onClick = { controller.showChannelSheet = true },
                        shape = RoundedCornerShape(8.dp),
                        color = xs.tile.copy(alpha = 0.7f),
                        shadowElevation = 0.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = channelName,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = xs.text2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "切换渠道",
                                tint = xs.text3,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Compact privilege status trigger
                    Surface(
                        onClick = { controller.showConnectSheet = true },
                        shape = RoundedCornerShape(9.dp),
                        color = if (privReady) xs.surface else xs.noteBg,
                        border = BorderStroke(1.dp, if (privReady) xs.line else xs.noteLine),
                        shadowElevation = 0.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            XsStatusSquare(ok = privReady, size = 14.dp)
                            Text(
                                text = controller.privilegeChipLabel(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (privReady) xs.text2 else xs.noteFg,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    // Desktop TopBar right-side Settings gear
                    Surface(
                        onClick = { controller.openSubPage(SubPage.Settings) },
                        shape = RoundedCornerShape(9.dp),
                        color = xs.surface,
                        border = BorderStroke(1.dp, xs.line),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "设置",
                                tint = xs.text2,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Desktop TopBar right-side unified Account avatar pill
                    Surface(
                        onClick = { controller.showAccountMenu = true },
                        shape = RoundedCornerShape(9.dp),
                        color = if (loggedIn) xs.raised else xs.tile,
                        contentColor = if (loggedIn) xs.onRaised else xs.tileFg,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (loggedIn) {
                                Text(
                                    text = accountName.take(1).uppercase(),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Black),
                                    color = xs.yellow,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "账号",
                                    tint = xs.tileFg,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = xs.line)
        }
    }
}

@Composable
private fun XingShuSubPageHeaderBar(
    title: String,
    hasWallpaper: Boolean,
    includeStatusBar: Boolean,
    onBack: () -> Unit,
) {
    val xs = XsPalette
    Surface(
        color = xs.bg.copy(alpha = if (hasWallpaper) 0.90f else 1f),
        contentColor = xs.text,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = if (includeStatusBar) Modifier.statusBarsPadding() else Modifier,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = onBack,
                    shape = RoundedCornerShape(10.dp),
                    color = xs.tile,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        XsVectorGlyph(
                            paths = XsGlyphs.forPage("prev"),
                            tint = xs.tileFg,
                            size = 16.dp,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(18.dp)
                        .background(xs.line),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = FontFamily.Serif,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                    ),
                    color = xs.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider(thickness = 1.dp, color = xs.line)
        }
    }
}

@Composable
private fun ActiveScreenHost(controller: AppController) {
    val xs = XsPalette
    when (val sub = controller.currentSubPage) {
        is SubPage.Settings -> SettingsScreen(controller = controller)
        is SubPage.GameLook -> GameLookScreen(controller = controller, initialTab = sub.initialTab)
        is SubPage.SpeedEngine -> SpeedEngineSubScreen(controller = controller)
        is SubPage.Diagnostics -> DiagnosticsSubScreen(controller = controller)
        is SubPage.Feedback -> FeedbackScreen(controller = controller)
        is SubPage.GameAccounts -> GameAccountsSubScreen(controller = controller)
        is SubPage.InstallRecords -> InstallRecordsSubScreen(controller = controller)
        is SubPage.UiDebug -> UiDebugSubScreen(controller = controller)
        is SubPage.Codex -> CodexScreen(controller = controller, book = sub.book)
        is SubPage.WorkshopDetail -> WorkshopModDetailScreen(controller = controller, modId = sub.modId)
        is SubPage.WebPortal -> WebPortalScreen(controller = controller, url = sub.url, isDark = xs.isDark)
        null -> when (controller.activeTab) {
            NavTab.HOME -> HomeScreen(
                controller = controller,
                onOpenMods = { subTab ->
                    controller.modsSubTab = subTab
                    controller.selectPrimaryTab(NavTab.MODS)
                },
                onOpenData = { controller.selectPrimaryTab(NavTab.DATA) },
            )
            NavTab.MODS -> ModsHubScreen(controller = controller)
            NavTab.DATA -> DataScreen(controller = controller)
            NavTab.TOOLS -> ToolsScreen(controller = controller)
        }
    }
}

@Composable
private fun UnifiedAccountMenuSheetContent(
    controller: AppController,
    onDismiss: () -> Unit,
) {
    val xs = XsPalette
    val gameSession = controller.boundSession
    val platformUser = controller.platformUser

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "星枢账号",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Black,
            ),
            color = xs.text,
        )

        // 1. Game Cloud Account card
        XsCard(contentPadding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (gameSession != null) xs.raised else xs.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = gameSession?.nick?.take(1)?.uppercase() ?: "游",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                        color = if (gameSession != null) xs.yellow else xs.tileFg,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = gameSession?.nick?.ifBlank { "已登录游戏账号" } ?: "未登录游戏云端账号",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    Text(
                        text = if (gameSession != null) {
                            if (gameSession.platform.isNotBlank()) {
                                "UID ${gameSession.uid} · 渠道 ${gameSession.platform}"
                            } else {
                                "UID ${gameSession.uid} · 已连接云端会话"
                            }
                        } else {
                            "用于云端观战、战绩同步与 QQ 机器人绑定"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
                if (gameSession != null) {
                    XsTag("已连接", tone = XsTagTone.Ok)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = if (gameSession != null) "管理游戏账号" else "前往绑定/登录",
                    onClick = {
                        onDismiss()
                        controller.openSubPage(SubPage.GameAccounts)
                    },
                    style = XsButtonStyle.Primary,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                if (gameSession != null) {
                    XsButton(
                        text = "退出",
                        onClick = { controller.logoutAccount() },
                        style = XsButtonStyle.Quiet,
                        compact = true,
                    )
                }
            }
        }

        // 2. XingShu Platform Community Account card
        XsCard(contentPadding = PaddingValues(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (platformUser != null) xs.pink else xs.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = platformUser?.let { it.displayName.ifBlank { it.username }.take(1).uppercase() } ?: "工",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                        color = if (platformUser != null) xs.onPink else xs.tileFg,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = platformUser?.let { it.displayName.ifBlank { it.username } } ?: "未登录星枢工坊账号",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    Text(
                        text = if (platformUser != null) {
                            "平台 UID #${platformUser.uid} · 同步工坊点赞与投稿"
                        } else {
                            "可选登录：跨设备同步模组收藏、角色表情表态"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
                if (platformUser != null) {
                    XsTag("已登录", tone = XsTagTone.Ok)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (platformUser != null) {
                    XsButton(
                        text = "退出工坊账号",
                        onClick = { controller.platformLogout() },
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    XsButton(
                        text = "登录 / 注册工坊账号",
                        onClick = {
                            onDismiss()
                            controller.showPlatformLoginDialog = true
                        },
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Quick jump to Settings
        XsCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp)) {
            XsHairlineRow(
                title = "启动器设置与外观主题",
                subtitle = "主题色、纸/夜模式、背景图、授权通道与版本检查",
                icon = Icons.Rounded.Settings,
                onClick = {
                    onDismiss()
                    controller.openSubPage(SubPage.Settings)
                },
            )
        }
    }
}

@Composable
private fun ChannelPickerSheetContent(
    controller: AppController,
    onDismiss: () -> Unit,
) {
    val xs = XsPalette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "选择游戏渠道",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Black,
                ),
                color = xs.text,
            )
            XsButton(
                text = "重新扫描",
                onClick = { controller.scanPackagesAndInspect() },
                enabled = !controller.busy,
                style = XsButtonStyle.Quiet,
                compact = true,
            )
        }

        if (controller.channels.isEmpty()) {
            XsNoteBanner(
                title = "未发现已安装的《吉星派对》渠道",
                message = "请确认已安装 TapTap / B 站 / 小米 / vivo / OPPO / 4399 / 华为渠道客户端，再点击「重新扫描」。",
                tone = XsNoteTone.Attention,
            )
        } else {
            controller.channels.forEach { ch ->
                val selected = ch.packageName == controller.selectedPackageName
                Surface(
                    onClick = {
                        controller.selectChannel(ch.packageName)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) xs.tile else xs.bg,
                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) xs.outlineStrong else xs.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = ch.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = xs.text,
                                )
                                if (ch.versionName.isNotBlank()) {
                                    XsTag("v${ch.versionName}", tone = XsTagTone.Plain)
                                }
                                when (ch.installState) {
                                    "installed" -> XsTag("已装核心", tone = XsTagTone.Ok)
                                    "upgrade" -> XsTag("可更新", tone = XsTagTone.Attention)
                                }
                            }
                            Text(
                                text = ch.packageName,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = xs.text3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "当前渠道",
                                tint = xs.pink,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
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
private fun NavTabIcon(tab: NavTab, selected: Boolean, tint: Color) {
    when (tab) {
        NavTab.HOME -> Icon(
            imageVector = if (selected) Icons.Rounded.Home else Icons.Outlined.Home,
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
        NavTab.MODS -> Icon(
            imageVector = if (selected) Icons.Rounded.GridView else Icons.Outlined.GridView,
            contentDescription = tab.label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        NavTab.DATA -> XsVectorGlyph(
            paths = XsGlyphs.forPage("ranking"),
            tint = tint,
            size = 19.dp,
        )
        NavTab.TOOLS -> XsVectorGlyph(
            paths = XsGlyphs.forPage("plugins"),
            tint = tint,
            size = 19.dp,
        )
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
    val railWidth = if (expanded) 210.dp else 82.dp
    val privReady = controller.isPrivilegeReady()
    val accountName = controller.boundSession?.nick?.takeIf { it.isNotBlank() }
        ?: controller.platformUser?.let { it.displayName.ifBlank { it.username } }
    val inSettings = controller.currentSubPage is SubPage.Settings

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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Desktop Hub wordmark header (click channel to switch)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { controller.showChannelSheet = true }
                        .padding(horizontal = if (expanded) 6.dp else 0.dp, vertical = 4.dp),
                ) {
                    XsBrandMark(
                        size = 30.dp,
                        tint = xs.text,
                        cutoutBg = xs.surface,
                    )
                    if (expanded) {
                        Column(modifier = Modifier.weight(1f)) {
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
                        val selected = controller.currentSubPage == null && tab == controller.activeTab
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
                                    NavTabIcon(tab = tab, selected = selected, tint = fg)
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

                HorizontalDivider(thickness = 1.dp, color = xs.line)

                // Tablet Rail Footer: Settings, Account, Privilege
                Surface(
                    onClick = { controller.openSubPage(SubPage.Settings) },
                    color = if (inSettings) xs.tile else Color.Transparent,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "设置",
                            tint = if (inSettings) xs.text else xs.text3,
                            modifier = Modifier.size(19.dp),
                        )
                        if (expanded) {
                            Text(
                                text = "设置",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (inSettings) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (inSettings) xs.text else xs.text2,
                            )
                        }
                    }
                }

                Surface(
                    onClick = { controller.showAccountMenu = true },
                    color = xs.bg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, xs.line),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (expanded) Arrangement.spacedBy(8.dp) else Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (accountName != null) xs.raised else xs.tile),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (accountName != null) {
                                Text(
                                    text = accountName.take(1).uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                                    color = xs.yellow,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = "账号",
                                    tint = xs.tileFg,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        if (expanded) {
                            Text(
                                text = accountName ?: "登录账号",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = xs.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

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
                            .padding(horizontal = 10.dp, vertical = 9.dp),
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
                    .height(60.dp)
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
                    val fg = if (selected) xs.text else xs.text3
                    val wash = when {
                        pressed -> xs.press
                        selected -> xs.tile.copy(alpha = 0.72f)
                        else -> Color.Transparent
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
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
                                NavTabIcon(tab = tab, selected = selected, tint = fg)
                                if (tab == NavTab.MODS && hasCoreUpdate) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 5.dp, y = (-2).dp),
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

internal fun formatUpdateNotesForDisplay(raw: String): String {
    if (raw.isBlank()) return ""
    val out = StringBuilder()
    var prevBlank = false
    for (orig in raw.replace("\r\n", "\n").split('\n')) {
        val trimmed = orig.trim()
        if (trimmed.isEmpty()) {
            if (out.isNotEmpty() && !prevBlank) {
                out.append('\n')
                prevBlank = true
            }
            continue
        }
        val clean = trimmed
            .replace(Regex("^#{1,6}\\s+"), "")
            .replace(Regex("^>\\s*"), "")
            .replace(Regex("^-\\s+"), "• ")
            .replace("**", "")
            .replace("`", "")
            .trim()
        if (clean.isEmpty()) continue
        if (out.isNotEmpty()) out.append('\n')
        out.append(clean)
        prevBlank = false
    }
    return out.toString().trim().take(4000)
}
