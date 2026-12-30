package app.xingshu.installer

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val ALIKE_PAUSE_MS = 400L
private const val SEARCH_PAUSE_MS = 300L
/** The two tabs with the space above them, in dp. */
private const val TABS_HEIGHT = 58

/** 问题反馈: write one, or read everyone's. The list is the same one the website shows. */
@Composable
internal fun FeedbackScreen(controller: AppController) {
    val desk = controller.help.feedback
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val side = if (isTablet) 28.dp else 16.dp

    // Kept here so that looking at one of them and coming back does not lose the place.
    val listState = rememberLazyListState()
    val writeScroll = rememberScrollState()

    // Without this the system pans the whole window on older phones and the submit button is covered.
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(window) {
        val before = window?.attributes?.softInputMode ?: WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
        @Suppress("DEPRECATION")
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { window?.setSoftInputMode(before) }
    }

    // Signing in or out is possible next to this page on tablets.
    LaunchedEffect(controller.platformToken, controller.platformUser?.id) { desk.accountChanged() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // The page around this one already stays clear of the navigation bar.
            .consumeWindowInsets(WindowInsets.navigationBars)
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        // In landscape a keyboard leaves about one line; the tabs make room for it.
        val tabs = maxHeight >= 200.dp
        val room = (maxHeight.value - if (tabs) TABS_HEIGHT else 0).toInt()
        Column(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize()) {
            if (desk.detailId != null) {
                FeedbackDetail(desk, side)
            } else {
                if (tabs) {
                    XsSegmentedControl(
                        items = listOf("写反馈", "大家的反馈"),
                        selectedIndex = if (desk.pane == FeedbackDesk.Pane.WRITE) 0 else 1,
                        onSelect = { if (it == 1) desk.showList() else desk.showWrite() },
                        modifier = Modifier.padding(start = side, end = side, top = 12.dp),
                    )
                }
                when {
                    desk.pane == FeedbackDesk.Pane.LIST -> FeedbackList(desk, side, listState, controller.help::readAccount)
                    desk.sent -> FeedbackSent(controller, desk, side)
                    else -> FeedbackWrite(controller, desk, side, writeScroll, room)
                }
            }
        }
    }
    desk.handling?.let { FeedbackHandleDialog(desk, it) }
}

// ---- Write ----

