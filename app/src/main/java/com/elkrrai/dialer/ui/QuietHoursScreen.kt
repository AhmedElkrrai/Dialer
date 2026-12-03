package com.elkrrai.dialer.ui

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.QuietHours
import com.elkrrai.dialer.data.QuietSettings
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Date

private val DayChips = listOf(
    Calendar.SATURDAY to "Sa", Calendar.SUNDAY to "Su", Calendar.MONDAY to "Mo", Calendar.TUESDAY to "Tu",
    Calendar.WEDNESDAY to "We", Calendar.THURSDAY to "Th", Calendar.FRIDAY to "Fr",
)

/** The quiet period running now, or null. Checked again every few seconds while shown. */
@Composable
fun rememberQuietWindow(): LongRange? {
    val settings by QuietHours.settings.collectAsState()
    val window by produceState(settings.window(System.currentTimeMillis()), settings) {
        while (true) {
            value = settings.window(System.currentTimeMillis())
            delay(15_000)
        }
    }
    return window
}

/** A time of day the way the phone shows it. */
fun clockText(context: Context, time: Long): String = DateFormat.getTimeFormat(context).format(Date(time))

internal fun minutesText(context: Context, minutes: Int): String {
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
    }
    return clockText(context, time.timeInMillis)
}

@Composable
fun QuietHoursScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by QuietHours.settings.collectAsState()
    val categories by Categories.list.collectAsState()
    val window = rememberQuietWindow()

    var picking by rememberSaveable { mutableStateOf(false) }

    fun change(next: QuietSettings) = QuietHours.update(next)

    if (picking) {
        NightDialSheet(
            start = settings.start,
            end = settings.end,
            onSave = { start, end ->
                change(QuietHours.settings.value.copy(start = start, end = end))
                picking = false
            },
            onDismiss = { picking = false },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconSquare(Icons.Back, "Back", onClick = onBack)
            Text("Quiet hours", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
            val hero = RoundedCornerShape(26.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(hero)
                    .background(Violet.copy(alpha = if (settings.enabled) 0.25f else 0.08f))
                    .border(1.dp, Violet.copy(alpha = 0.45f), hero)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MoonOrb(settings.enabled)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(if (settings.enabled) "Quiet hours on" else "Quiet hours off", fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !settings.enabled -> "Every call rings"
                            window != null -> "Active now, until ${clockText(context, window.last)}"
                            settings.start == settings.end -> "Start and end are the same"
                            settings.days.isEmpty() -> "No days chosen"
                            else -> "Starts at ${minutesText(context, settings.start)}"
                        },
                        color = Dim, fontSize = 12.sp,
                    )
                }
                QuietSwitch(settings.enabled) { change(settings.copy(enabled = it)) }
            }

            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TimeCard("From", minutesText(context, settings.start), Modifier.weight(1f)) { picking = true }
                TimeCard("To", minutesText(context, settings.end), Modifier.weight(1f)) { picking = true }
            }

            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayChips.forEach { (day, label) ->
                    val on = day in settings.days
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(CircleShape)
                            .background(if (on) Moon else Glass)
                            .clickable {
                                change(settings.copy(days = if (on) settings.days - day else settings.days + day))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (on) Bg else Dim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Text(
                "WHO CAN STILL RING", color = Dim, fontSize = 11.sp, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(start = 6.dp, top = 16.dp, bottom = 8.dp),
            )
            val card = RoundedCornerShape(24.dp)
            Column(Modifier.fillMaxWidth().clip(card).background(Glass).border(1.dp, GlassEdge, card).padding(14.dp)) {
                Option("Favorites", "Your starred contacts", settings.favorites) {
                    change(settings.copy(favorites = it))
                }
                Option("Repeat callers", "A second call within 15 minutes", settings.repeatCallers) {
                    change(settings.copy(repeatCallers = it))
                }
                Text("Categories", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                Text("Tap the ones that can ring", color = Dim, fontSize = 12.sp)
                Row(
                    Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categories.forEach { category ->
                        val key = category.name.lowercase()
                        val on = key in settings.categories
                        FilterChip(category.name, selected = on, color = categoryStyle(category).ring) {
                            change(
                                settings.copy(categories = if (on) settings.categories - key else settings.categories + key)
                            )
                        }
                    }
                }
            }
            Text(
                "Everyone else is silenced, including unknown and private numbers. They hear normal " +
                    "ringing, and you see the call in Recents. Each day means the night that starts on it.",
                color = Dim, fontSize = 12.sp, modifier = Modifier.padding(8.dp),
            )
        }
    }
}

/** Glowing like a small moon while quiet hours are switched on. */
@Composable
private fun MoonOrb(lit: Boolean) {
    val surface = if (lit) {
        Modifier.drawBehind {
            drawRect(
                Brush.radialGradient(
                    0f to Color.White, 0.55f to Moon, 1f to Violet,
                    center = Offset(size.width * 0.35f, size.height * 0.3f),
                    radius = size.width * 0.95f,
                )
            )
        }
    } else {
        Modifier.background(Glass)
    }
    Box(
        Modifier.size(48.dp).then(if (lit) Modifier.glow(Moon) else Modifier).clip(CircleShape).then(surface),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Moon, contentDescription = null, Modifier.size(26.dp), tint = if (lit) OnMoon else Dim)
    }
}

@Composable
internal fun QuietSwitch(checked: Boolean, color: Color = Violet, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = color,
            uncheckedThumbColor = Dim,
            uncheckedTrackColor = Glass,
        ),
    )
}

@Composable
private fun TimeCard(label: String, time: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier
            .clip(shape)
            .background(Glass)
            .border(1.dp, GlassEdge, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(label, color = Dim, fontSize = 12.sp)
        Text(time, color = Cyan, fontSize = 26.sp, fontWeight = FontWeight.Light, maxLines = 1)
    }
}

@Composable
private fun Option(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(detail, color = Dim, fontSize = 12.sp)
        }
        QuietSwitch(checked, onChange = onChange)
    }
}
