package com.elkrrai.dialer.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val KeyRows = listOf(
    listOf('1' to "", '2' to "ABC", '3' to "DEF"),
    listOf('4' to "GHI", '5' to "JKL", '6' to "MNO"),
    listOf('7' to "PQRS", '8' to "TUV", '9' to "WXYZ"),
    listOf('*' to "", '0' to "+", '#' to ""),
)

/** The 12-key pad, shared by the dialer and the in-call tone keypad. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeyGrid(onKey: (Char) -> Unit, keyHeight: Dp = 64.dp, onZeroLongPress: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        KeyRows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { (key, letters) ->
                    val shape = RoundedCornerShape(26.dp)
                    Column(
                        Modifier
                            .size(width = 76.dp, height = keyHeight)
                            .clip(shape)
                            .background(Glass)
                            .border(1.dp, GlassEdge, shape)
                            .combinedClickable(
                                onClick = { onKey(key) },
                                onLongClick = if (key == '0') onZeroLongPress else null,
                            ),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(key.toString(), fontSize = 26.sp)
                        if (letters.isNotEmpty()) Text(letters, fontSize = 9.sp, color = Dim, letterSpacing = 2.sp)
                    }
                }
            }
        }
    }
}
