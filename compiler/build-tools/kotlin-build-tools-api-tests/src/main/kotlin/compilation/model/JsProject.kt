/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation.model

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.UnsupportedToolchainException
import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.CompilerExecutionStrategyConfiguration
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.util.currentKotlinJsStdlibKlibLocation
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.nio.file.Path

class JsProject(
    kotlinToolchain: KotlinToolchains,
    defaultStrategyConfig: ExecutionPolicy,
    projectDirectory: Path,
    val useRichDtsGenerator: Boolean = false,
    val icMode: KlibIcMode = KlibIcMode.HISTORY,
) : AbstractProject<JsKlibCompilationOperation, JsKlibCompilationOperation.Builder, BaseIncrementalCompilationConfiguration.Builder>(
    kotlinToolchain,
    defaultStrategyConfig,
    projectDirectory,
) {
    private val registeredModules = mutableSetOf<JsModule>()

    override fun module(
        moduleName: String,
        dependencies: List<Dependency>,
        snapshotConfig: SnapshotConfig,
        stdlibClasspath: List<Path>?,
        compileJavaSources: Boolean,
        moduleCompilationConfigAction: (JsKlibCompilationOperation.Builder) -> Unit,
    ): JsModule {
        require(!compileJavaSources) { "Compiling Java sources is not supported for Kotlin/JS modules" }
        val moduleDirectory = projectDirectory.resolve(moduleName)
        val sanitizedModuleName = moduleName.replace(invalidModuleNameCharactersRegex, "_")
        val module = JsModule(
            kotlinToolchain = kotlinToolchain,
            buildSession = kotlinBuild,
            project = this,
            moduleName = sanitizedModuleName,
            moduleDirectory = moduleDirectory,
            dependencies = dependencies,
            defaultStrategyConfig = defaultStrategyConfig,
            moduleCompilationConfigAction = moduleCompilationConfigAction,
            stdlibKlibLocation = stdlibClasspath ?: listOf(
                currentKotlinJsStdlibKlibLocation
            ),
            registeredModules = registeredModules,
            useRichDtsGenerator = useRichDtsGenerator,
            icMode = icMode,
            snapshotConfig = snapshotConfig,
        )
        registeredModules.add(module)
        initModule(module, moduleName)
        return module
    }
}

fun BaseCompilationTest.jsProject(kotlinToolchain: KotlinToolchains, strategyConfig: ExecutionPolicy, action: JsProject.() -> Unit) {
    jsProject(kotlinToolchain, strategyConfig, useRichDtsGenerator = false, action = action)
}

fun BaseCompilationTest.jsProject(
    kotlinToolchain: KotlinToolchains,
    strategyConfig: ExecutionPolicy,
    useRichDtsGenerator: Boolean = false,
    icMode: KlibIcMode = KlibIcMode.HISTORY,
    action: JsProject.() -> Unit,
) {
    kotlinToolchain.assumeJsIsSupported()
    JsProject(kotlinToolchain, strategyConfig, getWorkingDirectoryForPolicy(strategyConfig), useRichDtsGenerator, icMode).use { project ->
        project.action()
    }
}

fun BaseCompilationTest.jsProject(executionStrategy: CompilerExecutionStrategyConfiguration, action: JsProject.() -> Unit) {
    jsProject(executionStrategy.first, executionStrategy.second, useRichDtsGenerator = false, action = action)
}

fun BaseCompilationTest.jsProject(
    executionStrategy: CompilerExecutionStrategyConfiguration,
    useRichDtsGenerator: Boolean = false,
    icMode: KlibIcMode = KlibIcMode.HISTORY,
    action: JsProject.() -> Unit,
) {
    jsProject(executionStrategy.first, executionStrategy.second, useRichDtsGenerator, icMode, action)
}

fun KotlinToolchains.assumeJsIsSupported() {
    try {
        js
    } catch (_: UnsupportedToolchainException) {
        assumeTrue(false) { "Kotlin/JS is not supported on this version" }
    }
}

fun KotlinToolchains.assumeJsDtsGenerationIsSupported() {
    assumeTrue(KotlinToolingVersion(getCompilerVersion()) > KotlinToolingVersion(2, 5, 0, "Beta1")) {
        "JsDtsGenerationOperation is not supported on Kotlin versions up to 2.5.0-Beta1"
    }
}
