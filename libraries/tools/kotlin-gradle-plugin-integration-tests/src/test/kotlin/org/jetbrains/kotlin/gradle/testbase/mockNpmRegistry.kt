/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.jetbrains.kotlin.gradle.targets.js.NpmVersions
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinNpmInstallTask
import org.jetbrains.kotlin.gradle.targets.web.yarn.CommonYarnPlugin
import org.jetbrains.kotlin.gradle.testing.npm.MockNpmRegistry
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.writeText

/**
 * Makes `kotlinNpmInstall` install npm packages only from [registry], with npm or Yarn.
 *
 * The arguments are passed to npm or Yarn on its command line, so they take precedence over any `.npmrc`, `.yarnrc` and environment variable.
 * - [registry] is also the proxy for all other hosts, and rejects every proxy request to them,
 *   so a misconfigured registry, or a lockfile with URLs of another registry, fails the installation
 *   instead of silently using `registry.npmjs.org`.
 * - npm and Yarn use [cacheDir], inside the project, and ignore the user's config,
 *   so the user's `~/.npm`, `~/.npmrc`, Yarn cache and `~/.yarnrc` neither affect nor get affected by the test.
 */
fun TestProject.useMockNpmRegistry(
    registry: MockNpmRegistry,
    cacheDir: Path = projectPath.resolve("mock-npm-registry/cache"),
) {
    val dir = projectPath.resolve("mock-npm-registry").createDirectories()
    val userConfig = dir.resolve("npmrc").also { it.writeText("") }
    val npmArgs = listOf(
        "--registry=${registry.url}",
        "--cache=${cacheDir.invariantSeparatorsPathString}",
        "--userconfig=${userConfig.invariantSeparatorsPathString}",
        "--proxy=${registry.url}",
        "--https-proxy=${registry.url}",
        "--noproxy=${registry.host}",
        "--no-audit",
        "--no-fund",
        "--no-update-notifier",
    )
    // Yarn 1 silently ignores the options it does not know, for example `--cache`, so it gets its own arguments.
    val yarnArgs = listOf(
        "--registry=${registry.url}",
        "--cache-folder=${cacheDir.invariantSeparatorsPathString}",
        // Ignores every .yarnrc and .npmrc.
        "--no-default-rc",
        "--proxy=${registry.url}",
        "--https-proxy=${registry.url}",
        // Skips the check for a newer Yarn version.
        "--non-interactive",
    )

    buildScriptInjection {
        project.tasks.withType(KotlinNpmInstallTask::class.java).configureEach { task ->
            // KGP applies a Yarn plugin only when Yarn is the package manager.
            // Not `hasPlugin`, which matches only the exact plugin class, not an interface.
            val yarn = task.project.plugins.withType(CommonYarnPlugin::class.java).isNotEmpty()
            task.args.addAll(if (yarn) yarnArgs else npmArgs)
        }
    }
}

/**
 * Publishes empty stubs of the npm packages the Kotlin Gradle Plugin itself depends on,
 * for example `mocha` for running Kotlin/JS tests in Node.js,
 * with the versions of [NpmVersions].
 */
fun MockNpmRegistry.publishKgpToolingStubs() {
    NpmVersions().allDependencies.forEach { dependency ->
        publish(dependency.name, dependency.version)
    }
}
