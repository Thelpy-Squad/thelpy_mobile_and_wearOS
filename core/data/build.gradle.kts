plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
    alias(libs.plugins.kover)
}

android {
    namespace = "pl.thelpy.core.data"
}

dependencies {
    // Repository interfaces expose domain models, Result/AppError and SessionCalendar to features.
    api(project(":core:model"))
    api(project(":core:common"))
    implementation(project(":core:network"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:sensors"))
    implementation(project(":core:sensing"))
    implementation(project(":core:notifications"))

    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    // ThelpyDatabase is a RoomDatabase (cross-DAO transactions).
    implementation(libs.androidx.room.runtime)
    implementation(libs.kotlinx.serialization.json)
    // Background work (T-027): Hilt workers, androidx.hilt compiler generates their assisted factories.
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.retrofit.kotlinx.serialization)
    testImplementation(libs.androidx.work.testing)
}
