/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.generators.kotlin.ir

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.common.ir.ValueRemapper
import org.jetbrains.kotlin.backend.common.lower.DeclarationIrBuilder
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.ir.builders.*
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin.GeneratedByPlugin
import org.jetbrains.kotlin.ir.expressions.IrBranch
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrDeclarationReference
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrAnnotationImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetEnumValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.expressions.implicitCastTo
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.companionObject
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.findDeclaration
import org.jetbrains.kotlin.ir.util.getPropertyGetter
import org.jetbrains.kotlin.ir.util.IrTypeParameterRemapper
import org.jetbrains.kotlin.ir.util.TypeRemapper
import org.jetbrains.kotlin.ir.util.getSimpleFunction
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.util.isClass
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.util.superClass
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.util.statements
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.lombok.generators.BuilderDeclarationType
import org.jetbrains.kotlin.lombok.generators.BuilderGeneratorKey
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.lombok.generators.AbstractBuilderGenerator.Companion.whyNotIncludedInBuilder
import org.jetbrains.kotlin.lombok.generators.correspondingPropertyForBuilderSetter
import org.jetbrains.kotlin.lombok.generators.decapitalize
import org.jetbrains.kotlin.mpp.DeclarationSymbolMarker
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled

/**
 * Fills the bodies with the builder members previously generated (as bare signatures) by
 * [org.jetbrains.kotlin.lombok.generators.BuilderGenerator] for a Kotlin class annotated with `@Builder`.
 *
 * For `@Builder class Entity(val a: A, val b: B)` the following bodies are produced:
 *  - setters `a(a)` / `b(b)`: store the argument into the builder's backing field and return `this`;
 *  - `build()`: invoke the entity constructor with the accumulated fields;
 *  - `builder()`: return a fresh builder instance;
 *  - `toBuilder()`: return a builder pre-filled from the receiver's properties.
 *
 * `@Builder` may annotate a function instead of the class, in which case `build()` invokes that function
 * rather than a constructor. For a member function the builder is an inner class and `builder()` is an
 * instance method, so the builder captures the instance `build()` has to invoke the function on.
 */
object BuilderBodyBuilder : IrBodyBuilder<BuilderGeneratorKey>() {
    private val JAVA_COLLECTIONS_ID = ClassId(FqName("java.util"), Name.identifier("Collections"))

    private const val NOT_INCLUDED_SETTER_DEPRECATION_MESSAGE = "Function is not included in builder"

    override fun IrBlockBodyBuilder.build(
        key: BuilderGeneratorKey,
        declaration: IrSimpleFunction,
    ) {
        val regularParameters = declaration.parameters.filter { it.kind == IrParameterKind.Regular }
        val builderFunctionType = key.type as? BuilderDeclarationType.Function ?: return
        when (builderFunctionType) {
            BuilderDeclarationType.Function.Setter -> buildSetter(declaration, regularParameters.single())
            is BuilderDeclarationType.Function.Build -> buildBuildMethod(declaration, builderFunctionType)
            BuilderDeclarationType.Function.Builder -> buildBuilderFactory(declaration)
            BuilderDeclarationType.Function.ToBuilder -> buildToBuilder(declaration)
            is BuilderDeclarationType.SingularFunction -> {
                val fieldName = builderFunctionType.fieldName
                when (builderFunctionType) {
                    is BuilderDeclarationType.SingularFunction.AddSingle -> buildSingularAddSingle(
                        fieldName,
                        declaration,
                        regularParameters
                    )
                    is BuilderDeclarationType.SingularFunction.AddAll -> buildSingularAddAll(
                        fieldName,
                        declaration,
                        regularParameters.single()
                    )
                    is BuilderDeclarationType.SingularFunction.Clear -> buildSingularClear(
                        fieldName,
                        declaration
                    )
                }
            }
            Self -> buildSelf(declaration)
        }
    }

    private fun IrBlockBodyBuilder.buildSetter(declaration: IrSimpleFunction, parameter: IrValueParameter) {
        val builderClass = declaration.parent as IrClass
        val thisParameter = declaration.dispatchReceiverParameter!!
        if (declaration.correspondsToForPropertyWhichIsNotIncludedIntoBuilder) {
            hideSetterForPropertyNotIncludedIntoBuilder(declaration)
            +irReturn(irGet(thisParameter))
            return
        }
        val field = builderClass.findBuilderField(parameter.name) ?: return

        +irSetField(irGet(thisParameter), field, irGet(parameter))
        builderClass.defaultFlagProperty(parameter.name)?.backingField?.let { flagField ->
            +irSetField(irGet(thisParameter), flagField, irTrue())
        }
        +irReturn(irGet(thisParameter))
    }

    /**
     * Adds a @kotlin.Deprecated(HIDDEN) annotation to builder setters which are based on properties which are excluded
     * from the builder (e.g. ones without backing field).
     */
    private fun IrBuilderWithScope.hideSetterForPropertyNotIncludedIntoBuilder(declaration: IrSimpleFunction) {
        val finder = pluginContext.finderForBuiltins()
        val deprecatedClass = finder.findClass(StandardClassIds.Annotations.Deprecated) ?: return
        val deprecationLevelClass = finder.findClass(StandardClassIds.DeprecationLevel) ?: return
        @OptIn(UnsafeDuringIrConstructionAPI::class)
        val hiddenEntry = deprecationLevelClass.owner
            .findDeclaration<IrEnumEntry> { it.name == Name.identifier(DeprecationLevel.HIDDEN.name) } ?: return

        @OptIn(UnsafeDuringIrConstructionAPI::class)
        val deprecatedConstructor = deprecatedClass.owner.primaryConstructor ?: return

        val messageIndex = deprecatedConstructor.parameters.indexOfFirst { it.name == StandardClassIds.Annotations.ParameterNames.deprecatedMessage }
        val levelIndex = deprecatedConstructor.parameters.indexOfFirst { it.name == StandardClassIds.Annotations.ParameterNames.deprecatedLevel }

        val annotation = IrAnnotationImpl.fromSymbolOwner(
            type = deprecatedClass.defaultType,
            constructorSymbol = deprecatedConstructor.symbol,
        ).apply {
            arguments[messageIndex] = IrConstImpl.string(
                UNDEFINED_OFFSET, UNDEFINED_OFFSET,
                pluginContext.irBuiltIns.stringType,
                NOT_INCLUDED_SETTER_DEPRECATION_MESSAGE,
            )
            arguments[levelIndex] = IrGetEnumValueImpl(
                UNDEFINED_OFFSET, UNDEFINED_OFFSET,
                deprecationLevelClass.defaultType,
                hiddenEntry.symbol,
            )
        }
        pluginContext.metadataDeclarationRegistrar.addMetadataVisibleAnnotationsToElement(declaration, annotation)
    }

