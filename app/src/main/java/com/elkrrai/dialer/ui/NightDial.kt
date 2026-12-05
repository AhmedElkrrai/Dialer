package com.elkrrai.dialer.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DAY = 24 * 60
private const val STEP = 15
private val DialSize = 290.dp
private val RingRadius = 108.dp

/** Start and end minutes, with the pill's text on 12 and 24 hour phones. */
private class Preset(val start: Int, val end: Int, val twelve: String, val twentyFour: String)

private val Presets = listOf(
    Preset(22 * 60, 7 * 60, "10 PM – 7 AM", "22 – 07"),
    Preset(23 * 60, 6 * 60, "11 PM – 6 AM", "23 – 06"),
    Preset(0, 8 * 60, "12 – 8 AM", "00 – 08"),
)

/** Bottom sheet that sets both ends of the quiet period on one 24 hour ring. */
@Composable
fun NightDialSheet(start: Int, end: Int, onSave: (start: Int, end: Int) -> Unit, onDismiss: () -> Unit) {
    var from by rememberSaveable { mutableIntStateOf(start) }
    var to by rememberSaveable { mutableIntStateOf(end) }
    val twentyFour = DateFormat.is24HourFormat(LocalContext.current)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF171A38), Color(0xFF0C0E20))))
                    .border(1.dp, Violet.copy(alpha = 0.47f), shape)
                    // Keeps taps on the sheet from reaching the dismiss layer behind it.
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .padding(bottom = 12.dp)
                        .size(width = 42.dp, height = 4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x30FFFFFF)),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EndTile("From", Icons.Moon, Moon, from, Modifier.weight(1f))
                    EndTile("To", Icons.Sun, Amber, to, Modifier.weight(1f))
                }
                // The two ends can't be dragged onto each other, which would leave no quiet time.
                NightDial(
                    from, to,
                    onFrom = { if (it != to) from = it },
                    onTo = { if (it != from) to = it },
                    modifier = Modifier.padding(top = 12.dp),
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Presets.forEach { preset ->
                        val on = preset.start == from && preset.end == to
                        val pill = RoundedCornerShape(20.dp)
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(pill)
                                .background(if (on) Cyan.copy(alpha = 0.08f) else Color.Transparent)
                                .border(1.dp, if (on) Cyan else GlassEdge, pill)
                                .clickable {
                                    from = preset.start
                                    to = preset.end
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (twentyFour) preset.twentyFour else preset.twelve,
                                color = if (on) Cyan else Dim, fontSize = 12.sp, maxLines = 1,
                            )
                        }
                    }
                }
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val button = RoundedCornerShape(18.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(button)
                            .background(Color(0x10FFFFFF))
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Cancel", fontSize = 14.sp)
                    }
                    Box(
                        Modifier
                            .weight(2f)
                            .softGlow(Violet, 18.dp)
                            .clip(button)
                            .background(Brush.horizontalGradient(listOf(Moon, Violet)))
                            .clickable { onSave(from, to) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Save", color = OnMoon, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Bottom sheet that sets one time of day on the same 24 hour ring, for a reminder. */
@Composable
fun TimeDialSheet(start: Int, onSave: (minutes: Int) -> Unit, onDismiss: () -> Unit) {
    var minutes by rememberSaveable { mutableIntStateOf(start) }
    val context = LocalContext.current
    val today = Calendar.getInstance()
    val now = today.get(Calendar.HOUR_OF_DAY) * 60 + today.get(Calendar.MINUTE)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF171A38), Color(0xFF0C0E20))))
                    .border(1.dp, Amber.copy(alpha = 0.47f), shape)
                    // Keeps taps on the sheet from reaching the dismiss layer behind it.
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .padding(bottom = 12.dp)
                        .size(width = 42.dp, height = 4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x30FFFFFF)),
                )
                Text("Remind me at", color = Dim, fontSize = 13.sp)
                TimeDial(now, minutes, onChange = { minutes = it }, modifier = Modifier.padding(top = 8.dp))
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val button = RoundedCornerShape(18.dp)
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(button)
                            .background(Color(0x10FFFFFF))
                            .clickable(onClick = onDismiss)
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Cancel", fontSize = 14.sp)
                    }
                    Box(
                        Modifier
                            .weight(2f)
                            .softGlow(Amber, 18.dp)
                            .clip(button)
                            .background(Amber)
                            .clickable { onSave(minutes) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val day = if (minutes > now) "today" else "tomorrow"
                        Text(
                            "Set for $day ${minutesText(context, minutes)}",
                            color = OnNote, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** One handle to drag. The lit arc runs from now to the chosen time. */
@Composable
private fun TimeDial(now: Int, chosen: Int, onChange: (Int) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(chosen)
    val change by rememberUpdatedState(onChange)
    val bell = rememberVectorPainter(Icons.Bell)
    val measurer = rememberTextMeasurer()
    val context = LocalContext.current
    val wait = (chosen - now + DAY) % DAY

    Box(modifier.size(DialSize), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    val handleAt = ringPoint(middle, RingRadius.toPx(), current.toFloat())
                    // Only the handle can be dragged, so a stray touch changes nothing.
                    if ((down.position - handleAt).getDistance() > 36.dp.toPx()) return@awaitEachGesture
                    down.consume()
                    while (true) {
                        val move = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!move.pressed) break
                        change(minutesAt(move.position - middle))
                        move.consume()
                    }
                }
            },
        ) {
            val radius = RingRadius.toPx()
            drawCircle(Glass, radius, style = Stroke(32.dp.toPx()))
            drawArc(
                Amber,
                startAngle = now / 4f - 90f,
                sweepAngle = wait / 4f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                alpha = 0.45f,
                style = Stroke(30.dp.toPx(), cap = StrokeCap.Round),
            )
            dialMarks(measurer)
            handle(ringPoint(center, radius, chosen.toFloat()), bell, Amber, Color(0xFFE08A00))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(minutesText(context, chosen), fontSize = 30.sp, fontWeight = FontWeight.Light, maxLines = 1)
            val hours = wait / 60
            val rest = wait % 60
            val ahead = listOfNotNull(
                "$hours h".takeIf { hours > 0 },
                "$rest min".takeIf { rest > 0 },
            ).joinToString(" ")
            Text(if (ahead.isEmpty()) "in a day" else "in $ahead", color = Amber, fontSize = 12.sp)
        }
    }
}

