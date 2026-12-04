/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.linkage.partial

import org.jetbrains.kotlin.cli.common.arguments.CommonKlibBasedCompilerArguments
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.diagnostics.KtSourcelessDiagnosticFactory

val PARTIAL_LINKAGE_CONFIGURATION: org.jetbrains.kotlin.config.CompilerConfigurationKey<org.jetbrains.kotlin.config.PartialLinkageConfig> = CompilerConfigurationKey.create<PartialLinkageConfig>("PARTIAL_LINKAGE_CONFIGURATION")

val CompilerConfiguration.partialLinkageConfig: PartialLinkageConfig
    get() = this[PARTIAL_LINKAGE_CONFIGURATION] ?: PartialLinkageConfig.DEFAULT

fun CompilerConfiguration.setupPartialLinkageConfig(
    arguments: CommonKlibBasedCompilerArguments,
    errorDiagnosticFactory: KtSourcelessDiagnosticFactory,
) {
    val logLevel = arguments.partialLinkageLogLevel?.let { rawLogLevel ->
        PartialLinkageLogLevel.resolveLogLevel(rawLogLevel)
            ?: return report(
                errorDiagnosticFactory,
                "Unknown value for parameter -Xpartial-linkage-loglevel: '$rawLogLevel'. Value should be one of ${PartialLinkageLogLevel.availableValues()}"
            )
    } ?: PartialLinkageLogLevel.DEFAULT

    setupPartialLinkageConfig(PartialLinkageConfig(logLevel))
}

fun CompilerConfiguration.setupPartialLinkageConfig(config: PartialLinkageConfig) {
    this.put(PARTIAL_LINKAGE_CONFIGURATION, config)
}
