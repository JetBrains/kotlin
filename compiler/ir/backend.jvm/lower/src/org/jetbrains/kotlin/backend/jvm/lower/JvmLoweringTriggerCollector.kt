/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.ir.isArrayOfOrArrayDotOf
import org.jetbrains.kotlin.backend.common.lower.optimizations.parseElvis
import org.jetbrains.kotlin.backend.common.lower.optimizations.parseSafeCall
import org.jetbrains.kotlin.backend.jvm.*
import org.jetbrains.kotlin.backend.jvm.ir.constantValue
import org.jetbrains.kotlin.backend.jvm.ir.getJvmNameFromAnnotation
import org.jetbrains.kotlin.backend.jvm.ir.isEnumClassWhichRequiresExternalEntries
import org.jetbrains.kotlin.backend.jvm.ir.isInlineFunctionCall
import org.jetbrains.kotlin.backend.jvm.ir.isInlineOnly
import org.jetbrains.kotlin.backend.jvm.ir.isJvmInterface
import org.jetbrains.kotlin.backend.jvm.ir.isSimpleFunctionCompiledToJvmDefault
import org.jetbrains.kotlin.backend.jvm.ir.isSyntheticSingleton
import org.jetbrains.kotlin.backend.jvm.lower.JvmLoweringTrigger.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.builtins.functions.BuiltInFunctionArity
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.JVMAssertionsMode
import org.jetbrains.kotlin.config.JvmWhenGenerationScheme
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.defaultArgumentsDispatchFunction
import org.jetbrains.kotlin.ir.defaultArgumentsOriginalFunction
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.JvmStandardClassIds.JVM_OVERLOADS_FQ_NAME
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.resolve.jvm.JAVA_METHOD_HANDLE_FQ_NAME
import org.jetbrains.kotlin.resolve.jvm.JAVA_VAR_HANDLE_FQ_NAME
import org.jetbrains.kotlin.types.expressions.OperatorConventions
import org.jetbrains.kotlin.util.OperatorNameConventions
import org.jetbrains.org.objectweb.asm.Opcodes
import java.util.EnumSet

/** Snapshot taken before TypeAliasAnnotationMethodsLowering. Later phases may introduce new triggers. */
internal var IrFile.jvmLoweringTriggers: Set<JvmLoweringTrigger>? by irAttribute(copyByDefault = false)
    private set

internal class JvmLoweringTriggerCollector(private val context: JvmBackendContext) : FileLoweringPass {
    override fun lower(irFile: IrFile) {
        irFile.jvmLoweringTriggers = collect(irFile)
    }

    /** Collects candidates for the current IR in one traversal. Absence does not authorize skipping a later phase. */
    fun collect(irFile: IrFile): Set<JvmLoweringTrigger> {
        val visitor = Visitor(context)
        irFile.acceptVoid(visitor)
        return visitor.triggers
    }

    private class Visitor(private val context: JvmBackendContext) : IrVisitorVoid() {
        val triggers: EnumSet<JvmLoweringTrigger> = EnumSet.noneOf(JvmLoweringTrigger::class.java)

        private var insideAnnotation = false
        private var functionExpression: IrSimpleFunction? = null

        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        override fun visitFile(declaration: IrFile) {
            if (context.evaluatorData != null) {
                triggers.add(SPECIAL_ACCESS)
                // The evaluator may reuse declarations transformed in another file.
                triggers.add(JVM_LOCAL_DECLARATIONS)
            }
            super.visitFile(declaration)
        }

        override fun visitClass(declaration: IrClass) {
            if (declaration.isInner) {
                triggers.add(JVM_INNER_CLASSES)
                triggers.add(JVM_INNER_CLASSES_MEMBER_BODY)
            } else if (declaration.visibility == DescriptorVisibilities.LOCAL) {
                triggers.add(JVM_LOCAL_DECLARATIONS)
            }
            if (declaration.isEnumClass) triggers.add(ENUM_CLASS)
            if (declaration.isSyntheticSingleton) triggers.add(STATIC_CALLABLE_REFERENCE)
            if (JVM_INLINE_CLASS !in triggers &&
                (declaration.isInlineClass || declaration.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME))
            ) {
                triggers.add(JVM_INLINE_CLASS)
            }

