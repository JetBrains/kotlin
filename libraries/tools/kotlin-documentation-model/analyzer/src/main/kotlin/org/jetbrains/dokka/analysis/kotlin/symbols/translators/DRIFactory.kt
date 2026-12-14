/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.translators

import com.intellij.psi.PsiMethod
import org.jetbrains.dokka.ExperimentalDokkaApi
import org.jetbrains.dokka.analysis.kotlin.symbols.translators.getDRIFromFunction
import org.jetbrains.dokka.analysis.kotlin.symbols.translators.getDRIFromVariable
import org.jetbrains.dokka.links.*
import org.jetbrains.kotlin.analysis.api.KaExperimentalApi
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaNamedSymbol
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import kotlin.NotImplementedError

internal fun ClassId.createDRI(): DRI = DRI(
    packageName = this.packageFqName.asString(), classNames = this.relativeClassName.asString()
)

private fun CallableId.createDRI(
    receiver: TypeReference?,
    params: List<TypeReference>,
    contextParams: List<TypeReference>,
    isProperty: Boolean,
    isCompanion: Boolean
): DRI = DRI(
    packageName = this.packageName.asString(),
    classNames = this.className?.asString(),
    callable = Callable(
        this.callableName.asString(),
        params = params,
        receiver = receiver,
        contextParameters = contextParams,
        isProperty = isProperty,
        isCompanion = isCompanion
    )
)

internal fun getDRIFromClassType(classType: KaClassType): DRI =
    classType.classId.createDRI()

// because of compatibility with Dokka K1, DRI of entry is kept as non-callable
internal fun getDRIFromEnumEntry(symbol: KaEnumEntrySymbol): DRI {
    val callableId = symbol.callableId ?: throw IllegalStateException("Can not get callable Id due to it is local")
    return DRI(
        packageName = callableId.packageName.asString(),
        classNames = callableId.className?.asString() + "." + callableId.callableName.asString(),
    ).withEnumEntryExtra()
}


@OptIn(KaExperimentalApi::class) // due to `typeParameters`
context(_: KaSession)
internal fun getDRIFromTypeParameter(symbol: KaTypeParameterSymbol): DRI {
    val containingSymbol = symbol.containingSymbol
            ?: throw IllegalStateException("Containing symbol is null for type parameter")
    val typeParameters = (containingSymbol as KaDeclarationSymbol).typeParameters
    val index = typeParameters.indexOfFirst { symbol.name == it.name }
    return getDRIFromSymbol(containingSymbol).copy(target = PointingToGenericParameters(index))
}

context(_: KaSession)
internal fun getDRIFromConstructor(symbol: KaConstructorSymbol): DRI {
    val containingClassId =
        symbol.containingClassId ?: throw IllegalStateException("Can not get class Id due to it is local")
    return containingClassId.createDRI().copy(
        callable = Callable(
            name = containingClassId.shortClassName.asString(),
            params = symbol.valueParameters.map { getTypeReferenceFrom(it.returnType, isVararg = it.isVararg) }
        )
    )
}

context(_: KaSession)
internal fun getDRIFromVariable(symbol: KaVariableSymbol): DRI {
    val callableId = symbol.callableId ?: throw IllegalStateException("Can not get callable Id due to it is local")
    val receiver = symbol.receiverType?.let { getTypeReferenceFrom(it) }
    val contextParams = @OptIn(KaExperimentalApi::class) symbol.contextParameters.map { getTypeReferenceFrom(it.returnType) }
    return callableId.createDRI(receiver, emptyList(), contextParams, true, @OptIn(KaExperimentalApi::class) symbol.isCompanion)
}


context(_: KaSession)
internal fun getDRIFromFunction(symbol: KaFunctionSymbol): DRI {
    val psi = symbol.psi
    val params =
        if (psi is PsiMethod) psi.parameterList.parameters.map { param -> JavaClassReference(param.type.canonicalText) }
        else symbol.valueParameters.map { getTypeReferenceFrom(it.returnType, isVararg = it.isVararg) }

    val contextParams =
        @OptIn(KaExperimentalApi::class) symbol.contextParameters.map { getTypeReferenceFrom(it.returnType) }
    val receiver = symbol.receiverType?.let {
        getTypeReferenceFrom(it)
    }
    return symbol.callableId?.createDRI(receiver, params, contextParams, false, @OptIn(KaExperimentalApi::class) symbol.isCompanion) ?: getDRIFromLocalFunction(symbol)
}

internal fun getDRIFromClassLike(symbol: KaClassLikeSymbol): DRI =
    symbol.classId?.createDRI() ?: throw IllegalStateException("Can not get class Id due to it is local")

internal fun getDRIFromPackage(fqName: FqName): DRI =
    DRI(packageName = fqName.asString())

context(_: KaSession)
internal fun getDRIFromValueParameter(symbol: KaValueParameterSymbol): DRI {
    val function = (symbol.containingSymbol as? KaFunctionSymbol)
        ?: throw IllegalStateException("Containing symbol is null for value parameter")
    val index = function.valueParameters.indexOfFirst { it.name == symbol.name }
    val funDRI = getDRIFromFunction(function)
    return funDRI.copy(target = PointingToCallableParameters(index))
}

