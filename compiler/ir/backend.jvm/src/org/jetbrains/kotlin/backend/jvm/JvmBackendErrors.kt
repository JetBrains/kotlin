/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.diagnostics.*
import org.jetbrains.kotlin.diagnostics.KtDiagnosticRenderers.CLASS_ID
import org.jetbrains.kotlin.diagnostics.PositioningStrategyKinds.DECLARATION_SIGNATURE_OR_DEFAULT
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers.NAME
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers.STRING
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name

object JvmBackendErrors : KtDiagnosticsContainer() {
    val CONFLICTING_JVM_DECLARATIONS: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>(DECLARATION_SIGNATURE_OR_DEFAULT)
    val CONFLICTING_INHERITED_JVM_DECLARATIONS: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>(DECLARATION_SIGNATURE_OR_DEFAULT)
    val ACCIDENTAL_OVERRIDE: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>(DECLARATION_SIGNATURE_OR_DEFAULT)

    val TYPEOF_SUSPEND_TYPE by error0()
    val TYPEOF_NON_REIFIED_TYPE_PARAMETER_WITH_RECURSIVE_BOUND: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>()

    val SUSPENSION_POINT_INSIDE_MONITOR: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>()

    val SCRIPT_CAPTURING_NESTED_CLASS: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory2<String, String> by error2<String, String>()
    val SCRIPT_CAPTURING_OBJECT: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>()
    val SCRIPT_CAPTURING_INTERFACE: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>()
    val SCRIPT_CAPTURING_ENUM: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>()
    val SCRIPT_CAPTURING_ENUM_ENTRY: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<String> by error1<String>()

    val INLINE_CALL_CYCLE: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<Name> by error1<Name>()

    val NOT_ALL_MULTIFILE_CLASS_PARTS_ARE_JVM_SYNTHETIC by error0()

    val DUPLICATE_CLASS_NAMES: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory2<String, String> by error2<String, String>()

    val PRIVATE_TYPE_USED_IN_NON_PRIVATE_INLINE_FUNCTION: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryForDeprecation1<ClassId> by deprecationError1<ClassId>(LanguageFeature.ForbidExposingLessVisibleTypesInInline)

    val NON_LOCAL_RETURN_IN_DISABLED_INLINE by error0(PositioningStrategyKinds.DEFAULT)

    val INCONSISTENT_TARGET_LIST_FOR_LAMBDA_ANNOTATION by warningWithoutSource()

    override fun getRendererFactory(): BaseDiagnosticRendererFactory {
        return KtDefaultJvmErrorMessages
    }
}

object KtDefaultJvmErrorMessages : BaseDiagnosticRendererFactory() {
    override val MAP: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap by KtDiagnosticFactoryToRendererMap("KT") { map ->
        map.put(JvmBackendErrors.CONFLICTING_JVM_DECLARATIONS, "Platform declaration clash: {0}", STRING)
        map.put(JvmBackendErrors.ACCIDENTAL_OVERRIDE, "Accidental override: {0}", STRING)
        map.put(JvmBackendErrors.CONFLICTING_INHERITED_JVM_DECLARATIONS, "Inherited platform declarations clash: {0}", STRING)
        map.put(JvmBackendErrors.TYPEOF_SUSPEND_TYPE, "Suspend functional types are not supported in 'typeOf'.")
        map.put(JvmBackendErrors.TYPEOF_NON_REIFIED_TYPE_PARAMETER_WITH_RECURSIVE_BOUND, "Non-reified type parameters with recursive bounds are not supported yet: {0}", STRING)
        map.put(JvmBackendErrors.SUSPENSION_POINT_INSIDE_MONITOR, "A suspension point at {0} is inside a critical section.", STRING)

        map.put(
            JvmBackendErrors.SCRIPT_CAPTURING_NESTED_CLASS,
            "Nested class ''{0}'' captures the script class instance. Try to use the explicit ''inner'' modifier for both the nested ''{0}'' and outer ''{1}''.",
            STRING,
            STRING,
        )
        map.put(JvmBackendErrors.SCRIPT_CAPTURING_OBJECT, "Object ''{0}'' captures the script class instance. Try to use class or anonymous object instead.", STRING)
        map.put(JvmBackendErrors.SCRIPT_CAPTURING_INTERFACE, "Interface ''{0}'' captures the script class instance. Try to use class instead.", STRING)
        map.put(JvmBackendErrors.SCRIPT_CAPTURING_ENUM, "Enum class ''{0}'' captures the script class instance. Try to use class or anonymous object instead.", STRING)
        map.put(JvmBackendErrors.SCRIPT_CAPTURING_ENUM_ENTRY, "Enum entry ''{0}'' captures the script class instance. Try to use class or anonymous object instead.", STRING)

        map.put(JvmBackendErrors.INLINE_CALL_CYCLE, "The ''{0}'' invocation is part of an inline cycle.", NAME)
        map.put(
            JvmBackendErrors.NOT_ALL_MULTIFILE_CLASS_PARTS_ARE_JVM_SYNTHETIC,
            "All multi-file class parts must be annotated with '@JvmSynthetic' if at least one of them is."
        )

        map.put(JvmBackendErrors.DUPLICATE_CLASS_NAMES, "Duplicate JVM class name ''{0}'' generated from: {1}", STRING, STRING)

        map.put(
            JvmBackendErrors.PRIVATE_TYPE_USED_IN_NON_PRIVATE_INLINE_FUNCTION,
            "Non-private inline function accesses a private class ''{0}''.", CLASS_ID,
        )

        map.put(JvmBackendErrors.NON_LOCAL_RETURN_IN_DISABLED_INLINE, "Non-local returns are not allowed with inlining disabled.")

        map.put(JvmBackendErrors.INCONSISTENT_TARGET_LIST_FOR_LAMBDA_ANNOTATION, "{0}")
    }
}