            if (declaration.isAnnotationClass) declaration.checkAnnotationClass()
            if (declaration.isObject || declaration.isCompanion) declaration.checkObjectFields()
            declaration.checkInterfacesAndCollections()
            declaration.checkClassMembers()
            super.visitClass(declaration)
        }

        private fun IrClass.checkAnnotationClass() {
            triggers.add(ADDITIONAL_CLASS_ANNOTATION)
            if (declarations.any { it is IrConstructor }) triggers.add(ANNOTATION)
            if (constructors.singleOrNull()?.let { it.body == null } == true) {
                triggers.add(JVM_ANNOTATION_IMPLEMENTATION)
            }
        }

        private fun IrClass.checkObjectFields() {
            if (isObject) triggers.add(OBJECT_CLASS)
            if (MOVE_OR_COPY_COMPANION_OBJECT_FIELDS !in triggers && declarations.any {
                    it is IrAnonymousInitializer || it is IrProperty && !it.isFakeOverride && it.backingField != null
                }
            ) {
                triggers.add(MOVE_OR_COPY_COMPANION_OBJECT_FIELDS)
            }
        }

        private fun IrClass.checkInterfacesAndCollections() {
            if (!isInterface) triggers.add(COLLECTION_STUB_METHOD)
            if (isJvmInterface) {
                triggers.add(INTERFACE)
                if (JVM_INTERFACE_PRIVATE_FIELDS !in triggers && declarations.any { it is IrField && it.needsMoving() }) {
                    triggers.add(JVM_INTERFACE_PRIVATE_FIELDS)
                }
            } else if (TO_ARRAY !in triggers && isCollectionSubClass) {
                triggers.add(TO_ARRAY)
            }
            if (FUNCTION_N_VARARG_BRIDGE !in triggers && superTypes.any { it is IrSimpleType && it.arguments.size > BuiltInFunctionArity.BIG_ARITY }) {
                triggers.add(FUNCTION_N_VARARG_BRIDGE)
            }
        }

        private fun IrField.needsMoving(): Boolean =
            isStatic && AsmUtil.getVisibilityAccessFlag(visibility.delegate) != Opcodes.ACC_PUBLIC && !belongsToDefaultImpls(context)

        private fun IrClass.checkClassMembers() {
            if (JVM_DEFAULT_CONSTRUCTOR !in triggers && needsDefaultConstructor()) triggers.add(JVM_DEFAULT_CONSTRUCTOR)
            if (RENAME_FIELDS !in triggers && hasFieldNameConflict()) triggers.add(RENAME_FIELDS)
            if (MAIN_METHOD_GENERATION !in triggers && isFileClass && functions.any { it.isMainCandidate() }) {
                triggers.add(MAIN_METHOD_GENERATION)
            }
            if (JVM_OVERLOADS_ANNOTATION !in triggers && declarations.any {
                    it is IrFunction && it.hasAnnotation(JVM_OVERLOADS_FQ_NAME) && it.parameters.any { parameter -> parameter.defaultValue != null }
                }
            ) {
                triggers.add(JVM_OVERLOADS_ANNOTATION)
            }
            if (BRIDGE !in triggers && origin != JvmLoweredDeclarationOrigin.DEFAULT_IMPLS && !isAnnotationClass &&
                declarations.any { it is IrSimpleFunction && it.mayNeedBridge(this) }
            ) {
                triggers.add(BRIDGE)
            }
        }

        private fun IrClass.needsDefaultConstructor(): Boolean {
            if (kind != ClassKind.CLASS || visibility == DescriptorVisibilities.LOCAL || isInlineClass || isInner || modality == Modality.SEALED) {
                return false
            }
            if (constructors.any { it.parameters.isEmpty() }) return false
            val primary = primaryConstructor ?: return false
            return !DescriptorVisibilities.isPrivate(primary.visibility) && primary.parameters.all { it.hasDefaultValue() }
        }

