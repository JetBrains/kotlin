/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/ir/ir.tree/tree-generator/ReadMe.md.
// DO NOT MODIFY IT MANUALLY.

@file:Suppress("UNCHECKED_CAST", "DuplicatedCode", "unused", "RedundantNullableReturnType")

package org.jetbrains.kotlin.bir

@OptIn(org.jetbrains.kotlin.DeprecatedCompilerApi::class)
class Ir2BirConverter(session: BirSession) : Ir2BirConverterBase(session) {
    override fun visitValueParameter(declaration: org.jetbrains.kotlin.ir.declarations.IrValueParameter, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirValueParameterImpl else BirValueParameterImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.type = ir.type
        b.kind = ir.kind
        b.isAssignable = ir.isAssignable
        b.varargElementType = ir.varargElementType
        b.isCrossinline = ir.isCrossinline
        b.isNoinline = ir.isNoinline
        b.isHidden = ir.isHidden
        if (!signatureOnly) b._defaultValue = ir.defaultValue?.let { b.adopt(it.accept(this, null)) } as BirExpressionBody?
        finish(b)
        return b
    }

    override fun visitClass(declaration: org.jetbrains.kotlin.ir.declarations.IrClass, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirClassImpl else BirClassImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.isExternal = ir.isExternal
        b.visibility = ir.visibility
        if (ir.typeParameters.isNotEmpty()) { b._typeParameters.reserve(ir.typeParameters.size); for (c in ir.typeParameters) b._typeParameters.addRaw(c.accept(this, null)) }
        if (stubMode) lazyDeclarations(b._declarations, ir) else for (c in ir.declarations) b._declarations.addRaw(c.accept(this, null))
        b.metadata = ir.metadata
        b.kind = ir.kind
        b.modality = ir.modality
        b.isCompanion = ir.isCompanion
        b.isInner = ir.isInner
        b.isData = ir.isData
        b.isValue = ir.isValue
        b.isExpect = ir.isExpect
        b.isFun = ir.isFun
        b.isError = ir.isError
        b.hasEnumEntries = ir.hasEnumEntries
        b.source = ir.source
        b.superTypes = ir.superTypes
        b._thisReceiver = ir.thisReceiver?.let { b.adopt(it.accept(this, null)) } as BirValueParameter?
        b.valueClassRepresentation = ir.valueClassRepresentation
        b.sealedSubclasses = refList(ir.sealedSubclasses) as List<BirClassSymbol>
        finish(b)
        return b
    }

    override fun visitAnonymousInitializer(declaration: org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirAnonymousInitializerImpl else BirAnonymousInitializerImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.isStatic = ir.isStatic
        b._body = if (stubMode) b.adopt(BirBlockBodyImpl()) as BirBlockBody else b.adopt(ir.body.accept(this, null)) as BirBlockBody
        finish(b)
        return b
    }

    override fun visitTypeParameter(declaration: org.jetbrains.kotlin.ir.declarations.IrTypeParameter, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirTypeParameterImpl else BirTypeParameterImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.variance = ir.variance
        b.index = ir.index
        b.isReified = ir.isReified
        b.superTypes = ir.superTypes
        finish(b)
        return b
    }

    override fun visitConstructor(declaration: org.jetbrains.kotlin.ir.declarations.IrConstructor, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirConstructorImpl else BirConstructorImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.isExternal = ir.isExternal
        b.visibility = ir.visibility
        if (ir.typeParameters.isNotEmpty()) { b._typeParameters.reserve(ir.typeParameters.size); for (c in ir.typeParameters) b._typeParameters.addRaw(c.accept(this, null)) }
        b.containerSource = ir.containerSource
        b.metadata = ir.metadata
        b.isInline = ir.isInline
        b.isExpect = ir.isExpect
        b.returnType = ir.returnType
        if (ir.parameters.isNotEmpty()) { b._parameters.reserve(ir.parameters.size); for (c in ir.parameters) b._parameters.addRaw(c.accept(this, null)) }
        b.isPrimary = ir.isPrimary
        if (!stubMode && !signatureOnly) b._body = ir.body?.let { b.adopt(it.accept(this, null)) } as BirBody?
        finish(b)
        return b
    }

