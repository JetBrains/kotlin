/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.compiler.plugin

import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.config.messageCollector

/**
 * Runs inside the Kotlin daemon during compilation setup and verifies that the relocated
 * lz4 classes are present on the daemon's classpath.
 *
 * Incremental compilation compresses its caches with lz4 via `com.intellij.util.CompressionUtil`;
 * a missing or incompatible lz4 makes IC fail or silently fall back to non-incremental compilation.
 */
@OptIn(ExperimentalCompilerApi::class, MessageCollectorAccess::class)
class Lz4DaemonClasspathCheckRegistrar : CompilerPluginRegistrar() {
    override val pluginId: String get() = "test.compiler.plugin.lz4.daemon.classpath.check"
    override val supportsK2: Boolean get() = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        try {
            val lz4FactoryClass = Class.forName(LZ4_FACTORY_FQN, false, Lz4DaemonClasspathCheckRegistrar::class.java.classLoader)
            configuration.messageCollector.report(
                CompilerMessageSeverity.WARNING,
                "LZ4Factory is available on the Kotlin daemon classpath: ${lz4FactoryClass.name}"
            )
        } catch (t: Throwable) {
            throw IllegalStateException("'$LZ4_FACTORY_FQN' is NOT available on the Kotlin daemon classpath", t)
        }
    }

    private companion object {
        const val LZ4_FACTORY_FQN = "org.jetbrains.kotlin.net.jpountz.lz4.LZ4Factory"
    }
}