        private fun IrClass.hasFieldNameConflict(): Boolean {
            val seen = hashMapOf<Name, Boolean>()
            for (field in fields) {
                val public = field.visibility.isPublicAPI
                val previousPublic = seen.put(field.name, public)
                if (previousPublic != null && (!previousPublic || !public)) return true
            }
            return false
        }

        private fun IrSimpleFunction.isMainCandidate(): Boolean =
            name.asString() == "main" && parameters.isEmpty() ||
                    isSuspend && (getJvmNameFromAnnotation() ?: name.asString()) == "main"

        private fun IrSimpleFunction.mayNeedBridge(owner: IrClass): Boolean =
            overriddenSymbols.isNotEmpty() && !isStatic && !DescriptorVisibilities.isPrivate(visibility) &&
                    !isMethodOfAny() && !(isFakeOverride && owner.isJvmInterface)

        override fun visitSimpleFunction(declaration: IrSimpleFunction) {
            if (declaration.isTailrec) {
                triggers.add(JVM_TAILREC_CHECKER)
                if (declaration.body is IrBlockBody) triggers.add(JVM_TAILREC)
            }
            if (declaration.isSuspend) triggers.add(ADD_CONTINUATION)
            if (declaration.visibility == DescriptorVisibilities.LOCAL) {
                triggers.add(JVM_LOCAL_DECLARATIONS)
                if (declaration !== functionExpression) triggers.add(JVM_INVENT_NAMES_FOR_LOCAL_FUNCTIONS)
            }
            if (declaration.isFakeOverride && declaration.parentClassOrNull?.isJvmInterface != true) {
                declaration.checkFakeOverride()
            }
            if (JVM_STATIC_IN_COMPANION !in triggers && declaration.isStaticInCompanion()) triggers.add(JVM_STATIC_IN_COMPANION)
            if (declaration.dispatchReceiverParameter != null) {
                if (declaration.origin == IrDeclarationOrigin.FUNCTION_FOR_DEFAULT_PARAMETER) triggers.add(STATIC_DEFAULT_FUNCTION)
                if (declaration.isDelegateMethod()) triggers.add(MAKE_PROPERTY_DELEGATE_METHODS_STATIC)
            }
            super.visitSimpleFunction(declaration)
        }

        private fun IrSimpleFunction.checkFakeOverride() {
            triggers.add(INHERITED_DEFAULT_METHODS_ON_CLASSES)
            if (GENERATE_JVM_DEFAULT_COMPATIBILITY_BRIDGES !in triggers && context.config.jvmDefaultMode.isEnabled) {
                val cached = cachedClassFakeOverrideReplacement
                if (cached == null || cached is ClassFakeOverrideReplacement.DefaultCompatibilityBridge) {
                    triggers.add(GENERATE_JVM_DEFAULT_COMPATIBILITY_BRIDGES)
                }
            }
        }

        private var insideFunction = false

        override fun visitFunction(declaration: IrFunction) {
            // JvmVersionOverloadsLowering stops at functions. The other checks also apply to nested functions.
            if (!insideFunction && JVM_VERSION_OVERLOADS !in triggers &&
                declaration.parameters.any { it.hasAnnotation(StandardNames.FqNames.introducedAt) }
            ) {
                triggers.add(JVM_VERSION_OVERLOADS)
            }
            triggers.add(JVM_INLINE_CLASS)
            if (JVM_DEFAULT_ARGUMENT_STUB_GENERATOR !in triggers && declaration.mayNeedDefaultArgumentStub()) {
                triggers.add(JVM_DEFAULT_ARGUMENT_STUB_GENERATOR)
            }
            if (declaration.isInline && !declaration.origin.isSynthetic && declaration.origin != IrDeclarationOrigin.INLINE_LAMBDA &&
                declaration.body != null && !declaration.isInlineOnly()
            ) {
                triggers.add(FAKE_LOCAL_VARIABLES_FOR_BYTECODE_INLINER)
            }

            val wasInsideFunction = insideFunction
            insideFunction = true
            try {
                super.visitFunction(declaration)
            } finally {
                insideFunction = wasInsideFunction
            }
        }

