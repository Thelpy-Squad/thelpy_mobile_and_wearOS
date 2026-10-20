plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    // Stored JSON documents (session, settings) before encryption.
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "pl.thelpy.core.datastore"
}

dependencies {
    // AppSettings (SettingsStore API) lives in :core:model.
    api(project(":core:model"))
    implementation(project(":core:common"))

    // Okio storage, not the File-based one: atomic replace also works on Windows JVMs (local gate), see decisions.
    implementation(libs.androidx.datastore.core.okio)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
}
