/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/ir/ir.tree/tree-generator/ReadMe.md.
// DO NOT MODIFY IT MANUALLY.

@file:Suppress("UNCHECKED_CAST", "DuplicatedCode", "unused", "RedundantNullableReturnType")

package org.jetbrains.kotlin.bir

class BirDeepCopier(session: BirSession) : BirDeepCopierBase(session) {
    override fun newInstance(element: BirElementBase): BirElementBase = when (element.kindId) {
        0 -> BirValueParameterImpl()
        1 -> BirClassImpl()
        2 -> BirAnonymousInitializerImpl()
        3 -> BirTypeParameterImpl()
        4 -> BirConstructorImpl()
        5 -> BirEnumEntryImpl()
        6 -> BirFieldImpl()
        7 -> BirLocalDelegatedPropertyImpl()
        8 -> BirPropertyImpl()
        9 -> BirFunctionImpl()
        10 -> BirTypeAliasImpl()
        11 -> BirVariableImpl()
        12 -> BirExternalPackageFragmentImpl()
        13 -> BirFileImpl()
        14 -> BirExpressionBodyImpl()
        15 -> BirBlockBodyImpl()
        16 -> BirConstructorCallImpl()
        17 -> BirAnnotationImpl()
        18 -> BirGetObjectValueImpl()
        19 -> BirGetEnumValueImpl()
        20 -> BirRawFunctionReferenceImpl()
        21 -> BirBlockImpl()
        22 -> BirCompositeImpl()
        23 -> BirReturnableBlockImpl()
        24 -> BirInlinedFunctionBlockImpl()
        25 -> BirSyntheticBodyImpl()
        26 -> BirBreakImpl()
        27 -> BirContinueImpl()
        28 -> BirCallImpl()
        29 -> BirFunctionReferenceImpl()
        30 -> BirPropertyReferenceImpl()
        31 -> BirLocalDelegatedPropertyReferenceImpl()
        32 -> BirRichFunctionReferenceImpl()
        33 -> BirRichPropertyReferenceImpl()
        34 -> BirClassReferenceImpl()
        35 -> BirConstImpl()
        36 -> BirConstantPrimitiveImpl()
        37 -> BirConstantObjectImpl()
        38 -> BirConstantArrayImpl()
        39 -> BirDelegatingConstructorCallImpl()
        40 -> BirDynamicOperatorExpressionImpl()
        41 -> BirDynamicMemberExpressionImpl()
        42 -> BirEnumConstructorCallImpl()
        43 -> BirErrorExpressionImpl()
        44 -> BirErrorCallExpressionImpl()
        45 -> BirGetFieldImpl()
        46 -> BirSetFieldImpl()
        47 -> BirFunctionExpressionImpl()
        48 -> BirGetClassImpl()
        49 -> BirInstanceInitializerCallImpl()
        50 -> BirWhileLoopImpl()
        51 -> BirDoWhileLoopImpl()
        52 -> BirReturnImpl()
        53 -> BirStringConcatenationImpl()
        54 -> BirSuspensionPointImpl()
        55 -> BirSuspendableExpressionImpl()
        56 -> BirThrowImpl()
        57 -> BirTryImpl()
        58 -> BirCatchImpl()
        59 -> BirTypeOperatorCallImpl()
        60 -> BirGetValueImpl()
        61 -> BirSetValueImpl()
        62 -> BirVarargImpl()
        63 -> BirSpreadElementImpl()
        64 -> BirWhenImpl()
        65 -> BirBranchImpl()
        66 -> BirElseBranchImpl()
        else -> error("Unknown element kind")
    }

