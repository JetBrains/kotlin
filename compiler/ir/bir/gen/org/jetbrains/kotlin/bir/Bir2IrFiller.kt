/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/ir/ir.tree/tree-generator/ReadMe.md.
// DO NOT MODIFY IT MANUALLY.

@file:Suppress("UNCHECKED_CAST", "DuplicatedCode", "unused", "RedundantNullableReturnType")

package org.jetbrains.kotlin.bir

@OptIn(org.jetbrains.kotlin.DeprecatedCompilerApi::class)
class Bir2IrFiller(session: BirSession) : Bir2IrConverterBase(session) {
    override fun fill(b: BirElementBase, ir: org.jetbrains.kotlin.ir.IrElement) {
        when (b.kindId) {
            0 -> fillBirValueParameterImpl(b as BirValueParameterImpl, ir as org.jetbrains.kotlin.ir.declarations.IrValueParameter)
            1 -> fillBirClassImpl(b as BirClassImpl, ir as org.jetbrains.kotlin.ir.declarations.IrClass)
            2 -> fillBirAnonymousInitializerImpl(b as BirAnonymousInitializerImpl, ir as org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer)
            3 -> fillBirTypeParameterImpl(b as BirTypeParameterImpl, ir as org.jetbrains.kotlin.ir.declarations.IrTypeParameter)
            4 -> fillBirConstructorImpl(b as BirConstructorImpl, ir as org.jetbrains.kotlin.ir.declarations.IrConstructor)
            5 -> fillBirEnumEntryImpl(b as BirEnumEntryImpl, ir as org.jetbrains.kotlin.ir.declarations.IrEnumEntry)
            6 -> fillBirFieldImpl(b as BirFieldImpl, ir as org.jetbrains.kotlin.ir.declarations.IrField)
            7 -> fillBirLocalDelegatedPropertyImpl(b as BirLocalDelegatedPropertyImpl, ir as org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty)
            8 -> fillBirPropertyImpl(b as BirPropertyImpl, ir as org.jetbrains.kotlin.ir.declarations.IrProperty)
            9 -> fillBirFunctionImpl(b as BirFunctionImpl, ir as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction)
            10 -> fillBirTypeAliasImpl(b as BirTypeAliasImpl, ir as org.jetbrains.kotlin.ir.declarations.IrTypeAlias)
            11 -> fillBirVariableImpl(b as BirVariableImpl, ir as org.jetbrains.kotlin.ir.declarations.IrVariable)
            12 -> fillBirExternalPackageFragmentImpl(b as BirExternalPackageFragmentImpl, ir as org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment)
            13 -> fillBirFileImpl(b as BirFileImpl, ir as org.jetbrains.kotlin.ir.declarations.IrFile)
            14 -> fillBirExpressionBodyImpl(b as BirExpressionBodyImpl, ir as org.jetbrains.kotlin.ir.expressions.IrExpressionBody)
            15 -> fillBirBlockBodyImpl(b as BirBlockBodyImpl, ir as org.jetbrains.kotlin.ir.expressions.IrBlockBody)
            16 -> fillBirConstructorCallImpl(b as BirConstructorCallImpl, ir as org.jetbrains.kotlin.ir.expressions.IrConstructorCall)
            17 -> fillBirAnnotationImpl(b as BirAnnotationImpl, ir as org.jetbrains.kotlin.ir.expressions.IrAnnotation)
            18 -> fillBirGetObjectValueImpl(b as BirGetObjectValueImpl, ir as org.jetbrains.kotlin.ir.expressions.IrGetObjectValue)
            19 -> fillBirGetEnumValueImpl(b as BirGetEnumValueImpl, ir as org.jetbrains.kotlin.ir.expressions.IrGetEnumValue)
            20 -> fillBirRawFunctionReferenceImpl(b as BirRawFunctionReferenceImpl, ir as org.jetbrains.kotlin.ir.expressions.IrRawFunctionReference)
            21 -> fillBirBlockImpl(b as BirBlockImpl, ir as org.jetbrains.kotlin.ir.expressions.IrBlock)
            22 -> fillBirCompositeImpl(b as BirCompositeImpl, ir as org.jetbrains.kotlin.ir.expressions.IrComposite)
            23 -> fillBirReturnableBlockImpl(b as BirReturnableBlockImpl, ir as org.jetbrains.kotlin.ir.expressions.IrReturnableBlock)
            24 -> fillBirInlinedFunctionBlockImpl(b as BirInlinedFunctionBlockImpl, ir as org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock)
            25 -> fillBirSyntheticBodyImpl(b as BirSyntheticBodyImpl, ir as org.jetbrains.kotlin.ir.expressions.IrSyntheticBody)
            26 -> fillBirBreakImpl(b as BirBreakImpl, ir as org.jetbrains.kotlin.ir.expressions.IrBreak)
            27 -> fillBirContinueImpl(b as BirContinueImpl, ir as org.jetbrains.kotlin.ir.expressions.IrContinue)
            28 -> fillBirCallImpl(b as BirCallImpl, ir as org.jetbrains.kotlin.ir.expressions.IrCall)
            29 -> fillBirFunctionReferenceImpl(b as BirFunctionReferenceImpl, ir as org.jetbrains.kotlin.ir.expressions.IrFunctionReference)
            30 -> fillBirPropertyReferenceImpl(b as BirPropertyReferenceImpl, ir as org.jetbrains.kotlin.ir.expressions.IrPropertyReference)
            31 -> fillBirLocalDelegatedPropertyReferenceImpl(b as BirLocalDelegatedPropertyReferenceImpl, ir as org.jetbrains.kotlin.ir.expressions.IrLocalDelegatedPropertyReference)
            32 -> fillBirRichFunctionReferenceImpl(b as BirRichFunctionReferenceImpl, ir as org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference)
            33 -> fillBirRichPropertyReferenceImpl(b as BirRichPropertyReferenceImpl, ir as org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference)
            34 -> fillBirClassReferenceImpl(b as BirClassReferenceImpl, ir as org.jetbrains.kotlin.ir.expressions.IrClassReference)
            35 -> fillBirConstImpl(b as BirConstImpl, ir as org.jetbrains.kotlin.ir.expressions.IrConst)
            36 -> fillBirConstantPrimitiveImpl(b as BirConstantPrimitiveImpl, ir as org.jetbrains.kotlin.ir.expressions.IrConstantPrimitive)
            37 -> fillBirConstantObjectImpl(b as BirConstantObjectImpl, ir as org.jetbrains.kotlin.ir.expressions.IrConstantObject)
            38 -> fillBirConstantArrayImpl(b as BirConstantArrayImpl, ir as org.jetbrains.kotlin.ir.expressions.IrConstantArray)
            39 -> fillBirDelegatingConstructorCallImpl(b as BirDelegatingConstructorCallImpl, ir as org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall)
            40 -> fillBirDynamicOperatorExpressionImpl(b as BirDynamicOperatorExpressionImpl, ir as org.jetbrains.kotlin.ir.expressions.IrDynamicOperatorExpression)
            41 -> fillBirDynamicMemberExpressionImpl(b as BirDynamicMemberExpressionImpl, ir as org.jetbrains.kotlin.ir.expressions.IrDynamicMemberExpression)
            42 -> fillBirEnumConstructorCallImpl(b as BirEnumConstructorCallImpl, ir as org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall)
            43 -> fillBirErrorExpressionImpl(b as BirErrorExpressionImpl, ir as org.jetbrains.kotlin.ir.expressions.IrErrorExpression)
            44 -> fillBirErrorCallExpressionImpl(b as BirErrorCallExpressionImpl, ir as org.jetbrains.kotlin.ir.expressions.IrErrorCallExpression)
            45 -> fillBirGetFieldImpl(b as BirGetFieldImpl, ir as org.jetbrains.kotlin.ir.expressions.IrGetField)
            46 -> fillBirSetFieldImpl(b as BirSetFieldImpl, ir as org.jetbrains.kotlin.ir.expressions.IrSetField)
            47 -> fillBirFunctionExpressionImpl(b as BirFunctionExpressionImpl, ir as org.jetbrains.kotlin.ir.expressions.IrFunctionExpression)
            48 -> fillBirGetClassImpl(b as BirGetClassImpl, ir as org.jetbrains.kotlin.ir.expressions.IrGetClass)
            49 -> fillBirInstanceInitializerCallImpl(b as BirInstanceInitializerCallImpl, ir as org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall)
            50 -> fillBirWhileLoopImpl(b as BirWhileLoopImpl, ir as org.jetbrains.kotlin.ir.expressions.IrWhileLoop)
            51 -> fillBirDoWhileLoopImpl(b as BirDoWhileLoopImpl, ir as org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop)
            52 -> fillBirReturnImpl(b as BirReturnImpl, ir as org.jetbrains.kotlin.ir.expressions.IrReturn)
            53 -> fillBirStringConcatenationImpl(b as BirStringConcatenationImpl, ir as org.jetbrains.kotlin.ir.expressions.IrStringConcatenation)
            54 -> fillBirSuspensionPointImpl(b as BirSuspensionPointImpl, ir as org.jetbrains.kotlin.ir.expressions.IrSuspensionPoint)
            55 -> fillBirSuspendableExpressionImpl(b as BirSuspendableExpressionImpl, ir as org.jetbrains.kotlin.ir.expressions.IrSuspendableExpression)
            56 -> fillBirThrowImpl(b as BirThrowImpl, ir as org.jetbrains.kotlin.ir.expressions.IrThrow)
            57 -> fillBirTryImpl(b as BirTryImpl, ir as org.jetbrains.kotlin.ir.expressions.IrTry)
            58 -> fillBirCatchImpl(b as BirCatchImpl, ir as org.jetbrains.kotlin.ir.expressions.IrCatch)
            59 -> fillBirTypeOperatorCallImpl(b as BirTypeOperatorCallImpl, ir as org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall)
            60 -> fillBirGetValueImpl(b as BirGetValueImpl, ir as org.jetbrains.kotlin.ir.expressions.IrGetValue)
            61 -> fillBirSetValueImpl(b as BirSetValueImpl, ir as org.jetbrains.kotlin.ir.expressions.IrSetValue)
            62 -> fillBirVarargImpl(b as BirVarargImpl, ir as org.jetbrains.kotlin.ir.expressions.IrVararg)
            63 -> fillBirSpreadElementImpl(b as BirSpreadElementImpl, ir as org.jetbrains.kotlin.ir.expressions.IrSpreadElement)
            64 -> fillBirWhenImpl(b as BirWhenImpl, ir as org.jetbrains.kotlin.ir.expressions.IrWhen)
            65 -> fillBirBranchImpl(b as BirBranchImpl, ir as org.jetbrains.kotlin.ir.expressions.IrBranch)
            66 -> fillBirElseBranchImpl(b as BirElseBranchImpl, ir as org.jetbrains.kotlin.ir.expressions.IrElseBranch)
        }
    }

