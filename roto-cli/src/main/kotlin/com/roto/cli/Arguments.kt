package com.roto.cli

import com.roto.core.export.AnimationFormat
import com.roto.core.export.AnimationOptions
import com.roto.core.image.NearestScale
import com.roto.core.palette.HexColor
import com.roto.core.preset.PresetBundle
import com.roto.core.template.SafeName
import java.nio.file.Path

/** What `roto` can be asked to do. */
internal enum class Command(val word: String, val summary: String) {
    RENDER("render", "Render the handoff of every clip in a profile"),
    PUBLISH("publish", "Publish the finished art of every clip in a profile"),
    STATUS("status", "Show what is filmed, painted and published for a profile, and what to do next"),
    CHECK("check", "Lint the painted art of every clip in a profile"),
    INIT("init", "Create a project in a folder from a preset"),
    EXPORT("export", "Write the project as a ${PresetBundle.EXTENSION} bundle"),
    IMPORT_MODEL("import-model", "Import a model clip (PNG folder, .ase or .atlas) into a profile"),
    ANIMATE("animate", "Export a profile's clips, or one of its models, as animated files"),
    SEED("seed", "Propose art for the unpainted frames of a profile's handoffs"),
}

/** One run of `roto`. */
internal sealed interface Invocation

/** [command] on the profile [profile] of the [project] folder, stored in [library]. */
internal data class ProfileInvocation(
    val command: Command,
    val profile: String,
    val project: Path,
    val library: Path,
) : Invocation

/**
 * `roto import-model`: import [source] into the profile [profile] of the [project] folder, stored in [library].
 * [action] and [facing] replace what the source suggests; [pattern] names an atlas's regions; [durationMs] is
 * the frame duration where the source has none; [replace] allows over an existing model.
 */
internal data class ImportModelInvocation(
    val profile: String,
    val source: Path,
    val project: Path,
    val library: Path,
    val action: String?,
    val facing: String?,
    val pattern: String?,
    val durationMs: Int,
    val replace: Boolean,
) : Invocation

/**
 * `roto animate`: export clips of the profile [profile] of the [project] folder, stored in [library], as
 * [options] ask; [clip] names one `<action>_<facing>`, [model] names one model instead, and with neither
 * every filmed clip is exported.
 */
internal data class AnimateInvocation(
    val profile: String,
    val project: Path,
    val library: Path,
    val clip: String?,
    val model: String?,
    val options: AnimationOptions,
) : Invocation

/**
 * `roto seed`: seed the handoffs of the profile [profile] of the [project] folder, stored in [library];
 * [clip] names one `<action>_<facing>`, and without it every clip with a handoff is seeded.
 */
internal data class SeedInvocation(
    val profile: String,
    val project: Path,
    val library: Path,
    val clip: String?,
) : Invocation

/** `roto init`: create the project [id] in [folder] from the preset named [preset]. */
internal data class InitInvocation(val folder: Path, val preset: String, val id: String) : Invocation

/** `roto export`: write the [project] folder's setup to the bundle [file]. */
internal data class ExportInvocation(val file: Path, val project: Path) : Invocation

/** A command line `roto` cannot make sense of; its message says what is wrong. */
internal class UsageException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Reads `roto <command> ...`. `render`, `publish`, `status` and `check` take a profile and `[--project <folder>]
 * [--library <folder>]`; `import-model <profile> <source>` also takes `[--action] [--facing] [--pattern]
 * [--duration <ms>] [--replace]`; `init <folder> --preset <name> --id <id>` creates a project; `export
 * <file>` writes the project of `--project` as a bundle; `animate <profile>` also takes `[--clip | --model] [--format]
 * [--scale] [--background <#rrggbb>]`; `seed <profile>` also takes `[--clip]`. The project defaults to the working folder;
 * the library to the [LIBRARY_VARIABLE] environment variable, then to the library chosen in the app.
 * Relative paths are taken from the working folder. An option's value may follow it or be joined with `=`.
 */
internal object Arguments {

