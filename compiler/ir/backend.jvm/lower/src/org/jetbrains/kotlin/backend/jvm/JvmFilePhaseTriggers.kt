/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.common.lower.ArrayConstructorLowering
import org.jetbrains.kotlin.backend.common.lower.ConstEvaluationLowering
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
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.hasEqualFqName
import org.jetbrains.kotlin.name.FqName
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

// The features below were added later than the ones above (generation 2).

private val implicitNotNull = IrElementFeature("implicit not-null check")

private val constFieldRead = IrElementFeature("read of const or Java static final field")
private val constGetterCall = IrElementFeature("call of getter of const property")
private val nameOfCallableOrEnumCall = IrElementFeature("call of name of callable or enum")
private val constArgumentsCall = IrElementFeature("call with only constant arguments", checkedForStaleness = false)
private val constConcatenation = IrElementFeature("concatenation of constants", checkedForStaleness = false)

private val suspendCall = IrElementFeature("suspend call")
private val suspendRawReference = IrElementFeature("raw reference to suspend function")

private val jvmStaticMemberReference = IrElementFeature("reference to @JvmStatic member")
private val repeatedAnnotations = IrElementFeature("repeated annotations")
private val repeatableAnnotationClass = IrElementFeature("@Repeatable annotation class")
private val inlineMemberCall = IrElementFeature("call of inline member, fake override or bridge to multifile part")

private val valueClassMention = IrElementFeature("value class in type, signature or declaration")

private val kCallableFqName = FqName("kotlin.reflect.KCallable")
private val enumFqName = FqName("kotlin.Enum")

private fun IrClass.inherits(fqName: FqName): Boolean =
    hasEqualFqName(fqName) || superTypes.any { it.classOrNull?.owner?.inherits(fqName) == true }

private fun IrProperty.isJvmStatic(): Boolean =
    hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) ||
            getter?.hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) == true ||
            setter?.hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) == true

private fun IrSymbolOwner.isJvmStaticMember(): Boolean = when (this) {
    is IrSimpleFunction -> isJvmStatic()
    is IrProperty -> isJvmStatic()
    else -> false
}

private fun IrClass.isValueClass(): Boolean = isValue || valueClassRepresentation != null

private fun IrType.mentionsValueClass(): Boolean = when (val classifier = (this as? IrSimpleType)?.classifier) {
    is IrClassSymbol -> classifier.owner.isValueClass()
    is IrTypeParameterSymbol -> classifier.owner.superTypes.any { it.mentionsValueClass() }
    else -> false
}

private fun IrFunction.signatureMentionsValueClass(): Boolean =
    returnType.mentionsValueClass() || parameters.any { it.type.mentionsValueClass() } || (parent as? IrClass)?.isValueClass() == true

private fun IrSimpleFunction.overridesFunctionMentioningValueClass(visited: MutableSet<IrSimpleFunction>): Boolean =
    overriddenSymbols.any {
        val overridden = it.owner
        visited.add(overridden) && (overridden.signatureMentionsValueClass() || overridden.overridesFunctionMentioningValueClass(visited))
    }

private val classifiers2 = listOf(
    IrElementClassifier(IrTypeOperatorCall::class, listOf(implicitNotNull), generation = 2) {
        bit(implicitNotNull) { it.operator == IrTypeOperator.IMPLICIT_NOTNULL }
    },
    IrElementClassifier(IrGetField::class, listOf(constFieldRead), generation = 2) {
        val field = it.symbol.owner
        bit(constFieldRead) {
            field.correspondingPropertySymbol?.owner?.isConst == true ||
                    field.isStatic && field.isFinal && field.origin == IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB
        }
    },
    IrElementClassifier(
        IrCall::class,
        listOf(constGetterCall, nameOfCallableOrEnumCall, constArgumentsCall, suspendCall, inlineMemberCall),
        generation = 2,
    ) { call ->
        val callee = call.symbol.owner
        val property = callee.correspondingPropertySymbol?.owner
        var constArguments = 0
        var otherArguments = 0
        for (argument in call.arguments) {
            if (argument is IrConst) constArguments++ else if (argument != null) otherArguments++
        }
        bit(constGetterCall) {
            property != null && (property.isConst || property.backingField?.origin == IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB)
        } or
                bit(nameOfCallableOrEnumCall) {
                    property != null && property.name.asString() == "name" && (callee.parent as? IrClass)?.let {
                        it.isEnumClass || it.inherits(enumFqName) || it.inherits(kCallableFqName)
                    } == true
                } or
                bit(constArgumentsCall) { otherArguments == 0 && constArguments in 1..2 } or
                bit(suspendCall) { callee.isSuspend } or
                bit(inlineMemberCall) {
                    callee.isInline &&
                            (callee.dispatchReceiverParameter != null || callee.isFakeOverride || callee.multifileFacadePartMember != null)
                }
    },
    IrElementClassifier(IrStringConcatenation::class, listOf(constConcatenation), generation = 2) { concatenation ->
        bit(constConcatenation) { concatenation.arguments.all { it is IrConst } }
    },
    IrElementClassifier(IrRawFunctionReference::class, listOf(suspendRawReference), generation = 2) {
        bit(suspendRawReference) { (it.symbol.owner as? IrSimpleFunction)?.isSuspend == true }
    },
    IrElementClassifier(IrMemberAccessExpression::class, listOf(jvmStaticMemberReference), generation = 2) {
        // Calls are covered by jvmStaticFunctionCall.
        bit(jvmStaticMemberReference) { it !is IrCall && it.symbol.owner.isJvmStaticMember() }
    },
    IrElementClassifier(IrRichPropertyReference::class, listOf(jvmStaticMemberReference), generation = 2) {
        bit(jvmStaticMemberReference) { it.reflectionTargetSymbol?.owner?.isJvmStaticMember() == true }
    },
    IrElementClassifier(IrMutableAnnotationContainer::class, listOf(repeatedAnnotations), generation = 2) { container ->
        val annotations = container.annotations
        bit(repeatedAnnotations) {
            annotations.size >= 2 && annotations.indices.any { i -> (0 until i).any { annotations[it].classSymbol == annotations[i].classSymbol } }
        }
    },
    IrElementClassifier(IrClass::class, listOf(repeatableAnnotationClass), generation = 2) {
        bit(repeatableAnnotationClass) { it.kind == ClassKind.ANNOTATION_CLASS && it.hasAnnotation(StandardNames.FqNames.repeatable) }
    },
)

