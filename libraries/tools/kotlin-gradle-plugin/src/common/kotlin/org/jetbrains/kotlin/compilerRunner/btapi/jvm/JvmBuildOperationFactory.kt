/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi.jvm

import org.jetbrains.kotlin.buildtools.api.KotlinReleaseVersion
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain.Companion.jvm
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation.Companion.KOTLINSCRIPT_EXTENSIONS
import org.jetbrains.kotlin.compilerRunner.btapi.BuildOperationFactory
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.applyTo
import org.jetbrains.kotlin.gradle.plugin.diagnostics.ExecutionTimeDiagnostic
import java.io.File

internal class JvmBuildOperationFactory(
    private val arguments: KgpJvmCompilationArguments,
    private val kotlinScriptExtensions: List<String>,
    private val compilerVersion: KotlinReleaseVersion,
    private val reportDiagnostic: (ExecutionTimeDiagnostic) -> Unit,
) : BuildOperationFactory<JvmCompilationOperation.Builder> {
    override fun createOperation(kotlinToolchains: KotlinToolchains): JvmCompilationOperation.Builder {
        val compilationOperationBuilder = kotlinToolchains.jvm.jvmCompilationOperationBuilder(
            arguments.sources.map(File::toPath),
            arguments.destination.toPath(),
        )
        compilationOperationBuilder[KOTLINSCRIPT_EXTENSIONS] = kotlinScriptExtensions.toTypedArray()

        arguments.compilerArguments.applyTo(compilationOperationBuilder.compilerArguments, compilerVersion, reportDiagnostic)
        return compilationOperationBuilder
    }
}
