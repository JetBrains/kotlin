/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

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
import org.jetbrains.kotlin.ir.declarations.lazy.IrLazyFunctionBase
import org.jetbrains.kotlin.ir.defaultArgumentsDispatchFunction
import org.jetbrains.kotlin.ir.defaultArgumentsOriginalFunction
import org.jetbrains.kotlin.ir.expressions.*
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
import java.util.IdentityHashMap

// Resolve these lazy origins once and use them as stable receivers of equals in the visitor.
private val defaultParameterOrigin = IrDeclarationOrigin.FUNCTION_FOR_DEFAULT_PARAMETER
private val propertyDelegateOrigin = IrDeclarationOrigin.PROPERTY_DELEGATE

internal class JvmLoweringTriggerCollector(private val context: JvmBackendContext) {
    // Lazy accessors rebuild their immutable names on every read. Share them across passes over this file.
    // Other declarations can be renamed by lowerings.
    private val lazyAccessorNames = IdentityHashMap<IrSimpleFunction, Name>()

    /**
     * Collect matches for the current file state. In [firstOnly] mode, return only the earliest
     * requested match in file phase order, regardless of the order in which the IR is visited.
     */
    fun collect(irFile: IrFile, requested: Set<JvmLoweringTrigger>, firstOnly: Boolean = false): Set<JvmLoweringTrigger> {
        val search = TriggerSearch(requested, firstOnly)
        irFile.acceptVoid(Visitor(context, search, lazyAccessorNames))
        return search.matches
    }

    internal class TriggerSearch(requested: Set<JvmLoweringTrigger>, private val firstOnly: Boolean) {
        val matches: EnumSet<JvmLoweringTrigger> = EnumSet.noneOf(JvmLoweringTrigger::class.java)

        // This lookup is on the hot path for every IR node. Keep the flags local to this traversal.
        private val pending = BooleanArray(JvmLoweringTrigger.entries.size).apply {
            for (trigger in requested) this[trigger.ordinal] = true
        }
        private val firstRequested = if (firstOnly) pending.indexOf(true) else -1
        private var limit = pending.size

        val canStop: Boolean get() = limit == firstRequested

        fun isPending(trigger: JvmLoweringTrigger): Boolean = pending[trigger.ordinal]

        fun recordMatch(trigger: JvmLoweringTrigger) {
            if (firstOnly) {
                // Running this lowering would invalidate all later matches. Keep looking for earlier ones.
                pending.fill(false, trigger.ordinal, limit)
                limit = trigger.ordinal
                matches.clear()
            } else {
                pending[trigger.ordinal] = false
            }
            matches.add(trigger)
            updateCallChecks()
        }

        // Recompute these groups when the pending set shrinks instead of checking them on every call.
        var needsArguments = false
            private set
        var needsCalleeName = false
            private set
        var needsCallee = false
            private set

        init {
            updateCallChecks()
        }

        private fun updateCallChecks() {
            needsArguments = isPending(PREPARE_CALLABLE_REFERENCES_FOR_INLINING) || isPending(VARARG) ||
                    isPending(JVM_DEFAULT_PARAMETER_INJECTOR)
            needsCalleeName = isPending(JVM_LATEINIT) || isPending(DIRECT_INVOKE) || isPending(JVM_BUILT_INS) ||
                    isPending(ASSERTION) || isPending(FLATTEN_STRING_CONCATENATION) || isPending(INTERFACE_OBJECT_CALLS) ||
                    isPending(ENUM_EXTERNAL_ENTRIES) || isPending(FUNCTION_N_VARARG_BRIDGE) || isPending(JVM_OPTIMIZATION) ||
                    isPending(REPLACE_KFUNCTION_INVOKE_WITH_FUNCTION_INVOKE) || isPending(REPLACE_NUMBER_TO_CHAR_CALL_SITES)
            needsCallee = needsCalleeName || isPending(CONST_EVALUATION) || isPending(MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS) ||
                    isPending(POLYMORPHIC_SIGNATURE) || isPending(JVM_PROPERTIES) || isPending(INTERFACE_DEFAULT_CALLS) ||
                    isPending(TAIL_CALL_OPTIMIZATION) || isPending(ADD_CONTINUATION) || isPending(JVM_STATIC_IN_COMPANION) ||
                    isPending(STATIC_DEFAULT_FUNCTION) || isPending(MAKE_PROPERTY_DELEGATE_METHODS_STATIC)
        }
    }

