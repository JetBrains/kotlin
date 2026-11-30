/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UNUSED_PARAMETER")
@file:OptIn(KaUnstableDiagnosticApi::class)

package org.jetbrains.kotlin.analysis.api.fir.diagnostics

import org.jetbrains.kotlin.KtPsiSourceElement
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.analysis.api.fir.KaFirSession
import org.jetbrains.kotlin.analysis.api.fir.KaSymbolByFirBuilder
import org.jetbrains.kotlin.analysis.api.fir.components.toKaDeprecation
import org.jetbrains.kotlin.analysis.api.fir.components.toKaReturnValueStatus
import org.jetbrains.kotlin.analysis.api.fir.components.toKaWhenMissingCase
import org.jetbrains.kotlin.analysis.api.fir.contracts.description.toKaContractInvocationKind
import org.jetbrains.kotlin.analysis.api.fir.symbols.asKaSymbolVisibility
import org.jetbrains.kotlin.analysis.api.fir.types.KaFirFunctionTypeFamily
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedClassSymbol
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.contracts.description.EventOccurrencesRange
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.EffectiveVisibility
import org.jetbrains.kotlin.descriptors.RelationToType
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.diagnostics.WhenMissingCase
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.declarations.FirClass
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirDeprecationInfo
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.FirMemberDeclaration
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.FirTypeParameter
import org.jetbrains.kotlin.fir.declarations.FirValueParameter
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirBackingFieldSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirEnumEntrySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFieldSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirVariableSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeReceiverInfo
import org.jetbrains.kotlin.fir.types.FirTypeRef
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement.Version
import org.jetbrains.kotlin.psi
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.resolve.ForbiddenNamedArgumentsTarget
import org.jetbrains.kotlin.resolve.ReturnValueStatus
import org.jetbrains.kotlin.resolve.multiplatform.ExpectActualMatchingCompatibility
import org.jetbrains.kotlin.resolve.multiplatform.ExpectActualMatchingCompatibility.Mismatch
import org.jetbrains.kotlin.serialization.deserialization.IncompatibleVersionErrorData

/*
 * This file was generated automatically
 * DO NOT MODIFY IT MANUALLY
 */

internal fun convertArgument(argument: Any?, analysisSession: KaFirSession): Any? {
    return convertArgument(argument, analysisSession.firSymbolBuilder)
}

private fun convertArgument(argument: Any?, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return when (argument) {
        null -> null
        is FirRegularClass -> convertArgument(argument, firSymbolBuilder)
        is FirValueParameterSymbol -> convertArgument(argument, firSymbolBuilder)
        is FirEnumEntrySymbol -> convertArgument(argument, firSymbolBuilder)
        is FirRegularClassSymbol -> convertArgument(argument, firSymbolBuilder)
        is FirNamedFunctionSymbol -> convertArgument(argument, firSymbolBuilder)
        is FirPropertySymbol -> convertArgument(argument, firSymbolBuilder)
        is FirBackingFieldSymbol -> convertArgument(argument, firSymbolBuilder)
        is FirFieldSymbol -> convertArgument(argument, firSymbolBuilder)
        is FirVariableSymbol<*> -> convertArgument(argument, firSymbolBuilder)
        is FirTypeParameterSymbol -> convertArgument(argument, firSymbolBuilder)
        is FirCallableSymbol<*> -> convertArgument(argument, firSymbolBuilder)
        is FirClassSymbol<*> -> convertArgument(argument, firSymbolBuilder)
        is FirClassLikeSymbol<*> -> convertArgument(argument, firSymbolBuilder)
        is FirBasedSymbol<*> -> convertArgument(argument, firSymbolBuilder)
        is FirClass -> convertArgument(argument, firSymbolBuilder)
        is FirTypeParameter -> convertArgument(argument, firSymbolBuilder)
        is FirValueParameter -> convertArgument(argument, firSymbolBuilder)
        is FirFunction -> convertArgument(argument, firSymbolBuilder)
        is FirCallableDeclaration -> convertArgument(argument, firSymbolBuilder)
        is FirMemberDeclaration -> convertArgument(argument, firSymbolBuilder)
        is FirDeclaration -> convertArgument(argument, firSymbolBuilder)
        is FirQualifiedAccessExpression -> convertArgument(argument, firSymbolBuilder)
        is FirExpression -> convertArgument(argument, firSymbolBuilder)
        is ConeKotlinType -> convertArgument(argument, firSymbolBuilder)
        is FirTypeRef -> convertArgument(argument, firSymbolBuilder)
        is KtSourceElement -> convertArgument(argument, firSymbolBuilder)
        is WhenMissingCase -> convertArgument(argument, firSymbolBuilder)
        is ConeReceiverInfo -> convertArgument(argument, firSymbolBuilder)
        is Visibility -> convertArgument(argument, firSymbolBuilder)
        is EffectiveVisibility -> convertArgument(argument, firSymbolBuilder)
        is RelationToType -> convertArgument(argument, firSymbolBuilder)
        is ClassKind -> convertArgument(argument, firSymbolBuilder)
        is KotlinTarget -> convertArgument(argument, firSymbolBuilder)
        is FunctionTypeKind -> convertArgument(argument, firSymbolBuilder)
        is EventOccurrencesRange -> convertArgument(argument, firSymbolBuilder)
        is FirDeprecationInfo -> convertArgument(argument, firSymbolBuilder)
        is ReturnValueStatus -> convertArgument(argument, firSymbolBuilder)
        is ForbiddenNamedArgumentsTarget -> convertArgument(argument, firSymbolBuilder)
        is Mismatch -> convertArgument(argument, firSymbolBuilder)
        is ExpectActualMatchingCompatibility -> convertArgument(argument, firSymbolBuilder)
        is IncompatibleVersionErrorData<*> -> convertArgument(argument, firSymbolBuilder)
        is Version -> convertArgument(argument, firSymbolBuilder)
        is FirModuleData -> convertArgument(argument, firSymbolBuilder)
        is Map<*, *> -> convertArgument(argument, firSymbolBuilder)
        is Collection<*> -> convertArgument(argument, firSymbolBuilder)
        is Pair<*, *> -> convertArgument(argument, firSymbolBuilder)
        else -> argument
    }
}

