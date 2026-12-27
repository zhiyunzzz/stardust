package com.stardust.app.core.category

import com.stardust.app.data.local.entity.CategoryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryRulesTest {
    @Test
    fun validName_trimsAndEnforcesTwentyCodePointLimit() {
        assertEquals("项目开发", CategoryRules.validName("  项目开发 \n"))
        assertEquals(20, CategoryRules.validName("字".repeat(20))?.length)
        assertNull(CategoryRules.validName("   "))
        assertNull(CategoryRules.validName("字".repeat(21)))
        assertEquals("分类名称不能为空", CategoryRules.nameError("  "))
        assertEquals("分类名称最多 20 字", CategoryRules.nameError("字".repeat(21)))
        assertNull(CategoryRules.nameError(" 日常 "))
        assertEquals("日常", CategoryRules.normalizeName(" 日常 "))
    }

    @Test
    fun normalizeColorHex_canonicalisesSixDigitHexAndRejectsGarbage() {
        assertEquals("#DFC088", CategoryRules.normalizeColorHex("#dfc088"))
        assertEquals("#8AB4C8", CategoryRules.normalizeColorHex(" 8ab4c8 "))
        assertNull(CategoryRules.normalizeColorHex("#FFF"))
        assertNull(CategoryRules.normalizeColorHex("#GGGGGG"))
        assertNull(CategoryRules.normalizeColorHex("1234567"))
        assertNull(CategoryRules.normalizeColorHex("#"))
    }

    @Test
    fun presetColors_areTheTwelveRestrainedMineralSwatches() {
        assertEquals(
            listOf(
                "#DFC088", "#8AB4C8", "#A699C2", "#C6888A",
                "#C4977C", "#B7A78D", "#8BAEA2", "#B090A6",
                "#938A87", "#9AA57F", "#79A0A8", "#7E93B3",
            ),
            CategoryRules.PRESET_COLORS,
        )
        assertEquals(12, CategoryRules.PRESET_COLORS.toSet().size)
        assertTrue(CategoryRules.PRESET_COLORS.all { CategoryRules.normalizeColorHex(it) == it })
    }

    @Test
    fun presetColors_formAHueSweepAcrossRows_andADarkerColumnGradient() {
        val rows = CategoryRules.PRESET_COLORS.chunked(4)
        assertEquals(3, rows.size)
        rows.forEach { row ->
            assertEquals(4, row.size)
            for (column in 0 until 3) {
                assertTrue(
                    "row must sweep hue left-to-right: $row",
                    hue(row[column]) < hue(row[column + 1]),
                )
            }
        }
        for (column in 0..3) {
            for (row in 0 until 2) {
                assertTrue(
                    "column $column must darken top-to-bottom: $rows",
                    lightness(rows[row][column]) > lightness(rows[row + 1][column]),
                )
            }
        }
    }

    @Test
    fun nextSortOrder_appendsAfterTheHighestExistingOrder() {
        assertEquals(0, CategoryRules.nextSortOrder(emptyList()))
        val existing = listOf(
            CategoryEntity(id = "a", name = "A", colorHex = "#DFC088", sortOrder = 0, createdAt = 1L),
            CategoryEntity(id = "b", name = "B", colorHex = "#8AB4C8", sortOrder = 5, createdAt = 2L),
        )
        assertEquals(6, CategoryRules.nextSortOrder(existing))
        val negative = existing.map { it.copy(sortOrder = -4) }
        assertEquals(0, CategoryRules.nextSortOrder(negative).coerceAtLeast(0))
    }

    private fun rgb(hex: String): Triple<Float, Float, Float> = Triple(
        hex.substring(1, 3).toInt(16) / 255f,
        hex.substring(3, 5).toInt(16) / 255f,
        hex.substring(5, 7).toInt(16) / 255f,
    )

    private fun hue(hex: String): Float {
        val (r, g, b) = rgb(hex)
        val max = maxOf(r, g, b)
        val delta = max - minOf(r, g, b)
        if (delta == 0f) return 0f
        val sector = when (max) {
            r -> (g - b) / delta
            g -> (b - r) / delta + 2f
            else -> (r - g) / delta + 4f
        }
        val degrees = sector * 60f
        return if (degrees < 0f) degrees + 360f else degrees
    }

    /** HSL lightness, kept in the 0..255 range so comparisons stay intuitive. */
    private fun lightness(hex: String): Float {
        val (r, g, b) = rgb(hex)
        return (maxOf(r, g, b) + minOf(r, g, b)) * 127.5f
    }
}