    private class Visitor(
        private val context: JvmBackendContext,
        private val search: TriggerSearch,
        private val lazyAccessorNames: IdentityHashMap<IrSimpleFunction, Name>,
    ) : IrVisitorVoid() {
        private fun isPending(trigger: JvmLoweringTrigger): Boolean = search.isPending(trigger)

        // A predicate runs only until the first match for a requested trigger.
        private inline fun collect(trigger: JvmLoweringTrigger, matches: () -> Boolean = { true }) {
            if (isPending(trigger) && matches()) {
                search.recordMatch(trigger)
            }
        }

        override fun visitElement(element: IrElement) {
            if (!search.canStop) element.acceptChildrenVoid(this)
        }

        override fun visitFile(declaration: IrFile) {
            collect(SPECIAL_ACCESS) { context.evaluatorData != null }
            // The evaluator may reuse declarations transformed in another file.
            collect(JVM_LOCAL_DECLARATIONS) { context.evaluatorData != null }
            collect(JVM_OPTIMIZATION) { context.evaluatorData != null }
            super.visitFile(declaration)
        }

        override fun visitClass(declaration: IrClass) {
            collect(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES) {
                declaration.visibility == DescriptorVisibilities.LOCAL || declaration.isAnonymousObject ||
                        declaration.kind == ClassKind.ENUM_ENTRY || declaration.parent !is IrClass && declaration.parent !is IrFile
            }
            collect(FUNCTION_REFERENCE) {
                // FunctionReferenceLowering also snapshots the declarations of these classes.
                declaration.isFun || declaration.symbol.isSuspendFunction() || declaration.symbol.isKSuspendFunction()
            }
            collect(JVM_LOCAL_DECLARATION_POPUP) {
                inInstanceInitializer && (declaration.isOriginallyLocalDeclaration || declaration.isGeneratedLambdaClass ||
                        declaration.visibility == DescriptorVisibilities.LOCAL && !declaration.isInner)
            }
            collect(JVM_INNER_CLASSES) { declaration.isInner }
            collect(JVM_INNER_CLASSES_MEMBER_BODY) { declaration.isInner }
            collect(JVM_LOCAL_DECLARATIONS) { !declaration.isInner && declaration.visibility == DescriptorVisibilities.LOCAL }
            collect(ENUM_CLASS) { declaration.isEnumClass }
            collect(STATIC_CALLABLE_REFERENCE) { declaration.isSyntheticSingleton }
            collect(JVM_INLINE_CLASS) {
                declaration.isInlineClass || declaration.hasAnnotation(JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME)
            }
            collect(ADDITIONAL_CLASS_ANNOTATION) { declaration.isAnnotationClass }
            collect(ANNOTATION) { declaration.isAnnotationClass && declaration.declarations.any { it is IrConstructor } }
            collect(JVM_ANNOTATION_IMPLEMENTATION) {
                declaration.isAnnotationClass && declaration.constructors.singleOrNull()?.let { it.body == null } == true
            }
            collect(OBJECT_CLASS) { declaration.isObject }
            collect(MOVE_OR_COPY_COMPANION_OBJECT_FIELDS) {
                (declaration.isObject || declaration.isCompanion) && declaration.declarations.any {
                    it is IrAnonymousInitializer || it is IrProperty && !it.isFakeOverride && it.backingField != null
                }
            }
            declaration.checkInterfacesAndCollections()
            declaration.checkClassMembers()
            super.visitClass(declaration)
        }

        private fun IrClass.checkInterfacesAndCollections() {
            collect(COLLECTION_STUB_METHOD) { !isInterface }
            collect(INTERFACE) { isJvmInterface }
            collect(JVM_INTERFACE_PRIVATE_FIELDS) { isJvmInterface && declarations.any { it is IrField && it.needsMoving() } }
            collect(TO_ARRAY) {
                !isJvmInterface && superTypes.singleOrNull()?.classOrNull != context.irBuiltIns.anyClass && isCollectionSubClass
            }
            collect(FUNCTION_N_VARARG_BRIDGE) {
                superTypes.any { it is IrSimpleType && it.arguments.size > BuiltInFunctionArity.BIG_ARITY }
            }
        }

        private fun IrField.needsMoving(): Boolean =
            isStatic && AsmUtil.getVisibilityAccessFlag(visibility.delegate) != Opcodes.ACC_PUBLIC && !belongsToDefaultImpls(context)

        private fun IrClass.checkClassMembers() {
            collect(JVM_DEFAULT_CONSTRUCTOR) { needsDefaultConstructor() }
            collect(RENAME_FIELDS) { hasFieldNameConflict() }
            collect(MAIN_METHOD_GENERATION) { isFileClass && functions.any { it.isMainCandidate() } }
            collect(JVM_OVERLOADS_ANNOTATION) {
                declarations.any {
                    it is IrFunction && it.hasAnnotation(JVM_OVERLOADS_FQ_NAME) &&
                            it.parameters.any { parameter -> parameter.defaultValue != null }
                }
            }
            collect(BRIDGE) {
                origin != JvmLoweredDeclarationOrigin.DEFAULT_IMPLS && !isAnnotationClass &&
                        declarations.any { it is IrSimpleFunction && it.mayNeedBridge(this) }
            }
        }

        private fun IrClass.needsDefaultConstructor(): Boolean {
            if (kind != ClassKind.CLASS || visibility == DescriptorVisibilities.LOCAL || isInlineClass || isInner || modality == Modality.SEALED) {
                return false
            }
            var primary: IrConstructor? = null
            for (declaration in declarations) {
                if (declaration !is IrConstructor) continue
                if (declaration.parameters.isEmpty()) return false
                if (primary == null && declaration.isPrimary) primary = declaration
            }
            primary ?: return false
            return !DescriptorVisibilities.isPrivate(primary.visibility) && primary.parameters.all { it.hasDefaultValue() }
        }

        private fun IrClass.hasFieldNameConflict(): Boolean {
            val seen = hashMapOf<Name, Boolean>()
            for (field in declarations) {
                if (field !is IrField) continue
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
            collect(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES) { declaration.isSuspend && declaration.body != null }
            collect(JVM_LOCAL_DECLARATION_POPUP) { declaration.isOriginallyLocalDeclaration }
            collect(JVM_TAILREC_CHECKER) { declaration.isTailrec }
            collect(JVM_TAILREC) { declaration.isTailrec && declaration.body is IrBlockBody }
            collect(ADD_CONTINUATION) { declaration.isSuspend }
            collect(JVM_LOCAL_DECLARATIONS) { declaration.visibility == DescriptorVisibilities.LOCAL }
            collect(JVM_INVENT_NAMES_FOR_LOCAL_FUNCTIONS) { declaration.visibility == DescriptorVisibilities.LOCAL }
            collect(INHERITED_DEFAULT_METHODS_ON_CLASSES) { declaration.isClassFakeOverride() }
            collect(GENERATE_JVM_DEFAULT_COMPATIBILITY_BRIDGES) {
                declaration.isClassFakeOverride() && context.config.jvmDefaultMode.isEnabled &&
                        declaration.cachedClassFakeOverrideReplacement.let {
                            it == null || it is ClassFakeOverrideReplacement.DefaultCompatibilityBridge
                        }
            }
            collect(JVM_STATIC_IN_COMPANION) { declaration.isStaticInCompanion() }
            collect(STATIC_DEFAULT_FUNCTION) {
                defaultParameterOrigin == declaration.origin && declaration.dispatchReceiverParameter != null
            }
            collect(MAKE_PROPERTY_DELEGATE_METHODS_STATIC) {
                declaration.isDelegateMethod() && declaration.dispatchReceiverParameter != null
            }
            super.visitSimpleFunction(declaration)
        }

        private fun IrSimpleFunction.isClassFakeOverride(): Boolean =
            isFakeOverride && parentClassOrNull?.isJvmInterface != true

        override fun visitFunction(declaration: IrFunction) {
            collect(JVM_VERSION_OVERLOADS) { declaration.parameters.any { it.hasAnnotation(StandardNames.FqNames.introducedAt) } }
            collect(JVM_INLINE_CLASS)
            collect(JVM_DEFAULT_ARGUMENT_STUB_GENERATOR) { declaration.mayNeedDefaultArgumentStub() }
            collect(FAKE_LOCAL_VARIABLES_FOR_BYTECODE_INLINER) {
                declaration.isInline && !declaration.origin.isSynthetic && declaration.origin != IrDeclarationOrigin.INLINE_LAMBDA &&
                        declaration.body != null && !declaration.isInlineOnly()
            }
            super.visitFunction(declaration)
        }

        override fun visitConstructor(declaration: IrConstructor) {
            collect(SYNTHETIC_ACCESSOR) { declaration.mayNeedConstructorAccessor() }
            super.visitConstructor(declaration)
        }

        // Constructors can need accessors even when there are no calls to them in this file.
        private fun IrConstructor.mayNeedConstructorAccessor(): Boolean =
            hiddenConstructorMangledParams != null || hiddenConstructorOfSealedClass != null ||
                    constructedClass.modality == Modality.SEALED ||
                    !DescriptorVisibilities.isPrivate(visibility) && !constructedClass.isInlineClass && hasMangledParameters()

        private fun IrFunction.mayNeedDefaultArgumentStub(): Boolean =
            defaultArgumentsDispatchFunction != null || parameters.any { it.defaultValue != null } ||
                    this is IrSimpleFunction && !isStatic && overriddenSymbols.any {
                val base = it.owner
                base.overriddenSymbols.isNotEmpty() || base.parameters.any { parameter -> parameter.defaultValue != null }
            }

        override fun visitProperty(declaration: IrProperty) {
            collect(JVM_PROPERTIES)
            collect(JVM_LATEINIT) {
                declaration.isLateinit && !declaration.isFakeOverride && declaration.backingField?.type?.isMarkedNullable() != true
            }
            collect(PROPERTY_REFERENCE_DELEGATION) {
                declaration.getRichPropertyReferenceForOptimizableDelegatedProperty()?.contextParametersCount == 0
            }
            collect(SINGLETON_OR_CONSTANT_DELEGATION) { declaration.getSingletonOrConstantForOptimizableDelegatedProperty() != null }
            super.visitProperty(declaration)
        }

        override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty) {
            collect(JVM_LOCAL_DECLARATION_POPUP)
            collect(PROPERTY_REFERENCE)
            collect(PROPERTY_REFERENCE_DELEGATION) {
                val reference = declaration.delegate?.initializer as? IrRichPropertyReference
                reference != null && reference.contextParametersCount == 0 &&
                        declaration.getter.returnsResultOfStdlibCall && declaration.setter?.returnsResultOfStdlibCall != false
            }
            super.visitLocalDelegatedProperty(declaration)
        }

        // JVM only moves local classes out of instance initializers, including inline lambdas nested in them.
        private var inInstanceInitializer = false

        private inline fun visitInitializer(isStatic: Boolean, visitChildren: () -> Unit) {
            val previous = inInstanceInitializer
            inInstanceInitializer = previous || !isStatic
            visitChildren()
            inInstanceInitializer = previous
        }

        override fun visitField(declaration: IrField) {
            collect(JVM_INITIALIZERS_CLEANUP) { declaration.initializer != null && declaration.parent is IrClass }
            collect(STATIC_INITIALIZERS) { declaration.initializer != null && declaration.isStatic && declaration.constantValue() == null }
            visitInitializer(declaration.isStatic) { super.visitField(declaration) }
        }

        override fun visitAnonymousInitializer(declaration: IrAnonymousInitializer) {
            collect(JVM_INITIALIZERS_CLEANUP)
            collect(STATIC_INITIALIZERS) { declaration.isStatic }
            visitInitializer(declaration.isStatic) { super.visitAnonymousInitializer(declaration) }
        }

        override fun visitVariable(declaration: IrVariable) {
            // A val without an initializer can be assigned from a lambda with an EXACTLY_ONCE contract.
            collect(JVM_SHARED_VARIABLES) { declaration.isVar || declaration.initializer == null }
            collect(JVM_OPTIMIZATION) { declaration.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }
            collect(JVM_INLINE_CLASS)
            collect(JVM_LATEINIT) { declaration.isLateinit && !declaration.type.isMarkedNullable() }
            super.visitVariable(declaration)
        }

        override fun visitValueParameter(declaration: IrValueParameter) {
            collect(JVM_DEFAULT_PARAMETER_CLEANER) {
                declaration.defaultValue != null && (declaration.parent as? IrFunction)?.defaultArgumentsOriginalFunction == null
            }
            collect(PREPARE_CALLABLE_REFERENCES_FOR_INLINING) {
                declaration.defaultValue?.expression is IrRichFunctionReference && declaration.isInlineSuspendParameter()
            }
            super.visitValueParameter(declaration)
        }

        override fun visitTypeAlias(declaration: IrTypeAlias) {
            collect(TYPE_ALIAS_ANNOTATION_METHODS) { declaration.annotations.isNotEmpty() }
            super.visitTypeAlias(declaration)
        }

        private fun IrDeclarationWithVisibility.isPublicOnJvm(): Boolean =
            visibility == DescriptorVisibilities.PUBLIC || AsmUtil.getVisibilityAccessFlag(visibility.delegate) == Opcodes.ACC_PUBLIC

        override fun visitFunctionAccess(expression: IrFunctionAccessExpression) {
            collect(SYNTHETIC_ACCESSOR) {
                val callee = expression.symbol.owner
                !callee.isPublicOnJvm() || callee is IrConstructor && callee.mayNeedConstructorAccessor()
            }
            if (search.needsArguments) expression.checkArguments()
            super.visitFunctionAccess(expression)
        }

        private fun IrFunctionAccessExpression.checkArguments() {
            for (index in arguments.indices) {
                when (arguments[index]) {
                    null -> {
                        collect(JVM_DEFAULT_PARAMETER_INJECTOR)
                        collect(VARARG) {
                            val parameter = symbol.owner.parameters.getOrNull(index)
                            parameter?.varargElementType != null && !parameter.hasDefaultValue()
                        }
                    }
                    is IrRichFunctionReference, is IrRichPropertyReference -> collect(PREPARE_CALLABLE_REFERENCES_FOR_INLINING) {
                        val callee = symbol.owner
                        callee.resolveFakeOverrideOrSelf().isInlineFunctionCall(context) &&
                                callee.parameters.getOrNull(index)?.isInlineParameter() == true
                    }
                }
            }
        }

        private val IrFunctionAccessExpression.receiverIfPresent: IrExpression?
            get() = if (arguments.isEmpty()) null else dispatchReceiver

        override fun visitConstructorCall(expression: IrConstructorCall) {
            collect(JVM_ANNOTATION_IMPLEMENTATION) { expression.type.classOrNull?.owner?.isAnnotationClass == true }
            collect(STATIC_CALLABLE_REFERENCE) { expression.symbol.owner.constructedClass.isSyntheticSingleton }
            collect(JVM_INNER_CLASS_CONSTRUCTOR_CALLS) {
                expression.symbol.owner.constructedClass.isInner && expression.receiverIfPresent != null
            }
            collect(ARRAY_CONSTRUCTOR) {
                val constructor = expression.symbol.owner
                val owner = constructor.constructedClass
                constructor.parameters.size == 2 &&
                        (owner.symbol == context.irBuiltIns.arrayClass || owner.symbol in context.irBuiltIns.primitiveArraysToPrimitiveTypes)
            }
            super.visitConstructorCall(expression)
        }

        override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) {
            collect(JVM_INNER_CLASS_CONSTRUCTOR_CALLS) { expression.symbol.isInnerConstructor() && expression.receiverIfPresent != null }
            super.visitDelegatingConstructorCall(expression)
        }

