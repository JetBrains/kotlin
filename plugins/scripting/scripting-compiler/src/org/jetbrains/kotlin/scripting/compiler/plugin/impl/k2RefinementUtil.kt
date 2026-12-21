/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.compiler.plugin.impl

import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.syntax.parseTreeKind
import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.isIdentifiedByContent
import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.uniqueLocationId
import org.jetbrains.kotlin.scripting.resolve.InvalidScriptResolverAnnotation
import org.jetbrains.kotlin.scripting.resolve.resolvedImportScripts
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.*
import kotlin.script.experimental.impl.refineOnAnnotationsWithLazyDataCollection
import kotlin.script.experimental.jvm.baseClassLoader
import kotlin.script.experimental.jvm.defaultJvmScriptingHostConfiguration
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvm.updateClasspath
import kotlin.script.experimental.jvm.util.toClassPathOrEmpty

/**
 * [explicit] is the host's actual configuration, so it wins over the one from [configuration],
 * except for the keys describing where the definition's classes are loaded from.
 */
internal fun effectiveHostConfiguration(
    explicit: ScriptingHostConfiguration,
    configuration: ScriptCompilationConfiguration,
): ScriptingHostConfiguration {
    val fromConfiguration = configuration[ScriptCompilationConfiguration.hostConfiguration]
        ?: return explicit.withDefaultsFrom(defaultJvmScriptingHostConfiguration)
    return explicit.withDefaultsFrom(fromConfiguration).with {
        fromConfiguration.getNoDefault(ScriptingHostConfiguration.configurationDependencies)?.let { configurationDependencies(it) }
        fromConfiguration.getNoDefault(ScriptingHostConfiguration.jvm.baseClassLoader)?.let { jvm.baseClassLoader(it) }
        fromConfiguration.getNoDefault(ScriptingHostConfiguration.getScriptingClass)?.let { getScriptingClass(it) }
    }
}

/**
 * Provides the session in which the file annotations of the script are resolved, see [collectAndResolveScriptAnnotationsViaFir].
 * It is the place where the Analysis API is expected to supply its own session (KT-89684).
 */
internal typealias AnnotationResolutionSessionProvider = (SourceCode, ScriptCompilationConfiguration) -> FirSession

/**
 * Converts the script to FIR via the parse tree the [session] is created for: PSI (the script source must be PSI-based then)
 * or a non-PSI one, see [convertScriptToFir].
 */
internal fun SourceCode.convertToFirViaSessionParseTree(session: FirSession, diagnosticsReporter: BaseDiagnosticsCollector): FirFile =
    if (session.parseTreeKind is PsiParseTreeKind) {
        convertToFirViaPsi(session, diagnosticsReporter)
    } else {
        convertScriptToFir(session, diagnosticsReporter)
    }

/**
 * Runs all refinement stages; the annotations are resolved in the session from [getAnnotationSession]. The accepted annotations that
 * cannot be constructed are passed to the refinement handlers as [InvalidScriptResolverAnnotation]s. If the refinement succeeds
 * nevertheless, they are reported as errors in the [failOnInvalidAnnotations] (compiler) mode, and as warnings otherwise (IDE).
 */
internal fun ScriptCompilationConfiguration.refineAllWithFirAnnotationSession(
    script: SourceCode,
    hostConfiguration: ScriptingHostConfiguration,
    getAnnotationSession: AnnotationResolutionSessionProvider,
    convertToFir: SourceCode.(FirSession, BaseDiagnosticsCollector) -> FirFile = SourceCode::convertToFirViaSessionParseTree,
    failOnInvalidAnnotations: Boolean = true,
): ResultWithDiagnostics<ScriptCompilationConfiguration> {
    val invalidAnnotations = mutableListOf<ScriptSourceAnnotation<*>>()
    val effectiveHostConfig = effectiveHostConfiguration(hostConfiguration, this)
    val result = with {
        this@with.hostConfiguration(effectiveHostConfig)
        updateClasspath(effectiveHostConfig[ScriptingHostConfiguration.configurationDependencies]?.toClassPathOrEmpty())
    }
        .refineBeforeParsing(script)
        .onSuccess {
            it.refineOnAnnotationsWithLazyDataCollection(script) {
                collectAndResolveScriptAnnotationsViaFir(
                    script, it, hostConfiguration, getAnnotationSession, convertToFir, reportInvalidAnnotations = false
                ).also { collected ->
                    invalidAnnotations += collected.valueOrNull()?.get(ScriptCollectedData.collectedAnnotations).orEmpty()
                        .filter { annotation -> annotation.annotation is InvalidScriptResolverAnnotation }
                }
            }
        }.onSuccess {
            it.refineBeforeCompiling(script)
        }.onSuccess {
            it.withResolvedImportScripts(script)
        }
    if (invalidAnnotations.isEmpty()) return result
    val failCompilation = failOnInvalidAnnotations && result is ResultWithDiagnostics.Success
    val invalidAnnotationDiagnostics = invalidAnnotations.map {
        ScriptDiagnostic(
            ScriptDiagnostic.unspecifiedError,
            (it.annotation as InvalidScriptResolverAnnotation).diagnosticMessage(),
            if (failCompilation) ScriptDiagnostic.Severity.ERROR else ScriptDiagnostic.Severity.WARNING,
            it.location?.codeLocationId ?: script.locationId,
            it.location?.locationInText,
        )
    }
    return when (result) {
        is ResultWithDiagnostics.Success -> if (failCompilation) {
            ResultWithDiagnostics.Failure(*(result.reports + invalidAnnotationDiagnostics).toTypedArray())
        } else {
            ResultWithDiagnostics.Success(result.value, result.reports + invalidAnnotationDiagnostics)
        }
        is ResultWithDiagnostics.Failure -> ResultWithDiagnostics.Failure(*(result.reports + invalidAnnotationDiagnostics).toTypedArray())
    }
}

internal fun ScriptCompilationConfiguration.withResolvedImportScripts(
    script: SourceCode,
): ResultWithDiagnostics<ScriptCompilationConfiguration> {
    val resolvedScripts = this[ScriptCompilationConfiguration.importScripts]?.map { imported ->
        // other file-based sources (virtual files, PSI) are supplied by the host and may have no copy on the local disk
        if (imported is FileScriptSource && !imported.file.exists())
            return makeFailureResult("Imported source file not found: ${imported.file}".asErrorDiagnostics(path = script.locationId))
        when (imported) {
            is FileScriptSource -> {
                val absoluteFile = imported.file.normalize().absoluteFile
                if (imported.file == absoluteFile) imported else FileScriptSource(absoluteFile)
            }
            // the compiled imports are found again by their location, so a source without a reliable one gets its content-based id
            // an unnamed one gets the name from that id as well, since the script class name is derived from the name
            else -> if (imported.isIdentifiedByContent) {
                val id = imported.uniqueLocationId()
                StringScriptSource(imported.text, imported.name ?: "import_${id.removePrefix("$")}.kts", id)
            } else imported
        }
    }?.distinctBy { it.uniqueLocationId() } // a script imported several times is compiled and passed to the importing script once
    return if (resolvedScripts.isNullOrEmpty()) asSuccess()
    else with { resolvedImportScripts(resolvedScripts) }.asSuccess()
}