    override fun visitEnumEntry(declaration: org.jetbrains.kotlin.ir.declarations.IrEnumEntry, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirEnumEntryImpl else BirEnumEntryImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        if (!stubMode) b._initializerExpression = ir.initializerExpression?.let { b.adopt(it.accept(this, null)) } as BirExpressionBody?
        b._correspondingClass = ir.correspondingClass?.let { b.adopt(it.accept(this, null)) } as BirClass?
        finish(b)
        return b
    }

    override fun visitField(declaration: org.jetbrains.kotlin.ir.declarations.IrField, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirFieldImpl else BirFieldImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.isExternal = ir.isExternal
        b.visibility = ir.visibility
        b.metadata = ir.metadata
        b.type = ir.type
        b.isFinal = ir.isFinal
        b.isStatic = ir.isStatic
        if (!stubMode) b._initializer = ir.initializer?.let { b.adopt(it.accept(this, null)) } as BirExpressionBody?
        b.correspondingPropertySymbol = ir.correspondingPropertySymbol?.let { ref(it) } as BirPropertySymbol?
        finish(b)
        return b
    }

    override fun visitLocalDelegatedProperty(declaration: org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirLocalDelegatedPropertyImpl else BirLocalDelegatedPropertyImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.metadata = ir.metadata
        b.type = ir.type
        b.isVar = ir.isVar
        b._delegate = ir.delegate?.let { b.adopt(it.accept(this, null)) } as BirVariable?
        b._getter = b.adopt(ir.getter.accept(this, null)) as BirSimpleFunction
        b._setter = ir.setter?.let { b.adopt(it.accept(this, null)) } as BirSimpleFunction?
        finish(b)
        return b
    }

    override fun visitProperty(declaration: org.jetbrains.kotlin.ir.declarations.IrProperty, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirPropertyImpl else BirPropertyImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.isExternal = ir.isExternal
        b.visibility = ir.visibility
        b.modality = ir.modality
        b.isFakeOverride = ir.isFakeOverride
        b.metadata = ir.metadata
        b.containerSource = ir.containerSource
        b.overriddenSymbols = refList(ir.overriddenSymbols) as List<BirPropertySymbol>
        b.isVar = ir.isVar
        b.isConst = ir.isConst
        b.isLateinit = ir.isLateinit
        b.isDelegated = ir.isDelegated
        b.isExpect = ir.isExpect
        b._backingField = ir.backingField?.let { b.adopt(it.accept(this, null)) } as BirField?
        b._getter = ir.getter?.let { b.adopt(it.accept(this, null)) } as BirSimpleFunction?
        b._setter = ir.setter?.let { b.adopt(it.accept(this, null)) } as BirSimpleFunction?
        finish(b)
        return b
    }

    override fun visitSimpleFunction(declaration: org.jetbrains.kotlin.ir.declarations.IrSimpleFunction, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirFunctionImpl else BirFunctionImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.isExternal = ir.isExternal
        b.visibility = ir.visibility
        if (ir.typeParameters.isNotEmpty()) { b._typeParameters.reserve(ir.typeParameters.size); for (c in ir.typeParameters) b._typeParameters.addRaw(c.accept(this, null)) }
        b.containerSource = ir.containerSource
        b.metadata = ir.metadata
        b.isInline = ir.isInline
        b.isExpect = ir.isExpect
        b.returnType = ir.returnType
        if (ir.parameters.isNotEmpty()) { b._parameters.reserve(ir.parameters.size); for (c in ir.parameters) b._parameters.addRaw(c.accept(this, null)) }
        b.modality = ir.modality
        b.isFakeOverride = ir.isFakeOverride
        b.overriddenSymbols = refList(ir.overriddenSymbols) as List<BirSimpleFunctionSymbol>
        b.isTailrec = ir.isTailrec
        b.isSuspend = ir.isSuspend
        b.isOperator = ir.isOperator
        b.isInfix = ir.isInfix
        b.correspondingPropertySymbol = ir.correspondingPropertySymbol?.let { ref(it) } as BirPropertySymbol?
        b.companionExtensionClass = ir.companionExtensionClass?.let { ref(it) } as BirClassSymbol?
        if (!stubMode && !signatureOnly) b._body = ir.body?.let { b.adopt(it.accept(this, null)) } as BirBody?
        finish(b)
        return b
    }