        override fun visitCall(expression: IrCall) {
            collect(INTERFACE_SUPER_CALLS) { expression.superQualifierSymbol?.owner?.isInterface == true }
            collect(SYNTHETIC_ACCESSOR) { expression.superQualifierSymbol != null }
            collect(JVM_KOTLIN_NOTHING_VALUE_EXCEPTION) { expression.type.isNothing() }
            collect(RANGE_CONTAINS) { expression.origin == IrStatementOrigin.IN || expression.origin == IrStatementOrigin.NOT_IN }
            collect(RECORD_ENCLOSING_METHODS) {
                // The implementation handle need not be present yet when collecting before indy lowering.
                IndyLambdaMetafactoryLowering.isLambdaMetafactoryIndy(context.symbols, expression)
            }
            if (search.needsCallee) collectCallee(expression, expression.symbol.owner)
            super.visitCall(expression)
        }

        private fun collectCallee(call: IrCall, callee: IrSimpleFunction) {
            collect(CONST_EVALUATION) { call.mayEvaluateToConstant(callee) }
            collect(MARK_ESCAPING_PRIVATE_INLINE_FUNCTIONS) { callee.isInline && DescriptorVisibilities.isPrivate(callee.visibility) }
            collect(JVM_PROPERTIES) { callee.correspondingPropertySymbol != null }
            if ((isPending(TAIL_CALL_OPTIMIZATION) || isPending(ADD_CONTINUATION)) && callee.isSuspend) {
                collect(TAIL_CALL_OPTIMIZATION)
                collect(ADD_CONTINUATION)
            }
            collect(POLYMORPHIC_SIGNATURE) { callee.isExternal && callee.hasPolymorphicSignature() }
            collectMemberCalls(call, callee)
            if (search.needsCalleeName) {
                val calleeName = if (callee.correspondingPropertySymbol != null && callee is IrLazyFunctionBase) {
                    lazyAccessorNames.getOrPut(callee) { callee.name }
                } else {
                    callee.name
                }
                collectNamedCalls(call, callee, calleeName)
                collectStandardLibraryCalls(call, callee, calleeName)
            }
        }

