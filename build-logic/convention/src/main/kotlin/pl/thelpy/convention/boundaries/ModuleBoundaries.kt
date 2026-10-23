package pl.thelpy.convention.boundaries

/** A production project dependency `from` → `to`, declared in [configuration] of `from`. */
data class ModuleEdge(
    val from: String,
    val configuration: String,
    val to: String,
)

/**
 * Allowed production dependencies between modules (CLAUDE.md "Architecture", docs/agent/MODULES.md).
 * Keys and values are Gradle paths; a trailing `:*` matches any child (`:feature:*`), a lone `*` anything.
 * Every module that declares a project dependency must have a rule; an empty list means "nothing".
 */
val THELPY_MODULE_RULES: Map<String, List<String>> =
    mapOf(
        ":app" to
            listOf(
                ":feature:*",
                ":core:designsystem",
                ":core:data",
                ":core:model",
                ":core:common",
                ":core:notifications",
                ":core:sensors",
                ":core:network",
            ),
        ":feature:*" to listOf(":core:data", ":core:designsystem", ":core:model", ":core:common"),
        ":core:data" to
            listOf(
                ":core:network",
                ":core:database",
                ":core:datastore",
                ":core:sensors",
                ":core:sensing",
                ":core:notifications",
                ":core:model",
                ":core:common",
            ),
        ":core:notifications" to listOf(":core:model", ":core:common", ":core:designsystem"),
        ":core:sensors" to listOf(":core:model", ":core:common"),
        ":core:network" to listOf(":core:model", ":core:common"),
        ":core:database" to listOf(":core:model", ":core:common"),
        ":core:datastore" to listOf(":core:model", ":core:common"),
        ":core:designsystem" to emptyList(),
        ":core:sensing" to listOf(":core:model", ":core:common"),
        ":core:common" to listOf(":core:model"),
        ":core:model" to emptyList(),
        ":core:testing-jvm" to listOf(":core:model", ":core:common"),
        ":core:testing" to listOf("*"),
        // The Galaxy Watch app (W-001): shared contract and helpers only.
        ":wear" to listOf(":core:model", ":core:common"),
    )

/** Apps nothing may depend on, not even modules whose rule is `*` (`:core:testing`). */
val THELPY_LEAF_MODULES: Set<String> = setOf(":app", ":wear")

private val PRODUCTION_SUFFIXES = listOf("api", "implementation", "compileonly", "runtimeonly")

/**
 * `api`, `implementation`, `compileOnly`, `runtimeOnly` and their variant/flavor forms (`debugImplementation`,
 * `mockDebugApi`, `compileOnlyApi`, …). Anything mentioning tests (`testImplementation`,
 * `androidTestMockDebugImplementation`, `testFixturesApi`, …) is not production.
 */
fun isProductionConfiguration(name: String): Boolean {
    val lower = name.lowercase()
    return "test" !in lower && PRODUCTION_SUFFIXES.any { lower.endsWith(it) }
}

private fun matches(
    pattern: String,
    path: String,
): Boolean =
    when {
        pattern == "*" -> {
            true
        }

        pattern.endsWith(":*") -> {
            val parent = pattern.removeSuffix("*")
            path.startsWith(parent) && path.length > parent.length
        }

        else -> {
            pattern == path
        }
    }

/**
 * Returns one human-readable message per violation (empty = graph is clean).
 * [jvmModules]/[androidModules] are the Gradle paths of pure JVM and Android modules; a JVM module may never
 * depend on an Android one, and no module may depend on one of [leaves], regardless of [rules]. Exact rule keys win
 * over wildcard keys.
 */
fun findBoundaryViolations(
    edges: Collection<ModuleEdge>,
    jvmModules: Set<String>,
    androidModules: Set<String>,
    rules: Map<String, List<String>> = THELPY_MODULE_RULES,
    leaves: Set<String> = THELPY_LEAF_MODULES,
): List<String> =
    edges
        .filter { it.from != it.to }
        .sortedWith(compareBy({ it.from }, { it.to }, { it.configuration }))
        .mapNotNull { edge ->
            val allowed = rules[edge.from] ?: rules.entries.firstOrNull { matches(it.key, edge.from) }?.value
            val where = "${edge.from} → ${edge.to} (${edge.configuration})"
            when {
                edge.from in jvmModules && edge.to in androidModules -> {
                    "$where: JVM module must not depend on an Android module"
                }

                edge.to in leaves -> {
                    "$where: nothing may depend on the app module ${edge.to}"
                }

                allowed == null -> {
                    "$where: no boundary rule for ${edge.from}; add one to THELPY_MODULE_RULES and MODULES.md"
                }

                allowed.none { matches(it, edge.to) } -> {
                    "$where: not allowed; ${edge.from} may depend on " +
                        allowed.ifEmpty { listOf("nothing") }.joinToString()
                }

                else -> {
                    null
                }
            }
        }