    /**
     * Resolves every constructor parameter's value into a local temporary, in declaration order, before
     * constructing the entity. This lets a `@Builder.Default` field's default expression (which, unlike Java
     * Lombok's, may reference an earlier constructor parameter, e.g. `@Builder.Default val b: Int = a + 1`)
     * be evaluated against the *resolved* value of that earlier parameter — whether it came from an explicit
     * builder setter call or from its own default — rather than re-reading a possibly-unset builder field.
     */
    private fun IrBlockBodyBuilder.buildBuildMethod(declaration: IrSimpleFunction, build: BuilderDeclarationType.Function.Build) {
        val builderClass = declaration.parent as IrClass
        val thisParameter = declaration.dispatchReceiverParameter!!
        // The builder class is always nested directly in the entity class, so the entity is taken from there
        // rather than from `declaration.returnType`: `build()` may return a bare type parameter (e.g. for a
        // companion factory `fun <M> method(m: M): M`), which has no class to read the entity off of.
        val entityClass = builderClass.parent as IrClass
        val callable = entityClass.entityCallableFor(build.entitySymbol)
        val singularFieldNames = builderClass.singularFieldNames()

        val typeRemapper = IrTypeParameterRemapper(
            (if (callable is IrConstructor) entityClass.typeParameters else callable.typeParameters)
                .zip(builderClass.typeParameters).toMap()
        )
        val resolvedValues = mutableMapOf<IrValueSymbol, IrValueSymbol>()
        val receiverMapping = mutableMapOf<IrValueSymbol, () -> IrExpression>()
        val receiverSymbol = (callable as? IrSimpleFunction)?.dispatchReceiverParameter?.symbol
        if (receiverSymbol != null) {
            receiverMapping[receiverSymbol] = { irEntityFunctionReceiver(callable, entityClass) }
        }
        val valueRemapper = DefaultValueRemapper(resolvedValues, receiverMapping)
        // Code for constructor parameters: generate values ...
        val processedNames = resolveParameterValues(
            builderClass, declaration, thisParameter, callable,
            singularFieldNames, build.useGuavaForSingular, resolvedValues, valueRemapper, typeRemapper
        )

        // ... call constructor or factory method
        val call = irInvokeEntityCallable(declaration, builderClass, entityClass, callable)
        callable.parameters.forEachIndexed { index, parameter ->
            if (parameter.kind != IrParameterKind.Regular) return@forEachIndexed
            val tempSymbol = resolvedValues[parameter.symbol] ?: return@forEachIndexed
            @OptIn(UnsafeDuringIrConstructionAPI::class)
            call.arguments[index] = irGet(tempSymbol.owner)
        }

        @OptIn(UnsafeDuringIrConstructionAPI::class)
        val builderProperties = builderClass.declarations.filterIsInstance<IrProperty>()

        @OptIn(UnsafeDuringIrConstructionAPI::class)
        val entityProperties = entityClass.declarations.filterIsInstance<IrProperty>()

        val entityPropertyValues = mutableMapOf<IrProperty, IrExpression>()
        // Code for regular properties: generate values ...
        for (builderProperty in builderProperties) {
            if (builderProperty.name in processedNames) continue
            if (builderProperty.correspondsToForPropertyWhichIsNotIncludedIntoBuilder) continue
            val entityProperty = entityProperties.firstOrNull { it.name == builderProperty.name } ?: continue
            if (!entityProperty.isVar) continue
            val value = buildSingularOrRegularValue(
                builderClass, declaration, thisParameter,
                builderProperty.name,
                typeRemapper.remapType(entityProperty.backingField?.type ?: entityProperty.getter!!.returnType),
                entityProperty.backingField?.initializer,
                singularFieldNames, build.useGuavaForSingular, valueRemapper, typeRemapper
            ) ?: continue
            entityPropertyValues[entityProperty] = value
        }
        // ... call setters for properties
        if (entityPropertyValues.isNotEmpty()) {
            val tempInstance = irTemporary(call, nameHint = builderClass.name.asString().decapitalize())
            for ([entityProperty, value] in entityPropertyValues.entries) {
                +irCall(entityProperty.setter!!.symbol, pluginContext.irBuiltIns.unitType).apply {
                    arguments[0] = irGet(tempInstance)
                    arguments[1] = value
                }
            }
            +irReturn(irGet(tempInstance))
        } else {
            +irReturn(call)
        }
    }

    /**
     * Resolves the value of every regular parameter of [callable] the builder [builderValue] has a field for into a
     * local temporary, in declaration order, and records it in [resolvedValues]. Returns the names of the parameters
     * resolved. [typeRemapper] brings the types of [callable] into the scope of [declaration], and [valueTypeRemapper]
     * the types of the resolved values, which also involve the types of the builder fields read.
     */
    private fun IrBlockBodyBuilder.resolveParameterValues(
        builderClass: IrClass,
        declaration: IrFunction,
        builderValue: IrValueParameter,
        callable: IrFunction,
        singularFieldNames: Set<Name>,
        useGuavaForSingular: Boolean,
        resolvedValues: MutableMap<IrValueSymbol, IrValueSymbol>,
        valueRemapper: DefaultValueRemapper,
        typeRemapper: TypeRemapper,
        valueTypeRemapper: TypeRemapper = typeRemapper,
    ): Set<Name> {
        val processedNames = mutableSetOf<Name>()
        val superConstructorParameters = callable.superConstructorParameterMapping()
        for (parameter in callable.parameters) {
            if (parameter.kind != IrParameterKind.Regular) continue
            val parameterType = typeRemapper.remapType(parameter.type)
            val value = buildSingularOrRegularValue(
                builderClass, declaration, builderValue,
                parameter.name, parameterType,
                parameter.defaultValue ?: inheritedDefaultValue(parameter, superConstructorParameters, resolvedValues),
                singularFieldNames, useGuavaForSingular, valueRemapper, typeRemapper
            ) ?: continue
            value.remapTypes(valueTypeRemapper)
            val temp = irTemporary(value, nameHint = parameter.name.identifier)
            resolvedValues[parameter.symbol] = temp.symbol
            // An inherited default value refers to the parameters of a superclass constructor: each one, which
            // receives the value of this parameter, now has it resolved too.
            for ([superParameter, entityParameter] in superConstructorParameters) {
                if (entityParameter == parameter) resolvedValues[superParameter.symbol] = temp.symbol
            }
            processedNames.add(parameter.name)
        }
        return processedNames
    }

