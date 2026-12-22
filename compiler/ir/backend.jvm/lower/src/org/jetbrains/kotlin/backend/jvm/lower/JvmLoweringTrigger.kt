/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.lower.*
import org.jetbrains.kotlin.backend.common.lower.loops.ForLoopsLowering

/** One entry per gated JVM file lowering, in phase order. */
internal enum class JvmLoweringTrigger(val loweringClass: Class<out FileLoweringPass>) {
    CONST_EVALUATION(ConstEvaluationLowering::class.java),
    TYPE_ALIAS_ANNOTATION_METHODS(TypeAliasAnnotationMethodsLowering::class.java),
    PATCH_LAMBDA_OFFSETS(PatchLambdaOffsetsLowering::class.java),
    JVM_VERSION_OVERLOADS(JvmVersionOverloadsLowering::class.java),
    JVM_OVERLOADS_ANNOTATION(JvmOverloadsAnnotationLowering::class.java),
    MAIN_METHOD_GENERATION(MainMethodGenerationLowering::class.java),
    PREPARE_CALLABLE_REFERENCES_FOR_INLINING(PrepareCallableReferencesForInlining::class.java),
    MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS(MarkEscapingPrivateInlineFunctions::class.java),
    ANNOTATION(AnnotationLowering::class.java),
    JVM_ANNOTATION_IMPLEMENTATION(JvmAnnotationImplementationLowering::class.java),
    POLYMORPHIC_SIGNATURE(PolymorphicSignatureLowering::class.java),
    VARARG(VarargLowering::class.java),
    JVM_LATEINIT(JvmLateinitLowering::class.java),
    JVM_INVENT_NAMES_FOR_LOCAL_CLASSES(JvmInventNamesForLocalClasses::class.java),
    DIRECT_INVOKE(DirectInvokeLowering::class.java),
    FUNCTION_REFERENCE(FunctionReferenceLowering::class.java),
    SUSPEND_LAMBDA(SuspendLambdaLowering::class.java),
    PROPERTY_REFERENCE_DELEGATION(PropertyReferenceDelegationLowering::class.java),
    SINGLETON_OR_CONSTANT_DELEGATION(SingletonOrConstantDelegationLowering::class.java),
    PROPERTY_REFERENCE(PropertyReferenceLowering::class.java),
    ARRAY_CONSTRUCTOR(ArrayConstructorLowering::class.java),
    MOVE_OR_COPY_COMPANION_OBJECT_FIELDS(MoveOrCopyCompanionObjectFieldsLowering::class.java),
    JVM_PROPERTIES(JvmPropertiesLowering::class.java),
    REMAP_OBJECT_FIELD_ACCESSES(RemapObjectFieldAccesses::class.java),
    ANONYMOUS_OBJECT_SUPER_CONSTRUCTOR(AnonymousObjectSuperConstructorLowering::class.java),
    JVM_BUILT_INS(JvmBuiltInsLowering::class.java),
    RANGE_CONTAINS(RangeContainsLowering::class.java),
    FOR_LOOPS(ForLoopsLowering::class.java),
    COLLECTION_STUB_METHOD(CollectionStubMethodLowering::class.java),
    JVM_SINGLE_ABSTRACT_METHOD(JvmSingleAbstractMethodLowering::class.java),
    JVM_INLINE_CLASS(JvmInlineClassLowering::class.java),
    JVM_TAILREC_CHECKER(JvmTailrecCheckerLowering::class.java),
    JVM_TAILREC(JvmTailrecLowering::class.java),
    MAPPED_ENUM_WHEN(MappedEnumWhenLowering::class.java),
    ASSERTION(AssertionLowering::class.java),
    JVM_RETURNABLE_BLOCK(JvmReturnableBlockLowering::class.java),
    SINGLETON_REFERENCES(SingletonReferencesLowering::class.java),
    JVM_SHARED_VARIABLES(JvmSharedVariablesLowering::class.java),
    JVM_INVENT_NAMES_FOR_LOCAL_FUNCTIONS(JvmInventNamesForLocalFunctions::class.java),
    JVM_LOCAL_DECLARATIONS(JvmLocalDeclarationsLowering::class.java),
    JVM_LOCAL_DECLARATION_POPUP(JvmLocalDeclarationPopupLowering::class.java),
    STATIC_CALLABLE_REFERENCE(StaticCallableReferenceLowering::class.java),
    JVM_DEFAULT_CONSTRUCTOR(JvmDefaultConstructorLowering::class.java),
    FLATTEN_STRING_CONCATENATION(FlattenStringConcatenationLowering::class.java),
    JVM_STRING_CONCATENATION(JvmStringConcatenationLowering::class.java),
    JVM_DEFAULT_ARGUMENT_STUB_GENERATOR(JvmDefaultArgumentStubGenerator::class.java),
    JVM_DEFAULT_PARAMETER_INJECTOR(JvmDefaultParameterInjector::class.java),
    JVM_DEFAULT_PARAMETER_CLEANER(JvmDefaultParameterCleaner::class.java),
    JVM_INTERFACE_PRIVATE_FIELDS(JvmInterfacePrivateFieldsLowering::class.java),
    INTERFACE(InterfaceLowering::class.java),
    INHERITED_DEFAULT_METHODS_ON_CLASSES(InheritedDefaultMethodsOnClassesLowering::class.java),
    GENERATE_JVM_DEFAULT_COMPATIBILITY_BRIDGES(GenerateJvmDefaultCompatibilityBridges::class.java),
    INTERFACE_SUPER_CALLS(InterfaceSuperCallsLowering::class.java),
    INTERFACE_DEFAULT_CALLS(InterfaceDefaultCallsLowering::class.java),
    INTERFACE_OBJECT_CALLS(InterfaceObjectCallsLowering::class.java),
    TAIL_CALL_OPTIMIZATION(TailCallOptimizationLowering::class.java),
    ADD_CONTINUATION(AddContinuationLowering::class.java),
    JVM_INNER_CLASSES(JvmInnerClassesLowering::class.java),
    JVM_INNER_CLASSES_MEMBER_BODY(JvmInnerClassesMemberBodyLowering::class.java),
    JVM_INNER_CLASS_CONSTRUCTOR_CALLS(JvmInnerClassConstructorCallsLowering::class.java),
}
