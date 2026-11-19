package com.dansplugins.factionsystem.lang

import com.dansplugins.factionsystem.MedievalFactions
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File
import java.nio.file.Path
import java.util.Properties

/**
 * The on-disk language files are copied out of the jar on first run and never updated, so keys added
 * in later releases must fall back to the translations bundled in the jar.
 */
class LanguageTest {

    @TempDir
    lateinit var tempDir: Path

    private lateinit var plugin: MedievalFactions

    @BeforeEach
    fun setup() {
        plugin = mock(MedievalFactions::class.java)
        `when`(plugin.dataFolder).thenReturn(tempDir.toFile())
    }

    private fun writeOnDiskFile(filename: String, content: String) {
        val languageFolder = File(tempDir.toFile(), "lang")
        languageFolder.mkdirs()
        File(languageFolder, filename).writeText(content, Charsets.ISO_8859_1)
    }

    @Test
    fun `falls back to the bundled translation for a key missing from the on-disk file`() {
        writeOnDiskFile("lang_en_US.properties", "CommandFactionCreateUsage=Usage: /faction create [name]\n")

        val language = Language(plugin, "en-US")

        val bundled = Properties()
        File("src/main/resources/lang/lang.properties").inputStream().use { bundled.load(it) }
        assertEquals(bundled.getProperty("DpcLoginReminder"), language["DpcLoginReminder"])
    }

    @Test
    fun `prefers the on-disk translation over the bundled one`() {
        writeOnDiskFile("lang_en_US.properties", "CommandFactionCreateUsage=Operator-edited usage\n")

        val language = Language(plugin, "en-US")

        assertEquals("Operator-edited usage", language["CommandFactionCreateUsage"])
    }

    @Test
    fun `packaged language files are byte-identical to their sources`() {
        // processResources output is what the jar ships; a resource filter once re-encoded the ISO-8859-1 files
        val sourceDir = File("src/main/resources/lang")
        val names = sourceDir.listFiles()!!.filter { it.extension == "properties" }
        org.junit.jupiter.api.Assertions.assertTrue(names.any { it.name == "lang.properties" })
        for (file in names) {
            val packaged = javaClass.classLoader.getResourceAsStream("lang/${file.name}")!!.use { it.readBytes() }
            assertArrayEquals(file.readBytes(), packaged, "${file.name} was altered while packaging")
        }
    }

    @Test
    fun `a locale without a bundled translation uses the base language`() {
        writeOnDiskFile("lang_de_DE.properties", "CommandFactionCreateUsage=Verwendung\n")

        val language = Language(plugin, "de-DE")

        assertEquals("Next page >", language["NextPage"])
    }

    @Test
    fun `an on-disk value damaged by the old packaging bug gives way to the bundled one`() {
        val languageFolder = File(tempDir.toFile(), "lang")
        languageFolder.mkdirs()
        // What earlier builds copied to servers: UTF-8 bytes with U+FFFD where the umlaut was
        File(languageFolder, "lang_de_DE.properties").writeText("NextPage=N�chste Seite >\n", Charsets.UTF_8)

        val language = Language(plugin, "de-DE")

        assertEquals("Next page >", language["NextPage"])
    }

    @Test
    fun `an intact operator-edited on-disk value still wins`() {
        writeOnDiskFile("lang_de_DE.properties", "NextPage=Weiter ä >\n")

        val language = Language(plugin, "de-DE")

        assertEquals("Weiter ä >", language["NextPage"])
    }

    @Test
    fun `reports a key missing from both the on-disk file and the bundle`() {
        writeOnDiskFile("lang_en_US.properties", "CommandFactionCreateUsage=Usage: /faction create [name]\n")

        val language = Language(plugin, "en-US")

        assertEquals("Missing translation for en-US: NoSuchKey", language["NoSuchKey"])
    }
}
