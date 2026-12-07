/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir

import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind

// This is used for API version configuration for both frontends
// TODO: Deprecated and only used in old FP tests
internal val API_VERSION: String = System.getProperty("fir.bench.language.version", "1.4")

// This is used for language version configuration for K2 only. K1 uses LANGUAGE_VERSION_K1
internal val LANGUAGE_VERSION_K2: String = when (val versionMacro = System.getProperty("fir.bench.language.version.k2", "stable")) {
    "last" -> LanguageVersion.entries.last().versionString
    "stable" -> LanguageVersion.LATEST_STABLE.versionString
    else -> versionMacro
}

/** The value of `-Xparallel-frontend-threads` for the compiled modules. */
internal val PARALLEL_FRONTEND_THREADS: String? = System.getProperty("fir.bench.parallel.frontend.threads")

/** The value of `-Xparallel-frontend-stages` for the compiled modules. */
internal val PARALLEL_FRONTEND_STAGES: String? = System.getProperty("fir.bench.parallel.frontend.stages")

class FullPipelineModularizedTestPure(config: ModularizedTestConfig) : AbstractFullPipelineModularizedTest(config) {

    override fun configureArguments(args: K2JVMCompilerArguments, moduleData: ModuleData) {
        args.languageVersion = LANGUAGE_VERSION_K2

        // TODO: Remove when support for old modularized tests is removed
        if (moduleData.arguments == null) {
            args.apiVersion = API_VERSION
            args.optIn = moduleData.optInAnnotations.toTypedArray() + arrayOf(
                "kotlin.RequiresOptIn",
                "kotlin.contracts.ExperimentalContracts",
                "kotlin.io.path.ExperimentalPathApi",
                "org.jetbrains.kotlin.ir.ObsoleteDescriptorBasedAPI"
            )
            args.noStdlib = true
            args.noReflect = true
        }

        // The same as `-Xuse-kmp-parser`: the CLI selects the raw FIR builder and the syntax services by it
        args.useKmpParser = PARSE_TREE_KIND == KmpParseTreeKind

        configureCompatibleApiVersion(args)

        PARALLEL_FRONTEND_THREADS?.let { args.parallelFrontendThreads = it }
        PARALLEL_FRONTEND_STAGES?.let { args.parallelFrontendStages = it }
    }

    override fun testTotalKotlin() {
        check(PARSE_TREE_KIND == LightTreeParseTreeKind || PARSE_TREE_KIND == KmpParseTreeKind) {
            "The full pipeline test supports only the `light-tree` and `kmp` values of `$PARSER_PROPERTY`"
        }
        printSelectedParser()

        pinCurrentThreadToIsolatedCpu()
        for (i in 0 until PASSES) {
            println("Pass $i")
            runTestOnce(i)
        }
    }
}

internal fun configureCompatibleApiVersion(args: K2JVMCompilerArguments) {
    val apiVersion = LanguageVersion.fromVersionString(args.apiVersion)
    if (apiVersion != null && apiVersion.isUnsupported) {
        args.apiVersion = LanguageVersion.FIRST_SUPPORTED.versionString
    }

    require(LanguageVersion.fromVersionString(args.languageVersion)!! >= LanguageVersion.KOTLIN_2_0) {
        "Language version misconfiguration for K2 FP: ${args.languageVersion} < 2.0"
    }
}
