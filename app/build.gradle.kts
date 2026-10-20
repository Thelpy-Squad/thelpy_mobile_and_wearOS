plugins {
    id("thelpy.android.application")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
}

android {
    namespace = "pl.thelpy.app"

    defaultConfig {
        applicationId = "pl.thelpy.app"
        versionCode = 1
        versionName = "0.1.0"
    }
}

dependencies {
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:today"))
    implementation(project(":feature:rating"))
    implementation(project(":feature:moments"))
    implementation(project(":feature:tasks"))
    implementation(project(":feature:notes"))
    implementation(project(":feature:help"))
    implementation(project(":feature:settings"))

    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    // DI wiring, mock flavor and debug menu only (CLAUDE.md "Architecture").
    implementation(project(":core:notifications"))
    implementation(project(":core:sensors"))
    implementation(project(":core:network"))
}
