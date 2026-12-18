/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.common.lower.ArrayConstructorLowering
import org.jetbrains.kotlin.backend.common.lower.loops.ForLoopsLowering
import org.jetbrains.kotlin.backend.common.phaser.FilePhaseTrigger
import org.jetbrains.kotlin.backend.common.phaser.IrElementClassifier
import org.jetbrains.kotlin.backend.common.phaser.IrElementFeature
import org.jetbrains.kotlin.backend.jvm.ir.isJvmInterface
import org.jetbrains.kotlin.backend.jvm.lower.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.builtins.functions.BuiltInFunctionArity
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.util.constructedClass
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.hasInterfaceParent
import org.jetbrains.kotlin.ir.util.isEnumClass
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.SpecialNames
import kotlin.reflect.KClass

// Every feature is a superset of the condition under which the lowerings that use it change anything.
// The classifiers read callee symbols and super qualifiers of calls, which the lowerings that change them in place report
// with IrElementKinds.recordChange, and declaration flags, kinds, origins, names, annotations, supertypes and default values,
// which no JVM file lowering changes on an existing declaration so that a feature below appears.

private val invokeCall = IrElementFeature("invoke call")
private val toCharCall = IrElementFeature("toChar call")
private val isInitializedCall = IrElementFeature("isInitialized call")
private val enumEntriesCall = IrElementFeature("enum entries call")
private val propertyDelegateMethodCall = IrElementFeature("property delegate method call")
private val interfaceDefaultStubCall = IrElementFeature("call of default argument stub in interface")
private val varargOnlyExternalCall = IrElementFeature("call of external function with single vararg")
private val superCall = IrElementFeature("super call")
private val jvmStaticFunctionCall = IrElementFeature("@JvmStatic function call")

private val tailrecFunction = IrElementFeature("tailrec function")
private val suspendFunction = IrElementFeature("suspend function")
private val propertyDelegateMethod = IrElementFeature("property delegate method")
private val possibleMainFunction = IrElementFeature("possible main function")
private val jvmStaticFunction = IrElementFeature("@JvmStatic function")
private val jvmOverloadsFunction = IrElementFeature("@JvmOverloads function")
private val primaryConstructorWithAllDefaults = IrElementFeature("primary constructor with all defaults")

private val jvmInterface = IrElementFeature("interface or annotation class")
private val enumClass = IrElementFeature("enum class")
private val bigAritySupertypeClass = IrElementFeature("class with big arity supertype")
private val collectionClass = IrElementFeature("collection class")

private val lateinitProperty = IrElementFeature("lateinit property")
private val delegatedProperty = IrElementFeature("delegated property")
private val lateinitVariable = IrElementFeature("lateinit variable")
private val lateinitFieldRead = IrElementFeature("read of lateinit field")
private val arrayConstructorWithInitializer = IrElementFeature("array constructor with initializer")
private val forLoopInnerWhile = IrElementFeature("for loop")
private val samConversion = IrElementFeature("SAM conversion")
private val introducedAtParameter = IrElementFeature("@IntroducedAt parameter")

private fun IrSimpleFunction.isJvmStatic(): Boolean =
    (annotations.isNotEmpty() && hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic)) ||
            correspondingPropertySymbol?.owner?.hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) == true

private inline fun bit(feature: IrElementFeature, condition: () -> Boolean): Long = if (condition()) feature.bit else 0L


