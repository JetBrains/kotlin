/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.serialization

import org.jetbrains.kotlin.backend.common.serialization.encodings.BinarySymbolData
import org.jetbrains.kotlin.backend.common.serialization.proto.FileEntry
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.impl.IrFileImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrFileSymbolImpl
import org.jetbrains.kotlin.ir.types.defaultTypeWithoutArguments
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.canBeReferencedFromOtherFiles
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.library.components.KlibIrComponent
import org.jetbrains.kotlin.library.encodings.WobblyTF8
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.protobuf.ExtensionRegistryLite
import org.jetbrains.kotlin.utils.putToMultiMap
import org.jetbrains.kotlin.backend.common.serialization.proto.FileEntry as ProtoFileEntry
import org.jetbrains.kotlin.backend.common.serialization.proto.IdSignature as ProtoIdSignature
import org.jetbrains.kotlin.backend.common.serialization.proto.IrAnnotation as ProtoAnnotation
import org.jetbrains.kotlin.backend.common.serialization.proto.IrDeclaration as ProtoDeclaration
import org.jetbrains.kotlin.backend.common.serialization.proto.IrExpression as ProtoExpression
import org.jetbrains.kotlin.backend.common.serialization.proto.IrFile as ProtoFile
import org.jetbrains.kotlin.backend.common.serialization.proto.IrStatement as ProtoStatement
import org.jetbrains.kotlin.backend.common.serialization.proto.IrType as ProtoType

