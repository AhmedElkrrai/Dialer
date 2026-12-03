package com.elkrrai.dialer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.elkrrai.dialer.data.AvatarGroup
import com.elkrrai.dialer.data.Avatars

/** Grid of the cartoon avatars. [onPick] gets [Avatars.NONE] to go back to the photo or initial. */
@Composable
fun AvatarPickerDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var group by remember { mutableStateOf(Avatars.face(current)?.group ?: AvatarGroup.YOUNG_MEN) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141830),
        title = { Text("Choose avatar") },
        text = {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AvatarGroup.entries.forEach {
                        Segment(it.label, it == group, Modifier.weight(1f)) { group = it }
                    }
                }
                // A fixed height, so the dialog doesn't jump between groups.
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.padding(top = 12.dp).height(300.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(Avatars.all.filter { it.group == group }, key = { it.id }) { face ->
                        val bitmap = rememberFace(face.id, small = true) ?: return@items
                        Image(
                            bitmap,
                            contentDescription = "Avatar ${face.id}",
                            modifier = Modifier
                                .aspectRatio(1f)
                                .border(3.dp, if (face.id == current) Cyan else Color.Transparent, CircleShape)
                                .padding(5.dp)
                                .fillMaxSize()
                                .clip(CircleShape)
                                .clickable { onPick(face.id) },
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = { onPick(Avatars.NONE) }) { Text("No avatar", color = Dim) } },
    )
}
