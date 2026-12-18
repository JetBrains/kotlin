/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.ir.isArrayOfOrArrayDotOf
import org.jetbrains.kotlin.backend.common.lower.ArrayConstructorLowering
import org.jetbrains.kotlin.backend.common.lower.ConstEvaluationLowering
import org.jetbrains.kotlin.backend.common.lower.FlattenStringConcatenationLowering
import org.jetbrains.kotlin.backend.common.lower.RangeContainsLowering
import org.jetbrains.kotlin.backend.common.lower.loops.ForLoopsLowering
import org.jetbrains.kotlin.backend.common.phaser.LoweringPhase
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.ir.isEnumClassWhichRequiresExternalEntries
import org.jetbrains.kotlin.backend.jvm.ir.isInlineClass
import org.jetbrains.kotlin.backend.jvm.ir.isJvmInterface
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.builtins.functions.BuiltInFunctionArity
import org.jetbrains.kotlin.config.phaser.NamedCompilerPhase
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.evaluation.IrConstFieldInliner
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.getClass
import org.jetbrains.kotlin.ir.types.getPrimitiveType
import org.jetbrains.kotlin.ir.types.isNumber
import org.jetbrains.kotlin.ir.types.isStringClassType
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.util.OperatorNameConventions
import java.util.EnumSet

internal enum class LoweringTrigger(vararg val loweringClasses: Class<out FileLoweringPass>) {
    CONST_EVALUATION(ConstEvaluationLowering::class.java),
    ANNOTATION_INSTANTIATION(
        JvmAnnotationImplementationLowering::class.java,
        // The implementation constructor can copy default values from another file.
        JvmInventNamesForLocalClasses::class.java,
        FunctionReferenceLowering::class.java,
        JvmBuiltInsLowering::class.java,
        IndyLambdaMetafactoryLowering::class.java,
        JvmArgumentNullabilityAssertionsLowering::class.java,
        MappedEnumWhenLowering::class.java,
        PropertyReferenceLowering::class.java,
        PrepareCallableReferencesForInlining::class.java,
        FlattenStringConcatenationLowering::class.java,
        FunctionNVarargBridgeLowering::class.java,
        JvmDefaultParameterInjector::class.java,
        VarargLowering::class.java,
        JvmStringConcatenationLowering::class.java,
        StaticCallableReferenceLowering::class.java,
        RecordEnclosingMethodsLowering::class.java,
        MoveOrCopyCompanionObjectFieldsLowering::class.java,
        UniqueLoopLabelsLowering::class.java,
        JvmDefaultParameterCleaner::class.java,
        FakeLocalVariablesForBytecodeInlinerLowering::class.java,
        ObjectClassLowering::class.java,
        AssertionLowering::class.java,
    ),
    POLYMORPHIC_SIGNATURE_CALL(PolymorphicSignatureLowering::class.java, VarargLowering::class.java),
    LATEINIT(JvmLateinitLowering::class.java),
    NESTED_CLASS(JvmInventNamesForLocalClasses::class.java),
    DIRECT_INVOKE(DirectInvokeLowering::class.java, JvmReturnableBlockLowering::class.java, UniqueLoopLabelsLowering::class.java),
    RICH_CALLABLE_REFERENCE(
        JvmInventNamesForLocalClasses::class.java,
        FunctionReferenceLowering::class.java,
        IndyLambdaMetafactoryLowering::class.java,
        PropertyReferenceLowering::class.java,
        PrepareCallableReferencesForInlining::class.java,
        FunctionNVarargBridgeLowering::class.java,
        StaticCallableReferenceLowering::class.java,
        RecordEnclosingMethodsLowering::class.java,
        FakeLocalVariablesForBytecodeInlinerLowering::class.java,
        PatchLambdaOffsetsLowering::class.java,
    ),
    SUSPEND(
        // Continuations and the wrapper generated for suspend main need local class names.
        JvmInventNamesForLocalClasses::class.java,
        SuspendLambdaLowering::class.java,
        TailCallOptimizationLowering::class.java,
        AddContinuationLowering::class.java,
        FunctionNVarargBridgeLowering::class.java,
        StaticCallableReferenceLowering::class.java,
        RecordEnclosingMethodsLowering::class.java,
        FakeLocalVariablesForBytecodeInlinerLowering::class.java,
    ),
    OPTIMIZABLE_DELEGATED_PROPERTY(
        PropertyReferenceDelegationLowering::class.java,
        SingletonOrConstantDelegationLowering::class.java,
        JvmReturnableBlockLowering::class.java,
        MakePropertyDelegateMethodsStaticLowering::class.java,
        UniqueLoopLabelsLowering::class.java,
    ),
    ARRAY_CONSTRUCTOR_CALL(
        ArrayConstructorLowering::class.java,
        JvmReturnableBlockLowering::class.java,
        UniqueLoopLabelsLowering::class.java,
    ),
    OBJECT_LITERAL(AnonymousObjectSuperConstructorLowering::class.java),

