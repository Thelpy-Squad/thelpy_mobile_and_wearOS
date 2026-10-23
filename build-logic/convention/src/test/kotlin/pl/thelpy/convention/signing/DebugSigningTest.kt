package pl.thelpy.convention.signing

import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DebugSigningTest {
    @TempDir
    lateinit var tempDir: File

    private val rootDir: File get() = tempDir.resolve("repo").apply { mkdirs() }
    private val homeDir: File get() = tempDir.resolve("home").apply { mkdirs() }

    @Test
    fun `unset property keeps the default debug keystore`() {
        assertNull(resolveDebugKeystore(null, rootDir, homeDir))
    }

    @Test
    fun `blank property keeps the default debug keystore`() {
        assertNull(resolveDebugKeystore("", rootDir, homeDir))
        assertNull(resolveDebugKeystore("   ", rootDir, homeDir))
    }

    @Test
    fun `absolute path resolves to the shared keystore with fixed alias and passwords`() {
        val keystore = tempDir.createFile("shared.keystore")

        val resolved = resolveDebugKeystore(keystore.absolutePath, rootDir, homeDir)

        assertEquals(
            DebugKeystore(
                storeFile = keystore.absoluteFile,
                keyAlias = "thelpydebug",
                storePassword = "android",
                keyPassword = "android",
            ),
            resolved,
        )
    }

    @Test
    fun `relative path resolves against the root project`() {
        val keystore = rootDir.createFile("keys/debug.keystore")

        val resolved = resolveDebugKeystore("keys/debug.keystore", rootDir, homeDir)

        assertEquals(keystore.absoluteFile, resolved?.storeFile)
    }

    @Test
    fun `tilde path resolves against the home directory`() {
        val keystore = homeDir.createFile(".android/thelpy.keystore")

        val resolved = resolveDebugKeystore("~/.android/thelpy.keystore", rootDir, homeDir)

        assertEquals(keystore.absoluteFile, resolved?.storeFile)
    }

    @Test
    fun `path is trimmed`() {
        val keystore = tempDir.createFile("shared.keystore")

        val resolved = resolveDebugKeystore("  ${keystore.absolutePath}  ", rootDir, homeDir)

        assertEquals(keystore.absoluteFile, resolved?.storeFile)
    }

    @Test
    fun `missing file fails with a message naming the property`() {
        val error =
            assertThrows<GradleException> {
                resolveDebugKeystore("keys/missing.keystore", rootDir, homeDir)
            }

        assertTrue(error.message.orEmpty().contains("thelpy.debugKeystore"), error.message)
        assertTrue(error.message.orEmpty().contains("keys/missing.keystore"), error.message)
    }

    @Test
    fun `directory instead of a file fails`() {
        assertThrows<GradleException> {
            resolveDebugKeystore(rootDir.absolutePath, rootDir, homeDir)
        }
    }

    private fun File.createFile(path: String): File =
        resolve(path).apply {
            parentFile.mkdirs()
            writeText("not a real keystore")
        }
}