private fun convertArgument(argument: FirRegularClass, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(argument.symbol) as KaNamedClassSymbol
}

private fun convertArgument(argument: FirValueParameterSymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.buildSymbol(argument)
}

private fun convertArgument(argument: FirEnumEntrySymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.buildSymbol(argument)
}

private fun convertArgument(argument: FirRegularClassSymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(argument)
}

private fun convertArgument(argument: FirNamedFunctionSymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.functionBuilder.buildNamedFunctionSymbol(argument)
}

private fun convertArgument(argument: FirPropertySymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.variableBuilder.buildVariableSymbol(argument)
}

private fun convertArgument(argument: FirBackingFieldSymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.variableBuilder.buildVariableSymbol(argument.fir.propertySymbol)
}

private fun convertArgument(argument: FirFieldSymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.variableBuilder.buildVariableSymbol(argument)
}

private fun convertArgument(argument: FirVariableSymbol<*>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.variableBuilder.buildVariableSymbol(argument)
}

private fun convertArgument(argument: FirTypeParameterSymbol, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(argument)
}

private fun convertArgument(argument: FirCallableSymbol<*>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.callableBuilder.buildCallableSymbol(argument)
}

private fun convertArgument(argument: FirClassSymbol<*>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(argument)
}

private fun convertArgument(argument: FirClassLikeSymbol<*>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(argument)
}

private fun convertArgument(argument: FirBasedSymbol<*>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.buildSymbol(argument)
}

private fun convertArgument(argument: FirClass, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.classifierBuilder.buildClassLikeSymbol(argument.symbol)
}

private fun convertArgument(argument: FirTypeParameter, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.classifierBuilder.buildTypeParameterSymbol(argument.symbol)
}

private fun convertArgument(argument: FirValueParameter, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.buildSymbol(argument.symbol)
}

private fun convertArgument(argument: FirFunction, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.buildSymbol(argument)
}

private fun convertArgument(argument: FirCallableDeclaration, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.callableBuilder.buildCallableSymbol(argument.symbol)
}

private fun convertArgument(argument: FirMemberDeclaration, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.buildSymbol(argument as FirDeclaration)
}

private fun convertArgument(argument: FirDeclaration, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.buildSymbol(argument)
}

private fun convertArgument(argument: FirQualifiedAccessExpression, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.source!!.psi as KtExpression
}

private fun convertArgument(argument: FirExpression, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.source!!.psi as KtExpression
}

private fun convertArgument(argument: ConeKotlinType, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.typeBuilder.buildKtType(argument)
}

private fun convertArgument(argument: FirTypeRef, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.typeBuilder.buildKtType(argument)
}

private fun convertArgument(argument: KtSourceElement, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return (argument as KtPsiSourceElement).psi
}

private fun convertArgument(argument: WhenMissingCase, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaWhenMissingCase()
}

private fun convertArgument(argument: ConeReceiverInfo, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return firSymbolBuilder.typeBuilder.buildKtType(argument.type)
}

private fun convertArgument(argument: Visibility, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.asKaSymbolVisibility
}

private fun convertArgument(argument: EffectiveVisibility, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaSymbolVisibility()
}

private fun convertArgument(argument: RelationToType, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaRelationToType()
}

private fun convertArgument(argument: ClassKind, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaClassKind()
}

private fun convertArgument(argument: KotlinTarget, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toClosestKaAnnotationTarget()
}

private fun convertArgument(argument: FunctionTypeKind, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return KaFirFunctionTypeFamily(argument)
}

private fun convertArgument(argument: EventOccurrencesRange, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaContractInvocationKind()
}

private fun convertArgument(argument: FirDeprecationInfo, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaDeprecation()
}

private fun convertArgument(argument: ReturnValueStatus, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaReturnValueStatus()
}

private fun convertArgument(argument: ForbiddenNamedArgumentsTarget, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaForbiddenNamedArgumentsTarget()
}

private fun convertArgument(argument: Mismatch, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaExpectActualMatchingCompatibility()
}

private fun convertArgument(argument: ExpectActualMatchingCompatibility, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaExpectActualMatchingCompatibility()
}

private fun convertArgument(argument: IncompatibleVersionErrorData<*>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaIncompatibleVersionErrorData()
}

private fun convertArgument(argument: Version, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toMavenComparableVersion()
}

private fun convertArgument(argument: FirModuleData, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.toKaModule()
}

private fun convertArgument(argument: Map<*, *>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return argument.mapKeys { [key, _] ->
        convertArgument(key, firSymbolBuilder)
    }.mapValues { [_, value] -> 
        convertArgument(value, firSymbolBuilder)
    }
}

private fun convertArgument(argument: Collection<*>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return buildList {
        for (value in argument) {
            val convertedValue = convertArgument(value, firSymbolBuilder)
            if (value is KotlinTarget && (convertedValue == null || convertedValue in this)) continue
            add(convertedValue)
        }
    }
}

private fun convertArgument(argument: Pair<*, *>, firSymbolBuilder: KaSymbolByFirBuilder): Any? {
    return convertArgument(argument.first, firSymbolBuilder) to convertArgument(argument.second, firSymbolBuilder)
}