/** The quarter hour ticks and the four times written round the inside of a dial. */
private fun DrawScope.dialMarks(measurer: TextMeasurer) {
    // A tick every quarter hour, longer on the hour.
    for (tick in 0 until DAY / STEP) {
        val onHour = tick % 4 == 0
        val minutes = (tick * STEP).toFloat()
        drawLine(
            Color.White.copy(alpha = if (onHour) 0.33f else 0.13f),
            ringPoint(center, 86.dp.toPx(), minutes),
            ringPoint(center, (if (onHour) 79 else 82).dp.toPx(), minutes),
            strokeWidth = 1.dp.toPx(),
        )
    }
    val tickStyle = TextStyle(color = Dim, fontSize = 11.sp)
    label(measurer.measure("12 AM", tickStyle), 0f, 64.dp)
    label(measurer.measure("6 AM", tickStyle), 6f, 55.dp)
    label(measurer.measure("12 PM", tickStyle), 12f, 64.dp)
    label(measurer.measure("6 PM", tickStyle), 18f, 55.dp)
}

/** Glow around a wide rounded button, where the round [glow] would not reach the ends. */
private fun Modifier.softGlow(color: Color, corner: Dp): Modifier = drawBehind {
    for (layer in 1..4) {
        val spread = (layer * 2).dp.toPx()
        drawRoundRect(
            color.copy(alpha = 0.07f),
            topLeft = Offset(-spread, -spread),
            size = Size(size.width + spread * 2, size.height + spread * 2),
            cornerRadius = CornerRadius(corner.toPx() + spread),
        )
    }
}

@Composable
private fun EndTile(label: String, icon: ImageVector, color: Color, minutes: Int, modifier: Modifier) {
    val shape = RoundedCornerShape(20.dp)
    val time = minutesText(LocalContext.current, minutes)
    val split = time.indexOfLast { it.isWhitespace() }
    Column(
        modifier
            .clip(shape)
            .background(Glass)
            .border(1.dp, GlassEdge, shape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, Modifier.padding(end = 6.dp).size(13.dp), tint = color)
            Text(label, color = Dim, fontSize = 12.sp)
        }
        // AM or PM is drawn smaller than the time itself.
        Text(
            buildAnnotatedString {
                if (split < 0) {
                    append(time)
                } else {
                    append(time.substring(0, split))
                    withStyle(SpanStyle(fontSize = 13.sp)) { append(time.substring(split)) }
                }
            },
            color = color, fontSize = 28.sp, fontWeight = FontWeight.Light, maxLines = 1,
        )
    }
}

