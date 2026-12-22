package com.roto.cli

import com.roto.core.export.AnimationFormat
import com.roto.core.export.AnimationOptions
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArgumentsTest {

    private val here = Path.of("/work/game").toAbsolutePath()
    private val environment = mapOf(Arguments.LIBRARY_VARIABLE to "/art/library")
    private val noSaved = { null }

    @Test
    fun `command and profile, the project here and the library from the environment`() {
        val invocation = Arguments.parse(listOf("render", "worker"), environment, here, noSaved)

        assertEquals(
            ProfileInvocation(Command.RENDER, "worker", here, Path.of("/art/library").toAbsolutePath()),
            invocation,
        )
    }

    @Test
    fun `seed takes a profile and at most one clip`() {
        val library = Path.of("/art/library").toAbsolutePath()

        assertEquals(
            SeedInvocation("worker", here, library, null),
            Arguments.parse(listOf("seed", "worker"), environment, here, noSaved),
        )
        assertEquals(
            SeedInvocation("worker", here, library, "walk_side"),
            Arguments.parse(listOf("seed", "worker", "--clip", "walk_side"), environment, here, noSaved),
        )
        assertFailsWith<UsageException> {
            Arguments.parse(listOf("seed", "worker", "--model", "x"), environment, here, noSaved)
        }
        assertContains(Arguments.usage, "roto seed <profile>")
    }

    @Test
    fun `options in either form override the defaults, relative to the working folder`() {
        val invocation = Arguments.parse(
            listOf("--project", "sub/game", "publish", "worker", "--library=../library"),
            environment,
            here,
            noSaved,
        ) as ProfileInvocation

        assertEquals(Command.PUBLISH, invocation.command)
        assertEquals(here.resolve("sub/game"), invocation.project)
        assertEquals(here.resolve("../library").normalize(), invocation.library)
    }

    @Test
    fun `the library chosen in the app is the last resort, asked for only then`() {
        val saved = Path.of("/saved/library").toAbsolutePath()
        var asked = 0
        val savedLibrary = { saved.also { asked++ } }

        val parsed = Arguments.parse(listOf("render", "worker"), emptyMap(), here, savedLibrary)
        assertEquals(saved, (parsed as ProfileInvocation).library)
        assertEquals(1, asked)
        Arguments.parse(listOf("render", "worker"), environment, here, savedLibrary)
        Arguments.parse(listOf("render", "worker", "--library", "x"), emptyMap(), here, savedLibrary)
        assertEquals(1, asked)
    }

    @Test
    fun `without a library option, variable or saved choice there is no library`() {
        val failure = assertFailsWith<UsageException> {
            Arguments.parse(listOf("render", "worker"), emptyMap(), here, noSaved)
        }

        assertContains(failure.message!!, Arguments.LIBRARY_VARIABLE)
        assertContains(failure.message!!, "in the app")
    }

    @Test
    fun `malformed command lines are usage errors naming the problem`() {
        mapOf(
            listOf<String>() to "No command",
            listOf("draw", "worker") to "Unknown command 'draw'",
            listOf("render") to "No profile",
            listOf("render", "worker", "extra") to "Unexpected 'extra'",
            listOf("render", "worker", "--out", "x") to "Unknown option --out",
            listOf("render", "worker", "--project") to "--project needs a folder",
            listOf("render", "worker", "--project=") to "--project needs a folder",
            listOf("render", "worker", "--library", "a", "--library", "b") to "--library is given twice",
            listOf("render", "../worker") to "not a profile name",
            listOf("render", "worker", "--preset", "blank") to "--preset is not an option of render",
            listOf("init") to "No folder given",
            listOf("init", "game", "--id", "demo") to "init needs --preset",
            listOf("init", "game", "--preset", "blank") to "init needs --id",
            listOf("init", "game", "--preset", "blank", "--id", "a/b") to "not a project id",
            listOf("import-model", "hero") to "No model source given",
            listOf("import-model", "hero", "a", "b") to "Unexpected 'b'",
            listOf("import-model", "hero", "a", "--duration", "0") to "--duration needs",
            listOf("import-model", "hero", "a", "--duration", "x") to "--duration needs",
            listOf("import-model", "hero", "a", "--replace", "--replace") to "--replace is given twice",
            listOf("render", "hero", "--replace") to "--replace is not an option of render",
            listOf("export") to "No bundle file given",
            listOf("animate") to "No profile given to animate",
            listOf("animate", "../hero") to "not a profile name",
            listOf("animate", "hero", "--format", "bmp") to "--format needs one of gif, apng, webp",
            listOf("animate", "hero", "--format", "GIF") to "--format needs one of gif, apng, webp",
            listOf("animate", "hero", "--scale", "0") to "--scale needs a whole number from 1 to 16",
            listOf("animate", "hero", "--scale", "17") to "--scale needs a whole number from 1 to 16",
            listOf("animate", "hero", "--scale", "x") to "--scale needs a whole number from 1 to 16",
            listOf("animate", "hero", "--background", "red") to "--background needs a colour as #rrggbb",
            listOf("animate", "hero", "--background", "000000") to "--background needs a colour as #rrggbb",
            listOf("animate", "hero", "--clip") to "--clip needs a clip",
            listOf("render", "hero", "--scale", "2") to "--scale is not an option of render",
            listOf("export", "mine.zip") to "does not end in .rotopreset",
        ).forEach { (args, reason) ->
            val failure = assertFailsWith<UsageException>("$args") { Arguments.parse(args, environment, here, noSaved) }
            assertContains(failure.message!!, reason)
        }
    }

    @Test
    fun `init and export read their folder, file and options`() {
        assertEquals(
            InitInvocation(here.resolve("new"), "blank", "demo"),
            Arguments.parse(listOf("init", "new", "--preset=blank", "--id", "demo"), emptyMap(), here, noSaved),
        )
        assertEquals(
            ExportInvocation(here.resolve("mine.rotopreset"), here.resolve("sub")),
            Arguments.parse(listOf("export", "mine.rotopreset", "--project", "sub"), emptyMap(), here, noSaved),
        )
    }

    @Test
    fun `animate defaults to every clip as a GIF at scale 4`() {
        val library = Path.of("/art/library").toAbsolutePath()

        assertEquals(
            AnimateInvocation("hero", here, library, null, null, AnimationOptions(AnimationFormat.GIF, 4, null)),
            Arguments.parse(listOf("animate", "hero"), environment, here, noSaved),
        )
        assertEquals(
            AnimateInvocation(
                "hero", here, library, "walk_EAST", null,
                AnimationOptions(AnimationFormat.APNG, 16, 0xFF0A14C8.toInt()),
            ),
            Arguments.parse(
                listOf("animate", "hero", "--clip", "walk_EAST", "--format=apng", "--scale", "16") +
                    listOf("--background", "#0A14c8"),
                environment, here, noSaved,
            ),
        )
    }

    @Test
    fun `animate takes a model instead of a clip, never both`() {
        val words = listOf("animate", "hero", "--model", "walk_EAST", "--format", "ase")
        val parsed = Arguments.parse(words, environment, here, noSaved)

        assertEquals("walk_EAST", (parsed as AnimateInvocation).model)
        assertEquals(AnimationFormat.ASE, parsed.options.format)
        assertFailsWith<UsageException> {
            Arguments.parse(words + listOf("--clip", "walk_EAST"), environment, here, noSaved)
        }
    }

    @Test
    fun `animate takes WebP as a format`() {
        val parsed = Arguments.parse(listOf("animate", "hero", "--format", "webp"), environment, here, noSaved)

        assertEquals(AnimationFormat.WEBP, (parsed as AnimateInvocation).options.format)
    }

    @Test
    fun `the usage names every animation format`() {
        assertContains(Arguments.usage, AnimationFormat.entries.joinToString("|") { it.name.lowercase() })
    }

    @Test
    fun `import-model reads its source and options`() {
        assertEquals(
            ImportModelInvocation(
                "hero", here.resolve("m"), here, here.resolve("lib"),
                "walk", "EAST", "{action}{facing}{frame}", 80, true,
            ),
            Arguments.parse(
                listOf(
                    "import-model", "hero", "m", "--library", "lib", "--action", "walk", "--facing=EAST",
                    "--pattern", "{action}{facing}{frame}", "--duration", "80", "--replace",
                ),
                emptyMap(), here, noSaved,
            ),
        )
    }

    @Test
    fun `help is asked for by either flag`() {
        assertTrue(Arguments.wantsHelp(listOf("render", "--help")))
        assertTrue(Arguments.wantsHelp(listOf("-h")))
        assertFalse(Arguments.wantsHelp(listOf("render", "worker")))
    }
}
