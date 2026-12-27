package com.stardust.app.entry

import com.stardust.app.R
import com.stardust.app.core.entry.TileIconStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Guards the three selectable control-center tile icons against visual-spec drift. */
class TileIconWiringTest {
    private val resDir: File by lazy {
        listOf(File("src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: error("Cannot locate app/src/main/res from ${File(".").absolutePath}")
    }

    private val files = mapOf(
        TileIconStyle.PEN_STAR to "ic_tile_pen_star",
        TileIconStyle.LOGBOOK_STAR to "ic_tile_logbook_star",
        TileIconStyle.MEMO_STAR to "ic_tile_memo_star",
    )

    private fun parse(relativePath: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(File(resDir, relativePath))
    }

    private fun attr(element: Element, localName: String): String =
        element.getAttributeNS(ANDROID_NS, localName)

    private fun paths(document: Document): List<Element> {
        val nodes = document.getElementsByTagName("path")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    private fun document(style: TileIconStyle): Document =
        parse("drawable/${files.getValue(style)}.xml")

    @Test
    fun styles_mapToThreeDistinctDrawableResourcesThatExist() {
        assertEquals(3, TileIconStyle.entries.size)
        assertEquals(
            listOf(R.drawable.ic_tile_pen_star, R.drawable.ic_tile_logbook_star, R.drawable.ic_tile_memo_star),
            TileIconStyle.entries.map(TileIconResources::drawableRes),
        )
        assertEquals(3, TileIconStyle.entries.map(TileIconResources::drawableRes).toSet().size)
        for ((style, fileName) in files) {
            assertTrue("Missing drawable for $style", File(resDir, "drawable/$fileName.xml").isFile)
        }
    }

    @Test
    fun everyTileIcon_isASingleColor30dpVectorOnA24ViewportWithoutGradientsOrAlpha() {
        val allowedColors = setOf("#FFFFFFFF", "@android:color/transparent")
        for (style in TileIconStyle.entries) {
            val document = document(style)
            val root = document.documentElement
            assertEquals("$style root", "vector", root.tagName)
            assertEquals("30dp", attr(root, "width"))
            assertEquals("30dp", attr(root, "height"))
            assertEquals("24", attr(root, "viewportWidth"))
            assertEquals("24", attr(root, "viewportHeight"))
            assertEquals(0, document.getElementsByTagName("gradient").length)
            assertEquals(0, document.getElementsByTagName("group").length)

            val pathElements = paths(document)
            assertTrue("$style needs at least three paths", pathElements.size >= 3)
            for (path in pathElements) {
                assertTrue(attr(path, "pathData").isNotBlank())
                for (name in listOf("fillColor", "strokeColor")) {
                    val value = attr(path, name)
                    if (value.isNotEmpty()) assertTrue("Unexpected $style $name=$value", value in allowedColors)
                }
                assertEquals("", attr(path, "fillAlpha"))
                assertEquals("", attr(path, "strokeAlpha"))
            }
        }
    }

    @Test
    fun penStar_usesEvenOddVentAndSlitPlusShortNeckAndCompanionDot() {
        val pathElements = paths(document(TileIconStyle.PEN_STAR))
        assertEquals(3, pathElements.size)
        val nib = pathElements.single { attr(it, "fillType") == "evenOdd" }
        assertEquals("#FFFFFFFF", attr(nib, "fillColor"))
        val data = attr(nib, "pathData")
        // Outer nib contour + circular breather hole + tapered slit = three subpaths.
        assertEquals(3, data.count { it == 'M' || it == 'm' })
        assertEquals(3, data.count { it == 'Z' || it == 'z' })
        assertTrue("Missing circular breather-hole arcs", data.contains("A1.325,1.325"))
        assertTrue("Missing dot r≈1.8", attr(pathElements[2], "pathData").contains("A1.8,1.8"))
        assertFalse("Nib must not be a stroke-only outline", attr(nib, "strokeColor").isNotEmpty())
        for (path in pathElements) assertEquals("#FFFFFFFF", attr(path, "fillColor"))
    }

    @Test
    fun logbookAndMemo_useTwoDpFramesWithSpecifiedDots() {
        val logbook = paths(document(TileIconStyle.LOGBOOK_STAR))
        assertEquals(3, logbook.size)
        assertEquals("2", attr(logbook[0], "strokeWidth"))
        assertEquals("2", attr(logbook[1], "strokeWidth"))
        assertEquals("@android:color/transparent", attr(logbook[0], "fillColor"))
        assertEquals("#FFFFFFFF", attr(logbook[0], "strokeColor"))
        assertTrue("Logbook frame needs rx=2.5 corners", attr(logbook[0], "pathData").contains("A2.5,2.5"))
        assertTrue("Missing r=2.0 cover dot", attr(logbook[2], "pathData").contains("A2.0,2.0"))

        val memo = paths(document(TileIconStyle.MEMO_STAR))
        assertEquals(3, memo.size)
        assertEquals("2", attr(memo[0], "strokeWidth"))
        assertEquals("2", attr(memo[1], "strokeWidth"))
        assertEquals("@android:color/transparent", attr(memo[0], "fillColor"))
        assertTrue("Memo sheet needs a cut top-right corner", attr(memo[0], "pathData").contains("L21,8.6"))
        assertEquals("M15.4,3 V8.6 H21", attr(memo[1], "pathData"))
        assertTrue("Missing r=2.2 memo dot", attr(memo[2], "pathData").contains("A2.2,2.2"))
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
