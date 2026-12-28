/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.backend.utils

import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.backend.Fir2IrComponents
import org.jetbrains.kotlin.fir.backend.Fir2IrConversionScope
import org.jetbrains.kotlin.fir.backend.toIrType
import org.jetbrains.kotlin.fir.builder.buildPackageDirective
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.FirFileBuilder
import org.jetbrains.kotlin.fir.declarations.builder.buildFile
import org.jetbrains.kotlin.fir.declarations.utils.isExpect
import org.jetbrains.kotlin.fir.resolve.providers.impl.syntheticFunctionInterfacesSymbolProvider
import org.jetbrains.kotlin.fir.symbols.impl.FirFileSymbol
import org.jetbrains.kotlin.fir.symbols.lazyResolveToPhase
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueClassKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrElseBranch
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrValueParameterSymbolImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.name.*

context(c: Fir2IrComponents)
internal fun IrDeclarationParent.declareThisReceiverParameter(
    thisType: IrType,
    thisOrigin: IrDeclarationOrigin,
    kind: IrParameterKind,
    startOffset: Int = this.startOffset,
    endOffset: Int = this.endOffset,
    name: Name = SpecialNames.THIS,
    explicitReceiver: FirReceiverParameter? = null,
    isAssignable: Boolean = false
): IrValueParameter {
    return IrFactoryImpl.createValueParameter(
        startOffset = startOffset,
        endOffset = endOffset,
        origin = thisOrigin,
        kind = kind,
        name = name,
        type = thisType,
        isAssignable = isAssignable,
        symbol = IrValueParameterSymbolImpl(),
        varargElementType = null,
        isCrossinline = false,
        isNoinline = false,
        isHidden = false,
    ).apply {
        this.parent = this@declareThisReceiverParameter
        explicitReceiver?.let { c.annotationGenerator.generate(this, it) }
    }
}

context(c: Fir2IrComponents)
internal fun IrClass.setThisReceiver(typeParameters: List<FirTypeParameterRef>) {
    val typeArguments = typeParameters.map {
        val typeParameter = c.classifierStorage.getIrTypeParameterSymbol(it.symbol, ConversionTypeOrigin.DEFAULT)
        IrSimpleTypeImpl(typeParameter, hasQuestionMark = false, emptyList(), emptyList())
    }
    thisReceiver = declareThisReceiverParameter(
        kind = IrParameterKind.DispatchReceiver,
        thisType = IrSimpleTypeImpl(symbol, false, typeArguments, emptyList()),
        thisOrigin = IrDeclarationOrigin.INSTANCE_RECEIVER
    )
}

fun Fir2IrComponents.createSafeCallConstruction(
    receiverVariable: IrVariable,
    receiverVariableSymbol: IrValueSymbol,
    expressionOnNotNull: IrExpression,
): IrExpression {
    val startOffset = expressionOnNotNull.startOffset
    val endOffset = expressionOnNotNull.endOffset

    val resultType = expressionOnNotNull.type.makeNullable()
    return IrBlockImpl(startOffset, endOffset, resultType, IrStatementOrigin.SAFE_CALL).apply {
        statements += receiverVariable
        statements += createWhenForSafeFall(resultType, receiverVariableSymbol, expressionOnNotNull)
    }
}

fun Fir2IrComponents.createWhenForSafeFall(
    resultType: IrType,
    receiverVariableSymbol: IrValueSymbol,
    expressionOnNotNull: IrExpression,
): IrWhenImpl {
    val startOffset = expressionOnNotNull.startOffset
    val endOffset = expressionOnNotNull.endOffset

    return IrWhenImpl(startOffset, endOffset, resultType).apply {
        val condition = IrCallImplWithShape(
            startOffset, endOffset, builtins.booleanType,
            builtins.eqeqSymbol,
            valueArgumentsCount = 2,
            typeArgumentsCount = 0,
            contextParameterCount = 0,
            hasDispatchReceiver = false,
            hasExtensionReceiver = false,
            origin = IrStatementOrigin.EQEQ
        ).apply {
            arguments[0] = IrGetValueImpl(startOffset, endOffset, receiverVariableSymbol)
            arguments[1] = IrConstImpl.constNull(startOffset, endOffset, builtins.nothingNType)
        }
        branches += IrBranchImpl(
            condition, IrConstImpl.constNull(startOffset, endOffset, builtins.nothingNType)
        )
        branches += IrElseBranchImpl(
            IrConstImpl.boolean(startOffset, endOffset, builtins.booleanType, true),
            expressionOnNotNull
        )
    }
}


fun Fir2IrComponents.createErrorSafeCallConstruction(
    receiverVariable: IrVariable,
    receiverVariableSymbol: IrValueSymbol,
    expressionOnNotError: IrExpression,
    resultType: IrType,
): IrExpression {
    val startOffset = expressionOnNotError.startOffset
    val endOffset = expressionOnNotError.endOffset

    return IrBlockImpl(startOffset, endOffset, resultType, ERROR_SAFE_CALL).apply {
        statements += receiverVariable

        val startOffset = expressionOnNotError.startOffset
        val endOffset = expressionOnNotError.endOffset

        statements += IrWhenImpl(startOffset, endOffset, resultType).apply {
            val condition = IrTypeOperatorCallImpl(
                startOffset, endOffset, builtins.booleanType,
                INSTANCEOF,
                StandardTypes.RichError.toIrType(),
                IrGetValueImpl(startOffset, endOffset, receiverVariableSymbol)
            )
            branches += IrBranchImpl(
                condition, IrGetValueImpl(startOffset, endOffset, receiverVariableSymbol)
            )
            branches += IrElseBranchImpl(
                IrConstImpl.boolean(startOffset, endOffset, builtins.booleanType, true),
                expressionOnNotError
            )
        }
    }
}