    override fun copyFields(from: BirElementBase, to: BirElementBase) {
        when (from.kindId) {
            0 -> copyBirValueParameterImpl(from as BirValueParameterImpl, to as BirValueParameterImpl)
            1 -> copyBirClassImpl(from as BirClassImpl, to as BirClassImpl)
            2 -> copyBirAnonymousInitializerImpl(from as BirAnonymousInitializerImpl, to as BirAnonymousInitializerImpl)
            3 -> copyBirTypeParameterImpl(from as BirTypeParameterImpl, to as BirTypeParameterImpl)
            4 -> copyBirConstructorImpl(from as BirConstructorImpl, to as BirConstructorImpl)
            5 -> copyBirEnumEntryImpl(from as BirEnumEntryImpl, to as BirEnumEntryImpl)
            6 -> copyBirFieldImpl(from as BirFieldImpl, to as BirFieldImpl)
            7 -> copyBirLocalDelegatedPropertyImpl(from as BirLocalDelegatedPropertyImpl, to as BirLocalDelegatedPropertyImpl)
            8 -> copyBirPropertyImpl(from as BirPropertyImpl, to as BirPropertyImpl)
            9 -> copyBirFunctionImpl(from as BirFunctionImpl, to as BirFunctionImpl)
            10 -> copyBirTypeAliasImpl(from as BirTypeAliasImpl, to as BirTypeAliasImpl)
            11 -> copyBirVariableImpl(from as BirVariableImpl, to as BirVariableImpl)
            12 -> copyBirExternalPackageFragmentImpl(from as BirExternalPackageFragmentImpl, to as BirExternalPackageFragmentImpl)
            13 -> copyBirFileImpl(from as BirFileImpl, to as BirFileImpl)
            14 -> copyBirExpressionBodyImpl(from as BirExpressionBodyImpl, to as BirExpressionBodyImpl)
            15 -> copyBirBlockBodyImpl(from as BirBlockBodyImpl, to as BirBlockBodyImpl)
            16 -> copyBirConstructorCallImpl(from as BirConstructorCallImpl, to as BirConstructorCallImpl)
            17 -> copyBirAnnotationImpl(from as BirAnnotationImpl, to as BirAnnotationImpl)
            18 -> copyBirGetObjectValueImpl(from as BirGetObjectValueImpl, to as BirGetObjectValueImpl)
            19 -> copyBirGetEnumValueImpl(from as BirGetEnumValueImpl, to as BirGetEnumValueImpl)
            20 -> copyBirRawFunctionReferenceImpl(from as BirRawFunctionReferenceImpl, to as BirRawFunctionReferenceImpl)
            21 -> copyBirBlockImpl(from as BirBlockImpl, to as BirBlockImpl)
            22 -> copyBirCompositeImpl(from as BirCompositeImpl, to as BirCompositeImpl)
            23 -> copyBirReturnableBlockImpl(from as BirReturnableBlockImpl, to as BirReturnableBlockImpl)
            24 -> copyBirInlinedFunctionBlockImpl(from as BirInlinedFunctionBlockImpl, to as BirInlinedFunctionBlockImpl)
            25 -> copyBirSyntheticBodyImpl(from as BirSyntheticBodyImpl, to as BirSyntheticBodyImpl)
            26 -> copyBirBreakImpl(from as BirBreakImpl, to as BirBreakImpl)
            27 -> copyBirContinueImpl(from as BirContinueImpl, to as BirContinueImpl)
            28 -> copyBirCallImpl(from as BirCallImpl, to as BirCallImpl)
            29 -> copyBirFunctionReferenceImpl(from as BirFunctionReferenceImpl, to as BirFunctionReferenceImpl)
            30 -> copyBirPropertyReferenceImpl(from as BirPropertyReferenceImpl, to as BirPropertyReferenceImpl)
            31 -> copyBirLocalDelegatedPropertyReferenceImpl(from as BirLocalDelegatedPropertyReferenceImpl, to as BirLocalDelegatedPropertyReferenceImpl)
            32 -> copyBirRichFunctionReferenceImpl(from as BirRichFunctionReferenceImpl, to as BirRichFunctionReferenceImpl)
            33 -> copyBirRichPropertyReferenceImpl(from as BirRichPropertyReferenceImpl, to as BirRichPropertyReferenceImpl)
            34 -> copyBirClassReferenceImpl(from as BirClassReferenceImpl, to as BirClassReferenceImpl)
            35 -> copyBirConstImpl(from as BirConstImpl, to as BirConstImpl)
            36 -> copyBirConstantPrimitiveImpl(from as BirConstantPrimitiveImpl, to as BirConstantPrimitiveImpl)
            37 -> copyBirConstantObjectImpl(from as BirConstantObjectImpl, to as BirConstantObjectImpl)
            38 -> copyBirConstantArrayImpl(from as BirConstantArrayImpl, to as BirConstantArrayImpl)
            39 -> copyBirDelegatingConstructorCallImpl(from as BirDelegatingConstructorCallImpl, to as BirDelegatingConstructorCallImpl)
            40 -> copyBirDynamicOperatorExpressionImpl(from as BirDynamicOperatorExpressionImpl, to as BirDynamicOperatorExpressionImpl)
            41 -> copyBirDynamicMemberExpressionImpl(from as BirDynamicMemberExpressionImpl, to as BirDynamicMemberExpressionImpl)
            42 -> copyBirEnumConstructorCallImpl(from as BirEnumConstructorCallImpl, to as BirEnumConstructorCallImpl)
            43 -> copyBirErrorExpressionImpl(from as BirErrorExpressionImpl, to as BirErrorExpressionImpl)
            44 -> copyBirErrorCallExpressionImpl(from as BirErrorCallExpressionImpl, to as BirErrorCallExpressionImpl)
            45 -> copyBirGetFieldImpl(from as BirGetFieldImpl, to as BirGetFieldImpl)
            46 -> copyBirSetFieldImpl(from as BirSetFieldImpl, to as BirSetFieldImpl)
            47 -> copyBirFunctionExpressionImpl(from as BirFunctionExpressionImpl, to as BirFunctionExpressionImpl)
            48 -> copyBirGetClassImpl(from as BirGetClassImpl, to as BirGetClassImpl)
            49 -> copyBirInstanceInitializerCallImpl(from as BirInstanceInitializerCallImpl, to as BirInstanceInitializerCallImpl)
            50 -> copyBirWhileLoopImpl(from as BirWhileLoopImpl, to as BirWhileLoopImpl)
            51 -> copyBirDoWhileLoopImpl(from as BirDoWhileLoopImpl, to as BirDoWhileLoopImpl)
            52 -> copyBirReturnImpl(from as BirReturnImpl, to as BirReturnImpl)
            53 -> copyBirStringConcatenationImpl(from as BirStringConcatenationImpl, to as BirStringConcatenationImpl)
            54 -> copyBirSuspensionPointImpl(from as BirSuspensionPointImpl, to as BirSuspensionPointImpl)
            55 -> copyBirSuspendableExpressionImpl(from as BirSuspendableExpressionImpl, to as BirSuspendableExpressionImpl)
            56 -> copyBirThrowImpl(from as BirThrowImpl, to as BirThrowImpl)
            57 -> copyBirTryImpl(from as BirTryImpl, to as BirTryImpl)
            58 -> copyBirCatchImpl(from as BirCatchImpl, to as BirCatchImpl)
            59 -> copyBirTypeOperatorCallImpl(from as BirTypeOperatorCallImpl, to as BirTypeOperatorCallImpl)
            60 -> copyBirGetValueImpl(from as BirGetValueImpl, to as BirGetValueImpl)
            61 -> copyBirSetValueImpl(from as BirSetValueImpl, to as BirSetValueImpl)
            62 -> copyBirVarargImpl(from as BirVarargImpl, to as BirVarargImpl)
            63 -> copyBirSpreadElementImpl(from as BirSpreadElementImpl, to as BirSpreadElementImpl)
            64 -> copyBirWhenImpl(from as BirWhenImpl, to as BirWhenImpl)
            65 -> copyBirBranchImpl(from as BirBranchImpl, to as BirBranchImpl)
            66 -> copyBirElseBranchImpl(from as BirElseBranchImpl, to as BirElseBranchImpl)
        }
    }

