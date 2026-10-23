package pl.thelpy.convention.signing

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import java.io.File

/**
 * Gradle property with the path of the shared debug keystore (W-002). The phone (`:app`) and the watch (`:wear`) must
 * be signed with the same certificate, because the Wear Data Layer only delivers between apps with the same package
 * and signing certificate. Set it outside the repository (user-level `gradle.properties` or `-P`); the keystore is
 * never committed. Unset or blank: the default debug keystore (`~/.android/debug.keystore`) is used, as on CI.
 */
const val DEBUG_KEYSTORE_PROPERTY: String = "thelpy.debugKeystore"

/** Key alias inside the shared debug keystore. */
const val DEBUG_KEY_ALIAS: String = "thelpydebug"

/** Store and key password of the shared debug keystore (a debug key, not a secret). */
const val DEBUG_KEY_PASSWORD: String = "android"

/** Name of the signing config created when [DEBUG_KEYSTORE_PROPERTY] is set. */
const val SHARED_DEBUG_SIGNING_CONFIG: String = "thelpyDebug"

/** Where and how to sign debug builds with the shared keystore. */
data class DebugKeystore(
    val storeFile: File,
    val keyAlias: String = DEBUG_KEY_ALIAS,
    val storePassword: String = DEBUG_KEY_PASSWORD,
    val keyPassword: String = DEBUG_KEY_PASSWORD,
)

/**
 * Resolves [DEBUG_KEYSTORE_PROPERTY] (D-052): `null` (unset or blank) → `null`, the default debug keystore is used; a
 * path → the shared keystore. Relative paths resolve against [rootDir], a leading `~/` against [homeDir]. A path that
 * is not an existing file fails the build with a message naming the property: falling back silently would sign the
 * two apps differently from what is installed and the Data Layer would drop messages without any error.
 */
fun resolveDebugKeystore(
    propertyValue: String?,
    rootDir: File,
    homeDir: File,
): DebugKeystore? {
    val path = propertyValue?.trim().orEmpty()
    if (path.isEmpty()) return null
    val file =
        when {
            path == "~" -> homeDir
            path.startsWith("~/") || path.startsWith("~\\") -> homeDir.resolve(path.substring(2))
            else -> File(path).let { if (it.isAbsolute) it else rootDir.resolve(path) }
        }
    if (!file.isFile) {
        throw GradleException(
            "$DEBUG_KEYSTORE_PROPERTY points to '$path', but ${file.absolutePath} is not a file. " +
                "Fix the path or remove the property to sign debug builds with the default debug keystore.",
        )
    }
    return DebugKeystore(storeFile = file.absoluteFile)
}

/**
 * Debug builds of an application module (`:app`, `:wear`) are signed with the shared keystore when
 * [DEBUG_KEYSTORE_PROPERTY] is set; otherwise AGP's default debug signing stays. Only the `debug` build type is
 * touched: `release` (optional `thelpy.signing.*`) and the never-signed `releaseCheck` (D-047) keep their own config.
 */
internal fun Project.configureDebugSigning(android: ApplicationExtension) {
    val keystore =
        resolveDebugKeystore(
            propertyValue = providers.gradleProperty(DEBUG_KEYSTORE_PROPERTY).orNull,
            rootDir = rootProject.layout.projectDirectory.asFile,
            homeDir = File(System.getProperty("user.home")),
        ) ?: return
    android.apply {
        val shared =
            signingConfigs.create(SHARED_DEBUG_SIGNING_CONFIG) {
                storeFile = keystore.storeFile
                storePassword = keystore.storePassword
                keyAlias = keystore.keyAlias
                keyPassword = keystore.keyPassword
            }
        buildTypes.getByName("debug").signingConfig = shared
    }
}
