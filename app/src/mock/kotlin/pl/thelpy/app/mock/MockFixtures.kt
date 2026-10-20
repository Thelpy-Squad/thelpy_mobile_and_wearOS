package pl.thelpy.app.mock

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** One fixture file: `assets/api/<directory>/<name>.<status>.json`. */
internal data class Fixture(
    val directory: String,
    val name: String,
    val status: Int,
) {
    val assetPath: String get() = "$ROOT/$directory/$name.$status.json"

    companion object {
        const val ROOT = "api"
        const val DEFAULT_DIRECTORY = "default"
        private val FILE_NAME = Regex("""^([a-z0-9-]+)\.(\d{3})\.json$""")

        /** Parses a file name, `null` if it does not follow `<name>.<status>.json`. */
        fun parse(
            directory: String,
            fileName: String,
        ): Fixture? =
            FILE_NAME.matchEntire(fileName)?.let { match ->
                Fixture(directory, match.groupValues[1], match.groupValues[2].toInt())
            }
    }
}

/** Fixture lookup in the mock flavor's assets: scenario directory first, then `default/` (SPEC §9.1). */
@Singleton
internal class MockFixtures
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val assets = context.assets
        private val listings = ConcurrentHashMap<String, List<Fixture>>()

        fun find(
            scenario: MockScenario,
            name: String,
        ): Fixture? = inDirectory(scenario.id, name) ?: inDirectory(Fixture.DEFAULT_DIRECTORY, name)

        fun read(fixture: Fixture): String = assets.open(fixture.assetPath).bufferedReader().use { it.readText() }

        /** Every fixture of [directory]; files not named `<name>.<status>.json` are rejected. */
        fun list(directory: String): List<Fixture> =
            listings.getOrPut(directory) {
                assets.list("${Fixture.ROOT}/$directory").orEmpty().map { file ->
                    requireNotNull(Fixture.parse(directory, file)) { "Bad fixture file name: $directory/$file" }
                }
            }

        private fun inDirectory(
            directory: String,
            name: String,
        ): Fixture? {
            val matches = list(directory).filter { it.name == name }
            check(matches.size <= 1) { "Several fixtures named $name in $directory: $matches" }
            return matches.firstOrNull()
        }
    }