    private fun copyBirValueParameterImpl(from: BirValueParameterImpl, to: BirValueParameterImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.type = remapType(from.type)
        to.kind = from.kind
        to.isAssignable = from.isAssignable
        to.varargElementType = from.varargElementType?.let { remapType(it) }
        to.isCrossinline = from.isCrossinline
        to.isNoinline = from.isNoinline
        to.isHidden = from.isHidden
        from._defaultValue?.let { to.defaultValue = copyChild(it as BirElementBase) as BirExpressionBody }
    }

    private fun copyBirClassImpl(from: BirClassImpl, to: BirClassImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.isExternal = from.isExternal
        to.visibility = from.visibility
        for (i in 0 until from._typeParameters.rawSize) to._typeParameters.add(copyChild(from._typeParameters.rawAt(i)) as BirTypeParameter)
        for (i in 0 until from._declarations.rawSize) to._declarations.add(copyChild(from._declarations.rawAt(i)) as BirDeclaration)
        to.metadata = from.metadata
        to.kind = from.kind
        to.modality = from.modality
        to.isCompanion = from.isCompanion
        to.isInner = from.isInner
        to.isData = from.isData
        to.isValue = from.isValue
        to.isExpect = from.isExpect
        to.isFun = from.isFun
        to.isError = from.isError
        to.hasEnumEntries = from.hasEnumEntries
        to.source = from.source
        to.superTypes = remapTypes(from.superTypes)
        from._thisReceiver?.let { to.thisReceiver = copyChild(it as BirElementBase) as BirValueParameter }
        to.valueClassRepresentation = from.valueClassRepresentation
        to.sealedSubclasses = refList(from.sealedSubclasses)
    }

