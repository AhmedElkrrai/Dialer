package com.elkrrai.dialer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.elkrrai.dialer.data.Categories
import com.elkrrai.dialer.data.Category
import kotlinx.coroutines.launch

private val DialogColor = androidx.compose.ui.graphics.Color(0xFF141830)

/** Adds the selected contacts to a category, or takes them out of one. */
@Composable
fun AssignDialog(
    count: Int,
    onAdd: (Category) -> Unit,
    onRemove: (Category) -> Unit,
    onDismiss: () -> Unit,
) {
    val categories by Categories.list.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogColor,
        title = { Text(if (count == 1) "1 contact" else "$count contacts") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                categories.forEach { category ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Dot(category.color)
                        Text(category.name, modifier = Modifier.weight(1f).padding(start = 10.dp))
                        TextButton(onClick = { onAdd(category) }) { Text("Add") }
                        TextButton(onClick = { onRemove(category) }) { Text("Remove", color = Dim) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
fun ManageCategoriesDialog(onDismiss: () -> Unit) {
    val categories by Categories.list.collectAsState()
    var editing by remember { mutableStateOf<Category?>(null) }
    var creating by remember { mutableStateOf(false) }

    if (creating || editing != null) {
        EditCategoryDialog(editing) {
            creating = false
            editing = null
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogColor,
        title = { Text("Categories") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                categories.forEach { category ->
                    Row(
                        Modifier.fillMaxWidth().clickable { editing = category }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(category.color)
                        Text(category.name, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                        Text("Edit", color = Dim, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { creating = true }) { Text("New category") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Creates a category when [category] is null. Built-in ones can only change colour. */
@Composable
private fun EditCategoryDialog(category: Category?, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(category?.name.orEmpty()) }
    var color by remember { mutableIntStateOf(category?.color ?: 3) }
    val trimmed = name.trim()
    val problem = when {
        trimmed.isEmpty() -> "Enter a name"
        !Categories.isNameFree(trimmed, category) -> "That name is taken"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDone,
        containerColor = DialogColor,
        title = { Text(if (category == null) "New category" else "Edit category") },
        text = {
            Column {
                if (category?.builtIn == true) {
                    Text(category.name, fontSize = 18.sp)
                } else {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(24) },
                        singleLine = true,
                        label = { Text("Name") },
                        supportingText = { if (problem != null && name.isNotEmpty()) Text(problem) },
                    )
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CategoryPalette.forEachIndexed { index, style ->
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(style.ring)
                                .border(if (index == color) 3.dp else 0.dp, if (index == color) Ink else style.ring, CircleShape)
                                .clickable { color = index }
                        )
                    }
                }
                if (category != null && !category.builtIn) {
                    TextButton(
                        onClick = {
                            Categories.remove(context, category)
                            onDone()
                        },
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text("Remove category", color = Red) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    problem != null -> Unit
                    category == null -> {
                        Categories.add(context, trimmed, color)
                        onDone()
                    }
                    // Close only after renaming the phone's groups, so it isn't cancelled halfway.
                    else -> scope.launch {
                        Categories.update(context, category, trimmed, color)
                        onDone()
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

@Composable
private fun Dot(color: Int) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(CategoryPalette.getOrNull(color)?.ring ?: NoCategoryStyle.ring))
}
