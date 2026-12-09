/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.jvm.ir.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.codegen.state.KotlinTypeMapper
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.builders.declarations.*
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.IrStarProjectionImpl
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.load.java.ValueClassParameterNames
import org.jetbrains.kotlin.name.JvmStandardClassIds.JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.resolve.JVM_NAME_ANNOTATION_FQ_NAME
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import org.jetbrains.kotlin.utils.addToStdlib.getOrSetIfNull

var IrFunction.originalFunctionOfStaticInlineClassReplacement: IrFunction? by irAttribute(copyByDefault = false)

/**
 * `true` if the name of the parameter must be used as is, without any further adjustments in the codegen
 * (in particular, without replacing it with the `$this$callableName` extension receiver name).
 *
 * It holds for a parameter that has the encoded name of its inline class, see [withValueClassParameterName].
 * The property reads the name, so a copy of the parameter keeps it, for example in a suspend function view.
 */
val IrValueParameter.hasFixedName: Boolean
    get() = ValueClassParameterNames.decodeValueClassParameterNameOrNull(name.asString()) != null

/**
 * Gives the receivers of this static copy of [source] the encoded inline class of the receivers of [source].
 * A static copy renames the receivers to `$this` and `$receiver`, so it loses the encoded inline class, see [ValueClassParameterNames].
 *
 * Codegen names a receiver with a special name, so such a receiver of [source] has no encoded name to copy.
 * With a [context], the copy then encodes the inline class of the receiver type.
 */
fun IrFunction.encodeInlineClassIntoReceiverNames(source: IrFunction, context: JvmBackendContext? = null) {
    for (pair in source.parameters.zip(parameters)) {
        val sourceParameter = pair.first
        val parameter = pair.second
        if (sourceParameter.kind != IrParameterKind.DispatchReceiver && sourceParameter.kind != IrParameterKind.ExtensionReceiver) continue
        if (parameter.hasFixedName) continue
        val decoded = ValueClassParameterNames.decodeValueClassParameterNameOrNull(sourceParameter.name.asString())
        if (decoded != null) {
            parameter.name = Name.identifier(ValueClassParameterNames.encode(decoded.classFqName, parameter.name.asString()))
        } else if (context != null && sourceParameter.name.isSpecial && !parameter.name.isSpecial &&
            parameter.type.holdsUnderlyingInlineClassValue(context)
        ) {
            parameter.name = parameter.name.withValueClassParameterName(parameter.type.erasedUpperBound)
        }
    }
}

private var IrProperty.replacementForValueClasses: IrProperty? by irAttribute(copyByDefault = false)

/**
 * Keeps track of replacement functions and inline class box/unbox functions.
 */