private val classifiers = listOf(
    IrElementClassifier(
        IrCall::class,
        listOf(
            invokeCall, toCharCall, isInitializedCall, enumEntriesCall, propertyDelegateMethodCall, interfaceDefaultStubCall,
            varargOnlyExternalCall, superCall, jvmStaticFunctionCall,
        )
    ) { call ->
        val callee = call.symbol.owner
        val byName = when (callee.name.asString()) {
            "invoke" -> invokeCall.bit
            "toChar" -> toCharCall.bit
            "<get-isInitialized>" -> isInitializedCall.bit
            else -> 0L
        }
        val origin = callee.origin
        byName or
                bit(enumEntriesCall) { callee.name == SpecialNames.ENUM_GET_ENTRIES } or
                bit(propertyDelegateMethodCall) { origin == IrDeclarationOrigin.PROPERTY_DELEGATE } or
                bit(interfaceDefaultStubCall) {
                    origin == IrDeclarationOrigin.FUNCTION_FOR_DEFAULT_PARAMETER && callee.hasInterfaceParent()
                } or
                bit(varargOnlyExternalCall) {
                    callee.isExternal && callee.parameters.size == 2 && callee.parameters[1].varargElementType != null
                } or
                bit(superCall) { call.superQualifierSymbol != null } or
                bit(jvmStaticFunctionCall) { callee.isJvmStatic() }
    },
    IrElementClassifier(
        IrFunction::class,
        listOf(
            tailrecFunction, suspendFunction, propertyDelegateMethod, possibleMainFunction, jvmStaticFunction, jvmOverloadsFunction,
            primaryConstructorWithAllDefaults,
        )
    ) { function ->
        val hasAnnotations = function.annotations.isNotEmpty()
        val common = bit(jvmOverloadsFunction) { hasAnnotations && function.hasAnnotation(JvmStandardClassIds.JVM_OVERLOADS_FQ_NAME) }
        when (function) {
            is IrSimpleFunction -> common or
                    bit(tailrecFunction) { function.isTailrec } or
                    bit(suspendFunction) { function.isSuspend } or
                    bit(propertyDelegateMethod) { function.origin == IrDeclarationOrigin.PROPERTY_DELEGATE } or
                    bit(possibleMainFunction) {
                        function.name.asString() == "main" || (hasAnnotations && function.hasAnnotation(JvmStandardClassIds.JVM_NAME))
                    } or
                    bit(jvmStaticFunction) { function.isJvmStatic() }
            is IrConstructor -> common or bit(primaryConstructorWithAllDefaults) {
                function.isPrimary && function.parameters.isNotEmpty() && function.parameters.all { it.defaultValue != null }
            }
        }
    },
    IrElementClassifier(IrClass::class, listOf(jvmInterface, enumClass, bigAritySupertypeClass, collectionClass)) { irClass ->
        bit(jvmInterface) { irClass.isJvmInterface } or
                bit(enumClass) { irClass.isEnumClass } or
                bit(bigAritySupertypeClass) {
                    irClass.superTypes.any { it is IrSimpleType && it.arguments.size > BuiltInFunctionArity.BIG_ARITY }
                } or
                bit(collectionClass) { irClass.isCollectionSubClass }
    },
    IrElementClassifier(IrProperty::class, listOf(lateinitProperty, delegatedProperty)) {
        bit(lateinitProperty) { it.isLateinit } or bit(delegatedProperty) { it.isDelegated }
    },
    IrElementClassifier(IrVariable::class, listOf(lateinitVariable)) { bit(lateinitVariable) { it.isLateinit } },
    IrElementClassifier(IrGetField::class, listOf(lateinitFieldRead)) {
        bit(lateinitFieldRead) { it.symbol.owner.correspondingPropertySymbol?.owner?.isLateinit == true }
    },
    IrElementClassifier(IrConstructorCall::class, listOf(arrayConstructorWithInitializer)) {
        bit(arrayConstructorWithInitializer) {
            val constructor = it.symbol.owner
            constructor.parameters.size == 2 && constructor.constructedClass.name.asString().endsWith("Array")
        }
    },
    IrElementClassifier(IrWhileLoop::class, listOf(forLoopInnerWhile)) {
        bit(forLoopInnerWhile) { it.origin == IrStatementOrigin.FOR_LOOP_INNER_WHILE }
    },
    IrElementClassifier(IrTypeOperatorCall::class, listOf(samConversion)) {
        bit(samConversion) { it.operator == IrTypeOperator.SAM_CONVERSION }
    },
    IrElementClassifier(IrValueParameter::class, listOf(introducedAtParameter)) {
        bit(introducedAtParameter) { it.annotations.isNotEmpty() && it.hasAnnotation(StandardNames.FqNames.introducedAt) }
    },
)

private fun kinds(vararg kinds: KClass<out IrElement>) = FilePhaseTrigger(*kinds)
private fun features(vararg features: IrElementFeature) = FilePhaseTrigger(emptyList(), features.toList())

/**
 * For a file lowering, a condition that holds for every file the lowering changes or reports a diagnostic for.
 */
internal val jvmFilePhaseTriggers: Map<String, FilePhaseTrigger> = listOf(
    TypeAliasAnnotationMethodsLowering::class to kinds(IrTypeAlias::class),
    JvmVersionOverloadsLowering::class to features(introducedAtParameter),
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
    JvmDefaultConstructorLowering::class to features(primaryConstructorWithAllDefaults),
    JvmInterfacePrivateFieldsLowering::class to features(jvmInterface),
    InterfaceLowering::class to features(jvmInterface),
    InterfaceSuperCallsLowering::class to features(superCall),
    InterfaceDefaultCallsLowering::class to features(interfaceDefaultStubCall),
    TailCallOptimizationLowering::class to features(suspendFunction),
    EnumClassLowering::class to features(enumClass),
    EnumExternalEntriesLowering::class to features(enumEntriesCall),
    UniqueLoopLabelsLowering::class to kinds(IrLoop::class),
    FunctionNVarargBridgeLowering::class to features(invokeCall, bigAritySupertypeClass),
    JvmStaticInCompanionLowering::class to features(jvmStaticFunction, jvmStaticFunctionCall),
    ToArrayLowering::class to features(collectionClass),
    AdditionalClassAnnotationLowering::class to features(jvmInterface),
    ReplaceKFunctionInvokeWithFunctionInvoke::class to features(invokeCall),
    MakePropertyDelegateMethodsStaticLowering::class to features(propertyDelegateMethod, propertyDelegateMethodCall),
    ReplaceNumberToCharCallSitesLowering::class to features(toCharCall),
    RenameFieldsLowering::class to kinds(IrField::class),
).associate { it.first.java.simpleName to it.second }.also { check(classifiers.isNotEmpty()) }
