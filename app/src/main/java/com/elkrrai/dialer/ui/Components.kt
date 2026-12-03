package com.elkrrai.dialer.ui

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.Avatars
import com.elkrrai.dialer.data.Contacts

/** Soft colour washes behind a screen. */
fun Modifier.aura(top: Color, bottom: Color, strength: Float = 0.24f): Modifier = drawBehind {
    drawRect(Bg)
    drawRect(
        Brush.radialGradient(
            listOf(top.copy(alpha = strength), Color.Transparent),
            center = Offset(size.width * 0.3f, size.height * 0.1f),
            radius = size.width * 1.1f,
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(bottom.copy(alpha = strength * 0.7f), Color.Transparent),
            center = Offset(size.width * 0.7f, size.height),
            radius = size.width,
        )
    )
}

/** Radial glow. Used instead of coloured shadows, which older Android versions can't draw. */
fun Modifier.glow(color: Color): Modifier = drawBehind {
    val radius = size.minDimension * 0.9f
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = 0.55f), Color.Transparent), center, radius),
        radius,
    )
}

@Composable
fun Avatar(
    name: String,
    photoUri: String?,
    size: Dp,
    ring: Color,
    modifier: Modifier = Modifier,
    colors: List<Color> = AvatarColors,
    /** A cartoon avatar id, shown instead of the photo. */
    face: Int = Avatars.NONE,
) {
    val context = LocalContext.current
    val cartoon = rememberFace(face, small = size <= 80.dp)
    // No point loading a photo that the cartoon covers.
    val shownUri = photoUri.takeIf { cartoon == null }
    val photo by produceState(shownUri?.let { Contacts.cachedPhoto(it) }, shownUri) {
        value = shownUri?.let { Contacts.photo(context, it) }
    }
    Box(
        modifier
            .size(size)
            .border(3.dp, ring, CircleShape)
            .padding(6.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = cartoon ?: photo
        if (bitmap != null) {
            Image(bitmap, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val initial = name.firstOrNull { it.isLetter() }?.uppercase() ?: "#"
            Text(initial, color = Color.White, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** The picture for a cartoon avatar id, or null for none. */
@Composable
fun rememberFace(id: Int, small: Boolean = false): ImageBitmap? {
    val context = LocalContext.current
    return remember(id, small) { Avatars.face(id)?.let { Avatars.bitmap(context, it, small) } }
}

/** The avatar id saved for a contact with these numbers, kept up to date. */
@Composable
fun faceFor(numbers: List<String>): Int {
    val choices by Avatars.choices.collectAsState()
    return Avatars.of(choices, numbers)
}

/** Avatar surrounded by rings that ripple outwards while a call is being set up. */
@Composable
fun Halo(
    name: String,
    photoUri: String?,
    color: Color,
    pulsing: Boolean,
    diameter: Dp,
    colors: List<Color> = AvatarColors,
    face: Int = Avatars.NONE,
) {
    val transition = rememberInfiniteTransition(label = "halo")
    val rings = List(3) { index ->
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(2400, easing = LinearOutSlowInEasing),
                RepeatMode.Restart,
                StartOffset(index * 800),
            ),
            label = "ring",
        )
    }
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                val base = size.minDimension * 0.3f
                rings.forEachIndexed { index, progress ->
                    val scale = if (pulsing) 1f + progress.value * 0.7f else 1.2f + index * 0.22f
                    val alpha = if (pulsing) 0.7f * (1f - progress.value) else 0.35f - index * 0.12f
                    drawCircle(color.copy(alpha = alpha.coerceIn(0f, 1f)), base * scale, style = Stroke(2.dp.toPx()))
                }
            }
        )
        Avatar(name, photoUri, diameter * 0.63f, color, Modifier.glow(color), colors, face)
    }
}

/** Full-width pill button. A null [brush] gives the quiet glass style. */
@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    brush: Brush? = null,
    contentColor: Color = Ink,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .clip(CircleShape)
            .then(
                if (brush != null) Modifier.background(brush)
                else Modifier.background(Glass).border(1.dp, GlassEdge, CircleShape)
            )
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.padding(end = 10.dp).width(22.dp), tint = contentColor)
        }
        Text(label, color = contentColor, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}
