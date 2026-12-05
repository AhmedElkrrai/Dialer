package com.elkrrai.dialer.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp

/** How wide the name and the line under it are in each placeholder row, so they don't look stamped. */
private val RowWidths = listOf(
    0.62f to 0.34f, 0.48f to 0.40f, 0.70f to 0.30f, 0.55f to 0.36f,
    0.44f to 0.28f, 0.66f to 0.42f, 0.52f to 0.32f,
)

private val Unlit = Color(0x0FFFFFFF)

/** The shape of the call list, with a light sweeping across it, until the names are in. */
@Composable
fun RecentsPlaceholder() {
    val sweep = rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing)),
        label = "sweep",
    )
    // Not scrollable; it is only a list so rows that don't fit are cut off rather than squashed.
    LazyColumn(
        Modifier.fillMaxSize().clearAndSetSemantics { contentDescription = "Loading contacts" },
        userScrollEnabled = false,
    ) {
        item {
            Box(
                Modifier
                    .padding(start = 6.dp, top = 14.dp, bottom = 6.dp)
                    .size(60.dp, 11.dp)
                    .clip(CircleShape)
                    .background(Glass),
            )
        }
        items(RowWidths) { (name, detail) ->
            Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(54.dp).shimmer(sweep, CircleShape))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Box(Modifier.fillMaxWidth(name).height(13.dp).shimmer(sweep, CircleShape))
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .fillMaxWidth(detail)
                            .height(10.dp)
                            .alpha(0.7f)
                            .shimmer(sweep, CircleShape),
                    )
                }
                Box(Modifier.size(34.dp, 10.dp).shimmer(sweep, CircleShape))
            }
        }
    }
}

/**
 * A grey block lit by one band of light shared by the whole screen: the gradient is placed by
 * where the block sits, not by the block's own edges. [sweep] runs 0 to 1 once per pass.
 */
@Composable
private fun Modifier.shimmer(sweep: State<Float>, shape: Shape): Modifier {
    val width = LocalWindowInfo.current.containerSize.width.toFloat()
    var left by remember { mutableFloatStateOf(0f) }
    return onGloballyPositioned { left = it.positionInRoot().x }
        .clip(shape)
        // Reading the animation while drawing redraws the block without recomposing it.
        .drawBehind {
            val start = sweep.value * width - left
            drawRect(
                Brush.horizontalGradient(
                    0.30f to Unlit,
                    0.45f to Violet.copy(alpha = 0.33f),
                    0.55f to Cyan.copy(alpha = 0.27f),
                    0.70f to Unlit,
                    startX = start,
                    endX = start + width,
                    tileMode = TileMode.Repeated,
                ),
            )
        }
}