    private fun fillBirValueParameterImpl(b: BirValueParameterImpl, ir: org.jetbrains.kotlin.ir.declarations.IrValueParameter) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.type = b.type
        ir.kind = b.kind
        ir.isAssignable = b.isAssignable
        ir.varargElementType = b.varargElementType
        ir.isCrossinline = b.isCrossinline
        ir.isNoinline = b.isNoinline
        ir.isHidden = b.isHidden
        if (!headerOnly) ir.defaultValue = write(b, b._defaultValue) as org.jetbrains.kotlin.ir.expressions.IrExpressionBody?
    }

    private fun fillBirClassImpl(b: BirClassImpl, ir: org.jetbrains.kotlin.ir.declarations.IrClass) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.isExternal = b.isExternal
        ir.visibility = b.visibility
        ir.typeParameters = writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>
        writeList(b, b._declarations, ir.declarations as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.metadata = b.metadata
        ir.kind = b.kind
        ir.modality = b.modality
        ir.isCompanion = b.isCompanion
        ir.isInner = b.isInner
        ir.isData = b.isData
        ir.isValue = b.isValue
        ir.isExpect = b.isExpect
        ir.isFun = b.isFun
        ir.isError = b.isError
        ir.hasEnumEntries = b.hasEnumEntries
        ir.superTypes = b.superTypes
        ir.thisReceiver = write(b, b._thisReceiver) as org.jetbrains.kotlin.ir.declarations.IrValueParameter?
        ir.valueClassRepresentation = b.valueClassRepresentation
        ir.sealedSubclasses = symbolList(b.sealedSubclasses) as List<org.jetbrains.kotlin.ir.symbols.IrClassSymbol>
    }

    private fun fillBirAnonymousInitializerImpl(b: BirAnonymousInitializerImpl, ir: org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.isStatic = b.isStatic
        if (!headerOnly) write(b, b._body)?.let { ir.body = it as org.jetbrains.kotlin.ir.expressions.IrBlockBody }
    }

    private fun fillBirTypeParameterImpl(b: BirTypeParameterImpl, ir: org.jetbrains.kotlin.ir.declarations.IrTypeParameter) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.variance = b.variance
        ir.index = b.index
        ir.isReified = b.isReified
        ir.superTypes = b.superTypes
    }

    private fun fillBirConstructorImpl(b: BirConstructorImpl, ir: org.jetbrains.kotlin.ir.declarations.IrConstructor) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.isExternal = b.isExternal
        ir.visibility = b.visibility
        ir.typeParameters = writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>
        ir.metadata = b.metadata
        ir.isInline = b.isInline
        ir.isExpect = b.isExpect
        ir.returnType = b.returnType
        ir.parameters = writeNewList(b, b._parameters) as List<org.jetbrains.kotlin.ir.declarations.IrValueParameter>
        ir.isPrimary = b.isPrimary
        if (!headerOnly) ir.body = write(b, b._body) as org.jetbrains.kotlin.ir.expressions.IrBody?
    }

    private fun fillBirEnumEntryImpl(b: BirEnumEntryImpl, ir: org.jetbrains.kotlin.ir.declarations.IrEnumEntry) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        if (!headerOnly) ir.initializerExpression = write(b, b._initializerExpression) as org.jetbrains.kotlin.ir.expressions.IrExpressionBody?
        if (!headerOnly) ir.correspondingClass = write(b, b._correspondingClass) as org.jetbrains.kotlin.ir.declarations.IrClass?
    }

    private fun fillBirFieldImpl(b: BirFieldImpl, ir: org.jetbrains.kotlin.ir.declarations.IrField) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.isExternal = b.isExternal
        ir.visibility = b.visibility
        ir.metadata = b.metadata
        ir.type = b.type
        ir.isFinal = b.isFinal
        ir.isStatic = b.isStatic
        if (!headerOnly) ir.initializer = write(b, b._initializer) as org.jetbrains.kotlin.ir.expressions.IrExpressionBody?
        ir.correspondingPropertySymbol = b.correspondingPropertySymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrPropertySymbol?
    }

    private fun fillBirLocalDelegatedPropertyImpl(b: BirLocalDelegatedPropertyImpl, ir: org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.metadata = b.metadata
        ir.type = b.type
        ir.isVar = b.isVar
        if (!headerOnly) ir.delegate = write(b, b._delegate) as org.jetbrains.kotlin.ir.declarations.IrVariable?
        if (!headerOnly) write(b, b._getter)?.let { ir.getter = it as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction }
        if (!headerOnly) ir.setter = write(b, b._setter) as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction?
    }

    private fun fillBirPropertyImpl(b: BirPropertyImpl, ir: org.jetbrains.kotlin.ir.declarations.IrProperty) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.isExternal = b.isExternal
        ir.visibility = b.visibility
        ir.modality = b.modality
        ir.isFakeOverride = b.isFakeOverride
        ir.metadata = b.metadata
        ir.overriddenSymbols = symbolList(b.overriddenSymbols) as List<org.jetbrains.kotlin.ir.symbols.IrPropertySymbol>
        ir.isVar = b.isVar
        ir.isConst = b.isConst
        ir.isLateinit = b.isLateinit
        ir.isDelegated = b.isDelegated
        ir.isExpect = b.isExpect
        ir.backingField = writeHeld(b, b._backingField) as org.jetbrains.kotlin.ir.declarations.IrField?
        ir.getter = writeHeld(b, b._getter) as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction?
        ir.setter = writeHeld(b, b._setter) as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction?
    }

    private fun fillBirFunctionImpl(b: BirFunctionImpl, ir: org.jetbrains.kotlin.ir.declarations.IrSimpleFunction) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.isExternal = b.isExternal
        ir.visibility = b.visibility
        ir.typeParameters = writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>
        ir.metadata = b.metadata
        ir.isInline = b.isInline
        ir.isExpect = b.isExpect
        ir.returnType = b.returnType
        ir.parameters = writeNewList(b, b._parameters) as List<org.jetbrains.kotlin.ir.declarations.IrValueParameter>
        ir.modality = b.modality
        ir.isFakeOverride = b.isFakeOverride
        ir.overriddenSymbols = symbolList(b.overriddenSymbols) as List<org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol>
        ir.isTailrec = b.isTailrec
        ir.isSuspend = b.isSuspend
        ir.isOperator = b.isOperator
        ir.isInfix = b.isInfix
        ir.correspondingPropertySymbol = b.correspondingPropertySymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrPropertySymbol?
        ir.companionExtensionClass = b.companionExtensionClass?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrClassSymbol?
        if (!headerOnly) ir.body = write(b, b._body) as org.jetbrains.kotlin.ir.expressions.IrBody?
    }

    private fun fillBirTypeAliasImpl(b: BirTypeAliasImpl, ir: org.jetbrains.kotlin.ir.declarations.IrTypeAlias) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.visibility = b.visibility
        ir.typeParameters = writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>
        ir.metadata = b.metadata
        ir.isActual = b.isActual
        ir.expandedType = b.expandedType
    }

    private fun fillBirVariableImpl(b: BirVariableImpl, ir: org.jetbrains.kotlin.ir.declarations.IrVariable) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.annotations = b.annotations
        ir.origin = b.origin
        ir.name = b.name
        ir.type = b.type
        ir.isVar = b.isVar
        ir.isConst = b.isConst
        ir.isLateinit = b.isLateinit
        if (!headerOnly) ir.initializer = write(b, b._initializer) as org.jetbrains.kotlin.ir.expressions.IrExpression?
    }

    private fun fillBirExternalPackageFragmentImpl(b: BirExternalPackageFragmentImpl, ir: org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment) {
        writeList(b, b._declarations, ir.declarations as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.packageFqName = b.packageFqName
    }

    private fun fillBirFileImpl(b: BirFileImpl, ir: org.jetbrains.kotlin.ir.declarations.IrFile) {
        writeList(b, b._declarations, ir.declarations as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.packageFqName = b.packageFqName
        ir.annotations = b.annotations
        ir.metadata = b.metadata
        ir.fileEntry = b.fileEntry
    }

    private fun fillBirExpressionBodyImpl(b: BirExpressionBodyImpl, ir: org.jetbrains.kotlin.ir.expressions.IrExpressionBody) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        if (!headerOnly) write(b, b._expression)?.let { ir.expression = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirBlockBodyImpl(b: BirBlockBodyImpl, ir: org.jetbrains.kotlin.ir.expressions.IrBlockBody) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        writeList(b, b._statements, ir.statements as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
    }

    private fun fillBirConstructorCallImpl(b: BirConstructorCallImpl, ir: org.jetbrains.kotlin.ir.expressions.IrConstructorCall) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
        ir.source = b.source
        ir.constructorTypeArgumentsCount = b.constructorTypeArgumentsCount
    }

    private fun fillBirAnnotationImpl(b: BirAnnotationImpl, ir: org.jetbrains.kotlin.ir.expressions.IrAnnotation) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.source = b.source
        ir.constructorTypeArgumentsCount = b.constructorTypeArgumentsCount
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
    }

    private fun fillBirGetObjectValueImpl(b: BirGetObjectValueImpl, ir: org.jetbrains.kotlin.ir.expressions.IrGetObjectValue) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrClassSymbol
    }

    private fun fillBirGetEnumValueImpl(b: BirGetEnumValueImpl, ir: org.jetbrains.kotlin.ir.expressions.IrGetEnumValue) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrEnumEntrySymbol
    }

    private fun fillBirRawFunctionReferenceImpl(b: BirRawFunctionReferenceImpl, ir: org.jetbrains.kotlin.ir.expressions.IrRawFunctionReference) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
    }

    private fun fillBirBlockImpl(b: BirBlockImpl, ir: org.jetbrains.kotlin.ir.expressions.IrBlock) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        writeList(b, b._statements, ir.statements as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.origin = b.origin
    }

    private fun fillBirCompositeImpl(b: BirCompositeImpl, ir: org.jetbrains.kotlin.ir.expressions.IrComposite) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        writeList(b, b._statements, ir.statements as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.origin = b.origin
    }

    private fun fillBirReturnableBlockImpl(b: BirReturnableBlockImpl, ir: org.jetbrains.kotlin.ir.expressions.IrReturnableBlock) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        writeList(b, b._statements, ir.statements as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.origin = b.origin
    }

    private fun fillBirInlinedFunctionBlockImpl(b: BirInlinedFunctionBlockImpl, ir: org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        writeList(b, b._statements, ir.statements as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.origin = b.origin
        ir.inlinedFunctionStartOffset = b.inlinedFunctionStartOffset
        ir.inlinedFunctionEndOffset = b.inlinedFunctionEndOffset
        ir.inlinedFunctionSymbol = b.inlinedFunctionSymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol?
        ir.inlinedFunctionFileEntry = b.inlinedFunctionFileEntry
    }

    private fun fillBirSyntheticBodyImpl(b: BirSyntheticBodyImpl, ir: org.jetbrains.kotlin.ir.expressions.IrSyntheticBody) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.kind = b.kind
    }

    private fun fillBirBreakImpl(b: BirBreakImpl, ir: org.jetbrains.kotlin.ir.expressions.IrBreak) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.loop = irFor(b.loop as BirElementBase) as org.jetbrains.kotlin.ir.expressions.IrLoop
        ir.label = b.label
    }

    private fun fillBirContinueImpl(b: BirContinueImpl, ir: org.jetbrains.kotlin.ir.expressions.IrContinue) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.loop = irFor(b.loop as BirElementBase) as org.jetbrains.kotlin.ir.expressions.IrLoop
        ir.label = b.label
    }

    private fun fillBirCallImpl(b: BirCallImpl, ir: org.jetbrains.kotlin.ir.expressions.IrCall) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
        ir.superQualifierSymbol = b.superQualifierSymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrClassSymbol?
    }

    private fun fillBirFunctionReferenceImpl(b: BirFunctionReferenceImpl, ir: org.jetbrains.kotlin.ir.expressions.IrFunctionReference) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
        ir.reflectionTarget = b.reflectionTarget?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol?
    }

    private fun fillBirPropertyReferenceImpl(b: BirPropertyReferenceImpl, ir: org.jetbrains.kotlin.ir.expressions.IrPropertyReference) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrPropertySymbol
        ir.field = b.field?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrFieldSymbol?
        ir.getter = b.getter?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol?
        ir.setter = b.setter?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol?
    }

    private fun fillBirLocalDelegatedPropertyReferenceImpl(b: BirLocalDelegatedPropertyReferenceImpl, ir: org.jetbrains.kotlin.ir.expressions.IrLocalDelegatedPropertyReference) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrLocalDelegatedPropertySymbol
        ir.delegate = symbol(b.delegate) as org.jetbrains.kotlin.ir.symbols.IrVariableSymbol
        ir.getter = symbol(b.getter) as org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
        ir.setter = b.setter?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol?
    }

    private fun fillBirRichFunctionReferenceImpl(b: BirRichFunctionReferenceImpl, ir: org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.reflectionTargetSymbol = b.reflectionTargetSymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol?
        writeList(b, b._boundValues, ir.boundValues as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.origin = b.origin
        ir.overriddenFunctionSymbol = symbol(b.overriddenFunctionSymbol) as org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
        if (!headerOnly) write(b, b._invokeFunction)?.let { ir.invokeFunction = it as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction }
        ir.hasUnitConversion = b.hasUnitConversion
        ir.hasSuspendConversion = b.hasSuspendConversion
        ir.hasVarargConversion = b.hasVarargConversion
        ir.isRestrictedSuspension = b.isRestrictedSuspension
    }

    private fun fillBirRichPropertyReferenceImpl(b: BirRichPropertyReferenceImpl, ir: org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.reflectionTargetSymbol = b.reflectionTargetSymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrDeclarationWithAccessorsSymbol?
        writeList(b, b._boundValues, ir.boundValues as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.origin = b.origin
        if (!headerOnly) write(b, b._getterFunction)?.let { ir.getterFunction = it as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction }
        if (!headerOnly) ir.setterFunction = write(b, b._setterFunction) as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction?
    }

    private fun fillBirClassReferenceImpl(b: BirClassReferenceImpl, ir: org.jetbrains.kotlin.ir.expressions.IrClassReference) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
        ir.classType = b.classType
    }

    private fun fillBirConstImpl(b: BirConstImpl, ir: org.jetbrains.kotlin.ir.expressions.IrConst) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
    }

    private fun fillBirConstantPrimitiveImpl(b: BirConstantPrimitiveImpl, ir: org.jetbrains.kotlin.ir.expressions.IrConstantPrimitive) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        if (!headerOnly) write(b, b._value)?.let { ir.value = it as org.jetbrains.kotlin.ir.expressions.IrConst }
    }

    private fun fillBirConstantObjectImpl(b: BirConstantObjectImpl, ir: org.jetbrains.kotlin.ir.expressions.IrConstantObject) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.constructor = symbol(b.constructor) as org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
        writeList(b, b._valueArguments, ir.valueArguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
    }

    private fun fillBirConstantArrayImpl(b: BirConstantArrayImpl, ir: org.jetbrains.kotlin.ir.expressions.IrConstantArray) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        writeList(b, b._elements, ir.elements as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
    }

    private fun fillBirDelegatingConstructorCallImpl(b: BirDelegatingConstructorCallImpl, ir: org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
    }

    private fun fillBirDynamicOperatorExpressionImpl(b: BirDynamicOperatorExpressionImpl, ir: org.jetbrains.kotlin.ir.expressions.IrDynamicOperatorExpression) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.operator = b.operator
        if (!headerOnly) write(b, b._receiver)?.let { ir.receiver = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
    }

    private fun fillBirDynamicMemberExpressionImpl(b: BirDynamicMemberExpressionImpl, ir: org.jetbrains.kotlin.ir.expressions.IrDynamicMemberExpression) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.memberName = b.memberName
        if (!headerOnly) write(b, b._receiver)?.let { ir.receiver = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirEnumConstructorCallImpl(b: BirEnumConstructorCallImpl, ir: org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        ir.typeArguments.clear()
        b._typeArguments?.let { ir.typeArguments.addAll(it) }
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
    }

    private fun fillBirErrorExpressionImpl(b: BirErrorExpressionImpl, ir: org.jetbrains.kotlin.ir.expressions.IrErrorExpression) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.description = b.description
    }

    private fun fillBirErrorCallExpressionImpl(b: BirErrorCallExpressionImpl, ir: org.jetbrains.kotlin.ir.expressions.IrErrorCallExpression) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.description = b.description
        if (!headerOnly) ir.explicitReceiver = write(b, b._explicitReceiver) as org.jetbrains.kotlin.ir.expressions.IrExpression?
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
    }

    private fun fillBirGetFieldImpl(b: BirGetFieldImpl, ir: org.jetbrains.kotlin.ir.expressions.IrGetField) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrFieldSymbol
        ir.superQualifierSymbol = b.superQualifierSymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrClassSymbol?
        if (!headerOnly) ir.receiver = write(b, b._receiver) as org.jetbrains.kotlin.ir.expressions.IrExpression?
        ir.origin = b.origin
    }

    private fun fillBirSetFieldImpl(b: BirSetFieldImpl, ir: org.jetbrains.kotlin.ir.expressions.IrSetField) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrFieldSymbol
        ir.superQualifierSymbol = b.superQualifierSymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrClassSymbol?
        if (!headerOnly) ir.receiver = write(b, b._receiver) as org.jetbrains.kotlin.ir.expressions.IrExpression?
        ir.origin = b.origin
        if (!headerOnly) write(b, b._value)?.let { ir.value = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirFunctionExpressionImpl(b: BirFunctionExpressionImpl, ir: org.jetbrains.kotlin.ir.expressions.IrFunctionExpression) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        if (!headerOnly) write(b, b._function)?.let { ir.function = it as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction }
    }

    private fun fillBirGetClassImpl(b: BirGetClassImpl, ir: org.jetbrains.kotlin.ir.expressions.IrGetClass) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        if (!headerOnly) write(b, b._argument)?.let { ir.argument = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirInstanceInitializerCallImpl(b: BirInstanceInitializerCallImpl, ir: org.jetbrains.kotlin.ir.expressions.IrInstanceInitializerCall) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.classSymbol = symbol(b.classSymbol) as org.jetbrains.kotlin.ir.symbols.IrClassSymbol
    }

    private fun fillBirWhileLoopImpl(b: BirWhileLoopImpl, ir: org.jetbrains.kotlin.ir.expressions.IrWhileLoop) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        if (!headerOnly) write(b, b._condition)?.let { ir.condition = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        ir.label = b.label
        if (!headerOnly) ir.body = write(b, b._body) as org.jetbrains.kotlin.ir.expressions.IrExpression?
    }

    private fun fillBirDoWhileLoopImpl(b: BirDoWhileLoopImpl, ir: org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        if (!headerOnly) write(b, b._condition)?.let { ir.condition = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        ir.label = b.label
        if (!headerOnly) ir.body = write(b, b._body) as org.jetbrains.kotlin.ir.expressions.IrExpression?
    }

    private fun fillBirReturnImpl(b: BirReturnImpl, ir: org.jetbrains.kotlin.ir.expressions.IrReturn) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        if (!headerOnly) write(b, b._value)?.let { ir.value = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        ir.returnTargetSymbol = symbol(b.returnTargetSymbol) as org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
    }

    private fun fillBirStringConcatenationImpl(b: BirStringConcatenationImpl, ir: org.jetbrains.kotlin.ir.expressions.IrStringConcatenation) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        writeList(b, b._arguments, ir.arguments as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
    }

    private fun fillBirSuspensionPointImpl(b: BirSuspensionPointImpl, ir: org.jetbrains.kotlin.ir.expressions.IrSuspensionPoint) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        if (!headerOnly) write(b, b._suspensionPointIdParameter)?.let { ir.suspensionPointIdParameter = it as org.jetbrains.kotlin.ir.declarations.IrVariable }
        if (!headerOnly) write(b, b._result)?.let { ir.result = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        if (!headerOnly) write(b, b._resumeResult)?.let { ir.resumeResult = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirSuspendableExpressionImpl(b: BirSuspendableExpressionImpl, ir: org.jetbrains.kotlin.ir.expressions.IrSuspendableExpression) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        if (!headerOnly) write(b, b._suspensionPointId)?.let { ir.suspensionPointId = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        if (!headerOnly) write(b, b._result)?.let { ir.result = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirThrowImpl(b: BirThrowImpl, ir: org.jetbrains.kotlin.ir.expressions.IrThrow) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        if (!headerOnly) write(b, b._value)?.let { ir.value = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirTryImpl(b: BirTryImpl, ir: org.jetbrains.kotlin.ir.expressions.IrTry) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        if (!headerOnly) write(b, b._tryResult)?.let { ir.tryResult = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        writeList(b, b._catches, ir.catches as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        if (!headerOnly) ir.finallyExpression = write(b, b._finallyExpression) as org.jetbrains.kotlin.ir.expressions.IrExpression?
    }

    private fun fillBirCatchImpl(b: BirCatchImpl, ir: org.jetbrains.kotlin.ir.expressions.IrCatch) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        if (!headerOnly) write(b, b._catchParameter)?.let { ir.catchParameter = it as org.jetbrains.kotlin.ir.declarations.IrVariable }
        if (!headerOnly) write(b, b._result)?.let { ir.result = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        ir.origin = b.origin
    }

    private fun fillBirTypeOperatorCallImpl(b: BirTypeOperatorCallImpl, ir: org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.operator = b.operator
        if (!headerOnly) write(b, b._argument)?.let { ir.argument = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        ir.typeOperand = b.typeOperand
    }

    private fun fillBirGetValueImpl(b: BirGetValueImpl, ir: org.jetbrains.kotlin.ir.expressions.IrGetValue) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrValueSymbol
        ir.origin = b.origin
    }

    private fun fillBirSetValueImpl(b: BirSetValueImpl, ir: org.jetbrains.kotlin.ir.expressions.IrSetValue) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.symbol = symbol(b.symbol) as org.jetbrains.kotlin.ir.symbols.IrValueSymbol
        ir.origin = b.origin
        if (!headerOnly) write(b, b._value)?.let { ir.value = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirVarargImpl(b: BirVarargImpl, ir: org.jetbrains.kotlin.ir.expressions.IrVararg) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.varargElementType = b.varargElementType
        writeList(b, b._elements, ir.elements as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
    }

    private fun fillBirSpreadElementImpl(b: BirSpreadElementImpl, ir: org.jetbrains.kotlin.ir.expressions.IrSpreadElement) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        if (!headerOnly) write(b, b._expression)?.let { ir.expression = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirWhenImpl(b: BirWhenImpl, ir: org.jetbrains.kotlin.ir.expressions.IrWhen) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        ir.type = b.type
        ir.origin = b.origin
        writeList(b, b._branches, ir.branches as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
    }

    private fun fillBirBranchImpl(b: BirBranchImpl, ir: org.jetbrains.kotlin.ir.expressions.IrBranch) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        if (!headerOnly) write(b, b._condition)?.let { ir.condition = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        if (!headerOnly) write(b, b._result)?.let { ir.result = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    private fun fillBirElseBranchImpl(b: BirElseBranchImpl, ir: org.jetbrains.kotlin.ir.expressions.IrElseBranch) {
        ir.startOffset = b.startOffset
        ir.endOffset = b.endOffset
        if (!headerOnly) write(b, b._condition)?.let { ir.condition = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
        if (!headerOnly) write(b, b._result)?.let { ir.result = it as org.jetbrains.kotlin.ir.expressions.IrExpression }
    }

    override fun syncExternal(b: BirElementBase, ir: org.jetbrains.kotlin.ir.IrElement) {
        when (b.kindId) {
            0 -> syncExternalBirValueParameterImpl(b as BirValueParameterImpl, ir as org.jetbrains.kotlin.ir.declarations.IrValueParameter)
            1 -> syncExternalBirClassImpl(b as BirClassImpl, ir as org.jetbrains.kotlin.ir.declarations.IrClass)
            2 -> syncExternalBirAnonymousInitializerImpl(b as BirAnonymousInitializerImpl, ir as org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer)
            3 -> syncExternalBirTypeParameterImpl(b as BirTypeParameterImpl, ir as org.jetbrains.kotlin.ir.declarations.IrTypeParameter)
            4 -> syncExternalBirConstructorImpl(b as BirConstructorImpl, ir as org.jetbrains.kotlin.ir.declarations.IrConstructor)
            5 -> syncExternalBirEnumEntryImpl(b as BirEnumEntryImpl, ir as org.jetbrains.kotlin.ir.declarations.IrEnumEntry)
            6 -> syncExternalBirFieldImpl(b as BirFieldImpl, ir as org.jetbrains.kotlin.ir.declarations.IrField)
            8 -> syncExternalBirPropertyImpl(b as BirPropertyImpl, ir as org.jetbrains.kotlin.ir.declarations.IrProperty)
            9 -> syncExternalBirFunctionImpl(b as BirFunctionImpl, ir as org.jetbrains.kotlin.ir.declarations.IrSimpleFunction)
            10 -> syncExternalBirTypeAliasImpl(b as BirTypeAliasImpl, ir as org.jetbrains.kotlin.ir.declarations.IrTypeAlias)
            else -> error("Not a declaration outside the file")
        }
    }

    private fun syncExternalBirValueParameterImpl(b: BirValueParameterImpl, ir: org.jetbrains.kotlin.ir.declarations.IrValueParameter) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.type != b.type) ir.type = b.type
        if (ir.kind != b.kind) ir.kind = b.kind
        if (ir.isAssignable != b.isAssignable) ir.isAssignable = b.isAssignable
        if (ir.varargElementType != b.varargElementType) ir.varargElementType = b.varargElementType
        if (ir.isCrossinline != b.isCrossinline) ir.isCrossinline = b.isCrossinline
        if (ir.isNoinline != b.isNoinline) ir.isNoinline = b.isNoinline
        if (ir.isHidden != b.isHidden) ir.isHidden = b.isHidden
    }

    private fun syncExternalBirClassImpl(b: BirClassImpl, ir: org.jetbrains.kotlin.ir.declarations.IrClass) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.isExternal != b.isExternal) ir.isExternal = b.isExternal
        if (ir.visibility != b.visibility) ir.visibility = b.visibility
        (writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>).let { if (ir.typeParameters != it) ir.typeParameters = it }
        writeList(b, b._declarations, ir.declarations as MutableList<org.jetbrains.kotlin.ir.IrElement?>)
        if (ir.metadata != b.metadata) ir.metadata = b.metadata
        if (ir.kind != b.kind) ir.kind = b.kind
        if (ir.modality != b.modality) ir.modality = b.modality
        if (ir.isCompanion != b.isCompanion) ir.isCompanion = b.isCompanion
        if (ir.isInner != b.isInner) ir.isInner = b.isInner
        if (ir.isData != b.isData) ir.isData = b.isData
        if (ir.isValue != b.isValue) ir.isValue = b.isValue
        if (ir.isExpect != b.isExpect) ir.isExpect = b.isExpect
        if (ir.isFun != b.isFun) ir.isFun = b.isFun
        if (ir.isError != b.isError) ir.isError = b.isError
        if (ir.hasEnumEntries != b.hasEnumEntries) ir.hasEnumEntries = b.hasEnumEntries
        if (ir.superTypes != b.superTypes) ir.superTypes = b.superTypes
        write(b, b._thisReceiver).let { if (it != null && ir.thisReceiver !== it) ir.thisReceiver = it as org.jetbrains.kotlin.ir.declarations.IrValueParameter }
        if (ir.valueClassRepresentation != b.valueClassRepresentation) ir.valueClassRepresentation = b.valueClassRepresentation
        (symbolList(b.sealedSubclasses) as List<org.jetbrains.kotlin.ir.symbols.IrClassSymbol>).let { if (ir.sealedSubclasses != it) ir.sealedSubclasses = it }
    }

    private fun syncExternalBirAnonymousInitializerImpl(b: BirAnonymousInitializerImpl, ir: org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.isStatic != b.isStatic) ir.isStatic = b.isStatic
    }

    private fun syncExternalBirTypeParameterImpl(b: BirTypeParameterImpl, ir: org.jetbrains.kotlin.ir.declarations.IrTypeParameter) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.variance != b.variance) ir.variance = b.variance
        if (ir.index != b.index) ir.index = b.index
        if (ir.isReified != b.isReified) ir.isReified = b.isReified
        if (ir.superTypes != b.superTypes) ir.superTypes = b.superTypes
    }

    private fun syncExternalBirConstructorImpl(b: BirConstructorImpl, ir: org.jetbrains.kotlin.ir.declarations.IrConstructor) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.isExternal != b.isExternal) ir.isExternal = b.isExternal
        if (ir.visibility != b.visibility) ir.visibility = b.visibility
        (writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>).let { if (ir.typeParameters != it) ir.typeParameters = it }
        if (ir.metadata != b.metadata) ir.metadata = b.metadata
        if (ir.isInline != b.isInline) ir.isInline = b.isInline
        if (ir.isExpect != b.isExpect) ir.isExpect = b.isExpect
        if (ir.returnType != b.returnType) ir.returnType = b.returnType
        (writeNewList(b, b._parameters) as List<org.jetbrains.kotlin.ir.declarations.IrValueParameter>).let { if (ir.parameters != it) ir.parameters = it }
        if (ir.isPrimary != b.isPrimary) ir.isPrimary = b.isPrimary
    }

    private fun syncExternalBirEnumEntryImpl(b: BirEnumEntryImpl, ir: org.jetbrains.kotlin.ir.declarations.IrEnumEntry) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
    }

    private fun syncExternalBirFieldImpl(b: BirFieldImpl, ir: org.jetbrains.kotlin.ir.declarations.IrField) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.isExternal != b.isExternal) ir.isExternal = b.isExternal
        if (ir.visibility != b.visibility) ir.visibility = b.visibility
        if (ir.metadata != b.metadata) ir.metadata = b.metadata
        if (ir.type != b.type) ir.type = b.type
        if (ir.isFinal != b.isFinal) ir.isFinal = b.isFinal
        if (ir.isStatic != b.isStatic) ir.isStatic = b.isStatic
        (b.correspondingPropertySymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrPropertySymbol?).let { if (ir.correspondingPropertySymbol != it) ir.correspondingPropertySymbol = it }
    }

    private fun syncExternalBirPropertyImpl(b: BirPropertyImpl, ir: org.jetbrains.kotlin.ir.declarations.IrProperty) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.isExternal != b.isExternal) ir.isExternal = b.isExternal
        if (ir.visibility != b.visibility) ir.visibility = b.visibility
        if (ir.modality != b.modality) ir.modality = b.modality
        if (ir.isFakeOverride != b.isFakeOverride) ir.isFakeOverride = b.isFakeOverride
        if (ir.metadata != b.metadata) ir.metadata = b.metadata
        (symbolList(b.overriddenSymbols) as List<org.jetbrains.kotlin.ir.symbols.IrPropertySymbol>).let { if (ir.overriddenSymbols != it) ir.overriddenSymbols = it }
        if (ir.isVar != b.isVar) ir.isVar = b.isVar
        if (ir.isConst != b.isConst) ir.isConst = b.isConst
        if (ir.isLateinit != b.isLateinit) ir.isLateinit = b.isLateinit
        if (ir.isDelegated != b.isDelegated) ir.isDelegated = b.isDelegated
        if (ir.isExpect != b.isExpect) ir.isExpect = b.isExpect
    }

    private fun syncExternalBirFunctionImpl(b: BirFunctionImpl, ir: org.jetbrains.kotlin.ir.declarations.IrSimpleFunction) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.isExternal != b.isExternal) ir.isExternal = b.isExternal
        if (ir.visibility != b.visibility) ir.visibility = b.visibility
        (writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>).let { if (ir.typeParameters != it) ir.typeParameters = it }
        if (ir.metadata != b.metadata) ir.metadata = b.metadata
        if (ir.isInline != b.isInline) ir.isInline = b.isInline
        if (ir.isExpect != b.isExpect) ir.isExpect = b.isExpect
        if (ir.returnType != b.returnType) ir.returnType = b.returnType
        (writeNewList(b, b._parameters) as List<org.jetbrains.kotlin.ir.declarations.IrValueParameter>).let { if (ir.parameters != it) ir.parameters = it }
        if (ir.modality != b.modality) ir.modality = b.modality
        if (ir.isFakeOverride != b.isFakeOverride) ir.isFakeOverride = b.isFakeOverride
        (symbolList(b.overriddenSymbols) as List<org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol>).let { if (ir.overriddenSymbols != it) ir.overriddenSymbols = it }
        if (ir.isTailrec != b.isTailrec) ir.isTailrec = b.isTailrec
        if (ir.isSuspend != b.isSuspend) ir.isSuspend = b.isSuspend
        if (ir.isOperator != b.isOperator) ir.isOperator = b.isOperator
        if (ir.isInfix != b.isInfix) ir.isInfix = b.isInfix
        (b.correspondingPropertySymbol?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrPropertySymbol?).let { if (ir.correspondingPropertySymbol != it) ir.correspondingPropertySymbol = it }
        (b.companionExtensionClass?.let { symbol(it) } as org.jetbrains.kotlin.ir.symbols.IrClassSymbol?).let { if (ir.companionExtensionClass != it) ir.companionExtensionClass = it }
    }

    private fun syncExternalBirTypeAliasImpl(b: BirTypeAliasImpl, ir: org.jetbrains.kotlin.ir.declarations.IrTypeAlias) {
        if (ir.annotations != b.annotations) ir.annotations = b.annotations
        if (ir.origin != b.origin) ir.origin = b.origin
        if (ir.name != b.name) ir.name = b.name
        if (ir.visibility != b.visibility) ir.visibility = b.visibility
        (writeNewList(b, b._typeParameters) as List<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>).let { if (ir.typeParameters != it) ir.typeParameters = it }
        if (ir.metadata != b.metadata) ir.metadata = b.metadata
        if (ir.isActual != b.isActual) ir.isActual = b.isActual
        if (ir.expandedType != b.expandedType) ir.expandedType = b.expandedType
    }

}
