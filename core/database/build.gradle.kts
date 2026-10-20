plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.room")
    id("thelpy.android.test")
}

android {
    namespace = "pl.thelpy.core.database"
}

dependencies {
    // Entities use the domain enums (TaskKind, MomentSource, ...), so consumers see them through the DAOs.
    api(project(":core:model"))
    implementation(project(":core:common"))

    implementation(libs.kotlinx.coroutines.android)
    // Encrypted database (T-070, SPEC §12). No native library on the JVM: tests use the in-memory factory.
    implementation(libs.sqlcipher.android)
}
