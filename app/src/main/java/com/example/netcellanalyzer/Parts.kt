package com.example.netcellanalyzer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

internal val Ink = Color(0xFF1D2021)
internal val Yellow = Color(0xFFF5B400)
internal val Amber = Color(0xFF8F6200) // yellow, dark enough to read on white
internal val Hole = Color(0xFF949C99)
internal val Pale = Color(0xFFD5DAD8)
internal val PaleQuiet = Color(0xFFA9B1AE)
internal val Quiet = Color(0xFF5D6563)
internal val Dial = Color(0xFFF7F9F8)
internal val Rim = Color(0xFF9AA19F)
internal val Body = Brush.linearGradient(listOf(Color(0xFFE3E6E4), Color(0xFFCBD0CE)))
internal val Metal = Brush.linearGradient(listOf(Color(0xFFF6F8F7), Color(0xFFB4BAB8)))
@OptIn(ExperimentalTextApi::class)
internal val Face = FontFamily(Font(R.font.host_grotesk, FontWeight.Medium,
    variationSettings = FontVariation.Settings(FontVariation.weight(500))))
internal val Edge = 22.dp

@Composable
internal fun Label(
    text: String, size: Int = 15, color: Color = Ink, modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) = BasicText(text, modifier, TextStyle(color, size.sp, FontWeight.Medium, fontFamily = Face,
    textAlign = align), maxLines = 1, softWrap = false)

/** Text centred on a point. The size is in pixels so the dial scales as one piece. */
internal fun DrawScope.print(
    measurer: TextMeasurer, text: String, at: Offset, px: Float, color: Color,
) {
    val layout = measurer.measure(text,
        TextStyle(color, (px / density / fontScale).sp, FontWeight.Medium, fontFamily = Face))
    drawText(layout, topLeft = at - Offset(layout.size.width / 2f, layout.size.height / 2f))
}

@Composable
internal fun BoxScope.Notice(problem: Problem, onFix: (Problem) -> Unit) {
    val (message, action) = when (problem) {
        Problem.PERMISSION -> "Android only shares cell details with apps that can use your precise " +
            "location. Your readings stay on this phone." to "Allow location"
        Problem.LOCATION_OFF -> "Location is turned off, so Android is hiding the cell details." to
            "Turn on location"
        Problem.NO_SIGNAL -> "No mobile signal. Check your SIM and airplane mode." to null
    }
    Column(
        Modifier.align(Alignment.Center).widthIn(max = 280.dp).shadow(8.dp, RoundedCornerShape(10.dp))
            .background(Color(0xFFF7F9F8), RoundedCornerShape(10.dp)).padding(18.dp)
    ) {
        BasicText(message, style = TextStyle(Ink, 15.sp, FontWeight.Medium, fontFamily = Face,
            lineHeight = 21.sp))
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            Box(Modifier.keySlot()) {
                PushKey({ onFix(problem) }, Modifier.height(52.dp)) {
                    Label(action, 15, modifier = Modifier.padding(horizontal = 18.dp))
                }
            }
        }
    }
}
/** The pages of the app, chosen with keys like the presets of an old car radio. */
enum class Page(val label: String) { RADIO("Radio"), CELLS("Cells"), SURVEY("Survey"), LOG("Log") }

/**
 * A rectangular push key. When down it sits lower and darker. The lamp shows which key is on, and
 * is left out for keys that spring back.
 */
@Composable
internal fun PushKey(
    onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean? = null, enabled: Boolean = true,
    role: Role = Role.Button, content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val touch = remember { MutableInteractionSource() }
    val held by touch.collectIsPressedAsState()
    val down by animateFloatAsState(if (on == true || (held && enabled)) 1f else 0f,
        spring(0.6f, 1200f), label = "key")
    val click = {
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        onClick()
    }
    Box(
        modifier
            .then(if (on == null) Modifier.clickable(touch, null, enabled, role = role, onClick = click)
                else Modifier.selectable(on, touch, null, enabled, role, click))
            .drawBehind {
                val round = CornerRadius(5.dp.toPx())
                val top = (3 + 5 * down).dp.toPx()
                val lip = (5 * (1 - down)).dp.toPx() // the front edge, hidden once pressed
                val side = 1.dp.toPx()
                val face = Size(size.width - 2 * side, size.height - top - 4.dp.toPx())
                drawRoundRect(Color(0xFF7D8582), Offset(side, top), face, round)
                val upper = Size(face.width, face.height - lip)
                drawRoundRect(Metal, Offset(side, top), upper, round)
                drawRoundRect(Color(0xFFA9B0AD), Offset(side, top), upper, round, alpha = down)
                if (on != null) drawRoundRect(if (on) Yellow else Color(0xFF8B9390),
                    Offset(size.width / 2 - 12.5.dp.toPx(), top + 7.dp.toPx()),
                    Size(25.dp.toPx(), 3.5.dp.toPx()), CornerRadius(2.dp.toPx()))
            },
        Alignment.Center,
    ) {
        val rest = if (on == null) -1 else 3
        Box(Modifier.offset { IntOffset(0, (rest + 5 * down).dp.roundToPx()) }
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }) { content() }
    }
}

/** The dark slot that keys sit in. */
internal fun Modifier.keySlot() =
    background(Ink, RoundedCornerShape(9.dp)).padding(horizontal = 3.dp)

/** Push keys where one is always down. */
@Composable
internal fun KeyBank(
    count: Int, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
    role: Role = Role.RadioButton, enabled: Boolean = true, content: @Composable (Int) -> Unit,
) = Row(modifier.fillMaxWidth().height(56.dp).keySlot().selectableGroup()) {
    for (i in 0 until count) PushKey({ if (i != selected) onSelect(i) },
        Modifier.weight(1f).fillMaxHeight(), i == selected, enabled || i == selected, role) { content(i) }
}

@Composable
internal fun Keys(page: Page, onChange: (Page) -> Unit, modifier: Modifier = Modifier) =
    KeyBank(Page.entries.size, page.ordinal, { onChange(Page.entries[it]) }, modifier, Role.Tab) {
        DialLabel(Page.entries[it].label, 15)
    }

/** Sits on a dial of fixed size, so it grows with the text setting only up to a point. */
@Composable
internal fun DialLabel(text: String, size: Int = 13, color: Color = Ink) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.2f))
    ) { Label(text, size, color) }
}
