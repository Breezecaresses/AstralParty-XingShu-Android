package app.xingshu.installer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

/**
 * Vector reproduction of Desktop XingShu Hub's transparent XsMark
 * (4-point star + center play cutout + tilted 3D orbital ring + golden satellite ball).
 */
@Composable
fun XsBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    tint: Color = XsPalette.text,
    cutoutBg: Color = XsPalette.bg,
) {
    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 128f
        val sy = this.size.height / 128f
        fun px(x: Float) = x * sx
        fun py(y: Float) = y * sy

        // 1. Rear orbital arc (translucent, rotated -32 deg around center)
        rotate(degrees = -32f, pivot = Offset(px(64f), py(64f))) {
            val rearOrbit = Path().apply {
                arcTo(
                    rect = Rect(px(8f), py(42f), px(120f), py(86f)),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = 180f,
                    forceMoveTo = true,
                )
                lineTo(px(116f), py(64f))
                arcTo(
                    rect = Rect(px(12f), py(46f), px(116f), py(82f)),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = -180f,
                    forceMoveTo = false,
                )
                close()
            }
            drawPath(rearOrbit, color = tint.copy(alpha = 0.36f))
        }

        // 2. Main 4-point star body
        val star = Path().apply {
            moveTo(px(64f), py(16f))
            lineTo(px(78f), py(50f))
            lineTo(px(112f), py(64f))
            lineTo(px(78f), py(78f))
            lineTo(px(64f), py(112f))
            lineTo(px(50f), py(78f))
            lineTo(px(16f), py(64f))
            lineTo(px(50f), py(50f))
            close()
        }
        drawPath(star, color = tint)

        // Subtle lower-right facet highlight
        val facet = Path().apply {
            moveTo(px(64f), py(64f))
            lineTo(px(112f), py(64f))
            lineTo(px(78f), py(78f))
            lineTo(px(64f), py(112f))
            close()
        }
        drawPath(facet, color = cutoutBg.copy(alpha = 0.16f))

        // Center directional cutout
        val centerCut = Path().apply {
            moveTo(px(56.5f), py(53f))
            lineTo(px(76f), py(64f))
            lineTo(px(56.5f), py(75f))
            lineTo(px(60.5f), py(64f))
            close()
        }
        drawPath(centerCut, color = cutoutBg)

        // 3. Front orbital ring with crisp clearance gap around the star
        rotate(degrees = -32f, pivot = Offset(px(64f), py(64f))) {
            val frontGap = Path().apply {
                arcTo(
                    rect = Rect(px(6f), py(38.5f), px(122f), py(89.5f)),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 180f,
                    forceMoveTo = true,
                )
                lineTo(px(14f), py(64f))
                arcTo(
                    rect = Rect(px(14f), py(49.5f), px(114f), py(78.5f)),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -180f,
                    forceMoveTo = false,
                )
                close()
            }
            drawPath(frontGap, color = cutoutBg)

            val frontOrbit = Path().apply {
                arcTo(
                    rect = Rect(px(8f), py(41f), px(120f), py(87f)),
                    startAngleDegrees = 0f,
                    sweepAngleDegrees = 180f,
                    forceMoveTo = true,
                )
                lineTo(px(12f), py(64f))
                arcTo(
                    rect = Rect(px(12f), py(47f), px(116f), py(81f)),
                    startAngleDegrees = 180f,
                    sweepAngleDegrees = -180f,
                    forceMoveTo = false,
                )
                close()
            }
            drawPath(frontOrbit, color = tint)
        }

        // 4. Satellite clearance + radial golden orb at (97.2, 30.8)
        drawCircle(
            color = cutoutBg,
            radius = px(9.2f),
            center = Offset(px(97.2f), py(30.8f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFFFFEC99),
                    0.48f to Color(0xFFF5B82E),
                    1.0f to Color(0xFFE68A00),
                ),
                center = Offset(px(95.0f), py(28.5f)),
                radius = px(8.8f),
            ),
            radius = px(6.4f),
            center = Offset(px(97.2f), py(30.8f)),
        )

        // 5. Lower-left tiny 4-point star at (30.8, 97.2)
        drawCircle(
            color = cutoutBg,
            radius = px(7.6f),
            center = Offset(px(30.8f), py(97.2f)),
        )
        val miniStar = Path().apply {
            moveTo(px(30.8f), py(91.5f))
            lineTo(px(32.5f), py(95.5f))
            lineTo(px(36.5f), py(97.2f))
            lineTo(px(32.5f), py(98.9f))
            lineTo(px(30.8f), py(102.9f))
            lineTo(px(29.1f), py(98.9f))
            lineTo(px(25.1f), py(97.2f))
            lineTo(px(29.1f), py(95.5f))
            close()
        }
        drawPath(miniStar, color = tint.copy(alpha = 0.92f))
    }
}