@Composable
private fun ColumnScope.FeedbackWrite(controller: AppController, desk: FeedbackDesk, side: Dp, scroll: ScrollState, room: Int) {
    val xs = XsPalette
    val draft = desk.draft
    val phone = desk.phone()
    val troubles = desk.troubles()
    val shown = if (desk.checked) troubles else emptyMap()
    var picking by remember { mutableStateOf(false) }
    var attachOpen by remember { mutableStateOf(false) }
    var contactOpen by remember { mutableStateOf(draft.contact.isNotBlank()) }

    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val barStays = FeedbackFacts.barStays(room, typing, desk.alike.size)

    LaunchedEffect(draft.title) {
        delay(ALIKE_PAUSE_MS)
        desk.lookAlike()
    }

    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(scroll)
            .padding(horizontal = side, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FieldLabel("是哪一种问题")
            FeedbackFacts.KINDS.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { kind ->
                        KindTile(kind, picked = draft.kind == kind.id, modifier = Modifier.weight(1f)) {
                            desk.edit { FeedbackFacts.withKind(it, kind.id) }
                        }
                    }
                }
            }
            Trouble(shown["kind"])
        }

        FeedbackField(
            label = "一句话说说怎么了",
            value = draft.title,
            onValueChange = { text -> desk.edit { it.copy(title = text.replace('\n', ' ')) } },
            placeholder = "例如：手牌监视挡住了结束按钮",
            most = FeedbackFacts.TITLE_MOST,
            trouble = shown["title"],
        )

        FeedbackField(
            label = "详细说说",
            value = draft.detail,
            onValueChange = { text -> desk.edit { it.copy(detail = text) } },
            placeholder = "怎么出现的，看到了什么",
            note = "写上对局模式和做了什么，有报错时一并抄下来。",
            most = FeedbackFacts.detailMost(draft.attach, phone),
            trouble = shown["detail"],
            lines = 5,
        )

        Column {
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            FoldRow(
                title = "哪个模组",
                value = draft.modName.ifBlank { "不确定" },
                action = "更改",
                onClick = { picking = true },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            FoldRow(
                title = if (draft.attach) "会一起带上" else "不带版本和手机型号",
                value = if (draft.attach) "$phone，${desk.version()}" else "作者可能需要再问你",
                action = if (attachOpen) "收起" else "展开",
                onClick = { attachOpen = !attachOpen },
            )
            if (attachOpen) {
                Column(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AttachLine("版本", desk.version())
                    AttachLine("手机", phone)
                    XsSwitchRow(
                        checked = draft.attach,
                        onCheckedChange = { on -> desk.edit { it.copy(attach = on) } },
                    ) {
                        Text(
                            "一起带上，查原因会快很多",
                            style = MaterialTheme.typography.bodyMedium,
                            color = xs.text,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            FoldRow(
                title = "联系方式（可以不填）",
                value = draft.contact.ifBlank { "仅管理员可见" },
                action = if (contactOpen) "收起" else "填写",
                onClick = { contactOpen = !contactOpen },
            )
            if (contactOpen || shown["contact"] != null) {
                Column(
                    modifier = Modifier.padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FeedbackField(
                        label = "QQ 号或 UID",
                        value = draft.contact,
                        onValueChange = { text -> desk.edit { it.copy(contact = text.replace('\n', ' ')) } },
                        placeholder = "需要问你细节时用",
                        most = FeedbackFacts.CONTACT_MOST,
                        trouble = shown["contact"],
                    )
                    if (!desk.signedIn) {
                        FeedbackField(
                            label = "昵称（可以不填）",
                            value = draft.name,
                            onValueChange = { text -> desk.edit { it.copy(name = text.replace('\n', ' ').take(FeedbackFacts.NAME_MOST)) } },
                            placeholder = "会显示在反馈下面，所有人可见",
                            most = FeedbackFacts.NAME_MOST,
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = xs.line)
        }
        if (!barStays) FeedbackSendBar(desk, 0.dp, troubles, typing, fixed = false)
    }

    if (barStays) FeedbackSendBar(desk, side, troubles, typing, fixed = true)

    if (picking) {
        TargetSheet(
            mods = controller.help.mods(),
            picked = draft.modId,
            onPick = { target ->
                desk.edit { it.copy(modId = target?.id.orEmpty(), modName = target?.name.orEmpty(), modPicked = true, modGiven = false) }
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/**
 * Always in reach, above the keyboard as well; only where there is no room for it does it follow the
 * form instead. Similar ones fold into one line while typing.
 */
@Composable
private fun FeedbackSendBar(desk: FeedbackDesk, side: Dp, troubles: Map<String, String>, typing: Boolean, fixed: Boolean) {
    val xs = XsPalette
    val focus = LocalFocusManager.current
    val alike = desk.alike.toList()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (fixed) xs.surface else Color.Transparent),
    ) {
        if (fixed) HorizontalDivider(thickness = 1.dp, color = xs.line)
        Column(
            modifier = Modifier.padding(horizontal = side, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (alike.isNotEmpty() && typing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { focus.clearFocus() }
                        .heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsDot(color = xs.yellow, borderColor = xs.onYellow)
                    Text(
                        "可能已经有人写过，有 ${alike.size} 条相似的",
                        style = MaterialTheme.typography.bodyMedium,
                        color = xs.text,
                        modifier = Modifier.weight(1f),
                    )
                    Text("查看", style = MaterialTheme.typography.labelLarge, color = xs.pinkText)
                }
            } else if (alike.isNotEmpty()) {
                Text(
                    if (alike.any { it.voted }) "已加上，不用再写一遍。" else "可能已经有人写过",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                alike.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(role = Role.Button) { desk.openDetail(item.id) }
                                .heightIn(min = 44.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, color = xs.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FeedbackFacts.statusName(item.status)}，${item.upvotes} 人遇到",
                                style = MaterialTheme.typography.bodySmall,
                                color = xs.text3,
                            )
                        }
                        MeTooButton(desk, item)
                    }
                }
            }
            if (desk.actionError.isNotEmpty()) Trouble(desk.actionError)
            if (desk.sendError.isNotEmpty()) Trouble(desk.sendError)
            if (desk.checked && troubles.isNotEmpty()) {
                Trouble("还差：" + troubles.keys.joinToString("、") { TROUBLE_NAMES[it].orEmpty() })
            }
            Text(
                if (typing) "标题和说明所有人都看得到，请勿写账号密码。"
                else "标题和说明所有人都看得到，联系方式只有管理员看得到，请勿写账号密码等私人内容。",
                style = MaterialTheme.typography.bodySmall,
                color = xs.text3,
            )
            XsButton(
                text = if (desk.sending) "正在提交…" else "提交问题反馈",
                onClick = {
                    focus.clearFocus()
                    desk.submit()
                },
                loading = desk.sending,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            )
        }
    }
}

private val TROUBLE_NAMES = mapOf("kind" to "哪一种问题", "title" to "一句话说说怎么了", "detail" to "详细说说", "contact" to "联系方式")

@Composable
private fun ColumnScope.FeedbackSent(controller: AppController, desk: FeedbackDesk, side: Dp) {
    val xs = XsPalette
    LaunchedEffect(Unit) { desk.sentShown() }
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = side, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "已提交",
            style = MaterialTheme.typography.displayMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Black, fontSize = 28.sp, lineHeight = 36.sp),
            color = xs.text,
        )
        desk.sentItem?.let { Text("“${it.title}”", style = MaterialTheme.typography.bodyLarge, color = xs.text2) }
        Text(
            "处理进度和官方回复会显示在“我提交的”里。闪退、不生效这类问题，再把诊断包发到群里，查起来会快很多。",
            style = MaterialTheme.typography.bodyMedium,
            color = xs.text3,
        )
        Spacer(modifier = Modifier.height(4.dp))
        XsButton(text = "查看这条", onClick = { desk.openSent() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
        XsButton(
            text = "导出诊断包发到群里",
            onClick = { controller.help.openBundle() },
            style = XsButtonStyle.Outline,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        )
    }
}

@Composable
private fun KindTile(kind: FeedbackFacts.Kind, picked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val xs = XsPalette
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (picked) xs.tile else xs.surface,
        border = BorderStroke(1.5.dp, if (picked) xs.outlineStrong else xs.line),
        shadowElevation = 0.dp,
        modifier = modifier
            .heightIn(min = 64.dp)
            .semantics { selected = picked },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (picked) XsDot()
                Text(kind.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp), color = xs.text)
            }
            Text(kind.hint, style = MaterialTheme.typography.bodySmall, color = xs.text3)
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp), color = XsPalette.text)
}

