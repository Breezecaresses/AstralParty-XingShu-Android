package app.xingshu.installer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val CAT_BODY =
    "M9 24V7.2c0-2 2.3-3.1 3.9-1.8L23.4 14h17.2L51.1 5.4c1.6-1.3 3.9-.2 3.9 1.8V24c3 2.6 4.5 6 4.5 10.3 0 9.7-8 15.2-18.3 15.2H29l-8.6 7.2c-1.3 1-3.2.1-3.2-1.5v-6.6C9.3 46.8 4.5 41.6 4.5 34.3 4.5 30 6 26.6 9 24Z"
private const val CAT_EARS = "M14 12.5V20l5.5-3.2zM50 12.5V20l-5.5-3.2z"
private const val CAT_MOUTH = "M28 36.5c1 1.8 3.2 1.8 4 0 .8 1.8 3 1.8 4 0"
private const val CAT_CHEEKS =
    "M13.5 35h3a2 2 0 0 1 0 4h-3a2 2 0 0 1 0-4zM47.5 35h3a2 2 0 0 1 0 4h-3a2 2 0 0 1 0-4z"

private val CatInk = Color(0xFF221E2E)
private val CatCheek = Color(0xFFF7A8C4)

/** The desktop launcher's kitten, drawn in its 64x60 viewport. [eye] is 1 when open. */
private fun DrawScope.drawCat(dark: Boolean, pink: Color, eye: Float) {
    val unit = size.width / 64f
    scale(unit, unit, pivot = Offset.Zero) {
        val body = XsGlyphs.parsePath(CAT_BODY)
        drawPath(body, if (dark) Color(0xFFF4F1F9) else Color.White)
        drawPath(body, if (dark) Color(0xFF14111C) else CatInk, style = Stroke(width = 3f, join = StrokeJoin.Round))
        drawPath(XsGlyphs.parsePath(CAT_EARS), pink)
        val tall = 9f * eye
        for (x in listOf(19.5f, 38.5f)) {
            drawRoundRect(CatInk, Offset(x, 25f + (9f - tall) / 2f), Size(6f, tall), CornerRadius(3f, minOf(3f, tall / 2f)))
        }
        drawPath(XsGlyphs.parsePath(CAT_MOUTH), CatInk, style = Stroke(width = 2.4f, cap = StrokeCap.Round))
        drawPath(XsGlyphs.parsePath(CAT_CHEEKS), CatCheek)
    }
}

/**
 * Peeks over the dock or the bottom bar with the upper half of its head. A tap makes it pop up
 * first, then the feedback page opens. With system animations off it neither blinks nor moves.
 */
@Composable
internal fun FeedbackCat(
    news: Boolean,
    animationsOff: () -> Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val xs = XsPalette
    val scope = rememberCoroutineScope()
    val pop = remember { Animatable(0f) }
    val eye = remember { Animatable(1f) }
    var leaving by remember { mutableStateOf(false) }
    // With news it sits up, so the yellow square has room beside its ear.
    val raise by animateFloatAsState(if (news) 14f else 0f, tween(if (animationsOff()) 0 else 220), label = "catNews")

    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(3_200L, 6_400L))
            if (animationsOff()) continue
            eye.animateTo(0.12f, tween(80))
            eye.animateTo(1f, tween(110))
        }
    }

    Box(
        modifier = modifier
            .size(width = 60.dp, height = 44.dp)
            // Whatever is below the edge of the bar stays hidden; above it may stick out.
            .drawWithContent {
                val content = this
                clipRect(left = -size.width, top = -size.height, right = size.width * 2f, bottom = size.height) { content.drawContent() }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) {
                if (leaving) return@clickable
                if (animationsOff()) {
                    onOpen()
                } else {
                    leaving = true
                    scope.launch {
                        pop.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
                        onOpen()
                    }
                }
            }
            .semantics { contentDescription = if (news) "问题反馈，你的反馈有新进展" else "问题反馈" },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 45.dp)
                .graphicsLayer {
                    val hiddenAt = 22.dp.toPx()
                    translationY = hiddenAt - raise.dp.toPx() - (hiddenAt - raise.dp.toPx() + 2.dp.toPx()) * pop.value
                },
        ) {
            Canvas(modifier = Modifier.size(width = 48.dp, height = 45.dp)) { drawCat(xs.isDark, xs.pink, eye.value) }
            if (news) {
                XsDot(size = 11.dp, color = xs.yellow, borderColor = CatInk, modifier = Modifier.align(Alignment.TopEnd))
            }
        }
    }
}
