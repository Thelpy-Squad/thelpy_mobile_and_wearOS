package pl.thelpy.core.data

import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.network.generated.model.MomentStatsRequest
import java.io.DataInputStream
import java.io.File
import java.lang.reflect.Method
import java.util.zip.ZipFile
import kotlin.coroutines.Continuation

/**
 * CLAUDE.md "Private data never leaves the phone" / SPEC §7.1 (T-072): every HTTP call the core modules can make, with
 * every field it can send, is listed here. A new endpoint, a new request field, a query parameter or a header added
 * to a Retrofit interface fails this test until the list (and the contract review, B-001) is updated on purpose.
 *
 * The scan covers every class under `pl.thelpy` on this test's classpath: `:core:data` and everything it depends on
 * (`:core:network` with the generated API, database, datastore, sensors, sensing, notifications, model, common).
 * Features cannot reach the network at all (`checkModuleBoundaries`).
 */
class OutboundDataAllowlistTest {
    /** `METHOD path` → what the call carries (`path:`, `body:` with `[]` for list elements). */
    private val allowed: Map<String, Set<String>> =
        mapOf(
            "POST patient/link" to setOf("body:code"),
            "POST patient/token/refresh" to setOf("body:refreshToken"),
            "GET patient/config" to emptySet(),
            "GET patient/config/notes" to emptySet(),
            "GET patient/config/emotions" to emptySet(),
            "GET patient/sessions/upcoming" to setOf("query:limit"),
            "GET helplines" to emptySet(),
            "GET patient/tasks" to emptySet(),
            // Live change notifications (SSE, D-099): the request carries nothing, events carry no patient content.
            "GET patient/events" to emptySet(),
            // Completion of a homework task; the optional note goes to the therapist (D-038, SPEC §7.1).
            "POST patient/tasks/{taskId}/completions" to
                setOf(
                    "path:taskId",
                    "body:id",
                    "body:taskId",
                    "body:patientId",
                    "body:completionDate",
                    "body:completedAt",
                    "body:note",
                ),
            // Moment counters only: date × part of day × source × count (consent "Liczniki momentów").
            "PUT patient/moment-stats/{weekStart}" to
                setOf(
                    "path:weekStart",
                    "body:buckets[].date",
                    "body:buckets[].partOfDay",
                    "body:buckets[].source",
                    "body:buckets[].count",
                ),
            // Delete-all (P31).
            "DELETE patient" to emptySet(),
        )

    private val httpMethods =
        mapOf(
            "retrofit2.http.GET" to "GET",
            "retrofit2.http.POST" to "POST",
            "retrofit2.http.PUT" to "PUT",
            "retrofit2.http.DELETE" to "DELETE",
            "retrofit2.http.PATCH" to "PATCH",
            "retrofit2.http.HEAD" to "HEAD",
            "retrofit2.http.OPTIONS" to "OPTIONS",
            "retrofit2.http.HTTP" to "HTTP",
        )

    /** Byte-code references that send data without Retrofit; allowed only inside `:core:network`. */
    private val rawHttpTypes =
        listOf(
            "okhttp3/Request\$Builder",
            "okhttp3/OkHttpClient",
            "okhttp3/WebSocket",
            "java/net/URL",
            "java/net/HttpURLConnection",
            "java/net/Socket",
            "javax/net/ssl/HttpsURLConnection",
        )

    @Test
    fun everyHttpCallAndEveryFieldItSendsIsAllowlisted() {
        val calls = retrofitMethods().associate { it.call() to it.payload() }

        assertTrue("the scan must see the generated API", calls.size >= allowed.size)
        assertEquals(allowed.keys.sorted(), calls.keys.sorted())
        allowed.forEach { (call, fields) -> assertEquals(call, fields.sorted(), calls.getValue(call).sorted()) }
    }

    @Test
    fun onlyCoreNetworkTalksHttpDirectly() {
        val offending =
            ourClasses()
                .filterNot { (name, _) -> name.startsWith("pl/thelpy/core/network/") }
                .flatMap { (name, bytes) -> rawHttpReferences(bytes).map { "$name -> $it" } }
        assertEquals(emptyList<String>(), offending)
    }

    @Test
    fun theScanDetectsPrivateFieldsAndRawHttp() {
        // Guard against checks that can never fail: nested body fields, a query parameter, a header and a raw HTTP
        // reference are all seen.
        val method = Probe::class.java.declaredMethods.single { it.name == "upload" }
        assertEquals("POST patient/ratings", method.call())
        assertEquals(
            setOf(
                "body:buckets[].date",
                "body:buckets[].partOfDay",
                "body:buckets[].source",
                "body:buckets[].count",
                "query:token",
                "header:X-Mood",
            ),
            method.payload(),
        )
        assertEquals(listOf("java/net/URL"), rawHttpReferences(classBytes(RawProbe::class.java)))
    }

    private fun Method.call(): String {
        val annotation = annotations.first { it.annotationClass.qualifiedName in httpMethods }
        val name = httpMethods.getValue(checkNotNull(annotation.annotationClass.qualifiedName))
        val path =
            annotation.annotationClass.java
                .getMethod("value")
                .invoke(annotation) as String
        return "$name $path"
    }

    private fun Method.payload(): Set<String> =
        parameterAnnotations
            .zip(genericParameterTypes.toList())
            .filterNot { (_, type) -> type.typeName.startsWith(Continuation::class.java.name) }
            .flatMap { (annotations, type) ->
                annotations.flatMap { annotation ->
                    val kind = annotation.annotationClass.simpleName.orEmpty()
                    when (kind) {
                        "Body" -> {
                            fieldsOf(serializer(type).descriptor).map { "body:$it" }
                        }

                        else -> {
                            val value =
                                runCatching {
                                    annotation.annotationClass.java
                                        .getMethod("value")
                                        .invoke(annotation)
                                }.getOrNull()
                            listOf("${kind.lowercase()}:$value")
                        }
                    }
                }
            }.toSet()