    override fun visitTypeAlias(declaration: org.jetbrains.kotlin.ir.declarations.IrTypeAlias, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirTypeAliasImpl else BirTypeAliasImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.visibility = ir.visibility
        if (ir.typeParameters.isNotEmpty()) { b._typeParameters.reserve(ir.typeParameters.size); for (c in ir.typeParameters) b._typeParameters.addRaw(c.accept(this, null)) }
        b.metadata = ir.metadata
        b.isActual = ir.isActual
        b.expandedType = ir.expandedType
        finish(b)
        return b
    }

    override fun visitVariable(declaration: org.jetbrains.kotlin.ir.declarations.IrVariable, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirVariableImpl else BirVariableImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.annotations = ir.annotations
        b.origin = ir.origin
        b.name = ir.name
        b.type = ir.type
        b.isVar = ir.isVar
        b.isConst = ir.isConst
        b.isLateinit = ir.isLateinit
        b._initializer = ir.initializer?.let { b.adopt(it.accept(this, null)) } as BirExpression?
        finish(b)
        return b
    }

    override fun visitExternalPackageFragment(declaration: org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirExternalPackageFragmentImpl else BirExternalPackageFragmentImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        if (stubMode) lazyDeclarations(b._declarations, ir) else for (c in ir.declarations) b._declarations.addRaw(c.accept(this, null))
        b.packageFqName = ir.packageFqName
        finish(b)
        return b
    }

    override fun visitFile(declaration: org.jetbrains.kotlin.ir.declarations.IrFile, data: Nothing?): BirElementBase {
        val ir = declaration
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirFileImpl else BirFileImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        if (stubMode) lazyDeclarations(b._declarations, ir) else for (c in ir.declarations) b._declarations.addRaw(c.accept(this, null))
        b.packageFqName = ir.packageFqName
        b.annotations = ir.annotations
        b.metadata = ir.metadata
        b.fileEntry = ir.fileEntry
        finish(b)
        return b
    }

