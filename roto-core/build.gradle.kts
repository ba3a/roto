plugins {
    id("buildsrc.convention.kotlin-jvm")
    alias(libs.plugins.kotlinSerialization)
}

dependencies {
    // roto.json, profile.json and the publish manifest are all JSON; one serializer for every format.
    implementation(libs.kotlinxSerializationJson)
    testImplementation(kotlin("test"))
}

// The version the build writes into what Roto exports; RotoVersion reads it back.
tasks.processResources {
    val rotoVersion = project.version.toString()
    inputs.property("rotoVersion", rotoVersion)
    filesMatching("**/roto-version.txt") {
        expand("rotoVersion" to rotoVersion)
    }
}

// LandingPageTest reads the landing page and its link targets under site/ at run time. Without this
// input, Gradle reports the task up to date, or reuses a cached result, after a change there.
tasks.test {
    systemProperty("roto.version", project.version.toString())
    inputs.dir(rootProject.file("site"))
        .withPropertyName("site")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