/** Signature 8x8 rounded-square indicator dot (--xs-r-dot: 2px, #D81F68). */
@Composable
fun XsDot(
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    color: Color = XsPalette.pink,
    borderColor: Color? = null,
) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(color)
            .then(
                if (borderColor != null) Modifier.border(1.2.dp, borderColor, shape)
                else Modifier,
            ),
    )
}

/** Folded top-right yellow attention corner (--xs-preset-mark). */
@Composable
fun XsCornerMark(
    modifier: Modifier = Modifier,
    size: Dp = 13.dp,
    color: Color = XsPalette.yellow,
) {
    val shape = RoundedCornerShape(topEnd = 10.dp, bottomStart = 5.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(color),
    )
}

/** Desktop Hub diagnostic status square: Ink + checkmark (OK) vs Yellow + ! (Attention). */
@Composable
fun XsStatusSquare(
    ok: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    onDark: Boolean = false,
) {
    val xs = XsPalette
    val bg = when {
        ok && onDark -> xs.yellow
        ok -> xs.primaryBg
        else -> xs.yellow
    }
    val fg = when {
        ok && onDark -> xs.onYellow
        ok -> xs.primaryFg
        else -> xs.onYellow
    }
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .then(
                if (!ok && !onDark) Modifier.border(1.dp, xs.onYellow.copy(alpha = 0.25f), shape)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.Check else Icons.Rounded.PriorityHigh,
            contentDescription = if (ok) "就绪" else "需处理",
            tint = fg,
            modifier = Modifier.size(size * 0.68f),
        )
    }
}

/**
 * Desktop Hub v2 custom square switch (44x26dp, r=9dp; 18x18dp r=5dp knob).
 * OFF: transparent outlined track (1.5dp) + muted square knob.
 * ON: filled ink track + contrasting yellow (light) / dark-ink (dark) square knob.
 */
@Composable
fun XsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val xs = XsPalette
    val haptic = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) xs.switchOn else Color.Transparent,
        animationSpec = tween(140),
        label = "xsSwitchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) xs.switchOn else xs.switchOff,
        animationSpec = tween(140),
        label = "xsSwitchBorder",
    )
    val knobColor by animateColorAsState(
        targetValue = if (checked) xs.switchOnKnob else xs.switchOff,
        animationSpec = tween(140),
        label = "xsSwitchKnob",
    )
    val knobOffsetX by animateDpAsState(
        targetValue = if (checked) 22.dp else 4.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "xsSwitchOffset",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 36.dp)
            .alpha(if (enabled) 1f else 0.42f)
            // Unlike a plain click with the switch role, this also tells screen readers on or off.
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(it)
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 26.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(trackColor)
                .border(1.5.dp, borderColor, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = knobOffsetX)
                    .size(18.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(knobColor),
            )
        }
    }
}

/**
 * A whole line that is one switch: the text and the switch are read out together and a tap anywhere
 * on the line turns it. No press effect, so it looks like a plain line with a switch at its end.
 */
@Composable
fun XsSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(it)
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content()
        XsSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

enum class XsButtonStyle {
    Primary,
    Outline,
    Quiet,
    Launch,
    Danger,
    OnDarkQuiet,
}

