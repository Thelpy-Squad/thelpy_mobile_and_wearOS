package pl.thelpy.app.debug.export

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Debug builds only (T-065): read-only access to the CSV files in `cache/debug-export/` for the share-sheet target,
 * via `content://<applicationId>.debugexport/<file name>` and a temporary read grant (not exported).
 *
 * Own provider instead of `androidx.core.content.FileProvider`: it serves exactly one flat directory, rejects any
 * other path, and behaves the same on every JVM (FileProvider's root matching assumes `/` separators, which breaks the
 * Robolectric tests on Windows).
 */
internal class DebugExportFileProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? = resolve(uri)?.let { mimeTypeOf(it.name) }

    private fun mimeTypeOf(name: String): String =
        if (name.endsWith(ZIP_SUFFIX)) SensorCsvExportActivity.ZIP_MIME_TYPE else SensorCsvExportActivity.CSV_MIME_TYPE

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val file = resolve(uri) ?: return null
        val columns = projection?.filter { it in OPENABLE_COLUMNS }?.toTypedArray() ?: OPENABLE_COLUMNS
        val values: List<Any> =
            columns.map { column -> if (column == OpenableColumns.DISPLAY_NAME) file.name else file.length() }
        return MatrixCursor(columns, 1).apply { addRow(values) }
    }

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor {
        if (mode != READ_MODE) throw SecurityException("Debug export files are read-only")
        val file = resolve(uri) ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = throw UnsupportedOperationException("read-only")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException("read-only")

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException("read-only")

    /** Only `<authority>/<name>.csv` of an existing export; no sub-paths, so `..` cannot escape the directory. */
    private fun resolve(uri: Uri): File? {
        val appContext = context
        val name = uri.pathSegments.singleOrNull()?.takeIf(FILE_NAME::matches)
        val ours = appContext != null && name != null && uri.authority == authority(appContext)
        val file = if (ours) File(exportDirectory(requireNotNull(appContext)), requireNotNull(name)) else null
        return file?.takeIf(File::isFile)
    }

    companion object {
        /** Matches the `<provider>` in `src/debug/AndroidManifest.xml`. */
        fun authority(context: Context): String = "${context.packageName}.debugexport"

        fun exportDirectory(context: Context): File = File(context.cacheDir, SensorCsvExporter.EXPORT_DIRECTORY)

        fun uriFor(
            context: Context,
            file: File,
        ): Uri =
            Uri
                .Builder()
                .scheme("content")
                .authority(authority(context))
                .appendPath(file.name)
                .build()

        private const val READ_MODE = "r"
        private const val ZIP_SUFFIX = ".zip"
        private val FILE_NAME = Regex("[A-Za-z0-9_-]+\\.(csv|zip)")
        private val OPENABLE_COLUMNS = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    }
}
