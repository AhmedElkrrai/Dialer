package com.elkrrai.dialer.ui

import androidx.compose.ui.graphics.Color
import com.elkrrai.dialer.data.Category

data class CategoryStyle(val ring: Color, val fill: List<Color>)

/** Colours a category can have. A category stores its position in this list, so only append. */
val CategoryPalette = listOf(
    CategoryStyle(Magenta, listOf(Magenta, Color(0xFF7A2BFF))),
    CategoryStyle(Cyan, listOf(Cyan, Color(0xFF2457FF))),
    CategoryStyle(Amber, listOf(Amber, Color(0xFFFF3D6E))),
    CategoryStyle(Green, listOf(Color(0xFF1FD98A), Color(0xFF0E7C86))),
    CategoryStyle(Violet, listOf(Violet, Color(0xFF3B2A99))),
    CategoryStyle(Color(0xFFFF7A59), listOf(Color(0xFFFF7A59), Color(0xFFB4234A))),
)

val NoCategoryStyle = CategoryStyle(Color(0xFF9AA3C7), listOf(Color(0xFF9AA3C7), Color(0xFF434A6E)))

fun categoryStyle(category: Category?): CategoryStyle =
    category?.let { CategoryPalette.getOrNull(it.color) } ?: NoCategoryStyle