    /**
     * Duplicates which calls [JvmBuiltInsLowering] replaces. The calls of static members of collection interfaces are recognized
     * by the same table that the lowering uses, [org.jetbrains.kotlin.backend.jvm.JvmSymbols.mappedCollectionStaticMembers].
     */
    JVM_BUILTIN_CALL(JvmBuiltInsLowering::class.java),

    /** Duplicates which `when` expressions [MappedEnumWhenLowering] changes: the ones whose subject has an enum type. */
    ENUM_WHEN(MappedEnumWhenLowering::class.java),
    INTRODUCED_AT_PARAMETER(JvmVersionOverloadsLowering::class.java),
    LOCAL_DELEGATED_PROPERTY(PropertyReferenceLowering::class.java),
    STRING_CONCATENATION(FlattenStringConcatenationLowering::class.java, JvmStringConcatenationLowering::class.java),
    LARGE_ARITY(FunctionNVarargBridgeLowering::class.java),
    DEFAULT_PARAMETER(
        JvmDefaultParameterInjector::class.java,
        VarargLowering::class.java,
        JvmOverloadsAnnotationLowering::class.java,
        JvmDefaultParameterCleaner::class.java,
    ),
    OMITTED_ARGUMENT(JvmDefaultParameterInjector::class.java, VarargLowering::class.java),
    VARARG(VarargLowering::class.java),
    ANNOTATED_TYPE_ALIAS(TypeAliasAnnotationMethodsLowering::class.java),
    OBJECT_DECLARATION(MoveOrCopyCompanionObjectFieldsLowering::class.java, ObjectClassLowering::class.java),
    LOOP(UniqueLoopLabelsLowering::class.java),
    MAIN_FUNCTION(MainMethodGenerationLowering::class.java),
    INLINE_FUNCTION(FakeLocalVariablesForBytecodeInlinerLowering::class.java),
    IN_CALL(RangeContainsLowering::class.java),
    FOR_LOOP(
        ForLoopsLowering::class.java,
        FlattenStringConcatenationLowering::class.java,
        JvmStringConcatenationLowering::class.java,
        UniqueLoopLabelsLowering::class.java,
    ),
    COLLECTION_SUBCLASS(CollectionStubMethodLowering::class.java, ToArrayLowering::class.java),
    SAM_CONVERSION(
        FunctionReferenceLowering::class.java,
        JvmSingleAbstractMethodLowering::class.java,
        IndyLambdaMetafactoryLowering::class.java,
        FunctionNVarargBridgeLowering::class.java,
        StaticCallableReferenceLowering::class.java,
        RecordEnclosingMethodsLowering::class.java,
        FakeLocalVariablesForBytecodeInlinerLowering::class.java,
    ),
    TAILREC(JvmTailrecCheckerLowering::class.java, JvmTailrecLowering::class.java, UniqueLoopLabelsLowering::class.java),
    ASSERT_CALL(JvmReturnableBlockLowering::class.java, UniqueLoopLabelsLowering::class.java, AssertionLowering::class.java),
    RETURNABLE_BLOCK(JvmReturnableBlockLowering::class.java, UniqueLoopLabelsLowering::class.java),
    LOCAL_DECLARATIONS(JvmLocalDeclarationsLowering::class.java),
    ALL_DEFAULT_PRIMARY_CONSTRUCTOR(JvmDefaultConstructorLowering::class.java),
    JVM_INTERFACE(
        // FunctionReferenceLowering records the members of fun interfaces and suspend function interfaces.
        FunctionReferenceLowering::class.java,
        JvmInterfacePrivateFieldsLowering::class.java,
        InterfaceLowering::class.java,
        AdditionalClassAnnotationLowering::class.java,
    ),
    ANNOTATION_CLASS(AnnotationLowering::class.java),
    INTERFACE_SUPER_CALL(InterfaceSuperCallsLowering::class.java),
    INNER_CLASS(
        JvmInnerClassesLowering::class.java,
        JvmInnerClassesMemberBodyLowering::class.java,
        JvmInnerClassConstructorCallsLowering::class.java,
    ),
    ENUM_CLASS(EnumClassLowering::class.java),

