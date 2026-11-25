/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.backend.generators

import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.isKotlinValhallaValueClass
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.backend.*
import org.jetbrains.kotlin.fir.backend.utils.convertWithOffsets
import org.jetbrains.kotlin.fir.backend.utils.unwrapCallRepresentative
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.comparators.FirCallableDeclarationComparator
import org.jetbrains.kotlin.fir.declarations.comparators.FirMemberDeclarationComparator
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertyGetter
import org.jetbrains.kotlin.fir.declarations.impl.FirDefaultPropertySetter
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.expressions.FirDelegatedConstructorCall
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirReplExpressionReference
import org.jetbrains.kotlin.fir.extensions.declarationGenerators
import org.jetbrains.kotlin.fir.extensions.extensionService
import org.jetbrains.kotlin.fir.extensions.generatedMembers
import org.jetbrains.kotlin.fir.extensions.generatedNestedClassifiers
import org.jetbrains.kotlin.fir.isDisabled
import org.jetbrains.kotlin.fir.languageVersionSettings
import org.jetbrains.kotlin.fir.moduleData
import org.jetbrains.kotlin.fir.references.toResolvedConstructorSymbol
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resultOrNull
import org.jetbrains.kotlin.fir.scopes.impl.isCompilerGeneratedCompanion
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.Scope
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.resolve.DataClassResolver
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment

