/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.serialization

import org.jetbrains.kotlin.backend.common.serialization.encodings.BinarySymbolData
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.symbols.IrFileSymbol
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrAnonymousInitializerSymbolImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrLocalDelegatedPropertySymbolImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrReturnableBlockSymbolImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrValueParameterSymbolImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrVariableSymbolImpl
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.ReferenceSymbolTable
import org.jetbrains.kotlin.ir.util.canBeReferencedFromOtherFiles

class IrSymbolDeserializer(
    private val symbolTable: ReferenceSymbolTable,
    private val libraryFile: IrLibraryFile,
    private val fileSymbol: IrFileSymbol,
    irInterner: IrInterningService,
    private val deserializedSymbolPostProcessor: (IrSymbol, IdSignature, IrFileSymbol) -> IrSymbol = { s, _, _ -> s },
    fileSignature: IdSignature.FileSignature = IdSignature.FileSignature(fileSymbol),
    private val deserializePublicSymbolWithOwnerInUnknownFile: (SignatureAndKind) -> IrSymbol
) {
    /** The deserialized symbols of declarations belonging only to the current file, [libraryFile]. */
    val deserializedSymbolsWithOwnersInCurrentFile: Map<SignatureAndKind, IrSymbol>
        field = hashMapOf()

    val symbolCache: Map<BinarySymbolData, IrSymbol>
        field = HashMap<BinarySymbolData, IrSymbol>()

    /** Deserializes a symbol known to belong to the current file, [libraryFile]. */
    fun deserializeSymbolWithOwnerInCurrentFile(signatureAndKind: SignatureAndKind): IrSymbol {
        return deserializedSymbolsWithOwnersInCurrentFile.getOrPut(signatureAndKind) {
            referenceDeserializedSymbol(signatureAndKind)
        }
    }

    /**
     * This function helps [IrDeclarationDeserializer] to deserialize symbols of deserialized declarations.
     * So, it is always called for the symbols belonging to the current file, [libraryFile].
     */
    fun deserializeSymbolToDeclareInCurrentFile(code: Long): Pair<IrSymbol, IdSignature> {
        val symbolData = parseSymbolData(code)
        val signature = deserializeIdSignature(symbolData.signatureId)
        val symbol = deserializeSymbolWithOwnerInCurrentFile(signature and symbolData.kind)

        symbolCache[symbolData] = symbol

        return symbol to signature
    }

    /**
     * Deserializes a symbol that may belong to the current file (typically that's a symbol of a declaration being deserialized right now),
     * or belongs to another file (e.g., a symbol in a [IrMemberAccessExpression] being deserialized right now).
     */
    fun deserializeSymbolWithOwnerMaybeInOtherFile(code: Long): IrSymbol {
        val symbolData = parseSymbolData(code)
        return symbolCache.getOrPut(symbolData) {
            val signature = deserializeIdSignature(symbolData.signatureId)
            deserializeSymbolWithOwnerMaybeInOtherFile(signature and symbolData.kind)
        }
    }

    private fun deserializeSymbolWithOwnerMaybeInOtherFile(signatureAndKind: SignatureAndKind): IrSymbol {
        return if (signatureAndKind.signature.canBeReferencedFromOtherFiles) {
            deserializePublicSymbolWithOwnerInUnknownFile(signatureAndKind)
        } else {
            deserializedSymbolsWithOwnersInCurrentFile.getOrPut(signatureAndKind) {
                referenceDeserializedSymbol(signatureAndKind)
            }
        }
    }

    private fun referenceDeserializedSymbol(signatureAndKind: SignatureAndKind): IrSymbol {
        val referencedSymbol = referenceDeserializedSymbol(symbolTable, signatureAndKind, fileSymbol)
        val postProcessedSymbol = deserializedSymbolPostProcessor(referencedSymbol, signatureAndKind.signature, fileSymbol)
        return postProcessedSymbol
    }

    fun parseSymbolData(code: Long): BinarySymbolData = BinarySymbolData.decode(code)

    val signatureDeserializer = IdSignatureDeserializer(libraryFile, fileSignature, irInterner)

    fun deserializeIdSignature(index: Int): IdSignature {
        return signatureDeserializer.deserializeIdSignature(index)
    }
}

fun referenceDeserializedSymbol(
    symbolTable: ReferenceSymbolTable,
    signatureAndKind: SignatureAndKind,
    fileSymbol: IrFileSymbol? = null,
): IrSymbol = with(symbolTable) {
    when (signatureAndKind.kind) {
        ANONYMOUS_INIT_SYMBOL -> IrAnonymousInitializerSymbolImpl()
        CLASS_SYMBOL -> referenceClass(signatureAndKind.signature)
        CONSTRUCTOR_SYMBOL -> referenceConstructor(signatureAndKind.signature)
        TYPE_PARAMETER_SYMBOL -> referenceTypeParameter(signatureAndKind.signature)
        ENUM_ENTRY_SYMBOL -> referenceEnumEntry(signatureAndKind.signature)
        STANDALONE_FIELD_SYMBOL -> referenceField(signatureAndKind.signature)
        FIELD_SYMBOL -> referenceField(signatureAndKind.signature)
        FUNCTION_SYMBOL -> referenceSimpleFunction(signatureAndKind.signature)
        TYPEALIAS_SYMBOL -> referenceTypeAlias(signatureAndKind.signature)
        PROPERTY_SYMBOL -> referenceProperty(signatureAndKind.signature)
        VARIABLE_SYMBOL -> IrVariableSymbolImpl()
        VALUE_PARAMETER_SYMBOL -> IrValueParameterSymbolImpl()
        RECEIVER_PARAMETER_SYMBOL -> IrValueParameterSymbolImpl()
        LOCAL_DELEGATED_PROPERTY_SYMBOL -> IrLocalDelegatedPropertySymbolImpl()
        RETURNABLE_BLOCK_SYMBOL -> IrReturnableBlockSymbolImpl()
        FILE_SYMBOL -> fileSymbol ?: error("File symbol is not provided")
    }
}

