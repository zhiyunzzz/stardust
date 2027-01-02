package com.stardust.app.ui.settings

import com.stardust.app.R
import com.stardust.app.core.settings.EmptyReticleStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Guards the optional empty-map reticle mapping, geometry header and mono colors. */
class EmptyReticleWiringTest {
    private val resDir: File by lazy {
        listOf(File("src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: error("Cannot locate app/src/main/res from ${File(".").absolutePath}")
    }

    private val files = mapOf(
        EmptyReticleStyle.SURVEY_RING to "ic_empty_reticle",
        EmptyReticleStyle.HEXAGRAM to "ic_empty_reticle_hexagram",
    )

    private fun parse(fileName: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(File(resDir, "drawable/$fileName.xml"))
    }

    private fun attr(element: Element, localName: String): String =
        element.getAttributeNS(ANDROID_NS, localName)

    @Test
    fun styles_mapToDistinctMonoVectorsThatExist() {
        assertEquals(2, EmptyReticleStyle.entries.size)
        assertEquals(
            listOf(R.drawable.ic_empty_reticle, R.drawable.ic_empty_reticle_hexagram),
            EmptyReticleStyle.entries.map(EmptyReticleResources::drawableRes),
        )
        assertEquals(2, EmptyReticleStyle.entries.map(EmptyReticleResources::drawableRes).toSet().size)
        for ((style, fileName) in files) {
            assertTrue("Missing drawable for $style", File(resDir, "drawable/$fileName.xml").isFile)
        }
    }

    @Test
    fun bothReticles_are56dpOn56Viewport_withMonoInkNoGroupsGradientsOrAlpha() {
        val allowedColors = setOf("#FFFFFFFF", "#00000000", "")
        for ((style, fileName) in files) {
            val document = parse(fileName)
            val root = document.documentElement
            assertEquals("$style root", "vector", root.tagName)
            assertEquals("$style width", "56dp", attr(root, "width"))
            assertEquals("$style height", "56dp", attr(root, "height"))
            assertEquals("$style viewportWidth", "56", attr(root, "viewportWidth"))
            assertEquals("$style viewportHeight", "56", attr(root, "viewportHeight"))
            assertEquals(0, document.getElementsByTagName("group").length)
            assertEquals(0, document.getElementsByTagName("gradient").length)

            val pathNodes = document.getElementsByTagName("path")
            val paths = (0 until pathNodes.length).map { pathNodes.item(it) as Element }
            assertTrue("$style needs paths", paths.isNotEmpty())
            for (path in paths) {
                assertTrue(attr(path, "pathData").isNotBlank())
                val fill = attr(path, "fillColor")
                val stroke = attr(path, "strokeColor")
                assertTrue("Unexpected $style fillColor=$fill", fill in allowedColors)
                assertTrue("Unexpected $style strokeColor=$stroke", stroke in allowedColors)
            }
            for (tag in listOf("vector", "path", "group")) {
                val nodes = document.getElementsByTagName(tag)
                for (index in 0 until nodes.length) {
                    val attrs = nodes.item(index).attributes
                    for (i in 0 until attrs.length) {
                        val item = attrs.item(i)
                        assertFalse(
                            "Unexpected alpha attr ${item.nodeName} on $style $tag",
                            item.localName.orEmpty().contains("Alpha", ignoreCase = true),
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