// A superset of what JvmInlineClassLowering looks at: it replaces the functions that MemoizedInlineClassReplacements gives
// a replacement for (functions of a value class and functions with a value class in the signature), the calls and references
// of such functions, the overridden symbols of the functions that override them, comparisons and field reads of values
// of value class type, and it renames the variables and parameters of such types and drops @JvmExposeBoxed.
private val valueClassClassifiers = listOf(
    IrElementClassifier(IrExpression::class, listOf(valueClassMention), generation = 3) { expression ->
        bit(valueClassMention) {
            expression.type.mentionsValueClass() ||
                    expression is IrFunctionAccessExpression && expression.symbol.owner.signatureMentionsValueClass() ||
                    expression is IrRawFunctionReference && expression.symbol.owner.signatureMentionsValueClass()
        }
    },
    IrElementClassifier(IrFunction::class, listOf(valueClassMention), generation = 3) { function ->
        bit(valueClassMention) {
            function.signatureMentionsValueClass() ||
                    function.annotations.isNotEmpty() && function.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME) ||
                    function is IrSimpleFunction && function.overriddenSymbols.isNotEmpty() &&
                    function.overridesFunctionMentioningValueClass(hashSetOf())
        }
    },
    IrElementClassifier(IrValueDeclaration::class, listOf(valueClassMention), generation = 3) {
        bit(valueClassMention) { it.type.mentionsValueClass() }
    },
    IrElementClassifier(IrField::class, listOf(valueClassMention), generation = 3) {
        bit(valueClassMention) { it.type.mentionsValueClass() }
    },
    IrElementClassifier(IrClass::class, listOf(valueClassMention), generation = 3) {
        bit(valueClassMention) {
            it.isValueClass() || it.annotations.isNotEmpty() && it.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME)
        }
    },
)

private fun kinds(vararg kinds: KClass<out IrElement>) = FilePhaseTrigger(*kinds)
private fun features(vararg features: IrElementFeature) = FilePhaseTrigger(emptyList(), features.toList())
private fun features(generation: Int, vararg features: IrElementFeature) =
    FilePhaseTrigger(emptyList(), features.toList(), generation)

/**
 * For a module lowering that is a file lowering, a condition that holds for every file the lowering changes.
 */
internal val jvmModulePhaseTriggers: Map<String, FilePhaseTrigger> = listOf(
    JvmStaticInObjectLowering::class to features(2, jvmStaticFunction, jvmStaticFunctionCall, jvmStaticMemberReference),
    RepeatedAnnotationLowering::class to features(2, repeatedAnnotations, repeatableAnnotationClass),
    ResolveInlineCalls::class to features(2, inlineMemberCall),
).associate { it.first.java.simpleName to it.second }.also { check(classifiers2.isNotEmpty() && valueClassClassifiers.isNotEmpty()) }

/**
 * For a file lowering, a condition that holds for every file the lowering changes or reports a diagnostic for.
 */
internal val jvmFilePhaseTriggers: Map<String, FilePhaseTrigger> = listOf(
    ConstEvaluationLowering::class to features(
        2, constFieldRead, constGetterCall, nameOfCallableOrEnumCall, constArgumentsCall, constConcatenation
    ),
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
    JvmInlineClassLowering::class to features(3, valueClassMention),
    JvmTailrecCheckerLowering::class to features(tailrecFunction),
    JvmTailrecLowering::class to features(tailrecFunction),
    JvmReturnableBlockLowering::class to kinds(IrReturnableBlock::class),
    JvmDefaultConstructorLowering::class to features(primaryConstructorWithAllDefaults),
    JvmInterfacePrivateFieldsLowering::class to features(jvmInterface),
    InterfaceLowering::class to features(jvmInterface),
    InterfaceSuperCallsLowering::class to features(superCall),
    InterfaceDefaultCallsLowering::class to features(interfaceDefaultStubCall),
    TailCallOptimizationLowering::class to features(suspendFunction),
    AddContinuationLowering::class to features(2, suspendFunction, suspendCall, suspendRawReference),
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
    JvmArgumentNullabilityAssertionsLowering::class to features(2, implicitNotNull),
    RenameFieldsLowering::class to kinds(IrField::class),
).associate { it.first.java.simpleName to it.second }.also { check(classifiers.isNotEmpty()) }
