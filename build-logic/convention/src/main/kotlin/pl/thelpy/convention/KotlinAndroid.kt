package pl.thelpy.convention

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

/** SPEC §2.2: latest stable platform installed (AGP 8.13 supports at most API 36, D-004). */
internal const val COMPILE_SDK = 36
internal const val TARGET_SDK = 36

/** Decision D-001. */
internal const val MIN_SDK = 30

/** JDK used to compile; bytecode targets [JAVA_TARGET]. */
internal const val JDK_TOOLCHAIN = 21
internal val JAVA_TARGET = JavaVersion.VERSION_17
internal val KOTLIN_JVM_TARGET = JvmTarget.JVM_17

internal fun Project.configureKotlinAndroid(commonExtension: CommonExtension<*, *, *, *, *, *>) {
    commonExtension.apply {
        compileSdk = COMPILE_SDK
        defaultConfig {
            minSdk = MIN_SDK
            testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
        compileOptions {
            sourceCompatibility = JAVA_TARGET
            targetCompatibility = JAVA_TARGET
        }
        // Robolectric needs merged Android resources on the unit-test classpath.
        testOptions {
            unitTests {
                isIncludeAndroidResources = true
                all { test ->
                    test.maxHeapSize = "2g"
                    // Robolectric's FileDescriptor interceptor (API 36) reflects into JDK internals;
                    // needed at least on Windows JDKs, harmless elsewhere.
                    test.jvmArgs(
                        "--add-exports=java.base/jdk.internal.access=ALL-UNNAMED",
                        "--add-opens=java.base/java.io=ALL-UNNAMED",
                    )
                }
            }
        }
        packaging {
            resources {
                excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/LICENSE*.md")
            }
        }
    }
    extensions.configure<KotlinAndroidProjectExtension> {
        jvmToolchain(JDK_TOOLCHAIN)
        compilerOptions {
            jvmTarget.set(KOTLIN_JVM_TARGET)
        }
    }
}

internal fun Project.configureKotlinJvm() {
    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion.set(JavaLanguageVersion.of(JDK_TOOLCHAIN))
        sourceCompatibility = JAVA_TARGET
        targetCompatibility = JAVA_TARGET
    }
    extensions.configure<KotlinJvmProjectExtension> {
        jvmToolchain(JDK_TOOLCHAIN)
        compilerOptions {
            jvmTarget.set(KOTLIN_JVM_TARGET)
        }
    }
}