@Composable
fun XsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: XsButtonStyle = XsButtonStyle.Primary,
    enabled: Boolean = true,
    compact: Boolean = false,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null,
) {
    val xs = XsPalette
    val shape = RoundedCornerShape(
        when {
            style == XsButtonStyle.Launch -> 16.dp
            compact -> 10.dp
            else -> 12.dp
        }
    )
    val minHeight = when {
        style == XsButtonStyle.Launch -> 52.dp
        compact -> 38.dp
        else -> 44.dp
    }
    val bg = when (style) {
        XsButtonStyle.Primary -> xs.primaryBg
        XsButtonStyle.Outline -> Color.Transparent
        XsButtonStyle.Quiet -> xs.tile
        XsButtonStyle.Launch -> xs.yellow
        XsButtonStyle.Danger -> Color.Transparent
        XsButtonStyle.OnDarkQuiet -> Color.White.copy(alpha = 0.11f)
    }
    val fg = when (style) {
        XsButtonStyle.Primary -> xs.primaryFg
        XsButtonStyle.Outline -> xs.text
        XsButtonStyle.Quiet -> xs.tileFg
        XsButtonStyle.Launch -> xs.onYellow
        XsButtonStyle.Danger -> xs.pinkText
        XsButtonStyle.OnDarkQuiet -> xs.onRaised
    }
    val border = when (style) {
        XsButtonStyle.Outline -> BorderStroke(1.5.dp, xs.outlineStrong)
        XsButtonStyle.Danger -> BorderStroke(1.5.dp, xs.pinkText)
        XsButtonStyle.OnDarkQuiet -> BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
        else -> null
    }
    val effectiveEnabled = enabled && !loading
    Surface(
        onClick = onClick,
        enabled = effectiveEnabled,
        shape = shape,
        color = bg,
        contentColor = fg,
        border = border,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
        modifier = modifier
            .heightIn(min = minHeight)
            .alpha(if (effectiveEnabled) 1f else 0.45f),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = when {
                    style == XsButtonStyle.Launch -> 22.dp
                    compact -> 12.dp
                    else -> 16.dp
                },
                vertical = if (compact) 6.dp else 10.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = fg,
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(if (style == XsButtonStyle.Launch) 20.dp else 17.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = if (style == XsButtonStyle.Launch) {
                    MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    MaterialTheme.typography.labelLarge.copy(
                        fontSize = if (compact) 13.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                color = fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Flat-print editorial card (--xs-r-card: 22px, 1px --xs-line border, zero shadow). */
@Composable
fun XsCard(
    modifier: Modifier = Modifier,
    containerColor: Color = XsPalette.surface,
    borderColor: Color = XsPalette.line,
    borderWidth: Dp = 1.dp,
    cornerRadius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = XsPalette.text,
            border = BorderStroke(borderWidth, borderColor),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = XsPalette.text,
            border = BorderStroke(borderWidth, borderColor),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

/** Editorial page headline block (26sp Black Serif + optional muted subcaption). */
@Composable
fun XsPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val xs = XsPalette
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = xs.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(10.dp))
            trailing()
        }
    }
}

/** Editorial section header with Desktop Hub's 1.5dp solid ink bottom rule. */
@Composable
fun XsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    rightText: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val xs = XsPalette
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                ),
                color = xs.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!rightText.isNullOrBlank()) {
                Text(
                    text = rightText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = xs.text3,
                    maxLines = 1,
                )
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailing()
            }
        }
        HorizontalDivider(thickness = 1.5.dp, color = xs.text)
    }
}

enum class XsTagTone {
    Plain,
    Attention,
    Pink,
    Dark,
    Ok,
    CatTool,
    CatSkin,
    CatCard,
    CatVoice,
}

/** Compact rectangular tag (--xs-r-cell: 6px, NOT pill-shaped). */
@Composable
fun XsTag(
    text: String,
    modifier: Modifier = Modifier,
    tone: XsTagTone = XsTagTone.Plain,
) {
    val xs = XsPalette
    val (bg, fg) = when (tone) {
        XsTagTone.Plain -> xs.tile to xs.tileFg
        XsTagTone.Attention -> xs.tagBg to xs.tagFg
        XsTagTone.Pink -> xs.pink to xs.onPink
        XsTagTone.Dark -> xs.raised to xs.onRaised
        XsTagTone.Ok -> xs.okBg to xs.okFg
        XsTagTone.CatTool -> xs.catToolBg to xs.catToolFg
        XsTagTone.CatSkin -> xs.catSkinBg to xs.catSkinFg
        XsTagTone.CatCard -> xs.catCardBg to xs.catCardFg
        XsTagTone.CatVoice -> xs.catVoiceBg to xs.catVoiceFg
    }
    Surface(
        modifier = modifier,
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(6.dp),
        shadowElevation = 0.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
        )
    }
}

enum class XsNoteTone {
    Attention,
    Error,
    Neutral,
}

