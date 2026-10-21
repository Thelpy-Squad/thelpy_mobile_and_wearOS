package pl.thelpy.convention.release

/**
 * The parts of an R8 `mapping.txt` that the release checks need (T-083).
 *
 * Classes: original name → name in the dex; classes R8 merged away map to `R8$$REMOVED$$CLASS$$n`.
 * Members (only for classes accepted by `keepMembersOf`, the file is ~50 MB): original name → names in the dex
 * (overloads can map to several).
 */
internal class R8Mapping(
    val classes: Map<String, String>,
    val members: Map<String, Map<String, Set<String>>>,
) {
    /** Classes that exist in the dex (not removed, not merged away). */
    val shipped: Set<String> by lazy { classes.filterValues { !it.startsWith(REMOVED_PREFIX) }.keys }

    fun isShipped(className: String): Boolean = className in shipped

    fun keepsName(className: String): Boolean = classes[className] == className

    /** True when [className] ships a member [member] that kept its name. */
    fun keepsMember(
        className: String,
        member: String,
    ): Boolean = members[className]?.get(member)?.contains(member) == true

    companion object {
        const val REMOVED_PREFIX = "R8\$\$REMOVED\$\$CLASS"

        fun parse(
            lines: Sequence<String>,
            keepMembersOf: (String) -> Boolean,
        ): R8Mapping {
            val classes = HashMap<String, String>()
            val members = HashMap<String, MutableMap<String, MutableSet<String>>>()
            var current: MutableMap<String, MutableSet<String>>? = null
            lines.forEach { line ->
                when {
                    line.isBlank() || line.trimStart().startsWith("#") -> {
                        Unit
                    }

                    !line.startsWith(" ") -> {
                        val (original, obfuscated) = line.removeSuffix(":").split(" -> ", limit = 2)
                        classes[original] = obfuscated
                        current = if (keepMembersOf(original)) members.getOrPut(original) { HashMap() } else null
                    }

                    else -> {
                        current?.let { classMembers ->
                            parseMember(line)?.let { (name, renamed) ->
                                classMembers.getOrPut(name) { HashSet() } +=
                                    renamed
                            }
                        }
                    }
                }
            }
            return R8Mapping(classes, members)
        }

        /** `    1:3:kotlinx.serialization.KSerializer serializer():48:48 -> serializer` → `serializer` to `serializer`. */
        private fun parseMember(line: String): Pair<String, String>? {
            val parts = line.trim().split(" -> ", limit = 2)
            if (parts.size != 2) return null
            val signature = parts[0].substringBefore('(')
            val name = signature.substringAfterLast(' ').substringAfterLast('.')
            return name to parts[1].trim()
        }
    }
}

/** What must hold for the classes R8 shipped in a release APK (T-083, SPEC §12). */
internal data class R8OutputRules(
    /** Regexes of classes whose names are looked up at runtime (Room `_Impl`, WorkManager workers); each must match. */
    val keptNames: List<Regex>,
    /** Our package; its `@Serializable` classes must keep `Companion` and `serializer()` (kotlinx.serialization). */
    val serializablePackagePrefix: String,
    /** Classes (exact names, or prefixes ending in `.` or `$`) that must never ship in release. */
    val forbidden: Set<String>,
)

/** Returns human-readable violations; empty when the R8 output satisfies [rules]. */
internal fun findR8OutputViolations(
    mapping: R8Mapping,
    rules: R8OutputRules,
): List<String> {
    val violations = mutableListOf<String>()

    rules.keptNames.forEach { pattern ->
        val matching = mapping.shipped.filter(pattern::matches)
        if (matching.isEmpty()) violations += "no shipped class matches ${pattern.pattern} (rule out of date?)"
        matching.filterNot(mapping::keepsName).forEach {
            violations += "$it was renamed to ${mapping.classes[it]}; its name is used at runtime"
        }
    }

    val serializers =
        mapping.shipped.filter { it.startsWith(rules.serializablePackagePrefix) && it.endsWith(SERIALIZER_SUFFIX) }
    serializers.forEach { serializer ->
        val owner = serializer.removeSuffix(SERIALIZER_SUFFIX)
        val companion = "$owner\$Companion"
        val kept =
            mapping.isShipped(owner) &&
                mapping.keepsMember(owner, "Companion") &&
                mapping.keepsMember(companion, "serializer")
        if (!kept) violations += "$owner lost Companion.serializer() (kotlinx.serialization looks it up reflectively)"
    }

    mapping.shipped
        .filter { name -> rules.forbidden.any { name.matchesForbidden(it) } }
        .sorted()
        .forEach { violations += "$it must not ship in release" }

    return violations
}

private fun String.matchesForbidden(entry: String): Boolean =
    if (entry.endsWith('.') || entry.endsWith('$')) startsWith(entry) else this == entry || startsWith("$entry\$")

private const val SERIALIZER_SUFFIX = "\$\$serializer"

private val PACKAGE = Regex("""^package\s+([\w.]+)""")
private const val MODIFIERS = "public|internal|private|final|static|data|sealed|abstract|open|enum|annotation|value|fun"
private val TOP_LEVEL_DECLARATION = Regex("""^(?:(?:$MODIFIERS)\s+)*(?:class|object|interface)\s+(\w+)""")

/**
 * Class names declared by Kotlin/Java sources that must not reach a release variant (the `debug` source set, other
 * flavors): top-level classes, objects and interfaces, plus each file's `XxxKt` facade. Nested classes are covered by
 * the `Outer$` prefix match.
 */
internal fun declaredClassNames(
    fileName: String,
    text: String,
): Set<String> {
    val lines = text.lineSequence()
    val packageName = lines.firstNotNullOfOrNull { PACKAGE.find(it.trim())?.groupValues?.get(1) } ?: return emptySet()
    val declared = lines.mapNotNull { TOP_LEVEL_DECLARATION.find(it)?.groupValues?.get(1) }
    val facade = if (fileName.endsWith(".kt")) sequenceOf(fileName.removeSuffix(".kt") + "Kt") else emptySequence()
    return (declared + facade).map { "$packageName.$it" }.toSet()
}