        private fun IrCall.mayEvaluateToConstant(callee: IrSimpleFunction): Boolean {
            if (callee.correspondingPropertySymbol?.owner?.backingField?.mayBeConstant() == true) return true
            // Callable and enum names can be folded even if their receivers are not constants.
            val receiver = arguments.firstOrNull()
            if (receiver is IrRichCallableReference<*> || receiver is IrGetEnumValue) return true

            // For nested expressions it suffices to find the innermost foldable built-in operation.
            if (arguments.isEmpty() || arguments.any { it != null && it !is IrConst }) return false
            return callee.getPackageFragment().packageFqName.startsWith(StandardNames.BUILT_INS_PACKAGE_NAME)
        }

        private fun collectMemberCalls(call: IrCall, callee: IrSimpleFunction) {
            if ((isPending(STATIC_DEFAULT_FUNCTION) || isPending(INTERFACE_DEFAULT_CALLS)) &&
                defaultParameterOrigin == callee.origin
            ) {
                collect(STATIC_DEFAULT_FUNCTION) { call.receiverIfPresent != null }
                collect(INTERFACE_DEFAULT_CALLS) {
                    !callee.isStatic && callee.hasInterfaceParent() &&
                            !callee.isSimpleFunctionCompiledToJvmDefault(context.config.jvmDefaultMode)
                }
            }
            collect(JVM_STATIC_IN_COMPANION) {
                callee.visibility == DescriptorVisibilities.PROTECTED && callee.isStaticInCompanion()
            }
            collect(MAKE_PROPERTY_DELEGATE_METHODS_STATIC) { callee.isDelegateMethod() }
        }