    /**
     * The body of the constructor a Kotlin `@SuperBuilder` entity is constructed from its builder with (see
     * [BuilderDeclarationType.BuilderConstructor]): a delegating call to the primary constructor, passing the values
     * `build()` would pass. They are resolved into temporaries before the call, which touch no `this`.
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    fun buildBuilderConstructorBody(
        context: IrPluginContext,
        constructor: IrConstructor,
        key: BuilderDeclarationType.BuilderConstructor,
    ) {
        val entityClass = constructor.parentAsClass
        val primaryConstructor = entityClass.primaryConstructor ?: return
        val builderParameter = constructor.parameters.single { it.kind == IrParameterKind.Regular }
        val builderClass = builderParameter.type.classOrNull?.owner ?: return
        constructor.body = DeclarationIrBuilder(context, constructor.symbol).irBlockBody {
            val resolvedValues = mutableMapOf<IrValueSymbol, IrValueSymbol>()
            resolveParameterValues(
                builderClass, constructor, builderParameter, primaryConstructor,
                builderClass.singularFieldNames(), key.useGuavaForSingular, resolvedValues,
                DefaultValueRemapper(resolvedValues, receiverMapping = emptyMap()),
                // The entity's type parameters are in scope in its constructor, those of the builder classes are not.
                typeRemapper = IrTypeParameterRemapper(emptyMap()),
                valueTypeRemapper = SubstitutingTypeRemapper(builderClass.builderTypeParametersSubstitution(entityClass)),
            )
            +irDelegatingConstructorCall(primaryConstructor).apply {
                entityClass.typeParameters.forEachIndexed { index, typeParameter ->
                    typeArguments[index] = typeParameter.defaultType
                }
                primaryConstructor.parameters.forEachIndexed { index, parameter ->
                    val tempSymbol = resolvedValues[parameter.symbol] ?: return@forEachIndexed
                    arguments[index] = irGet(tempSymbol.owner)
                }
            }
        }
    }

    /**
     * Substitutes the type parameters which a builder class of [entityClass] shares with it, and those of its
     * superclass builders, with the type parameters of [entityClass]: `NamedBoxBuilder<NT, C, B>` maps its `NT`, and
     * `BT` of its superclass `BoxBuilder<NT, C, B>`, to `NT` of `NamedBox<NT>`.
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrClass.builderTypeParametersSubstitution(entityClass: IrClass): Map<IrTypeParameterSymbol, IrType> {
        val substitution = mutableMapOf<IrTypeParameterSymbol, IrType>()
        entityClass.typeParameters.zip(typeParameters).forEach { [entityTypeParameter, builderTypeParameter] ->
            substitution[builderTypeParameter.symbol] = entityTypeParameter.defaultType
        }
        var builderClass = this
        while (true) {
            val superType = builderClass.superTypes.firstOrNull { it.classOrNull?.owner?.isClass == true } as? IrSimpleType ?: break
            val superClass = superType.classOrNull?.owner ?: break
            superClass.typeParameters.zip(superType.arguments).forEach { [typeParameter, argument] ->
                val argumentType = argument.typeOrNull ?: return@forEach
                substitution[typeParameter.symbol] = argumentType.substitute(substitution)
            }
            builderClass = superClass
        }
        return substitution
    }

    private class SubstitutingTypeRemapper(private val substitution: Map<IrTypeParameterSymbol, IrType>) : TypeRemapper {
        override fun enterScope(irTypeParametersContainer: IrTypeParametersContainer) {}
        override fun leaveScope() {}
        override fun remapType(type: IrType): IrType = type.substitute(substitution)
    }

    /**
     * Maps the parameters of the superclass constructors this constructor delegates to, directly or through other
     * superclass constructors, to the parameters of this constructor they receive unchanged: `class C(x: Int) : P(x)`
     * maps the parameter of `P`'s constructor to `x`. A parameter receiving anything else is not mapped.
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrFunction.superConstructorParameterMapping(): Map<IrValueParameter, IrValueParameter> {
        var constructor = this as? IrConstructor ?: return emptyMap()
        val result = mutableMapOf<IrValueParameter, IrValueParameter>()
        var currentMapping: Map<IrValueSymbol, IrValueParameter> = constructor.parameters.associateBy { it.symbol }
        while (true) {
            val delegatedCall = constructor.body?.statements?.firstOrNull() as? IrDelegatingConstructorCall ?: break
            val superConstructor = delegatedCall.symbol.owner
            val nextMapping = mutableMapOf<IrValueSymbol, IrValueParameter>()
            superConstructor.parameters.forEachIndexed { index, superParameter ->
                val argument = delegatedCall.arguments[index] as? IrGetValue ?: return@forEachIndexed
                val entityParameter = currentMapping[argument.symbol] ?: return@forEachIndexed
                result[superParameter] = entityParameter
                nextMapping[superParameter.symbol] = entityParameter
            }
            currentMapping = nextMapping
            constructor = superConstructor
        }
        return result
    }

    /**
     * The default value [parameter] inherits from the nearest superclass constructor parameter it is passed to, if
     * any. Such a default may refer to other parameters of that superclass constructor, which `build()` knows only
     * through the parameters of this constructor passed to them; it is usable only when all of them are already
     * in [resolvedValues].
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun inheritedDefaultValue(
        parameter: IrValueParameter,
        superConstructorParameters: Map<IrValueParameter, IrValueParameter>,
        resolvedValues: Map<IrValueSymbol, IrValueSymbol>,
    ): IrExpressionBody? {
        val superParameter = superConstructorParameters.entries.firstOrNull { [superParameter, entityParameter] ->
            entityParameter == parameter && superParameter.defaultValue != null
        }?.key ?: return null
        val defaultValue = superParameter.defaultValue ?: return null
        val superConstructor = superParameter.parent
        var allReferencesResolved = true
        defaultValue.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                element.acceptChildrenVoid(this)
            }

            override fun visitGetValue(expression: IrGetValue) {
                val owner = expression.symbol.owner
                if (owner is IrValueParameter && owner.parent == superConstructor && expression.symbol !in resolvedValues) {
                    allReferencesResolved = false
                }
            }
        })
        return defaultValue.takeIf { allReferencesResolved }
    }

    /**
     * Generate a value for a builder item (it can be a parameter or a property).
     *
     * Depending on presence of `@Singular` annotation, we either call [buildSingularResult] or [buildDefaultOrSetValue]
     */
    private fun IrBlockBodyBuilder.buildSingularOrRegularValue(
        builderClass: IrClass,
        declaration: IrFunction,
        thisParameter: IrValueParameter,
        itemName: Name,
        itemType: IrType,
        itemDefaultValue: IrExpressionBody?,
        singularFieldNames: Set<Name>,
        useGuavaForSingular: Boolean,
        valueRemapper: DefaultValueRemapper,
        typeRemapper: TypeRemapper,
    ): IrExpression? {
        val property = builderClass.findBuilderProperty(itemName) ?: return null
        val field = property.backingField
        val fieldRead = if (field != null && property.parentClassOrNull == builderClass) {
            irGetField(irGet(thisParameter), field)
        } else {
            irCall(property.getter!!.symbol).apply { arguments[0] = irGet(thisParameter) }
        }
        return when {
            itemName in singularFieldNames ->
                buildSingularResult(fieldRead, itemType, useGuavaForSingular)
            else -> builderClass.defaultFlagProperty(itemName)?.let { flagProperty ->
                buildDefaultOrSetValue(
                    declaration, itemDefaultValue, itemType, flagProperty, thisParameter, fieldRead, valueRemapper, typeRemapper
                )
            } ?: fieldRead
        }
    }

    /**
     * Generate a value for a non-singular builder item.
     *
     * The generated code looks as follows:
     * `if ($set) field else <default expression, relocated into `build()` by [relocation]>`.
     */
    private fun IrBlockBodyBuilder.buildDefaultOrSetValue(
        declaration: IrFunction,
        defaultValue: IrExpressionBody?,
        valueType: IrType,
        flagProperty: IrProperty,
        thisParameter: IrValueParameter,
        fieldRead: IrExpression,
        valueRemapper: DefaultValueRemapper,
        typeRemapper: TypeRemapper,
    ): IrExpression {
        val defaultExpression = defaultValue?.expression ?: return fieldRead
        val copiedDefault = valueRemapper.remap(defaultExpression, declaration).also { it.remapTypes(typeRemapper) }
        val flagField = flagProperty.backingField
        val flagRead = if (flagField != null && flagProperty.parentClassOrNull == declaration.parentClassOrNull) {
            irGetField(irGet(thisParameter), flagField)
        } else {
            irCall(flagProperty.getter!!.symbol).apply { arguments[0] = irGet(thisParameter) }
        }
        return irIfThenElse(
            valueType,
            flagRead,
            fieldRead,
            copiedDefault,
        )
    }

    private fun IrBlockBodyBuilder.buildBuilderFactory(declaration: IrSimpleFunction) {
        val classToInstantiate = findClassToInstantiate(declaration)
        +irReturn(irConstructBuilder(declaration, classToInstantiate))
    }

