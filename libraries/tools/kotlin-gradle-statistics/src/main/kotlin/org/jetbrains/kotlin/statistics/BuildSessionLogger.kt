/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.statistics

import org.jetbrains.kotlin.statistics.fileloggers.MetricsContainer
import org.jetbrains.kotlin.statistics.metrics.*
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.nio.file.Files
import java.util.UUID

class BuildSessionLogger(
    private val statisticsFolder: File,
    private val maxProfileFiles: Int = DEFAULT_MAX_PROFILE_FILES,
    private val maxFileAge: Long = DEFAULT_MAX_FILE_AGE,
    forceValuesValidation: Boolean = false,
) : StatisticsValuesConsumer {

    companion object {
        const val FUS_KOTLIN_FILE_NAME_SUFFIX = ".kotlin-profile"
        private const val FILE_NAME_BUILD_ID_PREFIX_SEPARATOR = "-"
        const val STATISTICS_FOLDER_NAME = "kotlin-profile"
        val STATISTICS_FILE_NAME_PATTERN = "[\\w-]*$FUS_KOTLIN_FILE_NAME_SUFFIX".toRegex()

        private const val DEFAULT_MAX_PROFILE_FILES = 1_000
        private const val DEFAULT_MAX_FILE_AGE = 30 * 24 * 3600 * 1000L //30 days

        fun listProfileFiles(statisticsFolder: File): List<File> =
            listProfileFilesWithLastModified(statisticsFolder).map { it.first }

        // Each timestamp is read once: a comparator that calls lastModified() reads it from the file system on every comparison.
        private fun listProfileFilesWithLastModified(statisticsFolder: File): List<Pair<File, Long>> {
            if (!statisticsFolder.isDirectory) return emptyList()
            return Files.newDirectoryStream(statisticsFolder.toPath()).use { dirStream ->
                dirStream.map { it.toFile() }
                    .filter { it.name.matches(STATISTICS_FILE_NAME_PATTERN) }
                    .filter { it.isFile }
                    .map { it to it.lastModified() }
                    .sortedBy { it.second }
            }
        }
    }

    init {
        statisticsFolder.mkdirs()
    }

    private var buildSession: BuildSession? = null

    //New FUS file should use comma (,) as a separator, but for old FUS files a semicolon (;) is used
    private val metricsContainer = MetricsContainer.createMetricsContainerForV2KotlinProfileFile(forceValuesValidation)

    @Synchronized
    fun startBuildSession(buildUid: String) {
        buildSession = BuildSession(buildUid)
    }

    @Synchronized
    fun isBuildSessionStarted() = buildSession != null

    @Synchronized
    fun getActiveBuildId() = buildSession?.buildUid

    /**
     * Initializes a new build report file
     * The following contracts are implemented:
     * - each file contains metrics for one build
     * - any other process can add metrics to the file during build
     * - files with age (current time - last modified) more than maxFileAge should be deleted (if we trust lastModified returned by FS)
     */
    private fun storeMetricsIntoFile(buildId: String) {
        try {
            val file = statisticsFolder.resolve(
                getActiveBuildId() + FILE_NAME_BUILD_ID_PREFIX_SEPARATOR + UUID.randomUUID().toString() + FUS_KOTLIN_FILE_NAME_SUFFIX
            )
            FileWriter(file).buffered().use { writer ->
                writer.write("Build: $buildId")
                metricsContainer.flush(writer)
            }
        } catch (_: IOException) {
            //ignore io exception
        }
    }

    private fun clearOldFiles() {
        // Get list of existing files. Try to create folder if possible, return from function if failed to create folder
        val fileCandidates = listProfileFilesWithLastModified(statisticsFolder)

        for ((index, candidate) in fileCandidates.withIndex()) {
            val (file, lastModified) = candidate
            val toDelete = if (index < fileCandidates.size - maxProfileFiles)
                true
            else {
                // Another process can add metrics to a file after the listing, so the timestamp is read again before a deletion for age.
                isOlderThanMaxFileAge(lastModified) && isOlderThanMaxFileAge(file.lastModified())
            }
            if (toDelete) {
                file.delete()
            }
        }
    }

    private fun isOlderThanMaxFileAge(lastModified: Long) =
        (lastModified > 0) && (System.currentTimeMillis() - maxFileAge > lastModified)

    @Synchronized
    fun finishBuildSession() {
        buildSession?.also {
            storeMetricsIntoFile(it.buildUid)
        }
        buildSession = null
        clearOldFiles()
    }

    override fun report(metric: BooleanMetrics, value: Boolean, subprojectName: String?, weight: Long?) =
        metricsContainer.report(metric, value, subprojectName, weight)

    override fun report(metric: NumericalMetrics, value: Long, subprojectName: String?, weight: Long?) =
        metricsContainer.report(metric, value, subprojectName, weight)

    override fun report(metric: StringMetrics, value: String, subprojectName: String?, weight: Long?) =
        metricsContainer.report(metric, value, subprojectName, weight)

    override fun report(metric: StringListMetrics, value: List<String>, subprojectName: String?, weight: Long?) =
        metricsContainer.report(metric, value, subprojectName, weight)

}
