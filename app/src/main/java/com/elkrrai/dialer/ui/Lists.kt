package com.elkrrai.dialer.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// Pieces shared by the Recents and Contacts lists.

@Composable
fun Hint(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = Dim, textAlign = TextAlign.Center)
    }
}

@Composable
fun FilterChip(label: String, selected: Boolean, badge: Int = 0, color: Color? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .then(
                when {
                    selected && color != null -> Modifier.background(color)
                    selected -> Modifier.background(Brush.horizontalGradient(listOf(Cyan, Violet)))
                    color != null -> Modifier.background(color.copy(alpha = 0.1f))
                        .border(1.dp, color.copy(alpha = 0.45f), CircleShape)
                    else -> Modifier.background(Glass).border(1.dp, GlassEdge, CircleShape)
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = if (selected) Bg else color ?: Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (badge > 0) {
            Text(
                badge.toString(), color = Color.White, fontSize = 11.sp,
                modifier = Modifier.padding(start = 6.dp).clip(CircleShape).background(Red).padding(horizontal = 7.dp),
            )
        }
    }
}

@Composable
fun Action(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier,
    primary: Boolean = false,
) {
    val content = if (primary) OnBright else Ink
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .then(if (primary) Modifier.background(GoBrush) else Modifier.background(Glass))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.padding(end = 6.dp).size(18.dp), tint = content)
        Text(label, color = content, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Drag right past a third of the row and let go to call. A buzz marks the point of no return. */
@Composable
fun SwipeToCall(enabled: Boolean, onCall: () -> Unit, content: @Composable (swiping: Boolean) -> Unit) {
    val call by rememberUpdatedState(onCall)
    val haptics = LocalHapticFeedback.current
    var offset by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }

    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width }) {
        if (offset > 0f) {
            Box(Modifier.matchParentSize().clip(RoundedCornerShape(24.dp)).background(GoBrush)) {
                Row(Modifier.align(Alignment.CenterStart).padding(start = 18.dp)) {
                    Icon(Icons.Phone, contentDescription = null, Modifier.size(20.dp), tint = OnBright)
                    Text(
                        if (offset >= width * 0.35f) "Release" else "Call",
                        color = OnBright, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.roundToInt(), 0) }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (offset >= width * 0.35f) call()
                            offset = 0f
                        },
                        onDragCancel = { offset = 0f },
                    ) { change, dragAmount ->
                        change.consume()
                        val before = offset
                        offset = (offset + dragAmount).coerceIn(0f, width * 0.6f)
                        if (before < width * 0.35f && offset >= width * 0.35f) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
        ) {
            content(offset > 0f)
        }
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Glass)
            .border(1.dp, GlassEdge, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Search, contentDescription = null, Modifier.size(18.dp), tint = Dim)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            if (value.isEmpty()) Text(hint, color = Dim, fontSize = 14.sp)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Ink, fontSize = 14.sp),
                cursorBrush = SolidColor(Cyan),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Close, contentDescription = "Clear search",
                Modifier.size(20.dp).clip(CircleShape).clickable { onChange("") },
                tint = Dim,
            )
        }
    }
}

@Composable
fun IconSquare(icon: ImageVector, description: String, selected: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Cyan else Glass)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, Modifier.size(20.dp), tint = if (selected) Bg else Ink)
    }
}

fun sendText(context: Context, number: String) {
    openIntent(context, Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)))
}

fun openIntent(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, "No app can open this", Toast.LENGTH_SHORT).show() }
}