    /**
     * Moves default values of the callee `build()` invokes (a constructor parameter's or a function parameter's default
     * argument, or a body property's initializer) into `build()`, where the callee's own declarations are out of scope:
     *  - its value parameters are replaced via [resolvedValues] with the temporaries holding their already computed values;
     *  - its dispatch receiver (the entity instance for a member function, the companion object for a companion one)
     *    is replaced with the expression `build()` reaches the same receiver with, see [receiverMapping].
     */
    private class DefaultValueRemapper(
        private val resolvedValues: Map<IrValueSymbol, IrValueSymbol>,
        private val receiverMapping: Map<IrValueSymbol, () -> IrExpression>,
    ) {
        fun remap(expression: IrExpression, initialParent: IrDeclarationParent): IrExpression {
            var copy = expression
                .deepCopyWithSymbols(initialParent)
                .transform(ValueRemapper(resolvedValues), null)
            if (receiverMapping.isNotEmpty()) {
                copy = copy.transform(object : IrElementTransformerVoid() {
                    override fun visitGetValue(expression: IrGetValue): IrExpression {
                        return receiverMapping[expression.symbol]?.invoke() ?: super.visitGetValue(expression)
                    }
                }, null)
            }
            return copy
        }
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun findClassToInstantiate(declaration: IrSimpleFunction): IrClass {
        val builderClass = declaration.returnType.classOrNull!!.owner
        return builderClass.takeIf {
            it.modality != Modality.ABSTRACT && it.modality != Modality.SEALED
        } ?: run {
            var parent = declaration.parentClassOrNull
            while (parent != null) {
                val candidate = parent.declarations.filterIsInstance<IrClass>().find {
                    it.name.asString() == "${builderClass.name}Impl"
                }
                if (candidate != null) {
                    val key = (candidate.origin as? GeneratedByPlugin)?.pluginKey as? BuilderGeneratorKey
                    if (key?.type is BuilderDeclarationType.Class.BuilderImpl) {
                        return@run candidate
                    }
                }
                parent = parent.parentClassOrNull
            }
            null
        } ?: builderClass
    }

    /**
     * Instantiates [builderClass] for a `builder()`/`toBuilder()` factory. An inner builder — the one generated
     * for a non-static `@Builder` method — additionally captures the instance the factory was called on, since
     * that is the receiver its `build()` has to invoke the annotated method on.
     */
    private fun IrBlockBodyBuilder.irConstructBuilder(declaration: IrSimpleFunction, builderClass: IrClass): IrConstructorCall {
        // Only the builder's own type arguments may be passed: fir2ir drops an inner class's outer type
        // parameters (`Fir2IrClassifiersGenerator.setTypeParameters`), so the trailing outer arguments carried
        // by the FIR-side builder type have no counterpart here — the outer instance supplies them instead.
        // For a plain nested builder this simply keeps all of them.
        val typeArguments = declaration.constructedTypeArguments().take(builderClass.typeParameters.size)
        return irCallConstructor(builderClass.builderConstructor().symbol, typeArguments).apply {
            type = declaration.returnType
            if (builderClass.isInner) {
                arguments[0] = irGet(declaration.dispatchReceiverParameter!!)
            }
        }
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildToBuilder(declaration: IrSimpleFunction) {
        val entityClass = declaration.parent as IrClass
        val thisParameter = declaration.dispatchReceiverParameter!!
        val builderClass = findClassToInstantiate(declaration)
        val singularFieldNames = builderClass.singularFieldNames()

        val builder = irTemporary(irConstructBuilder(declaration, builderClass), nameHint = "builder")
        val fields = builderClass.builderProperties().mapNotNull {
            if (!it.isDefaultFlagField()) {
                it.backingField
            } else {
                null
            }
        }
        for (field in fields) {
            val property = entityClass.findDeclaration<IrProperty> { it.name == field.name } ?: continue
            val getter = property.getter ?: continue
            val builderProperty = builderClass.builderProperties().firstOrNull { it.backingField == field } ?: continue
            val entityValue = irCall(getter.symbol).apply { arguments[0] = irGet(thisParameter) }
            val newValue = if (field.name in singularFieldNames) {
                copySingularValue(field, entityValue)
            } else {
                entityValue
            }
            if (builderProperty.parentClassOrNull == builderClass) {
                +irSetField(irGet(builder), field, newValue)
            } else {
                +irCall(builderProperty.setter!!.symbol).apply {
                    arguments[0] = irGet(builder)
                    arguments[1] = newValue
                }
            }

            // The entity's current value must be preserved verbatim on `build()`, not silently re-defaulted.
            builderClass.defaultFlagProperty(field.name)?.backingField?.let { flagField ->
                +irSetField(irGet(builder), flagField, irTrue())
            }
        }

        +irReturn(irGet(builder))
    }

    private fun IrClass.findBuilderField(name: Name): IrField? {
        return findBuilderProperty(name)?.backingField
    }

    private fun IrClass.findBuilderProperty(name: Name): IrProperty? {
        return builderProperties().find { it.name == name }
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrClass.builderProperties(): Sequence<IrProperty> {
        return sequence {
            var klass: IrClass? = this@builderProperties
            while (klass != null) {
                klass.declarations.forEach { declaration ->
                    if (declaration is IrProperty) {
                        yield(declaration)
                    }
                }
                klass = klass.superClass
            }
        }
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrClass.builderFunctions(): Sequence<IrFunction> {
        return sequence {
            var klass: IrClass? = this@builderFunctions
            while (klass != null) {
                klass.declarations.forEach { declaration ->
                    if (declaration is IrFunction) {
                        yield(declaration)
                    }
                }
                klass = klass.superClass
            }
        }
    }

    private fun IrClass.singularFieldNames(): Set<Name> =
        builderFunctions()
            .filterIsInstance<IrSimpleFunction>()
            .mapNotNull { (it.origin as? GeneratedByPlugin)?.pluginKey as? BuilderGeneratorKey }
            .map { it.type }
            .filterIsInstance<BuilderDeclarationType.SingularFunction>()
            .map { it.fieldName }
            .toSet()

    private fun IrProperty.isDefaultFlagField(): Boolean =
        ((origin as? GeneratedByPlugin)?.pluginKey as? BuilderGeneratorKey)?.type is BuilderDeclarationType.DefaultFlagField

    /** The hidden `$set` flag field backing a `@Builder.Default` field named [fieldName], if one was generated. */
    private fun IrClass.defaultFlagProperty(fieldName: Name): IrProperty? =
        builderProperties().firstNotNullOfOrNull { property ->
            val type = ((property.origin as? GeneratedByPlugin)?.pluginKey as? BuilderGeneratorKey)?.type
            (type as? BuilderDeclarationType.DefaultFlagField)
                ?.takeIf { it.fieldName == fieldName }
                ?.let { property }
        }

    // -------------------------------- @Singular support --------------------------------
    //
    // A `@Singular` builder field holds a nullable, lazily-initialized *mutable* backing collection
    // (`null` == "not yet created"); `item()`/`items()` mutate it in place and `clear...()` reuses it.
    // `build()` always produces a non-null, genuinely immutable result (matching Lombok's own
    // size-based 0/1/else switch); `toBuilder()` never aliases the entity's own collection.

    private enum class SingularKind { COLLECTION, SET, ITERABLE, MAP, TABLE }

    /** [sorted] is for a sorted `java.util` set or map, backed by a `TreeSet`/`TreeMap` (see `toBackingMutableCollectionType`). */
    private class SingularCollectionInfo(val kind: SingularKind, val typeArguments: List<IrType>, val sorted: Boolean = false)

    /** The Guava immutable class to construct for a `@Singular` field whose *entity-declared* type is Guava. */
    private enum class GuavaCollectionKind(val classId: ClassId) {
        LIST(LombokNames.IMMUTABLE_LIST_ID),
        SET(LombokNames.IMMUTABLE_SET_ID),
        SORTED_SET(LombokNames.IMMUTABLE_SORTED_SET_ID),
        MAP(LombokNames.IMMUTABLE_MAP_ID),
        BI_MAP(LombokNames.IMMUTABLE_BI_MAP_ID),
        SORTED_MAP(LombokNames.IMMUTABLE_SORTED_MAP_ID),
    }

    /**
     * Classifies the *entity's own declared* property/constructor-parameter type (NOT the builder's backing
     * field type, which is always a plain Kotlin `Mutable*` after `toBackingMutableCollectionType()`).
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrType.guavaCollectionKindOrNull(): GuavaCollectionKind? =
        when (classOrNull?.owner?.classId) {
            LombokNames.IMMUTABLE_LIST_ID, LombokNames.IMMUTABLE_COLLECTION_ID -> GuavaCollectionKind.LIST
            LombokNames.IMMUTABLE_SET_ID -> GuavaCollectionKind.SET
            LombokNames.IMMUTABLE_SORTED_SET_ID -> GuavaCollectionKind.SORTED_SET
            LombokNames.IMMUTABLE_MAP_ID -> GuavaCollectionKind.MAP
            LombokNames.IMMUTABLE_BI_MAP_ID -> GuavaCollectionKind.BI_MAP
            LombokNames.IMMUTABLE_SORTED_MAP_ID -> GuavaCollectionKind.SORTED_MAP
            else -> null
        }

    /** The Guava immutable class Lombok builds for [this] with `lombok.singular.useGuava`, as in its Guava singularizers. */
    private fun SingularCollectionInfo.useGuavaCollectionKind(): GuavaCollectionKind = when (kind) {
        SingularKind.MAP -> if (sorted) GuavaCollectionKind.SORTED_MAP else GuavaCollectionKind.MAP
        SingularKind.SET -> if (sorted) GuavaCollectionKind.SORTED_SET else GuavaCollectionKind.SET
        SingularKind.COLLECTION, SingularKind.ITERABLE -> GuavaCollectionKind.LIST
        // Table fields never reach this path: `buildSingularResult` routes them through `buildTableSingularResult`.
        SingularKind.TABLE -> shouldNotBeCalled()
    }

    /** `item(e)` (or `item(k, v)` for maps, `item(rowKey, columnKey, value)` for tables) — mutates the (lazily-created) backing collection in place. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildSingularAddSingle(
        fieldName: Name,
        declaration: IrSimpleFunction,
        parameters: List<IrValueParameter>,
    ) {
        val builderClass = declaration.parent as IrClass
        val thisParameter = declaration.dispatchReceiverParameter!!
        val field = builderClass.findBuilderField(fieldName) ?: return
        val info = singularCollectionInfo(field.type) ?: return
        val builtIns = pluginContext.irBuiltIns
        val backing = irImplicitCast(irGetField(irGet(thisParameter), field), field.type.makeNotNull())

        val addCall = when (info.kind) {
            SingularKind.MAP -> irCall(
                builtIns.mutableMapClass.owner.getSimpleFunction("put")!!,
                info.typeArguments[1].makeNullable(),
                typeArgumentsCount = 0
            ).apply {
                arguments[0] = backing
                arguments[1] = irGet(parameters[0])
                arguments[2] = irGet(parameters[1])
            }
            SingularKind.TABLE -> irCall(
                tableFunction(field.file, "put") ?: return,
                info.typeArguments[2].makeNullable(),
                typeArgumentsCount = 0
            ).apply {
                arguments[0] = backing
                arguments[1] = irGet(parameters[0])
                arguments[2] = irGet(parameters[1])
                arguments[3] = irGet(parameters[2])
            }
            else -> irCallOp(
                builtIns.mutableCollectionClass.owner.getSimpleFunction("add")!!,
                builtIns.booleanType,
                backing,
                irGet(parameters.single())
            )
        }
        +ensureInitialized(thisParameter, field, info)
        +addCall
        +irReturn(irGet(thisParameter))
    }

    /** `items(collection)` — mutates the (lazily-created) backing collection in place; a `null` argument is ignored. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildSingularAddAll(
        fieldName: Name,
        declaration: IrSimpleFunction,
        parameter: IrValueParameter,
    ) {
        val builderClass = declaration.parent as IrClass
        val thisParameter = declaration.dispatchReceiverParameter!!
        val field = builderClass.findBuilderField(fieldName) ?: return
        val info = singularCollectionInfo(field.type) ?: return
        val builtIns = pluginContext.irBuiltIns

        // When the parameter is nullable (a nullable field type or `@Singular(ignoreNullCollections = true)`),
        // a `null` collection must be silently ignored — matching Lombok's `ignoreNullCollections` semantics.
        val nullable = parameter.type.isNullable()
        val argument = if (nullable) irImplicitCast(irGet(parameter), parameter.type.makeNotNull()) else irGet(parameter)
        val backing = irImplicitCast(irGetField(irGet(thisParameter), field), field.type.makeNotNull())

        // An `Iterable` parameter (a Guava-declared field, or `lombok.singular.useGuava`) may not be a `Collection`,
        // which the member `addAll` requires: the stdlib extension takes any `Iterable`.
        fun collectionAddAll(): IrExpression = if (parameter.type.classOrNull == builtIns.iterableClass) {
            irCall(iterableAddAllExtension(), builtIns.booleanType, typeArgumentsCount = 1).apply {
                typeArguments[0] = info.typeArguments.single()
                arguments[0] = backing
                arguments[1] = argument
            }
        } else {
            irCallOp(builtIns.mutableCollectionClass.owner.getSimpleFunction("addAll")!!, builtIns.booleanType, backing, argument)
        }

        val addAllCall = when (info.kind) {
            SingularKind.MAP -> irCallOp(builtIns.mutableMapClass.owner.getSimpleFunction("putAll")!!, builtIns.unitType, backing, argument)
            SingularKind.TABLE -> irCallOp(tableFunction(field.file, "putAll") ?: return, builtIns.unitType, backing, argument)
            SingularKind.COLLECTION,
            SingularKind.SET,
            SingularKind.ITERABLE
                -> collectionAddAll()
        }
        val mutate = irComposite(resultType = builtIns.unitType) {
            +ensureInitialized(thisParameter, field, info)
            +addAllCall
        }

        if (nullable) {
            +irIfThen(builtIns.unitType, irNotEquals(irGet(parameter), irNull()), mutate)
        } else {
            +mutate
        }
        +irReturn(irGet(thisParameter))
    }

    /** The stdlib `fun <T> MutableCollection<in T>.addAll(elements: Iterable<T>): Boolean`. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.iterableAddAllExtension(): IrSimpleFunctionSymbol {
        val builtIns = pluginContext.irBuiltIns
        return pluginContext.finderForBuiltins()
            .findFunctions(CallableId(StandardClassIds.BASE_COLLECTIONS_PACKAGE, Name.identifier("addAll")))
            .single { function ->
                val parameters = function.owner.parameters
                parameters.singleOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.type?.classOrNull == builtIns.mutableCollectionClass &&
                        parameters.singleOrNull { it.kind == IrParameterKind.Regular }?.type?.classOrNull == builtIns.iterableClass
            }
    }

    /** `clearItems()` — reuses the existing backing collection in place; a never-created field stays `null`. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildSingularClear(fieldName: Name, declaration: IrSimpleFunction) {
        val builderClass = declaration.parent as IrClass
        val thisParameter = declaration.dispatchReceiverParameter!!
        val field = builderClass.findBuilderField(fieldName) ?: return
        val info = singularCollectionInfo(field.type) ?: return
        val builtIns = pluginContext.irBuiltIns
        val clearSymbol = when (info.kind) {
            SingularKind.MAP -> builtIns.mutableMapClass.owner.getSimpleFunction("clear")!!
            SingularKind.TABLE -> tableFunction(field.file, "clear") ?: return
            SingularKind.COLLECTION,
            SingularKind.SET,
            SingularKind.ITERABLE
                -> builtIns.mutableCollectionClass.owner.getSimpleFunction("clear")!!
        }

        val tmp = irTemporary(irGetField(irGet(thisParameter), field))
        +irIfThen(
            builtIns.unitType,
            irNotEquals(irGet(tmp), irNull()),
            irCallOp(clearSymbol, builtIns.unitType, irImplicitCast(irGet(tmp), field.type.makeNotNull())),
        )
        +irReturn(irGet(thisParameter))
    }

    /** Lazily creates the backing collection the first time a field is mutated; a no-op once it exists. */
    private fun IrBlockBodyBuilder.ensureInitialized(
        thisParameter: IrValueParameter,
        field: IrField,
        info: SingularCollectionInfo,
    ): IrStatement =
        irIfThen(
            pluginContext.irBuiltIns.unitType,
            irEqualsNull(irGetField(irGet(thisParameter), field)),
            irSetField(irGet(thisParameter), field, newMutableBacking(info, field.file)),
        )

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.singularCollectionInfo(type: IrType): SingularCollectionInfo? {
        val simpleType = type as? IrSimpleType ?: return null
        val classifier = simpleType.classifier as? IrClassSymbol ?: return null
        val typeArguments = simpleType.arguments.map { it.typeOrNull ?: return null }
        val builtIns = pluginContext.irBuiltIns
        val kind = when (classifier) {
            builtIns.mapClass, builtIns.mutableMapClass -> SingularKind.MAP
            builtIns.setClass, builtIns.mutableSetClass -> SingularKind.SET
            builtIns.iterableClass, builtIns.mutableIterableClass -> SingularKind.ITERABLE
            builtIns.listClass, builtIns.mutableListClass, builtIns.collectionClass, builtIns.mutableCollectionClass ->
                SingularKind.COLLECTION
            else -> when (classifier.owner.classId) {
                LombokNames.TABLE_ID -> SingularKind.TABLE
                LombokNames.JAVA_TREE_SET_ID -> return SingularCollectionInfo(SingularKind.SET, typeArguments, sorted = true)
                LombokNames.JAVA_TREE_MAP_ID -> return SingularCollectionInfo(SingularKind.MAP, typeArguments, sorted = true)
                else -> return null
            }
        }
        return SingularCollectionInfo(kind, typeArguments)
    }

    /** Resolves a method declared on the Guava `Table` interface (`put`/`putAll`/`clear`), used for a `@Singular` table field's mutable backing. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.tableFunction(file: IrFile, name: String): IrSimpleFunctionSymbol? =
        pluginContext.finderForSource(file).findClass(LombokNames.TABLE_ID)?.owner?.getSimpleFunction(name)

    private fun IrBlockBodyBuilder.emptyCollection(info: SingularCollectionInfo): IrExpression {
        val name = when (info.kind) {
            SingularKind.MAP -> "emptyMap"
            SingularKind.SET -> "emptySet"
            else -> "emptyList"
        }
        val symbol = pluginContext
            .finderForBuiltins()
            .findFunctions(CallableId(StandardClassIds.BASE_COLLECTIONS_PACKAGE, Name.identifier(name)))
            .first()
        return irCallWithSubstitutedType(symbol, info.typeArguments)
    }

    /**
     * `build()`'s per-field result: a size-based 3-way switch matching Lombok's own bytecode —
     * `0 -> canonical empty`, `1 -> canonical singleton` (List/Set only), `else -> defensive copy
     * wrapped unmodifiable`. Always non-null even though the field itself may never be initialized.
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildSingularResult(
        fieldRead: IrDeclarationReference,
        entityParameterType: IrType,
        useGuava: Boolean,
    ): IrExpression {
        val info = singularCollectionInfo(fieldRead.type) ?: return fieldRead
        if (info.kind == SingularKind.TABLE) {
            return buildTableSingularResult(fieldRead, info)
        }
        entityParameterType.guavaCollectionKindOrNull()?.let { guavaKind ->
            return buildGuavaSingularResult(fieldRead, info, guavaKind)
        }
        // `lombok.singular.useGuava`: whatever the declared collection type, build the Guava immutable collection
        // Lombok builds for it. Without Guava on the classpath, `FirLombokBuilderChecker` reports an error.
        if (useGuava) {
            return buildGuavaSingularResult(fieldRead, info, info.useGuavaCollectionKind())
        }
        if (info.sorted) {
            return buildSortedSingularResult(fieldRead, info, entityParameterType)
        }
        val builtIns = pluginContext.irBuiltIns
        // Built from `info`'s (already-substituted, builder-scoped) type arguments rather than the entity
        // constructor's own declared parameter type, which references the entity class's own type parameters
        // — foreign to the scope this expression is constructed in for a generic entity class.
        val resultType = when (info.kind) {
            SingularKind.MAP -> builtIns.mapClass.typeWith(info.typeArguments)
            SingularKind.SET -> builtIns.setClass.typeWith(info.typeArguments)
            else -> builtIns.listClass.typeWith(info.typeArguments)
        }

        val fieldTmp = irTemporary(fieldRead, nameHint = "singular")
        fun nonNullField() = irImplicitCast(irGet(fieldTmp), fieldRead.type.makeNotNull())

        val sizeGetter = if (info.kind == SingularKind.MAP) builtIns.mapClass.owner.getPropertyGetter("size")!!
        else builtIns.collectionClass.owner.getPropertyGetter("size")!!
        val sizeTmp = irTemporary(
            irIfNull(builtIns.intType, irGet(fieldTmp), irInt(0), irCallOp(sizeGetter, builtIns.intType, nonNullField())),
            nameHint = "size",
        )

        val branches = mutableListOf<IrBranch>(irBranch(irEquals(irGet(sizeTmp), irInt(0)), emptyCollection(info)))
        if (info.kind != SingularKind.MAP) {
            branches += irBranch(irEquals(irGet(sizeTmp), irInt(1)), singleElementCollection(info, nonNullField()))
        }
        branches += irElseBranch(unmodifiableDefensiveCopy(info, (fieldRead.symbol.owner as IrDeclaration).file, nonNullField()))

        return irWhen(resultType, branches)
    }

    /**
     * `build()`'s per-field result for a sorted `java.util` field, the way Lombok builds it: a fresh `TreeSet`/`TreeMap`
     * filled from the field, wrapped by the `Collections.unmodifiable*` function matching the entity's declared type.
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildSortedSingularResult(
        fieldRead: IrDeclarationReference,
        info: SingularCollectionInfo,
        entityParameterType: IrType,
    ): IrExpression {
        val builtIns = pluginContext.irBuiltIns
        val unmodifiableName = when (entityParameterType.classOrNull?.owner?.classId) {
            LombokNames.JAVA_NAVIGABLE_SET_ID -> "unmodifiableNavigableSet"
            LombokNames.JAVA_NAVIGABLE_MAP_ID -> "unmodifiableNavigableMap"
            else -> if (info.kind == SingularKind.MAP) "unmodifiableSortedMap" else "unmodifiableSortedSet"
        }
        val file = (fieldRead.symbol.owner as IrDeclaration).file
        val unmodifiable = pluginContext.finderForSource(file).findClass(JAVA_COLLECTIONS_ID)!!.owner
            .getSimpleFunction(unmodifiableName)!!

        val copy = irTemporary(newMutableBacking(info, file), nameHint = "sorted")
        val fieldTmp = irTemporary(fieldRead, nameHint = "singular")
        val source = irImplicitCast(irGet(fieldTmp), fieldRead.type.makeNotNull())
        val addAllCall = if (info.kind == SingularKind.MAP) {
            irCallOp(builtIns.mutableMapClass.owner.getSimpleFunction("putAll")!!, builtIns.unitType, irGet(copy), source)
        } else {
            irCallOp(builtIns.mutableCollectionClass.owner.getSimpleFunction("addAll")!!, builtIns.booleanType, irGet(copy), source)
        }
        +irIfThen(builtIns.unitType, irNotEquals(irGet(fieldTmp), irNull()), addAllCall)

        return irCallWithSubstitutedType(unmodifiable, info.typeArguments).apply { arguments[0] = irGet(copy) }
    }

    /** `build()`'s per-field result for a Guava-declared `@Singular` field: `field == null ? Guava.of() : Guava.copyOf(field)`. */
    private fun IrBlockBodyBuilder.buildGuavaSingularResult(
        fieldRead: IrDeclarationReference,
        info: SingularCollectionInfo,
        guavaKind: GuavaCollectionKind,
    ): IrExpression {
        val builtIns = pluginContext.irBuiltIns
        val expectedParamClassifiers = if (info.kind == SingularKind.MAP) {
            setOf(builtIns.mapClass, builtIns.mutableMapClass)
        } else {
            setOf(builtIns.collectionClass, builtIns.mutableCollectionClass)
        }
        return buildImmutableOfCopyOfResult(fieldRead, info, guavaKind.classId, expectedParamClassifiers)
    }

    /** `build()`'s per-field result for a `@Singular` table field: `field == null ? ImmutableTable.of() : ImmutableTable.copyOf(field)`. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildTableSingularResult(
        fieldRead: IrDeclarationReference,
        info: SingularCollectionInfo,
    ): IrExpression {
        val tableClassifier = pluginContext.finderForSource((fieldRead.symbol.owner as IrDeclaration).file).findClass(LombokNames.TABLE_ID)
            ?: return fieldRead
        return buildImmutableOfCopyOfResult(fieldRead, info, LombokNames.IMMUTABLE_TABLE_ID, setOf(tableClassifier))
    }

    /**
     * `build()`'s per-field result for an entity-declared immutable Guava type (`ImmutableList`/`ImmutableSet`/
     * `ImmutableMap`/`ImmutableTable` and friends): `field == null ? Immutable.of() : Immutable.copyOf(field)`.
     * [copyOfParamClassifiers] selects the `copyOf` overload whose sole parameter has one of these classifiers
     * (distinguishing e.g. `copyOf(Collection)` from `copyOf(Iterable)`/`copyOf(SortedSet)` overloads).
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.buildImmutableOfCopyOfResult(
        fieldRead: IrDeclarationReference,
        info: SingularCollectionInfo,
        immutableClassId: ClassId,
        copyOfParamClassifiers: Set<IrClassSymbol>,
    ): IrExpression {
        val immutableClass = pluginContext.finderForSource((fieldRead.symbol.owner as IrDeclaration).file).findClass(immutableClassId)
            ?: return fieldRead
        val resultType = immutableClass.typeWith(info.typeArguments)
        val staticFunctions = immutableClass.owner.declarations.filterIsInstance<IrSimpleFunction>()

        val ofFunction = staticFunctions.first {
            it.name.asString() == "of" && it.parameters.none { p -> p.kind == IrParameterKind.Regular }
        }
        val copyOfFunction = staticFunctions.first { function ->
            function.name.asString() == "copyOf" &&
                    function.parameters.singleOrNull { it.kind == IrParameterKind.Regular }
                        ?.let { (it.type as? IrSimpleType)?.classifier in copyOfParamClassifiers } == true
        }

        val fieldTmp = irTemporary(fieldRead, nameHint = "singular")
        val nonNullField = irImplicitCast(irGet(fieldTmp), fieldRead.type.makeNotNull())

        return irIfNull(
            resultType,
            irGet(fieldTmp),
            irCallWithSubstitutedType(ofFunction.symbol, info.typeArguments),
            irCallWithSubstitutedType(copyOfFunction.symbol, info.typeArguments).apply { arguments[0] = nonNullField },
        )
    }

    /** `listOf(element)` / `setOf(element)`, `element` being the collection's sole entry. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.singleElementCollection(info: SingularCollectionInfo, source: IrExpression): IrExpression {
        val builtIns = pluginContext.irBuiltIns
        val elementType = info.typeArguments.single()
        val iterator = irCallOp(
            builtIns.iterableClass.owner.getSimpleFunction("iterator")!!,
            builtIns.iteratorClass.typeWith(elementType),
            source,
        )
        val element = irCallOp(builtIns.iteratorClass.owner.getSimpleFunction("next")!!, elementType, iterator)
        val name = if (info.kind == SingularKind.SET) "setOf" else "listOf"
        val symbol = pluginContext
            .finderForBuiltins()
            .findFunctions(CallableId(StandardClassIds.BASE_COLLECTIONS_PACKAGE, Name.identifier(name)))
            .first { function ->
                val regular = function.owner.parameters.filter { it.kind == IrParameterKind.Regular }
                regular.size == 1 && regular.single().varargElementType == null
            }
        return irCallWithSubstitutedType(symbol, info.typeArguments).apply { arguments[0] = element }
    }

    /** A fresh mutable copy of [source], wrapped unmodifiable (falls back to the plain copy if the JDK wrapper can't be resolved). */
    private fun IrBlockBodyBuilder.unmodifiableDefensiveCopy(
        info: SingularCollectionInfo,
        file: IrFile,
        source: IrExpression,
    ): IrExpression =
        unmodifiableWrap(info, file, freshMutableCopy(info, file, source))

    /** A fresh `ArrayList`/`LinkedHashSet`/`LinkedHashMap`/`HashBasedTable` filled via `addAll`/`putAll` from [source]. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.freshMutableCopy(info: SingularCollectionInfo, file: IrFile, source: IrExpression): IrExpression {
        val builtIns = pluginContext.irBuiltIns
        // Resolved up front (rather than inside `irBlock`'s lambda) so a failed lookup can bail out via a
        // plain `return`, without relying on non-local-return semantics inside the block-building lambda.
        val tablePutAll = if (info.kind == SingularKind.TABLE) tableFunction(file, "putAll") ?: return source else null
        val backing = newMutableBacking(info, file)
        return irBlock(resultType = backing.type) {
            val copy = irTemporary(backing)
            val addAllCall = when (info.kind) {
                SingularKind.MAP ->
                    irCallOp(builtIns.mutableMapClass.owner.getSimpleFunction("putAll")!!, builtIns.unitType, irGet(copy), source)
                SingularKind.TABLE ->
                    irCallOp(tablePutAll!!, builtIns.unitType, irGet(copy), source)
                SingularKind.COLLECTION,
                SingularKind.SET,
                SingularKind.ITERABLE
                    -> irCallOp(builtIns.mutableCollectionClass.owner.getSimpleFunction("addAll")!!, builtIns.booleanType, irGet(copy), source)
            }
            +addAllCall
            +irGet(copy)
        }
    }

    /** `java.util.Collections.unmodifiableList/Set/Map(mutableCopy)`; returns [mutableCopy] unchanged if unresolved. */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.unmodifiableWrap(info: SingularCollectionInfo, file: IrFile, mutableCopy: IrExpression): IrExpression {
        val name = when (info.kind) {
            SingularKind.MAP -> "unmodifiableMap"
            SingularKind.SET -> "unmodifiableSet"
            SingularKind.COLLECTION, SingularKind.ITERABLE -> "unmodifiableList"
            // Table fields never reach this path: `buildSingularResult` routes them through `buildTableSingularResult` instead.
            SingularKind.TABLE -> shouldNotBeCalled()
        }
        val symbol = pluginContext.finderForSource(file).findClass(JAVA_COLLECTIONS_ID)?.owner?.getSimpleFunction(name)
            ?: return mutableCopy
        return irCallWithSubstitutedType(symbol, info.typeArguments).apply { arguments[0] = mutableCopy }
    }

    /**
     * A fresh, empty `ArrayList<T>`/`LinkedHashSet<T>`/`LinkedHashMap<K, V>`/`HashBasedTable<R, C, V>` matching [info]'s
     * shape, or a `TreeSet<T>`/`TreeMap<K, V>` for a sorted one.
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrBlockBodyBuilder.newMutableBacking(info: SingularCollectionInfo, file: IrFile): IrExpression {
        if (info.sorted) {
            val treeClassId = if (info.kind == SingularKind.MAP) LombokNames.JAVA_TREE_MAP_ID else LombokNames.JAVA_TREE_SET_ID
            val treeClass = pluginContext.finderForSource(file).findClass(treeClassId)!!
            val constructor = treeClass.owner.constructors.first { it.parameters.none { p -> p.kind == IrParameterKind.Regular } }
            return irCallConstructor(constructor.symbol, info.typeArguments).apply { type = treeClass.typeWith(info.typeArguments) }
        }
        if (info.kind == SingularKind.TABLE) {
            val hashBasedTableClass = pluginContext.finderForSource(file).findClass(LombokNames.HASH_BASED_TABLE_ID)!!
            val createFunction = hashBasedTableClass.owner.declarations.filterIsInstance<IrSimpleFunction>()
                .first { it.name.asString() == "create" && it.parameters.none { p -> p.kind == IrParameterKind.Regular } }
            return irCallWithSubstitutedType(createFunction.symbol, info.typeArguments)
        }
        val name = when (info.kind) {
            SingularKind.MAP -> "LinkedHashMap"
            SingularKind.SET -> "LinkedHashSet"
            SingularKind.COLLECTION, SingularKind.ITERABLE -> "ArrayList"
            SingularKind.TABLE -> shouldNotBeCalled() // handled above
        }
        val classSymbol = pluginContext
            .finderForBuiltins()
            .findClass(ClassId(StandardClassIds.BASE_COLLECTIONS_PACKAGE, Name.identifier(name)))!!
        val constructor = classSymbol.owner.constructors.first { it.parameters.none { p -> p.kind == IrParameterKind.Regular } }
        return irCallConstructor(constructor.symbol, info.typeArguments).apply { type = classSymbol.typeWith(info.typeArguments) }
    }

    /**
     * `toBuilder()`'s per-singular-field value: a fresh mutable copy of the entity's own (immutable)
     * collection, never an alias of it — or `null` if the entity's value is itself `null`.
     */
    private fun IrBlockBodyBuilder.copySingularValue(field: IrField, entityValue: IrExpression): IrExpression {
        val info = singularCollectionInfo(field.type) ?: return entityValue
        if (!entityValue.type.isNullable()) {
            return freshMutableCopy(info, field.file, entityValue)
        }
        val tmp = irTemporary(entityValue)
        val nonNullSource = irImplicitCast(irGet(tmp), entityValue.type.makeNotNull())
        return irIfNull(field.type, irGet(tmp), irNull(), freshMutableCopy(info, field.file, nonNullSource))
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrClass.builderConstructor(): IrConstructor =
        primaryConstructor ?: constructors.first()

    /**
     * The entity constructor or function this builder's [build] should invoke. `@Builder` may annotate the
     * class/primary constructor, a secondary constructor, a member function, or a function declared inside
     * the entity's companion object (the Kotlin analogue of a Java static factory method) — so neither the
     * primary-constructor nor the first-constructor fallback is always correct.
     * [entitySymbol] (from [BuilderDeclarationType.Function.Build]) pins down exactly
     * which declaration by matching against the symbol recorded on each constructor's metadata.
     *
     * A class-level `@Builder` contributes the class's own symbol, which matches no constructor and thereby
     * leaves the fallback in charge - the right outcome, as such a builder builds via the primary one.
     */
    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun IrClass.entityCallableFor(entitySymbol: FirBasedSymbol<*>): IrFunction {
        return constructors.firstOrNull { it.firSymbol == entitySymbol }
            ?: functions.firstOrNull { it.firSymbol == entitySymbol }
            ?: companionObject()?.functions?.firstOrNull { it.firSymbol == entitySymbol }
            ?: builderConstructor()
    }

    /**
     * The front-end symbol this declaration was produced from, as recorded on its metadata by fir2ir, or
     * `null` for a declaration carrying no such metadata.
     */
    private val IrMetadataSourceOwner.firSymbol: DeclarationSymbolMarker?
        get() = (metadata as? DeclarationSymbolOwner)?.symbol

    /**
     * Builds `constructor(...)` for the entity this `build()` returns. (Builders are instantiated by
     * [irConstructBuilder] instead, which additionally handles the inner-class case.)
     *
     * Both the call's type arguments and its result type are taken from [declaration]'s return type rather
     * than from the constructor's own declaration. This matters for generic classes (KT-83334):
     *  - the type arguments must be present, otherwise a constructor call with zero type arguments for a
     *    generic class crashes JVM synthetic-accessor lowering;
     *  - the result type must reference the type parameter that is in scope at the call site (this
     *    function's / its class's parameter), not the constructed class's own parameter. For a factory
     *    like `fun build(): Foo<T>` on `FooBuilder<T>`, the constructor's declared return type `Foo<T of Foo>`
     *    mentions a parameter out of scope there and fails IR validation.
     */
    private fun IrBlockBodyBuilder.irConstruct(declaration: IrSimpleFunction, constructor: IrConstructor): IrConstructorCall =
        irCallConstructor(constructor.symbol, declaration.constructedTypeArguments()).apply {
            type = declaration.returnType
        }

    private fun IrSimpleFunction.constructedTypeArguments(): List<IrType> =
        (returnType as? IrSimpleType)?.arguments?.mapNotNull { it.typeOrNull } ?: emptyList()

    /**
     * Builds the call whose result [buildBuildMethod] returns: the entity constructor, or the
     * `@Builder`-annotated function together with the receiver it has to be invoked on.
     *
     * For a function this mirrors [irConstruct]'s handling of the result type for the same KT-83334 reason
     * (see its doc) — it must reference the type parameter in scope at the call site ([declaration]'s own),
     * not the callee's own declared return type.
     *
     * The type arguments come from [builderClass], whose type parameters are fresh copies of the callee's own —
     * one per parameter, in the same order (see `AbstractBuilderGenerator.extractTypeParametersMapping`). Unlike
     * [irConstruct], they can't be read off the return type: an annotated function's return type is arbitrary,
     * so its type arguments need not line up with its type parameters. It may list them in a different
     * order (`fun <T, M> create(t: T, m: M): Klass<M, T>`), mention only some of them, or not be a class type at
     * all (`fun <M> method(m: M): M`).
     */
    private fun IrBlockBodyBuilder.irInvokeEntityCallable(
        declaration: IrSimpleFunction,
        builderClass: IrClass,
        entityClass: IrClass,
        callable: IrFunction,
    ): IrMemberAccessExpression<*> {
        if (callable is IrConstructor) return irConstruct(declaration, callable)

        val function = callable as IrSimpleFunction
        return irCall(function.symbol, declaration.returnType, builderClass.typeParameters.map { it.defaultType }).apply {
            arguments[0] = irEntityFunctionReceiver(function, entityClass)
        }
    }

    /**
     * The receiver `build()` invokes the `@Builder`-annotated [function] on. A companion factory is reached through
     * the companion object itself; a plain member function through the entity instance `builder()` was called on,
     * which an inner builder class holds as its outer `this`.
     */
    private fun IrBuilderWithScope.irEntityFunctionReceiver(function: IrSimpleFunction, entityClass: IrClass): IrExpression {
        val owner = function.parent as IrClass
        return if (owner == entityClass) irGet(entityClass.thisReceiver!!) else irGetObject(owner.symbol)
    }

    private val IrMetadataSourceOwner.correspondsToForPropertyWhichIsNotIncludedIntoBuilder: Boolean
        get() {
            val fir = (metadata as? FirMetadataSource)?.fir as? FirCallableDeclaration ?: return false
            val property = fir.correspondingPropertyForBuilderSetter as? FirPropertySymbol ?: return false
            return property.whyNotIncludedInBuilder(parameterNames = emptySet(), resolveInProcess = false) != null
        }

    private fun IrBlockBodyBuilder.buildSelf(declaration: IrSimpleFunction) {
        val thisParameter = declaration.dispatchReceiverParameter!!
        +irReturn(irGet(thisParameter))
    }
}
