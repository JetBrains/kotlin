/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

/**
 * BIR has no separate symbol objects: every symbol interface is implemented by the declaration it denotes,
 * so a reference such as [BirCall.symbol] points to the declaration directly and [owner] returns the same object.
 */
interface BirSymbol {
    val owner: BirSymbolOwner
}

interface BirPackageFragmentSymbol : BirSymbol {
    override val owner: BirPackageFragment
}

interface BirFileSymbol : BirPackageFragmentSymbol {
    override val owner: BirFile
}

interface BirExternalPackageFragmentSymbol : BirPackageFragmentSymbol {
    override val owner: BirExternalPackageFragment
}

interface BirAnonymousInitializerSymbol : BirSymbol {
    override val owner: BirAnonymousInitializer
}

interface BirEnumEntrySymbol : BirSymbol {
    override val owner: BirEnumEntry
}

interface BirFieldSymbol : BirSymbol {
    override val owner: BirField
}

interface BirClassifierSymbol : BirSymbol

interface BirClassSymbol : BirClassifierSymbol {
    override val owner: BirClass
}

interface BirScriptSymbol : BirClassifierSymbol

interface BirReplSnippetSymbol : BirSymbol

interface BirTypeParameterSymbol : BirClassifierSymbol {
    override val owner: BirTypeParameter
}

interface BirValueSymbol : BirSymbol {
    override val owner: BirValueDeclaration
}

interface BirValueParameterSymbol : BirValueSymbol {
    override val owner: BirValueParameter
}

interface BirVariableSymbol : BirValueSymbol {
    override val owner: BirVariable
}

interface BirReturnTargetSymbol : BirSymbol {
    override val owner: BirReturnTarget
}

interface BirFunctionSymbol : BirReturnTargetSymbol {
    override val owner: BirFunction
}

interface BirConstructorSymbol : BirFunctionSymbol {
    override val owner: BirConstructor
}

interface BirSimpleFunctionSymbol : BirFunctionSymbol {
    override val owner: BirSimpleFunction
}

interface BirReturnableBlockSymbol : BirReturnTargetSymbol {
    override val owner: BirReturnableBlock
}

interface BirDeclarationWithAccessorsSymbol : BirSymbol

interface BirPropertySymbol : BirDeclarationWithAccessorsSymbol {
    override val owner: BirProperty
}

interface BirLocalDelegatedPropertySymbol : BirDeclarationWithAccessorsSymbol {
    override val owner: BirLocalDelegatedProperty
}

interface BirTypeAliasSymbol : BirSymbol {
    override val owner: BirTypeAlias
}
