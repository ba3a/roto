package com.roto.core.export

import com.roto.core.project.OutputFormat
import com.roto.core.project.Project
import java.io.IOException
import java.nio.file.Path

/** Writes the files of one kind of `formats` entry. */
interface FormatWriter {

    /** The extensions of the files one group gets, without a dot. */
    val extensions: List<String>

    /** Writes [group] into [files], one for each of [extensions] and in their order. */
    fun write(group: AnimationGroup, files: List<Path>)
}

/** The files a project's `formats` ask for beside its published frames. */
class EngineFiles(private val project: Project, private val animations: PublishedAnimations) {

    /**
     * What was written.
     *
     * @property files the files, in `formats` order
     * @property unpublished the finished facings they lack, as those were never published
     */
    class Result(val files: List<Path>, val unpublished: List<PublishedFacing>)

    private class Job(val writer: FormatWriter, val group: AnimationGroup, val files: List<Path>)

    /**
     * Rebuilds the files of every group that holds any of [published], whose frames and manifests are
     * [publishedFiles]. Nothing is written when a file would replace a published frame, a manifest or
     * another of these files: that is an [IOException].
     */
    fun write(published: List<PublishedFacing>, publishedFiles: List<Path>): Result {
        val taken = publishedFiles.toMutableSet()
        val unpublished = mutableListOf<PublishedFacing>()
        val jobs = project.config.formats.flatMap { format ->
            val collected = animations.collect(format.path, published)
            unpublished += collected.unpublished
            taken += collected.manifests
            collected.groups.map { job(format, it) }
        }
        jobs.forEach { job -> job.group.animations.forEach { taken += it.files(project) } }
        jobs.flatMap { it.files }.forEach { file ->
            if (!taken.add(file)) {
                throw IOException("the format file $file would replace a published file or another format file")
            }
        }
        jobs.forEach { it.writer.write(it.group, it.files) }
        return Result(jobs.flatMap { it.files }, unpublished.distinct())
    }

    private fun job(format: OutputFormat, group: AnimationGroup): Job {
        val writer = when (format) {
            is OutputFormat.Sheet -> SheetWriter(project, format)
            is OutputFormat.GodotFrames -> GodotWriter(format)
        }
        val of = group.member
        val files = writer.extensions.map { project.formatFile(format, of.profile, of.action, of.facing, it) }
        return Job(writer, group, files)
    }
}