    private fun copyBirAnonymousInitializerImpl(from: BirAnonymousInitializerImpl, to: BirAnonymousInitializerImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.isStatic = from.isStatic
        from._body?.let { to.body = copyChild(it as BirElementBase) as BirBlockBody }
    }

    private fun copyBirTypeParameterImpl(from: BirTypeParameterImpl, to: BirTypeParameterImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.variance = from.variance
        to.index = from.index
        to.isReified = from.isReified
        to.superTypes = remapTypes(from.superTypes)
    }

    private fun copyBirConstructorImpl(from: BirConstructorImpl, to: BirConstructorImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.isExternal = from.isExternal
        to.visibility = from.visibility
        for (i in 0 until from._typeParameters.rawSize) to._typeParameters.add(copyChild(from._typeParameters.rawAt(i)) as BirTypeParameter)
        to.containerSource = from.containerSource
        to.metadata = from.metadata
        to.isInline = from.isInline
        to.isExpect = from.isExpect
        to.returnType = remapType(from.returnType)
        for (i in 0 until from._parameters.rawSize) to._parameters.add(copyChild(from._parameters.rawAt(i)) as BirValueParameter)
        to.isPrimary = from.isPrimary
        from._body?.let { to.body = copyChild(it as BirElementBase) as BirBody }
    }

    private fun copyBirEnumEntryImpl(from: BirEnumEntryImpl, to: BirEnumEntryImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        from._initializerExpression?.let { to.initializerExpression = copyChild(it as BirElementBase) as BirExpressionBody }
        from._correspondingClass?.let { to.correspondingClass = copyChild(it as BirElementBase) as BirClass }
    }

    private fun copyBirFieldImpl(from: BirFieldImpl, to: BirFieldImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.isExternal = from.isExternal
        to.visibility = from.visibility
        to.metadata = from.metadata
        to.type = remapType(from.type)
        to.isFinal = from.isFinal
        to.isStatic = from.isStatic
        from._initializer?.let { to.initializer = copyChild(it as BirElementBase) as BirExpressionBody }
        from._correspondingPropertySymbol?.let { to.correspondingPropertySymbol = ref(it) }
    }

    private fun copyBirLocalDelegatedPropertyImpl(from: BirLocalDelegatedPropertyImpl, to: BirLocalDelegatedPropertyImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.metadata = from.metadata
        to.type = remapType(from.type)
        to.isVar = from.isVar
        from._delegate?.let { to.delegate = copyChild(it as BirElementBase) as BirVariable }
        from._getter?.let { to.getter = copyChild(it as BirElementBase) as BirSimpleFunction }
        from._setter?.let { to.setter = copyChild(it as BirElementBase) as BirSimpleFunction }
    }

    private fun copyBirPropertyImpl(from: BirPropertyImpl, to: BirPropertyImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.isExternal = from.isExternal
        to.visibility = from.visibility
        to.modality = from.modality
        to.isFakeOverride = from.isFakeOverride
        to.metadata = from.metadata
        to.containerSource = from.containerSource
        to.overriddenSymbols = refList(from.overriddenSymbols)
        to.isVar = from.isVar
        to.isConst = from.isConst
        to.isLateinit = from.isLateinit
        to.isDelegated = from.isDelegated
        to.isExpect = from.isExpect
        from._backingField?.let { to.backingField = copyChild(it as BirElementBase) as BirField }
        from._getter?.let { to.getter = copyChild(it as BirElementBase) as BirSimpleFunction }
        from._setter?.let { to.setter = copyChild(it as BirElementBase) as BirSimpleFunction }
    }