/** Desktop Hub .xs-note callout banner (warm yellow tint in Paper, amber-night in Dark). */
@Composable
fun XsNoteBanner(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    tone: XsNoteTone = XsNoteTone.Attention,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
) {
    val xs = XsPalette
    val bg = when (tone) {
        XsNoteTone.Attention -> xs.noteBg
        XsNoteTone.Error -> xs.noteBg
        XsNoteTone.Neutral -> xs.tile
    }
    val fg = when (tone) {
        XsNoteTone.Attention -> xs.noteFg
        XsNoteTone.Error -> xs.noteFg
        XsNoteTone.Neutral -> xs.tileFg
    }
    val border = when (tone) {
        XsNoteTone.Attention -> xs.noteLine
        XsNoteTone.Error -> xs.pink.copy(alpha = 0.55f)
        XsNoteTone.Neutral -> xs.line
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, border),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.padding(top = 5.dp)) {
                    XsDot(
                        size = 8.dp,
                        color = when (tone) {
                            XsNoteTone.Error -> xs.pink
                            XsNoteTone.Attention -> xs.yellow
                            XsNoteTone.Neutral -> xs.outline
                        },
                        borderColor = if (tone == XsNoteTone.Attention) xs.onYellow.copy(alpha = 0.35f) else null,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (tone == XsNoteTone.Error) xs.pinkText else fg,
                        )
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = fg,
                    )
                }
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    XsButton(
                        text = actionLabel,
                        onClick = onAction,
                        style = XsButtonStyle.Primary,
                        compact = true,
                        enabled = actionEnabled,
                    )
                }
            }
        }
    }
}

/**
 * Desktop Hub .xs-seg segmented control:
 * 1.5dp --xs-outline frame (r=12dp), selected option fills --xs-tile (r=9dp) + 7dp pink XsDot.
 */
@Composable
fun XsSegmentedControl(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = xs.surface,
        border = BorderStroke(1.5.dp, xs.outline),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            items.forEachIndexed { idx, label ->
                val active = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) xs.tile else Color.Transparent)
                        .semantics { selected = active }
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(idx)
                        }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (active) {
                            XsDot(size = 7.dp, color = xs.pink)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (active) xs.text else xs.text3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Desktop Hub .xs-filters borderless horizontal filter bar:
 * active item displays 7dp pink XsDot + bold ink text.
 */
@Composable
fun XsFilterStrip(
    items: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items, key = { it.first }) { (key, label) ->
            val active = key == selectedKey
            Row(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) xs.tile else Color.Transparent)
                    .semantics { selected = active }
                    .clickable { onSelect(key) }
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (active) {
                    XsDot(size = 7.dp, color = xs.pink)
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (active) xs.text else xs.text3,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * Desktop Hub 20-square yellow launch/download step progress bar (.xs-dock-steps).
 * Pass progress = null for indeterminate wave animation.
 */
@Composable
fun XsStepProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    totalSteps: Int = 20,
    onDark: Boolean = false,
) {
    val xs = XsPalette
    val transition = rememberInfiniteTransition(label = "xsStepsWave")
    val waveHead by transition.animateFloat(
        initialValue = -3f,
        targetValue = (totalSteps + 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "xsStepsHead",
    )

    val emptyBorder = if (onDark) Color.White.copy(alpha = 0.24f) else xs.outline.copy(alpha = 0.55f)
    val litColor = if (onDark) xs.yellow else xs.primaryBg
    val litHighlight = xs.yellow

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until totalSteps) {
            val isLit = if (progress != null) {
                val threshold = (i + 1).toFloat() / totalSteps.toFloat()
                progress.coerceIn(0f, 1f) >= threshold - (0.5f / totalSteps.toFloat()) && progress > 0f
            } else {
                i >= (waveHead - 3f) && i <= waveHead
            }
            val shape = RoundedCornerShape(3.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
                    .clip(shape)
                    .background(
                        when {
                            isLit && progress == null -> litHighlight
                            isLit -> litColor
                            else -> Color.Transparent
                        }
                    )
                    .then(
                        if (!isLit) Modifier.border(1.dp, emptyBorder, shape)
                        else Modifier,
                    ),
            )
        }
    }
}