internal class ClassMemberGenerator(
    private val c: Fir2IrComponents,
    private val visitor: Fir2IrVisitor,
    private val conversionScope: Fir2IrConversionScope,
    private val cleaner: FirDeclarationsContentCleaner,
) : Fir2IrComponents by c {
    private fun <T : IrDeclaration> applyParentFromStackTo(declaration: T): T = conversionScope.applyParentFromStackTo(declaration)

    fun convertClassContent(irClass: IrClass, klass: FirClass): Unit = conversionScope.withContainingFirClass(klass) {
        declarationStorage.enterScope(irClass.symbol)
        conversionScope.withClass(irClass) {
            val allDeclarations = buildList {
                addAll(klass.declarations)
                if (klass is FirRegularClass && session.extensionService.declarationGenerators.isNotEmpty()) {
                    addAll(klass.generatedMembers(session).sortedWith(FirCallableDeclarationComparator))
                    addAll(klass.generatedNestedClassifiers(session).sortedWith(FirMemberDeclarationComparator))

                    if (klass.symbol.isCompilerGeneratedCompanion()) {
                        @OptIn(UnsafeDuringIrConstructionAPI::class)
                        val metadata = irClass.findDeclaration<IrConstructor> { it.isPrimary }?.metadata
                        if (metadata is FirMetadataSource.Function) {
                            add(metadata.fir)
                        }
                    }
                }
            }

            val primaryConstructor = allDeclarations.firstOrNull { it is FirConstructor && it.isPrimary } as FirConstructor?

            @OptIn(UnsafeDuringIrConstructionAPI::class)
            val irPrimaryConstructor = primaryConstructor?.let { declarationStorage.getCachedIrConstructorSymbol(it)!!.owner }
            if (irPrimaryConstructor != null) {
                with(declarationStorage) {
                    enterScope(irPrimaryConstructor.symbol)
                    irPrimaryConstructor.putParametersInScope(primaryConstructor)
                    convertFunctionContent(irPrimaryConstructor, primaryConstructor, containingClass = klass)
                    cleaner.cleanConstructor(primaryConstructor)
                }
            }

            allDeclarations.forEach { declaration ->
                when (declaration) {
                    is FirTypeAlias -> {}
                    is FirConstructor if declaration.isPrimary -> {}
                    is FirRegularClass if declaration.visibility == Visibilities.Local -> {
                        val irNestedClass = classifierStorage.getIrClass(declaration)
                        irNestedClass.parent = irClass
                        conversionScope.withParent(irNestedClass) {
                            convertClassContent(irNestedClass, declaration)
                        }
                    }
                    else -> declaration.accept(visitor, null)
                }
            }

            // Move field-from-parameter initializations before the delegating super call for full value class primary
            // constructors that must assign their fields before `super(...)`: those with a non-Any (value class) superclass,
            // and — under Project Valhalla (JVM) — every full value class, since its strict fields (JEP 401) must be definitely
            // assigned before `super()` even when it extends `Any`. Non-Valhalla backends (e.g. JS/ES6, where `this` may not be
            // used before `super()`) keep the plain order for `Any`-extending value classes.
            @OptIn(UnsafeDuringIrConstructionAPI::class)
            if (!configuration.skipBodies && irPrimaryConstructor != null && irClass.isFullValueClass && irClass.isFinalClass &&
                (irClass.superClass != null || irClass.isValhallaFullValueClass())
            ) {
                moveFieldFromParameterInitsBeforeSuperCall(irPrimaryConstructor, irClass)
            }

            annotationGenerator.generate(irClass, klass)
            if (irPrimaryConstructor != null) {
                declarationStorage.leaveScope(irPrimaryConstructor.symbol)
            }
        }
        declarationStorage.leaveScope(irClass.symbol)
    }

    fun <T : IrFunction> convertFunctionContent(irFunction: T, firFunction: FirFunction?, containingClass: FirClass?): T {
        conversionScope.withParent(irFunction) {
            if (firFunction != null) {
                if (irFunction !is IrConstructor || !irFunction.isPrimary) {
                    // Scope for primary constructor should be entered before class declaration processing
                    with(declarationStorage) {
                        enterScope(irFunction.symbol)
                        irFunction.putParametersInScope(firFunction)
                    }
                }
                val irParameters = parameters.filter { it.kind == IrParameterKind.Regular }
                val annotationMode = containingClass?.classKind == ClassKind.ANNOTATION_CLASS && irFunction is IrConstructor
                for ([valueParameter, firValueParameter] in irParameters.zip(firFunction.valueParameters)) {
                    visitor.withAnnotationMode(enableAnnotationMode = annotationMode) {
                        valueParameter.setDefaultValue(firValueParameter)
                    }
                    cleaner.cleanValueParameter(firValueParameter)
                }
                annotationGenerator.generate(irFunction, firFunction)
            }
            if (firFunction is FirConstructor && irFunction is IrConstructor && !firFunction.isExpect && !irFunction.isExternal) {
                if (!configuration.skipBodies) {
                    val body = factory.createBlockBody(startOffset, endOffset)
                    val delegatedConstructor = firFunction.delegatedConstructor
                    val irClass = parent as IrClass
                    if (delegatedConstructor != null) {
                        val irDelegatingConstructorCall = conversionScope.forDelegatingConstructorCall(irFunction, irClass) {
                            val sourceFirElement = if (firFunction.isPrimary) containingClass!! else delegatedConstructor
                            sourceFirElement.convertWithOffsets { startOffset, endOffset ->
                                delegatedConstructor.toIrDelegatingConstructorCall(startOffset, endOffset)
                            }
                        }
                        body.statements += irDelegatingConstructorCall
                    }

                    if (delegatedConstructor?.isThis == false) {
                        val sourceFirElement = if (firFunction.isPrimary) containingClass!! else firFunction
                        body.statements += sourceFirElement.convertWithOffsets { startOffset, endOffset ->
                            IrInstanceInitializerCallImpl(
                                startOffset, endOffset, irClass.symbol, this@ClassMemberGenerator.builtins.unitType,
                            )
                        }
                    }

                    val regularBody = firFunction.body?.let { visitor.convertToIrBlockBody(it) }
                    if (regularBody != null) {
                        body.statements += regularBody.statements
                    }
                    // Constructor of `Any` is a special case because
                    // constructors of other classes have at least a delegation call to a super constructor
                    if (body.statements.isNotEmpty() || containingClass?.classId == StandardClassIds.Any) {
                        irFunction.body = body
                    }
                }
            } else if (irFunction !is IrConstructor && !irFunction.isExpect) {
                when {
                    // Create fake bodies for Enum.values/Enum.valueOf
                    irFunction.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER -> {
                        val kind = Fir2IrDeclarationStorage.ENUM_SYNTHETIC_NAMES.getValue(irFunction.name)
                        irFunction.body = IrSyntheticBodyImpl(startOffset, endOffset, kind)
                    }
                    irFunction.parent is IrClass && irFunction.parentAsClass.isData -> {
                        require(irFunction is IrSimpleFunction)
                        when {
                            DataClassResolver.isComponentLike(irFunction.name) -> when (firFunction?.body) {
                                null -> dataClassMembersGenerator.registerCopyOrComponentFunction(irFunction)
                                else -> irFunction.body = convertBody(firFunction)
                            }
                            DataClassResolver.isCopy(irFunction.name) -> when (firFunction?.body) {
                                null -> dataClassMembersGenerator.registerCopyOrComponentFunction(irFunction)
                                else -> irFunction.body = convertBody(firFunction)
                            }
                            else -> irFunction.body = convertBody(firFunction)
                        }
                    }
                    else -> {
                        irFunction.body = convertBody(firFunction)
                    }
                }
            }
            if (firFunction != null && (irFunction !is IrConstructor || !irFunction.isPrimary)) {
                // Scope for primary constructor should be left after class declaration
                declarationStorage.leaveScope(irFunction.symbol)
            }
        }
        return irFunction
    }

    private fun IrFunction.convertBody(firFunction: FirFunction?): IrBlockBody? {
        val firBody = firFunction?.body
        return when {
            firBody == null -> null
            configuration.skipBodies -> factory.createBlockBody(startOffset, endOffset).also { body ->
                val expression =
                    IrErrorExpressionImpl(startOffset, endOffset, builtins.nothingType, SKIP_BODIES_ERROR_DESCRIPTION)
                body.statements.add(
                    IrReturnImpl(startOffset, endOffset, builtins.nothingType, symbol, expression)
                )
            }
            else -> visitor.convertToIrBlockBody(firBody, buildEqualityBoundPrologue(firFunction))
        }
    }

    private fun IrFunction.buildEqualityBoundPrologue(firFunction: FirFunction?): List<IrStatement>? {
        if (firFunction == null || configuration.skipBodies || LanguageFeature.StrictEquals.isDisabled()) return null
        val equalityBoundConeType = (firFunction as? FirNamedFunction)?.equalityBoundTypeOfParameter
            ?: return null
        val irBoundType = equalityBoundConeType.toIrType()

        val otherParam = parameters.singleOrNull { it.kind == IrParameterKind.Regular }
            ?: return null
        val thisReceiver = dispatchReceiverParameter
            ?: return null
        return buildList {
            // if (this === other) return true — only for non-value classes
            if ((parent as? IrClass)?.isValue == false) {
                val eqeqeqCall = IrCallImplWithShape(
                    startOffset, endOffset, builtins.booleanType, builtins.eqeqeqSymbol,
                    typeArgumentsCount = 0, valueArgumentsCount = 2, contextParameterCount = 0,
                    hasDispatchReceiver = false, hasExtensionReceiver = false,
                    origin = IrStatementOrigin.EQEQEQ,
                ).apply {
                    arguments[0] = IrGetValueImpl(startOffset, endOffset, thisReceiver.type, thisReceiver.symbol)
                    arguments[1] = IrGetValueImpl(startOffset, endOffset, otherParam.type, otherParam.symbol)
                }
                val returnTrue = IrReturnImpl(
                    startOffset, endOffset, builtins.nothingType, symbol,
                    IrConstImpl.boolean(startOffset, endOffset, builtins.booleanType, true),
                )
                this += IrWhenImpl(startOffset, endOffset, builtins.unitType, IrStatementOrigin.IF).apply {
                    branches += IrBranchImpl(
                        eqeqeqCall,
                        IrBlockImpl(startOffset, endOffset, builtins.unitType).apply { statements += returnTrue }
                    )
                }
            }

            // if (other !is <equalityBoundType>) return false
            val notIsCheck = IrTypeOperatorCallImpl(
                startOffset, endOffset, builtins.booleanType,
                IrTypeOperator.NOT_INSTANCEOF, irBoundType,
                IrGetValueImpl(startOffset, endOffset, otherParam.type, otherParam.symbol),
            )
            val returnFalse = IrReturnImpl(
                startOffset, endOffset, builtins.nothingType, symbol,
                IrConstImpl.boolean(startOffset, endOffset, builtins.booleanType, false),
            )
            this += IrWhenImpl(startOffset, endOffset, builtins.unitType, IrStatementOrigin.IF).apply {
                branches += IrBranchImpl(
                    notIsCheck,
                    IrBlockImpl(startOffset, endOffset, builtins.unitType).apply { statements += returnFalse }
                )
            }
        }
    }

    fun convertPropertyContent(irProperty: IrProperty, property: FirProperty): IrProperty {
        val initializer = property.backingField?.initializer ?: property.initializer
        val delegate = property.delegate
        val propertyType = property.returnTypeRef.toIrType()
        // REPL snippet properties are initialized within the `$$eval` function.
        val initializerExpression = (initializer ?: delegate)?.takeIf { it !is FirReplExpressionReference }
        irProperty.initializeBackingField(property, initializerExpression = initializerExpression)
        val needGenerateDefaultGetter = property.getter is FirDefaultPropertyGetter ||
                (property.getter == null && irProperty.parent is IrScript && property.destructuringDeclarationContainerVariable != null)

        irProperty.getter?.setPropertyAccessorContent(
            property.getter, irProperty,
            fieldType = irProperty.backingField?.type?.takeIf { property.hasExplicitBackingField } ?: propertyType,
            isDefault = needGenerateDefaultGetter
        )
        // Create fake body for Enum.entries
        if (irProperty.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER) {
            val kind = Fir2IrDeclarationStorage.ENUM_SYNTHETIC_NAMES.getValue(irProperty.name)
            irProperty.getter!!.body = IrSyntheticBodyImpl(irProperty.startOffset, irProperty.endOffset, kind)
        }

        if (property.isVar) {
            irProperty.setter?.setPropertyAccessorContent(
                property.setter, irProperty,
                fieldType = irProperty.backingField?.type?.takeIf { property.hasExplicitBackingField } ?: propertyType,
                isDefault = property.setter is FirDefaultPropertySetter
            )
        }
        annotationGenerator.generate(irProperty, property)
        return irProperty
    }

    fun convertFieldContent(irField: IrField, field: FirField): IrField {
        conversionScope.withParent(irField) {
            declarationStorage.enterScope(irField.symbol)
            val initializerExpression = field.initializer
            if (irField.initializer == null && initializerExpression != null && !configuration.skipBodies) {
                irField.initializer = IrFactoryImpl.createExpressionBody(visitor.convertToIrExpression(initializerExpression))
            }
            declarationStorage.leaveScope(irField.symbol)
        }
        return irField
    }

    private fun IrProperty.initializeBackingField(
        property: FirProperty,
        initializerExpression: FirExpression?
    ) {
        val irField = backingField ?: return
        val isAnnotationParameter = (irField.parent as? IrClass)?.kind == ClassKind.ANNOTATION_CLASS
        if (!configuration.skipBodies || isAnnotationParameter || property.isConst) {
            conversionScope.withParent(irField) {
                declarationStorage.enterScope(this@initializeBackingField.symbol)
                // NB: initializer can be already converted
                if (initializer == null && initializerExpression != null) {
                    initializer = IrFactoryImpl.createExpressionBody(
                        run {
                            val isDelegate = property.delegate != null
                            visitor.convertToIrExpression(
                                initializerExpression,
                                isDelegate = isDelegate,
                                expectedType = runIf(!isDelegate) { property.returnTypeRef.coneType }
                            )
                        }
                    )
                }
                declarationStorage.leaveScope(this@initializeBackingField.symbol)
            }
        }
        property.backingField?.let { annotationGenerator.generate(irField, it) }
    }

    private fun IrSimpleFunction.setPropertyAccessorContent(
        propertyAccessor: FirPropertyAccessor?,
        correspondingProperty: IrProperty,
        fieldType: IrType,
        isDefault: Boolean
    ) {
        conversionScope.withFunction(this) {
            applyParentFromStackTo(this)
            convertFunctionContent(this, propertyAccessor, containingClass = null)
            if (isDefault) {
                conversionScope.withParent(this) {
                    declarationStorage.enterScope(this.symbol)
                    val backingField = correspondingProperty.backingField
                    val fieldSymbol = backingField?.symbol
                    val declaration = this
                    if (fieldSymbol != null && !configuration.skipBodies) {
                        body = factory.createBlockBody(
                            startOffset, endOffset,
                            listOf(
                                if (isSetter) {
                                    IrSetFieldImpl(startOffset, endOffset, fieldSymbol, builtins.unitType).apply {
                                        setReceiver(declaration)
                                        value = IrGetValueImpl(
                                            startOffset,
                                            endOffset,
                                            fieldType,
                                            parameters.first { it.kind == IrParameterKind.Regular }.symbol
                                        )
                                    }
                                } else {
                                    IrReturnImpl(
                                        startOffset, endOffset, builtins.nothingType, symbol,
                                        IrGetFieldImpl(startOffset, endOffset, fieldSymbol, fieldType).setReceiver(declaration)
                                    )
                                }
                            )
                        )
                    }
                    declarationStorage.leaveScope(this.symbol)
                }
            }
        }
    }

    // A full value class is compiled as a Project Valhalla value class (with strict instance fields) starting from the mode that
    // enables full value classes. The mode is JVM-only, so this is `false` on other backends. Inline value classes are handled
    // separately in JvmInlineClassLowering.
    private fun IrClass.isValhallaFullValueClass(): Boolean =
        isFullValueClass && valueClassRepresentation.isKotlinValhallaValueClass(configuration.languageVersionSettings)

    private fun moveFieldFromParameterInitsBeforeSuperCall(irConstructor: IrConstructor, irClass: IrClass) {
        val body = irConstructor.body ?: return
        requireWithAttachment(condition = body is IrBlockBody, message = { "Expected IrBlockBody" }) {
            withEntry("body", body.dump())
        }

        // Evaluate the super constructor arguments into temporaries before the field assignments, so that nothing branches between
        // the assignments and the super constructor call: value classes compiled to JVM value classes (Valhalla) require this.
        // For example, `value class A(val x: Int) : Base(if (x > 0) 1 else 2)` gets the constructor body
        // `val superArgument = if (x > 0) 1 else 2; this.x = x; super(superArgument)`.
        // If it was `this.x = x; val superArgument = if (x > 0) 1 else 2; super(superArgument)`, the JVM would fail to load the class.
        val fieldInits = generateFieldInitializers(irClass)
        unwrapOutOfOrderArgumentsBlockIntoBody(body)
        val superCallIndex = body.statements.indexOfFirst { it is IrDelegatingConstructorCall }
        val superArgumentTemporaries = extractSuperCallArgumentsToTemporaries(body, superCallIndex, irConstructor)
        body.statements.addAll(maxOf(superCallIndex, 0), superArgumentTemporaries + fieldInits)
    }

    private fun unwrapOutOfOrderArgumentsBlockIntoBody(body: IrBlockBody) {
        // Arguments passed by name out of order are already evaluated into temporaries, but inside a block together with the call;
        // the block is unwrapped into the body, so that the field assignments can go between those temporaries and the call.
        val reorderingIndex = body.statements.indexOfFirst {
            it is IrBlock && it.origin == IrStatementOrigin.ARGUMENTS_REORDERING_FOR_CALL && it.statements.lastOrNull() is IrDelegatingConstructorCall
        }
        if (reorderingIndex >= 0) {
            val reordering = body.statements.removeAt(reorderingIndex) as IrBlock
            body.statements.addAll(reorderingIndex, reordering.statements)
        }
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun extractSuperCallArgumentsToTemporaries(
        body: IrBlockBody,
        superCallIndex: Int,
        irConstructor: IrConstructor,
    ): List<IrVariable> = buildList {
        val superCall = body.statements.getOrNull(superCallIndex) as? IrDelegatingConstructorCall ?: return@buildList
        val parameters = superCall.symbol.owner.parameters
        val scope = Scope(irConstructor.symbol)
        for (index in superCall.arguments.indices) {
            // Each temporary has the parameter's type, so that the conversion to it, which may branch too (e.g. boxing a nullable inline
            // class passed as `Any?`), also happens before the field assignments.
            val argument = superCall.arguments[index] ?: continue
            val parameterType = parameters[index].type.eraseTypeParameters()
            if ((argument is IrGetValue || argument is IrConst) && argument.type == parameterType) continue
            // An explicit cast keeps the coercion in the temporary, which would otherwise be inlined back into the call.
            val coercedArgument = if (argument.type == parameterType) argument else IrTypeOperatorCallImpl(
                argument.startOffset, argument.endOffset, parameterType, IMPLICIT_CAST, parameterType, argument,
            )
            val temporary = scope.createTemporaryVariable(coercedArgument, nameHint = "superArgument", irType = parameterType)
            add(temporary)
            superCall.arguments[index] = IrGetValueImpl(argument.startOffset, argument.endOffset, temporary.symbol)
        }
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun generateFieldInitializers(irClass: IrClass): List<IrSetFieldImpl> = buildList {
        for (declaration in irClass.declarations) {
            val field = (declaration as? IrProperty)?.backingField ?: continue
            val initializer = field.initializer ?: continue
            if ((initializer.expression as? IrGetValue)?.origin != IrStatementOrigin.INITIALIZE_PROPERTY_FROM_PARAMETER) continue
            val fieldInitialization = IrSetFieldImpl(
                initializer.startOffset, initializer.endOffset,
                field.symbol,
                IrGetValueImpl(initializer.startOffset, initializer.endOffset, irClass.thisReceiver!!.symbol),
                initializer.expression,
                builtins.unitType,
                IrStatementOrigin.INITIALIZE_FIELD,
            )
            add(fieldInitialization)
            field.initializer = null
        }
    }

    private fun IrFieldAccessExpression.setReceiver(declaration: IrDeclaration): IrFieldAccessExpression {
        if (declaration is IrFunction) {
            val dispatchReceiver = declaration.dispatchReceiverParameter
            if (dispatchReceiver != null) {
                receiver = IrGetValueImpl(startOffset, endOffset, dispatchReceiver.symbol)
            }
        }
        return this
    }

    internal fun FirDelegatedConstructorCall.toIrDelegatingConstructorCall(startOffset: Int, endOffset: Int): IrExpression {
        val constructedIrType = constructedTypeRef.toIrType()
        val referencedSymbol = calleeReference.toResolvedConstructorSymbol()
            ?: return IrErrorCallExpressionImpl(startOffset, endOffset, constructedIrType, "Cannot find delegated constructor call")

        // Unwrap substitution overrides from both derived class and a superclass
        val constructorSymbol = referencedSymbol
            .unwrapCallRepresentative(referencedSymbol.containingClassLookupTag())
            .unwrapCallRepresentative(referencedSymbol.resolvedReturnType.classLikeLookupTagIfAny)

        check(constructorSymbol is FirConstructorSymbol)

        val irConstructorSymbol = declarationStorage.getIrFunctionSymbol(constructorSymbol) as IrConstructorSymbol
        val typeArguments = constructedTypeRef.coneType.fullyExpandedType().typeArguments
        val constructor = constructorSymbol.fir
        /*
         * We should generate enum constructor call only if it is used to create new enum entry (so it's a super constructor call)
         * If it is this constructor call that we are facing secondary constructor of enum, and should generate
         *   regular delegating constructor call
         *
         * enum class Some(val x: Int) {
         *   A(); // <---- super call, IrEnumConstructorCall
         *
         *   constructor() : this(10) // <---- this call, IrDelegatingConstructorCall
         * }
         */
        @OptIn(UnexpandedTypeCheck::class)
        val call = if ((constructor.isFromEnumClass || constructor.returnTypeRef.isEnum) && this.isSuper) {
            IrEnumConstructorCallImplWithShape(
                startOffset, endOffset,
                constructedIrType,
                irConstructorSymbol,
                typeArgumentsCount = constructor.typeParameters.size,
                valueArgumentsCount = constructor.valueParameters.size,
                contextParameterCount = constructor.contextParameters.size,
                hasDispatchReceiver = constructor.dispatchReceiverType != null,
                hasExtensionReceiver = constructor.isExtension,
            )
        } else {
            IrDelegatingConstructorCallImplWithShape(
                startOffset, endOffset,
                builtins.unitType,
                irConstructorSymbol,
                typeArgumentsCount = constructor.typeParameters.size,
                valueArgumentsCount = constructor.valueParameters.size + constructor.contextParameters.size,
                contextParameterCount = constructor.contextParameters.size,
                hasDispatchReceiver = constructor.dispatchReceiverType != null,
                hasExtensionReceiver = constructor.isExtension,
            )
        }

        if (constructor.typeParameters.isNotEmpty() && typeArguments.isNotEmpty()) {
            for ([index, typeArgument] in typeArguments.withIndex()) {
                if (index >= constructor.typeParameters.size) break
                call.typeArguments[index] = (typeArgument as ConeKotlinTypeProjection).type.toIrType()
            }
        }

        with(callGenerator) {
            declarationStorage.enterScope(irConstructorSymbol)
            return call.applyReceiversAndArguments(this@toIrDelegatingConstructorCall, constructorSymbol, null).also {
                declarationStorage.leaveScope(irConstructorSymbol)
            }
        }
    }

    private fun IrValueParameter.setDefaultValue(firValueParameter: FirValueParameter) {
        if (session.languageVersionSettings.getFlag(AnalysisFlags.stdlibCompilation) &&
            session.moduleData.isCommon &&
            ((conversionScope.parent() as? IrConstructor)?.parent as? IrClass)?.classId == StandardClassIds.Enum
        ) {
            return // TODO: Remove when KT-67381 is implemented
        }

        val firDefaultValue = firValueParameter.evaluatedInitializer?.resultOrNull<FirExpression>() ?: firValueParameter.defaultValue
        if (firDefaultValue != null) {
            this.defaultValue = when {
                configuration.skipBodies && parent.isDataClassCopy ->
                    // Replicate K1 behavior, which removes default values of data class copy parameters in skipBodies (kapt) mode.
                    null
                configuration.skipBodies && !parent.isAnnotationConstructor ->
                    factory.createExpressionBody(
                        IrErrorExpressionImpl(startOffset, endOffset, builtins.nothingType, SKIP_BODIES_ERROR_DESCRIPTION)
                    )
                else ->
                    factory.createExpressionBody(
                        visitor.convertToIrExpression(firDefaultValue, expectedType = firValueParameter.returnTypeRef.coneType)
                    )
            }
        }
    }

    private val IrElement.isAnnotationConstructor: Boolean
        get() = this is IrConstructor && parentAsClass.isAnnotationClass

    private val IrElement.isDataClassCopy: Boolean
        get() = this is IrSimpleFunction && DataClassResolver.isCopy(name) && parent.let { it is IrClass && it.isData }
}
