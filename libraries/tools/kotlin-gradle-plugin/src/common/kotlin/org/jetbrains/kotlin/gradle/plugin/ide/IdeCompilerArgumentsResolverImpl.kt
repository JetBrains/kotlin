/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.ide

import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import org.jetbrains.kotlin.gradle.plugin.CreateCompilerArgumentsContext
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer

internal class IdeCompilerArgumentsResolverImpl : IdeCompilerArgumentsResolver {

    override fun resolveCompilerArguments(any: Any): List<String>? {
        return when (any) {
            is KotlinCompilerArgumentsProducer -> resolveCompilerArgumentsSafely(any)
            is KotlinCompilation<*> -> resolveCompilerArguments(any.compileTaskProvider.orNull ?: return null)
            else -> null
        }
    }

    /**
     * Resolving the arguments is the best effort and must not fail the IDE import of the whole project:
     * the IDE handles `null` as the absence of the compiler arguments of the compilation.
     */
    private fun resolveCompilerArgumentsSafely(producer: KotlinCompilerArgumentsProducer): List<String>? =
        try {
            resolveCompilerArguments(producer)
        } catch (e: Exception) {
            logger.warn("Failed to resolve compiler arguments of '$producer' for the IDE import: ${e.message}", e)
            null
        }

    private fun resolveCompilerArguments(producer: KotlinCompilerArgumentsProducer): List<String> {
        val context = CreateCompilerArgumentsContext(
            isLenient = true,
            includeArgumentTypes = setOf(
                KotlinCompilerArgumentsProducer.ArgumentType.Primitive,
                /*
                Always resolve the plugin classpath: This is still consumed by the associated IDE plugins.
                e.g: the kotlinx.serialisation IDE plugin relies on this classpath.
                 */
                KotlinCompilerArgumentsProducer.ArgumentType.PluginClasspath,
            ),
        )
        val compilationArguments = producer.createKgpCompilationArguments(context)

        // TODO: KT-62905 Temporary solution to still use CLI args here, but should addressed to stop using it at all in this code path
        val compilerArguments = compilationArguments?.toCompilerArguments() ?: producer.createCompilerArguments(context)
        return compilerArguments.toArgumentStrings(
            shortArgumentKeys = true,
            compactArgumentValues = false
        )
    }

    private companion object {
        val logger: Logger = Logging.getLogger(IdeCompilerArgumentsResolverImpl::class.java)
    }
}
