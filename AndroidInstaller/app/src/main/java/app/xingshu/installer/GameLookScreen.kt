package app.xingshu.installer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 1:1 mobile & tablet port of Desktop XingShu Hub `GameLookPage.tsx` + `CardArtLookSection.tsx`.
 * Top segmented switcher: 大厅背景 | 自定义手牌 (N)
 */
@Composable
internal fun GameLookScreen(
    controller: AppController,
    initialTab: String = "lobbybg",
) {
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600
    var activeTab by remember(initialTab) { mutableStateOf(if (initialTab == "cards") "cards" else "lobbybg") }
    val editedCardCount = CardArtPolicy.countChoices(controller.cardArtConfig.choices)

    LaunchedEffect(Unit) {
        if (controller.isPrivilegeReady()) {
            controller.refreshCustomizeStateAsync(userInitiated = false)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 10.dp),
        ) {
            XsSegmentedControl(
                items = listOf(
                    "大厅背景",
                    if (editedCardCount > 0) "自定义手牌 ($editedCardCount)" else "自定义手牌",
                ),
                selectedIndex = if (activeTab == "cards") 1 else 0,
                onSelect = { idx -> activeTab = if (idx == 1) "cards" else "lobbybg" },
            )
        }

        if (activeTab == "lobbybg") {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isTablet) 28.dp else 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LobbyBgSection(controller = controller)
                Spacer(modifier = Modifier.height(16.dp))
            }
        } else {
            CardArtMobileSection(controller = controller, isTablet = isTablet)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardArtMobileSection(
    controller: AppController,
    isTablet: Boolean,
) {
    val xs = XsPalette
    val cards = controller.codexBundle.cards
    val cfg = controller.cardArtConfig
    val privReady = controller.isPrivilegeReady()
    val moduleEnabled = controller.officialModuleStates["card-art-choice"] == "enabled"

    var searchQuery by remember { mutableStateOf("") }
    var filterKey by remember { mutableStateOf("all") }
    var editingCard by remember { mutableStateOf<CodexCard?>(null) }

    val editedCount = remember(cfg.choices) { CardArtPolicy.countChoices(cfg.choices) }
    val filteredCards = remember(cards, searchQuery, filterKey, cfg.choices) {
        val q = searchQuery.trim().lowercase()
        cards.filter { card ->
            val entry = CardArtPolicy.getEntry(cfg.choices, card.image)
            val catOk = when (filterKey) {
                "edited" -> entry.mode != CardArtPolicy.MODE_FOLLOW
                "all" -> true
                else -> card.categoryKey() == filterKey
            }
            val qOk = q.isEmpty() ||
                card.name.lowercase().contains(q) ||
                card.image.lowercase().contains(q) ||
                card.id.toString().contains(q)
            catOk && qOk
        }
    }

    val cols = if (isTablet) 5 else 3
    val filterItems = remember(cards.size, editedCount) {
        listOf(
            "all" to "全部 (${cards.size})",
            "attack" to "攻击",
            "defense" to "防御",
            "effect" to "效果",
            "dedicated" to "专属",
            "edited" to "已设 ($editedCount)",
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (isTablet) 28.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!privReady) {
            item {
                XsNoteBanner(
                    title = "需要本地文件授权",
                    message = "连接 Root / 无线调试 / Shizuku 后，即可导入相册图片替换任意单张手牌并与游戏内实时同步。",
                    tone = XsNoteTone.Attention,
                    actionLabel = "去授权",
                    onAction = { controller.showConnectSheet = true },
                )
            }
        } else if (!moduleEnabled) {
            item {
                XsNoteBanner(
                    title = "「自定义手牌」官方模组尚未启用",
                    message = "可先配置手牌图片；启用该模组后，游戏内将实时加载自定义卡面。",
                    tone = XsNoteTone.Attention,
                    actionLabel = "立即启用",
                    onAction = { controller.toggleOfficialModule("card-art-choice", true) },
                )
            }
        }

        // Global control & quick actions card
        item {
            XsCard(cornerRadius = 18.dp, contentPadding = PaddingValues(15.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (editedCount > 0) "已为 $editedCount 张手牌指定卡面" else "为单张手牌自定义卡面",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.text,
                        )
                        Text(
                            text = "无需按编号改名，自动裁剪保护显存，并与整套卡包和平共存。",
                            style = MaterialTheme.typography.bodySmall,
                            color = xs.text3,
                        )
                    }
                    XsSwitch(
                        checked = cfg.enabled,
                        enabled = privReady && !controller.customizeBusy,
                        onCheckedChange = { next ->
                            controller.saveCardArtConfig(cfg.copy(enabled = next))
                        },
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = xs.line)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "默认裁剪方式",
                        style = MaterialTheme.typography.labelLarge,
                        color = xs.text2,
                    )
                    XsSegmentedControl(
                        items = listOf("居中铺满", "完整留边"),
                        selectedIndex = if (cfg.cropMode == 1) 1 else 0,
                        onSelect = { idx ->
                            controller.saveCardArtConfig(cfg.copy(cropMode = idx))
                        },
                        modifier = Modifier.width(196.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsButton(
                        text = "添加图片素材",
                        onClick = { controller.requestPickCardArtImage(null) },
                        enabled = privReady && !controller.customizeBusy,
                        style = XsButtonStyle.Primary,
                        leadingIcon = Icons.Rounded.Image,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = "按名匹配",
                        onClick = { controller.autoBindCardArtFiles() },
                        enabled = privReady && controller.cardArtFiles.isNotEmpty() && !controller.customizeBusy,
                        style = XsButtonStyle.Outline,
                        leadingIcon = Icons.Rounded.AutoFixHigh,
                        compact = true,
                    )
                    IconButton(
                        onClick = { controller.refreshCustomizeStateAsync(userInitiated = true) },
                        enabled = privReady && !controller.customizeLoading,
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = xs.text2)
                    }
                }
            }
        }

        // Uploaded custom card art gallery
        if (controller.cardArtFiles.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    XsSectionHeader(
                        title = "已添加素材",
                        rightText = "${controller.cardArtFiles.size} 张",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        controller.cardArtFiles.forEach { file ->
                            val bmp = controller.cardArtPreviews[file.name]
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = xs.surface,
                                border = BorderStroke(1.dp, xs.line),
                                modifier = Modifier.width(86.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(xs.tile),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = file.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Icon(Icons.Rounded.Image, contentDescription = null, tint = xs.text3)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(3.dp)
                                                .size(20.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(xs.raised.copy(alpha = 0.85f))
                                                .clickable { controller.deleteCardArtFile(file.name) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Rounded.Close, contentDescription = "删除", tint = xs.onRaised, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                    Text(
                                        text = file.name,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = xs.text2,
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

        // Card search & category filter
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                XsSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "搜索手牌名称或编号…",
                )
                XsFilterStrip(
                    items = filterItems,
                    selectedKey = filterKey,
                    onSelect = { filterKey = it },
                )
            }
        }

        // Card grid
        val rows = filteredCards.chunked(cols)
        items(rows, key = { row -> row.joinToString("_") { it.id.toString() } }) { rowCards ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowCards.forEach { card ->
                    val entry = CardArtPolicy.getEntry(cfg.choices, card.image)
                    val customBmp = if (entry.mode == CardArtPolicy.MODE_CUSTOM) controller.cardArtPreviews[entry.file] else null
                    val artUrl = card.officialCardArtUrl()
                    LaunchedEffect(artUrl) {
                        if (artUrl.isNotBlank()) controller.requestWorkshopThumbnail(artUrl)
                    }
                    val vanillaBmp = if (artUrl.isNotBlank()) controller.thumbnails[artUrl] else null
                    val showBmp = customBmp ?: vanillaBmp
                    val badgeText = when (entry.mode) {
                        CardArtPolicy.MODE_CUSTOM -> "自定义"
                        CardArtPolicy.MODE_VANILLA -> "原版"
                        else -> null
                    }
                    val shape = RoundedCornerShape(14.dp)
                    Surface(
                        onClick = { editingCard = card },
                        shape = shape,
                        color = xs.surface,
                        border = BorderStroke(
                            width = if (entry.mode != CardArtPolicy.MODE_FOLLOW) 1.5.dp else 1.dp,
                            color = when (entry.mode) {
                                CardArtPolicy.MODE_CUSTOM -> xs.pink
                                CardArtPolicy.MODE_VANILLA -> xs.yellow
                                else -> xs.line
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(7.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(xs.tile),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (showBmp != null) {
                                    Image(
                                        bitmap = showBmp,
                                        contentDescription = card.name,
                                        contentScale = if (entry.mode == CardArtPolicy.MODE_CUSTOM && (entry.crop == CardArtPolicy.CROP_FIT || (entry.crop == CardArtPolicy.CROP_FOLLOW && cfg.cropMode == 1))) {
                                            ContentScale.Fit
                                        } else {
                                            ContentScale.Crop
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Text(
                                        text = card.name.take(2),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontFamily = FontFamily.Serif,
                                            fontWeight = FontWeight.Black,
                                        ),
                                        color = xs.tileFg,
                                    )
                                }
                                if (badgeText != null) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (entry.mode == CardArtPolicy.MODE_CUSTOM) xs.pink else xs.yellow)
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = if (entry.mode == CardArtPolicy.MODE_CUSTOM) xs.onPink else xs.onYellow,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = card.name,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = xs.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                repeat(cols - rowCards.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }

    // Per-Card Edit BottomSheet
    val card = editingCard
    if (card != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val entry = CardArtPolicy.getEntry(controller.cardArtConfig.choices, card.image)
        ModalBottomSheet(
            onDismissRequest = { editingCard = null },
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
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = card.name,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                            ),
                            color = xs.text,
                        )
                        Text(
                            text = "${card.typeLabel()} · ${card.cost} 费 · ${card.image}",
                            style = MaterialTheme.typography.labelSmall,
                            color = xs.text3,
                        )
                    }
                    XsTag(
                        text = when (entry.mode) {
                            CardArtPolicy.MODE_CUSTOM -> "自定义"
                            CardArtPolicy.MODE_VANILLA -> "强制原版"
                            else -> "跟随默认"
                        },
                        tone = when (entry.mode) {
                            CardArtPolicy.MODE_CUSTOM -> XsTagTone.CatCard
                            CardArtPolicy.MODE_VANILLA -> XsTagTone.Attention
                            else -> XsTagTone.Plain
                        },
                    )
                }

                // 3-mode actions
                XsButton(
                    text = "从相册选择图片替换此卡",
                    onClick = {
                        editingCard = null
                        controller.requestPickCardArtImage(card.image)
                    },
                    enabled = privReady && !controller.customizeBusy,
                    style = XsButtonStyle.Primary,
                    leadingIcon = Icons.Rounded.Image,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    XsButton(
                        text = "强制游戏原版",
                        onClick = {
                            val next = CardArtPolicy.setVanilla(controller.cardArtConfig.choices, card.image)
                            controller.saveCardArtConfig(controller.cardArtConfig.copy(enabled = true, choices = next), "已设为强制原版：${card.name}")
                        },
                        enabled = privReady && !controller.customizeBusy,
                        style = if (entry.mode == CardArtPolicy.MODE_VANILLA) XsButtonStyle.Primary else XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                    XsButton(
                        text = "恢复跟随默认",
                        onClick = {
                            val next = CardArtPolicy.setFollow(controller.cardArtConfig.choices, card.image)
                            controller.saveCardArtConfig(controller.cardArtConfig.copy(choices = next), "已恢复默认：${card.name}")
                        },
                        enabled = privReady && entry.mode != CardArtPolicy.MODE_FOLLOW && !controller.customizeBusy,
                        style = XsButtonStyle.Outline,
                        compact = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (entry.mode == CardArtPolicy.MODE_CUSTOM) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("单卡裁剪方式（当前素材：${entry.file}）", style = MaterialTheme.typography.labelMedium, color = xs.text2)
                        XsSegmentedControl(
                            items = listOf("跟随全局", "居中铺满", "完整留边"),
                            selectedIndex = entry.crop.coerceIn(0, 2),
                            onSelect = { idx ->
                                val next = CardArtPolicy.setCrop(controller.cardArtConfig.choices, card.image, idx)
                                controller.saveCardArtConfig(controller.cardArtConfig.copy(choices = next))
                            },
                        )
                    }
                }

                if (controller.cardArtFiles.isNotEmpty()) {
                    HorizontalDivider(thickness = 1.dp, color = xs.line)
                    Text("或直接选用已添加素材", style = MaterialTheme.typography.labelLarge, color = xs.text)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        controller.cardArtFiles.forEach { file ->
                            val picked = entry.mode == CardArtPolicy.MODE_CUSTOM && entry.file.equals(file.name, ignoreCase = true)
                            val bmp = controller.cardArtPreviews[file.name]
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(xs.tile)
                                    .border(if (picked) 2.dp else 1.dp, if (picked) xs.pink else xs.line, RoundedCornerShape(12.dp))
                                    .clickable(enabled = privReady && !controller.customizeBusy) {
                                        val next = CardArtPolicy.setCustom(controller.cardArtConfig.choices, card.image, file.name)
                                        controller.saveCardArtConfig(controller.cardArtConfig.copy(enabled = true, choices = next), "已替换 ${card.name} → ${file.name}")
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (bmp != null) {
                                    Image(bitmap = bmp, contentDescription = file.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Text(file.name.take(4), style = MaterialTheme.typography.labelSmall, color = xs.text2)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
