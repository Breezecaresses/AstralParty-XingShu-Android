package app.xingshu.installer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** “还没有解决？” at the end of the self-check page: write, export, copy, ask in a group. */
@Composable
internal fun HelpSection(controller: AppController) {
    val xs = XsPalette
    val help = controller.help
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "还没有解决？")
        XsCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
            HelpRow(
                title = "写一条反馈",
                detail = "不用登录，版本和手机型号会自动带上。和网页、电脑上的问题反馈是同一份。",
                button = "写反馈",
                primary = true,
                onClick = { help.openFeedback(FeedbackSeed()) },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            HelpRow(
                title = "导出诊断包",
                detail = "把运行记录打成一个压缩包，账号、昵称和设备编号会先遮掉。发到群里，作者就能查原因。",
                button = "导出",
                onClick = { help.openBundle() },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            HelpRow(title = "版本信息", detail = help.versionLine(), button = "复制", onClick = { help.copyVersion() })
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            Column(modifier = Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("QQ 群", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = xs.text)
                Text("急着解决时在群里问最快。点击群号即可复制。", style = MaterialTheme.typography.bodySmall, color = xs.text3)
                QqGroupRows(controller)
            }
        }
    }
}

@Composable
private fun HelpRow(title: String, detail: String, button: String, onClick: () -> Unit, primary: Boolean = false) {
    val xs = XsPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = xs.text)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = xs.text3)
        }
        XsButton(text = button, onClick = onClick, style = if (primary) XsButtonStyle.Primary else XsButtonStyle.Outline)
    }
}

/** The three public groups; a tap copies the number. */
@Composable
internal fun QqGroupRows(controller: AppController) {
    val xs = XsPalette
    HelpText.QQ_GROUPS.forEach { group ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "复制群号") { controller.help.copyGroup(group) }
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(group.label, style = MaterialTheme.typography.bodyMedium, color = xs.text2)
            Text(
                group.number,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                color = xs.text,
                modifier = Modifier.weight(1f),
            )
            Text("复制", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = xs.pinkText)
        }
    }
}

/**
 * Height of the scrolling part, in dp. Title, buttons and margins need about 240; in landscape the
 * buttons would otherwise be pushed out of the window.
 */
internal fun bundleTextMost(screenHeight: Int): Int {
    val usual = screenHeight * 55 / 100
    return (screenHeight - 240).coerceIn(minOf(96, usual), usual)
}

/** Says what is collected first, exports on request, and only then offers to send or keep the zip. */
@Composable
internal fun BundleDialog(controller: AppController) {
    val help = controller.help
    val bundle = help.bundle
    if (!bundle.open) return
    val xs = XsPalette
    val packing = bundle.step == BundleDesk.Step.PACKING
    val done = bundle.step == BundleDesk.Step.DONE
    val ready = controller.isPrivilegeReady()
    XsDialog(
        title = if (done) "诊断包已导出" else "导出诊断包",
        onDismissRequest = { bundle.close() },
        scrollable = false,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                if (done) {
                    XsButton(text = "存到手机", onClick = { help.saveBundle() }, style = XsButtonStyle.Outline)
                    XsButton(text = "选择应用发送", onClick = { help.shareBundle() })
                } else {
                    XsButton(text = if (packing) "先关掉" else "取消", onClick = { bundle.close() }, style = XsButtonStyle.Quiet)
                    XsButton(text = if (packing) "正在导出…" else "导出", onClick = { help.packBundle() }, loading = packing)
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = bundleTextMost(LocalConfiguration.current.screenHeightDp).dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val packed = bundle.packed
            if (done && packed != null) {
                Text(packed.fileName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = xs.text)
                Text(
                    "共 ${PayloadDownloadManager.formatBytes(packed.bytes.size.toLong())}，遮掉了 ${packed.hidden} 处。还没有发给任何人。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text2,
                )
                packed.notes.forEach { XsNoteBanner(message = it, tone = XsNoteTone.Neutral) }
                Text(
                    "请把它发到 QQ 群，再说一句出了什么问题。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = xs.text,
                )
            } else {
                Text(
                    "只存在这台手机上，不会自动发出去。版本、渠道和检查结果一定会带上，其余的可以自己选。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = xs.text2,
                )
                BundlePart(
                    title = "星枢插件的运行记录",
                    detail = if (ready) "模组在游戏里不生效、显示不对时最有用。" else "还没有授权，带不上这一项。其余的照常导出。",
                    checked = help.withPlugin && ready,
                    enabled = ready && !packing,
                    onChange = { help.withPlugin = it },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                BundlePart(
                    title = "启动器最近三天的运行记录",
                    detail = "启动器打不开、连不上授权、装不上时最有用。",
                    checked = help.withLauncher,
                    enabled = !packing,
                    onChange = { help.withLauncher = it },
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                Text(
                    "会先遮掉：登录凭证、昵称、玩家编号、房间号、观战码、回放编号、邮箱、手机号、QQ 号、IP 和设备编号。\n不收：聊天内容、截图、回放文件、账号文件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
                if (bundle.error.isNotEmpty()) XsNoteBanner(message = bundle.error, tone = XsNoteTone.Error)
            }
        }
    }
}

@Composable
private fun BundlePart(title: String, detail: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val xs = XsPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) { onChange(it) }
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = xs.text)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = xs.text3)
        }
        XsSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.clearAndSetSemantics {})
    }
}