    /**
     * Duplicates the condition of [EnumExternalEntriesLowering] on the calls of `entries`, and over-approximates the calls that references
     * to `entries` turn into by all such references.
     */
    ENUM_ENTRIES_CALL(EnumExternalEntriesLowering::class.java),

    /** Shares [isJvmStaticInCompanion] with the lowering, but duplicates its condition on the calls of protected members of companions. */
    JVM_STATIC(JvmStaticInCompanionLowering::class.java),
    IMPLICIT_NOTNULL(JvmArgumentNullabilityAssertionsLowering::class.java),

    /** Duplicates which calls [ReplaceKFunctionInvokeWithFunctionInvoke] changes. */
    KFUNCTION_INVOKE(ReplaceKFunctionInvokeWithFunctionInvoke::class.java),
    NUMBER_TO_CHAR_CALL(ReplaceNumberToCharCallSitesLowering::class.java),
}

internal var IrFile.loweringTriggers: EnumSet<LoweringTrigger>? by irAttribute(copyByDefault = false)
    private set

private val CLONE_NAME = Name.identifier("clone")

// The functions that JvmBuiltInsLowering replaces with JVM 8 methods, by their names and parent classes: `kotlin.compareTo` on unsigned
// types, and the keys of `jvm8builtInReplacements`.
private val JVM_BUILTIN_REPLACEMENT_NAMES = setOf("compareTo", "div", "rem", "toString")
private val JVM_BUILTIN_REPLACEMENT_CLASSES = setOf("kotlin.CompareToKt", "kotlin.UInt", "kotlin.ULong")

internal class CollectLoweringTriggers(private val context: JvmBackendContext) : FileLoweringPass {
    override fun lower(irFile: IrFile) {
        val collector = LoweringTriggerCollector(context, irFile)
        irFile.acceptChildrenVoid(collector)
        irFile.loweringTriggers = collector.triggers
    }
}

private class LoweringTriggerCollector(context: JvmBackendContext, irFile: IrFile) : IrVisitorVoid() {
    val triggers: EnumSet<LoweringTrigger> = EnumSet.noneOf(LoweringTrigger::class.java)

    private val irBuiltIns: IrBuiltIns = context.irBuiltIns
    private val mappedCollectionStaticMembers = context.symbols.mappedCollectionStaticMembers

    private val arrayClass = irBuiltIns.arrayClass
    private val constFieldInliner = IrConstFieldInliner(irFile, inlineConstTracker = null)
    private val primitiveArrayClasses = irBuiltIns.primitiveArraysToPrimitiveTypes.keys
    private val readOnlyCollectionClasses =
        setOf(irBuiltIns.iterableClass, irBuiltIns.iteratorClass, irBuiltIns.mapClass, irBuiltIns.mapEntryClass)
    private val collectionSubtypes = hashMapOf<IrClass, Boolean>()
    private val classesWithNonAbstractMembers = hashMapOf<IrClass, Boolean>()

