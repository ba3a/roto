plugins {
    id("buildsrc.convention.kotlin-jvm")
    alias(libs.plugins.kotlinSerialization)
}

dependencies {
    // roto.json, profile.json and the publish manifest are all JSON; one serializer for every format.
    implementation(libs.kotlinxSerializationJson)
    testImplementation(kotlin("test"))
}

// LandingPageTest reads the landing page and its link targets under site/ at run time. Without this
// input, Gradle reports the task up to date, or reuses a cached result, after a change there.
tasks.test {
    inputs.dir(rootProject.file("site"))
        .withPropertyName("site")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
