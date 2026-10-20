plugins {
    id("thelpy.jvm.library")
}

dependencies {
    api(project(":core:model"))
    api(libs.javax.inject)

    testImplementation(project(":core:testing-jvm"))
}