        private fun collectNamedCalls(call: IrCall, callee: IrSimpleFunction, calleeName: Name) {
            collect(JVM_OPTIMIZATION) {
                callee.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && callee.modality == Modality.FINAL ||
                        calleeName == OperatorNameConventions.NOT && call.receiverIfPresent is IrCall ||
                        (calleeName == OperatorNameConventions.EQUALS || call.symbol == context.irBuiltIns.eqeqSymbol) &&
                        call.arguments.size == 2 && call.arguments.all { it is IrConst }
            }
            if (calleeName == OperatorNameConventions.INVOKE) {
                collect(FUNCTION_N_VARARG_BRIDGE) { call.arguments.size >= BuiltInFunctionArity.BIG_ARITY }
                collect(DIRECT_INVOKE) { call.receiverIfPresent is IrRichFunctionReference && call.symbol.isFunctionalTypeInvoke }
                collect(REPLACE_KFUNCTION_INVOKE_WITH_FUNCTION_INVOKE) {
                    val owner = callee.parent as? IrClass
                    owner != null && (owner.defaultType.isReflective() || call.receiverIfPresent?.type?.isReflective() == true)
                }
            }
            collect(INTERFACE_OBJECT_CALLS) {
                !calleeName.isSpecial && callee.isMethodOfAny() && (call.superQualifierSymbol == null || call.isSuperToAny()) &&
                        (callee.hasInterfaceParent() || call.receiverIfPresent?.type?.erasedUpperBound?.isJvmInterface == true)
            }
            collect(ENUM_EXTERNAL_ENTRIES) {
                calleeName == SpecialNames.ENUM_GET_ENTRIES &&
                        (callee.parent as? IrClass)?.isEnumClassWhichRequiresExternalEntries() == true
            }
        }

