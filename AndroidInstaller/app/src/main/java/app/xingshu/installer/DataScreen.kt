package app.xingshu.installer

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private const val WEB_HUB_ORIGIN = "https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub"

/**
 * 1:1 mobile & tablet port of Desktop XingShu Hub `DataPage` (`IndexPages.tsx`).
 * Combines 4 Match/Stats entries, 2x2 alternating Paper/Night Codex checkerboard,
 * 7-day Hot Heroes horizontal bar chart, and personal career summary.
 */
@Composable
internal fun DataScreen(controller: AppController) {
    val xs = XsPalette
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    val codex = controller.codexBundle

    LaunchedEffect(Unit) {
        controller.refreshHotHeroesIfStale()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = if (isTablet) 16.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        XsPageHeader(
            title = "数据",
            subtitle = "对战复盘、全服角色统计、UID 战绩查询与离线图鉴（v${codex.version}）",
        )

        if (isTablet) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1.15f),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    DataMatchEntriesSection(controller)
                    DataCodexCheckerboardSection(controller, codex)
                }
                Column(
                    modifier = Modifier.weight(0.85f),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    DataHotHeroesCard(controller)
                    DataPersonalSummaryCard(controller)
                }
            }
        } else {
            DataMatchEntriesSection(controller)
            DataCodexCheckerboardSection(controller, codex)
            DataHotHeroesCard(controller)
            DataPersonalSummaryCard(controller)
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun DataMatchEntriesSection(controller: AppController) {
    val xs = XsPalette
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "对局与统计")
        XsCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            XsHairlineRow(
                title = "回放分析",
                subtitle = "输入对局编号或上传 .rep 录像，查看总览、经济转账、逐步棋盘与筹码",
                glyphPaths = XsGlyphs.forPage("replay"),
                onClick = {
                    controller.openSubPage(SubPage.WebPortal("回放分析", "$WEB_HUB_ORIGIN/player/replay"))
                },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            XsHairlineRow(
                title = "全服统计",
                subtitle = "角色胜率与选取率、各难度/地图/号位分布、热门组合与海报导出",
                glyphPaths = XsGlyphs.forPage("ranking"),
                onClick = {
                    controller.openSubPage(SubPage.WebPortal("全服统计", "$WEB_HUB_ORIGIN/stats"))
                },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            XsHairlineRow(
                title = "玩家战绩与 UID 查询",
                subtitle = "查看已同步的个人对局，或免登录输入任意 UID 查询战绩与角色",
                glyphPaths = XsGlyphs.forPage("profile"),
                onClick = {
                    controller.openSubPage(SubPage.WebPortal("玩家战绩", "$WEB_HUB_ORIGIN/stats/me"))
                },
            )
            HorizontalDivider(thickness = 1.dp, color = xs.line)
            XsHairlineRow(
                title = "我的星枢主页与名片",
                subtitle = "星枢平台资料、已绑定游戏账号、收藏夹与分享名片生成（自动同步登录态）",
                glyphPaths = XsGlyphs.forPage("matches"),
                onClick = {
                    controller.openSubPage(SubPage.WebPortal("星枢主页", "$WEB_HUB_ORIGIN/account"))
                },
            )
        }
    }
}

/**
 * Desktop Hub signature 2x2 alternating raised-dark (yellow glyph) & tinted-tile Codex grid.
 */
