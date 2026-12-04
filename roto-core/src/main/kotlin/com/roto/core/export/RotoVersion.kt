package com.roto.core.export

private const val RESOURCE = "roto-version.txt"

/** The version of this build of Roto. */
object RotoVersion {

    /** The Gradle project version, written into a resource when Roto is built. */
    val value: String = checkNotNull(RotoVersion::class.java.getResource(RESOURCE)) { "$RESOURCE is missing" }
        .readText()
        .trim()
}