        private fun IrType.isReflective(): Boolean = isKFunction() || isKSuspendFunction()

        private fun collectStandardLibraryCalls(call: IrCall, callee: IrSimpleFunction, calleeName: Name) {
            collect(JVM_BUILT_INS) { callee.isJvmBuiltInCandidate(calleeName.asString()) }
            collect(FLATTEN_STRING_CONCATENATION) { call.mayConcatenateStrings(callee, calleeName) }
            collect(REPLACE_NUMBER_TO_CHAR_CALL_SITES) {
                calleeName == OperatorConventions.CHAR && call.receiverIfPresent != null &&
                        (callee.resolveFakeOverride() ?: callee).dispatchReceiverParameter?.type?.isNumber() == true
            }
            collect(ASSERTION) {
                calleeName.asString() == "assert" && context.config.assertionsMode != JVMAssertionsMode.LEGACY &&
                        callee.getPackageFragment().packageFqName == StandardNames.BUILT_INS_PACKAGE_FQ_NAME
            }
            collect(JVM_LATEINIT) {
                calleeName.asString() == "<get-isInitialized>" && callee.isTopLevel &&
                        callee.getPackageFragment().packageFqName == StandardNames.BUILT_INS_PACKAGE_FQ_NAME
            }
        }

        private fun IrCall.mayConcatenateStrings(callee: IrSimpleFunction, calleeName: Name): Boolean = when (calleeName) {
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
                    dispatchReceiverParameter == null && (parent as? IrClass)?.isMappedCollection() == true
        }

