package com.roto.cli

import com.roto.core.ase.AseCodec
import com.roto.core.coverage.CoverageReader
import com.roto.core.export.AnimationExporter
import com.roto.core.export.ExportResult
import com.roto.core.export.ClipExport
import com.roto.core.export.ModelExport
import com.roto.core.model.ConfirmedRow
import com.roto.core.model.ModelImporter
import com.roto.core.model.ModelRepository
import com.roto.core.model.ModelRow
import com.roto.core.model.ModelSources
import com.roto.core.palette.HexColor
import com.roto.core.process.ProcessRunner
import com.roto.core.process.SystemProcessRunner
import com.roto.core.preset.BrokenPreset
import com.roto.core.preset.LibraryPreset
import com.roto.core.preset.PresetBundle
import com.roto.core.preset.PresetLibrary
import com.roto.core.preset.ProjectExporter
import com.roto.core.preset.ProjectScaffolder
import com.roto.core.profile.Profile
import com.roto.core.profile.ProfileFolder
import com.roto.core.profile.ProfileRepository
import com.roto.core.project.Project
import com.roto.core.project.ProjectConfigCodec
import com.roto.core.publish.ArtFrames
import com.roto.core.publish.BaseProfile
import com.roto.core.publish.Publisher
import com.roto.core.render.ProfileRenderer
import com.roto.core.review.ArtLint
import com.roto.core.review.LintContexts
import com.roto.core.seed.ClipSeeder
import com.roto.core.settings.SettingsStore
import com.roto.core.video.Ffmpeg
import java.io.IOException
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path

/**
 * The `roto` command: reads the command line, opens the project and the profile, and hands them to
 * [ProfileRenderer], [Publisher], [CoverageReader] or [ArtLint]; `init` and `export` go to [ProjectScaffolder]
 * and [ProjectExporter], `animate` to [AnimationExporter], `seed` to [ClipSeeder]. It only reports what they did — every rule
 * lives in `roto-core`.
 *
 * Exit codes: [SUCCESS], [FAILURE] when the work stopped (its reason on [err]), [USAGE] when the
 * command line made no sense.
 */
