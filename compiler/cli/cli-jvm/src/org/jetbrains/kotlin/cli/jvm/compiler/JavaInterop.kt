/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import org.jetbrains.kotlin.cli.common.CLIConfigurationKeys
import org.jetbrains.kotlin.cli.common.CliPsiSupport
import org.jetbrains.kotlin.cli.jvm.config.JavaSourceRoot
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.useJavaDirect
import org.jetbrains.kotlin.fir.session.FirJavaInterop
import org.jetbrains.kotlin.java.direct.JavaSourceRootEntry
import org.jetbrains.kotlin.jvm.environment.JvmCompilationEnvironment
import org.jetbrains.kotlin.java.direct.createJavaDirectJavaInterop
import org.jetbrains.kotlin.load.java.structure.impl.classFiles.BinaryJavaClassCache
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.util.PerformanceManager

/**
 * The Java view of a compilation: java-direct over [classpathEnvironment], or the PSI Java view of [projectEnvironment] otherwise.
 */
fun javaInterop(
    configuration: CompilerConfiguration,
    classpathEnvironment: JvmClasspathEnvironment,
    projectEnvironment: VfsBasedProjectEnvironment?,
    withJavaSources: Boolean = true,
    perfManager: PerformanceManager? = null,
): FirJavaInterop =
    if (configuration.useJavaDirect) {
        createJavaDirectJavaInterop(
            if (withJavaSources) configuration.javaSourceRootEntries() else emptyList(),
            BinaryJavaClassCache(classpathEnvironment.binaryClassFileIndex),
            classpathEnvironment.javaModuleFinder,
            perfManager,
        )
    } else {
        CliPsiSupport.instance.createPsiJavaInterop(
            checkNotNull(projectEnvironment) { "The PSI Java view (-Xjava-direct=false) needs a project environment" },
            withJavaSources,
        )
    }

fun VfsBasedProjectEnvironment.javaInterop(
    configuration: CompilerConfiguration,
    withJavaSources: Boolean = true,
    perfManager: PerformanceManager? = null,
): FirJavaInterop {
    if (!configuration.useJavaDirect) return CliPsiSupport.instance.createPsiJavaInterop(this, withJavaSources)
    val classpath = checkNotNull(classpathEnvironment) { "The project environment has no JvmClasspathEnvironment" }
    return javaInterop(configuration, classpath, this, withJavaSources, perfManager)
}

fun JvmCompilationEnvironment.javaInterop(
    configuration: CompilerConfiguration,
    withJavaSources: Boolean = true,
    perfManager: PerformanceManager? = null,
): FirJavaInterop = when (this) {
    is VfsBasedProjectEnvironment -> this.javaInterop(configuration, withJavaSources, perfManager)
    is JvmClasspathEnvironment -> javaInterop(configuration, this, projectEnvironment = null, withJavaSources, perfManager)
    else -> error("No Java view for ${this::class.java.name}")
}

private fun CompilerConfiguration.javaSourceRootEntries(): List<JavaSourceRootEntry> =
    getList(CLIConfigurationKeys.CONTENT_ROOTS)
        .filterIsInstance<JavaSourceRoot>()
        // An empty root would resolve to the working directory as a Path, while `File("").isDirectory` is false before JDK 25
        // (see JDK-8024695); skip it, as before
        .filter { it.file.path.isNotEmpty() }
        .map { root ->
            val prefix = root.packagePrefix?.takeIf { it.isNotEmpty() }?.let(::FqName) ?: FqName.ROOT
            JavaSourceRootEntry(root.file.toPath(), prefix)
        }