        // Compare against the few known IDs without constructing a ClassId for every static call.
        private fun IrClass.isMappedCollection(): Boolean =
            context.symbols.mappedCollectionStaticMembers.keys.any { hasEqualClassId(it) }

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

        override fun visitVararg(expression: IrVararg) {
            collect(VARARG)
            super.visitVararg(expression)
        }

        override fun visitExpression(expression: IrExpression) {
            collect(JVM_INLINE_CLASS)
            super.visitExpression(expression)
        }

        private fun IrField.mayBeConstant(): Boolean =
            correspondingPropertySymbol?.owner?.isConst == true ||
                    isFinal && isStatic && origin == IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB

        override fun visitGetField(expression: IrGetField) {
            collect(CONST_EVALUATION) { expression.symbol.owner.mayBeConstant() }
            collect(JVM_LATEINIT) {
                val property = expression.symbol.owner.correspondingPropertySymbol?.owner
                property != null && property.isLateinit && !property.isFakeOverride
            }
            super.visitGetField(expression)
        }

        override fun visitFieldAccess(expression: IrFieldAccessExpression) {
            collect(SYNTHETIC_ACCESSOR) { !expression.symbol.owner.isPublicOnJvm() }
            collect(REMAP_OBJECT_FIELD_ACCESSES) {
                val property = expression.symbol.owner.correspondingPropertySymbol?.owner
                property != null && !property.isFakeOverride && property.backingField != null &&
                        (property.parent as? IrClass)?.isObject == true
            }
            super.visitFieldAccess(expression)
        }

        override fun visitRichFunctionReference(expression: IrRichFunctionReference) {
            collect(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES)
            collect(FUNCTION_REFERENCE) { expression.origin != IrStatementOrigin.INLINE_LAMBDA }
            collect(RECORD_ENCLOSING_METHODS)
            collect(FAKE_LOCAL_VARIABLES_FOR_BYTECODE_INLINER)
            collect(PATCH_LAMBDA_OFFSETS) { expression.origin == IrStatementOrigin.LAMBDA }
            collect(SUSPEND_LAMBDA) { expression.invokeFunction.isSuspend && expression.origin.isLambda }
            collect(INDY_LAMBDA_METAFACTORY) { expression.indyCallData != null }
            super.visitRichFunctionReference(expression)
        }

        override fun visitRichPropertyReference(expression: IrRichPropertyReference) {
            collect(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES)
            collect(PROPERTY_REFERENCE)
            super.visitRichPropertyReference(expression)
        }

        override fun visitRawFunctionReference(expression: IrRawFunctionReference) {
            // The implementation handle of an indy lambda can need an accessor.
            collect(SYNTHETIC_ACCESSOR)
            collect(ADD_CONTINUATION) { expression.symbol.isSuspend }
            collect(JVM_INNER_CLASS_CONSTRUCTOR_CALLS) { expression.symbol.isInnerConstructor() }
            super.visitRawFunctionReference(expression)
        }

        override fun visitPropertyReference(expression: IrPropertyReference) {
            collect(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES)
            super.visitPropertyReference(expression)
        }

        override fun visitFunctionExpression(expression: IrFunctionExpression) {
            collect(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES)
            super.visitFunctionExpression(expression)
        }

        override fun visitFunctionReference(expression: IrFunctionReference) {
            collect(JVM_INVENT_NAMES_FOR_LOCAL_CLASSES)
            collect(JVM_INNER_CLASS_CONSTRUCTOR_CALLS) { expression.symbol.isInnerConstructor() }
            super.visitFunctionReference(expression)
        }

        override fun visitSetValue(expression: IrSetValue) {
            collect(JVM_OPTIMIZATION) { expression.symbol.owner.type.isInt() }
            super.visitSetValue(expression)
        }