    override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
    }

    override fun visitClass(declaration: IrClass) {
        if (declaration.isJvmInterface) triggers += LoweringTrigger.JVM_INTERFACE
        if (declaration.isInterface) triggers += LoweringTrigger.INTERFACE_SUPER_CALL
        when (declaration.kind) {
            ClassKind.OBJECT -> triggers += LoweringTrigger.OBJECT_DECLARATION
            ClassKind.ENUM_CLASS -> triggers += LoweringTrigger.ENUM_CLASS
            ClassKind.ANNOTATION_CLASS -> triggers += LoweringTrigger.ANNOTATION_CLASS
            else -> {}
        }
        if (declaration.parent !is IrFile) triggers += LoweringTrigger.NESTED_CLASS
        if (declaration.superTypes.any { it is IrSimpleType && it.arguments.size >= BuiltInFunctionArity.BIG_ARITY }) {
            triggers += LoweringTrigger.LARGE_ARITY
        }
        if (declaration.isInner) triggers += LoweringTrigger.INNER_CLASS
        if (!declaration.isInterface && declaration.isCollectionSubtype()) triggers += LoweringTrigger.COLLECTION_SUBCLASS
        if (declaration.mayGetDefaultConstructor()) triggers += LoweringTrigger.ALL_DEFAULT_PRIMARY_CONSTRUCTOR
        super.visitClass(declaration)
    }

    override fun visitFunction(declaration: IrFunction) {
        if (declaration.isInline) triggers += LoweringTrigger.INLINE_FUNCTION
        super.visitFunction(declaration)
    }

    override fun visitSimpleFunction(declaration: IrSimpleFunction) {
        if (declaration.name.asString() == "main" || declaration.hasAnnotation(JvmStandardClassIds.Annotations.JvmName)) {
            triggers += LoweringTrigger.MAIN_FUNCTION
        }
        if (declaration.isSuspend) triggers += LoweringTrigger.SUSPEND
        if (declaration.isTailrec) triggers += LoweringTrigger.TAILREC
        if (declaration.isFakeOverride && declaration.mayInheritInterfaceImplementation()) {
            triggers += LoweringTrigger.INTERFACE_SUPER_CALL
        }
        if (declaration.isJvmStaticInCompanion()) triggers += LoweringTrigger.JVM_STATIC
        super.visitSimpleFunction(declaration)
    }

    override fun visitTypeAlias(declaration: IrTypeAlias) {
        if (declaration.annotations.isNotEmpty()) triggers += LoweringTrigger.ANNOTATED_TYPE_ALIAS
        super.visitTypeAlias(declaration)
    }

    override fun visitProperty(declaration: IrProperty) {
        if (declaration.isLateinit && !declaration.isFakeOverride) triggers += LoweringTrigger.LATEINIT
        if (declaration.mayHaveOptimizableDelegate()) triggers += LoweringTrigger.OPTIMIZABLE_DELEGATED_PROPERTY
        if (declaration.isJvmStaticInCompanion()) triggers += LoweringTrigger.JVM_STATIC
        super.visitProperty(declaration)
    }

    override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty) {
        triggers += LoweringTrigger.LOCAL_DELEGATED_PROPERTY
        if (declaration.delegate?.initializer is IrRichPropertyReference) triggers += LoweringTrigger.OPTIMIZABLE_DELEGATED_PROPERTY
        super.visitLocalDelegatedProperty(declaration)
    }

    override fun visitValueParameter(declaration: IrValueParameter) {
        if (declaration.hasDefaultValue()) triggers += LoweringTrigger.DEFAULT_PARAMETER
        if (declaration.hasAnnotation(StandardNames.FqNames.introducedAt)) triggers += LoweringTrigger.INTRODUCED_AT_PARAMETER
        super.visitValueParameter(declaration)
    }

    override fun visitVariable(declaration: IrVariable) {
        if (declaration.isLateinit) triggers += LoweringTrigger.LATEINIT
        super.visitVariable(declaration)
    }

    override fun visitGetField(expression: IrGetField) {
        val field = expression.symbol.owner
        if (field.correspondingPropertySymbol?.owner?.isLateinit == true) triggers += LoweringTrigger.LATEINIT
        if (LoweringTrigger.CONST_EVALUATION !in triggers && isConstField(field)) triggers += LoweringTrigger.CONST_EVALUATION
        super.visitGetField(expression)
    }

    override fun visitStringConcatenation(expression: IrStringConcatenation) {
        triggers += LoweringTrigger.STRING_CONCATENATION
        if (LoweringTrigger.CONST_EVALUATION !in triggers && expression.arguments.all { it is IrConst }) {
            triggers += LoweringTrigger.CONST_EVALUATION
        }
        super.visitStringConcatenation(expression)
    }

    override fun visitLoop(loop: IrLoop) {
        triggers += LoweringTrigger.LOOP
        super.visitLoop(loop)
    }

    override fun visitBlock(expression: IrBlock) {
        if (expression.origin == IrStatementOrigin.OBJECT_LITERAL) triggers += LoweringTrigger.OBJECT_LITERAL
        if (expression is IrReturnableBlock) triggers += LoweringTrigger.RETURNABLE_BLOCK
        when (expression.origin) {
            IrStatementOrigin.FOR_LOOP -> triggers += LoweringTrigger.FOR_LOOP
            IrStatementOrigin.WHEN -> if (expression.isWhenWithEnumSubject()) triggers += LoweringTrigger.ENUM_WHEN
        }
        super.visitBlock(expression)
    }

    override fun visitVararg(expression: IrVararg) {
        triggers += LoweringTrigger.VARARG
        super.visitVararg(expression)
    }

    override fun visitTypeOperator(expression: IrTypeOperatorCall) {
        if (expression.operator == IrTypeOperator.IMPLICIT_NOTNULL) triggers += LoweringTrigger.IMPLICIT_NOTNULL
        if (expression.operator == IrTypeOperator.SAM_CONVERSION) {
            triggers += LoweringTrigger.SAM_CONVERSION
            val samClass = expression.typeOperand.classOrNull?.owner
            if (samClass == null || samClass.functions.any { it.isSuspend }) triggers += LoweringTrigger.SUSPEND
            if (samClass == null || samClass.hasNonAbstractMembers()) triggers += LoweringTrigger.INTERFACE_SUPER_CALL
        }
        super.visitTypeOperator(expression)
    }

    override fun visitRichFunctionReference(expression: IrRichFunctionReference) {
        triggers += LoweringTrigger.RICH_CALLABLE_REFERENCE
        val samClass = expression.type.classOrNull?.owner
        if (samClass == null || samClass.isCollectionSubtype()) triggers += LoweringTrigger.COLLECTION_SUBCLASS
        if (samClass == null || samClass.hasNonAbstractMembers()) triggers += LoweringTrigger.INTERFACE_SUPER_CALL
        if (expression.boundValues.any { it.type.isKFunction() || it.type.isKSuspendFunction() }) {
            triggers += LoweringTrigger.KFUNCTION_INVOKE
        }
        super.visitRichFunctionReference(expression)
    }

    override fun visitRichPropertyReference(expression: IrRichPropertyReference) {
        // PrepareCallableReferencesForInlining can turn a property reference into a function reference.
        triggers += LoweringTrigger.RICH_CALLABLE_REFERENCE
        if ((expression.reflectionTargetSymbol?.owner as? IrProperty)?.getter?.name == SpecialNames.ENUM_GET_ENTRIES) {
            triggers += LoweringTrigger.ENUM_ENTRIES_CALL
        }
        super.visitRichPropertyReference(expression)
    }

    override fun visitFunctionReference(expression: IrFunctionReference) {
        recordReferencedFunction(expression.symbol.owner)
        super.visitFunctionReference(expression)
    }

    override fun visitRawFunctionReference(expression: IrRawFunctionReference) {
        recordReferencedFunction(expression.symbol.owner)
        super.visitRawFunctionReference(expression)
    }

    override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
        if (expression.arguments.any { it == null }) triggers += LoweringTrigger.OMITTED_ARGUMENT
        super.visitFunctionAccess(expression)
    }

    override fun visitConstructorCall(expression: IrConstructorCall) {
        if (expression.type.classOrNull?.owner?.isAnnotationClass == true) triggers += LoweringTrigger.ANNOTATION_INSTANTIATION
        if (expression.isArrayConstructorCallWithInitializer()) triggers += LoweringTrigger.ARRAY_CONSTRUCTOR_CALL
        recordReferencedFunction(expression.symbol.owner)
        super.visitConstructorCall(expression)
    }

    override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) {
        recordReferencedFunction(expression.symbol.owner)
        super.visitDelegatingConstructorCall(expression)
    }

    override fun visitCall(expression: IrCall) {
        if (expression.arguments.size >= BuiltInFunctionArity.BIG_ARITY) triggers += LoweringTrigger.LARGE_ARITY
        val callee = expression.symbol.owner
        if (LoweringTrigger.CONST_EVALUATION !in triggers && expression.mayNeedConstEvaluation()) {
            triggers += LoweringTrigger.CONST_EVALUATION
        }
        if (expression.origin == IrStatementOrigin.IN || expression.origin == IrStatementOrigin.NOT_IN) {
            triggers += LoweringTrigger.IN_CALL
        }
        if (expression.isPolymorphicCall()) triggers += LoweringTrigger.POLYMORPHIC_SIGNATURE_CALL
        if (LoweringTrigger.JVM_BUILTIN_CALL !in triggers && expression.isJvmBuiltInCall()) triggers += LoweringTrigger.JVM_BUILTIN_CALL
        if (expression.isKFunctionInvokeCall()) triggers += LoweringTrigger.KFUNCTION_INVOKE
        if (expression.superQualifierSymbol?.owner?.isInterface == true) triggers += LoweringTrigger.INTERFACE_SUPER_CALL
        if (callee.visibility == DescriptorVisibilities.PROTECTED && (callee.parent as? IrClass)?.isCompanion == true) {
            triggers += LoweringTrigger.JVM_STATIC
        }
        recordReferencedFunction(callee)
        when (callee.name) {
            OperatorNameConventions.INVOKE -> {
                if (expression.arguments.firstOrNull() is IrRichFunctionReference && expression.symbol.isFunctionalTypeInvoke) {
                    triggers += LoweringTrigger.DIRECT_INVOKE
                }
            }
            OperatorNameConventions.PLUS -> if (expression.type.isStringClassType()) triggers += LoweringTrigger.STRING_CONCATENATION
            OperatorNameConventions.TO_STRING -> triggers += LoweringTrigger.STRING_CONCATENATION
            OperatorNameConventions.TO_CHAR -> {
                if ((callee.resolveFakeOverride() ?: callee).dispatchReceiverParameter?.type?.isNumber() == true) {
                    triggers += LoweringTrigger.NUMBER_TO_CHAR_CALL
                }
            }
            SpecialNames.ENUM_GET_ENTRIES -> {
                if ((callee.parent as? IrClass)?.isEnumClassWhichRequiresExternalEntries() == true) {
                    triggers += LoweringTrigger.ENUM_ENTRIES_CALL
                }
            }
        }
        when (callee.name.asString()) {
            "<get-isInitialized>" -> triggers += LoweringTrigger.LATEINIT
            "assert" -> triggers += LoweringTrigger.ASSERT_CALL
        }
        super.visitCall(expression)
    }

    // The calls that JvmBuiltInsLowering replaces: see JVM_BUILTIN_REPLACEMENT_NAMES, the static members of collection interfaces,
    // `arrayOf` and `emptyArray`.
    private fun IrCall.isJvmBuiltInCall(): Boolean {
        val callee = symbol.owner
        return callee.name.asString() in JVM_BUILTIN_REPLACEMENT_NAMES &&
                callee.parent.fqNameForIrSerialization.asString() in JVM_BUILTIN_REPLACEMENT_CLASSES ||
                callee.dispatchReceiverParameter == null && (callee.parent as? IrClass)?.classId in mappedCollectionStaticMembers ||
                callee.isArrayOfOrArrayDotOf() ||
                callee.isEmptyArray()
    }

    private fun recordReferencedFunction(function: IrFunction) {
        if (function.isSuspend) triggers += LoweringTrigger.SUSPEND
        if (function is IrConstructor && function.constructedClass.isInner) triggers += LoweringTrigger.INNER_CLASS
    }

    private fun IrConstructorCall.isArrayConstructorCallWithInitializer(): Boolean {
        val constructor = symbol.owner
        if (constructor.parameters.size != 2) return false
        val constructedClass = constructor.constructedClass.symbol
        return constructedClass == arrayClass || constructedClass in primitiveArrayClasses
    }

    // The calls that ReplaceKFunctionInvokeWithFunctionInvoke changes: `invoke` of a `KFunction` type, and `invoke` of a function type
    // called on a `KFunction`.
    private fun IrCall.isKFunctionInvokeCall(): Boolean {
        val callee = symbol.owner
        if (callee.name != OperatorNameConventions.INVOKE) return false
        val parentClass = callee.parent as? IrClass ?: return false
        val receiverType = dispatchReceiver?.type
        return parentClass.defaultType.isKFunction() || parentClass.defaultType.isKSuspendFunction() ||
                receiverType != null && (receiverType.isKFunction() || receiverType.isKSuspendFunction())
    }

    private fun isConstField(field: IrField?): Boolean =
        field != null && with(constFieldInliner) { field.isMarkedAsConst() }

    private fun IrCall.mayNeedConstEvaluation(): Boolean {
        val callee = symbol.owner
        val property = callee.correspondingPropertySymbol?.owner
        if (isConstField(property?.backingField)) return true
        if ((property?.name ?: callee.name).asString() == "name" &&
            (dispatchReceiver is IrRichCallableReference<*> || dispatchReceiver is IrGetEnumValue)
        ) return true

        // Folding is bottom-up. If an operand needs folding first, visiting it will trigger the phase.
        return arguments.all { it == null || it is IrConst } && arguments.any { it != null } &&
                type.canBeFoldedToConstant() && callee.getPackageFragment().packageFqName.startsWith(StandardNames.BUILT_INS_PACKAGE_NAME)
    }

    private fun IrType.canBeFoldedToConstant(): Boolean = getPrimitiveType() != null || isStringClassType() || isUnsigned()

    private fun IrProperty.mayHaveOptimizableDelegate(): Boolean =
        isDelegated && !isFakeOverride && when (val delegate = backingField?.initializer?.expression) {
            is IrRichPropertyReference -> getRichPropertyReferenceForOptimizableDelegatedProperty() != null
            // ConstEvaluationLowering can fold the delegate itself or the receiver of a default getter.
            is IrGetField, is IrStringConcatenation -> true
            is IrCall -> delegate.symbol.owner.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || delegate.type.canBeFoldedToConstant()
            else -> getSingletonOrConstantForOptimizableDelegatedProperty() != null
        }

    private fun IrClass.isCollectionSubtype(): Boolean =
        collectionSubtypes.getOrPut(this) {
            symbol in readOnlyCollectionClasses || superTypes.any { it.classOrNull?.owner?.isCollectionSubtype() == true }
        }

    private fun IrClass.hasNonAbstractMembers(): Boolean =
        classesWithNonAbstractMembers.getOrPut(this) {
            declarations.any { member ->
                when (member) {
                    is IrSimpleFunction -> member.modality != Modality.ABSTRACT && !member.isMethodOfAny()
                    is IrProperty -> listOfNotNull(member.getter, member.setter).any { it.modality != Modality.ABSTRACT }
                    else -> false
                }
            }
        }

    private fun IrBlock.isWhenWithEnumSubject(): Boolean {
        if (statements.size != 2 || statements[1] !is IrWhen) return false
        val subject = statements[0] as? IrVariable ?: return false
        return subject.type.getClass()?.kind == ClassKind.ENUM_CLASS
    }

    private fun IrSimpleFunction.mayInheritInterfaceImplementation(): Boolean =
        name == CLONE_NAME || !isMethodOfAny() && overriddenSymbols.any {
            it.owner.modality != Modality.ABSTRACT && it.owner.parentClassOrNull?.isInterface == true
        }

    private fun IrClass.mayGetDefaultConstructor(): Boolean {
        if (kind != ClassKind.CLASS || isInlineClass || isInner || modality == Modality.SEALED) return false
        val primaryConstructor = primaryConstructor ?: return false
        return !DescriptorVisibilities.isPrivate(primaryConstructor.visibility) &&
                primaryConstructor.parameters.isNotEmpty() &&
                primaryConstructor.parameters.all { it.hasDefaultValue() }
    }
}

