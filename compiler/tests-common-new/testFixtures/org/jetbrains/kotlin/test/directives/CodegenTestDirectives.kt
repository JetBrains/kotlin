/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.directives

import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.backend.handlers.*
import org.jetbrains.kotlin.test.directives.model.DirectiveApplicability.File
import org.jetbrains.kotlin.test.directives.model.DirectiveApplicability.Global
import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.directives.model.ValueDirective
import org.jetbrains.kotlin.test.model.FrontendKinds
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.defaultsProvider

object CodegenTestDirectives : SimpleDirectivesContainer() {
    val STANDALONE by enumDirective<TargetBackend>(
        description = "Don't group this test with any other on the listed backends, in the test runners that run tests in batches",
        applicability = Global
    )

    val IGNORE_BACKEND by enumDirective<TargetBackend>(
        description = "Ignore failures of test on target backend",
        applicability = Global
    )

    val IGNORE_BACKEND_K2 by enumDirective<TargetBackend>(
        description = "Ignore specific backend if test uses K2 frontend",
        applicability = Global
    )

    val IGNORE_BACKEND_MULTI_MODULE by enumDirective<TargetBackend>(
        description = "Ignore failures of multimodule test on target backend if test uses K2 frontend",
        applicability = Global
    )

    val IGNORE_HMPP by enumDirective<TargetBackend>("Ignore test in HMPP setup")

    val IGNORE_HEADER_MODE by enumDirective<TargetBackend>("Ignore test in header mode setup")

    val IGNORE_ANALYSIS_API_BASED_TYPESCRIPT_EXPORT by enumDirective<TargetBackend>("Ignore failures of the new AA-based TypeScript Export")

    val IGNORE_FIR_DIAGNOSTICS by directive(
        description = "Run backend even FIR reported some diagnostics with ERROR severity"
    )

    val IGNORE_FIR_DIAGNOSTICS_DIFF by directive(
        description = "Don't compare diagnostics in testdata for FIR codegen tests"
    )

    val IGNORE_BACKEND_DIAGNOSTICS by directive(
        description = "Prevent adding backend diagnostics to GlobalMetadataInfoHandler. This is needed when the backend is executed for tests that originally were not designed for it."
    )

    val DUMP_IR by directive(
        description = "Dumps generated backend IR (enables ${IrTextDumpHandler::class})"
    )

    val DUMP_IR_AFTER_INLINE by directive(
        description = "Dumps generated backend IR after inlining (enables ${IrTextDumpHandler::class} after inlining)"
    )

    val DUMP_IR_AFTER_SPLITTING by directive(
        description = "Dumps generated backend IR after splitting (enables ${IrTextDumpHandler::class} after splitting)"
    )

    val DUMP_IR_AFTER_INLINE_DIFFERENCE by enumDirective<TargetBackend>(
        description = "Specifies list of target backends which have different golden data for IR dumps after inlining"
    )

    val DUMP_IR_AFTER_SPLITTING_DIFFERENCE by enumDirective<TargetBackend>(
        description = "Specifies list of target backends which have different golden data for IR dumps after splitting"
    )

    val DUMP_IR_OF_PREPROCESSED_INLINE_FUNCTIONS by directive(
        description = "Dumps generated backend IR of preprocessed inline functions (enables ${IrPreprocessedInlineFunctionDumpHandler::class})"
    )

    val DUMP_IR_DIFFERENCE by enumDirective<TargetBackend>(
        description = "Specifies list of target backends which have different golden data for IR dumps"
    )

    val DUMP_EXTERNAL_CLASS by stringDirective(
        description = "Specifies names of external classes which IR should be dumped"
    )

    val EXTERNAL_FILE by directive(
        description = "Indicates that test file is external and should be skipped in ${IrTextDumpHandler::class}",
        applicability = File
    )

    val DUMP_KT_IR by directive(
        description = "Dumps generated backend IR in pretty kotlin dump (enables ${IrPrettyKotlinDumpHandler::class})"
    )

    val DUMP_SOURCE_RANGES_IR by directive(
        description = "Dumps generated backend IR together with elements source ranges (enables ${IrSourceRangesDumpHandler::class})"
    )

    val SKIP_KT_DUMP by directive(
        description = "Skips check pretty kt IR dump (disables ${IrPrettyKotlinDumpHandler::class})"
    )

    val KOTLIN_REFLECT_DUMP_MISMATCH by directive(
        description = "K1 and new kotlin-reflect implementation mismatch"
    )

