/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain

import org.gradle.api.file.ArchiveOperations
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.logging.Logger
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.BuildPlatform
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsVersion
import org.jetbrains.kotlin.gradle.targets.native.internal.KotlinInterprocessDirectoryLock
import org.jetbrains.kotlin.konan.util.DependencyDownloader
import java.io.File
import java.io.IOException
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Installs Node.js distributions into a shared, machine-wide location.
 *
 * An installation is identified by the requested version and platform, so the very same distribution is
 * reused by all requests in a build, and by all independent Gradle builds on the machine.
 *
 * Installing is safe against concurrent requests, both from the same build and from other processes:
 * the target installation is guarded by a file-based lock, the distribution is unpacked into a temporary
 * directory, and only then atomically renamed to the final location. An existing directory that is not a
 * complete installation is never removed or overwritten: installing into it fails instead.
 */
@OptIn(ExperimentalNodeJsToolchainDsl::class)
internal class NodeJsDistributionInstaller(
    private val fs: FileSystemOperations,
    private val archiveOperations: ArchiveOperations,
    private val logger: Logger,
) {

    /**
     * Returns the directory with the installed [version] of Node.js for [platform], installing it if needed.
     *
     * @param installationsDir the directory containing all Node.js installations.
     * @param downloadBaseUrl the base URL of the Node.js distributions.
     * @param offline whether downloading is forbidden.
     */
    fun install(
        installationsDir: File,
        version: NodeJsVersion,
        platform: BuildPlatform,
        downloadBaseUrl: String,
        offline: Boolean,
    ): File {
        val distributionId = nodeJsDistributionName(version, platform)
        val distributionPath = installationsDir.resolve(distributionId)

        if (isCompleteInstallation(distributionPath, platform)) return distributionPath

        if (offline) {
            throw IOException(
                "Node.js ${version.normalized} for $platform is not installed in '$installationsDir', " +
                        "and the build is running in offline mode, so it cannot be downloaded.\n" +
                        "Either run the build without '--offline', or point the Node.js toolchain " +
                        "at a pre-installed Node.js distribution."
            )
        }

        // The lock is taken beside the target directory, so that installations of different distributions
        // do not block each other.
        val lockDir = installationsDir.resolve(".$distributionId.lock")
        KotlinInterprocessDirectoryLock(lockDir, logInfo = { logger.info(it) }).withLock {
            // Another process may have completed the installation while the lock was being acquired.
            if (isCompleteInstallation(distributionPath, platform)) return@withLock

            // The directory exists, but is not a complete installation. It is not removed, as it may contain
            // files that are not ours, so moving the fresh installation into place fails below.
            if (distributionPath.exists()) {
                logger.info("'$distributionPath' exists, but is not a complete Node.js installation")
            }

            val tempDir = File("${distributionPath.path}$TEMP_DIR_SUFFIX")

            try {
                val archive = tempDir.resolve("$distributionId.${nodeJsArchiveExtension(platform)}")
                download(version, platform, downloadBaseUrl, archive)

                archiveOperations.extractNodeJs(fs, archive, tempDir)

                val unpacked = tempDir.resolve(distributionId)
                check(unpacked.isDirectory) {
                    "The Node.js distribution archive '${archive.name}' does not contain the expected " +
                            "'$distributionId' directory"
                }
                setUpNodeJs(logger, archive, unpacked, platform.isWindows, nodeJsExecutableFile(unpacked, platform))

                installationsDir.mkdirs()
                try {
                    Files.move(unpacked.toPath(), distributionPath.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                } catch (e: Exception) {
                    throw IllegalStateException("The Node.js cannot be installed in the '$distributionPath' directory", e)
                }
            } finally {
                tempDir.deleteRecursively()
            }

            logger.info("Installed Node.js $version for $platform into '$distributionPath'")
        }

        return distributionPath
    }

    private fun isCompleteInstallation(installationDir: File, platform: BuildPlatform): Boolean =
        installationDir.isDirectory && nodeJsExecutableFile(installationDir, platform).isFile

    private fun download(
        version: NodeJsVersion,
        platform: BuildPlatform,
        downloadBaseUrl: String,
        target: File,
    ) {
        val versionUrl = "${downloadBaseUrl.trimEnd('/')}/v${version.normalized}"
        val archiveUrl = "$versionUrl/${target.name}"

        logger.lifecycle("Downloading Node.js $version for $platform from $archiveUrl")
        target.parentFile.mkdirs()
        // A dedicated downloader per download, so that downloads of different distributions can run in parallel.
        val downloader = DependencyDownloader(
            maxAttempts = DOWNLOAD_ATTEMPTS,
            progressCallback = { _, _, _ -> },
            log = { logger.info(it) },
        )
        try {
            downloader.use { it.download(URL(archiveUrl), target, DependencyDownloader.ReplacingMode.REPLACE) }
        } catch (e: IOException) {
            throw IOException("Cannot download Node.js ${version.normalized} for $platform from $archiveUrl", e)
        }
    }

    private companion object {
        private const val TEMP_DIR_SUFFIX = ".tmp"
        private const val DOWNLOAD_ATTEMPTS = 3
    }
}