    const val LIBRARY_VARIABLE = "ROTO_LIBRARY"
    private const val PROJECT = "--project"
    private const val LIBRARY = "--library"
    private const val PRESET = "--preset"
    private const val ID = "--id"
    private const val ACTION = "--action"
    private const val FACING = "--facing"
    private const val PATTERN = "--pattern"
    private const val DURATION = "--duration"
    private const val REPLACE = "--replace"
    private const val CLIP = "--clip"
    private const val MODEL = "--model"
    private const val FORMAT = "--format"
    private const val SCALE = "--scale"
    private const val BACKGROUND = "--background"
    private const val COLUMN = 14
    private const val DEFAULT_DURATION_MS = 100
    private const val IMPORT_ARGUMENTS = 3

    /** What each option's value is called in a message. */
    private val values = mapOf(
        PROJECT to "folder", LIBRARY to "folder", PRESET to "name", ID to "id",
        ACTION to "action", FACING to "facing", PATTERN to "pattern", DURATION to "milliseconds",
        CLIP to "clip", MODEL to "model", FORMAT to "format", SCALE to "number", BACKGROUND to "colour",
    )

    private val scales = "${NearestScale.MIN_FACTOR} to ${NearestScale.MAX_FACTOR}"

    /** The formats by the word [FORMAT] takes for each. */
    private val formats = AnimationFormat.entries.associateBy { it.name.lowercase() }

    /** The options each command takes. */
    private val allowed = mapOf(
        Command.RENDER to setOf(PROJECT, LIBRARY),
        Command.PUBLISH to setOf(PROJECT, LIBRARY),
        Command.STATUS to setOf(PROJECT, LIBRARY),
        Command.CHECK to setOf(PROJECT, LIBRARY),
        Command.INIT to setOf(PRESET, ID),
        Command.EXPORT to setOf(PROJECT),
        Command.IMPORT_MODEL to setOf(PROJECT, LIBRARY, ACTION, FACING, PATTERN, DURATION, REPLACE),
        Command.ANIMATE to setOf(PROJECT, LIBRARY, CLIP, MODEL, FORMAT, SCALE, BACKGROUND),
        Command.SEED to setOf(PROJECT, LIBRARY, CLIP),
    )

    val usage: String = buildString {
        appendLine("Usage: roto <render|publish|status|check> <profile> [$PROJECT <folder>] [$LIBRARY <folder>]")
        appendLine("       roto init <folder> $PRESET <name> $ID <id>")
        appendLine("       roto import-model <profile> <png folder|file.ase|file.atlas> [$ACTION <name>]")
        appendLine("                         [$FACING <name>] [$PATTERN <name pattern>] [$DURATION <ms>] [$REPLACE]")
        appendLine("       roto export <name.${PresetBundle.EXTENSION}> [$PROJECT <folder>]")
        val words = formats.keys.joinToString("|")
        appendLine("       roto animate <profile> [$CLIP <action_facing> | $MODEL <action_facing>] [$FORMAT $words]")
        appendLine("                    [$SCALE <n>] [$BACKGROUND <#rrggbb>] [$PROJECT <folder>] [$LIBRARY <folder>]")
        appendLine("       roto seed <profile> [$CLIP <action_facing>] [$PROJECT <folder>] [$LIBRARY <folder>]")
        appendLine()
        appendLine("Commands:")
        Command.entries.forEach { appendLine("  ${it.word.padEnd(COLUMN)}${it.summary}") }
        appendLine()
        appendLine("Options:")
        appendLine("  ${PROJECT.padEnd(COLUMN)}The consuming project's folder, holding roto.json (default: here)")
        appendLine("  ${LIBRARY.padEnd(COLUMN)}The library folder holding the profiles")
        appendLine("  ${"".padEnd(COLUMN)}(default: \$$LIBRARY_VARIABLE, else the library chosen in the app)")
        appendLine("  ${ACTION.padEnd(COLUMN)}The model's action, where the source does not say (or to override it)")
        appendLine("  ${FACING.padEnd(COLUMN)}The model's facing, likewise")
        appendLine("  ${PATTERN.padEnd(COLUMN)}An atlas's region names, over {action}, {facing} and {frame}")
        appendLine("  ${DURATION.padEnd(COLUMN)}Frame ms where the source has none (default $DEFAULT_DURATION_MS)")
        appendLine("  ${REPLACE.padEnd(COLUMN)}Replace a model that already exists")
        appendLine("  ${PRESET.padEnd(COLUMN)}The built-in or saved preset to start from")
        appendLine("  ${ID.padEnd(COLUMN)}The new project's id")
        appendLine("  ${CLIP.padEnd(COLUMN)}The one clip or mirrored facing to animate (default: every filmed clip)")
        appendLine("  ${"".padEnd(COLUMN)}For seed, the one clip to seed (default: every clip with a handoff)")
        appendLine("  ${MODEL.padEnd(COLUMN)}The one model to animate, as it is stored, instead of clips")
        val defaults = AnimationOptions()
        appendLine("  ${FORMAT.padEnd(COLUMN)}The animated file's format (default ${defaults.format.name.lowercase()})")
        appendLine("  ${"".padEnd(COLUMN)}webp needs an ffmpeg with the libwebp_anim encoder")
        appendLine("  ${"".padEnd(COLUMN)}ase writes an indexed .ase file, which does not keep the loop flag")
        appendLine("  ${SCALE.padEnd(COLUMN)}The whole-number enlargement, $scales (default ${defaults.scale})")
        append("  ${BACKGROUND.padEnd(COLUMN)}The colour behind the figure (default: transparent)")
    }