class IrFileDeserializer(
    val file: IrFile,
    private val libraryFile: IrLibraryFile,
    fileProto: ProtoFile,
    val symbolDeserializer: IrSymbolDeserializer,
    private val declarationDeserializer: IrDeclarationDeserializer,
) {
    /**
     * All top-level declarations in this file that are available for deserialization:
     * the signature and the kind of the declaration mapped to its ID in the KLIB (see [IrLibraryFile.declaration]).
     */
    val topLevelDeclarationIndex: Map<SignatureAndKind, Int> = buildMap {
        val symbolIds: List<Long> = fileProto.topLevelDeclarationSymbolsList
        if (symbolIds.isNotEmpty()) {
            // Iterate through symbol data [signatureId + kind].
            for (symbolId in symbolIds) {
                val symbolData = BinarySymbolData.decode(symbolId)
                val signature = symbolDeserializer.deserializeIdSignature(symbolData.signatureId)
                this[signature and symbolData.kind] = symbolData.signatureId
            }
        } else {
            // A fallback for old KLIBs: Iterate through signatures, load symbol kinds from Proto messages.
            for (signatureId in fileProto.legacyTopLevelDeclarationSignaturesList) {
                val signature = symbolDeserializer.deserializeIdSignature(signatureId)

                val kind: BinarySymbolData.SymbolKind = when (val declarationKind = libraryFile.declarationKind(signatureId)) {
                    ProtoDeclaration.DeclaratorCase.IR_CLASS -> BinarySymbolData.SymbolKind.CLASS_SYMBOL
                    ProtoDeclaration.DeclaratorCase.IR_FUNCTION -> BinarySymbolData.SymbolKind.FUNCTION_SYMBOL
                    ProtoDeclaration.DeclaratorCase.IR_PROPERTY -> BinarySymbolData.SymbolKind.PROPERTY_SYMBOL
                    ProtoDeclaration.DeclaratorCase.IR_TYPE_ALIAS -> {
                        if (declarationDeserializer.settings.deserializeTypeAliases)
                            BinarySymbolData.SymbolKind.TYPEALIAS_SYMBOL
                        else
                            continue
                    }
                    ProtoDeclaration.DeclaratorCase.IR_FIELD -> {
                        // There are some legacy KLIBs with top-level fields.
                        BinarySymbolData.SymbolKind.FIELD_SYMBOL
                    }
                    else -> error(
                        "Unexpected top-level declaration kind $declarationKind" +
                                " for signature ${signature::class.java.simpleName} ${signature.render()}" +
                                " in file ${file.fileEntry.name} of module ${file.module.name}"
                    )
                }

                this[signature and kind] = signatureId
            }
        }
    }

    /** The cache of [TopLevelCallableIdAndKind] representing a top-level callable and the corresponding signatures */
    private val topLevelCallables: Map<TopLevelCallableIdAndKind, List<IdSignature>> by lazy {
        buildMap<TopLevelCallableIdAndKind, MutableList<IdSignature>> {
            for ([signature, kind] in topLevelDeclarationIndex.keys) {
                // Only `IdSignature.CommonSignature` can denote a top-level declaration visible to other files/modules.
                if (signature !is IdSignature.CommonSignature) continue

                if (kind == BinarySymbolData.SymbolKind.FUNCTION_SYMBOL || kind == BinarySymbolData.SymbolKind.PROPERTY_SYMBOL) {
                    putToMultiMap(TopLevelCallableIdAndKind(signature, kind), signature)
                }
            }
        }
    }

    internal val explicitlyExportedDeclarations: List<SignatureAndKind> = buildList {
        fileProto.explicitlyExportedToCompilerList.forEach { symbolId ->
            val symbolData = BinarySymbolData.decode(symbolId)
            val signature = symbolDeserializer.deserializeIdSignature(symbolData.signatureId)

            val explicitlyExported: SignatureAndKind = signature and symbolData.kind
            val topLevel = explicitlyExported.topLevelOrNull()
                ?: error(
                    "Cannot compute the top-level signature and kind for the explicitly exported declaration " +
                            "$explicitlyExported in file ${file.fileEntry.name} of module ${file.module.name}"
                )

            this += topLevel
        }
    }

    /** Once deserialized this property is set to `null`. */
    private var protoAnnotationsPendingDeserialization: List<ProtoAnnotation>? = fileProto.annotationList

    internal fun deserializeDeclaration(signatureAndKind: SignatureAndKind): IrDeclaration? {
        val proto = loadTopLevelDeclarationProto(signatureAndKind)
        if (proto.declaratorCase == ProtoDeclaration.DeclaratorCase.IR_TYPE_ALIAS && !declarationDeserializer.deserializeTypeAliases)
            return null
        return declarationDeserializer.deserializeDeclaration(proto, file.startOffset).also {
            file.declarations += it
        }
    }

    private fun loadTopLevelDeclarationProto(signatureAndKind: SignatureAndKind): ProtoDeclaration {
        val idSigIndex = topLevelDeclarationIndex[signatureAndKind]
            ?: error(
                "Top-level declaration not found for signature and kind $signatureAndKind" +
                        " in file ${file.fileEntry.name} of module ${file.module.name}"
            )
        return libraryFile.declaration(idSigIndex)
    }

    /**
     * Deserializes file-level annotations for the current [IrFile].
     *
     * The actual deserialization happens just once on the first invocation.
     * The subsequent invocations have no effect.
     *
     * @return If the annotations have been actually deserialized on this invocation.
     */
    fun deserializeFileImplicitDataIfFirstUse(): Boolean {
        protoAnnotationsPendingDeserialization?.let {
            file.annotations += declarationDeserializer.deserializeAnnotations(it, file.startOffset)
            protoAnnotationsPendingDeserialization = null

            return true
        }

        return false
    }

    internal fun collectAllMatchingSignatures(
        topLevelCallableId: TopLevelCallableIdAndKind,
        output: MutableCollection<IdSignature>,
    ) {
        topLevelCallables[topLevelCallableId]?.let { output += it }
    }
}