class MemoizedInlineClassReplacements(
    private val irFactory: IrFactory,
    private val context: JvmBackendContext,
) {
    private val storageManager: LockBasedStorageManager = LockBasedStorageManager("inline-class-replacements")

    private fun IrFunction.isRemoveAtSpecialBuiltinStub() =
        origin == IrDeclarationOrigin.IR_BUILTINS_STUB &&
                name.asString() == "remove" &&
                hasShape(dispatchReceiver = true, regularParameters = 1, parameterTypes = listOf(null, context.irBuiltIns.intType))

    private fun IrFunction.isValueClassMemberFakeOverriddenFromJvmDefaultInterfaceMethod(): Boolean =
        this is IrSimpleFunction && isFakeOverride && modality != Modality.ABSTRACT &&
                context.cachedDeclarations.getClassFakeOverrideReplacement(this) == ClassFakeOverrideReplacement.None

    private fun commonBuildReplacementInner(
        function: IrFunction,
        noFakeOverride: Boolean,
        body: IrFunction.() -> Unit,
        builderBody: IrFunctionBuilder.() -> Unit,
    ): IrSimpleFunction = irFactory.buildFun {
        updateFrom(function)
        builderBody()
        if (noFakeOverride) {
            isFakeOverride = false
        }
        returnType = function.returnType
    }.apply {
        parent = function.parent
        // Non-exposed methods and functions should not have @JvmExposeBoxed annotation, since we expect users to be able to
        // distinguish exposed functions via reflection.
        annotations = function.annotations.withoutJvmExposeBoxedAnnotation()
        copyTypeParameters(function.allTypeParameters)
        if (function.metadata != null) {
            metadata = function.metadata
            function.metadata = null
        }

        if (function is IrSimpleFunction) {
            copyAttributes(function)
            val propertySymbol = function.correspondingPropertySymbol
            if (propertySymbol != null) {
                val oldProperty = propertySymbol.owner
                val property = oldProperty::replacementForValueClasses.getOrSetIfNull {
                    irFactory.buildProperty {
                        name = oldProperty.name
                        updateFrom(oldProperty)
                    }.apply {
                        parent = oldProperty.parent
                        copyAttributes(oldProperty)
                        annotations = oldProperty.annotations
                        // In case this property is declared in an object in another file which is not yet lowered, its backing field will
                        // be made static later. We have to handle it here though, because this new property will be saved to the cache
                        // and reused when lowering the same call in all subsequent files, which would be incorrect if it was not lowered.
                        val newBackingField = context.cachedDeclarations.getStaticBackingField(oldProperty) ?: oldProperty.backingField
                        if (newBackingField != null) {
                            backingField = newBackingField
                        }
                    }
                }
                correspondingPropertySymbol = property.symbol
                when (function) {
                    oldProperty.getter -> property.getter = this
                    oldProperty.setter -> property.setter = this
                    else -> error("Orphaned property getter/setter: ${function.render()}")
                }
            }

            overriddenSymbols = replaceOverriddenSymbols(function)
        }

        body()
    }

    private val replaceOverriddenSymbolsImpl: (IrSimpleFunction) -> List<IrSimpleFunctionSymbol> =
        storageManager.createMemoizedFunction { irSimpleFunction ->
            irSimpleFunction.overriddenSymbols.map {
                val replacement = computeOverrideReplacement(it.owner)
                replacement.symbol as? IrSimpleFunctionSymbol
                    ?: error("Expected ${irSimpleFunction.render()} to be replaced by simple function, but got ${replacement.render()}")
            }
        }

    fun replaceOverriddenSymbols(function: IrSimpleFunction): List<IrSimpleFunctionSymbol> =
        if (function.overriddenSymbols.isEmpty()) listOf()
        else replaceOverriddenSymbolsImpl(function)

    private fun computeOverrideReplacement(function: IrSimpleFunction): IrFunction =
        getReplacementFunction(function) ?: function.also {
            function.overriddenSymbols = replaceOverriddenSymbols(function)
        }

    private fun IrSimpleFunction.overridesOnlyMethodsFromJava(): Boolean = allOverridden().all { it.isFromJava() }

    /**
     * Get a replacement for a function or a constructor.
     */
    val getReplacementFunction: (IrFunction) -> IrFunction? =
        storageManager.createMemoizedFunctionWithNullableValues {
            when {
                // Don't mangle anonymous or synthetic functions, except for generated SAM wrapper methods
                (it.isLocal && it is IrSimpleFunction && it.overriddenSymbols.isEmpty()) ||
                        (it.origin == IrDeclarationOrigin.DELEGATED_PROPERTY_ACCESSOR && it.visibility == DescriptorVisibilities.LOCAL) ||
                        it.isStaticInlineClassReplacement ||
                        it.origin.isSynthetic && it.origin != IrDeclarationOrigin.SYNTHETIC_GENERATED_SAM_IMPLEMENTATION ->
                    null

                it.isInlineClassFieldGetter ->
                    if (it.hasMangledReturnType)
                        createMethodReplacement(it)
                    else
                        null

                // Mangle all functions in the body of an inline class except for companion block members
                (it.parent as? IrClass)?.valueClassKind == IrValueClassKind.INLINE && !(it is IrSimpleFunction && it.isStatic) ->
                    when {
                        it.isValueClassTypedEquals -> createStaticReplacement(it).also {
                            it.name = InlinedEqualsNames.SPECIALIZED_EQUALS_NAME
                            specializedEqualsCache.computeIfAbsent(it.parentAsClass) { it }
                        }

                        it.isRemoveAtSpecialBuiltinStub() ->
                            null

                        it.isValueClassMemberFakeOverriddenFromJvmDefaultInterfaceMethod() ||
                                it.origin == IrDeclarationOrigin.IR_BUILTINS_STUB ->
                            createMethodReplacement(it)

                        else ->
                            createStaticReplacement(it)
                    }

                // Otherwise, mangle functions with mangled parameters, ignoring constructors
                it is IrSimpleFunction && it.needsReplacement -> createMethodReplacement(it)

                else ->
                    null
            }
        }

    private val IrSimpleFunction.needsReplacement: Boolean
        get() = when {
            !(shouldBeExposedByAnnotationOrFlag(context) || hasMangledParameters() || hasMangledReturnType) -> false
            isFromJava() -> !overridesOnlyMethodsFromJava()
            else -> true
        }

    /**
     * Get the box function for an inline class. Concretely, this is a synthetic
     * static function named "box-impl" which takes an unboxed value and returns
     * a boxed value.
     */
    val getBoxFunction: (IrClass) -> IrSimpleFunction =
        storageManager.createMemoizedFunction { irClass ->
            require(irClass.valueClassKind == IrValueClassKind.INLINE)
            irFactory.buildFun {
                name = Name.identifier(KotlinTypeMapper.BOX_JVM_METHOD_NAME)
                origin = JvmLoweredDeclarationOrigin.SYNTHETIC_INLINE_CLASS_MEMBER
                returnType = irClass.defaultType
            }.apply {
                parent = irClass
                copyTypeParametersFrom(irClass)
                addValueParameter {
                    name = InlinedEqualsNames.BOXING_VALUE_PARAMETER_NAME
                    type = irClass.inlineClassRepresentation!!.underlyingType
                }
            }
        }

    /**
     * Get the unbox function for an inline class. Concretely, this is a synthetic
     * member function named "unbox-impl" which returns an unboxed result.
     */
    val getUnboxFunction: (IrClass) -> IrSimpleFunction =
        storageManager.createMemoizedFunction { irClass ->
            require(irClass.valueClassKind == IrValueClassKind.INLINE)
            irFactory.buildFun {
                name = Name.identifier(KotlinTypeMapper.UNBOX_JVM_METHOD_NAME)
                origin = JvmLoweredDeclarationOrigin.SYNTHETIC_INLINE_CLASS_MEMBER
                returnType = irClass.inlineClassRepresentation!!.underlyingType
            }.apply {
                parent = irClass
                parameters += createDispatchReceiverParameterWithClassParent()
            }
        }

    private val specializedEqualsCache = storageManager.createCacheWithNotNullValues<IrClass, IrSimpleFunction>()
    fun getSpecializedEqualsMethod(irClass: IrClass, irBuiltIns: IrBuiltIns): IrSimpleFunction {
        require(irClass.valueClassKind == IrValueClassKind.INLINE)
        return specializedEqualsCache.computeIfAbsent(irClass) {
            irFactory.buildFun {
                name = InlinedEqualsNames.SPECIALIZED_EQUALS_NAME
                // TODO: Revisit this once we allow user defined equals methods in inline classes.
                origin = JvmLoweredDeclarationOrigin.INLINE_CLASS_GENERATED_IMPL_METHOD
                returnType = irBuiltIns.booleanType
            }.apply {
                parent = irClass
                // We ignore type arguments here, since there is no good way to go from type arguments to types in the IR anyway.
                val typeArgument =
                    IrSimpleTypeImpl(irClass.symbol, false, List(irClass.typeParameters.size) { IrStarProjectionImpl }, listOf())
                addValueParameter {
                    name = InlinedEqualsNames.SPECIALIZED_EQUALS_FIRST_PARAMETER_NAME
                    type = typeArgument
                }
                addValueParameter {
                    name = InlinedEqualsNames.SPECIALIZED_EQUALS_SECOND_PARAMETER_NAME
                    type = typeArgument
                }
            }
        }
    }

    private fun createMethodReplacement(function: IrFunction): IrSimpleFunction =
        buildReplacement(function, function.origin) {
            parameters += function.parameters.map { parameter ->
                parameter.copyTo(
                    this,
                    defaultValue = null,
                    name = if (parameter.kind == IrParameterKind.ExtensionReceiver) {
                        // The function's name will be mangled, so preserve the old receiver name.
                        Name.identifier(function.extensionReceiverName())
                    } else parameter.name
                ).also {
                    encodeInlineClassIntoName(it)
                    // Assuming that constructors and non-override functions are always replaced with the unboxed
                    // equivalent, deep-copying the value here is unnecessary. See `JvmInlineClassLowering`.
                    it.defaultValue = parameter.defaultValue?.patchDeclarationParents(this)
                }
            }
        }

    private fun createStaticReplacement(function: IrFunction): IrSimpleFunction =
        buildReplacement(function, JvmLoweredDeclarationOrigin.STATIC_INLINE_CLASS_REPLACEMENT, noFakeOverride = true) {
            this.originalFunctionOfStaticInlineClassReplacement = function

            parameters += function.parameters.map { parameter ->
                when (parameter.kind) {
                    IrParameterKind.DispatchReceiver -> {
                        // FAKE_OVERRIDEs have broken dispatch receivers
                        function.parentAsClass.thisReceiver!!.copyTo(
                            this,
                            name = Name.identifier(AsmUtil.THIS),
                            origin = IrDeclarationOrigin.MOVED_DISPATCH_RECEIVER,
                            kind = IrParameterKind.Regular,
                            // The type parameters of class are still there, we don't need to remap them,
                            // but `copyTo` assumed that they are copied from the scope of passed value parameter
                            typeParametersMapping = function.parentAsClass.typeParameters.associateBy { it },
                        )
                    }
                    IrParameterKind.Context -> {
                        parameter.copyTo(
                            this,
                            name = parameter.name,
                            origin = IrDeclarationOrigin.MOVED_CONTEXT_RECEIVER,
                            kind = IrParameterKind.Regular,
                        )
                    }
                    IrParameterKind.ExtensionReceiver -> {
                        parameter.copyTo(
                            this,
                            name = Name.identifier(function.extensionReceiverName()),
                            origin = IrDeclarationOrigin.MOVED_EXTENSION_RECEIVER,
                            kind = IrParameterKind.Regular,
                        )
                    }
                    IrParameterKind.Regular -> {
                        parameter.copyTo(this, defaultValue = null).also {
                            // See comment next to a similar line above.
                            it.defaultValue = parameter.defaultValue?.patchDeclarationParents(this)
                        }
                    }
                }.also { encodeInlineClassIntoName(it) }
            }
        }

    /**
     * Gives [parameter] of a replacement function the encoded name of its inline class, see [ValueClassParameterNames],
     * if the JVM slot of [parameter] holds the underlying value.
     * A boxed slot keeps the plain name, because it holds an instance of the inline class.
     */
    private fun encodeInlineClassIntoName(parameter: IrValueParameter) {
        val name = parameter.name
        if (name.isSpecial || ValueClassParameterNames.decodeValueClassParameterNameOrNull(name.asString()) != null) return
        if (!parameter.type.holdsUnderlyingInlineClassValue(context)) return
        parameter.name = name.withValueClassParameterName(parameter.type.erasedUpperBound)
    }

    /**
     * Gives the parameters of [function] the encoded name of their inline class, see [ValueClassParameterNames].
     * Only a constructor of an ordinary class and a local function get it: they have no replacement, but their slots hold the underlying values.
     * Other functions without a replacement are left as they are, for example `invokeSuspend` with its synthetic `$result: Result<Any?>`.
     */
    fun encodeInlineClassIntoParameterNames(function: IrFunction) {
        val isLocalFunction = function is IrSimpleFunction && function.isLocal && function.overriddenSymbols.isEmpty()
        if (function !is IrConstructor && !isLocalFunction) return
        encodeInlineClassIntoNames(function.parameters)
    }

    /** Gives [parameters] the encoded name of their inline class if their slots hold the underlying values, see [ValueClassParameterNames]. */
    fun encodeInlineClassIntoNames(parameters: List<IrValueParameter>) {
        parameters.forEach(::encodeInlineClassIntoName)
    }

    /**
     * Gives the local [variable] the encoded name of its inline class, see [ValueClassParameterNames],
     * if the JVM slot of [variable] holds the underlying value.
     *
     * The new name also reaches the captured fields of lambdas and local classes, the spilled variables of coroutines,
     * and the copies of the variable in inlined code.
     */
    fun encodeInlineClassIntoName(variable: IrVariable) {
        val name = variable.name
        if (name.isSpecial || ValueClassParameterNames.decodeValueClassParameterNameOrNull(name.asString()) != null) return
        val type = variable.type
        if (type.holdsUnderlyingInlineClassValue(context)) {
            variable.name = name.withValueClassParameterName(type.erasedUpperBound)
        }
    }

    private fun buildReplacement(
        function: IrFunction,
        replacementOrigin: IrDeclarationOrigin,
        noFakeOverride: Boolean = false,
        body: IrFunction.() -> Unit
    ): IrSimpleFunction {
        val useOldManglingScheme = context.config.useOldManglingSchemeForFunctionsWithInlineClassesInSignatures || function.fromStdlib()
        val replacement = buildReplacementInner(function, replacementOrigin, noFakeOverride, useOldManglingScheme, body)
        // When using the new mangling scheme we might run into dependencies using the old scheme
        // for which we will fall back to the old mangling scheme as well.
        if (!useOldManglingScheme && replacement.name.asString().contains('-') && function.parentClassId != null) {
            val resolved = (function as? IrSimpleFunction)?.resolveFakeOverrideMaybeAbstractOrFail()
            if (resolved?.parentClassId?.let { classFileContainsMethod(it, replacement, context) } == false) {
                return buildReplacementInner(function, replacementOrigin, noFakeOverride, true, body)
            }
        }
        return replacement
    }

    private fun buildReplacementInner(
        function: IrFunction,
        replacementOrigin: IrDeclarationOrigin,
        noFakeOverride: Boolean,
        useOldManglingScheme: Boolean,
        body: IrFunction.() -> Unit,
    ): IrSimpleFunction = commonBuildReplacementInner(function, noFakeOverride, body) {
        if (function is IrConstructor) {
            // The [updateFrom] call will set the modality to FINAL for constructors, while the JVM backend would use OPEN here.
            modality = Modality.OPEN
        }
        origin = when {
            function.origin == IrDeclarationOrigin.GENERATED_INLINE_CLASS_MEMBER ->
                JvmLoweredDeclarationOrigin.INLINE_CLASS_GENERATED_IMPL_METHOD

            function is IrConstructor && function.constructedClass.valueClassKind == IrValueClassKind.INLINE ->
                JvmLoweredDeclarationOrigin.STATIC_INLINE_CLASS_CONSTRUCTOR

            else ->
                replacementOrigin
        }
        name = InlineClassAbi.mangledNameFor(
            function,
            context.defaultTypeMapper,
            mangleReturnTypes = true,
            useOldInlineClassMangleRules = useOldManglingScheme,
        )
    }
}

