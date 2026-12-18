package com.roto.app

/**
 * One line of the bundled list of libraries: every Maven coordinate that starts with [prefix].
 *
 * @property prefix the start of `group:artifact` the line covers
 * @property name what the library is called
 * @property licence its licence
 */
internal data class ThirdParty(val prefix: String, val name: String, val licence: String) {
    companion object {
        /** The lines of [text]; `#` starts a comment. */
        fun parse(text: String): List<ThirdParty> =
            text.lineSequence().filter { it.isNotBlank() && !it.startsWith('#') }.map { line ->
                val fields = line.split('|').map { it.trim() }
                require(fields.size == FIELDS) { "Not a library line: $line" }
                ThirdParty(fields[0], fields[1], fields[2])
            }.toList()

        private const val FIELDS = 3
    }
}