@OptIn(IrLinkerInternalApi::class)
class FileDeserializationState(
    private val linker: KotlinIrLinker,
    val fileIndex: Int,
    val file: IrFile,
    val fileReader: IrLibraryFileFromBytes,
    fileProto: ProtoFile,
    private val settings: IrDeserializationSettings,
    private val moduleDeserializer: BasicIrModuleDeserializer
) {
    private val symbolDeserializer = IrSymbolDeserializer(
        symbolTable = linker.symbolTable,
        libraryFile = fileReader,
        fileSymbol = file.symbol,
        deserializedSymbolPostProcessor = linker.deserializedSymbolPostProcessor,
        irInterner = linker.irInterner,
        lookupSymbolGlobally = { signatureAndKind ->
            // Dispatch it through IR linker to find the concrete file deserializer, and then deserialize the symbol
            // with the associated symbol deserialized.
            linker.findAndEnqueueSymbolOrUnbound(signatureAndKind)
        },
        enqueueInCurrentFile = { signatureAndKind ->
            // Enqueue just deserialized signature and kind pair to be deserialized.
            deserializationQueue.enqueue(signatureAndKind)
        },
    )

    val declarationDeserializer = IrDeclarationDeserializer(
        linker.unitClass.defaultTypeWithoutArguments,
        linker.nothingClass.defaultTypeWithoutArguments,
        linker.anyClass,
        linker.symbolTable,
        linker.symbolTable.irFactory,
        fileReader,
        file,
        settings,
        symbolDeserializer,
        onDeserializedClass = { clazz, signature ->
            linker.fakeOverrideBuilder.enqueueClass(clazz, signature, moduleDeserializer.compatibilityMode)
        },
        needToDeserializeFakeOverrides = { clazz ->
            !linker.fakeOverrideBuilder.platformSpecificClassFilter.needToConstructFakeOverrides(clazz)
        },
        specialProcessingForMismatchedSymbolKind = { deserializedSymbol, fallbackSymbolKind ->
            val signature = deserializedSymbol.signature?.takeIf { it.isPubliclyVisible }
                ?: error("No public signature for symbol $deserializedSymbol")

            val symbolKind = fallbackSymbolKind
                ?: error("No fallback symbol kind specified for symbol $deserializedSymbol")

            referenceDeserializedSymbol(linker.symbolTable, signature and symbolKind)
        },
        irInterner = linker.irInterner,
        fileEntryDeserializer = linker.fileEntryDeserializer,
    )

    val fileDeserializer = IrFileDeserializer(file, fileReader, fileProto, symbolDeserializer, declarationDeserializer)

    internal val deserializationQueue: IrFileDeserializationQueue = object : IrFileDeserializationQueue(
        parent = moduleDeserializer.deserializationQueue
    ) {
        override fun processFileOnce() {
            if (fileDeserializer.deserializeFileImplicitDataIfFirstUse()) {
                // Schedule the IR file for processing by the PL engine only when the implicit file data
                // is deserialized for the first time.
                linker.partialLinkageSupport.enqueueFile(file)
            }
        }

        override fun deserializeDeclaration(signatureAndKind: SignatureAndKind) {
            if (symbolDeserializer.deserializedSymbolsWithOwnersInCurrentFile[signatureAndKind]?.isBound == true) {
                // Already bound.
                return
            }

            // Perform actual deserialization:
            fileDeserializer.deserializeDeclaration(signatureAndKind)?.let {
                // Enqueue the deserialized declaration to the PL engine for further processing.
                linker.partialLinkageSupport.enqueueDeclaration(it)
            }
        }
    }

    internal fun enqueueDeclarationsToFinalizeInitialization() {
        // Important: Explicitly exported declarations (e.g. top-level initializers) must be deserialized before all other declarations.
        if (settings.eagerlyDeserializeExplicitlyExportedDeclarations) {
            dispatchViaLinkerOrFileLocally(
                signatureAndKinds = fileDeserializer.explicitlyExportedDeclarations,
                linker = linker,
                handleFileLocalSignatureAndKind = deserializationQueue::enqueue,
                handleFile = deserializationQueue::enqueueFile,
            )
        } else {
            deserializationQueue.enqueueDelayed {
                buildList {
                    dispatchViaLinkerOrFileLocally(
                        signatureAndKinds = fileDeserializer.explicitlyExportedDeclarations,
                        linker = linker,
                        handleFileLocalSignatureAndKind = this@buildList::add,
                        handleFile = {},
                    )
                }
            }
        }

        // Schedule deserialization of all top-level declarations in this file.
        if (settings.deserializeAllTopLevelDeclarations) {
            dispatchViaLinkerOrFileLocally(
                signatureAndKinds = fileDeserializer.topLevelDeclarationIndex.keys,
                linker = linker,
                handleFileLocalSignatureAndKind = deserializationQueue::enqueue,
                handleFile = deserializationQueue::enqueueFile,
            )
        }
    }

    companion object {
        /**
         * Schedules the top-level declarations with the given [signatureAndKinds] for deserialization.
         *
         * A declaration that [can be referenced from other files][canBeReferencedFromOtherFiles] is scheduled through
         * [KotlinIrLinker.findAndEnqueueSymbolOrUnbound], the same way as if it were referenced from another file.
         * The linker takes it from the first module that contains the signature, which is not necessarily
         * the module of the current file. So the declaration is not deserialized twice when several modules contain it.
         *
         * A file-local declaration can only be found in the current file, so it is passed to [handleFileLocalSignatureAndKind].
         */
        private fun dispatchViaLinkerOrFileLocally(
            signatureAndKinds: Collection<SignatureAndKind>,
            linker: KotlinIrLinker,
            handleFileLocalSignatureAndKind: (SignatureAndKind) -> Unit,
            handleFile: () -> Unit = {},
        ) {
            for (signatureAndKind in signatureAndKinds) {
                if (signatureAndKind.signature.canBeReferencedFromOtherFiles) {
                    linker.findAndEnqueueSymbolOrUnbound(signatureAndKind)
                } else {
                    handleFileLocalSignatureAndKind(signatureAndKind)
                }
            }

            /**
             * If the file is empty (no declarations), it may still contain file-level annotations that need
             * to be deserialized and processed later in [IrFileDeserializationQueue.processFileOnce]. So, enqueue the file itself.
             */
            handleFile()
        }
    }
}