internal fun List<NamedCompilerPhase<JvmBackendContext, IrFile, IrFile>>.gatedByLoweringTriggers(): List<NamedCompilerPhase<JvmBackendContext, IrFile, IrFile>> =
    map { phase ->
        @Suppress("UNCHECKED_CAST")
        val loweringPhase = phase as? LoweringPhase<JvmBackendContext, IrFile, FileLoweringPass> ?: return@map phase
        val triggers = LoweringTrigger.entries.filterTo(EnumSet.noneOf(LoweringTrigger::class.java)) {
            loweringPhase.loweringClass in it.loweringClasses
        }
        if (triggers.isEmpty()) phase else TriggerGatedFileLoweringPhase(loweringPhase, triggers)
    }

private class TriggerGatedFileLoweringPhase(
    phase: LoweringPhase<JvmBackendContext, IrFile, FileLoweringPass>,
    private val triggers: Set<LoweringTrigger>,
) : LoweringPhase<JvmBackendContext, IrFile, FileLoweringPass>(phase.loweringClass, phase.createLoweringPass) {
    override fun phaseBody(context: JvmBackendContext, input: IrFile): IrFile {
        val fileTriggers = input.loweringTriggers
        if (fileTriggers == null || triggers.any { it in fileTriggers }) {
            createLoweringPass(context).lower(input)
        }
        return input
    }
}
