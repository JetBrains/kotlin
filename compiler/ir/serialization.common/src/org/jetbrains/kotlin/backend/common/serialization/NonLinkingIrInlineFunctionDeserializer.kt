/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.serialization

import org.jetbrains.kotlin.backend.common.serialization.IrDeserializationSettings.DeserializeFunctionBodies
import org.jetbrains.kotlin.backend.common.serialization.encodings.BinarySymbolData
import org.jetbrains.kotlin.backend.common.serialization.signature.PublicIdSignatureComputer
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrFileEntry
import org.jetbrains.kotlin.ir.LineAndColumn
import org.jetbrains.kotlin.ir.SourceRangeInfo
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.declarations.impl.IrFileImpl
import org.jetbrains.kotlin.ir.overrides.isEffectivelyPrivate
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrFileSymbolImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.library.KlibComponentsContainer
import org.jetbrains.kotlin.library.components.KlibIrComponent
import org.jetbrains.kotlin.library.components.inlinableFunctionsIr
import org.jetbrains.kotlin.library.metadata.KlibContainerSourceComponentsProvider
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.protobuf.ExtensionRegistryLite
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled
import org.jetbrains.kotlin.backend.common.serialization.proto.IrFile as ProtoFile

@RequiresOptIn(level = RequiresOptIn.Level.ERROR)
annotation class InternalIrInlineDeserializerAPI

