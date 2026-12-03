@file:Suppress("TooManyFunctions") // One file store: meta, medians and rows, each read, written, synced and cut.

package pl.thelpy.wear.arousal.engine

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

/*
 * Arousal field test (debug builds only): the person baseline's store on disk, so a restart carries on with the same
 * anchor, rows and medians. The meta file is text; the medians and the rows are big-endian binary, as DataOutputStream
 * writes them. Every write is synced to disk before it is reported done; meta and medians are replaced through a
 * `.tmp` file and a rename.
 */

/**
 * [PdevStore] in [dir]: `pdev-meta.txt` (format, columns, anchor), `pdev-medians.bin` (slot and medians) and
 * `pdev-values.bin` (append-only rows), format 2. A format-1 store is discarded once on open: its medians were recorded
 * off the wrist (every step went in), so its files are deleted and the store starts empty. A meta that is missing its
 * format line, unreadable, or for other columns (another model) is never deleted: the store's files are moved aside as
 * `*.corrupt-<n>` and the store starts empty.
 *
 * On open, rows are read in order while they are valid: times strictly increasing, whole 30 s steps, and from the
 * anchor for less than [MAX_SPAN_MS]. The first invalid row and everything after it, and a torn trailing record, are
 * cut off the file.
 */
internal class FilePdevStore(
    private val dir: File,
    private val columns: List<String>,
) : PdevStore {
    private val metaFile = File(dir, META_NAME)
    private val mediansFile = File(dir, MEDIANS_NAME)
    private val valuesFile = File(dir, VALUES_NAME)

    /** Bytes of one row (a Long, then a Double per column); a medians record has the same shape: slot, then medians. */
    private val recordBytes: Int = Long.SIZE_BYTES + Double.SIZE_BYTES * columns.size

    private var anchor: Long? = null
    private var medians: CachedMedians? = null
    private val rows = PdevRows()

    init {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create ${dir.name}")
        load()
    }

    /** The meta of a store whose files may be used: its anchor, if it has one. */
    private class Meta(
        val anchorMs: Long?,
    )

    override fun anchorMs(): Long? = anchor

    override fun setAnchorMs(anchorMs: Long) {
        anchor = anchorMs
        writeMeta()
    }

    override val rowCount: Int get() = rows.size

    override fun timeAt(index: Int): Long = rows.timeAt(index)

    override fun valueAt(
        column: Int,
        index: Int,
    ): Double = rows.valueAt(column, index)

    override fun append(row: PdevRow) {
        require(row.values.size == columns.size) { "expected ${columns.size} values, got ${row.values.size}" }
        require(rows.accepts(row.tMs)) { "row at ${row.tMs} does not come after the last row" }
        appendRecord(row)
        rows.add(row.tMs, row.values)
    }

    override fun finiteValuesBefore(
        column: Int,
        untilMs: Long,
    ): DoubleArray = rows.finiteValuesBefore(column, untilMs)

    override fun truncateFrom(tMs: Long) {
        val kept = rows.truncateFrom(tMs)
        if (valuesFile.isFile) cutValuesAt(kept.toLong() * recordBytes)
        medians = null
        if (mediansFile.exists() && !mediansFile.delete()) throw IOException("cannot delete ${mediansFile.name}")
    }

    override fun cachedMedians(): CachedMedians? = medians

    override fun saveMedians(medians: CachedMedians) {
        require(medians.medians.size == columns.size) {
            "expected ${columns.size} medians, got ${medians.medians.size}"
        }
        val bytes = ByteArrayOutputStream(recordBytes)
        DataOutputStream(bytes).use { out ->
            out.writeLong(medians.slot)
            medians.medians.forEach { out.writeDouble(it) }
        }
        replaceFile(mediansFile, bytes.toByteArray())
        this.medians = medians
    }

    override fun clear() {
        clearFiles()
        anchor = null
        medians = null
        rows.clear()
    }

    /** A usable store: its files are read. Otherwise (no meta, or one that does not fit) the files are set aside. */
    private fun load() {
        if (isOutdatedFormat()) {
            deleteOutdatedFiles()
            writeMeta()
            return
        }
        val meta = if (metaFile.isFile) parseMeta() else null
        if (meta == null) {
            if (storeFiles().any { it.exists() }) moveAside()
            writeMeta()
            return
        }
        anchor = meta.anchorMs
        medians = readMedians()
        readRows()
    }

    /** Whether the meta is the format-1 meta of a store recorded under the old every-step rule. */
    private fun isOutdatedFormat(): Boolean =
        metaFile.isFile &&
            metaFile.canRead() &&
            metaFile.readLines(Charsets.UTF_8).firstOrNull() == OUTDATED_FORMAT_LINE

    /** The meta for these columns; null when it is unreadable, empty, of another format, or for other columns. */
    private fun parseMeta(): Meta? {
        if (!metaFile.canRead()) return null
        val lines = metaFile.readLines(Charsets.UTF_8)
        val anchorLines = lines.filter { it.startsWith(ANCHOR_PREFIX) }
        val anchorValue = anchorLines.singleOrNull()?.removePrefix(ANCHOR_PREFIX)?.toLongOrNull()
        val columnsOnFile = lines.filter { it.startsWith(COLUMN_PREFIX) }.map { it.removePrefix(COLUMN_PREFIX) }
        val usable =
            lines.firstOrNull() == FORMAT_LINE &&
                columnsOnFile == columns &&
                (anchorLines.isEmpty() || anchorValue != null)
        return if (usable) Meta(anchorValue) else null
    }

    private fun readMedians(): CachedMedians? {
        if (!mediansFile.isFile || mediansFile.length() != recordBytes.toLong()) return null
        val input = DataInputStream(ByteArrayInputStream(mediansFile.readBytes()))
        val slot = input.readLong()
        return CachedMedians(slot, DoubleArray(columns.size) { input.readDouble() })
    }

    /** Reads the rows in order, streaming, keeping the valid prefix; the file is cut to that prefix. */
    private fun readRows() {
        if (!valuesFile.isFile) return
        val records = valuesFile.length() / recordBytes
        val values = DoubleArray(columns.size)
        var kept = 0L
        DataInputStream(BufferedInputStream(FileInputStream(valuesFile))).use { input ->
            while (kept < records) {
                val tMs = input.readLong()
                for (c in values.indices) values[c] = input.readDouble()
                if (!isValidRow(tMs)) break
                rows.add(tMs, values)
                kept++
            }
        }
        val wholeBytes = kept * recordBytes
        if (valuesFile.length() != wholeBytes) cutValuesAt(wholeBytes)
    }

    private fun isValidRow(tMs: Long): Boolean {
        val start = anchor
        val nearAnchor = start == null || (tMs >= start && tMs - start < MAX_SPAN_MS)
        return rows.accepts(tMs) && tMs % STEP_INTERVAL_MS == 0L && nearAnchor
    }

    private fun cutValuesAt(bytes: Long) {
        RandomAccessFile(valuesFile, "rw").use { file ->
            file.setLength(bytes)
            file.fd.sync()
        }
    }

    /** Moves every store file aside as `<name>.corrupt-<n>`, n the lowest number none of the names already uses. */
    private fun moveAside() {
        val files = storeFiles()
        val number =
            generateSequence(1) { it + 1 }.first { n ->
                files.none { File(it.path + CORRUPT_INFIX + n).exists() }
            }
        files.filter { it.exists() }.forEach { file ->
            if (!file.renameTo(File(file.path + CORRUPT_INFIX + number))) {
                throw IOException("cannot move ${file.name} aside")
            }
        }
    }

    private fun writeMeta() {
        val text =
            buildString {
                appendLine(FORMAT_LINE)
                anchor?.let { appendLine("$ANCHOR_PREFIX$it") }
                columns.forEach { appendLine("$COLUMN_PREFIX$it") }
            }
        replaceFile(metaFile, text.toByteArray(Charsets.UTF_8))
    }

    /** Appends one record to pdev-values.bin and syncs it: a row the caller was told about is on disk. */
    private fun appendRecord(row: PdevRow) {
        val bytes = ByteArrayOutputStream(recordBytes)
        DataOutputStream(bytes).use { out ->
            out.writeLong(row.tMs)
            row.values.forEach { out.writeDouble(it) }
        }
        writeSynced(valuesFile, bytes.toByteArray(), append = true)
    }

    /** Writes [target] through a `.tmp` file, synced, then renames it over [target]; a failed rename is an error. */
    private fun replaceFile(
        target: File,
        bytes: ByteArray,
    ) {
        val temp = File(dir, target.name + TMP_SUFFIX)
        writeSynced(temp, bytes, append = false)
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IOException("cannot replace ${target.name}")
        }
    }

    /** Writes [bytes] (appended, or replacing the file) and forces them to the disk before returning. */
    private fun writeSynced(
        file: File,
        bytes: ByteArray,
        append: Boolean,
    ) {
        FileOutputStream(file, append).use { stream ->
            stream.write(bytes)
            stream.flush()
            stream.fd.sync()
        }
    }

    private fun storeFiles(): List<File> = listOf(metaFile, mediansFile, valuesFile)

    private fun clearFiles() {
        storeFiles().forEach { file ->
            file.delete()
            File(file.path + TMP_SUFFIX).delete()
        }
    }

    /**
     * The format-1 reset: the values, the medians and every `.tmp` go first, the meta last. A crash before the meta is
     * deleted leaves a format-1 meta, so the reset runs again on the next open instead of the files being set aside.
     */
    private fun deleteOutdatedFiles() {
        val dataFiles = listOf(valuesFile, mediansFile)
        (dataFiles + dataFiles.map { File(it.path + TMP_SUFFIX) } + File(metaFile.path + TMP_SUFFIX))
            .forEach { deleteFile(it) }
        deleteFile(metaFile)
    }

    private fun deleteFile(file: File) {
        if (file.exists() && !file.delete()) throw IOException("cannot delete ${file.name}")
    }

    private companion object {
        const val META_NAME = "pdev-meta.txt"
        const val MEDIANS_NAME = "pdev-medians.bin"
        const val VALUES_NAME = "pdev-values.bin"
        const val TMP_SUFFIX = ".tmp"
        const val CORRUPT_INFIX = ".corrupt-"
        const val FORMAT_LINE = "format=2"
        const val OUTDATED_FORMAT_LINE = "format=1"
        const val ANCHOR_PREFIX = "anchor="
        const val COLUMN_PREFIX = "column="

        /** A row must lie less than this far after the anchor: 400 days. */
        const val MAX_SPAN_MS = 400L * 86_400_000L
    }
}