    val SKIP_NEW_KOTLIN_REFLECT_COMPATIBILITY_CHECK by directive(
        description = "Skips the check that New kotlin-reflect dumps are the same to those of K1"
    )

    // Besides a list of phases, also supports values `ALL_BEFORE`, `ALL_AFTER` and `ALL` for dumping
    // before all lowerings, after all lowerings and both before and after all lowerings, correspondingly.
    val DUMP_IR_FOR_GIVEN_PHASES by stringDirective(
        description = "Dumps backend IR after given lowerings (enables ${PhasedIrDumpHandler::class})",
    )

    val IGNORE_FIR2IR_EXCEPTIONS_IF_FIR_CONTAINS_ERRORS by directive(
        description = """
            Ignore FIR2IR exceptions if FIR reported some diagnostics with ERROR severity
        """.trimIndent()
    )

    val IGNORE_FIR_METADATA_LOADING_K2 by directive(
        description = """
            Ignore exceptions in AbstractFirLoadK2CompiledKotlin tests
        """.trimIndent()
    )

    val IGNORE_IR_EXPECT_FLAG by directive(
        description = "Ignore the [expect] flag in IR text dumps"
    )

    // TODO: Drop this directive and make the offset validation enabled by default when KT-81475 is fixed.
    val ENABLE_IR_NESTED_OFFSETS_CHECKS by directive(
        description = "Enables validation of the nested IR elements offsets"
    )

    val DISABLE_IR_NESTED_OFFSETS_CHECKS by enumDirective<TargetBackend>(
        description = "Disabled validation of the nested IR elements offsets on the target backend"
    )

    val DISABLE_IR_VISIBILITY_CHECKS by enumDirective<TargetBackend>(
        description = "Don't check for visibility violations when validating IR on the target backend"
    )

    val DISABLE_IR_FIELD_VISIBILITY_CHECK by enumDirective<TargetBackend>(
        description = "Don't check for fields having non-private visibility when validating IR on the target backend"
    )

    val DISABLE_IR_VARARG_TYPE_CHECKS by enumDirective<TargetBackend>(
        description = "Don't check for vararg type mismatches when validating IR on the target backend"
    )

    val DISABLE_IR_TYPE_PARAMETER_SCOPE_CHECKS by enumDirective<TargetBackend>(
        description = "Don't check for out-of-scope type parameter usages when validating IR on the target backend"
    )

    val RESULT_OUTPUT_EXTENSION by stringDirective(
        description = """
            Specify the expected result file extension.
            
            Setting this directive forces box test output to a dedicated file.
            Useful when output is large and file diffs are more useful than
            assertions in the test file.
        """.trimIndent(),
    )
}

/**
 * Whether the `STANDALONE` directive lists [backend], a backend compatible with it, or `ANY`.
 */
fun RegisteredDirectives.isStandaloneOn(backend: TargetBackend): Boolean =
    this[CodegenTestDirectives.STANDALONE].any { it == TargetBackend.ANY || it.isTransitivelyCompatibleWith(backend) }

fun ValueDirective<TargetBackend>.isApplicableTo(module: TestModule, testServices: TestServices): Boolean {
    val specifiedBackends = module.directives[this]
    return testServices.defaultsProvider.targetBackend in specifiedBackends || TargetBackend.ANY in specifiedBackends
}

fun extractIgnoredDirectiveForTargetBackend(
    testServices: TestServices,
    module: TestModule,
    targetBackend: TargetBackend,
    customIgnoreDirective: ValueDirective<TargetBackend>? = null,
): ValueDirective<TargetBackend>? =
    when (testServices.defaultsProvider.frontendKind) {
        FrontendKinds.FIR -> CodegenTestDirectives.IGNORE_BACKEND_K2
        else -> null
    }?.let { specificIgnoreDirective ->
        when {
            customIgnoreDirective != null -> customIgnoreDirective
            !module.directives.contains(specificIgnoreDirective) -> CodegenTestDirectives.IGNORE_BACKEND
            else -> {
                val inCommonIgnored = module.directives[CodegenTestDirectives.IGNORE_BACKEND].let { targetBackend in it || TargetBackend.ANY in it }
                val inSpecificIgnored = module.directives[specificIgnoreDirective].let { targetBackend in it || TargetBackend.ANY in it }
                if (inCommonIgnored && inSpecificIgnored) {
                    throw AssertionError("Both, IGNORE_BACKEND and ${specificIgnoreDirective.name} contain target backend ${targetBackend.name}. Please remove one of them.")
                }
                if (inCommonIgnored) CodegenTestDirectives.IGNORE_BACKEND else specificIgnoreDirective
            }
        }
    }