/** Desktop Hub squared icon tile (--xs-r-tile: 11px). */
@Composable
fun XsTileIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    active: Boolean = false,
    accentPink: Boolean = false,
) {
    val xs = XsPalette
    val bg = when {
        accentPink -> xs.pink
        active -> xs.raised
        else -> xs.tile
    }
    val fg = when {
        accentPink -> xs.onPink
        active -> xs.yellow
        else -> xs.tileFg
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}

/** Outlined search box matching Desktop Hub .xs-search (44dp, r=12dp, 1.5dp outline). */
@Composable
fun XsSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusOnShow: Boolean = false,
) {
    val xs = XsPalette
    val focusRequester = remember { FocusRequester() }
    if (focusOnShow) {
        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp),
        shape = RoundedCornerShape(12.dp),
        color = xs.surface,
        border = BorderStroke(1.5.dp, if (value.isNotEmpty()) xs.outlineStrong else xs.outline),
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = xs.text3,
                modifier = Modifier.size(18.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = xs.text3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = xs.text),
                    cursorBrush = SolidColor(xs.pink),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Clear,
                        contentDescription = "清空",
                        tint = xs.text3,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** Desktop Hub flat editorial dialog container (.xs-dialog, r=22dp, 1dp line border, 0 shadow). */
@Composable
fun XsDialog(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 560.dp,
    scrollable: Boolean = true,
    footer: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val xs = XsPalette
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp.coerceAtLeast(300.dp)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = modifier
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = maxWidth)
                .heightIn(max = maxDialogHeight)
                .fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = xs.surface,
            contentColor = xs.text,
            border = BorderStroke(1.dp, xs.outline),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = xs.text,
                )
                val bodyModifier = if (scrollable) {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                } else {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                }
                Column(
                    modifier = bodyModifier,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )
                HorizontalDivider(thickness = 1.dp, color = xs.line)
                footer()
            }
        }
    }
}

/**
 * Desktop Hub editorial flat slider: crisp 4dp squared track + 18dp rounded-square knob
 * matching XsSwitch & Paper/Night design language, yielding cleanly to vertical page scrolling.
 */
@Composable
fun XsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val xs = XsPalette
    val density = LocalDensity.current
    val thumbSize = 18.dp
    val thumbPx = with(density) { thumbSize.toPx() }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)

    fun mapOffsetToValue(xPx: Float): Float {
        val usable = (trackWidthPx.toFloat() - thumbPx).coerceAtLeast(1f)
        val rawFraction = ((xPx - thumbPx / 2f) / usable).coerceIn(0f, 1f)
        val snappedFraction = if (steps > 0) {
            val segments = steps + 1
            (rawFraction * segments).roundToInt().toFloat() / segments.toFloat()
        } else {
            rawFraction
        }
        return (valueRange.start + snappedFraction * span).coerceIn(valueRange.start, valueRange.endInclusive)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .onSizeChanged { trackWidthPx = it.width }
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val next = mapOffsetToValue(offset.x)
                    latestOnChange(next)
                    latestOnFinished?.invoke()
                }
            }
            .pointerInput(enabled, valueRange, steps) {
                if (!enabled) return@pointerInput
                var currentX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        currentX = startOffset.x
                        latestOnChange(mapOffsetToValue(currentX))
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        currentX += dragAmount
                        latestOnChange(mapOffsetToValue(currentX))
                    },
                    onDragEnd = { latestOnFinished?.invoke() },
                    onDragCancel = { latestOnFinished?.invoke() },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val halfThumb = thumbSize / 2
        // Background track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = halfThumb)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(xs.line),
        ) {
            // Active fill
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(xs.primaryBg),
            )
        }

        // Squared knob matching XsSwitch aesthetic
        val usablePx = (trackWidthPx.toFloat() - thumbPx).coerceAtLeast(0f)
        val thumbOffsetX = (usablePx * fraction).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffsetX, 0) }
                .size(thumbSize)
                .clip(RoundedCornerShape(5.dp))
                .background(xs.primaryBg)
                .border(1.5.dp, xs.surface, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(xs.yellow),
            )
        }
    }
}

