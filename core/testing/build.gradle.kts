plugins {
    id("thelpy.android.library.compose")
    id("thelpy.android.test")
    // @TestInstallIn replacements (Keystore crypto, database factory) must be processed by Hilt here.
    id("thelpy.android.hilt")
}

android {
    namespace = "pl.thelpy.core.testing"
}

// Test helpers for every Android module (added as testImplementation by `thelpy.android.test`).
// The test libraries are `api` so consumers compile against the helper signatures.
dependencies {
    api(project(":core:testing-jvm"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    // Fakes and @TestInstallIn modules for bindings that cannot run on the JVM.
    api(project(":core:datastore"))
    api(project(":core:database"))
    // Fakes of the repositories (T-026) for feature tests.
    api(project(":core:data"))
    // TestWorkManagerModule (T-027): test WorkManager with the Hilt worker factory.
    api(libs.androidx.work.testing)
    api(libs.androidx.hilt.work)
    // ThelpyDatabase is a RoomDatabase; InMemoryDatabaseFactory builds it with Room.
    api(libs.androidx.room.runtime)

    api(libs.junit4)
    api(libs.kotlinx.coroutines.test)
    api(libs.turbine)
    api(libs.robolectric)
    api(libs.androidx.test.core)
    api(libs.roborazzi)
    api(libs.roborazzi.compose)
    api(libs.roborazzi.junit.rule)
    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui.test.junit4)
    // HiltTestApplication, HiltAndroidRule, @TestInstallIn for app-level Robolectric tests.
    api(libs.hilt.android.testing)

    testImplementation(libs.androidx.lifecycle.viewmodel)
}