abstract class IrLibraryFile {
    abstract fun declarationKind(index: Int): ProtoDeclaration.DeclaratorCase?
    abstract fun declaration(index: Int): ProtoDeclaration
    abstract fun type(index: Int): ProtoType
    abstract fun signature(index: Int): ProtoIdSignature
    abstract fun string(index: Int): String
    abstract fun expressionBody(index: Int): ProtoExpression
    abstract fun statementBody(index: Int): ProtoStatement
    abstract fun debugInfo(index: Int): String?
    abstract fun fileEntry(index: Int): ProtoFileEntry?
}

abstract class IrLibraryBytesSource {
    abstract fun irDeclaration(index: Int): ByteArray
    abstract fun type(index: Int): ByteArray
    abstract fun signature(index: Int): ByteArray
    abstract fun string(index: Int): ByteArray
    abstract fun body(index: Int): ByteArray
    abstract fun debugInfo(index: Int): ByteArray?
    abstract fun fileEntry(index: Int): ByteArray?
}

class IrLibraryFileFromBytes(private val bytesSource: IrLibraryBytesSource) : IrLibraryFile() {
    // TODO find a better approach KT-90010
    override fun declarationKind(index: Int): ProtoDeclaration.DeclaratorCase? {
        val input = bytesSource.irDeclaration(index).codedInputStream
        return when (input.readTag()) {
            10 -> ProtoDeclaration.DeclaratorCase.IR_ANONYMOUS_INIT
            18 -> ProtoDeclaration.DeclaratorCase.IR_CLASS
            26 -> ProtoDeclaration.DeclaratorCase.IR_CONSTRUCTOR
            34 -> ProtoDeclaration.DeclaratorCase.IR_ENUM_ENTRY
            42 -> ProtoDeclaration.DeclaratorCase.IR_FIELD
            50 -> ProtoDeclaration.DeclaratorCase.IR_FUNCTION
            58 -> ProtoDeclaration.DeclaratorCase.IR_PROPERTY
            66 -> ProtoDeclaration.DeclaratorCase.IR_TYPE_PARAMETER
            74 -> ProtoDeclaration.DeclaratorCase.IR_VARIABLE
            82 -> ProtoDeclaration.DeclaratorCase.IR_VALUE_PARAMETER
            90 -> ProtoDeclaration.DeclaratorCase.IR_LOCAL_DELEGATED_PROPERTY
            98 -> ProtoDeclaration.DeclaratorCase.IR_TYPE_ALIAS
            else -> null
        }
    }

    override fun declaration(index: Int): ProtoDeclaration =
        ProtoDeclaration.parseFrom(bytesSource.irDeclaration(index).codedInputStream, extensionRegistryLite)

    override fun type(index: Int): ProtoType = ProtoType.parseFrom(bytesSource.type(index).codedInputStream, extensionRegistryLite)

