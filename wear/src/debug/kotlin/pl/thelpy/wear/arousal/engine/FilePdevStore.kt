@file:Suppress("TooManyFunctions") // One file store: meta, medians and rows, each read, written and cleared.

package pl.thelpy.wear.arousal.engine

import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile

/*
 * Arousal field test (debug builds only): the person baseline's store on disk, so a restart carries on with the same
 * anchor, rows and medians. The meta file is text; the medians and the rows are big-endian binary, as DataOutputStream
 * writes them. Meta and medians are replaced through a `.tmp` file and a rename.
 */

/**
 * [PdevStore] in [dir]: `pdev-meta.txt` (format, columns, anchor), `pdev-medians.bin` (slot and medians) and
 * `pdev-values.bin` (append-only rows). Meta with other columns (another model) starts empty. A torn trailing row
 * (a crash mid-append) is ignored on read and cut off before the next append.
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
    private val state: State

    init {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create ${dir.name}")
        state = load()
    }

    /** What the files hold, read once and kept; [rows] are the whole records of pdev-values.bin. */
    private class State(
        var anchorMs: Long?,
        var medians: CachedMedians?,
        val rows: MutableList<PdevRow>,
    )

    override fun anchorMs(): Long? = state.anchorMs

    override fun setAnchorMs(anchorMs: Long) {
        state.anchorMs = anchorMs
        writeMeta()
    }

    override fun append(row: PdevRow) {
        require(row.values.size == columns.size) { "expected ${columns.size} values, got ${row.values.size}" }
        cutTornTail()
        DataOutputStream(BufferedOutputStream(FileOutputStream(valuesFile, true))).use { out ->
            out.writeLong(row.tMs)
            row.values.forEach { out.writeDouble(it) }
            out.flush()
        }
        state.rows.add(row)
    }

    override fun readAll(): List<PdevRow> = state.rows.toList()

    override fun cachedMedians(): CachedMedians? = state.medians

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
        state.medians = medians
    }

    override fun clear() {
        clearFiles()
        state.anchorMs = null
        state.medians = null
        state.rows.clear()
    }

    private fun load(): State {
        val meta = if (metaFile.isFile) metaFile.readLines() else emptyList()
        val columnsOnFile = meta.filter { it.startsWith(COLUMN_PREFIX) }.map { it.removePrefix(COLUMN_PREFIX) }
        if (meta.firstOrNull() != FORMAT_LINE || columnsOnFile != columns) {
            clearFiles()
            return State(null, null, mutableListOf())
        }
        val anchor = meta.firstOrNull { it.startsWith(ANCHOR_PREFIX) }?.removePrefix(ANCHOR_PREFIX)?.toLongOrNull()
        return State(anchor, readMedians(), readRows())
    }

    private fun readMedians(): CachedMedians? {
        if (!mediansFile.isFile || mediansFile.length() != recordBytes.toLong()) return null
        val input = DataInputStream(ByteArrayInputStream(mediansFile.readBytes()))
        val slot = input.readLong()
        return CachedMedians(slot, DoubleArray(columns.size) { input.readDouble() })
    }

    private fun readRows(): MutableList<PdevRow> {
        if (!valuesFile.isFile) return mutableListOf()
        val bytes = valuesFile.readBytes()
        val input = DataInputStream(ByteArrayInputStream(bytes))
        return MutableList(bytes.size / recordBytes) { readRow(input) }
    }

    private fun readRow(input: DataInputStream): PdevRow {
        val tMs = input.readLong()
        return PdevRow(tMs, DoubleArray(columns.size) { input.readDouble() })
    }

    /** Cuts a torn record off the end of pdev-values.bin, so the next append starts on a record boundary. */
    private fun cutTornTail() {
        val whole = state.rows.size.toLong() * recordBytes
        if (valuesFile.length() != whole) {
            RandomAccessFile(valuesFile, "rw").use { it.setLength(whole) }
        }
    }

    private fun writeMeta() {
        val text =
            buildString {
                appendLine(FORMAT_LINE)
                state.anchorMs?.let { appendLine("$ANCHOR_PREFIX$it") }
                columns.forEach { appendLine("$COLUMN_PREFIX$it") }
            }
        replaceFile(metaFile, text.toByteArray(Charsets.UTF_8))
    }

    /** Writes [bytes] to a `.tmp` file and renames it over [target]; a failed rename is an error, never a skip. */
    private fun replaceFile(
        target: File,
        bytes: ByteArray,
    ) {
        val temp = File(dir, target.name + TMP_SUFFIX)
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IOException("cannot replace ${target.name}")
        }
    }

    private fun clearFiles() {
        listOf(metaFile, mediansFile, valuesFile).forEach { file ->
            file.delete()
            File(file.path + TMP_SUFFIX).delete()
        }
    }

    private companion object {
        const val META_NAME = "pdev-meta.txt"
        const val MEDIANS_NAME = "pdev-medians.bin"
        const val VALUES_NAME = "pdev-values.bin"
        const val TMP_SUFFIX = ".tmp"
        const val FORMAT_LINE = "format=1"
        const val ANCHOR_PREFIX = "anchor="
        const val COLUMN_PREFIX = "column="
    }
}