        override fun visitWhen(expression: IrWhen) {
            collect(JVM_OPTIMIZATION) {
                expression.origin == null || expression.origin == IrStatementOrigin.ANDAND ||
                        expression.origin == IrStatementOrigin.OROR || expression.branches.isEmpty()
            }
            super.visitWhen(expression)
        }

        override fun visitContainerExpression(expression: IrContainerExpression) {
            collect(JVM_OPTIMIZATION) {
                expression.origin == IrStatementOrigin.FOR_LOOP || expression.origin == IrStatementOrigin.POSTFIX_INCR ||
                        expression.origin == IrStatementOrigin.POSTFIX_DECR
            }
            super.visitContainerExpression(expression)
        }

        override fun visitBlock(expression: IrBlock) {
            collect(ANONYMOUS_OBJECT_SUPER_CONSTRUCTOR) {
                expression.origin == IrStatementOrigin.OBJECT_LITERAL &&
                        !context.configuration.languageVersionSettings.getFlag(AnalysisFlags.headerMode)
            }
            collect(FOR_LOOPS) { expression.origin == IrStatementOrigin.FOR_LOOP }
            collect(MAPPED_ENUM_WHEN) { expression.origin == IrStatementOrigin.WHEN && expression.isEnumWhen() }
            collect(JVM_SAFE_CALL_CHAIN_FOLDING) {
                expression.origin == JvmLoweredStatementOrigin.FOLDED_SAFE_CALL ||
                        expression.parseSafeCall(context.irBuiltIns) != null || expression.parseElvis(context.irBuiltIns) != null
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
            collect(FUNCTION_REFERENCE) { expression.operator == IrTypeOperator.SAM_CONVERSION }
            collect(JVM_OPTIMIZATION) {
                expression.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT && expression.argument is IrGetField
            }
            collect(JVM_SINGLE_ABSTRACT_METHOD) { expression.operator == IrTypeOperator.SAM_CONVERSION }
            collect(JVM_ARGUMENT_NULLABILITY_ASSERTIONS) { expression.operator == IrTypeOperator.IMPLICIT_NOTNULL }
            collect(TYPE_SWITCH) {
                expression.operator == IrTypeOperator.INSTANCEOF && context.config.whenGenerationScheme == JvmWhenGenerationScheme.INDY
            }
            collect(TYPE_OPERATOR) {
                when (expression.operator) {
                    IrTypeOperator.IMPLICIT_NOTNULL, IrTypeOperator.INSTANCEOF,
                    IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, IrTypeOperator.IMPLICIT_INTEGER_COERCION,
                    IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST, IrTypeOperator.NOT_INSTANCEOF,
                        -> true
                    else -> false
                }
            }
            super.visitTypeOperator(expression)
        }

        override fun visitReturnableBlock(expression: IrReturnableBlock) {
            collect(JVM_RETURNABLE_BLOCK)
            super.visitReturnableBlock(expression)
        }

        override fun visitSingletonReference(expression: IrGetSingletonValue) {
            collect(SINGLETON_REFERENCES)
            super.visitSingletonReference(expression)
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation) {
            collect(CONST_EVALUATION) { expression.arguments.all { it is IrConst } }
            collect(FLATTEN_STRING_CONCATENATION)
            collect(JVM_STRING_CONCATENATION)
            super.visitStringConcatenation(expression)
        }

        override fun visitLoop(loop: IrLoop) {
            collect(UNIQUE_LOOP_LABELS)
            super.visitLoop(loop)
        }

        override fun visitInstanceInitializerCall(expression: IrInstanceInitializerCall) {
            collect(JVM_INITIALIZERS)
            super.visitInstanceInitializerCall(expression)
        }

        override fun visitReturn(expression: IrReturn) {
            collect(STATIC_DEFAULT_FUNCTION) { (expression.returnTargetSymbol.owner as? IrSimpleFunction)?.staticDefaultStub != null }
            super.visitReturn(expression)
        }

        private fun IrFunctionSymbol.isInnerConstructor(): Boolean =
            this is IrConstructorSymbol && (owner.parent as? IrClass)?.isInner == true

        private fun IrSimpleFunction.isStaticInCompanion(): Boolean =
            (parent as? IrClass)?.isCompanion == true &&
                    (hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) ||
                            correspondingPropertySymbol?.owner?.hasAnnotation(JvmStandardClassIds.Annotations.JvmStatic) == true)

        private fun IrSimpleFunction.isDelegateMethod(): Boolean =
            propertyDelegateOrigin == origin && name.asString().endsWith(JvmAbi.DELEGATED_PROPERTY_NAME_SUFFIX)
    }
}