/** Midnight is at the top and the day runs clockwise. */
private fun ringPoint(middle: Offset, radius: Float, minutes: Float): Offset {
    val angle = minutes / DAY * 2 * PI.toFloat()
    return Offset(middle.x + radius * sin(angle), middle.y - radius * cos(angle))
}

/** The time under a finger, from its offset to the middle of the dial. */
private fun minutesAt(offset: Offset): Int {
    val turn = atan2(offset.x, -offset.y) / (2 * PI.toFloat())
    val minutes = (if (turn < 0) turn + 1 else turn) * DAY
    return (minutes / STEP).roundToInt() * STEP % DAY
}

@Composable
private fun NightDial(from: Int, to: Int, onFrom: (Int) -> Unit, onTo: (Int) -> Unit, modifier: Modifier) {
    val currentFrom by rememberUpdatedState(from)
    val currentTo by rememberUpdatedState(to)
    val moveFrom by rememberUpdatedState(onFrom)
    val moveTo by rememberUpdatedState(onTo)
    val moon = rememberVectorPainter(Icons.Moon)
    val sun = rememberVectorPainter(Icons.Sun)
    val measurer = rememberTextMeasurer()
    val length = (to - from + DAY) % DAY

    Box(modifier.size(DialSize), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val middle = Offset(size.width / 2f, size.height / 2f)
                    val radius = RingRadius.toPx()
                    val nearFrom = (down.position - ringPoint(middle, radius, currentFrom.toFloat())).getDistance()
                    val nearTo = (down.position - ringPoint(middle, radius, currentTo.toFloat())).getDistance()
                    // Only the moon and the sun can be dragged, so a stray touch changes nothing.
                    if (min(nearFrom, nearTo) > 36.dp.toPx()) return@awaitEachGesture
                    val movingFrom = nearFrom <= nearTo
                    down.consume()
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val minutes = minutesAt(change.position - middle)
                        if (movingFrom) moveFrom(minutes) else moveTo(minutes)
                        change.consume()
                    }
                }
            },
        ) {
            val radius = RingRadius.toPx()
            val first = ringPoint(center, radius, from.toFloat())
            val last = ringPoint(center, radius, to.toFloat())

            drawCircle(Glass, radius, style = Stroke(32.dp.toPx()))
            fun arc(brush: Brush, width: Dp, alpha: Float = 1f) = drawArc(
                brush,
                startAngle = from / 4f - 90f,
                sweepAngle = length / 4f,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
                alpha = alpha,
                style = Stroke(width.toPx(), cap = StrokeCap.Round),
            )
            val violet = Brush.linearGradient(listOf(Violet, Violet))
            arc(violet, 46.dp, 0.12f)
            arc(violet, 38.dp, 0.18f)
            arc(Brush.linearGradient(listOf(Moon, Violet, Amber), start = first, end = last), 30.dp)

            dialMarks(measurer)

            handle(first, moon, Violet, Color(0xFF6C3CF0))
            handle(last, sun, Amber, Color(0xFFE08A00))
        }
        val hours = length / 60
        val rest = length % 60
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (length in 1..59) "$rest min" else "$hours h", fontSize = 34.sp, fontWeight = FontWeight.Light)
            Text(if (hours > 0 && rest > 0) "$rest min of quiet" else "of quiet", color = Moon, fontSize = 12.sp)
        }
    }
}

private fun DrawScope.label(text: TextLayoutResult, hour: Float, distance: Dp) {
    val at = ringPoint(center, distance.toPx(), hour * 60)
    drawText(text, topLeft = Offset(at.x - text.size.width / 2f, at.y - text.size.height / 2f))
}

private fun DrawScope.handle(at: Offset, icon: VectorPainter, halo: Color, ink: Color) {
    drawCircle(halo.copy(alpha = 0.35f), 23.dp.toPx(), at)
    drawCircle(Color.White, 17.dp.toPx(), at)
    val side = 22.dp.toPx()
    translate(at.x - side / 2, at.y - side / 2) {
        with(icon) { draw(Size(side, side), colorFilter = ColorFilter.tint(ink)) }
    }
}
