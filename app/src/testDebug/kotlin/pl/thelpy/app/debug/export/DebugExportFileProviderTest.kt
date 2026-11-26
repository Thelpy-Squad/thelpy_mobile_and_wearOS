package pl.thelpy.app.debug.export

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException

/** T-065: the debug provider serves only existing CSV files of the export directory, read-only. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
internal class DebugExportFileProviderTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private lateinit var provider: DebugExportFileProvider
    private lateinit var file: File

    @Before
    fun setUp() {
        provider = Robolectric.setupContentProvider(DebugExportFileProvider::class.java)
        file = File(DebugExportFileProvider.exportDirectory(context).apply { mkdirs() }, "export-1.csv")
        file.writeText(CONTENT)
        // A private file next to the cache that must never be reachable.
        File(context.cacheDir, "secret.csv").writeText("secret")
    }

    @Test
    fun servesTheExportReadOnly() {
        val uri = DebugExportFileProvider.uriFor(context, file)

        val text =
            context.contentResolver
                .openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() }

        assertEquals(CONTENT, text)
        assertEquals(SensorCsvExportActivity.CSV_MIME_TYPE, provider.getType(uri))
        assertThrows(SecurityException::class.java) { provider.openFile(uri, "w") }
    }

    @Test
    fun servesTheArousalZipWithItsMimeType() {
        val zip = File(DebugExportFileProvider.exportDirectory(context), "thelpy-arousal-20260302T090000Z.zip")
        zip.writeBytes(ZIP_HEADER)
        val uri = DebugExportFileProvider.uriFor(context, zip)

        assertEquals(SensorCsvExportActivity.ZIP_MIME_TYPE, provider.getType(uri))
        val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
        assertArrayEquals(ZIP_HEADER, bytes)
    }

    @Test
    fun queryReturnsNameAndSize() {
        val cursor =
            requireNotNull(provider.query(DebugExportFileProvider.uriFor(context, file), null, null, null, null))

        cursor.use {
            it.moveToFirst()
            assertEquals(file.name, it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)))
            assertEquals(CONTENT.length.toLong(), it.getLong(it.getColumnIndexOrThrow(OpenableColumns.SIZE)))
        }
    }

    @Test
    fun rejectsEverythingOutsideTheExportDirectory() {
        val authority = DebugExportFileProvider.authority(context)
        val outside =
            listOf(
                Uri.parse("content://$authority/..%2Fsecret.csv"),
                Uri.parse("content://$authority/../secret.csv"),
                Uri.parse("content://$authority/sub/export-1.csv"),
                Uri.parse("content://$authority/missing.csv"),
                Uri.parse("content://$authority/export-1.txt"),
                Uri.parse("content://other.authority/export-1.csv"),
            )

        outside.forEach { uri ->
            assertNull(uri.toString(), provider.getType(uri))
            assertThrows(uri.toString(), FileNotFoundException::class.java) { provider.openFile(uri, "r") }
        }
    }

    private companion object {
        const val CONTENT = "window_start,rmssd,mean_hr,eda_level,motion,valid\n"
        val ZIP_HEADER = byteArrayOf(0x50, 0x4b, 0x03, 0x04)
    }
}