    override fun visitExpressionBody(body: org.jetbrains.kotlin.ir.expressions.IrExpressionBody, data: Nothing?): BirElementBase {
        val ir = body
        val b = BirExpressionBodyImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b._expression = b.adopt(ir.expression.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitBlockBody(body: org.jetbrains.kotlin.ir.expressions.IrBlockBody, data: Nothing?): BirElementBase {
        val ir = body
        val b = BirBlockBodyImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        if (ir.statements.isNotEmpty()) { b._statements.reserve(ir.statements.size); for (c in ir.statements) b._statements.addRaw(c.accept(this, null)) }
        finish(b)
        return b
    }

    override fun visitConstructorCall(expression: org.jetbrains.kotlin.ir.expressions.IrConstructorCall, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirConstructorCallImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.symbol = ref(ir.symbol) as BirConstructorSymbol
        b.source = ir.source
        b.constructorTypeArgumentsCount = ir.constructorTypeArgumentsCount
        finish(b)
        return b
    }

    override fun visitAnnotation(expression: org.jetbrains.kotlin.ir.expressions.IrAnnotation, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirAnnotationImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.source = ir.source
        b.constructorTypeArgumentsCount = ir.constructorTypeArgumentsCount
        b.symbol = ref(ir.symbol) as BirConstructorSymbol
        finish(b)
        return b
    }

    override fun visitGetObjectValue(expression: org.jetbrains.kotlin.ir.expressions.IrGetObjectValue, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirGetObjectValueImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirClassSymbol
        finish(b)
        return b
    }

    override fun visitGetEnumValue(expression: org.jetbrains.kotlin.ir.expressions.IrGetEnumValue, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirGetEnumValueImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirEnumEntrySymbol
        finish(b)
        return b
    }

    override fun visitRawFunctionReference(expression: org.jetbrains.kotlin.ir.expressions.IrRawFunctionReference, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirRawFunctionReferenceImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirFunctionSymbol
        finish(b)
        return b
    }

    override fun visitBlock(expression: org.jetbrains.kotlin.ir.expressions.IrBlock, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirBlockImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        if (ir.statements.isNotEmpty()) { b._statements.reserve(ir.statements.size); for (c in ir.statements) b._statements.addRaw(c.accept(this, null)) }
        b.origin = ir.origin
        finish(b)
        return b
    }

    override fun visitComposite(expression: org.jetbrains.kotlin.ir.expressions.IrComposite, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirCompositeImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        if (ir.statements.isNotEmpty()) { b._statements.reserve(ir.statements.size); for (c in ir.statements) b._statements.addRaw(c.accept(this, null)) }
        b.origin = ir.origin
        finish(b)
        return b
    }

    override fun visitReturnableBlock(expression: org.jetbrains.kotlin.ir.expressions.IrReturnableBlock, data: Nothing?): BirElementBase {
        val ir = expression
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirReturnableBlockImpl else BirReturnableBlockImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        if (ir.statements.isNotEmpty()) { b._statements.reserve(ir.statements.size); for (c in ir.statements) b._statements.addRaw(c.accept(this, null)) }
        b.origin = ir.origin
        finish(b)
        return b
    }

    override fun visitInlinedFunctionBlock(inlinedBlock: org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock, data: Nothing?): BirElementBase {
        val ir = inlinedBlock
        val b = BirInlinedFunctionBlockImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        if (ir.statements.isNotEmpty()) { b._statements.reserve(ir.statements.size); for (c in ir.statements) b._statements.addRaw(c.accept(this, null)) }
        b.origin = ir.origin
        b.inlinedFunctionStartOffset = ir.inlinedFunctionStartOffset
        b.inlinedFunctionEndOffset = ir.inlinedFunctionEndOffset
        b.inlinedFunctionSymbol = ir.inlinedFunctionSymbol?.let { ref(it) } as BirFunctionSymbol?
        b.inlinedFunctionFileEntry = ir.inlinedFunctionFileEntry
        finish(b)
        return b
    }

    override fun visitSyntheticBody(body: org.jetbrains.kotlin.ir.expressions.IrSyntheticBody, data: Nothing?): BirElementBase {
        val ir = body
        val b = BirSyntheticBodyImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.kind = ir.kind
        finish(b)
        return b
    }

    override fun visitBreak(jump: org.jetbrains.kotlin.ir.expressions.IrBreak, data: Nothing?): BirElementBase {
        val ir = jump
        val b = BirBreakImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.loop = elementRef(ir.loop) as BirLoop
        b.label = ir.label
        finish(b)
        return b
    }

    override fun visitContinue(jump: org.jetbrains.kotlin.ir.expressions.IrContinue, data: Nothing?): BirElementBase {
        val ir = jump
        val b = BirContinueImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.loop = elementRef(ir.loop) as BirLoop
        b.label = ir.label
        finish(b)
        return b
    }

    override fun visitCall(expression: org.jetbrains.kotlin.ir.expressions.IrCall, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirCallImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.symbol = ref(ir.symbol) as BirSimpleFunctionSymbol
        b.superQualifierSymbol = ir.superQualifierSymbol?.let { ref(it) } as BirClassSymbol?
        finish(b)
        return b
    }

    override fun visitFunctionReference(expression: org.jetbrains.kotlin.ir.expressions.IrFunctionReference, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirFunctionReferenceImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.symbol = ref(ir.symbol) as BirFunctionSymbol
        b.reflectionTarget = ir.reflectionTarget?.let { ref(it) } as BirFunctionSymbol?
        finish(b)
        return b
    }

    override fun visitPropertyReference(expression: org.jetbrains.kotlin.ir.expressions.IrPropertyReference, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirPropertyReferenceImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.symbol = ref(ir.symbol) as BirPropertySymbol
        b.field = ir.field?.let { ref(it) } as BirFieldSymbol?
        b.getter = ir.getter?.let { ref(it) } as BirSimpleFunctionSymbol?
        b.setter = ir.setter?.let { ref(it) } as BirSimpleFunctionSymbol?
        finish(b)
        return b
    }

    override fun visitLocalDelegatedPropertyReference(expression: org.jetbrains.kotlin.ir.expressions.IrLocalDelegatedPropertyReference, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirLocalDelegatedPropertyReferenceImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.symbol = ref(ir.symbol) as BirLocalDelegatedPropertySymbol
        b.delegate = ref(ir.delegate) as BirVariableSymbol
        b.getter = ref(ir.getter) as BirSimpleFunctionSymbol
        b.setter = ir.setter?.let { ref(it) } as BirSimpleFunctionSymbol?
        finish(b)
        return b
    }

    override fun visitRichFunctionReference(expression: org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirRichFunctionReferenceImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.reflectionTargetSymbol = ir.reflectionTargetSymbol?.let { ref(it) } as BirFunctionSymbol?
        if (ir.boundValues.isNotEmpty()) { b._boundValues.reserve(ir.boundValues.size); for (c in ir.boundValues) b._boundValues.addRaw(c.accept(this, null)) }
        b.origin = ir.origin
        b.overriddenFunctionSymbol = ref(ir.overriddenFunctionSymbol) as BirSimpleFunctionSymbol
        b._invokeFunction = b.adopt(ir.invokeFunction.accept(this, null)) as BirSimpleFunction
        b.hasUnitConversion = ir.hasUnitConversion
        b.hasSuspendConversion = ir.hasSuspendConversion
        b.hasVarargConversion = ir.hasVarargConversion
        b.isRestrictedSuspension = ir.isRestrictedSuspension
        finish(b)
        return b
    }

    override fun visitRichPropertyReference(expression: org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirRichPropertyReferenceImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.reflectionTargetSymbol = ir.reflectionTargetSymbol?.let { ref(it) } as BirDeclarationWithAccessorsSymbol?
        if (ir.boundValues.isNotEmpty()) { b._boundValues.reserve(ir.boundValues.size); for (c in ir.boundValues) b._boundValues.addRaw(c.accept(this, null)) }
        b.origin = ir.origin
        b._getterFunction = b.adopt(ir.getterFunction.accept(this, null)) as BirSimpleFunction
        b._setterFunction = ir.setterFunction?.let { b.adopt(it.accept(this, null)) } as BirSimpleFunction?
        finish(b)
        return b
    }

    override fun visitClassReference(expression: org.jetbrains.kotlin.ir.expressions.IrClassReference, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirClassReferenceImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirClassifierSymbol
        b.classType = ir.classType
        finish(b)
        return b
    }

    override fun visitConst(expression: org.jetbrains.kotlin.ir.expressions.IrConst, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirConstImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.kind = ir.kind
        b.value = ir.value
        finish(b)
        return b
    }

    override fun visitConstantPrimitive(expression: org.jetbrains.kotlin.ir.expressions.IrConstantPrimitive, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirConstantPrimitiveImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b._value = b.adopt(ir.value.accept(this, null)) as BirConst
        finish(b)
        return b
    }

    override fun visitConstantObject(expression: org.jetbrains.kotlin.ir.expressions.IrConstantObject, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirConstantObjectImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.constructor = ref(ir.constructor) as BirConstructorSymbol
        if (ir.valueArguments.isNotEmpty()) { b._valueArguments.reserve(ir.valueArguments.size); for (c in ir.valueArguments) b._valueArguments.addRaw(c.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        finish(b)
        return b
    }

    override fun visitConstantArray(expression: org.jetbrains.kotlin.ir.expressions.IrConstantArray, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirConstantArrayImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        if (ir.elements.isNotEmpty()) { b._elements.reserve(ir.elements.size); for (c in ir.elements) b._elements.addRaw(c.accept(this, null)) }
        finish(b)
        return b
    }

    override fun visitDelegatingConstructorCall(expression: org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirDelegatingConstructorCallImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.symbol = ref(ir.symbol) as BirConstructorSymbol
        finish(b)
        return b
    }

    override fun visitDynamicOperatorExpression(expression: org.jetbrains.kotlin.ir.expressions.IrDynamicOperatorExpression, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirDynamicOperatorExpressionImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.operator = ir.operator
        b._receiver = b.adopt(ir.receiver.accept(this, null)) as BirExpression
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c.accept(this, null)) }
        finish(b)
        return b
    }

    override fun visitDynamicMemberExpression(expression: org.jetbrains.kotlin.ir.expressions.IrDynamicMemberExpression, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirDynamicMemberExpressionImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.memberName = ir.memberName
        b._receiver = b.adopt(ir.receiver.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitEnumConstructorCall(expression: org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirEnumConstructorCallImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c?.accept(this, null)) }
        if (ir.typeArguments.isNotEmpty()) b.typeArguments.addAll(ir.typeArguments)
        b.symbol = ref(ir.symbol) as BirConstructorSymbol
        finish(b)
        return b
    }

    override fun visitErrorExpression(expression: org.jetbrains.kotlin.ir.expressions.IrErrorExpression, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirErrorExpressionImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.description = ir.description
        finish(b)
        return b
    }

    override fun visitErrorCallExpression(expression: org.jetbrains.kotlin.ir.expressions.IrErrorCallExpression, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirErrorCallExpressionImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.description = ir.description
        b._explicitReceiver = ir.explicitReceiver?.let { b.adopt(it.accept(this, null)) } as BirExpression?
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c.accept(this, null)) }
        finish(b)
        return b
    }