    /** Leaf field paths of a serializable type (contextual, enum and primitive fields are leaves). */
    private fun fieldsOf(
        descriptor: SerialDescriptor,
        prefix: String = "",
    ): List<String> =
        when (descriptor.kind) {
            StructureKind.CLASS, StructureKind.OBJECT -> {
                (0 until descriptor.elementsCount).flatMap { index ->
                    val name = prefix + descriptor.getElementName(index)
                    val element = descriptor.getElementDescriptor(index)
                    when (element.kind) {
                        StructureKind.CLASS -> fieldsOf(element, "$name.")
                        StructureKind.LIST -> listElement(element.getElementDescriptor(0), "$name[]")
                        else -> listOf(name)
                    }
                }
            }

            StructureKind.LIST -> {
                listElement(descriptor.getElementDescriptor(0), "$prefix[]")
            }

            else -> {
                listOf(prefix)
            }
        }

    private fun listElement(
        element: SerialDescriptor,
        name: String,
    ): List<String> = if (element.kind == StructureKind.CLASS) fieldsOf(element, "$name.") else listOf(name)

    private fun retrofitMethods(): List<Method> {
        val loader = javaClass.classLoader
        return ourClasses()
            .map { (name, _) -> name.removeSuffix(".class").replace('/', '.') }
            .mapNotNull { runCatching { Class.forName(it, false, loader) }.getOrNull() }
            .filter { it.isInterface }
            .flatMap { type -> type.declaredMethods.toList() }
            .filter { method -> method.annotations.any { it.annotationClass.qualifiedName in httpMethods } }
    }

    /** `(path inside the classpath root, bytes)` of every class under `pl/thelpy/`. */
    private fun ourClasses(): List<Pair<String, ByteArray>> =
        System
            .getProperty("java.class.path")
            .split(File.pathSeparator)
            .map(::File)
            .filter { it.exists() }
            .flatMap { root ->
                if (root.isDirectory) {
                    root
                        .walkTopDown()
                        .filter { it.isFile && it.extension == "class" }
                        .map { it.relativeTo(root).invariantSeparatorsPath to it.readBytes() }
                        .filter { (name, _) -> name.startsWith(OUR_PACKAGE) }
                        .toList()
                } else if (root.extension == "jar") {
                    ZipFile(root).use { zip ->
                        zip
                            .entries()
                            .asSequence()
                            .filter { it.name.startsWith(OUR_PACKAGE) && it.name.endsWith(".class") }
                            .map { it.name to zip.getInputStream(it).use { input -> input.readBytes() } }
                            .toList()
                    }
                } else {
                    emptyList()
                }
            }.filterNot { (name, _) -> name.contains("OutboundDataAllowlistTest") }
            .distinctBy { (name, _) -> name }

    private fun classBytes(type: Class<*>): ByteArray =
        checkNotNull(
            type.classLoader.getResourceAsStream(type.name.replace('.', '/') + ".class"),
        ).use { it.readBytes() }

    /** [rawHttpTypes] named in the class file's constant pool (as a class or inside a descriptor). */
    private fun rawHttpReferences(classFile: ByteArray): List<String> {
        val strings = constantPoolStrings(classFile)
        return rawHttpTypes.filter { type -> strings.any { it == type || it.contains("L$type;") } }
    }

    /** UTF-8 entries of a class file's constant pool (JVMS §4.4). */
    private fun constantPoolStrings(classFile: ByteArray): List<String> {
        val input = DataInputStream(classFile.inputStream())
        input.skipBytes(CLASS_HEADER_BYTES)
        val count = input.readUnsignedShort()
        val strings = mutableListOf<String>()
        var index = 1
        while (index < count) {
            when (val tag = input.readUnsignedByte()) {
                TAG_UTF8 -> strings += input.readUTF()
                TAG_LONG, TAG_DOUBLE -> input.skipBytes(Long.SIZE_BYTES).also { index++ }
                TAG_METHOD_HANDLE -> input.skipBytes(METHOD_HANDLE_BYTES)
                in TWO_BYTE_TAGS -> input.skipBytes(Short.SIZE_BYTES)
                in FOUR_BYTE_TAGS -> input.skipBytes(Int.SIZE_BYTES)
                else -> error("unknown constant pool tag $tag")
            }
            index++
        }
        return strings
    }

    private interface Probe {
        @retrofit2.http.POST("patient/ratings")
        suspend fun upload(
            @retrofit2.http.Body body: MomentStatsRequest,
            @retrofit2.http.Query("token") token: String,
            @retrofit2.http.Header("X-Mood") mood: String,
        )
    }

    private object RawProbe {
        @Suppress("unused")
        fun open(): java.net.URL = java.net.URL("https://example.invalid/")
    }

    private companion object {
        const val OUR_PACKAGE = "pl/thelpy/"

        /** magic, minor and major version. */
        const val CLASS_HEADER_BYTES = 8
        const val TAG_UTF8 = 1
        const val TAG_LONG = 5
        const val TAG_DOUBLE = 6
        const val TAG_METHOD_HANDLE = 15
        const val METHOD_HANDLE_BYTES = 3

        /** Class, String, MethodType, Module, Package. */
        val TWO_BYTE_TAGS = setOf(7, 8, 16, 19, 20)

        /** Integer, Float, Fieldref, Methodref, InterfaceMethodref, NameAndType, Dynamic, InvokeDynamic. */
        val FOUR_BYTE_TAGS = setOf(3, 4, 9, 10, 11, 12, 17, 18)
    }
}