class Cli(
    private val out: PrintStream,
    private val err: PrintStream,
    private val environment: Map<String, String> = System.getenv(),
    private val workingDirectory: Path = Path.of("").toAbsolutePath(),
    private val runner: ProcessRunner = SystemProcessRunner,
    private val settings: SettingsStore = SettingsStore.default(),
) {

    /** Runs the command in [args]; returns [SUCCESS], [FAILURE] or [USAGE]. */
    fun run(args: List<String>): Int {
        if (Arguments.wantsHelp(args)) {
            out.println(Arguments.usage)
            return SUCCESS
        }
        return try {
            val invocation = try {
                Arguments.parse(args, environment, workingDirectory) { settings.library() }
            } catch (e: UsageException) {
                err.println("roto: ${e.message}")
                err.println()
                err.println(Arguments.usage)
                return USAGE
            }
            execute(invocation)
        } catch (e: NoSuchFileException) {
            err.println("roto: no such file: ${e.file}")
            FAILURE
        } catch (e: IOException) {
            err.println("roto: ${e.message}")
            FAILURE
        }
    }

    private fun execute(invocation: Invocation): Int {
        when (invocation) {
            is ProfileInvocation -> return runProfile(invocation)
            is InitInvocation -> init(invocation)
            is ExportInvocation -> export(invocation)
            is ImportModelInvocation -> importModel(invocation)
            is AnimateInvocation -> return animate(invocation)
            is SeedInvocation -> seed(invocation)
        }
        return SUCCESS
    }

    private fun openProject(folder: Path): Project {
        if (!Files.isRegularFile(folder.resolve(ProjectConfigCodec.fileName))) {
            throw IOException("$folder holds no ${ProjectConfigCodec.fileName}; pass --project <folder>")
        }
        return Project.open(folder)
    }

    private fun init(invocation: InitInvocation) {
        val entry = PresetLibrary.standard(settings.configFolder).list().firstOrNull { it.id == invocation.preset }
        val preset = when (entry) {
            is LibraryPreset -> entry.preset
            is BrokenPreset -> throw IOException("Preset '${entry.id}' cannot be read: ${entry.message}")
            null -> throw IOException("No preset '${invocation.preset}'")
        }
        val project = ProjectScaffolder.scaffold(preset, invocation.id, invocation.folder)
        out.println("Created project ${project.config.id} in ${project.root}")
    }

    private fun export(invocation: ExportInvocation) {
        val project = openProject(invocation.project)
        val name = invocation.file.fileName.toString().removeSuffix(".${PresetBundle.EXTENSION}")
        PresetBundle.write(ProjectExporter.export(project, name, ""), invocation.file)
        out.println("Exported $name to ${invocation.file}")
    }

    private fun importModel(invocation: ImportModelInvocation) {
        val project = openProject(invocation.project)
        val repository = repository(project, invocation.library, invocation.profile)
        val source = ModelSources.open(invocation.source, project.config, invocation.durationMs, invocation.pattern)
        val rows = source.rows().map {
            val action = invocation.action ?: needed(it.action, "action", it)
            ConfirmedRow(it, action, invocation.facing ?: needed(it.facing, "facing", it))
        }
        val keys = ModelImporter(repository.folder(invocation.profile), project.config)
            .import(source, rows, invocation.source.fileName.toString(), invocation.replace)
        keys.forEach { out.println("Imported model $it") }
    }

    private fun needed(guess: String?, what: String, row: ModelRow): String =
        guess ?: throw IOException("Cannot tell the $what of '${row.id}'; pass --$what")

    private fun runProfile(invocation: ProfileInvocation): Int {
        val project = openProject(invocation.project)
        val repository = repository(project, invocation.library, invocation.profile)
        val profile = repository.load(invocation.profile)
        val folder = repository.folder(invocation.profile)
        // Only publish and status read a variant's base, so a missing base cannot stop the other commands.
        val base by lazy { base(repository, profile) }
        when (invocation.command) {
            Command.PUBLISH -> {
                val notices = mutableListOf<Publisher.Notice>()
                val report = try {
                    Publisher(project, repository, runner)
                        .publish(invocation.profile, profile, folder, base = base, onNotice = notices::add)
                        .also { done -> done.files.forEach { out.println("Published $it") } }
                } finally {
                    notices.forEach { out.println(describe(it)) }
                }
                report.hook?.let { hook ->
                    out.print(hook.stdout.toString(Charsets.UTF_8))
                    if (hook.stderr.isNotBlank()) err.print(hook.stderr)
                }
            }
            Command.STATUS -> {
                val matrix = CoverageReader(project, invocation.profile, profile, folder, base).read()
                out.println(StatusFormatter.format(matrix))
            }
            Command.CHECK -> return check(project, profile, folder)
            else -> render(project, profile, folder)
        }
        return SUCCESS
    }

    /** Renders every clip; what was written, and its notes, are printed even when a later clip fails. */
    private fun render(project: Project, profile: Profile, folder: ProfileFolder) {
        val written = mutableListOf<ProfileRenderer.ClipRendered>()
        try {
            ProfileRenderer(project, Ffmpeg(runner)).render(profile, folder, onClipDone = written::add)
        } finally {
            written.forEach { out.println("Rendered ${it.file}") }
            written.flatMap { it.notes }.forEach { out.println("Note: $it") }
        }
    }

    private fun describe(notice: Publisher.Notice): String = when (notice) {
        is Publisher.Notice.Skipped ->
            "Skipped ${notice.clips.size} unfinished base clips: ${notice.clips.joinToString()}"
        is Publisher.Notice.Unpublished ->
            "Warning: finished but never published, so not in the engine files: ${notice.facings.joinToString()}"
    }

    private fun seed(invocation: SeedInvocation) {
        val project = openProject(invocation.project)
        val repository = repository(project, invocation.library, invocation.profile)
        val profile = repository.load(invocation.profile)
        val folder = repository.folder(invocation.profile)
        val seeder = ClipSeeder(project)
        seeder.clips(profile, folder, invocation.clip).forEach { clip ->
            seeder.seed(profile, folder, clip).lines.forEach(out::println)
        }
    }

    /** The profiles of [project] in [library], which must hold [profile]. */
    private fun repository(project: Project, library: Path, profile: String): ProfileRepository {
        val repository = ProfileRepository(library, project.config.id)
        if (!repository.exists(profile)) throw IOException("No profile '$profile' in ${repository.projectFolder}")
        return repository
    }

    /** The profile [profile] recolours, or null when it is not a variant. */
    private fun base(repository: ProfileRepository, profile: Profile): BaseProfile? =
        profile.variant?.let { BaseProfile(repository.load(it.base), repository.folder(it.base)) }

    /**
     * Exports the clip asked for, or every filmed one that has a handoff; [FAILURE] when nothing was
     * exported or a clip cannot be exported as asked.
     */
    private fun animate(invocation: AnimateInvocation): Int {
        val project = openProject(invocation.project)
        val repository = repository(project, invocation.library, invocation.profile)
        val profile = repository.load(invocation.profile)
        val exporter = AnimationExporter(project, runner)
        return try {
            val folder = repository.folder(invocation.profile)
            val filmed = exporter.filmed(invocation.profile, profile, folder, base(repository, profile))
            val name = invocation.clip
            val model = invocation.model
            if (model != null) {
                report(exporter.export(ModelExport(folder, model), invocation.options), noteMapping = true)
                SUCCESS
            } else if (name == null) {
                animateRendered(exporter, filmed, invocation)
            } else {
                // A clip asked for by name is not skipped: the exporter says why it cannot be exported.
                val source = exporter.named(name, filmed) ?: throw IOException(
                    "No clip '$name' in ${invocation.profile}: name a filmed clip, " +
                        "or the mirrored facing of a clip that opted in to mirroring",
                )
                report(exporter.export(source, invocation.options), noteMapping = true)
                SUCCESS
            }
        } catch (e: IllegalArgumentException) {
            err.println("roto: ${e.message}")
            FAILURE
        }
    }

    /** Exports every one of [filmed] that has a handoff, naming those it skips; [FAILURE] when none has. */
    private fun animateRendered(
        exporter: AnimationExporter,
        filmed: List<ClipExport>,
        invocation: AnimateInvocation,
    ): Int {
        var exported = 0
        filmed.forEach { source ->
            val missing = exporter.missing(source)
            if (missing == null) {
                report(exporter.export(source, invocation.options), noteMapping = exported == 0)
                exported++
            } else {
                out.println("Skipped: $missing")
            }
        }
        if (exported > 0) return SUCCESS
        err.println("roto: Nothing to export: ${invocation.profile} has no rendered clip")
        return FAILURE
    }

    /** Prints what one export wrote; every export of a run maps its background alike, so [noteMapping] once. */
    private fun report(result: ExportResult, noteMapping: Boolean) {
        result.mappedBackground?.takeIf { noteMapping }?.let {
            val requested = HexColor.format(it.requested)
            out.println("Note: background $requested is not in the palette; used ${HexColor.format(it.used)}")
        }
        out.println("Exported ${result.file}")
        if (result.painted < result.total) {
            out.println("Note: a draft: ${result.painted} of ${result.total} frames painted; the rest show the draft")
        }
    }

    /** Lints every clip that has a handoff, without writing anything; [FAILURE] when anything is found. */
    private fun check(project: Project, profile: Profile, folder: ProfileFolder): Int {
        val models = ModelRepository(folder)
        val checks = profile.clips.filter { Files.exists(folder.handoffFile(it)) }.map { clip ->
            try {
                val sprite = AseCodec.read(folder.handoffFile(clip))
                val frames = ArtFrames.readPartial(sprite, clip.id)
                val context = LintContexts.of(project, clip, models, sprite.frames.map { it.durationMs })
                ClipCheck.Checked(clip.id, ArtLint.run(frames, context))
            } catch (e: IOException) {
                ClipCheck.Unreadable(clip.id, e.message ?: "The handoff of ${clip.id} cannot be read")
            } catch (e: IllegalArgumentException) {
                ClipCheck.Unreadable(clip.id, e.message ?: "The handoff of ${clip.id} cannot be read")
            }
        }
        out.println(LintFormatter.format(checks))
        return if (LintFormatter.hasFindings(checks)) FAILURE else SUCCESS
    }

    /** Exit codes. */
    companion object {

        /** The work finished. */
        const val SUCCESS = 0
        /** The work stopped; the reason is on the error stream. */
        const val FAILURE = 1
        /** The command line could not be understood. */
        const val USAGE = 2
    }
}
