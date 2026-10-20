plugins {
    id("thelpy.android.library")
    id("thelpy.android.hilt")
    id("thelpy.android.test")
}

android {
    namespace = "pl.thelpy.core.notifications"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))

    // NotificationCompat, NotificationManagerCompat, PendingIntentCompat.
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
}
