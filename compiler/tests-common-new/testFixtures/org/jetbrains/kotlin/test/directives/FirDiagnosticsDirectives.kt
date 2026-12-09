/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.directives

import org.jetbrains.kotlin.cli.pipeline.FrontendFilesForPluginsGenerationPipelinePhase
import org.jetbrains.kotlin.config.InferenceLogsFormat
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilderBase
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.FIR_PARSER
import org.jetbrains.kotlin.test.directives.model.DirectiveApplicability.Global
import org.jetbrains.kotlin.test.directives.model.DirectiveTrait
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirDumpHandler
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirResolvedTypesVerifier
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirScopeDumpHandler
import org.jetbrains.kotlin.test.frontend.fir.handlers.FirVFirDumpHandler

object FirDiagnosticsDirectives : SimpleDirectivesContainer() {
    val DUMP_CFG by stringDirective(
        description = """
            Dumps control flow graphs of all declarations to `testName.dot` file
            This directive may be applied only to all modules.
            Syntax: DUMP_CFG(: [OPTIONS])
            
            Additional options may be enabled :
             - ${DumpCfgOption.LEVELS}: Render levels of nodes in CFG dump.
             - ${DumpCfgOption.FLOW}: Include data analysis variable information in CFG dump for debugging purposes.
        """.trimIndent(),
        traits = setOf(DirectiveTrait.Dump),
    )

    val DUMP_VFIR by directive(
        description = """
            Dumps verbose FIR representation to `testName.vfir` file
        """.trimIndent(),
        applicability = Global,
        traits = setOf(DirectiveTrait.Dump),
    )

    val FIR_DUMP by directive(
        description = """
            Dumps resulting fir to `testName.fir.txt` file
        """.trimIndent(),
        applicability = Global,
        traits = setOf(DirectiveTrait.Dump),
    )

    val EXPLICITLY_GENERATE_PLUGIN_FILES by directive(
        description = """
            Forces ${FirDumpHandler::class} and ${FirVFirDumpHandler::class} to generate files with top-level declarations from plugins.
            In regular tests it's not needed, as these files are created by the ${FrontendFilesForPluginsGenerationPipelinePhase::class}.
            However, Analysis API tests don't use CLI pipeline phases, so these files should be generated explicitly.
        """.trimIndent()
    )

    val DISABLE_FIR_DUMP_HANDLER by directive(
        description = """
            Completely disables ${FirDumpHandler::class}.
            It could be useful, for example, if there are JVM and JS tests configured, and dumps between are
            slightly different due to differences in stdlib actualization.
        """.trimIndent()
    )

    val LATEST_LV_DIFFERENCE by directive(
        description = """
            Diagnostics differ between the latest stable and the latest language version: the test data has a `.latestLV.kt` variant.
            Required in the test data and all its variants exactly when `.latestLV.kt` exists
        """.trimIndent()
    )

    val USE_LATEST_LANGUAGE_VERSION by directive(
        description = """
            Indicates that test is run with latest language version.
            This directive should not be used directly in testdata
        """.trimIndent()
    )

    val FIR_PARSER by enumDirective<FirParser>(
        description = "Defines which parser should be used for FIR compiler"
    )

    val RENDER_DIAGNOSTIC_ARGUMENTS by directive(
        description = "Forces diagnostic arguments to be rendered"
    )

    val FIR_DISABLE_LAZY_RESOLVE_CHECKS by directive(
        description = "Temporary disables lazy resolve checks until the lazy resolve contract violation is fixed"
    )

    val COMPARE_PARSE_TREES by directive(
        description = """
            Enables comparing diagnostics between the parse trees (PSI, LightTree, KMP).
            A diagnostic that is reported not for all of them gets the attributes of the parse trees it's reported for.
        """.trimIndent(),
        applicability = Global
    )

    val WITH_EXTRA_CHECKERS by directive(
        description = "Enable extra checkers"
    )

    val WITH_EXPERIMENTAL_CHECKERS by directive(
        description = "Enable experimental checkers"
    )

    val DUMP_INFERENCE_LOGS by enumDirective<InferenceLogsFormat>(
        description = "Render the inference constraints dump file",
        traits = setOf(DirectiveTrait.Dump),
    )

    val DISABLE_JAVA_FACADE by directive(
        description = "Disables javac for diagnostic tests containing incorrect Java code. Such tests must be fixed, but until they are, use this directive"
    )

    val SCOPE_DUMP by stringDirective(
        description = """
            Dump hierarchies of overrides of classes listed in arguments
            Syntax: SCOPE_DUMP: some.package.ClassName:foo;bar, some.package.OtherClass
                                            ^^^                           ^^^
                             members foo and bar from ClassName            |
                                                                all members from OtherClass
            Enables ${FirScopeDumpHandler::class}
        """.trimIndent(),
        traits = setOf(DirectiveTrait.Dump),
    )

    val ENABLE_PLUGIN_PHASES by directive(
        description = "Enable plugin phases"
    )

    val IGNORE_LEAKED_INTERNAL_TYPES by stringDirective(
        description = """
            Ignore failures in ${FirResolvedTypesVerifier::class}.
            Directive must contain description of ignoring in argument
        """.trimIndent()
    )

    val PLATFORM_DEPENDANT_METADATA by directive(
        description = """
            Generate separate dumps for JVM and JS load compiled kotlin tests
            See AbstractLoadedMetadataDumpHandler
        """
    )

    val RENDER_SPECIFIC_FIR_DECLARATION_ATTRIBUTES by stringDirective(
        description = """
            Renders specified attributes to `.fir.txt` dumps
        """
    )

    val SUPPRESS_NO_TYPE_ALIAS_EXPANSION_MODE by stringDirective(
        description = """
            Suppresses AbstractFirLightTreeDiagnosticsWithoutAliasExpansionTest
        """
    )

    val DISABLE_DOUBLE_CHECKING_COMMON_DIAGNOSTICS by directive(
        description = "Disables additional run of platform checkers in common environment"
    )

    val DISABLE_GENERATED_FIR_TAGS by directive(
        description = "Disables generating and checking for GENERATED_FIR_TAGS"
    )

    val DISABLE_WITH_PARSER by enumDirective<FirParser>(
        description = "Disables the test if it's analyzed with specified parser"
    )

    val HAS_CUSTOM_EXTENSION_FILES by directive(
        description = "Some module files have custom extensions and shouldn't be filtered out by kt/kts check"
    )
}

object DumpCfgOption {
    const val LEVELS = "LEVELS"
    const val FLOW = "FLOW"
}

fun TestConfigurationBuilderBase<*, *>.configureFirParser(parser: FirParser) {
    defaultDirectives {
        FIR_PARSER with parser
    }
}