    private fun copyBirFunctionImpl(from: BirFunctionImpl, to: BirFunctionImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.isExternal = from.isExternal
        to.visibility = from.visibility
        for (i in 0 until from._typeParameters.rawSize) to._typeParameters.add(copyChild(from._typeParameters.rawAt(i)) as BirTypeParameter)
        to.containerSource = from.containerSource
        to.metadata = from.metadata
        to.isInline = from.isInline
        to.isExpect = from.isExpect
        to.returnType = remapType(from.returnType)
        for (i in 0 until from._parameters.rawSize) to._parameters.add(copyChild(from._parameters.rawAt(i)) as BirValueParameter)
        to.modality = from.modality
        to.isFakeOverride = from.isFakeOverride
        to.overriddenSymbols = refList(from.overriddenSymbols)
        to.isTailrec = from.isTailrec
        to.isSuspend = from.isSuspend
        to.isOperator = from.isOperator
        to.isInfix = from.isInfix
        from._correspondingPropertySymbol?.let { to.correspondingPropertySymbol = ref(it) }
        from._companionExtensionClass?.let { to.companionExtensionClass = ref(it) }
        from._body?.let { to.body = copyChild(it as BirElementBase) as BirBody }
    }

    private fun copyBirTypeAliasImpl(from: BirTypeAliasImpl, to: BirTypeAliasImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.visibility = from.visibility
        for (i in 0 until from._typeParameters.rawSize) to._typeParameters.add(copyChild(from._typeParameters.rawAt(i)) as BirTypeParameter)
        to.metadata = from.metadata
        to.isActual = from.isActual
        to.expandedType = remapType(from.expandedType)
    }

