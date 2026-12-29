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
    private val lookupSymbolGlobally: (SignatureAndKind) -> IrSymbol,
    private val enqueueInCurrentFile: (SignatureAndKind) -> Unit = {},
) {
    /** The deserialized symbols of declarations belonging only to the current file, [libraryFile]. */
    val deserializedSymbolsWithOwnersInCurrentFile: Map<SignatureAndKind, IrSymbol>
        field = hashMapOf()

    /**
     * The signatures of the symbols that the current file, [libraryFile], references in other files and modules.
     * A signature gets here when its symbol is resolved through the IR linker and turns out not to belong to the current file.
     */
    val referencedSignaturesWithOwnersInOtherFiles: Set<SignatureAndKind>
        field = hashSetOf()

    /**
     * Returns the symbol of the declaration that has the given [signatureAndKind] and belongs to the current file, [libraryFile].
     * The symbol is created on the first request and remembered in [deserializedSymbolsWithOwnersInCurrentFile].
     *
     * Note: This function does not put the declaration into the deserialization queue. So, it is supposed to be called
     * either while the declaration itself is being deserialized, or by a caller that takes care of the queue on its own.
     */
    internal fun deserializeDeclaredSymbol(signatureAndKind: SignatureAndKind): IrSymbol {
        return deserializedSymbolsWithOwnersInCurrentFile.getOrPut(signatureAndKind) {
            referenceDeserializedSymbol(signatureAndKind)
        }
    }

    /**
     * Deserializes the symbol of a declaration that [IrDeclarationDeserializer] is deserializing right now, and the signature
     * of this declaration. [code] is the symbol as it is written in the declaration, see [BinarySymbolData].
     *
     * Such a declaration always belongs to the current file, [libraryFile]. And it does not need to be put into the deserialization
     * queue, which this function does not do, the same as the overload that accepts [SignatureAndKind].
     */
    internal fun deserializeDeclaredSymbol(code: Long): Pair<IrSymbol, IdSignature> {
        val signatureAndKind = loadSignatureAndKind(code)
        val symbol = deserializeDeclaredSymbol(signatureAndKind)

        return symbol to signatureAndKind.signature
    }

    /**
     * Deserializes a symbol that is referenced from a declaration being deserialized right now, typically from a type or
     * from an expression such as [IrMemberAccessExpression]. [code] is the symbol as it is written at the place of the reference,
     * see [BinarySymbolData].
     *
     * The owner of the symbol may be located in the current file, [libraryFile], as well as in another file or module,
     * and it may be not deserialized yet. So, unlike [deserializeDeclaredSymbol], this function takes care of the deserialization
     * queue, unless the symbol is already known to belong to the current file:
     * - A symbol that can be referenced from other files is looked up with [lookupSymbolGlobally], which is responsible for putting
     *   the owner into the queue of the file it belongs to. If that is not the current file, the signature is remembered in
     *   [referencedSignaturesWithOwnersInOtherFiles].
     * - Any other symbol belongs to the current file. Its top-level declaration is put into the queue with [enqueueInCurrentFile].
     */
    internal fun deserializeReferencedSymbol(code: Long): IrSymbol {
        val signatureAndKind = loadSignatureAndKind(code)

        return if (signatureAndKind.signature.canBeReferencedFromOtherFiles) {
            deserializedSymbolsWithOwnersInCurrentFile[signatureAndKind]?.let { return it }

            val symbol = lookupSymbolGlobally(signatureAndKind)

            if (signatureAndKind !in deserializedSymbolsWithOwnersInCurrentFile) {
                /**
                 * We've looked up the symbol using (symbol deserializer) -> (IR linker) -> (module deserializer) ->
                 * (file deserializer) -> (symbol deserializer) loop, but the returned symbol is not registered in
                 * [deserializedSymbolsWithOwnersInCurrentFile]. Which means it belongs to another file or module.
                 */
                referencedSignaturesWithOwnersInOtherFiles += signatureAndKind
            }

            symbol
        } else {
            deserializedSymbolsWithOwnersInCurrentFile.getOrPut(signatureAndKind) {
                signatureAndKind.topLevelOrNull()?.let(enqueueInCurrentFile)
                referenceDeserializedSymbol(signatureAndKind)
            }
        }
    }

    private fun referenceDeserializedSymbol(signatureAndKind: SignatureAndKind): IrSymbol {
        val referencedSymbol = referenceDeserializedSymbol(symbolTable, signatureAndKind, fileSymbol)
        val postProcessedSymbol = deserializedSymbolPostProcessor(referencedSymbol, signatureAndKind.signature, fileSymbol)
        return postProcessedSymbol
    }

    val signatureDeserializer = IdSignatureDeserializer(libraryFile, IdSignature.FileSignature(fileSymbol), irInterner)

    fun deserializeIdSignature(index: Int): IdSignature {
        return signatureDeserializer.deserializeIdSignature(index)
    }

    private fun loadSignatureAndKind(symbolCode: Long): SignatureAndKind {
        val symbolData = BinarySymbolData.decode(symbolCode)
        val signature = deserializeIdSignature(symbolData.signatureId)
        return signature and symbolData.kind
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

