/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.compiler.plugin.impl

import org.jetbrains.kotlin.*
import org.jetbrains.kotlin.backend.jvm.JvmIrCodegenFactory
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.scripting.compiler.plugin.dependencies.ScriptsCompilationDependencies
import org.jetbrains.kotlin.scripting.compiler.plugin.irLowerings.ScriptResultFieldData
import org.jetbrains.kotlin.scripting.resolve.ScriptSourceWithKtSourceFile
import org.jetbrains.kotlin.scripting.resolve.VirtualFileScriptSource
import java.util.*
import java.util.concurrent.atomic.AtomicReference
import kotlin.script.experimental.api.*
import kotlin.script.experimental.host.FileScriptSource
import kotlin.script.experimental.jvm.impl.KJvmCompiledScript

internal fun makeCompiledModule(backendOutput: JvmIrCodegenFactory.BackendOutput) =
    KJvmCompiledModuleInMemoryImpl(
        backendOutput.classFileFactory.asList()
            .associateTo(sortedMapOf<String, ByteArray>()) { it.relativePath to it.asByteArray() }
    )

fun closeOnFinalization(closeable: AutoCloseable): AutoCloseable = FinalizingCloseableHolder(closeable)

private class FinalizingCloseableHolder(closeable: AutoCloseable) : AutoCloseable {
    private val closeableRef = AtomicReference<AutoCloseable?>(closeable)

    override fun close() {
        closeableRef.getAndSet(null)?.close()
    }

    protected fun finalize() {
        try {
            close()
        } catch (_: Throwable) {
        }
    }
}

inline fun <T> withMessageCollector(
    script: SourceCode? = null,
    parentMessageCollector: MessageCollector? = null,
    body: (ScriptDiagnosticsMessageCollector) -> ResultWithDiagnostics<T>
): ResultWithDiagnostics<T> {
    val messageCollector = ScriptDiagnosticsMessageCollector(parentMessageCollector)
    return try {
        body(messageCollector)
    } catch (ex: Throwable) {
        failure(messageCollector, ex.asDiagnostics(path = script?.locationId))
    }
}

internal fun makeCompiledScript(
    backendOutput: JvmIrCodegenFactory.BackendOutput,
    script: SourceCode,
    getScriptClassFqName: (SourceCode) -> FqName?,
    sourceDependencies: List<ScriptsCompilationDependencies.SourceDependencies>,
    getScriptConfiguration: (SourceCode) -> ScriptCompilationConfiguration,
    resultFields: Map<FqName, ScriptResultFieldData>
): ResultWithDiagnostics<KJvmCompiledScript> {
    val scriptDependenciesStack = ArrayDeque<SourceCode>()
    fun makeOtherScripts(script: SourceCode): ResultWithDiagnostics<List<KJvmCompiledScript>> {

        // TODO: ensure that it is caught earlier (as well) since it would be more economical
        if (scriptDependenciesStack.contains(script))
            return ResultWithDiagnostics.Failure(
                ScriptDiagnostic(
                    ScriptDiagnostic.unspecifiedError,
                    "Unable to handle recursive script dependencies",
                    sourcePath = script.locationId
                )
            )
        scriptDependenciesStack.push(script)

        val otherScripts =
            sourceDependencies.find {
                script.locationId != null && it.script.locationId == script.locationId
            }?.sourceDependencies?.valueOr { return it }
                ?.mapNotNullSuccess { sourceFile ->
                    makeOtherScripts(sourceFile).onSuccess { otherScripts ->
                        getScriptClassFqName(sourceFile)?.let { scriptClassFqName ->
                            KJvmCompiledScript(
                                sourceFile.locationId,
                                getScriptConfiguration(sourceFile),
                                scriptClassFqName.asString(),
                                null,
                                otherScripts,
                                null
                            )
                        }.asSuccess()
                    }
                } ?: emptyList<KJvmCompiledScript>().asSuccess()

        scriptDependenciesStack.pop()
        return otherScripts
    }

    val module = makeCompiledModule(backendOutput)

    val scriptClassFqName = getScriptClassFqName(script) ?: error("Unable to get target class for script: ${script.locationId}")

    val resultField = resultFields[scriptClassFqName]?.let {
        it.fieldName.asString() to KotlinType(it.fieldTypeName)
    }

    return makeOtherScripts(script).onSuccess { otherScripts ->
        KJvmCompiledScript(
            script.locationId,
            getScriptConfiguration(script),
            scriptClassFqName.asString(),
            resultField,
            otherScripts,
            module
        ).asSuccess()
    }
}

fun SourceCode.toKtSourceFile(): KtSourceFile = when (this) {
    is ScriptSourceWithKtSourceFile -> toKtSourceFile()
    is VirtualFileScriptSource -> KtVirtualFileSourceFile(virtualFile)
    is FileScriptSource -> KtIoFileSourceFile(file)
    else -> KtInMemoryTextSourceFile(name ?: "", locationId, text)
}
