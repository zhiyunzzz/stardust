package com.stardust.app.entry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Guards the native launcher and system-entry resource wiring against stale drawable ids. */
class IconWiringTest {
    private val resDir: File by lazy {
        listOf(File("src/main/res"), File("app/src/main/res")).firstOrNull { it.isDirectory }
            ?: error("Cannot locate app/src/main/res from ${File(".").absolutePath}")
    }

    private fun parse(relativePath: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(File(resDir, relativePath))
    }

    private fun attr(element: Element, localName: String): String =
        element.getAttributeNS(ANDROID_NS, localName)

    @Test
    fun adaptiveLaunchers_useApprovedVectorForegroundAndMonochromeLayer() {
        for (path in listOf("mipmap-anydpi/ic_launcher.xml", "mipmap-anydpi/ic_launcher_round.xml")) {
            val document = parse(path)
            val background = document.getElementsByTagName("background").item(0) as Element
            val foreground = document.getElementsByTagName("foreground").item(0) as Element
            val monochrome = document.getElementsByTagName("monochrome").item(0) as Element
            assertEquals("@drawable/ic_launcher_background", attr(background, "drawable"))
            assertEquals("@drawable/ic_launcher_foreground", attr(foreground, "drawable"))
            assertEquals("@drawable/ic_launcher_monochrome", attr(monochrome, "drawable"))
        }
        val foregroundVector = parse("drawable/ic_launcher_foreground.xml").documentElement
        assertEquals("108dp", attr(foregroundVector, "width"))
        assertEquals("108dp", attr(foregroundVector, "height"))
        assertEquals("108", attr(foregroundVector, "viewportWidth"))
        assertEquals("108", attr(foregroundVector, "viewportHeight"))
        assertFalse(
            "The unreferenced legacy PNG must be cleaned up",
            File(resDir, "drawable-xxxhdpi/ic_launcher_foreground_centered.png").exists(),
        )
    }

    @Test
    fun unrelatedSystemEntries_keepTheirApprovedDrawables() {
        val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File(resDir.parentFile, "AndroidManifest.xml"))
        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("@mipmap/ic_launcher", attr(application, "icon"))
        assertEquals("@mipmap/ic_launcher_round", attr(application, "roundIcon"))

        val services = manifest.getElementsByTagName("service")
        val tile = (0 until services.length)
            .map { services.item(it) as Element }
            .single { attr(it, "name") == ".entry.StardustTileService" }
        assertEquals("@drawable/ic_tile_capture", attr(tile, "icon"))

        val shortcuts = parse("xml/shortcuts.xml")
        val shortcut = shortcuts.getElementsByTagName("shortcut").item(0) as Element
        assertEquals("quick_capture", attr(shortcut, "shortcutId"))
        assertEquals("@drawable/ic_capture_entry", attr(shortcut, "icon"))
        assertTrue(File(resDir, "drawable/ic_tile_capture.xml").isFile)
        assertTrue(File(resDir, "drawable/ic_capture_entry.xml").isFile)
    }

    @Test
    fun themedMonochromeLayer_isSingleWhiteVectorWithoutGradientsOrAlpha() {
        val document = parse("drawable/ic_launcher_monochrome.xml")
        val root = document.documentElement
        assertEquals("108dp", attr(root, "width"))
        assertEquals("108dp", attr(root, "height"))
        assertEquals("108", attr(root, "viewportWidth"))
        assertEquals("108", attr(root, "viewportHeight"))
        assertEquals(0, document.getElementsByTagName("gradient").length)

        val paths = document.getElementsByTagName("path")
        assertTrue(paths.length >= 5)
        val allowedColors = setOf("#FFFFFFFF", "@android:color/transparent")
        for (index in 0 until paths.length) {
            val path = paths.item(index) as Element
            assertTrue(attr(path, "pathData").isNotBlank())
            for (name in listOf("fillColor", "strokeColor")) {
                val value = attr(path, name)
                if (value.isNotEmpty()) assertTrue("Unexpected $name=$value", value in allowedColors)
            }
            assertEquals("", attr(path, "fillAlpha"))
            assertEquals("", attr(path, "strokeAlpha"))
        }
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