@Composable
private fun DataCodexCheckerboardSection(
    controller: AppController,
    codex: CodexBundle,
) {
    val xs = XsPalette
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "离线图鉴", rightText = "v${codex.version} · 资源 ${codex.resourceVersion}")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CodexGridTile(
                    title = "角色",
                    countText = "${codex.characters.size} 位",
                    glyphPaths = XsGlyphs.forPage("characters"),
                    dark = true,
                    onClick = { controller.openSubPage(SubPage.Codex("characters")) },
                    modifier = Modifier.weight(1f),
                )
                CodexGridTile(
                    title = "卡牌",
                    countText = "${codex.cards.size} 张",
                    glyphPaths = XsGlyphs.forPage("cards"),
                    dark = false,
                    onClick = { controller.openSubPage(SubPage.Codex("cards")) },
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CodexGridTile(
                    title = "筹码",
                    countText = "${codex.chips.size} 枚",
                    glyphPaths = XsGlyphs.forPage("chips"),
                    dark = false,
                    onClick = { controller.openSubPage(SubPage.Codex("chips")) },
                    modifier = Modifier.weight(1f),
                )
                CodexGridTile(
                    title = "地图与场地",
                    countText = "${codex.maps.size} 张",
                    glyphPaths = XsGlyphs.forPage("maps"),
                    dark = true,
                    onClick = { controller.openSubPage(SubPage.Codex("maps")) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CodexGridTile(
    title: String,
    countText: String,
    glyphPaths: List<String>,
    dark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (dark) xs.raised else xs.tile,
        contentColor = if (dark) xs.onRaised else xs.tileFg,
        shadowElevation = 0.dp,
        modifier = modifier.height(92.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                XsVectorGlyph(
                    paths = glyphPaths,
                    tint = if (dark) xs.yellow else xs.text,
                    size = 22.dp,
                )
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (dark) xs.onRaised2 else xs.text3,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Black,
                ),
                color = if (dark) xs.onRaised else xs.text,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DataHotHeroesCard(controller: AppController) {
    val xs = XsPalette
    val heroes = controller.hotHeroes.toList()
    val maxPct = (heroes.maxOfOrNull { it.pickRatePct } ?: 10f).coerceAtLeast(1f)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(
            title = "近 7 天热门角色",
            rightText = if (controller.hotHeroesLoading) "更新中…" else "全服采样",
        )
        XsCard(contentPadding = PaddingValues(16.dp)) {
            if (heroes.isEmpty()) {
                Text(
                    text = if (controller.hotHeroesLoading) "正在拉取近 7 天热门角色统计…" else "点击进入「全服统计」查看完整角色排行与胜率。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    heroes.forEachIndexed { idx, hero ->
                        val barFrac = (hero.pickRatePct / maxPct).coerceIn(0.08f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${idx + 1}. ${hero.name}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = xs.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = String.format("选取 %.1f%% · 胜率 %.1f%%", hero.pickRatePct, hero.winRatePct),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = xs.text3,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(xs.tile),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(barFrac)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (idx == 0) xs.pink else xs.primaryBg),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DataPersonalSummaryCard(controller: AppController) {
    val xs = XsPalette
    val bound = controller.boundSession
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        XsSectionHeader(title = "云端账号同步")
        XsCard(
            onClick = { controller.openSubPage(SubPage.GameAccounts) },
            contentPadding = PaddingValues(16.dp),
        ) {
            if (bound != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "${bound.nick.ifBlank { "星枢玩家" }} (UID ${bound.uid})",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = xs.text,
                        )
                        Text(
                            text = controller.cloudSummary.ifBlank { "已连接云端会话 · 点击管理渠道同步与 QQ 绑定" },
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                    XsTag(bound.platform.ifBlank { "已同步" }, tone = XsTagTone.Ok)
                }
            } else {
                Text(
                    text = "尚未绑定云端游戏账号",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = xs.text,
                )
                Text(
                    text = "点此前往「游戏账号」完成登录、抓包取票或 QQ 机器人绑定，解锁个人生涯与观战同步。",
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                )
            }
        }
    }
}

/**
 * Fully offline 4-book Codex sub-page (Characters 38 / Cards 79 / Chips 100 / Maps 30).
 */
@Composable
internal fun CodexScreen(
    controller: AppController,
    book: String,
) {
    val xs = XsPalette
    val codex = controller.codexBundle
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    var query by remember(book) { mutableStateOf("") }
    var subFilter by remember(book) { mutableStateOf("all") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        XsSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = when (book) {
                "characters" -> "搜索角色名称、称号或技能…"
                "cards" -> "搜索卡牌名称、编号或效果…"
                "chips" -> "搜索筹码名称、品质或效果…"
                else -> "搜索地图名称或机制…"
            },
        )

        if (book == "cards") {
            XsFilterStrip(
                items = listOf("all" to "全部", "attack" to "攻击", "defense" to "防御", "effect" to "效果", "dedicated" to "专属"),
                selectedKey = subFilter,
                onSelect = { subFilter = it },
            )
        } else if (book == "chips") {
            XsFilterStrip(
                items = listOf("all" to "全部品质", "1" to "普通", "2" to "稀有", "3" to "史诗", "4" to "传说"),
                selectedKey = subFilter,
                onSelect = { subFilter = it },
            )
        }

        val q = query.trim().lowercase()
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (book) {
                "characters" -> {
                    val items = codex.characters.filter {
                        q.isEmpty() || it.name.lowercase().contains(q) || it.title.lowercase().contains(q) ||
                            it.skills.any { s -> s.name.lowercase().contains(q) || s.desc.lowercase().contains(q) }
                    }
                    items(items, key = { it.id }) { ch ->
                        XsCard(cornerRadius = 16.dp, contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.name,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.Black,
                                        ),
                                        color = xs.text,
                                    )
                                    if (ch.title.isNotBlank()) {
                                        Text(ch.title, style = MaterialTheme.typography.labelSmall, color = xs.text3)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    XsTag("HP ${ch.hp}", tone = XsTagTone.Ok)
                                    XsTag("攻 ${ch.atk}", tone = XsTagTone.CatCard)
                                    XsTag("防 ${ch.def}", tone = XsTagTone.CatTool)
                                }
                            }
                            ch.skills.forEach { sk ->
                                HorizontalDivider(thickness = 1.dp, color = xs.line)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = sk.name + if (sk.cd > 0) "（冷却 ${sk.cd} 回合）" else "",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = xs.text,
                                    )
                                    if (sk.desc.isNotBlank()) {
                                        Text(sk.desc, style = MaterialTheme.typography.bodySmall, color = xs.text2)
                                    }
                                }
                            }
                        }
                    }
                }

                "cards" -> {
                    val items = codex.cards.filter { card ->
                        val catOk = subFilter == "all" || card.categoryKey() == subFilter
                        val qOk = q.isEmpty() || card.name.lowercase().contains(q) || card.number.lowercase().contains(q) || card.desc.lowercase().contains(q)
                        catOk && qOk
                    }
                    items(items, key = { it.id }) { card ->
                        XsCard(cornerRadius = 16.dp, contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = card.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = xs.text,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    XsTag(
                                        card.typeLabel(),
                                        tone = when (card.categoryKey()) {
                                            "attack" -> XsTagTone.CatCard
                                            "defense" -> XsTagTone.CatTool
                                            "dedicated" -> XsTagTone.Attention
                                            else -> XsTagTone.CatVoice
                                        },
                                    )
                                    XsTag("${card.cost} 费", tone = XsTagTone.Plain)
                                }
                            }
                            if (card.desc.isNotBlank()) {
                                Text(card.desc, style = MaterialTheme.typography.bodySmall, color = xs.text2)
                            }
                        }
                    }
                }

                "chips" -> {
                    val items = codex.chips.filter { ch ->
                        val qOk = q.isEmpty() || ch.name.lowercase().contains(q) || ch.desc.lowercase().contains(q)
                        val fOk = subFilter == "all" || ch.quality.toString() == subFilter
                        qOk && fOk
                    }
                    items(items, key = { it.id }) { ch ->
                        XsCard(cornerRadius = 16.dp, contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = ch.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = xs.text,
                                    modifier = Modifier.weight(1f),
                                )
                                XsTag(
                                    ch.qualityName.ifBlank { "品质 ${ch.quality}" },
                                    tone = when (ch.quality) {
                                        4 -> XsTagTone.Attention
                                        3 -> XsTagTone.CatVoice
                                        2 -> XsTagTone.CatTool
                                        else -> XsTagTone.Plain
                                    },
                                )
                            }
                            if (ch.desc.isNotBlank()) {
                                Text(ch.desc, style = MaterialTheme.typography.bodySmall, color = xs.text2)
                            }
                        }
                    }
                }

                else -> {
                    val items = codex.maps.filter { mp ->
                        q.isEmpty() || mp.name.lowercase().contains(q) || mp.desc.lowercase().contains(q)
                    }
                    items(items, key = { it.id }) { mp ->
                        XsCard(cornerRadius = 16.dp, contentPadding = PaddingValues(14.dp)) {
                            Text(
                                text = mp.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Black,
                                ),
                                color = xs.text,
                            )
                            if (mp.desc.isNotBlank()) {
                                Text(mp.desc, style = MaterialTheme.typography.bodySmall, color = xs.text2)
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

/**
 * Theme- and session-synced embedded official XingShu Web Portal view for full Replay Analyzer,
 * Global Stats (18 hero sorts + poster export), Player UID Lookup, and Platform Account Hub.
 *
 * Uses a zero-network same-origin bootstrap on `https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/`
 * to write `xingshu.ui.scheme`, `xingshu.platform.token` (Platform Account), and
 * `xingshu.web.cloudToken` / `xingshu.web.cloudSession` (Game Cloud Account) into `localStorage`
 * BEFORE React mounts, eliminating double login and theme flash.
 * Strictly restricted to official host `astralparty-xingshu.lanxichaxu.cn`; external URLs open in system browser.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebPortalScreen(
    controller: AppController,
    url: String,
    isDark: Boolean,
) {
    val xs = XsPalette
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val schemeValue = if (isDark) "dark" else "light"
    val platformTok = controller.platformToken.trim()
    val cloudTok = controller.boundSession?.token?.trim().orEmpty()
    val cloudUid = controller.boundSession?.uid?.trim().orEmpty()
    val hasSyncedAccount = platformTok.isNotEmpty() || cloudTok.isNotEmpty()

    val safeTargetUrl = remember(url) {
        val parsed = runCatching { Uri.parse(url) }.getOrNull()
        if (parsed != null && parsed.scheme == "https" && parsed.host?.equals("astralparty-xingshu.lanxichaxu.cn", ignoreCase = true) == true) {
            url
        } else {
            "$WEB_HUB_ORIGIN/stats"
        }
    }

    val bootstrapHtml = remember(safeTargetUrl, schemeValue, platformTok, cloudTok, cloudUid) {
        buildWebPortalBootstrapHtml(
            targetUrl = safeTargetUrl,
            scheme = schemeValue,
            platformToken = platformTok,
            cloudToken = cloudTok,
            cloudUid = cloudUid,
            bgHex = if (isDark) "#181523" else "#f6f5fa",
        )
    }

    BackHandler(enabled = webViewRef?.canGoBack() == true) {
        webViewRef?.goBack()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Minimal utility ribbon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(xs.surface)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = buildString {
                    append("星枢官方数据")
                    if (hasSyncedAccount) append(" · 已同步账号")
                    append(" · ")
                    append(if (isDark) "夜色" else "纸面")
                },
                style = MaterialTheme.typography.labelSmall,
                color = xs.text3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row {
                IconButton(
                    onClick = { webViewRef?.reload() },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = xs.text2, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        val current = webViewRef?.url?.takeIf { it.startsWith("https://") } ?: safeTargetUrl
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(current))) }
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = "在浏览器打开", tint = xs.text2, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                color = xs.pink,
                trackColor = xs.line,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        } else {
            HorizontalDivider(thickness = 1.dp, color = xs.line)
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url ?: return false
                            val host = target.host.orEmpty().lowercase()
                            if (host == "astralparty-xingshu.lanxichaxu.cn") {
                                return false
                            }
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, target)) }
                            return true
                        }

                        override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                            if (finishedUrl != null && finishedUrl.startsWith("https://astralparty-xingshu.lanxichaxu.cn/")) {
                                view?.evaluateJavascript(
                                    "try{if(localStorage.getItem('xingshu.ui.scheme')!=='$schemeValue'){localStorage.setItem('xingshu.ui.scheme','$schemeValue');document.documentElement.dataset.xsScheme='$schemeValue';}}catch(e){}",
                                    null,
                                )
                            }
                        }
                    }
                    // Same-origin synchronous bootstrap injects theme + platform & game cloud tokens
                    // into localStorage BEFORE the React SPA initializes, then replaces location.
                    loadDataWithBaseURL(
                        "$WEB_HUB_ORIGIN/",
                        bootstrapHtml,
                        "text/html",
                        "UTF-8",
                        null,
                    )
                    webViewRef = this
                }
            },
            update = { view ->
                view.evaluateJavascript(
                    "try{localStorage.setItem('xingshu.ui.scheme','$schemeValue');document.documentElement.dataset.xsScheme='$schemeValue';}catch(e){}",
                    null,
                )
            },
        )
    }
}

internal fun buildWebPortalBootstrapHtml(
    targetUrl: String,
    scheme: String,
    platformToken: String,
    cloudToken: String,
    cloudUid: String,
    bgHex: String,
): String {
    val jsTarget = MiniJson.stringify(targetUrl)
    val jsScheme = MiniJson.stringify(scheme)
    val jsPlatformTok = MiniJson.stringify(platformToken)
    val jsCloudTok = MiniJson.stringify(cloudToken)
    val jsCloudUid = MiniJson.stringify(cloudUid)
    return """<!doctype html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:$bgHex;}</style>
<script>
(function(){
  try {
    localStorage.setItem('xingshu.ui.scheme', $jsScheme);
    var pTok = $jsPlatformTok;
    if (pTok) {
      localStorage.setItem('xingshu.platform.token', pTok);
      localStorage.setItem('xingshu.android.syncedPlatform', '1');
      sessionStorage.removeItem('xingshu.platform.token');
      localStorage.removeItem('xingshu.platform.temporaryLogin');
    } else if (localStorage.getItem('xingshu.android.syncedPlatform') === '1') {
      localStorage.removeItem('xingshu.platform.token');
      localStorage.removeItem('xingshu.android.syncedPlatform');
    }
    var cTok = $jsCloudTok;
    if (cTok) {
      localStorage.setItem('xingshu.web.cloudToken', cTok);
      localStorage.setItem('xingshu.web.cloudSession', 'saved:android-launcher');
      localStorage.setItem('xingshu.android.syncedCloud', '1');
      sessionStorage.removeItem('xingshu.web.cloudToken');
    } else if (localStorage.getItem('xingshu.android.syncedCloud') === '1') {
      localStorage.removeItem('xingshu.web.cloudToken');
      localStorage.removeItem('xingshu.web.cloudSession');
      localStorage.removeItem('xingshu.android.syncedCloud');
    }
    var cUid = $jsCloudUid;
    if (cUid && !localStorage.getItem('xingshu.public.lastUid')) {
      localStorage.setItem('xingshu.public.lastUid', cUid);
    }
  } catch (e) {}
  window.location.replace($jsTarget);
})();
</script>
</head><body></body></html>"""
}
