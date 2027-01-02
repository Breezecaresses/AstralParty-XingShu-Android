package app.xingshu.installer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun SettingsScreen(controller: AppController) {
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = if (isTablet) 20.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    AppearanceSection(controller)
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    SettingsChannelQuickSection(controller)
                    SettingsUpdateAndDiagSection(controller)
                    SettingsRepositorySection(controller)
                }
            }
        } else {
            AppearanceSection(controller)
            SettingsChannelQuickSection(controller)
            SettingsUpdateAndDiagSection(controller)
            SettingsRepositorySection(controller)
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun SettingsChannelQuickSection(controller: AppController) {
    val xs = XsPalette
    val ch = controller.selectedChannel()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "游戏与授权")
        XsCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            XsHairlineRow(
                title = "游戏渠道",
                subtitle = ch?.let { "${it.label} · ${it.versionName.ifEmpty { "没有读到版本" }} (${it.packageName})" } ?: "未检测到已安装渠道",
                glyphPaths = XsGlyphs.forPage("phone"),
                trailingText = "更改",
                onClick = { controller.showChannelSheet = true },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            XsHairlineRow(
                title = "本地文件授权",
                subtitle = controller.privilegeStatusDetail(),
                glyphPaths = XsGlyphs.forPage("accounts"),
                trailingTag = controller.privilegeChipLabel(),
                trailingTagTone = if (controller.isPrivilegeReady()) XsTagTone.Ok else XsTagTone.Attention,
                onClick = { controller.showConnectSheet = true },
            )
        }
    }
}

@Composable
internal fun SettingsPrivilegeSection(controller: AppController, privReady: Boolean) {
    val xs = XsPalette
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(
            title = "本地文件访问授权",
            rightText = if (privReady) "已连接" else "未授权",
        )
        XsCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                XsStatusSquare(ok = privReady, size = 24.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Root / 无线调试 / Shizuku",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    Text(
                        text = controller.privilegeStatusDetail(),
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = if (privReady) "管理授权连接" else "配置本地授权",
                    onClick = { controller.showConnectSheet = true },
                    style = XsButtonStyle.Primary,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "开发者选项",
                    onClick = { controller.openWirelessSettings() },
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.Settings,
                    compact = true,
                )
            }
        }
    }
}

