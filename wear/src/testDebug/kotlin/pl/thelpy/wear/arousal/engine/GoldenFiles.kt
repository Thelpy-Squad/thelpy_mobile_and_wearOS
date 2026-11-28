package pl.thelpy.wear.arousal.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.util.zip.GZIPInputStream

/*
 * Test helper: the golden vectors of the arousal engine, read from the test classpath under
 * wear/src/testDebug/resources/arousal/golden/. JSON null is NaN (the generator writes NaN that way).
 */
internal object GoldenFiles {
    private const val ROOT = "/arousal/golden/"

    /** The text of golden/[name]; a name ending in .gz is gunzipped. Fails with the path if the resource is absent. */
    fun text(name: String): String {
        val path = ROOT + name
        val stream = GoldenFiles::class.java.getResourceAsStream(path) ?: error("golden resource missing: $path")
        val bytes =
            stream.use { raw ->
                val input = if (name.endsWith(".gz")) GZIPInputStream(raw) else raw
                input.readBytes()
            }
        return bytes.decodeToString()
    }

    /** The golden file [name] parsed as JSON. */
    fun json(name: String): JsonElement = Json.parseToJsonElement(text(name))

    /** A JSON array of numbers as doubles; null is NaN. */
    fun JsonElement.doubles(): DoubleArray = jsonArray.map { it.number() }.toDoubleArray()

    /** A JSON array of integers as longs. */
    fun JsonElement.longs(): LongArray = jsonArray.map { it.jsonPrimitive.long }.toLongArray()

    /** A JSON array of integers as ints. */
    fun JsonElement.ints(): IntArray = jsonArray.map { it.jsonPrimitive.int }.toIntArray()

    /** A JSON array of arrays of numbers, one DoubleArray per inner array; null is NaN. */
    fun JsonElement.doubleRows(): Array<DoubleArray> = jsonArray.map { it.doubles() }.toTypedArray()

    private fun JsonElement.number(): Double = if (this is JsonNull) Double.NaN else jsonPrimitive.double
}