class NonLinkingIrInlineFunctionDeserializer(
    private val irBuiltIns: IrBuiltIns,
    private val signatureComputer: PublicIdSignatureComputer,
    /**
     * Resolves a public [IdSignature] referenced from a deserialized inline function body to a symbol of the compilation that is
     * running, or returns `null` to fall back to the default behavior.
     *
     * By default, such references are left unbound (see [detachedSymbolTable]), on the assumption that the IR is going to be
     * serialized into a KLIB and linked by the consumer of that KLIB. Backends that consume the inlined IR directly can pass a
     * resolver here to get fully linked bodies instead.
     */
    private val symbolResolver: ((IdSignature, BinarySymbolData.SymbolKind) -> IrSymbol?)? = null,
) {
    private val irInterner = IrInterningService()

    /**
     * This is a separate symbol table ("detached") from the symbol table ("main") that is used in IR linker.
     *
     * The goal is to separate the linkage process, which should end with all symbols been bound to the respective declarations,
     * and the process of partial deserialization of inline functions, which should produce some amount of unbound symbols
     * that are not supposed to be linked and therefore should not be tracked in the main symbol table.
     */
    private val detachedSymbolTable = SymbolTable(signaturer = null, irBuiltIns.irFactory)

    private val moduleDeserializers = hashMapOf<KlibComponentsContainer, ModuleDeserializer?>()
    private val modules = hashMapOf<KlibComponentsContainer, IrModuleFragment>()

    fun deserializeInlineFunction(function: IrSimpleFunction): IrSimpleFunction? {
        check(function.isInline) { "Non-inline function: ${function.render()}" }
        check(!function.isFakeOverride) { "Deserialization of fake overrides is not supported: ${function.render()}" }

        if (function.body != null) return null

        check(!function.isEffectivelyPrivate()) { "Deserialization of private inline functions is not supported: ${function.render()}" }

        // We can deserialize only functions from other modules
        if (function.getPackageFragment() !is IrExternalPackageFragment) return null

        val deserializedContainerSource = function.containerSource
        require(deserializedContainerSource is KlibContainerSourceComponentsProvider) {
            error {
                "Cannot deserialize inline function from a non-Kotlin library: ${function.render()}\nFunction source: " +
                        deserializedContainerSource?.let { "${it::class.java}, ${it.presentableString}" }
            }
        }

        val resolvedLibrary = deserializedContainerSource.klibComponentsContainer
        val klibComponent = resolvedLibrary.inlinableFunctionsIr
        val moduleDeserializer = moduleDeserializers.getOrPut(resolvedLibrary) {
            klibComponent?.let { inlinableFunctionsIr ->
                ModuleDeserializer(
                    inlinableFunctionsIr = inlinableFunctionsIr,
                    detachedSymbolTable = detachedSymbolTable,
                    irInterner = irInterner,
                    irFactory = irBuiltIns.irFactory,
                    anyNType = irBuiltIns.anyNType,
                    anyClass = irBuiltIns.anyClass,
                    unitType = irBuiltIns.unitType,
                    nothingType = irBuiltIns.nothingType,
                    symbolResolver = symbolResolver,
                )
            }
        } ?: return null

        val functionSignature: IdSignature = signatureComputer.computeSignature(function)
        // Inside the module deserializer "functionSignature" will be mapped to erased copy of inline function and this copy will be returned.
        val originalFunctionModule = modules.getOrPut(resolvedLibrary) { function.moduleFragment }
        val deserializedFunction: IrSimpleFunction =
            moduleDeserializer.deserializeInlineFunction(functionSignature, function.getPackageFragment(), originalFunctionModule)
                ?: return null
        deserializedFunction.originalOfPreparedInlineFunctionCopy = function
        return deserializedFunction
    }

    class ModuleDeserializer(
        inlinableFunctionsIr: KlibIrComponent,
        detachedSymbolTable: SymbolTable,
        irInterner: IrInterningService,
        irFactory: IrFactory,
        anyNType: IrType,
        unitType: IrType,
        anyClass: IrClassSymbol,
        nothingType: IrType,
        symbolResolver: ((IdSignature, BinarySymbolData.SymbolKind) -> IrSymbol?)? = null,
    ) {
        private data class DeserializationInfo(val index: Int, val deserializer: FileDeserializer)

        /**
         * Deserialize declarations only on demand. Cache top-level declarations to avoid repetitive deserialization
         * if the declaration happens to have multiple inline functions.
         */
        private val reversedSignatureIndex: Map<IdSignature, DeserializationInfo> = buildMap {
            val fileEntryDeserializer = FileEntryDeserializer(irInterner)
            val fileDeserializers = List(inlinableFunctionsIr.irFileCount) {
                val fileReader = IrLibraryFileFromBytes(IrKlibBytesSource(inlinableFunctionsIr, it))
                FileDeserializer(
                    fileReader = fileReader,
                    fileEntryDeserializer = fileEntryDeserializer,
                    irInterner = irInterner,
                    detachedSymbolTable = detachedSymbolTable,
                    irFactory = irFactory,
                    anyNType = anyNType,
                    unitType = unitType,
                    anyClass = anyClass,
                    nothingType = nothingType,
                    symbolResolver = symbolResolver,
                )
            }

            for ((index, deserializer = value) in fileDeserializers.withIndex()) {
                val fileStream = inlinableFunctionsIr.irFile(index).codedInputStream
                val fileProto = ProtoFile.parseFrom(fileStream, ExtensionRegistryLite.getEmptyRegistry())
                for (idSigIndex in fileProto.getSignatureIdsOfTopLevelDeclarations()) {
                    val idSig = deserializer.symbolDeserializer.deserializeIdSignature(idSigIndex)
                    put(idSig, DeserializationInfo(idSigIndex, deserializer))
                }
            }
        }

        private val deserializedFunctionCache = mutableMapOf<IdSignature, IrSimpleFunction?>()

        internal fun deserializeInlineFunction(
            signature: IdSignature,
            originalFunctionPackage: IrPackageFragment,
            originalFunctionModule: IrModuleFragment,
        ): IrSimpleFunction? =
            deserializedFunctionCache.getOrPut(signature) {
                val (index, deserializer) = reversedSignatureIndex[signature] ?: return@getOrPut null
                deserializer.deserializeInlineFunction(index, originalFunctionPackage, originalFunctionModule)
            }

        @InternalIrInlineDeserializerAPI
        fun deserializeAllInlineFunctions(
            originalFunctionPackage: IrPackageFragment,
            originalFunctionModule: IrModuleFragment,
        ): List<IrSimpleFunction> {
            return buildList {
                for ([val signature, val _] in reversedSignatureIndex) {
                    val inlineFunction = deserializeInlineFunction(signature, originalFunctionPackage, originalFunctionModule) ?: continue
                    add(inlineFunction)
                }
            }
        }
    }

    private class FileDeserializer(
        private val fileReader: IrLibraryFile,
        private val fileEntryDeserializer: FileEntryDeserializer,
        private val irInterner: IrInterningService,

        detachedSymbolTable: SymbolTable,
        irFactory: IrFactory,
        anyNType: IrType,
        unitType: IrType,
        anyClass: IrClassSymbol,
        nothingType: IrType,
        symbolResolver: ((IdSignature, BinarySymbolData.SymbolKind) -> IrSymbol?)?,
    ) {
        private val dummyFileSymbol = IrFileImpl(
            fileEntry = object : IrFileEntry {
                override val name: String get() = "<dummy>"
                override val maxOffset: Int get() = shouldNotBeCalled()
                override val lineStartOffsets: IntArray get() = shouldNotBeCalled()
                override val firstRelevantLineIndex: Int get() = shouldNotBeCalled()
                override fun getSourceRangeInfo(beginOffset: Int, endOffset: Int): SourceRangeInfo = shouldNotBeCalled()
                override fun getLineNumber(offset: Int): Int = shouldNotBeCalled()
                override fun getColumnNumber(offset: Int): Int = shouldNotBeCalled()
                override fun getLineAndColumnNumbers(offset: Int): LineAndColumn = shouldNotBeCalled()
            },
            symbol = IrFileSymbolImpl(),
            packageFqName = FqName("<uninitialized>"),
            module = IrErrorModuleFragment
        ).symbol

        val symbolDeserializer = IrSymbolDeserializer(
            detachedSymbolTable,
            fileReader,
            dummyFileSymbol,
            irInterner,
            deserializePublicSymbolWithOwnerInUnknownFile = { signature, symbolKind ->
                symbolResolver?.invoke(signature, symbolKind)
                    ?: referenceDeserializedSymbol(
                        detachedSymbolTable,
                        fileSymbol = null,
                        symbolKind,
                        signature
                    )
            }
        )

        private val declarationDeserializer = IrDeclarationDeserializer(
            unitType = unitType,
            nothingType = nothingType,
            anyClass = anyClass,
            symbolTable = detachedSymbolTable,
            irFactory = irFactory,
            libraryFile = fileReader,
            parent = dummyFileSymbol.owner,
            settings = IrDeserializationSettings(
                deserializeFunctionBodies = DeserializeFunctionBodies.ONLY_INLINE,
                nullableAnyAsAnnotationConstructorCallType = anyNType,
            ),
            symbolDeserializer = symbolDeserializer,
            onDeserializedClass = { _, _ -> },
            needToDeserializeFakeOverrides = { false },
            specialProcessingForMismatchedSymbolKind = null,
            irInterner = irInterner,
            fileEntryDeserializer = fileEntryDeserializer,
        )

        fun deserializeInlineFunction(
            idSigIndex: Int,
            originalFunctionPackage: IrPackageFragment,
            originalFunctionModule: IrModuleFragment,
        ): IrSimpleFunction {
            val functionProto = fileReader.declaration(idSigIndex)

            val fileEntry = fileEntryDeserializer.fileEntry(fileReader, functionProto.irFunction.preparedInlineFunctionFileEntryId)

            val file = IrFileImpl(
                symbol = IrFileSymbolImpl(),
                packageFqName = originalFunctionPackage.packageFqName,
                fileEntry = fileEntry,
                module = originalFunctionModule
            )

            val function = declarationDeserializer.deserializeDeclaration(functionProto, file.startOffset) as IrSimpleFunction
            function.parent = file
            file.declarations += function

            return function
        }
    }
}
