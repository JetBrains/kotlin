/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.ir.declarations.IrDeclarationOriginImpl

object JvmLoweredDeclarationOrigin {
    val CLASS_STATIC_INITIALIZER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val DEFAULT_IMPLS: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val INTERFACE_PRIVATE_FIELDS_CLASS: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val SUPER_INTERFACE_METHOD_BRIDGE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val FIELD_FOR_OUTER_THIS: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val LAMBDA_IMPL: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val FUNCTION_REFERENCE_IMPL: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val SYNTHETIC_ACCESSOR_FOR_HIDDEN_CONSTRUCTOR: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val TO_ARRAY: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val JVM_STATIC_WRAPPER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val JVM_OVERLOADS_WRAPPER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val SYNTHETIC_METHOD_FOR_PROPERTY_OR_TYPEALIAS_ANNOTATIONS: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val GENERATED_PROPERTY_REFERENCE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val GENERATED_MEMBER_IN_CALLABLE_REFERENCE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val ENUM_MAPPINGS_FOR_WHEN: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val ENUM_MAPPINGS_FOR_ENTRIES: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val SYNTHETIC_INLINE_CLASS_MEMBER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val INLINE_CLASS_GENERATED_IMPL_METHOD: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val STATIC_INLINE_CLASS_REPLACEMENT: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val STATIC_INLINE_CLASS_CONSTRUCTOR: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val INLINE_CLASS_CONSTRUCTOR_SYNTHETIC_PARAMETER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val EXPOSED_INLINE_CLASS_CONSTRUCTOR: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val GENERATED_ASSERTION_ENABLED_FIELD: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val GENERATED_EXTENDED_MAIN: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val SUSPEND_IMPL_STATIC_FUNCTION: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val INTERFACE_COMPANION_PRIVATE_INSTANCE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val POLYMORPHIC_SIGNATURE_INSTANTIATION: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val ENUM_CONSTRUCTOR_SYNTHETIC_PARAMETER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val OBJECT_SUPER_CONSTRUCTOR_PARAMETER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val CONTINUATION_CLASS: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val SUSPEND_LAMBDA: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val FOR_INLINE_STATE_MACHINE_TEMPLATE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val FOR_INLINE_STATE_MACHINE_TEMPLATE_CAPTURES_CROSSINLINE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val INVOKE_OF_INLINE_SUSPEND_PARAM_DEFAULT_VALUE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val CONTINUATION_CLASS_RESULT_FIELD: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val SUSPEND_LAMBDA_PARAMETER: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val COMPANION_PROPERTY_BACKING_FIELD: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val FIELD_FOR_STATIC_CALLABLE_REFERENCE_INSTANCE: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val ABSTRACT_BRIDGE_STUB: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val INVOKEDYNAMIC_CALL_TARGET: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val PROXY_FUN_FOR_METAFACTORY: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Regular
    val SYNTHETIC_PROXY_FUN_FOR_METAFACTORY: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
    val DESERIALIZE_LAMBDA_FUN: org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin by IrDeclarationOriginImpl.Synthetic
}