@Composable
private fun Trouble(text: String?) {
    if (!text.isNullOrEmpty()) Text(text, style = MaterialTheme.typography.bodySmall, color = XsPalette.pinkText)
}

@Composable
private fun AttachLine(name: String, value: String) {
    val xs = XsPalette
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(name, style = MaterialTheme.typography.bodySmall, color = xs.text3)
        Text(value, style = MaterialTheme.typography.bodySmall, color = xs.text)
    }
}

@Composable
private fun FoldRow(title: String, value: String, action: String, onClick: () -> Unit) {
    val xs = XsPalette
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = xs.text)
            Text(value, style = MaterialTheme.typography.bodySmall, color = xs.text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(action, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = xs.pinkText)
    }
}

/** Text box of the design system's outline style. Never cuts what was typed; it says what is too long. */
@Composable
private fun FeedbackField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    most: Int,
    trouble: String? = null,
    note: String? = null,
    lines: Int = 1,
) {
    val xs = XsPalette
    val length = value.trim().length
    val said = trouble ?: if (length > most) "最多 $most 个字。" else null
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = xs.text3) },
            textStyle = MaterialTheme.typography.bodyMedium,
            isError = said != null,
            minLines = lines,
            maxLines = if (lines == 1) 3 else 12,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = xs.outlineStrong,
                unfocusedBorderColor = xs.outline,
                errorBorderColor = xs.pinkText,
                focusedTextColor = xs.text,
                unfocusedTextColor = xs.text,
                errorTextColor = xs.text,
                focusedContainerColor = xs.surface,
                unfocusedContainerColor = xs.surface,
                errorContainerColor = xs.surface,
                cursorColor = xs.pink,
                errorCursorColor = xs.pink,
            ),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
        if (said != null || note != null || length > most * 4 / 5) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(modifier = Modifier.weight(1f)) {
                    if (said != null) Trouble(said)
                    else if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = xs.text3)
                }
                if (length > most * 4 / 5) {
                    Text("$length / $most", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = if (length > most) xs.pinkText else xs.text3)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetSheet(mods: List<FeedbackTarget>, picked: String, onPick: (FeedbackTarget?) -> Unit, onDismiss: () -> Unit) {
    val xs = XsPalette
    var word by remember { mutableStateOf("") }
    val found = FeedbackFacts.targetsFor(mods, word)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = xs.surface,
        contentColor = xs.text,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.75f).dp)
                .imePadding()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("哪个模组", style = MaterialTheme.typography.headlineSmall, color = xs.text)
            XsSearchField(value = word, onValueChange = { word = it }, placeholder = "搜索模组")
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 20.dp)) {
                if (word.isBlank()) item(key = "none") { TargetRow("不确定", null, picked.isEmpty()) { onPick(null) } }
                items(found, key = { it.id }) { target ->
                    TargetRow(target.name, if (target.enabled) "在用" else null, target.id == picked) { onPick(target) }
                }
                if (found.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "没有找到这个模组。可以选“不确定”，在说明里写上它的名字。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = xs.text3,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetRow(name: String, tag: String?, picked: Boolean, onClick: () -> Unit) {
    val xs = XsPalette
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.RadioButton, onClick = onClick)
                .heightIn(min = 50.dp)
                .semantics { selected = picked },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (picked) XsDot()
            Text(
                name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (picked) FontWeight.Bold else FontWeight.Normal, fontSize = 15.sp),
                color = xs.text,
                modifier = Modifier.weight(1f),
            )
            if (tag != null) XsTag(tag)
        }
        HorizontalDivider(thickness = 1.dp, color = xs.line)
    }
}

