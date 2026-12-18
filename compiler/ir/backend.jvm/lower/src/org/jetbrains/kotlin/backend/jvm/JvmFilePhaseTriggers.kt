/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.common.lower.ArrayConstructorLowering
import org.jetbrains.kotlin.backend.common.lower.loops.ForLoopsLowering
import org.jetbrains.kotlin.backend.common.phaser.FilePhaseTrigger
import org.jetbrains.kotlin.backend.common.phaser.IrElementFeature
import org.jetbrains.kotlin.backend.jvm.ir.isJvmInterface
import org.jetbrains.kotlin.backend.jvm.lower.*
import org.jetbrains.kotlin.builtins.functions.BuiltInFunctionArity
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.util.constructedClass
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.hasInterfaceParent
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.util.OperatorNameConventions
import kotlin.reflect.KClass

// Every feature is a superset of the condition under which the lowerings that use it change anything.
// The predicates read only: callee symbols and super qualifiers of calls (changed in place by the phases in
// [jvmFeatureInvalidatingPhases]), and declaration flags, kinds, origins, names, annotations and supertypes,
// which no JVM file lowering changes on an existing declaration so that a predicate below becomes true.

private val tailrecFunction = IrElementFeature("tailrec function", IrSimpleFunction::class) { it.isTailrec }

private val lateinitProperty = IrElementFeature("lateinit property", IrProperty::class) { it.isLateinit }
private val lateinitVariable = IrElementFeature("lateinit variable", IrVariable::class) { it.isLateinit }
private val lateinitFieldRead = IrElementFeature("read of lateinit field", IrGetField::class) {
    it.symbol.owner.correspondingPropertySymbol?.owner?.isLateinit == true
}
private val isInitializedCall = IrElementFeature("isInitialized call", IrCall::class) {
    it.symbol.owner.name.asString() == "<get-isInitialized>"
}

private val varargOnlyExternalCall = IrElementFeature("call of external function with single vararg", IrCall::class) {
    val callee = it.symbol.owner
    callee.isExternal && callee.parameters.size == 2 && callee.parameters[1].varargElementType != null
}

private val arrayConstructorWithInitializer = IrElementFeature("array constructor with initializer", IrConstructorCall::class) {
    val constructor = it.symbol.owner
    constructor.parameters.size == 2 && constructor.constructedClass.name.asString().endsWith("Array")
}

private val forLoopInnerWhile = IrElementFeature("for loop", IrWhileLoop::class) {
    it.origin == IrStatementOrigin.FOR_LOOP_INNER_WHILE
}

private val samConversion = IrElementFeature("SAM conversion", IrTypeOperatorCall::class) {
    it.operator == IrTypeOperator.SAM_CONVERSION
}

private val invokeCall = IrElementFeature("invoke call", IrCall::class) {
    it.symbol.owner.name == OperatorNameConventions.INVOKE
}

private val toCharCall = IrElementFeature("toChar call", IrCall::class) {
    it.symbol.owner.name.asString() == "toChar"
}

private val enumEntriesCall = IrElementFeature("enum entries call", IrCall::class) {
    it.symbol.owner.name == SpecialNames.ENUM_GET_ENTRIES
}

private val propertyDelegateMethod = IrElementFeature("property delegate method", IrSimpleFunction::class) {
    it.origin == IrDeclarationOrigin.PROPERTY_DELEGATE
}
private val propertyDelegateMethodCall = IrElementFeature("property delegate method call", IrCall::class) {
    it.symbol.owner.origin == IrDeclarationOrigin.PROPERTY_DELEGATE
}

private val bigAritySupertypeClass = IrElementFeature("class with big arity supertype", IrClass::class) { irClass ->
    irClass.superTypes.any { it is IrSimpleType && it.arguments.size > BuiltInFunctionArity.BIG_ARITY }
}

private val superCall = IrElementFeature("super call", IrCall::class) { it.superQualifierSymbol != null }