    /** Whether [args] ask for the usage rather than a run. */
    fun wantsHelp(args: List<String>): Boolean = args.any { it == "-h" || it == "--help" }

    /** Reads [args]; [savedLibrary] is asked only when neither the option nor the variable names a library. */
    fun parse(
        args: List<String>,
        environment: Map<String, String>,
        workingDirectory: Path,
        savedLibrary: () -> Path?,
    ): Invocation {
        val options = mutableMapOf<String, String>()
        val positional = mutableListOf<String>()
        split(args, positional, options)
        val command = command(positional, options)
        val argument = positional[1]
        return when (command) {
            Command.INIT -> init(argument, options, workingDirectory)
            Command.EXPORT -> export(argument, options, workingDirectory)
            else -> {
                val project = project(options, workingDirectory)
                val library = library(options, environment, workingDirectory, savedLibrary)
                when (command) {
                    Command.IMPORT_MODEL -> {
                        val source = workingDirectory.resolve(positional[2]).normalize()
                        importModel(argument, source, options, project, library)
                    }
                    Command.ANIMATE -> animate(argument, options, project, library)
                    Command.SEED -> SeedInvocation(profileName(argument), project, library, options[CLIP])
                    else -> profile(command, argument, project, library)
                }
            }
        }
    }

    /** The command [positional] starts with, once its [options] and the number of its arguments fit it. */
    private fun command(positional: List<String>, options: Map<String, String>): Command {
        val word = positional.getOrNull(0) ?: fail("No command given")
        val command = Command.entries.firstOrNull { it.word == word } ?: fail("Unknown command '$word'")
        options.keys.firstOrNull { it !in allowed.getValue(command) }
            ?.let { fail("$it is not an option of ${command.word}") }
        if (positional.size < 2) fail("No ${argumentName(command)} given to ${command.word}")
        if (command == Command.IMPORT_MODEL && positional.size < IMPORT_ARGUMENTS) {
            fail("No model source given to import-model")
        }
        val extra = positional.drop(if (command == Command.IMPORT_MODEL) IMPORT_ARGUMENTS else 2)
        extra.firstOrNull()?.let { fail("Unexpected '$it' after the ${argumentName(command)}") }
        return command
    }

    private fun split(args: List<String>, positional: MutableList<String>, options: MutableMap<String, String>) {
        val remaining = ArrayDeque(args)
        while (remaining.isNotEmpty()) {
            val arg = remaining.removeFirst()
            when {
                !arg.startsWith("--") -> positional += arg
                arg == REPLACE -> if (options.put(REPLACE, "") != null) fail("$REPLACE is given twice")
                '=' in arg -> option(arg.substringBefore('='), arg.substringAfter('='), options)
                else -> option(arg, remaining.removeFirstOrNull() ?: fail("$arg needs a ${values[arg]}"), options)
            }
        }
    }