@OptIn(KaExperimentalApi::class)
context(_: KaSession)
internal fun getDRIFromContextParameter(symbol: KaContextParameterSymbol): DRI {
    val callable = (symbol.containingSymbol as? KaCallableSymbol)
        ?: throw IllegalStateException("Containing symbol is null for context parameter")
    val index = callable.contextParameters.indexOfFirst { it.name == symbol.name }
    val callableDri = when(callable) {
        is KaVariableSymbol -> getDRIFromVariable(callable)
        is KaFunctionSymbol -> getDRIFromFunction(callable)
    }
    return callableDri.copy(target = @OptIn(ExperimentalDokkaApi::class) PointingToContextParameters(index))
}

/**
 * @return [DRI] to receiver type
 */
context(_: KaSession)
internal fun getDRIFromReceiverParameter(receiverParameterSymbol: KaReceiverParameterSymbol): DRI =
    getDRIFromReceiverType(receiverParameterSymbol.returnType)

context(_: KaSession)
private fun getDRIFromReceiverType(type: KaType): DRI {
    return when (type) {
        is KaClassType -> getDRIFromClassType(type)
        is KaTypeParameterType -> getDRIFromTypeParameter(type.symbol)
        is KaDefinitelyNotNullType -> getDRIFromReceiverType(type.original)
        is KaErrorType -> DRI(packageName = "", classNames = "$ERROR_CLASS_NAME $type")
        is KaDynamicType -> DRI(packageName = "", classNames = "$ERROR_CLASS_NAME $type") // prohibited by a compiler, but it's a possible input

        is KaCapturedType -> throw IllegalStateException("Unexpected non-denotable type while creating DRI $type")
        is KaFlexibleType -> throw IllegalStateException("Unexpected non-denotable type while creating DRI $type")
        is KaIntersectionType -> throw IllegalStateException("Unexpected non-denotable type while creating DRI $type")
        else -> throw IllegalStateException("Unexpected type while creating DRI $type")
    }
}

@Suppress("DEPRECATION")
context(_: KaSession)
internal fun getDRIFromSymbol(symbol: KaSymbol): DRI =
    when (symbol) {
        is KaDeclarationSymbol -> @OptIn(KaExperimentalApi::class) when (symbol) {
            is KaAnonymousFunctionSymbol -> throw NotImplementedError()
            is KaConstructorSymbol -> getDRIFromConstructor(symbol)
            is KaNamedFunctionSymbol -> getDRIFromFunction(symbol)
            is KaPropertyGetterSymbol -> getDRIFromFunction(symbol)
            is KaPropertySetterSymbol -> getDRIFromFunction(symbol)
            is KaSamConstructorSymbol -> throw NotImplementedError()
            is KaBackingFieldSymbol -> throw NotImplementedError()
            is KaEnumEntrySymbol -> getDRIFromEnumEntry(symbol)
            is KaJavaFieldSymbol -> getDRIFromVariable(symbol)
            is KaLocalVariableSymbol -> throw NotImplementedError()
            is KaContextParameterSymbol -> getDRIFromContextParameter(symbol)
            is KaReceiverParameterSymbol -> getDRIFromReceiverParameter(symbol)
            is KaValueParameterSymbol -> getDRIFromValueParameter(symbol)
            is KaKotlinPropertySymbol -> getDRIFromVariable(symbol)
            is KaSyntheticJavaPropertySymbol -> getDRIFromVariable(symbol)
            is KaClassInitializerSymbol -> throw NotImplementedError()
            is KaAnonymousObjectSymbol -> throw NotImplementedError()
            is KaNamedClassSymbol -> getDRIFromClassLike(symbol)
            is KaTypeAliasSymbol -> getDRIFromClassLike(symbol)
            is KaTypeParameterSymbol -> getDRIFromTypeParameter(symbol)
            is KaDestructuringDeclarationSymbol -> throw NotImplementedError()
            is KaScriptSymbol -> throw NotImplementedError()
        }
        is KaPackageSymbol -> getDRIFromPackage(symbol.fqName)
        else -> throw IllegalStateException("Unknown symbol while creating DRI $symbol")
    }

context(_: KaSession)
private fun getDRIFromNonCallablePossibleLocalSymbol(symbol: KaSymbol): DRI {
    if (symbol.location == KaSymbolLocation.LOCAL) {
        return symbol.containingSymbol?.let { getDRIFromNonCallablePossibleLocalSymbol(it) }
            ?: throw IllegalStateException("Can't get containing symbol for local symbol")
    }
    return getDRIFromSymbol(symbol)
}

/**
 * Currently, it's used only for functions from enum entry,
 * For its members: `memberSymbol.callableIdIfNonLocal=null`
 */
context(_: KaSession)
private fun getDRIFromLocalFunction(symbol: KaFunctionSymbol): DRI {
    /**
     * A function is inside local object
     */
    val containingSymbolDRI = symbol.containingSymbol?.let { getDRIFromNonCallablePossibleLocalSymbol(it) }
        ?: throw IllegalStateException("Can't get containing symbol for local function")
    return containingSymbolDRI.copy(
        callable = Callable(
            (symbol as? KaNamedSymbol)?.name?.asString() ?: "",
            params = symbol.valueParameters.map { getTypeReferenceFrom(it.returnType, isVararg = it.isVararg) },
            receiver = symbol.receiverType?.let {
                getTypeReferenceFrom(it)
            }
        )
    )
}

// ----------- DRI => compiler identifiers ----------------------------------------------------------------------------
internal fun getClassIdFromDRI(dri: DRI) = ClassId(
    FqName(dri.packageName ?: ""),
    FqName(dri.classNames ?: throw IllegalStateException("DRI must have `classNames` to get ClassID")),
    false
)