@Composable
internal fun SettingsAccountSyncSection(controller: AppController) {
    val xs = XsPalette
    val session = controller.boundSession
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = xs.outlineStrong,
        unfocusedBorderColor = xs.outline,
        focusedTextColor = xs.text,
        unfocusedTextColor = xs.text,
        focusedLabelColor = xs.text2,
        unfocusedLabelColor = xs.text3,
        cursorColor = xs.pink,
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(
            title = "账号与渠道同步",
            rightText = if (session != null) "UID ${session.uid}" else "未登录",
        )
        XsCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val initial = (session?.nick?.ifEmpty { "星" } ?: "星").take(1)
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (session != null) xs.yellow else xs.tile),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Black,
                        ),
                        color = if (session != null) xs.onYellow else xs.tileFg,
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (session != null) {
                            "${session.nick.ifEmpty { "星枢用户" }} · UID ${session.uid}"
                        } else {
                            "星枢账号 · 未绑定"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    Text(
                        text = if (session != null) {
                            controller.cloudSummary.ifBlank { "已接入星枢云端账号同步。" }
                        } else {
                            "可选登录：支持官方网页授权、渠道 BN_DEBUG 票据扫描与 QQ Bot 绑定。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
            }

            if (controller.authStatusText.isNotBlank()) {
                XsNoteBanner(
                    message = controller.authStatusText,
                    tone = XsNoteTone.Neutral,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = if (session == null) "官网网页登录" else "重新网页授权",
                    onClick = { controller.startWebLogin() },
                    enabled = !controller.authBusy,
                    style = XsButtonStyle.Primary,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "扫描渠道票据",
                    onClick = { controller.scanChannelTokens() },
                    enabled = !controller.authBusy,
                    style = XsButtonStyle.Outline,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (controller.packetCaptureRunning) {
                    XsButton(
                        text = "停止抓包",
                        onClick = { controller.togglePacketCapture() },
                        style = XsButtonStyle.Danger,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = "打开游戏",
                        onClick = { controller.openInstalledGameWithoutPrivilege() },
                        style = XsButtonStyle.Primary,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    XsButton(
                        text = "通用抓包取票（免Root/全机型）",
                        onClick = { controller.togglePacketCapture() },
                        enabled = !controller.authBusy,
                        style = XsButtonStyle.Quiet,
                        compact = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (controller.packetCaptureStatusText.isNotBlank()) {
                val reqSuffix = if (controller.packetCaptureRunning && controller.packetCaptureInspectedCount > 0) {
                    "\n已监听到 ${controller.packetCaptureInspectedCount} 次冰鸟接口通信"
                } else {
                    ""
                }
                XsNoteBanner(
                    message = controller.packetCaptureStatusText + reqSuffix,
                    tone = if (controller.packetCaptureRunning) XsNoteTone.Attention else XsNoteTone.Neutral,
                )
            }

            if (controller.authBusy && controller.webLoginUrl.isNotEmpty()) {
                XsButton(
                    text = "取消等待网页登录",
                    onClick = { controller.cancelWebLogin() },
                    style = XsButtonStyle.Outline,
                    compact = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (controller.detectedTokens.isNotEmpty()) {
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    controller.detectedTokens.forEachIndexed { idx, tok ->
                        val isSel = idx == controller.selectedTokenIndex
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) xs.tile else xs.bg,
                            border = BorderStroke(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) xs.pinkText else xs.line,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { controller.selectedTokenIndex = idx },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (isSel) XsDot(size = 7.dp, color = xs.pink)
                                Text(
                                    text = tok.displaySummary(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = xs.text,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    XsButton(
                        text = "使用选中票据登录星枢",
                        onClick = { controller.startChannelHubAuth() },
                        enabled = !controller.authBusy,
                        style = XsButtonStyle.Primary,
                        compact = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = controller.qqLinkInput,
                        onValueChange = { controller.qqLinkInput = it },
                        label = { Text("QQ Bot 登录链接（可选）") },
                        placeholder = { Text("粘贴 QQ 中收到的星枢官方 /login 授权链接") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = tfColors,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    XsButton(
                        text = "将选中票据绑定到 QQ",
                        onClick = { controller.bindQqLinkWithSelectedToken() },
                        enabled = !controller.authBusy && controller.qqLinkInput.isNotBlank(),
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (session != null) {
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsButton(
                        text = "刷新云端档案",
                        onClick = { controller.refreshCloudAccountAsync() },
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = "退出账号",
                        onClick = { controller.logoutAccount() },
                        style = XsButtonStyle.Danger,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsRoomGuidanceSection() {
    val xs = XsPalette
    XsCard(
        containerColor = xs.surface,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            XsTileIcon(icon = Icons.Rounded.Gamepad, size = 38.dp, active = false)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "关于游戏内开房与房间控制",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = "为避免进游戏前创建云端房间被官服回收，现已取消云端预开房，统一改为进入游戏大厅后在游戏内直接建房、改房与开局。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
            }
        }
    }
}

@Composable
private fun SettingsUpdateAndDiagSection(controller: AppController) {
    val xs = XsPalette
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(
            title = "更新、缓存与诊断",
            rightText = "v${BuildConfig.VERSION_NAME}",
        )
        XsCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                XsTileIcon(icon = Icons.Rounded.SystemUpdate, size = 38.dp, active = false)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "星枢启动器 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = xs.text,
                    )
                    Text(
                        text = controller.updateStatusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = xs.line)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "接收测试预览版更新",
                    style = MaterialTheme.typography.bodyMedium,
                    color = xs.text,
                )
                XsSwitch(
                    checked = controller.previewUpdates,
                    onCheckedChange = { controller.setPreviewUpdatesEnabled(it) },
                )
            }

            XsSwitchRow(
                checked = controller.help.catVisible,
                onCheckedChange = { controller.help.showCat(it) },
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "右下角的小猫",
                        style = MaterialTheme.typography.bodyMedium,
                        color = xs.text,
                    )
                    Text(
                        text = "在主页和工具页，点它就能写反馈。",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = xs.line)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = "新手引导",
                    onClick = { controller.openOnboardingWizard(step = OnboardingGuideStep.WELCOME.index) },
                    style = XsButtonStyle.Quiet,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "无线调试分屏教程",
                    onClick = {
                        controller.openOnboardingWizard(
                            step = OnboardingGuideStep.AUTHORIZE.index,
                            authMethod = AuthGuideMethod.WIRELESS_ADB.id,
                        )
                    },
                    style = XsButtonStyle.Outline,
                    compact = true,
                    modifier = Modifier.weight(1.3f),
                )
            }

            XsButton(
                text = "华为 / 鸿蒙系统安装引导（含纯血鸿蒙 5 / NEXT）",
                onClick = { controller.openHarmonyGuide() },
                style = XsButtonStyle.Outline,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = "检查新版更新",
                    onClick = { controller.checkAssistantUpdate(silent = false) },
                    style = XsButtonStyle.Primary,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "清理 ${PayloadDownloadManager.formatBytes(controller.cacheBytes)}",
                    onClick = { controller.clearDownloadCache() },
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.CleaningServices,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = "写反馈",
                    onClick = { controller.help.openFeedback(FeedbackSeed()) },
                    style = XsButtonStyle.Quiet,
                    leadingIcon = Icons.Rounded.EditNote,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "导出诊断包",
                    onClick = { controller.help.openBundle() },
                    style = XsButtonStyle.Quiet,
                    leadingIcon = Icons.Rounded.SaveAlt,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SettingsRepositorySection(controller: AppController) {
    val xs = XsPalette
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "关于与开源仓库")
        XsCard(contentPadding = PaddingValues(16.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                XsTileIcon(icon = Icons.Rounded.Code, size = 38.dp, active = true)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "AstralParty-XingShu（星枢）",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Black,
                        ),
                        color = xs.text,
                    )
                    Text(
                        text = "星枢手机版（AstralParty-XingShu-Android）源自开源项目 AstralParty-XingShu（星枢），现作为独立手机版仓库持续维护，遵循《AstralParty-XingShu 许可与合理使用条款》。",
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text3,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                XsButton(
                    text = "手机版仓库",
                    onClick = { controller.openExternalBrowser("https://github.com/Breezecaresses/AstralParty-XingShu-Android") },
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.OpenInNew,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
                XsButton(
                    text = "桌面/主仓库",
                    onClick = { controller.openExternalBrowser("https://github.com/Breezecaresses/AstralParty-XingShu") },
                    style = XsButtonStyle.Outline,
                    leadingIcon = Icons.Rounded.OpenInNew,
                    compact = true,
                    modifier = Modifier.weight(1f),
                )
            }

            XsButton(
                text = "星枢网页",
                onClick = { controller.openExternalBrowser("https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/") },
                style = XsButtonStyle.Quiet,
                leadingIcon = Icons.Rounded.Public,
                compact = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Column {
                Text("QQ 群，点击群号即可复制", style = MaterialTheme.typography.bodySmall, color = xs.text3)
                QqGroupRows(controller)
            }
        }
    }
}
