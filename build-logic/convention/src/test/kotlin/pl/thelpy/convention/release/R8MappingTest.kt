package pl.thelpy.convention.release

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class R8MappingTest {
    /** Shaped like an R8 8.13 mapping.txt (map version 2.2). */
    private val goodMapping =
        """
        # compiler: R8
        # {"id":"com.android.tools.r8.mapping","version":"2.2"}
        _COROUTINE.ArtificialStackFrames -> R8${'$'}${'$'}REMOVED${'$'}${'$'}CLASS${'$'}${'$'}0:
        pl.thelpy.core.database.ThelpyDatabase_Impl -> pl.thelpy.core.database.ThelpyDatabase_Impl:
        # {"id":"sourceFile","fileName":"ThelpyDatabase_Impl.kt"}
            kotlin.Lazy _taskDao -> m
              # {"id":"com.android.tools.r8.residualsignature","signature":"Lw7/o;"}
        pl.thelpy.core.data.work.SyncWorker -> pl.thelpy.core.data.work.SyncWorker:
        pl.thelpy.core.data.work.SyncWorker${'$'}doWork${'$'}1 -> ab.c:
        pl.thelpy.core.network.generated.model.Helpline -> gb.f:
            pl.thelpy.core.network.generated.model.Helpline${'$'}Companion Companion -> Companion
            java.lang.String name -> a
        pl.thelpy.core.network.generated.model.Helpline${'$'}${'$'}serializer -> gb.d:
        pl.thelpy.core.network.generated.model.Helpline${'$'}Companion -> gb.e:
            kotlinx.serialization.KSerializer serializer(kotlinx.serialization.KSerializer) -> a
            1:3:kotlinx.serialization.KSerializer serializer():48:48 -> serializer
        pl.thelpy.feature.today.TodayViewModel -> qc.f0:
            int pl.thelpy.feature.today.TodayViewModel_LazyMapKey.${'$'}r8${'$'}clinit -> d
        okhttp3.OkHttpClient -> okhttp3.OkHttpClient:
        """.trimIndent()

    private val rules =
        R8OutputRules(
            keptNames = listOf(Regex("""pl\.thelpy\..+Database_Impl"""), Regex("""pl\.thelpy\..+Worker""")),
            serializablePackagePrefix = "pl.thelpy.",
            forbidden = setOf("okhttp3.logging.", "timber.log.Timber\$DebugTree", "pl.thelpy.app.debug.DebugClock"),
        )

    private fun parse(text: String) = R8Mapping.parse(text.lineSequence()) { it.startsWith("pl.thelpy.") }

    @Test
    fun `parses classes, removed classes and members`() {
        val mapping = parse(goodMapping)

        assertTrue(mapping.keepsName("pl.thelpy.core.database.ThelpyDatabase_Impl"))
        assertFalse(mapping.isShipped("_COROUTINE.ArtificialStackFrames"))
        assertTrue(mapping.isShipped("pl.thelpy.feature.today.TodayViewModel"))
        assertTrue(mapping.keepsMember("pl.thelpy.core.network.generated.model.Helpline\$Companion", "serializer"))
        assertFalse(mapping.keepsMember("pl.thelpy.core.network.generated.model.Helpline", "name"))
        // Members of other packages are not kept in memory.
        assertEquals(null, mapping.members["okhttp3.OkHttpClient"])
    }

    @Test
    fun `good output has no violations`() {
        assertEquals(emptyList<String>(), findR8OutputViolations(parse(goodMapping), rules))
    }

    @Test
    fun `renamed runtime-looked-up class is reported`() {
        val mapping =
            parse(goodMapping.replace("SyncWorker -> pl.thelpy.core.data.work.SyncWorker:", "SyncWorker -> ab.d:"))

        val violations = findR8OutputViolations(mapping, rules)

        assertEquals(1, violations.size)
        assertTrue(violations.single().startsWith("pl.thelpy.core.data.work.SyncWorker was renamed"))
    }

    @Test
    fun `missing match for a kept-name rule is reported`() {
        val mapping = parse(goodMapping.lineSequence().filterNot { "Database_Impl" in it }.joinToString("\n"))

        val violations = findR8OutputViolations(mapping, rules)

        assertTrue(violations.single().startsWith("no shipped class matches"))
    }

    @Test
    fun `lost serializer lookup is reported`() {
        val mapping = parse(goodMapping.replace("serializer():48:48 -> serializer", "serializer():48:48 -> b"))

        val violations = findR8OutputViolations(mapping, rules)

        assertTrue(violations.single().contains("Helpline lost Companion.serializer()"))
    }

    @Test
    fun `forbidden classes and their nested classes are reported`() {
        val mapping =
            parse(
                goodMapping +
                    "\nokhttp3.logging.HttpLoggingInterceptor -> d8.a:" +
                    "\npl.thelpy.app.debug.DebugClock\$Companion -> fa.z:" +
                    "\npl.thelpy.app.debug.DebugClockModule -> R8\$\$REMOVED\$\$CLASS\$\$9:" +
                    "\npl.thelpy.app.debug.DebugClockless -> fa.y:",
            )

        val violations = findR8OutputViolations(mapping, rules)

        assertEquals(
            listOf(
                "okhttp3.logging.HttpLoggingInterceptor must not ship in release",
                "pl.thelpy.app.debug.DebugClock\$Companion must not ship in release",
            ),
            violations,
        )
    }

    @Test
    fun `declared class names come from top-level declarations and the file facade`() {
        val source =
            """
            package pl.thelpy.app.debug

            import javax.inject.Inject

            /** class NotThis in a comment */
            internal class DebugClock @Inject constructor() {
                private class Nested
            }

            @Module
            internal object DebugClockModule

            internal fun helper() = Unit
            """.trimIndent()

        assertEquals(
            setOf(
                "pl.thelpy.app.debug.DebugClock",
                "pl.thelpy.app.debug.DebugClockModule",
                "pl.thelpy.app.debug.DebugClockKt",
            ),
            declaredClassNames("DebugClock.kt", source),
        )
    }
}
