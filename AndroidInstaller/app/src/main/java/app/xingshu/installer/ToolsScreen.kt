package app.xingshu.installer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 1:1 mobile & tablet port of Desktop XingShu Hub `ToolsPage` (`IndexPages.tsx`).
 * Cleanly organizes Tools ("常用工具") and Maintenance ("检查与维护") into flat hairline rows.
 */
@Composable
internal fun ToolsScreen(controller: AppController) {
    val xs = XsPalette
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val editedCards = CardArtPolicy.countChoices(controller.cardArtConfig.choices)
    val speedActive = controller.speedEngine.bundleState == "speed_micro" && controller.speedEngine.enabled

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = if (isTablet) 16.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        XsPageHeader(
            title = "工具与记录",
            subtitle = "游戏外观定制、云端观战、账号抓包、权限诊断与备份维护",
        )

        // 常用工具
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XsSectionHeader(title = "常用工具")
            XsCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                XsHairlineRow(
                    title = "游戏外观",
                    subtitle = "更换游戏大厅动态视频/图片背景，以及为单张手牌自定义卡面",
                    glyphPaths = XsGlyphs.forPage("look"),
                    trailingTag = if (editedCards > 0) "已设 $editedCards 牌" else if (controller.lobbyBgConfig.enabled) "背景已启" else null,
                    trailingTagTone = XsTagTone.Ok,
                    onClick = { controller.openSubPage(SubPage.GameLook("lobbybg")) },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                XsHairlineRow(
                    title = "星枢工坊网页与许愿池",
                    subtitle = "浏览星枢社区许愿反馈、QQ 机器人指南与投稿中心",
                    glyphPaths = XsGlyphs.forPage("spectator"),
                    onClick = {
                        controller.openSubPage(SubPage.WebPortal("星枢社区与许愿", "https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/wishes"))
                    },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                XsHairlineRow(
                    title = "纯速微引擎（免框架）",
                    subtitle = "不装星枢大框架，单独开启 0.5x–10x 手机变速与思考时间保护",
                    glyphPaths = XsGlyphs.forModule("game-speed"),
                    trailingTag = if (speedActive) String.format("%.1fx", controller.speedEngine.scale) else null,
                    trailingTagTone = XsTagTone.Attention,
                    onClick = { controller.openSubPage(SubPage.SpeedEngine) },
                )
            }
        }

        // 检查与维护
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XsSectionHeader(title = "检查与维护")
            XsCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                XsHairlineRow(
                    title = "本地文件授权",
                    subtitle = controller.privilegeStatusDetail(),
                    glyphPaths = XsGlyphs.forPage("phone"),
                    trailingTag = controller.privilegeChipLabel(),
                    trailingTagTone = if (controller.isPrivilegeReady()) XsTagTone.Ok else XsTagTone.Attention,
                    onClick = { controller.showConnectSheet = true },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                XsHairlineRow(
                    title = "华为 / 鸿蒙系统安装引导",
                    subtitle = "鸿蒙 2–4 纯净模式与分屏配对指引，纯血鸿蒙 5 / NEXT（卓易通）免权限一键导出手动包",
                    glyphPaths = XsGlyphs.forPage("phone"),
                    trailingTag = if (controller.harmonyDeviceInfo.isHarmonyOrHuawei) "当前设备" else "专属引导",
                    trailingTagTone = if (controller.harmonyDeviceInfo.isHarmonyOrHuawei) XsTagTone.Pink else XsTagTone.Plain,
                    onClick = { controller.openHarmonyGuide() },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                XsHairlineRow(
                    title = "检查与反馈",
                    subtitle = "5 项环境自检、写反馈、导出诊断包与实时运行日志",
                    glyphPaths = XsGlyphs.forPage("diagnose"),
                    onClick = { controller.openSubPage(SubPage.Diagnostics) },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                XsHairlineRow(
                    title = "游戏账号与 QQ 绑定",
                    subtitle = controller.boundSession?.let { "已同步 ${it.nick} (UID ${it.uid})" }
                        ?: "网页授权登录、免 Root 通用抓包取票与 QQ 机器人绑定",
                    glyphPaths = XsGlyphs.forPage("accounts"),
                    trailingTag = if (controller.boundSession != null) "已登录" else null,
                    trailingTagTone = XsTagTone.Ok,
                    onClick = { controller.openSubPage(SubPage.GameAccounts) },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                XsHairlineRow(
                    title = "安装记录与备份还原",
                    subtitle = "查看已安装核心与模组清单、手动替换 __data 或一键还原官方原版",
                    glyphPaths = XsGlyphs.forPage("history"),
                    trailingText = "${controller.installedMods.size} 项",
                    onClick = { controller.openSubPage(SubPage.InstallRecords) },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                XsHairlineRow(
                    title = "界面与字体调试",
                    subtitle = "自定义游戏内字体文件与大厅实验性显示开关",
                    glyphPaths = XsGlyphs.forPage("plugins"),
                    onClick = { controller.openSubPage(SubPage.UiDebug) },
                )
            }
        }

        // Room for the feedback kitten above the bottom bar
        Spacer(modifier = Modifier.height(40.dp))
    }
}

@Composable
internal fun SpeedEngineSubScreen(controller: AppController) {
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LoaderSpeedEngineCard(
            controller = controller,
            privReady = controller.isPrivilegeReady(),
            onOpenMods = {
                controller.clearSubPages()
                controller.activeTab = NavTab.MODS
                controller.modsSubTab = "official"
            },
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
internal fun DiagnosticsSubScreen(controller: AppController) {
    val xs = XsPalette
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val ch = controller.selectedChannel()
    val privReady = controller.isPrivilegeReady()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Desktop DiagnosticsPage 5-item health check matrix
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XsSectionHeader(title = "环境健康自检", rightText = "5 项")
            XsCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                DiagCheckRow(
                    title = "游戏客户端检测",
                    detail = ch?.let { "${it.label} (${it.packageName}) · ${if (it.versionName.isEmpty()) "没有读到版本" else "v${it.versionName}"}" } ?: "未检测到任何已安装的《吉星派对》渠道",
                    ok = ch != null,
                    actionLabel = "重扫",
                    onAction = { controller.scanPackagesAndInspect() },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                DiagCheckRow(
                    title = "本地文件访问通道",
                    detail = controller.privilegeStatusDetail(),
                    ok = privReady,
                    actionLabel = if (privReady) "管理" else "去授权",
                    onAction = { controller.showConnectSheet = true },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                DiagCheckRow(
                    title = "星枢核心插件状态",
                    detail = when {
                        ch == null -> "未选定渠道"
                        ch.installState == "installed" -> "已安装 ${CoreRuntimeSpec.shortVersionLabel(controller.selectedInstalledCoreVersion().ifEmpty { controller.coreSpec.runtimeVersion })}"
                        ch.installState == "upgrade" -> "存在新版本可更新至 ${CoreRuntimeSpec.shortVersionLabel(controller.coreSpec.runtimeVersion)}"
                        else -> HelpText.coreStateText(ch.installState)
                    },
                    ok = ch?.installState == "installed",
                    actionLabel = if (ch?.installState == "upgrade") "升级" else "检查",
                    onAction = {
                        if (ch?.installState == "upgrade") controller.installOrRestoreCorePlugin(restore = false)
                        else controller.inspectSelectedAsync()
                    },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                DiagCheckRow(
                    title = "远端核心清单基线",
                    detail = "${controller.coreSpec.runtimeVersion} · 来源 ${controller.coreSpec.source} · ${controller.officialModules.size} 项官方模块",
                    ok = controller.coreSpec.runtimeVersion.isNotBlank(),
                    actionLabel = null,
                    onAction = null,
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                DiagCheckRow(
                    title = "本地下载缓存",
                    detail = "已占用 ${PayloadDownloadManager.formatBytes(controller.cacheBytes)}（清理不影响已安装模组与方案）",
                    ok = true,
                    actionLabel = "清理",
                    onAction = { controller.clearDownloadCache() },
                )
            }
        }

        HelpSection(controller)

        // Reuse live monospace log terminal
        controller.logExpanded = true
        LoaderRuntimeLogCard(controller = controller)
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun DiagCheckRow(
    title: String,
    detail: String,
    ok: Boolean,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    val xs = XsPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        XsStatusSquare(ok = ok, size = 20.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = xs.text)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = xs.text3)
        }
        if (actionLabel != null && onAction != null) {
            XsButton(
                text = actionLabel,
                onClick = onAction,
                style = XsButtonStyle.Outline,
                compact = true,
            )
        }
    }
}

@Composable
internal fun GameAccountsSubScreen(controller: AppController) {
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        SettingsAccountSyncSection(controller = controller)
        SettingsRoomGuidanceSection()
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
internal fun InstallRecordsSubScreen(controller: AppController) {
    val xs = XsPalette
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val ch = controller.selectedChannel()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XsSectionHeader(title = "核心插件与原版备份")
            XsCard(contentPadding = PaddingValues(16.dp)) {
                Text(
                    text = "当前渠道：${ch?.label ?: "未检测"}（${ch?.packageName ?: "-"}）",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = "安装状态：${ch?.installState ?: "未知"} · 核心版本：${controller.selectedInstalledCoreVersion().ifBlank { "原版" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsButton(
                        text = "手动替换 __data",
                        onClick = { controller.requestPickManualCoreBundle() },
                        enabled = !controller.busy,
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = "还原官方原版",
                        onClick = { controller.installOrRestoreCorePlugin(restore = true) },
                        enabled = !controller.busy && ch?.installState == "installed",
                        style = XsButtonStyle.Danger,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            XsSectionHeader(title = "已安装模组记录", rightText = "${controller.installedMods.size} 项")
            if (controller.installedMods.isEmpty()) {
                XsCard(contentPadding = PaddingValues(16.dp)) {
                    Text("当前渠道暂无已安装的外部模组记录。", style = MaterialTheme.typography.bodySmall, color = xs.text3)
                }
            } else {
                XsCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                    controller.installedMods.forEachIndexed { idx, mod ->
                        if (idx > 0) HorizontalDivider(thickness = 1.dp, color = xs.line)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(mod.name.ifBlank { mod.id }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = xs.text)
                                Text(
                                    text = "类型 ${mod.installKind} · v${mod.version.ifBlank { "-" }} · 文件 ${mod.presentCount}/${mod.declaredCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = xs.text3,
                                )
                            }
                            XsButton(
                                text = "卸载",
                                onClick = { controller.removeInstalledMod(mod) },
                                enabled = !controller.modTaskBusy,
                                style = XsButtonStyle.Quiet,
                                compact = true,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
internal fun UiDebugSubScreen(controller: AppController) {
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        FontsDebugSection(controller = controller)
        HomeUiDebugSection(controller = controller)
        Spacer(modifier = Modifier.height(16.dp))
    }
}