// ---- Read ----

@Composable
private fun ColumnScope.FeedbackList(desk: FeedbackDesk, side: Dp, state: LazyListState, onReadAccount: () -> Unit) {
    val xs = XsPalette
    val mineOnly = desk.filter == FeedbackFacts.MINE
    val nearEnd by remember {
        derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 4 }
    }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(desk.query) {
        if (first) {
            first = false
            return@LaunchedEffect
        }
        delay(SEARCH_PAUSE_MS)
        desk.reload()
    }
    LaunchedEffect(nearEnd, desk.items.size, desk.hasMore) {
        if (nearEnd && !mineOnly && desk.moreError.isEmpty()) desk.loadMore()
    }

    Column(
        modifier = Modifier.padding(start = side, end = side, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!mineOnly) XsSearchField(value = desk.query, onValueChange = desk::search, placeholder = "搜索标题和说明")
        XsFilterStrip(
            items = FeedbackFacts.FILTERS.map { (key, name) ->
                val count = desk.counts[key] ?: 0
                key to when {
                    key == FeedbackFacts.MINE -> if (desk.news) "$name，有新进展" else name
                    count > 0 -> "$name $count"
                    else -> name
                }
            },
            selectedKey = desk.filter,
            onSelect = desk::choose,
        )
        HorizontalDivider(thickness = 1.5.dp, color = xs.text)
    }

    LazyColumn(
        state = state,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = side, end = side, bottom = 28.dp),
    ) {
        if (mineOnly) {
            val rows = desk.mineRows
            if (rows.isEmpty() && !desk.ownerKnown) {
                item(key = "unknown") {
                    ListSaying("账号还没有读到。", "连上网络、读到账号以后，这里会列出你在这台手机上写过的反馈。", "重试", onReadAccount)
                }
            } else if (rows.isEmpty()) {
                item(key = "empty") {
                    ListSaying("还没有在这台手机上写过反馈。", "遇到问题时点击“写反馈”，处理进度和官方回复会显示在这里。不登录也可以写。", "写反馈", desk::showWrite)
                }
            } else {
                items(rows, key = { it.mine.id }) { row -> MineItem(desk, row) }
            }
            item(key = "note") {
                Text(
                    "这里只有在这台手机上写的。在网页或电脑上写的，请到那边的“我提交的”里查看。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    modifier = Modifier.padding(top = 14.dp),
                )
            }
            return@LazyColumn
        }
        items(desk.items, key = { it.id }) { item ->
            ListItem(
                title = item.title,
                status = item.status,
                place = item.modName,
                at = item.createdAt,
                replied = item.reply.isNotBlank(),
                upvotes = item.upvotes,
                news = false,
                onClick = { desk.openDetail(item.id) },
            )
        }
        item(key = "foot") {
            val narrowed = desk.query.isNotBlank() || desk.filter != FeedbackFacts.ALL
            when {
                desk.loading -> ListSaying("正在读取反馈…")
                desk.loadError.isNotEmpty() -> ListSaying(desk.loadError, null, "重试", desk::reload)
                desk.items.isEmpty() && narrowed -> ListSaying("没有找到符合条件的反馈。", null, "查看全部") {
                    desk.search("")
                    if (desk.filter == FeedbackFacts.ALL) desk.reload() else desk.choose(FeedbackFacts.ALL)
                }
                desk.items.isEmpty() -> ListSaying("暂无反馈。", "遇到问题时点击“写反馈”，处理进度和官方回复会显示在这里。不登录也可以写。", "写反馈", desk::showWrite)
                desk.moreError.isNotEmpty() -> ListSaying(desk.moreError, null, "重试", desk::loadMore)
                desk.hasMore || desk.loadingMore -> ListSaying("正在读取后面的…")
            }
        }
    }
}