/** Maps a Workshop category string/label to exact Desktop/Web category tag tone. */
fun workshopCategoryTagTone(category: String, categoryLabel: String): XsTagTone {
    val c = category.lowercase()
    val l = categoryLabel
    return when {
        c == "card" || l.contains("卡牌") || l.contains("卡面") -> XsTagTone.CatCard
        c == "character" || l.contains("角色") || l.contains("皮肤") || l.contains("立绘") -> XsTagTone.CatSkin
        c == "audio" || l.contains("语音") || l.contains("音效") || l.contains("音乐") -> XsTagTone.CatVoice
        else -> XsTagTone.CatTool
    }
}

/**
 * Desktop Hub signature 12-cell pink win-rate bar (`.xs-cells`, 1:1 rounded-6dp squares).
 */
@Composable
fun XsWinRateCells(
    ratio: Float,
    modifier: Modifier = Modifier,
    cellCount: Int = 12,
) {
    val xs = XsPalette
    val filled = (ratio.coerceIn(0f, 1f) * cellCount).roundToInt().coerceIn(0, cellCount)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until cellCount) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (i < filled) xs.pink else xs.tile),
            )
        }
    }
}

/**
 * Desktop Hub hairline-separated index row (`.xs-rows > .xs-row`) used in Data, Tools, and Settings.
 */
@Composable
fun XsHairlineRow(
    title: String,
    subtitle: String? = null,
    glyphPaths: List<String>? = null,
    icon: ImageVector? = null,
    activeTile: Boolean = false,
    darkTile: Boolean = false,
    trailingText: String? = null,
    trailingTag: String? = null,
    trailingTagTone: XsTagTone = XsTagTone.Plain,
    showChevron: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (glyphPaths != null) {
            XsGlyphTile(
                paths = glyphPaths,
                size = 40.dp,
                active = activeTile,
                darkRaised = darkTile,
            )
        } else if (icon != null) {
            XsTileIcon(
                icon = icon,
                size = 40.dp,
                active = activeTile || darkTile,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                ),
                color = xs.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = xs.text3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingTag.isNullOrBlank()) {
            XsTag(text = trailingTag, tone = trailingTagTone)
        }
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = xs.text3,
                maxLines = 1,
            )
        }
        if (showChevron) {
            XsVectorGlyph(
                paths = XsGlyphs.forPage("next"),
                tint = xs.text3.copy(alpha = 0.7f),
                size = 14.dp,
            )
        }
    }
}

/**
 * Desktop Hub 4-group mini-cell matrix preview for Mod Presets (`.xs-preset-cells`).
 */
@Composable
fun XsPresetMiniMatrix(
    groups: List<Pair<ModCatalogMeta.Group, List<Boolean>>>,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        groups.forEach { (_, flags) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                flags.take(12).forEach { on ->
                    Box(
                        modifier = Modifier
                            .size(width = 5.dp, height = 9.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(if (on) xs.primaryBg else xs.line),
                    )
                }
            }
        }
    }
}

/**
 * Desktop Hub signature dark bottom launch dock (`.xs-dock`, `#221e2e` light / `#342e47` dark)
 * pinned directly above mobile bottom nav on Home & Mods for one-hand thumb reach.
 */
@Composable
fun XsBottomLaunchDock(
    channelLabel: String,
    channelVersion: String,
    statusSummary: String,
    isLaunchingOrBusy: Boolean,
    progressFraction: Float?,
    launchLabel: String,
    onChangeChannel: () -> Unit,
    onLaunch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(18.dp),
        color = xs.dock,
        contentColor = xs.onRaised,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onChangeChannel)
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "吉星派对",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Black,
                                fontSize = 15.sp,
                            ),
                            color = xs.onRaised,
                            maxLines = 1,
                        )
                        Text(
                            text = channelLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = xs.yellow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (channelVersion.isNotBlank()) {
                            Text(
                                text = channelVersion,
                                style = MaterialTheme.typography.labelSmall,
                                color = xs.onRaised2.copy(alpha = 0.72f),
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        text = statusSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = xs.onRaised2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                XsButton(
                    text = launchLabel,
                    onClick = onLaunch,
                    enabled = !isLaunchingOrBusy,
                    loading = isLaunchingOrBusy,
                    style = XsButtonStyle.Launch,
                    compact = true,
                    modifier = Modifier.defaultMinSize(minWidth = 108.dp, minHeight = 44.dp),
                )
            }

            if (isLaunchingOrBusy || progressFraction != null) {
                XsStepProgressBar(
                    progress = progressFraction,
                    totalSteps = 20,
                    onDark = true,
                )
            }
        }
    }
}
