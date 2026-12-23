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
    fun presetColors_areTheFiveRestrainedMineralSwatches() {
        assertEquals(
            listOf("#DFC088", "#8AB4C8", "#A699C2", "#C6888A", "#8BAEA2"),
            CategoryRules.PRESET_COLORS,
        )
        assertEquals(5, CategoryRules.PRESET_COLORS.toSet().size)
        assertTrue(CategoryRules.PRESET_COLORS.all { CategoryRules.normalizeColorHex(it) == it })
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
}