@Composable
private fun ListSaying(text: String, more: String? = null, button: String? = null, onClick: () -> Unit = {}) {
    val xs = XsPalette
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp), color = xs.text)
        if (more != null) Text(more, style = MaterialTheme.typography.bodyMedium, color = xs.text3)
        if (button != null) XsButton(text = button, onClick = onClick, style = XsButtonStyle.Outline, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun statusTone(status: String) = when (status) {
    "investigating" -> XsTagTone.Attention
    "resolved" -> XsTagTone.Ok
    else -> XsTagTone.Plain
}

@Composable
private fun ago(seconds: Long): String = FeedbackFacts.agoOf(seconds, System.currentTimeMillis() / 1000L)

@Composable
private fun ListItem(
    title: String,
    status: String,
    place: String,
    at: Long,
    replied: Boolean,
    upvotes: Int,
    news: Boolean,
    onClick: () -> Unit,
    lost: String? = null,
) {
    val xs = XsPalette
    Column(modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)) {
        Column(modifier = Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (news) XsDot(size = 9.dp, color = xs.yellow, borderColor = xs.onYellow)
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                    color = xs.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (upvotes > 0) {
                    Text("$upvotes 人遇到", style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = xs.text3)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                XsTag(FeedbackFacts.statusName(status), tone = statusTone(status))
                if (replied) XsTag("官方已回复", tone = XsTagTone.Dark)
                if (place.isNotBlank()) {
                    Text(
                        place,
                        style = MaterialTheme.typography.bodySmall,
                        color = xs.text2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Text(ago(at), style = MaterialTheme.typography.bodySmall, color = xs.text3, maxLines = 1)
            }
            if (lost != null) Text(lost, style = MaterialTheme.typography.bodySmall, color = xs.text3)
        }
        HorizontalDivider(thickness = 1.dp, color = xs.line)
    }
}

private fun lostText(row: FeedbackDesk.MineRow): String? = when {
    row.item != null -> null
    row.lost == FeedbackDesk.Lost.FAILED -> "没有读到最新进度，写着的是上次读到的。"
    row.lost == FeedbackDesk.Lost.GONE -> "没有读到最新进度，这一条可能已经删除。"
    else -> "正在读取最新进度…"
}

@Composable
private fun MineItem(desk: FeedbackDesk, row: FeedbackDesk.MineRow) {
    ListItem(
        title = row.mine.title,
        status = row.mine.status,
        place = row.item?.modName.orEmpty(),
        at = row.mine.at,
        replied = row.mine.repliedAt > 0L,
        upvotes = row.item?.upvotes ?: 0,
        news = row.mine.hasNews,
        onClick = { desk.openDetail(row.mine.id) },
        lost = lostText(row),
    )
}

// ---- One of them ----

@Composable
private fun MeTooButton(desk: FeedbackDesk, item: FeedbackItem) {
    XsButton(
        text = if (item.voted) "已加上" else "我也是",
        onClick = { desk.vote(item.id) },
        style = if (item.voted) XsButtonStyle.Quiet else XsButtonStyle.Outline,
        loading = desk.voting == item.id,
        enabled = desk.voting == null,
    )
}

@Composable
private fun FeedbackDetail(desk: FeedbackDesk, side: Dp) {
    val xs = XsPalette
    val item = desk.detail()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = side, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (item == null) {
            val row = desk.mineRows.firstOrNull { it.mine.id == desk.detailId }
            if (row == null) {
                ListSaying("没有找到这条反馈。", "它可能已经删除。", "返回清单") { desk.showList() }
                return@Column
            }
            XsTag(FeedbackFacts.statusName(row.mine.status), tone = statusTone(row.mine.status))
            DetailTitle(row.mine.title)
            Text(lostText(row).orEmpty(), style = MaterialTheme.typography.bodyMedium, color = xs.text3)
            if (row.lost != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    XsButton(text = "重新读取", onClick = { desk.readMine() }, style = XsButtonStyle.Outline)
                    if (row.lost == FeedbackDesk.Lost.GONE) {
                        XsButton(
                            text = "不再显示",
                            onClick = {
                                desk.stepBack()
                                desk.forget(row.mine.id)
                            },
                            style = XsButtonStyle.Quiet,
                        )
                    }
                }
            }
            return@Column
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            XsTag(FeedbackFacts.statusName(item.status), tone = statusTone(item.status))
            XsTag(FeedbackFacts.kindName(item.kind))
        }
        DetailTitle(item.title)
        Text(
            listOf(
                item.authorName.ifBlank { "没有留名字" } + if (item.canManage && item.authorUid > 0) "（UID ${item.authorUid}）" else "",
                ago(item.createdAt),
            ).filter { it.isNotBlank() }.joinToString("，"),
            style = MaterialTheme.typography.bodySmall,
            color = xs.text3,
        )
        Column {
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            DetailLine("哪里有问题", item.modName.ifBlank { "不确定" })
            DetailLine("在哪里遇到", FeedbackFacts.platformName(item.platform))
            DetailLine("版本", item.appVersion)
            if (item.canManage) DetailLine("联系方式", item.contact)
        }
        SelectionContainer { Text(item.detail, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 24.sp), color = xs.text) }

        if (item.reply.isNotBlank()) {
            XsCard(cornerRadius = 14.dp, containerColor = xs.tile, borderColor = Color.Transparent, contentPadding = PaddingValues(14.dp)) {
                Text(
                    listOf(item.repliedBy.ifBlank { "星枢官方" }, ago(item.repliedAt)).filter { it.isNotBlank() }.joinToString("，"),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = xs.tileFg,
                )
                SelectionContainer { Text(item.reply, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp), color = xs.text) }
            }
        } else {
            Text(
                if (item.status == "open") "已收到，尚未回复。" else "${FeedbackFacts.statusName(item.status)}，没有写回复。",
                style = MaterialTheme.typography.bodyMedium,
                color = xs.text3,
            )
        }

        if (desk.actionError.isNotEmpty()) Trouble(desk.actionError)
        if (desk.confirmDelete) {
            Text("删除以后不能恢复，网页上也看不到了。", style = MaterialTheme.typography.bodyMedium, color = xs.text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                XsButton(text = "先不删除", onClick = { desk.confirmDelete = false }, style = XsButtonStyle.Quiet, enabled = !desk.deleting)
                XsButton(
                    text = if (desk.deleting) "正在删除…" else "确定删除",
                    onClick = { desk.delete(item.id) },
                    style = XsButtonStyle.Danger,
                    loading = desk.deleting,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MeTooButton(desk, item)
                if (item.canManage) {
                    XsButton(text = if (item.reply.isBlank()) "处理这一条" else "修改回复", onClick = { desk.startHandling(item) })
                }
                if (item.canDelete) XsButton(text = "删除", onClick = { desk.confirmDelete = true }, style = XsButtonStyle.Danger)
            }
            if (item.upvotes > 0) {
                Text("已有 ${item.upvotes} 人遇到同样的问题。", style = MaterialTheme.typography.bodySmall, color = xs.text3)
            }
        }
    }
}