    override fun visitGetField(expression: org.jetbrains.kotlin.ir.expressions.IrGetField, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirGetFieldImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirFieldSymbol
        b.superQualifierSymbol = ir.superQualifierSymbol?.let { ref(it) } as BirClassSymbol?
        b._receiver = ir.receiver?.let { b.adopt(it.accept(this, null)) } as BirExpression?
        b.origin = ir.origin
        finish(b)
        return b
    }

    override fun visitSetField(expression: org.jetbrains.kotlin.ir.expressions.IrSetField, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirSetFieldImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirFieldSymbol
        b.superQualifierSymbol = ir.superQualifierSymbol?.let { ref(it) } as BirClassSymbol?
        b._receiver = ir.receiver?.let { b.adopt(it.accept(this, null)) } as BirExpression?
        b.origin = ir.origin
        b._value = b.adopt(ir.value.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitFunctionExpression(expression: org.jetbrains.kotlin.ir.expressions.IrFunctionExpression, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirFunctionExpressionImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        b._function = b.adopt(ir.function.accept(this, null)) as BirSimpleFunction
        finish(b)
        return b
    }

    override fun visitGetClass(expression: org.jetbrains.kotlin.ir.expressions.IrGetClass, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirGetClassImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b._argument = b.adopt(ir.argument.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitInstanceInitializerCall(expression: org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirInstanceInitializerCallImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.classSymbol = ref(ir.classSymbol) as BirClassSymbol
        finish(b)
        return b
    }

    override fun visitWhileLoop(loop: org.jetbrains.kotlin.ir.expressions.IrWhileLoop, data: Nothing?): BirElementBase {
        val ir = loop
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirWhileLoopImpl else BirWhileLoopImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        b._condition = b.adopt(ir.condition.accept(this, null)) as BirExpression
        b.label = ir.label
        b._body = ir.body?.let { b.adopt(it.accept(this, null)) } as BirExpression?
        finish(b)
        return b
    }

    override fun visitDoWhileLoop(loop: org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop, data: Nothing?): BirElementBase {
        val ir = loop
        val existing = twinOf(ir)
        if (existing != null && existing.isFilled) return existing
        val b = if (existing != null) existing as BirDoWhileLoopImpl else BirDoWhileLoopImpl().also { link(ir, it) }
        if (shellOnly) return b
        b.markFilled()
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        b._condition = b.adopt(ir.condition.accept(this, null)) as BirExpression
        b.label = ir.label
        b._body = ir.body?.let { b.adopt(it.accept(this, null)) } as BirExpression?
        finish(b)
        return b
    }

    override fun visitReturn(expression: org.jetbrains.kotlin.ir.expressions.IrReturn, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirReturnImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b._value = b.adopt(ir.value.accept(this, null)) as BirExpression
        b.returnTargetSymbol = ref(ir.returnTargetSymbol) as BirReturnTargetSymbol
        finish(b)
        return b
    }

    override fun visitStringConcatenation(expression: org.jetbrains.kotlin.ir.expressions.IrStringConcatenation, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirStringConcatenationImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        if (ir.arguments.isNotEmpty()) { b._arguments.reserve(ir.arguments.size); for (c in ir.arguments) b._arguments.addRaw(c.accept(this, null)) }
        finish(b)
        return b
    }

    override fun visitSuspensionPoint(expression: org.jetbrains.kotlin.ir.expressions.IrSuspensionPoint, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirSuspensionPointImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b._suspensionPointIdParameter = b.adopt(ir.suspensionPointIdParameter.accept(this, null)) as BirVariable
        b._result = b.adopt(ir.result.accept(this, null)) as BirExpression
        b._resumeResult = b.adopt(ir.resumeResult.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitSuspendableExpression(expression: org.jetbrains.kotlin.ir.expressions.IrSuspendableExpression, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirSuspendableExpressionImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b._suspensionPointId = b.adopt(ir.suspensionPointId.accept(this, null)) as BirExpression
        b._result = b.adopt(ir.result.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitThrow(expression: org.jetbrains.kotlin.ir.expressions.IrThrow, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirThrowImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b._value = b.adopt(ir.value.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitTry(aTry: org.jetbrains.kotlin.ir.expressions.IrTry, data: Nothing?): BirElementBase {
        val ir = aTry
        val b = BirTryImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b._tryResult = b.adopt(ir.tryResult.accept(this, null)) as BirExpression
        if (ir.catches.isNotEmpty()) { b._catches.reserve(ir.catches.size); for (c in ir.catches) b._catches.addRaw(c.accept(this, null)) }
        b._finallyExpression = ir.finallyExpression?.let { b.adopt(it.accept(this, null)) } as BirExpression?
        finish(b)
        return b
    }

    override fun visitCatch(aCatch: org.jetbrains.kotlin.ir.expressions.IrCatch, data: Nothing?): BirElementBase {
        val ir = aCatch
        val b = BirCatchImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b._catchParameter = b.adopt(ir.catchParameter.accept(this, null)) as BirVariable
        b._result = b.adopt(ir.result.accept(this, null)) as BirExpression
        b.origin = ir.origin
        finish(b)
        return b
    }

    override fun visitTypeOperator(expression: org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirTypeOperatorCallImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.operator = ir.operator
        b._argument = b.adopt(ir.argument.accept(this, null)) as BirExpression
        b.typeOperand = ir.typeOperand
        finish(b)
        return b
    }

    override fun visitGetValue(expression: org.jetbrains.kotlin.ir.expressions.IrGetValue, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirGetValueImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirValueSymbol
        b.origin = ir.origin
        finish(b)
        return b
    }

    override fun visitSetValue(expression: org.jetbrains.kotlin.ir.expressions.IrSetValue, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirSetValueImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.symbol = ref(ir.symbol) as BirValueSymbol
        b.origin = ir.origin
        b._value = b.adopt(ir.value.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitVararg(expression: org.jetbrains.kotlin.ir.expressions.IrVararg, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirVarargImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.varargElementType = ir.varargElementType
        if (ir.elements.isNotEmpty()) { b._elements.reserve(ir.elements.size); for (c in ir.elements) b._elements.addRaw(c.accept(this, null)) }
        finish(b)
        return b
    }

    override fun visitSpreadElement(spread: org.jetbrains.kotlin.ir.expressions.IrSpreadElement, data: Nothing?): BirElementBase {
        val ir = spread
        val b = BirSpreadElementImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b._expression = b.adopt(ir.expression.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitWhen(expression: org.jetbrains.kotlin.ir.expressions.IrWhen, data: Nothing?): BirElementBase {
        val ir = expression
        val b = BirWhenImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b.type = ir.type
        b.origin = ir.origin
        if (ir.branches.isNotEmpty()) { b._branches.reserve(ir.branches.size); for (c in ir.branches) b._branches.addRaw(c.accept(this, null)) }
        finish(b)
        return b
    }

    override fun visitBranch(branch: org.jetbrains.kotlin.ir.expressions.IrBranch, data: Nothing?): BirElementBase {
        val ir = branch
        val b = BirBranchImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b._condition = b.adopt(ir.condition.accept(this, null)) as BirExpression
        b._result = b.adopt(ir.result.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

    override fun visitElseBranch(branch: org.jetbrains.kotlin.ir.expressions.IrElseBranch, data: Nothing?): BirElementBase {
        val ir = branch
        val b = BirElseBranchImpl()
        b.sourceIr = ir
        b.initOffsets(ir.startOffset, ir.endOffset)
        b._condition = b.adopt(ir.condition.accept(this, null)) as BirExpression
        b._result = b.adopt(ir.result.accept(this, null)) as BirExpression
        finish(b)
        return b
    }

}