    private fun copyBirVariableImpl(from: BirVariableImpl, to: BirVariableImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.annotations = copyAnnotations(from.annotations)
        to.origin = from.origin
        to.name = from.name
        to.type = remapType(from.type)
        to.isVar = from.isVar
        to.isConst = from.isConst
        to.isLateinit = from.isLateinit
        from._initializer?.let { to.initializer = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirExternalPackageFragmentImpl(from: BirExternalPackageFragmentImpl, to: BirExternalPackageFragmentImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        for (i in 0 until from._declarations.rawSize) to._declarations.add(copyChild(from._declarations.rawAt(i)) as BirDeclaration)
        to.packageFqName = from.packageFqName
    }

    private fun copyBirFileImpl(from: BirFileImpl, to: BirFileImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        for (i in 0 until from._declarations.rawSize) to._declarations.add(copyChild(from._declarations.rawAt(i)) as BirDeclaration)
        to.packageFqName = from.packageFqName
        to.annotations = copyAnnotations(from.annotations)
        to.metadata = from.metadata
        to.fileEntry = from.fileEntry
    }

    private fun copyBirExpressionBodyImpl(from: BirExpressionBodyImpl, to: BirExpressionBodyImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        from._expression?.let { to.expression = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirBlockBodyImpl(from: BirBlockBodyImpl, to: BirBlockBodyImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        for (i in 0 until from._statements.rawSize) to._statements.add(copyChild(from._statements.rawAt(i)) as BirStatement)
    }

    private fun copyBirConstructorCallImpl(from: BirConstructorCallImpl, to: BirConstructorCallImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        from._symbol?.let { to.symbol = ref(it) }
        to.source = from.source
        to.constructorTypeArgumentsCount = from.constructorTypeArgumentsCount
    }

    private fun copyBirAnnotationImpl(from: BirAnnotationImpl, to: BirAnnotationImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        to.source = from.source
        to.constructorTypeArgumentsCount = from.constructorTypeArgumentsCount
        from._symbol?.let { to.symbol = ref(it) }
    }

    private fun copyBirGetObjectValueImpl(from: BirGetObjectValueImpl, to: BirGetObjectValueImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
    }

    private fun copyBirGetEnumValueImpl(from: BirGetEnumValueImpl, to: BirGetEnumValueImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
    }

    private fun copyBirRawFunctionReferenceImpl(from: BirRawFunctionReferenceImpl, to: BirRawFunctionReferenceImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
    }

    private fun copyBirBlockImpl(from: BirBlockImpl, to: BirBlockImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        for (i in 0 until from._statements.rawSize) to._statements.add(copyChild(from._statements.rawAt(i)) as BirStatement)
        to.origin = from.origin
    }

    private fun copyBirCompositeImpl(from: BirCompositeImpl, to: BirCompositeImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        for (i in 0 until from._statements.rawSize) to._statements.add(copyChild(from._statements.rawAt(i)) as BirStatement)
        to.origin = from.origin
    }

    private fun copyBirReturnableBlockImpl(from: BirReturnableBlockImpl, to: BirReturnableBlockImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        for (i in 0 until from._statements.rawSize) to._statements.add(copyChild(from._statements.rawAt(i)) as BirStatement)
        to.origin = from.origin
    }

    private fun copyBirInlinedFunctionBlockImpl(from: BirInlinedFunctionBlockImpl, to: BirInlinedFunctionBlockImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        for (i in 0 until from._statements.rawSize) to._statements.add(copyChild(from._statements.rawAt(i)) as BirStatement)
        to.origin = from.origin
        to.inlinedFunctionStartOffset = from.inlinedFunctionStartOffset
        to.inlinedFunctionEndOffset = from.inlinedFunctionEndOffset
        from._inlinedFunctionSymbol?.let { to.inlinedFunctionSymbol = ref(it) }
        to.inlinedFunctionFileEntry = from.inlinedFunctionFileEntry
    }

    private fun copyBirSyntheticBodyImpl(from: BirSyntheticBodyImpl, to: BirSyntheticBodyImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.kind = from.kind
    }

    private fun copyBirBreakImpl(from: BirBreakImpl, to: BirBreakImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.loop = ref(from.loop)
        to.label = from.label
    }

    private fun copyBirContinueImpl(from: BirContinueImpl, to: BirContinueImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.loop = ref(from.loop)
        to.label = from.label
    }

    private fun copyBirCallImpl(from: BirCallImpl, to: BirCallImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        from._symbol?.let { to.symbol = ref(it) }
        from._superQualifierSymbol?.let { to.superQualifierSymbol = ref(it) }
    }

    private fun copyBirFunctionReferenceImpl(from: BirFunctionReferenceImpl, to: BirFunctionReferenceImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        from._symbol?.let { to.symbol = ref(it) }
        from._reflectionTarget?.let { to.reflectionTarget = ref(it) }
    }

    private fun copyBirPropertyReferenceImpl(from: BirPropertyReferenceImpl, to: BirPropertyReferenceImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        from._symbol?.let { to.symbol = ref(it) }
        from._field?.let { to.field = ref(it) }
        from._getter?.let { to.getter = ref(it) }
        from._setter?.let { to.setter = ref(it) }
    }

    private fun copyBirLocalDelegatedPropertyReferenceImpl(from: BirLocalDelegatedPropertyReferenceImpl, to: BirLocalDelegatedPropertyReferenceImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        from._symbol?.let { to.symbol = ref(it) }
        from._delegate?.let { to.delegate = ref(it) }
        from._getter?.let { to.getter = ref(it) }
        from._setter?.let { to.setter = ref(it) }
    }

    private fun copyBirRichFunctionReferenceImpl(from: BirRichFunctionReferenceImpl, to: BirRichFunctionReferenceImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._reflectionTargetSymbol?.let { to.reflectionTargetSymbol = ref(it) }
        for (i in 0 until from._boundValues.rawSize) to._boundValues.add(copyChild(from._boundValues.rawAt(i)) as BirExpression)
        to.origin = from.origin
        from._overriddenFunctionSymbol?.let { to.overriddenFunctionSymbol = ref(it) }
        from._invokeFunction?.let { to.invokeFunction = copyChild(it as BirElementBase) as BirSimpleFunction }
        to.hasUnitConversion = from.hasUnitConversion
        to.hasSuspendConversion = from.hasSuspendConversion
        to.hasVarargConversion = from.hasVarargConversion
        to.isRestrictedSuspension = from.isRestrictedSuspension
    }

    private fun copyBirRichPropertyReferenceImpl(from: BirRichPropertyReferenceImpl, to: BirRichPropertyReferenceImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._reflectionTargetSymbol?.let { to.reflectionTargetSymbol = ref(it) }
        for (i in 0 until from._boundValues.rawSize) to._boundValues.add(copyChild(from._boundValues.rawAt(i)) as BirExpression)
        to.origin = from.origin
        from._getterFunction?.let { to.getterFunction = copyChild(it as BirElementBase) as BirSimpleFunction }
        from._setterFunction?.let { to.setterFunction = copyChild(it as BirElementBase) as BirSimpleFunction }
    }

    private fun copyBirClassReferenceImpl(from: BirClassReferenceImpl, to: BirClassReferenceImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
        to.classType = remapType(from.classType)
    }

    private fun copyBirConstImpl(from: BirConstImpl, to: BirConstImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.kind = from.kind
        to.value = from.value
    }

    private fun copyBirConstantPrimitiveImpl(from: BirConstantPrimitiveImpl, to: BirConstantPrimitiveImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._value?.let { to.value = copyChild(it as BirElementBase) as BirConst }
    }

    private fun copyBirConstantObjectImpl(from: BirConstantObjectImpl, to: BirConstantObjectImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._constructor?.let { to.constructor = ref(it) }
        for (i in 0 until from._valueArguments.rawSize) to._valueArguments.add(copyChild(from._valueArguments.rawAt(i)) as BirConstantValue)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(remapType(value)) }
    }

    private fun copyBirConstantArrayImpl(from: BirConstantArrayImpl, to: BirConstantArrayImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        for (i in 0 until from._elements.rawSize) to._elements.add(copyChild(from._elements.rawAt(i)) as BirConstantValue)
    }

    private fun copyBirDelegatingConstructorCallImpl(from: BirDelegatingConstructorCallImpl, to: BirDelegatingConstructorCallImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        from._symbol?.let { to.symbol = ref(it) }
    }

    private fun copyBirDynamicOperatorExpressionImpl(from: BirDynamicOperatorExpressionImpl, to: BirDynamicOperatorExpressionImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.operator = from.operator
        from._receiver?.let { to.receiver = copyChild(it as BirElementBase) as BirExpression }
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression)
    }

    private fun copyBirDynamicMemberExpressionImpl(from: BirDynamicMemberExpressionImpl, to: BirDynamicMemberExpressionImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.memberName = from.memberName
        from._receiver?.let { to.receiver = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirEnumConstructorCallImpl(from: BirEnumConstructorCallImpl, to: BirEnumConstructorCallImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression?)
        from._typeArguments?.let { for (value in it) to.typeArguments.add(value?.let { type -> remapType(type) }) }
        from._symbol?.let { to.symbol = ref(it) }
    }

    private fun copyBirErrorExpressionImpl(from: BirErrorExpressionImpl, to: BirErrorExpressionImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.description = from.description
    }

    private fun copyBirErrorCallExpressionImpl(from: BirErrorCallExpressionImpl, to: BirErrorCallExpressionImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.description = from.description
        from._explicitReceiver?.let { to.explicitReceiver = copyChild(it as BirElementBase) as BirExpression }
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression)
    }

    private fun copyBirGetFieldImpl(from: BirGetFieldImpl, to: BirGetFieldImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
        from._superQualifierSymbol?.let { to.superQualifierSymbol = ref(it) }
        from._receiver?.let { to.receiver = copyChild(it as BirElementBase) as BirExpression }
        to.origin = from.origin
    }

    private fun copyBirSetFieldImpl(from: BirSetFieldImpl, to: BirSetFieldImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
        from._superQualifierSymbol?.let { to.superQualifierSymbol = ref(it) }
        from._receiver?.let { to.receiver = copyChild(it as BirElementBase) as BirExpression }
        to.origin = from.origin
        from._value?.let { to.value = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirFunctionExpressionImpl(from: BirFunctionExpressionImpl, to: BirFunctionExpressionImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        from._function?.let { to.function = copyChild(it as BirElementBase) as BirSimpleFunction }
    }

    private fun copyBirGetClassImpl(from: BirGetClassImpl, to: BirGetClassImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._argument?.let { to.argument = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirInstanceInitializerCallImpl(from: BirInstanceInitializerCallImpl, to: BirInstanceInitializerCallImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._classSymbol?.let { to.classSymbol = ref(it) }
    }

    private fun copyBirWhileLoopImpl(from: BirWhileLoopImpl, to: BirWhileLoopImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        from._condition?.let { to.condition = copyChild(it as BirElementBase) as BirExpression }
        to.label = from.label
        from._body?.let { to.body = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirDoWhileLoopImpl(from: BirDoWhileLoopImpl, to: BirDoWhileLoopImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        from._condition?.let { to.condition = copyChild(it as BirElementBase) as BirExpression }
        to.label = from.label
        from._body?.let { to.body = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirReturnImpl(from: BirReturnImpl, to: BirReturnImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._value?.let { to.value = copyChild(it as BirElementBase) as BirExpression }
        from._returnTargetSymbol?.let { to.returnTargetSymbol = ref(it) }
    }

    private fun copyBirStringConcatenationImpl(from: BirStringConcatenationImpl, to: BirStringConcatenationImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        for (i in 0 until from._arguments.rawSize) to._arguments.add(copyChild(from._arguments.rawAt(i)) as BirExpression)
    }

    private fun copyBirSuspensionPointImpl(from: BirSuspensionPointImpl, to: BirSuspensionPointImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._suspensionPointIdParameter?.let { to.suspensionPointIdParameter = copyChild(it as BirElementBase) as BirVariable }
        from._result?.let { to.result = copyChild(it as BirElementBase) as BirExpression }
        from._resumeResult?.let { to.resumeResult = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirSuspendableExpressionImpl(from: BirSuspendableExpressionImpl, to: BirSuspendableExpressionImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._suspensionPointId?.let { to.suspensionPointId = copyChild(it as BirElementBase) as BirExpression }
        from._result?.let { to.result = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirThrowImpl(from: BirThrowImpl, to: BirThrowImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._value?.let { to.value = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirTryImpl(from: BirTryImpl, to: BirTryImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._tryResult?.let { to.tryResult = copyChild(it as BirElementBase) as BirExpression }
        for (i in 0 until from._catches.rawSize) to._catches.add(copyChild(from._catches.rawAt(i)) as BirCatch)
        from._finallyExpression?.let { to.finallyExpression = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirCatchImpl(from: BirCatchImpl, to: BirCatchImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        from._catchParameter?.let { to.catchParameter = copyChild(it as BirElementBase) as BirVariable }
        from._result?.let { to.result = copyChild(it as BirElementBase) as BirExpression }
        to.origin = from.origin
    }

    private fun copyBirTypeOperatorCallImpl(from: BirTypeOperatorCallImpl, to: BirTypeOperatorCallImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.operator = from.operator
        from._argument?.let { to.argument = copyChild(it as BirElementBase) as BirExpression }
        to.typeOperand = remapType(from.typeOperand)
    }

    private fun copyBirGetValueImpl(from: BirGetValueImpl, to: BirGetValueImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
        to.origin = from.origin
    }

    private fun copyBirSetValueImpl(from: BirSetValueImpl, to: BirSetValueImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        from._symbol?.let { to.symbol = ref(it) }
        to.origin = from.origin
        from._value?.let { to.value = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirVarargImpl(from: BirVarargImpl, to: BirVarargImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.varargElementType = remapType(from.varargElementType)
        for (i in 0 until from._elements.rawSize) to._elements.add(copyChild(from._elements.rawAt(i)) as BirVarargElement)
    }

    private fun copyBirSpreadElementImpl(from: BirSpreadElementImpl, to: BirSpreadElementImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        from._expression?.let { to.expression = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirWhenImpl(from: BirWhenImpl, to: BirWhenImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        to.type = remapType(from.type)
        to.origin = from.origin
        for (i in 0 until from._branches.rawSize) to._branches.add(copyChild(from._branches.rawAt(i)) as BirBranch)
    }

    private fun copyBirBranchImpl(from: BirBranchImpl, to: BirBranchImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        from._condition?.let { to.condition = copyChild(it as BirElementBase) as BirExpression }
        from._result?.let { to.result = copyChild(it as BirElementBase) as BirExpression }
    }

    private fun copyBirElseBranchImpl(from: BirElseBranchImpl, to: BirElseBranchImpl) {
        to.initOffsets(from.startOffset, from.endOffset)
        from._condition?.let { to.condition = copyChild(it as BirElementBase) as BirExpression }
        from._result?.let { to.result = copyChild(it as BirElementBase) as BirExpression }
    }

}