private val interfaceDefaultStubCall = IrElementFeature("call of default argument stub in interface", IrCall::class) {
    val callee = it.symbol.owner
    callee.origin == IrDeclarationOrigin.FUNCTION_FOR_DEFAULT_PARAMETER && callee.hasInterfaceParent()
}

private val delegatedProperty = IrElementFeature("delegated property", IrProperty::class) { it.isDelegated }

private val jvmOverloadsFunction = IrElementFeature("@JvmOverloads function", IrFunction::class) {
    it.hasAnnotation(JvmStandardClassIds.JVM_OVERLOADS_FQ_NAME)
}

private val possibleMainFunction = IrElementFeature("possible main function", IrSimpleFunction::class) {
    it.name.asString() == "main" || it.hasAnnotation(JvmStandardClassIds.JVM_NAME)
}

private val jvmInterface = IrElementFeature("interface or annotation class", IrClass::class) { it.isJvmInterface }

private fun kinds(vararg kinds: KClass<out IrElement>) = FilePhaseTrigger(*kinds)
private fun features(vararg features: IrElementFeature<*>) = FilePhaseTrigger(emptyList(), features.toList())

/**
 * For a file lowering, a condition that holds for every file the lowering changes or reports a diagnostic for.
 */
internal val jvmFilePhaseTriggers: Map<String, FilePhaseTrigger> = listOf(
    TypeAliasAnnotationMethodsLowering::class to kinds(IrTypeAlias::class),
    JvmOverloadsAnnotationLowering::class to features(jvmOverloadsFunction),
    MainMethodGenerationLowering::class to features(possibleMainFunction),
    AnnotationLowering::class to features(jvmInterface),
    PolymorphicSignatureLowering::class to features(varargOnlyExternalCall),
    JvmLateinitLowering::class to features(lateinitProperty, lateinitVariable, lateinitFieldRead, isInitializedCall),
    DirectInvokeLowering::class to features(invokeCall),
    SingletonOrConstantDelegationLowering::class to features(delegatedProperty),
    ArrayConstructorLowering::class to features(arrayConstructorWithInitializer),
    ForLoopsLowering::class to features(forLoopInnerWhile),
    JvmSingleAbstractMethodLowering::class to features(samConversion),
    JvmTailrecCheckerLowering::class to features(tailrecFunction),
    JvmTailrecLowering::class to features(tailrecFunction),
    JvmReturnableBlockLowering::class to kinds(IrReturnableBlock::class),
    JvmInterfacePrivateFieldsLowering::class to features(jvmInterface),
    InterfaceLowering::class to features(jvmInterface),
    InterfaceSuperCallsLowering::class to features(superCall),
    InterfaceDefaultCallsLowering::class to features(interfaceDefaultStubCall),
    EnumExternalEntriesLowering::class to features(enumEntriesCall),
    UniqueLoopLabelsLowering::class to kinds(IrLoop::class),
    FunctionNVarargBridgeLowering::class to features(invokeCall, bigAritySupertypeClass),
    ReplaceKFunctionInvokeWithFunctionInvoke::class to features(invokeCall),
    MakePropertyDelegateMethodsStaticLowering::class to features(propertyDelegateMethod, propertyDelegateMethodCall),
    ReplaceNumberToCharCallSitesLowering::class to features(toCharCall),
    RenameFieldsLowering::class to kinds(IrField::class),
).associate { it.first.java.simpleName to it.second }

/**
 * The file lowerings that change the callee symbol or the super qualifier of an existing call.
 */
internal val jvmFeatureInvalidatingPhases: Set<String> = listOf(
    ForLoopsLowering::class,
    JvmInlineClassLowering::class,
    JvmLocalDeclarationsLowering::class,
    InterfaceObjectCallsLowering::class,
    JvmInnerClassConstructorCallsLowering::class,
    JvmStaticInCompanionLowering::class,
    SyntheticAccessorLowering::class,
    ReplaceKFunctionInvokeWithFunctionInvoke::class,
    ReplaceNumberToCharCallSitesLowering::class,
).mapTo(mutableSetOf()) { it.java.simpleName }