    private fun argumentName(command: Command) = when (command) {
        Command.INIT -> "folder"
        Command.EXPORT -> "bundle file"
        else -> "profile"
    }

    private fun importModel(
        profile: String,
        source: Path,
        options: Map<String, String>,
        project: Path,
        library: Path,
    ): Invocation {
        profileName(profile)
        val duration = options[DURATION]?.let {
            it.toIntOrNull()?.takeIf { ms -> ms >= 1 } ?: fail("$DURATION needs a whole number of ms, at least 1")
        }
        return ImportModelInvocation(
            profile,
            source,
            project,
            library,
            options[ACTION]?.also { if (!SafeName.isValid(it)) fail("'$it' is not an action name") },
            options[FACING]?.also { if (!SafeName.isValid(it)) fail("'$it' is not a facing name") },
            options[PATTERN],
            duration ?: DEFAULT_DURATION_MS,
            REPLACE in options,
        )
    }

    private fun profile(command: Command, profile: String, project: Path, library: Path): Invocation =
        ProfileInvocation(command, profileName(profile), project, library)

    private fun animate(profile: String, options: Map<String, String>, project: Path, library: Path): Invocation {
        if (CLIP in options && MODEL in options) fail("$CLIP and $MODEL cannot be used together")
        val defaults = AnimationOptions()
        val format = options[FORMAT]?.let {
            formats[it] ?: fail("$FORMAT needs one of ${formats.keys.joinToString()}, got '$it'")
        }
        val scale = options[SCALE]?.let {
            it.toIntOrNull()?.takeIf { n -> n in NearestScale.MIN_FACTOR..NearestScale.MAX_FACTOR }
                ?: fail("$SCALE needs a whole number from $scales, got '$it'")
        }
        val chosen = AnimationOptions(
            format ?: defaults.format,
            scale ?: defaults.scale,
            options[BACKGROUND]?.let(::colour),
        )
        return AnimateInvocation(profileName(profile), project, library, options[CLIP], options[MODEL], chosen)
    }

    private fun colour(text: String): Int = try {
        HexColor.parse(text)
    } catch (e: IllegalArgumentException) {
        throw UsageException("$BACKGROUND needs a colour as #rrggbb: ${e.message}", e)
    }

    private fun profileName(profile: String): String =
        profile.also { if (!SafeName.isValid(it)) fail("'$it' is not a profile name") }

    private fun library(
        options: Map<String, String>,
        environment: Map<String, String>,
        workingDirectory: Path,
        savedLibrary: () -> Path?,
    ): Path {
        val library = (options[LIBRARY] ?: environment[LIBRARY_VARIABLE]?.takeIf { it.isNotBlank() })
            ?.let { workingDirectory.resolve(it) }
            ?: savedLibrary()
            ?: fail("No library folder: pass $LIBRARY <folder>, set $LIBRARY_VARIABLE, or choose one in the app")
        return library.normalize()
    }

    private fun init(folder: String, options: Map<String, String>, workingDirectory: Path): Invocation {
        val preset = options[PRESET] ?: fail("init needs $PRESET <name>")
        val id = options[ID] ?: fail("init needs $ID <id>")
        if (!SafeName.isValid(id)) fail("'$id' is not a project id")
        return InitInvocation(workingDirectory.resolve(folder).normalize(), preset, id)
    }

    private fun export(file: String, options: Map<String, String>, workingDirectory: Path): Invocation {
        if (!file.endsWith(".${PresetBundle.EXTENSION}")) fail("'$file' does not end in .${PresetBundle.EXTENSION}")
        return ExportInvocation(workingDirectory.resolve(file).normalize(), project(options, workingDirectory))
    }

    private fun project(options: Map<String, String>, workingDirectory: Path): Path =
        workingDirectory.resolve(options[PROJECT] ?: "").normalize()

    private fun option(name: String, value: String, options: MutableMap<String, String>) {
        if (name !in values) fail("Unknown option $name")
        if (value.isBlank()) fail("$name needs a ${values[name]}")
        if (options.put(name, value) != null) fail("$name is given twice")
    }

    private fun fail(message: String): Nothing = throw UsageException(message)
}