// In some scenarios, compiler mangles calls to stdlib using new mangling scheme, however, stdlib is compiled using the old mangling scheme.
//
// Actually, it is the only library in the wild, which still uses the old scheme.
// Unfortunately, we cannot use the new scheme for stdlib as well, otherwise, we will break binary compatibility.
//
// See KT-79611
private fun IrFunction.fromStdlib(): Boolean {
    if (!getPackageFragment().packageFqName.startsWith(StandardNames.BUILT_INS_PACKAGE_NAME)) return false
    // Since there can be libraries, which use -Xallow-kotlin-package, check, that the top-level declaration has @SinceKotlin
    var cursor: IrDeclaration = this
    do {
        if (cursor.hasAnnotation(StandardClassIds.Annotations.SinceKotlin)) return true
        cursor = cursor.parentClassOrNull ?: return false
    } while (true)
}

fun List<IrAnnotation>.withoutJvmExposeBoxedAnnotation(): List<IrAnnotation> =
    this.toMutableList().apply {
        removeAll {
            it.isAnnotationWithEqualFqName(JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME)
        }
    }



fun List<IrAnnotation>.withJvmExposeBoxedAnnotation(declaration: IrDeclaration, context: JvmBackendContext): List<IrAnnotation> {
    if (hasAnnotation(JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME)) {
        val jvmExposeBoxedAnnotation = findAnnotation(JVM_EXPOSE_BOXED_ANNOTATION_FQ_NAME)
        // If name is not provided, copy the name from @JvmName annotation, if the latter is present
        @OptIn(ExperimentalStdlibApi::class)
        if (jvmExposeBoxedAnnotation?.argumentMapping?.get(Name.identifier(JvmExposeBoxed::jvmName.name)) == null) {
            val jvmName = declaration.getAnnotation(JVM_NAME_ANNOTATION_FQ_NAME)?.argumentMapping?.get(Name.identifier(JvmName::name.name))
            if (jvmName != null) {
                jvmExposeBoxedAnnotation?.arguments[0] = jvmName.deepCopyWithSymbols()
            }
        }
        return this
    }
    // The declaration is not annotated with @JvmExposeBoxed - the annotation is on class
    // or -Xjvm-expose-boxed is specified. Add the annotation.
    val constructor = context.symbols.jvmExposeBoxedAnnotation.constructors.first()
    return this + IrAnnotationImpl.fromSymbolOwner(
        constructor.owner.returnType,
        constructor
    ).apply {
        // Copy the name from @JvmName if it is present
        val jvmName = declaration.getAnnotation(JVM_NAME_ANNOTATION_FQ_NAME)?.argumentMapping?.get(Name.identifier(JvmName::name.name))
        arguments[0] = jvmName?.deepCopyWithSymbols()
            ?: IrConstImpl.string(UNDEFINED_OFFSET, UNDEFINED_OFFSET, context.irBuiltIns.stringType, "")
    }
}

private object InlinedEqualsNames {
    val SPECIALIZED_EQUALS_NAME = Name.identifier("equals-impl0")
    val BOXING_VALUE_PARAMETER_NAME = Name.identifier("v")
    val SPECIALIZED_EQUALS_FIRST_PARAMETER_NAME = Name.identifier("p1")
    val SPECIALIZED_EQUALS_SECOND_PARAMETER_NAME = Name.identifier("p2")
}