fun Fir2IrConversionScope.createTemporaryVariable(
    receiverExpression: IrExpression,
    nameHint: String? = null
): Pair<IrVariable, IrValueSymbol> {
    val receiverVariable = scope().createTemporaryVariable(receiverExpression, nameHint)
    val variableSymbol = receiverVariable.symbol

    return Pair(receiverVariable, variableSymbol)
}

fun Fir2IrConversionScope.createTemporaryVariableForSafeCallConstruction(
    receiverExpression: IrExpression
): Pair<IrVariable, IrValueSymbol> =
    createTemporaryVariable(receiverExpression, "safe_receiver")

/**
 * @param computeRepresentation is called when the representation of an inline class is first accessed.
 *   It isn't needed to tell the kind itself.
 */
internal fun FirRegularClass.irValueClassKind(computeRepresentation: () -> InlineClassRepresentation<IrSimpleType>?): IrValueClassKind {
    val status = symbol.resolvedStatus
    return when {
        !status.isValue -> IrValueClassKind.NonValue
        status.isInline -> IrValueClassKind.Inline(lazy(LazyThreadSafetyMode.PUBLICATION, computeRepresentation))
        else -> IrValueClassKind.Full
    }
}

fun Fir2IrComponents.computeInlineClassRepresentation(klass: FirRegularClass): InlineClassRepresentation<IrSimpleType>? {
    val representation = klass.valueClassRepresentation as? InlineClassRepresentation
    if (representation == null) {
        require(!klass.isInlineClass || klass.isExpect) {
            "Inline class has no representation: ${klass.render()}"
        }
        return null
    }
    /*
     * In debugger annotations on the primary constructor (or parameters/their types in it) of an inline class might be not resolved yet,
     * so it's required to call lazy resolve to resolve them (and so underlying type in the representation).
     */
    klass.primaryConstructorIfAny(session)?.lazyResolveToPhase(FirResolvePhase.ANNOTATION_ARGUMENTS)
    val underlyingType = representation.underlyingType.toIrType() as? IrSimpleType
        ?: error("Inline class underlying type is not a simple type: ${klass.render()}")
    return InlineClassRepresentation(representation.underlyingPropertyName, underlyingType)
}

const val generatedBuiltinsDeclarationsFileName: String = "__GENERATED BUILTINS DECLARATIONS__.kt"

fun FirSession.createFilesWithBuiltinsSyntheticDeclarationsIfNeeded(): List<FirFile> {
    // Check `dependsOnDependencies` to avoid generating duplicated declarations (if HMPP project structure is used)
    if (!languageVersionSettings.getFlag(AnalysisFlags.stdlibCompilation) ||
        !moduleData.isCommon ||
        moduleData.dependsOnDependencies.isNotEmpty()
    ) {
        return emptyList()
    }
    val symbolProvider = syntheticFunctionInterfacesSymbolProvider

    return symbolProvider.generatedClassIds.groupBy { it.packageFqName }.map { [packageFqName, classIds] ->
        createSyntheticFirFileForFir2Ir(
            fileName = generatedBuiltinsDeclarationsFileName,
            packageFqName = packageFqName,
            fileModuleData = moduleData,
            fileOrigin = FirDeclarationOrigin.Synthetic.Builtins,
        ) {
            declarations += classIds.mapNotNull { symbolProvider.getClassLikeSymbolByClassId(it)?.fir }
        }
    }
}

fun createSyntheticFirFileForFir2Ir(
    fileName: String,
    packageFqName: FqName,
    fileModuleData: FirModuleData,
    fileOrigin: FirDeclarationOrigin,
    init: FirFileBuilder.() -> Unit,
): FirFile {
    return buildFile {
        symbol = FirFileSymbol()
        origin = fileOrigin
        moduleData = fileModuleData
        packageDirective = buildPackageDirective {
            this.packageFqName = packageFqName
        }
        name = fileName
        init()
    }
}

fun Fir2IrComponents.constTrue(startOffset: Int, endOffset: Int): IrConst {
    return IrConstImpl.constTrue(startOffset, endOffset, builtins.booleanType)
}

fun Fir2IrComponents.constFalse(startOffset: Int, endOffset: Int): IrConst {
    return IrConstImpl.constFalse(startOffset, endOffset, builtins.booleanType)
}

fun Fir2IrComponents.elseBranch(elseExpr: IrExpression): IrElseBranch {
    val startOffset = elseExpr.startOffset
    val endOffset = elseExpr.endOffset
    return IrElseBranchImpl(startOffset, endOffset, constTrue(startOffset, endOffset), elseExpr)
}
