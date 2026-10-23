package pl.thelpy.convention.boundaries

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModuleBoundariesTest {
    private val jvm = setOf(":core:model", ":core:common", ":core:sensing", ":core:testing-jvm")
    private val android =
        setOf(
            ":app",
            ":core:data",
            ":core:designsystem",
            ":core:network",
            ":core:database",
            ":core:datastore",
            ":core:sensors",
            ":core:notifications",
            ":core:testing",
            ":feature:today",
            ":feature:rating",
            ":wear",
        )

    private fun violations(vararg edges: ModuleEdge) = findBoundaryViolations(edges.toList(), jvm, android)

    private fun edge(
        from: String,
        to: String,
        configuration: String = "implementation",
    ) = ModuleEdge(from = from, configuration = configuration, to = to)

    @Test
    fun `allowed graph has no violations`() {
        val result =
            violations(
                edge(":app", ":feature:today"),
                edge(":app", ":core:network", "mockImplementation"),
                edge(":feature:today", ":core:data"),
                edge(":feature:today", ":core:designsystem"),
                edge(":core:data", ":core:sensing"),
                edge(":core:notifications", ":core:designsystem"),
                edge(":core:common", ":core:model", "api"),
                edge(":core:testing", ":core:testing-jvm", "api"),
                edge(":core:testing", ":core:data"),
            )
        assertEquals(emptyList<String>(), result)
    }

    @Test
    fun `feature depending on another feature is reported`() {
        val result = violations(edge(":feature:today", ":feature:rating"))
        assertTrue(result.single().startsWith(":feature:today → :feature:rating (implementation): not allowed"))
    }

    @Test
    fun `feature depending on a non-allowed core module is reported`() {
        val result = violations(edge(":feature:today", ":core:network", "debugApi"))
        assertTrue(result.single().startsWith(":feature:today → :core:network (debugApi): not allowed"))
    }

    @Test
    fun `JVM module depending on an Android module is reported`() {
        val result = violations(edge(":core:sensing", ":core:sensors"))
        assertTrue(result.single().contains("JVM module must not depend on an Android module"))
    }

    @Test
    fun `JVM to Android rule holds even when the rule table would allow the edge`() {
        val result =
            findBoundaryViolations(
                listOf(edge(":core:model", ":core:data")),
                jvm,
                android,
                rules = mapOf(":core:model" to listOf("*")),
            )
        assertEquals(1, result.size)
    }

    @Test
    fun `lower module depending upwards is reported`() {
        assertEquals(1, violations(edge(":core:sensors", ":core:data")).size)
        assertEquals(1, violations(edge(":core:designsystem", ":core:model")).size)
        assertEquals(1, violations(edge(":core:data", ":feature:today")).size)
        assertEquals(1, violations(edge(":core:network", ":core:database", "releaseRuntimeOnly")).size)
    }

    @Test
    fun `module without a rule is reported`() {
        val result = violations(edge(":tools:bench", ":core:model"))
        assertTrue(result.single().contains("no boundary rule for :tools:bench"))
    }

    @Test
    fun `wear may depend on the shared model and common modules only`() {
        assertEquals(
            emptyList<String>(),
            violations(
                edge(":wear", ":core:model"),
                edge(":wear", ":core:common", "samsungImplementation"),
            ),
        )
        listOf(":core:data", ":core:sensors", ":core:designsystem", ":core:testing", ":feature:today").forEach { to ->
            val result = violations(edge(":wear", to, "simDebugImplementation"))
            assertTrue(result.single().startsWith(":wear → $to (simDebugImplementation): not allowed"), to)
        }
    }

    @Test
    fun `nothing may depend on wear or app, not even a module whose rule is a wildcard`() {
        listOf(":app", ":core:testing", ":core:data", ":feature:today").forEach { from ->
            val result = violations(edge(from, ":wear"))
            assertTrue(result.single().contains("nothing may depend on the app module :wear"), from)
        }
        assertTrue(violations(edge(":core:testing", ":app")).single().contains("nothing may depend on the app module"))
    }

    @Test
    fun `wildcard does not match the parent itself`() {
        assertEquals(1, violations(edge(":app", ":feature")).size)
    }

    @Test
    fun `self dependency is ignored`() {
        assertEquals(emptyList<String>(), violations(edge(":core:model", ":core:model")))
    }

    @Test
    fun `production configurations are recognised, test ones are not`() {
        listOf(
            "api",
            "implementation",
            "compileOnly",
            "runtimeOnly",
            "debugImplementation",
            "mockDebugImplementation",
            "remoteReleaseRuntimeOnly",
            "releaseApi",
            "compileOnlyApi",
        ).forEach { assertTrue(isProductionConfiguration(it), it) }
        listOf(
            "testImplementation",
            "testMockDebugImplementation",
            "androidTestImplementation",
            "testFixturesApi",
            "testRuntimeOnly",
            "debugAndroidTestRuntimeOnly",
            "ksp",
            "kotlinCompilerPluginClasspath",
            "debugRuntimeClasspath",
        ).forEach { assertFalse(isProductionConfiguration(it), it) }
    }
}