        private fun IrFunction.mayNeedDefaultArgumentStub(): Boolean =
            defaultArgumentsDispatchFunction != null || parameters.any { it.defaultValue != null } ||
                    this is IrSimpleFunction && !isStatic && overriddenSymbols.any {
                val base = it.owner
                base.overriddenSymbols.isNotEmpty() || base.parameters.any { parameter -> parameter.defaultValue != null }
            }

        override fun visitProperty(declaration: IrProperty) {
            if (declaration.isLateinit && !declaration.isFakeOverride && declaration.backingField?.type?.isMarkedNullable() != true) {
                triggers.add(JVM_LATEINIT)
            }
            if (PROPERTY_REFERENCE_DELEGATION !in triggers &&
                declaration.getRichPropertyReferenceForOptimizableDelegatedProperty()?.contextParametersCount == 0
            ) {
                triggers.add(PROPERTY_REFERENCE_DELEGATION)
            }
            if (SINGLETON_OR_CONSTANT_DELEGATION !in triggers && declaration.getSingletonOrConstantForOptimizableDelegatedProperty() != null) {
                triggers.add(SINGLETON_OR_CONSTANT_DELEGATION)
            }
            super.visitProperty(declaration)
        }

        override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty) {
            triggers.add(PROPERTY_REFERENCE)
            val reference = declaration.delegate?.initializer as? IrRichPropertyReference
            if (reference != null && reference.contextParametersCount == 0 &&
                declaration.getter.returnsResultOfStdlibCall && declaration.setter?.returnsResultOfStdlibCall != false
            ) {
                triggers.add(PROPERTY_REFERENCE_DELEGATION)
            }
            super.visitLocalDelegatedProperty(declaration)
        }

        override fun visitField(declaration: IrField) {
            if (declaration.initializer != null) {
                if (declaration.parent is IrClass) triggers.add(JVM_INITIALIZERS_CLEANUP)
                if (declaration.isStatic && declaration.constantValue() == null) triggers.add(STATIC_INITIALIZERS)
            }
            super.visitField(declaration)
        }

        override fun visitAnonymousInitializer(declaration: IrAnonymousInitializer) {
            triggers.add(JVM_INITIALIZERS_CLEANUP)
            if (declaration.isStatic) triggers.add(STATIC_INITIALIZERS)
            super.visitAnonymousInitializer(declaration)
        }

        override fun visitVariable(declaration: IrVariable) {
            triggers.add(JVM_INLINE_CLASS)
            if (declaration.isLateinit && !declaration.type.isMarkedNullable()) triggers.add(JVM_LATEINIT)
            super.visitVariable(declaration)
        }

        override fun visitValueParameter(declaration: IrValueParameter) {
            val defaultValue = declaration.defaultValue
            if (defaultValue != null) {
                if ((declaration.parent as? IrFunction)?.defaultArgumentsOriginalFunction == null) {
                    triggers.add(JVM_DEFAULT_PARAMETER_CLEANER)
                }
                if (defaultValue.expression is IrRichFunctionReference && declaration.isInlineSuspendParameter()) {
                    triggers.add(PREPARE_CALLABLE_REFERENCES_FOR_INLINING)
                }
            }
            super.visitValueParameter(declaration)
        }

        override fun visitTypeAlias(declaration: IrTypeAlias) {
            if (declaration.annotations.isNotEmpty()) triggers.add(TYPE_ALIAS_ANNOTATION_METHODS)
            super.visitTypeAlias(declaration)
        }

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
            val callee = expression.symbol.owner
            if (expression.arguments.size >= BuiltInFunctionArity.BIG_ARITY && callee.name == OperatorNameConventions.INVOKE) {
                triggers.add(FUNCTION_N_VARARG_BRIDGE)
            }
            for (index in expression.arguments.indices) {
                when (expression.arguments[index]) {
                    null -> {
                        triggers.add(JVM_DEFAULT_PARAMETER_INJECTOR)
                        if (insideAnnotation || VARARG in triggers) continue
                        val parameter = callee.parameters.getOrNull(index) ?: continue
                        if (parameter.varargElementType != null && !parameter.hasDefaultValue()) triggers.add(VARARG)
                    }
                    is IrRichFunctionReference, is IrRichPropertyReference -> {
                        if (PREPARE_CALLABLE_REFERENCES_FOR_INLINING !in triggers &&
                            callee.resolveFakeOverrideOrSelf().isInlineFunctionCall(context) &&
                            callee.parameters.getOrNull(index)?.isInlineParameter() == true
                        ) {
                            triggers.add(PREPARE_CALLABLE_REFERENCES_FOR_INLINING)
                        }
                    }
                }
            }
            super.visitFunctionAccess(expression)
        }

        private val IrFunctionAccessExpression.receiverIfPresent: IrExpression?
            get() = if (arguments.isEmpty()) null else dispatchReceiver

        override fun visitConstructorCall(expression: IrConstructorCall) {
            val constructor = expression.symbol.owner
            val owner = constructor.constructedClass
            if (expression.type.classOrNull?.owner?.isAnnotationClass == true) triggers.add(JVM_ANNOTATION_IMPLEMENTATION)
            if (owner.isSyntheticSingleton) triggers.add(STATIC_CALLABLE_REFERENCE)
            if (owner.isInner && expression.receiverIfPresent != null) triggers.add(JVM_INNER_CLASS_CONSTRUCTOR_CALLS)
            if (constructor.parameters.size == 2 &&
                (owner.symbol == context.irBuiltIns.arrayClass || owner.symbol in context.irBuiltIns.primitiveArraysToPrimitiveTypes)
            ) {
                triggers.add(ARRAY_CONSTRUCTOR)
            }
            super.visitConstructorCall(expression)
        }

        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) {
            if (expression.symbol.isInnerConstructor() && expression.receiverIfPresent != null) {
                triggers.add(JVM_INNER_CLASS_CONSTRUCTOR_CALLS)
            }
            super.visitDelegatingConstructorCall(expression)
        }

        override fun visitCall(expression: IrCall) {
            val callee = expression.symbol.owner
            if (callee.isSuspend) {
                triggers.add(TAIL_CALL_OPTIMIZATION)
                triggers.add(ADD_CONTINUATION)
            }
            if (expression.type.isNothing()) triggers.add(JVM_KOTLIN_NOTHING_VALUE_EXCEPTION)
            if (expression.origin == IrStatementOrigin.IN || expression.origin == IrStatementOrigin.NOT_IN) {
                triggers.add(RANGE_CONTAINS)
            }
            if (callee.isExternal && callee.hasPolymorphicSignature()) triggers.add(POLYMORPHIC_SIGNATURE)
            collectCallableReferenceCalls(expression, callee)
            collectMemberCalls(expression, callee)
            collectStandardLibraryCalls(expression, callee)
            super.visitCall(expression)
        }

        private fun collectCallableReferenceCalls(call: IrCall, callee: IrSimpleFunction) {
            if (call.receiverIfPresent is IrRichFunctionReference && call.symbol.isFunctionalTypeInvoke) triggers.add(DIRECT_INVOKE)
            if (callee.name == OperatorNameConventions.INVOKE && REPLACE_KFUNCTION_INVOKE_WITH_FUNCTION_INVOKE !in triggers) {
                val owner = callee.parent as? IrClass
                if (owner != null && (owner.defaultType.isReflective() || call.receiverIfPresent?.type?.isReflective() == true)) {
                    triggers.add(REPLACE_KFUNCTION_INVOKE_WITH_FUNCTION_INVOKE)
                }
            }
            if (RECORD_ENCLOSING_METHODS !in triggers &&
                IndyLambdaMetafactoryLowering.isLambdaMetafactoryIndy(context.symbols, call)
            ) {
                // The implementation handle need not be present yet when collecting before indy lowering.
                triggers.add(RECORD_ENCLOSING_METHODS)
            }
        }

        private fun IrType.isReflective(): Boolean = isKFunction() || isKSuspendFunction()

        private fun collectMemberCalls(call: IrCall, callee: IrSimpleFunction) {
            if (callee.origin == IrDeclarationOrigin.FUNCTION_FOR_DEFAULT_PARAMETER) {
                if (call.receiverIfPresent != null) triggers.add(STATIC_DEFAULT_FUNCTION)
                if (!callee.isStatic && callee.hasInterfaceParent() &&
                    !callee.isSimpleFunctionCompiledToJvmDefault(context.config.jvmDefaultMode)
                ) {
                    triggers.add(INTERFACE_DEFAULT_CALLS)
                }
            }
            if (INTERFACE_OBJECT_CALLS !in triggers && callee.isMethodOfAny() &&
                (call.superQualifierSymbol == null || call.isSuperToAny()) &&
                (callee.hasInterfaceParent() || call.receiverIfPresent?.type?.erasedUpperBound?.isJvmInterface == true)
            ) {
                triggers.add(INTERFACE_OBJECT_CALLS)
            }
            if (callee.visibility == DescriptorVisibilities.PROTECTED && callee.isStaticInCompanion()) {
                triggers.add(JVM_STATIC_IN_COMPANION)
            }
            if (callee.isDelegateMethod()) triggers.add(MAKE_PROPERTY_DELEGATE_METHODS_STATIC)
            if (callee.name == SpecialNames.ENUM_GET_ENTRIES &&
                (callee.parent as? IrClass)?.isEnumClassWhichRequiresExternalEntries() == true
            ) {
                triggers.add(ENUM_EXTERNAL_ENTRIES)
            }
        }

        private fun collectStandardLibraryCalls(call: IrCall, callee: IrSimpleFunction) {
            val name = callee.name.asString()
            if (JVM_BUILT_INS !in triggers && callee.isJvmBuiltInCandidate(name)) triggers.add(JVM_BUILT_INS)
            if (FLATTEN_STRING_CONCATENATION !in triggers && call.mayConcatenateStrings(callee)) {
                triggers.add(FLATTEN_STRING_CONCATENATION)
            }
            if (callee.name == OperatorConventions.CHAR && call.receiverIfPresent != null &&
                (callee.resolveFakeOverride() ?: callee).dispatchReceiverParameter?.type?.isNumber() == true
            ) {
                triggers.add(REPLACE_NUMBER_TO_CHAR_CALL_SITES)
            }
            if (name == "assert" && context.config.assertionsMode != JVMAssertionsMode.LEGACY &&
                callee.getPackageFragment().packageFqName == StandardNames.BUILT_INS_PACKAGE_FQ_NAME
            ) {
                triggers.add(ASSERTION)
            }
            if (name == "<get-isInitialized>" && callee.isTopLevel &&
                callee.getPackageFragment().packageFqName == StandardNames.BUILT_INS_PACKAGE_FQ_NAME
            ) {
                triggers.add(JVM_LATEINIT)
            }
        }

        private fun IrCall.mayConcatenateStrings(callee: IrSimpleFunction): Boolean = when (callee.name) {
            OperatorNameConventions.PLUS ->
                callee.returnType.isStringClassType() && callee.parameters.firstOrNull()?.type?.isStringClassType() == true
            OperatorNameConventions.TO_STRING -> superQualifierSymbol == null && receiverIfPresent?.type?.isPrimitiveType() != false
            else -> false
        }

        private fun IrSimpleFunction.isJvmBuiltInCandidate(methodName: String): Boolean {
            val unsigned = when (methodName) {
                "compareTo", "div", "rem", "toString" -> when (parent.fqNameForIrSerialization.asString()) {
                    "kotlin.UInt", "kotlin.ULong" -> true
                    "kotlin.CompareToKt" -> methodName == "compareTo"
                    else -> false
                }
                else -> false
            }
            return unsigned || methodName == "emptyArray" && isEmptyArray() ||
                    parameters.singleOrNull()?.isVararg == true && isArrayOfOrArrayDotOf() ||
                    dispatchReceiverParameter == null && (parent as? IrClass)?.classId in context.symbols.mappedCollectionStaticMembers
        }

        private fun IrSimpleFunction.hasPolymorphicSignature(): Boolean {
            if (parameters.size != 2) return false
            val receiver = parameters[0]
            val argument = parameters[1]
            if (receiver.kind != IrParameterKind.DispatchReceiver || argument.kind != IrParameterKind.Regular ||
                argument.varargElementType?.isNullableAny() != true
            ) return false
            val owner = receiver.type.classOrNull?.owner ?: return false
            return owner.isClassWithFqName(JAVA_METHOD_HANDLE_FQ_NAME) || owner.isClassWithFqName(JAVA_VAR_HANDLE_FQ_NAME)
        }

        override fun visitAnnotation(expression: IrAnnotation) {
            // Only VarargLowering skips annotation arguments.
            val wasInsideAnnotation = insideAnnotation
            insideAnnotation = true
            try {
                super.visitAnnotation(expression)
            } finally {
                insideAnnotation = wasInsideAnnotation
            }
        }

        override fun visitVararg(expression: IrVararg) {
            if (!insideAnnotation) triggers.add(VARARG)
            super.visitVararg(expression)
        }

        override fun visitExpression(expression: IrExpression) {
            triggers.add(JVM_INLINE_CLASS)
            super.visitExpression(expression)
        }

        override fun visitGetField(expression: IrGetField) {
            val property = expression.symbol.owner.correspondingPropertySymbol?.owner
            if (property != null && property.isLateinit && !property.isFakeOverride) triggers.add(JVM_LATEINIT)
            super.visitGetField(expression)
        }

        override fun visitFieldAccess(expression: IrFieldAccessExpression) {
            val property = expression.symbol.owner.correspondingPropertySymbol?.owner
            if (property != null && !property.isFakeOverride && property.backingField != null && (property.parent as? IrClass)?.isObject == true) {
                triggers.add(REMAP_OBJECT_FIELD_ACCESSES)
            }
            super.visitFieldAccess(expression)
        }

        override fun visitFunctionExpression(expression: IrFunctionExpression) {
            // JvmInventNamesForLocalFunctions visits the function's children, but skips the function itself.
            val previous = functionExpression
            functionExpression = expression.function
            try {
                super.visitFunctionExpression(expression)
            } finally {
                functionExpression = previous
            }
        }

        override fun visitRichFunctionReference(expression: IrRichFunctionReference) {
            triggers.add(RECORD_ENCLOSING_METHODS)
            triggers.add(FAKE_LOCAL_VARIABLES_FOR_BYTECODE_INLINER)
            if (expression.origin == IrStatementOrigin.LAMBDA) triggers.add(PATCH_LAMBDA_OFFSETS)
            if (expression.invokeFunction.isSuspend && expression.origin.isLambda) triggers.add(SUSPEND_LAMBDA)
            if (expression.indyCallData != null) triggers.add(INDY_LAMBDA_METAFACTORY)
            super.visitRichFunctionReference(expression)
        }

        override fun visitRichPropertyReference(expression: IrRichPropertyReference) {
            triggers.add(PROPERTY_REFERENCE)
            super.visitRichPropertyReference(expression)
        }

        override fun visitRawFunctionReference(expression: IrRawFunctionReference) {
            if (expression.symbol.isSuspend) triggers.add(ADD_CONTINUATION)
            if (expression.symbol.isInnerConstructor()) triggers.add(JVM_INNER_CLASS_CONSTRUCTOR_CALLS)
            super.visitRawFunctionReference(expression)
        }

        override fun visitFunctionReference(expression: IrFunctionReference) {
            if (expression.symbol.isInnerConstructor()) triggers.add(JVM_INNER_CLASS_CONSTRUCTOR_CALLS)
            super.visitFunctionReference(expression)
        }

        override fun visitBlock(expression: IrBlock) {
            when (expression.origin) {
                IrStatementOrigin.OBJECT_LITERAL -> {
                    if (!context.configuration.languageVersionSettings.getFlag(AnalysisFlags.headerMode)) {
                        triggers.add(ANONYMOUS_OBJECT_SUPER_CONSTRUCTOR)
                    }
                }
                IrStatementOrigin.FOR_LOOP -> triggers.add(FOR_LOOPS)
                IrStatementOrigin.WHEN -> if (expression.isEnumWhen()) triggers.add(MAPPED_ENUM_WHEN)
            }
            if (JVM_SAFE_CALL_CHAIN_FOLDING !in triggers &&
                (expression.origin == JvmLoweredStatementOrigin.FOLDED_SAFE_CALL ||
                        expression.parseSafeCall(context.irBuiltIns) != null || expression.parseElvis(context.irBuiltIns) != null)
            ) {
                triggers.add(JVM_SAFE_CALL_CHAIN_FOLDING)
            }
            super.visitBlock(expression)
        }

        private fun IrBlock.isEnumWhen(): Boolean {
            if (statements.size != 2 || statements[1] !is IrWhen) return false
            val subject = statements[0] as? IrVariable ?: return false
            val klass = subject.type.getClass() ?: return false
            return klass.kind == ClassKind.ENUM_CLASS && !klass.isEffectivelyExternal()
        }

        override fun visitTypeOperator(expression: IrTypeOperatorCall) {
            when (expression.operator) {
                IrTypeOperator.SAM_CONVERSION -> triggers.add(JVM_SINGLE_ABSTRACT_METHOD)
                IrTypeOperator.IMPLICIT_NOTNULL -> {
                    triggers.add(JVM_ARGUMENT_NULLABILITY_ASSERTIONS)
                    triggers.add(TYPE_OPERATOR)
                }
                IrTypeOperator.INSTANCEOF -> {
                    if (context.config.whenGenerationScheme == JvmWhenGenerationScheme.INDY) triggers.add(TYPE_SWITCH)
                    triggers.add(TYPE_OPERATOR)
                }
                IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, IrTypeOperator.IMPLICIT_INTEGER_COERCION,
                IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST, IrTypeOperator.NOT_INSTANCEOF,
                    -> triggers.add(TYPE_OPERATOR)
                else -> {}
            }
            super.visitTypeOperator(expression)
        }

        override fun visitReturnableBlock(expression: IrReturnableBlock) {
            triggers.add(JVM_RETURNABLE_BLOCK)
            super.visitReturnableBlock(expression)
        }

        override fun visitSingletonReference(expression: IrGetSingletonValue) {
            triggers.add(SINGLETON_REFERENCES)
            super.visitSingletonReference(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            triggers.add(FLATTEN_STRING_CONCATENATION)
            triggers.add(JVM_STRING_CONCATENATION)
            super.visitStringConcatenation(expression)
        }

        override fun visitLoop(loop: IrLoop) {
            triggers.add(UNIQUE_LOOP_LABELS)
            super.visitLoop(loop)
        }

        override fun visitInstanceInitializerCall(expression: IrInstanceInitializerCall) {
            triggers.add(JVM_INITIALIZERS)
            super.visitInstanceInitializerCall(expression)
        }

        override fun visitReturn(expression: IrReturn) {
            val target = expression.returnTargetSymbol.owner as? IrSimpleFunction
            if (target?.staticDefaultStub != null) triggers.add(STATIC_DEFAULT_FUNCTION)
            super.visitReturn(expression)
        }

        private fun IrFunctionSymbol.isInnerConstructor(): Boolean =
            this is IrConstructorSymbol && (owner.parent as? IrClass)?.isInner == true

        private fun IrSimpleFunction.isStaticInCompanion(): Boolean =
            (parent as? IrClass)?.isCompanion == true &&
                    (hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) ||
                            correspondingPropertySymbol?.owner?.hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) == true)

        private fun IrSimpleFunction.isDelegateMethod(): Boolean =
            origin == IrDeclarationOrigin.PROPERTY_DELEGATE && name.asString().endsWith(JvmAbi.DELEGATED_PROPERTY_NAME_SUFFIX)
    }
}