@Composable
private fun DetailTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 30.sp),
        color = XsPalette.text,
    )
}

@Composable
private fun DetailLine(name: String, value: String) {
    if (value.isBlank()) return
    val xs = XsPalette
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(name, style = MaterialTheme.typography.bodySmall, color = xs.text3, modifier = Modifier.widthIn(min = 72.dp))
        Text(value, style = MaterialTheme.typography.bodySmall, color = xs.text, modifier = Modifier.weight(1f))
    }
    HorizontalDivider(thickness = 1.dp, color = xs.line)
}

/** Shown to administrators only; the service checks the account again. */
@Composable
private fun FeedbackHandleDialog(desk: FeedbackDesk, item: FeedbackItem) {
    val xs = XsPalette
    var status by remember(item.id) { mutableStateOf(item.status) }
    var reply by remember(item.id) { mutableStateOf(item.reply) }
    XsDialog(
        title = "处理问题反馈",
        onDismissRequest = { desk.startHandling(null) },
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                XsButton(text = "取消", onClick = { desk.startHandling(null) }, style = XsButtonStyle.Quiet, enabled = !desk.handleBusy)
                XsButton(
                    text = if (desk.handleBusy) "正在保存…" else "保存回复",
                    onClick = { desk.saveHandling(status, reply) },
                    loading = desk.handleBusy,
                )
            }
        },
    ) {
        Text(item.title, style = MaterialTheme.typography.bodyMedium, color = xs.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        XsFilterStrip(items = FeedbackFacts.STATUSES, selectedKey = status, onSelect = { status = it })
        FeedbackField(
            label = "官方回复",
            value = reply,
            onValueChange = { reply = it },
            placeholder = "写给提交的人",
            note = "所有人都看得到；留空表示清空回复。",
            most = FeedbackFacts.DETAIL_MOST,
            lines = 4,
        )
        if (desk.handleError.isNotEmpty()) Trouble(desk.handleError)
    }
}