    override fun signature(index: Int): ProtoIdSignature =
        ProtoIdSignature.parseFrom(bytesSource.signature(index).codedInputStream, extensionRegistryLite)

    override fun string(index: Int): String = WobblyTF8.decode(bytesSource.string(index))

    override fun expressionBody(index: Int): ProtoExpression =
        ProtoExpression.parseFrom(bytesSource.body(index).codedInputStream, extensionRegistryLite)

    override fun statementBody(index: Int): ProtoStatement =
        ProtoStatement.parseFrom(bytesSource.body(index).codedInputStream, extensionRegistryLite)

    override fun debugInfo(index: Int): String? = bytesSource.debugInfo(index)?.let { WobblyTF8.decode(it) }
    override fun fileEntry(index: Int): ProtoFileEntry? = bytesSource.fileEntry(index)?.let {
        ProtoFileEntry.parseFrom(it, extensionRegistryLite)
    }

    companion object {
        val extensionRegistryLite: ExtensionRegistryLite = ExtensionRegistryLite.getEmptyRegistry()
    }
}

class IrKlibBytesSource(private val ir: KlibIrComponent, private val fileIndex: Int) : IrLibraryBytesSource() {
    override fun irDeclaration(index: Int): ByteArray = ir.declaration(index, fileIndex)
    override fun type(index: Int): ByteArray = ir.type(index, fileIndex)
    override fun signature(index: Int): ByteArray = ir.signature(index, fileIndex)
    override fun string(index: Int): ByteArray = ir.stringLiteral(index, fileIndex)
    override fun body(index: Int): ByteArray = ir.body(index, fileIndex)
    override fun debugInfo(index: Int): ByteArray? = ir.signatureDebugInfo(index, fileIndex)
    override fun fileEntry(index: Int): ByteArray? = ir.irFileEntry(index, fileIndex)
}

fun IrLibraryFile.deserializeFqName(fqn: List<Int>): String =
    fqn.joinToString(".", transform = ::string)

fun IrLibraryFile.createFile(module: IrModuleFragment, fileProto: ProtoFile, fileEntryDeserializer: FileEntryDeserializer): IrFile {
    val fileEntry = fileEntryDeserializer.fileEntry(this, fileProto)
    val fqName = FqName(deserializeFqName(fileProto.fqNameList))
    val symbol = IrFileSymbolImpl()
    return IrFileImpl(fileEntry, symbol, fqName, module)
}

fun IrLibraryFile.deserializeFileEntryName(fileEntryProto: ProtoFileEntry): String = when {
    fileEntryProto.hasName() -> string(fileEntryProto.name)
    fileEntryProto.hasNameOld() -> fileEntryProto.nameOld
    else -> error("Malformed KLIB: File entry has no name")
}

fun IrLibraryFile.fileEntry(protoFile: ProtoFile): FileEntry =
    if (protoFile.hasFileEntryId())
        fileEntry(protoFile.fileEntryId) ?: error("Invalid KLib: cannot read file entry by its index")
    else {
        require(protoFile.hasFileEntry()) { "Invalid KLib: either fileEntry or fileEntryId must be present" }
        protoFile.fileEntry
    }

fun KlibIrComponent.fileEntry(protoFile: ProtoFile, fileIndex: Int): FileEntry =
    if (protoFile.hasFileEntryId()) {
        val fileEntry = irFileEntry(protoFile.fileEntryId, fileIndex) ?: error("Invalid KLib: cannot read file entry by its index")
        ProtoFileEntry.parseFrom(fileEntry)
    } else {
        require(protoFile.hasFileEntry()) {
            "Invalid KLib: either fileEntry or valid fileEntryId must be present. Valid fileEntryId is a valid index in existing file entries table"
        }
        protoFile.fileEntry
    }

fun ProtoFile.getSignatureIdsOfTopLevelDeclarations(): List<Int> {
    val symbolIds = topLevelDeclarationSymbolsList
    return if (symbolIds.isNotEmpty()) {
        symbolIds.map { symbolId -> BinarySymbolData.decode(symbolId).signatureId }
    } else {
        legacyTopLevelDeclarationSignaturesList
    }
}
