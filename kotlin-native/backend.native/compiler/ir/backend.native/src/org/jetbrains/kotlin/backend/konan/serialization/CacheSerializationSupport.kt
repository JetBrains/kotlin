/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.serialization

import org.jetbrains.kotlin.backend.common.linkage.issues.checkNoUnboundSymbols
import org.jetbrains.kotlin.ir.util.parents
import org.jetbrains.kotlin.backend.common.serialization.*
import org.jetbrains.kotlin.backend.common.serialization.encodings.BinarySymbolData
import org.jetbrains.kotlin.backend.common.serialization.proto.IdSignature as ProtoIdSignature
import org.jetbrains.kotlin.backend.konan.*
import org.jetbrains.kotlin.backend.konan.ir.ClassLayoutBuilder
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrFieldSymbolImpl
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.getPublicSignature
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.encodings.WobblyTF8
import org.jetbrains.kotlin.library.impl.IrArrayReader
import org.jetbrains.kotlin.library.impl.IrArrayWriter
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import java.io.Reader
import java.io.Writer
import java.util.Properties
import org.jetbrains.kotlin.backend.common.serialization.proto.IrDeclaration as ProtoDeclaration
import org.jetbrains.kotlin.backend.common.serialization.proto.IrClass as ProtoClass
import org.jetbrains.kotlin.backend.common.serialization.proto.IrFunction as ProtoFunction
import org.jetbrains.kotlin.backend.common.serialization.proto.IrProperty as ProtoProperty

private const val INVALID_INDEX = -1

internal class InlineFunctionSerializer(private val deserializer: KonanPartialModuleDeserializer) {
    fun buildInlineFunctionReference(irFunction: IrFunction): SerializedInlineFunctionReference {
        val inlineFunctionSignature = irFunction.symbol.signature ?: error("No signature for ${irFunction.render()}")

        val outerClasses: List<IrClass> = (irFunction.parent as? IrClass)?.getOuterClasses(takeOnlyInner = false) ?: emptyList()
        require((outerClasses.getOrNull(0)?.parent ?: irFunction.parent) is IrFile) {
            "Local inline functions are not supported: ${irFunction.render()}"
        }

        val [protoFunction: ProtoFunction, declaringFile: IrFile] = if (outerClasses.isEmpty()) {
            val irProperty = (irFunction as? IrSimpleFunction)?.correspondingPropertySymbol?.owner
            if (irProperty == null) {
                loadFunction(inlineFunctionSignature.topLevelSignature())
            } else {
                val [protoProperty, file] = loadProperty(inlineFunctionSignature.topLevelSignature())
                protoProperty.findAccessor(irProperty, irFunction) to file
            }
        } else {
            var [protoClass, fileDeserializationState] = loadClass(inlineFunctionSignature.topLevelSignature())

            val fileReader = fileDeserializationState.fileReader
            val symbolDeserializer = fileDeserializationState.declarationDeserializer.symbolDeserializer

            outerClasses.indices.forEach { classIndex ->
                if (classIndex < outerClasses.size - 1) {
                    protoClass = protoClass.findClass(outerClasses[classIndex + 1], fileReader, symbolDeserializer)
                }
            }
            protoClass.findInlineFunction(irFunction, fileReader, symbolDeserializer) to fileDeserializationState.file
        }

        val functionSignature = BinarySymbolData.decode(protoFunction.base.base.symbol).signatureId

        val defaultValues = protoFunction.base.regularParameterList.map { param ->
            if (param.hasDefaultValue()) param.defaultValue else INVALID_INDEX
        }

        return SerializedInlineFunctionReference(
                SerializedFileReference(declaringFile),
                functionSignature, protoFunction.base.body,
                irFunction.startOffset, irFunction.endOffset,
                defaultValues.toIntArray()
        )
    }

    private fun loadFunction(topLevelSignature: IdSignature): Pair<ProtoFunction, IrFile> {
        val [protoDeclaration, fileDeserializationState] = loadDeclaration(topLevelSignature and FUNCTION_SYMBOL)
        return protoDeclaration.irFunction to fileDeserializationState.file
    }

    private fun loadProperty(topLevelSignature: IdSignature): Pair<ProtoProperty, IrFile> {
        val [protoDeclaration, fileDeserializationState] = loadDeclaration(topLevelSignature and PROPERTY_SYMBOL)
        return protoDeclaration.irProperty to fileDeserializationState.file
    }

    private fun loadClass(topLevelSignature: IdSignature): Pair<ProtoClass, FileDeserializationState> {
        val [protoDeclaration, fileDeserializationState] = loadDeclaration(topLevelSignature and CLASS_SYMBOL)
        return protoDeclaration.irClass to fileDeserializationState
    }

    private fun loadDeclaration(signatureAndKind: SignatureAndKind): Pair<ProtoDeclaration, FileDeserializationState> {
        val fileDeserializationState: FileDeserializationState = deserializer.getFileDeserializationState(signatureAndKind)
        val declarationIndex = fileDeserializationState.fileDeserializer.topLevelDeclarationIndex[signatureAndKind]
                ?: error("No declaration for $signatureAndKind")

        return fileDeserializationState.fileReader.declaration(declarationIndex) to fileDeserializationState
    }
}

internal class InlineFunctionDeserializer(
        private val irBuiltIns: IrBuiltIns,
        private val deserializer: KonanPartialModuleDeserializer,
        private val cachedLibraries: CachedLibraries,
        private val linker: KonanIrLinker,
) {
    private val inlineFunctionReferences: Map<IdSignature, SerializedInlineFunctionReference> by lazy {
        val cache = cachedLibraries.getLibraryCache(deserializer.klib, allowIncomplete = true)
                ?: error("No cache for ${deserializer.klib.path}")
        cache.serializedInlineFunctionBodies.associateBy {
            with(deserializer) {
                val symbolDeserializer = it.file.deserializationState.declarationDeserializer.symbolDeserializer
                symbolDeserializer.deserializeIdSignature(it.functionSignature)
            }
        }
    }

    fun deserializeInlineFunction(function: IrFunction) {
        val packageFragment = function.getPackageFragment()
        if (function.parents.any { (it as? IrFunction)?.isInline == true }) {
            // Already deserialized by the top-most inline function.
            return
        }

        val signature = function.symbol.signature
                ?: error("No signature for ${function.render()}")
        val inlineFunctionReference = inlineFunctionReferences[signature]
                ?: error("No inline function reference for ${function.render()}, sig = ${signature.render()}")
        val fileDeserializationState = with(deserializer) { inlineFunctionReference.file.deserializationState }
        val declarationDeserializer = fileDeserializationState.declarationDeserializer

        check(packageFragment !is IrExternalPackageFragment) {
            "No external package fragment is expected: ${function.render()}"
        }

        with(declarationDeserializer) {
            function.withDeserializeBodies {
                body = (deserializeStatementBody(inlineFunctionReference.body, inlineFunctionReference.startOffset) as IrBody)
                parameters.filter { it.kind == IrParameterKind.Regular }.forEachIndexed { index, parameter ->
                    val defaultValueIndex = inlineFunctionReference.defaultValues[index]
                    if (defaultValueIndex != INVALID_INDEX)
                        parameter.defaultValue = deserializeExpressionBody(defaultValueIndex, parameter.startOffset)
                }
            }
        }
        if (packageFragment is IrFile)
            linker.drainDeserializationQueue()

        linker.partialLinkageSupport.exploreClassifiers(linker.fakeOverrideBuilder)
        linker.partialLinkageSupport.exploreClassifiersInInlineLazyIrFunction(function)

        linker.fakeOverrideBuilder.provideFakeOverrides(IrTypeSystemContextImpl(irBuiltIns))

        linker.partialLinkageSupport.enqueueDeclaration(function)
        linker.partialLinkageSupport.generateStubsAndPatchUsages(irBuiltIns, linker.symbolTable)

        linker.checkNoUnboundSymbols("after deserializing lazy-IR function ${function.name.asString()} in inline functions lowering")
    }
}

internal class CachedEagerInitializedFiles(
        private val cachedLibraries: CachedLibraries,
        private val klib: KotlinLibrary,
        private val deserializer: KonanPartialModuleDeserializer,
) {
    val eagerInitializedFiles: List<IrFile> by lazy {
        val cache = cachedLibraries.getLibraryCache(klib, allowIncomplete = true)
                ?: error("No cache for ${klib.path}") // KT-54668
        cache.serializedEagerInitializedFiles
                .map { with(deserializer) { it.file.deserializationState.file } }
                .distinct()
    }
}

internal fun buildSerializedClassInfo(
        irClass: IrClass,
        fields: List<ClassLayoutBuilder.FieldInfo>?,
        initFlags: SerializedClassInfo.ClassInitFlags,
        deserializer: KonanPartialModuleDeserializer
): SerializedClassInfo {
    val signature = irClass.symbol.signature
            ?: error("No signature for ${irClass.render()}")
    val fileDeserializationState = deserializer.getFileDeserializationState(signature.topLevelSignature() and CLASS_SYMBOL)

    val outerClasses = irClass.getOuterClasses(takeOnlyInner = false)
    require(outerClasses.first().parent is IrFile) { "Local classes are not supported: ${irClass.render()}" }

    val outerThisIndex = fields?.indexOfFirst { it.irField?.origin == IrDeclarationOrigin.FIELD_FOR_OUTER_THIS } ?: INVALID_INDEX
    return SerializedClassInfo(
            SerializedFileReference(fileDeserializationState.file),
            signature,
            initFlags,
            outerThisIndex,
            fields?.mapIndexed { index, field ->
                if (index == outerThisIndex) {
                    require(irClass.isInner) { "Expected an inner class: ${irClass.render()}" }

                    SerializedClassFieldInfo(
                            name = "",
                            binaryType = INVALID_INDEX,
                            flags = 0,
                            field.alignment
                    )
                } else {
                    var flags = 0
                    if (field.isConst)
                        flags = flags or SerializedClassFieldInfo.FLAG_IS_CONST
                    val primitiveBinaryType = field.type.computePrimitiveBinaryTypeOrNull()

                    SerializedClassFieldInfo(
                            field.name,
                            primitiveBinaryType?.ordinal ?: INVALID_INDEX,
                            flags,
                            field.alignment
                    )
                }
            }?.toTypedArray()
    )
}

internal class ClassInfoDeserializer(
        private val cachedLibraries: CachedLibraries,
        private val builtIns: IrBuiltIns,
        private val deserializer: KonanPartialModuleDeserializer,
) {
    private val lock = Any()

    // The cache only carries the fields of the exported classes (see [CacheInfoBuilder]).
    fun hasClassFields(irClass: IrClass): Boolean = synchronized(lock) {
        val signature = irClass.symbol.signature ?: return false
        if (cachedLibraries.getLibraryCache(deserializer.klib, allowIncomplete = true) == null) return false
        classInfos[signature]?.fields != null
    }

    fun deserializeClassFields(irClass: IrClass, outerThisFieldInfo: ClassLayoutBuilder.FieldInfo?): List<ClassLayoutBuilder.FieldInfo> = synchronized(lock) {
        val serializedClassInfo = getClassInfo(irClass)

        check(irClass.getPackageFragment() !is IrExternalPackageFragment) {
            "Unexpected external package fragment: ${irClass.render()}"
        }

        fun getByClassId(classId: ClassId): IrClassSymbol {
            val signature = getPublicSignature(classId.packageFqName, classId.relativeClassName.asString())
            return deserializer.linker.getSymbolAndPutIntoQueue(signature and CLASS_SYMBOL) as IrClassSymbol?
                    ?: error("Failed to deserialize class: $classId")
        }

        val fields = serializedClassInfo.fields ?: error("No fields for ${irClass.render()}")
        return fields.mapIndexed { index, field ->
            if (index == serializedClassInfo.outerThisIndex) {
                require(irClass.isInner) { "Expected an inner class: ${irClass.render()}" }
                require(outerThisFieldInfo != null) { "For an inner class ${irClass.render()} there should be <outer this> field" }
                outerThisFieldInfo.also {
                    require(it.alignment == field.alignment) { "Mismatched align information for outer this" }
                }
            } else {
                val name = field.name
                val type = when {
                    field.binaryType == INVALID_INDEX -> builtIns.anyNType
                    else -> when (PrimitiveBinaryType.entries.getOrNull(field.binaryType)) {
                        PrimitiveBinaryType.BOOLEAN -> builtIns.booleanType
                        PrimitiveBinaryType.BYTE -> builtIns.byteType
                        PrimitiveBinaryType.SHORT -> builtIns.shortType
                        PrimitiveBinaryType.INT -> builtIns.intType
                        PrimitiveBinaryType.LONG -> builtIns.longType
                        PrimitiveBinaryType.FLOAT -> builtIns.floatType
                        PrimitiveBinaryType.DOUBLE -> builtIns.doubleType
                        PrimitiveBinaryType.POINTER -> getByClassId(KonanPrimitiveType.NON_NULL_NATIVE_PTR.classId).defaultType
                        PrimitiveBinaryType.VECTOR128 -> getByClassId(KonanPrimitiveType.VECTOR128.classId).defaultType
                        else -> error("Bad binary type of field $name of ${irClass.render()}")
                    }
                }
                ClassLayoutBuilder.FieldInfo(
                        name, type,
                        isConst = (field.flags and SerializedClassFieldInfo.FLAG_IS_CONST) != 0,
                        irFieldSymbol = IrFieldSymbolImpl(),
                        alignment = field.alignment,
                )
            }
        }
    }

    fun getInitFlags(irClass: IrClass): SerializedClassInfo.ClassInitFlags = getClassInfo(irClass).initFlags

    private fun getClassInfo(irClass: IrClass): SerializedClassInfo {
        val signature = irClass.symbol.signature
                ?: error("No signature for ${irClass.render()}")
        return classInfos[signature]
                ?: error("No class info for ${irClass.render()}, sig = ${signature.render()}")
    }

    private val classInfos by lazy {
        val cache = cachedLibraries.getLibraryCache(deserializer.klib, allowIncomplete = true)
                ?: error("No cache for ${deserializer.klib.path}")
        cache.serializedClassInfos.associateBy {
            it.classSignature
        }
    }
}

private fun IrClass.getOuterClasses(takeOnlyInner: Boolean): List<IrClass> {
    var outerClass = this
    val outerClasses = mutableListOf(outerClass)
    while (outerClass.isInner || !takeOnlyInner) {
        outerClass = outerClass.parent as? IrClass ?: break
        outerClasses.add(outerClass)
    }
    outerClasses.reverse()
    return outerClasses
}

abstract class FileAwareSerializedData(val file: SerializedFileReference)

class SerializedInlineFunctionReference(
        file: SerializedFileReference, val functionSignature: Int, val body: Int,
        val startOffset: Int, val endOffset: Int, val defaultValues: IntArray,
) : FileAwareSerializedData(file)

internal object InlineFunctionBodyReferenceSerializer {
    fun serialize(bodies: List<SerializedInlineFunctionReference>): ByteArray {
        val stringTable = buildStringTable {
            bodies.forEach {
                +it.file.fqName
                +it.file.path
            }
        }
        val size = stringTable.sizeBytes + bodies.sumOf { Int.SIZE_BYTES * (7 + it.defaultValues.size) }
        val stream = ByteArrayStream(ByteArray(size))
        stringTable.serialize(stream)
        bodies.forEach {
            stream.writeInt(stringTable.indices[it.file.fqName]!!)
            stream.writeInt(stringTable.indices[it.file.path]!!)
            stream.writeInt(it.functionSignature)
            stream.writeInt(it.body)
            stream.writeInt(it.startOffset)
            stream.writeInt(it.endOffset)
            stream.writeIntArray(it.defaultValues)
        }
        return stream.toByteArray()
    }

    fun deserializeTo(data: ByteArray, result: MutableList<SerializedInlineFunctionReference>) {
        val stream = ByteArrayStream(data)
        val stringTable = StringTable.deserialize(stream)
        while (stream.hasData()) {
            val fileFqName = stringTable[stream.readInt()]
            val filePath = stringTable[stream.readInt()]
            val functionSignature = stream.readInt()
            val body = stream.readInt()
            val startOffset = stream.readInt()
            val endOffset = stream.readInt()
            val defaultValues = stream.readIntArray()
            result.add(SerializedInlineFunctionReference(
                    SerializedFileReference(fileFqName, filePath), functionSignature, body, startOffset, endOffset, defaultValues)
            )
        }
    }
}

// [binaryType] is needed in case a field is of a primitive type. Otherwise we know it's an object type and
// that is enough information for the backend.
class SerializedClassFieldInfo(val name: String, val binaryType: Int, val flags: Int, val alignment: Int) {
    companion object {
        const val FLAG_IS_CONST = 1
    }
}

class SerializedClassInfo(
        file: SerializedFileReference, val classSignature: IdSignature,
        val initFlags: ClassInitFlags,
        val outerThisIndex: Int,
        val fields: Array<SerializedClassFieldInfo>?, // `null` for interfaces
) : FileAwareSerializedData(file) {
    class ClassInitFlags(val hasGlobalInit: Boolean, val hasThreadLocalInit: Boolean) {
        val hasAnyInit: Boolean get() = hasGlobalInit || hasThreadLocalInit
    }
}

internal abstract class IdSignatureAwareSerializer<T : FileAwareSerializedData> {
    protected abstract fun signatureOf(item: T): IdSignature

    protected open fun writeStrings(item: T, builder: StringTableBuilder) = with(builder) {
        val file = item.file
        +file.fqName
        +file.path
    }

    protected open fun extraPayloadSize(item: T): Int = 0
    protected open fun ByteArrayStream.writeExtraPayload(stringTable: StringTable, item: T) = Unit

    protected abstract fun ByteArrayStream.readItem(
            stringTable: Array<String>,
            file: SerializedFileReference,
            signature: IdSignature,
    ): T

    fun serialize(items: List<T>): ByteArray {
        val stringSerializer = IrStringSerializer()

        val signatureSerializer = IdSignatureSerializer(
            stringSerializer = stringSerializer,
            debugInfoSerializer = stringSerializer,
        )
        items.forEach { signatureSerializer.protoIdSignature(signatureOf(it)) }

        val signatures = signatureSerializer.toIrArrayWriter(useVarIntInDataArrays = false).writeIntoMemory()
        val signatureStrings = stringSerializer.toIrStringWriter(false).writeIntoMemory()
        val stringTable = buildStringTable {
            items.forEach { writeStrings(it, this) }
        }
        val size = stringTable.sizeBytes + items.sumOf { Int.SIZE_BYTES * 3 + extraPayloadSize(it) }
        val stream = ByteArrayStream(ByteArray(size))
        stringTable.serialize(stream)
        items.forEach { item ->
            val file = item.file
            stream.writeInt(stringTable.indices[file.fqName]!!)
            stream.writeInt(stringTable.indices[file.path]!!)
            stream.writeInt(signatureSerializer[signatureOf(item)]!!)
            stream.writeExtraPayload(stringTable, item)
        }
        return IrArrayWriter(listOf(signatures, signatureStrings, stream.toByteArray()), false).writeIntoMemory()
    }

    fun deserializeTo(data: ByteArray, result: MutableList<T>) {
        val reader = IrArrayReader(data)
        val signatures = IrArrayReader(reader.tableItemBytes(0))
        val signatureStrings = IrArrayReader(reader.tableItemBytes(1))
        val libFile = signaturesOnlyLibraryFile(signatures, signatureStrings)
        val interner = IrInterningService()
        val stream = ByteArrayStream(reader.tableItemBytes(2))
        val stringTable = StringTable.deserialize(stream)
        while (stream.hasData()) {
            val fileFqName = stringTable[stream.readInt()]
            val filePath = stringTable[stream.readInt()]
            val signatureIndex = stream.readInt()
            val fileSignature = IdSignature.FileSignature(
                    id = Any(),
                    fqName = FqName(fileFqName),
                    fileName = filePath,
            )
            val idSignatureDeserializer = IdSignatureDeserializer(libFile, fileSignature, interner)
            val signature = idSignatureDeserializer.deserializeIdSignature(signatureIndex)
            val file = SerializedFileReference(fileFqName, filePath)
            result.add(stream.readItem(stringTable, file, signature))
        }
    }
}

private fun signaturesOnlyLibraryFile(
        signatures: IrArrayReader,
        signatureStrings: IrArrayReader,
): IrLibraryFile = object : IrLibraryFile() {
    override fun declarationKind(index: Int): ProtoDeclaration.DeclaratorCase = error("Declaration's kind are not needed for IdSignature deserialization")
    override fun declaration(index: Int) = error("Declarations are not needed for IdSignature deserialization")
    override fun type(index: Int) = error("Types are not needed for IdSignature deserialization")
    override fun expressionBody(index: Int) = error("Expression bodies are not needed for IdSignature deserialization")
    override fun statementBody(index: Int) = error("Statement bodies are not needed for IdSignature deserialization")
    override fun fileEntry(index: Int) = error("File entries are not needed for IdSignature deserialization")

    override fun signature(index: Int): ProtoIdSignature {
        val bytes = signatures.tableItemBytes(index)
        return ProtoIdSignature.parseFrom(bytes.codedInputStream)
    }

    private fun deserializeString(index: Int): String = WobblyTF8.decode(signatureStrings.tableItemBytes(index))

    override fun string(index: Int): String = deserializeString(index)
    override fun debugInfo(index: Int): String = deserializeString(index)
}

internal object ClassInfoSerializer : IdSignatureAwareSerializer<SerializedClassInfo>() {
    private const val FLAG_HAS_GLOBAL_INIT = 1
    private const val FLAG_HAS_THREAD_LOCAL_INIT = 2
    private const val NO_FIELDS = -1

    override fun signatureOf(item: SerializedClassInfo) = item.classSignature

    override fun writeStrings(item: SerializedClassInfo, builder: StringTableBuilder) {
        super.writeStrings(item, builder)

        with(builder) {
            item.fields?.forEach { +it.name }
        }
    }

    override fun extraPayloadSize(item: SerializedClassInfo): Int =
            Int.SIZE_BYTES * (3 + (item.fields?.size ?: 0) * 4)

    override fun ByteArrayStream.writeExtraPayload(stringTable: StringTable, item: SerializedClassInfo) {
        var flags = 0
        if (item.initFlags.hasGlobalInit) flags = flags or FLAG_HAS_GLOBAL_INIT
        if (item.initFlags.hasThreadLocalInit) flags = flags or FLAG_HAS_THREAD_LOCAL_INIT
        writeInt(flags)
        writeInt(item.outerThisIndex)
        writeInt(item.fields?.size ?: NO_FIELDS)
        item.fields?.forEach { field ->
            writeInt(stringTable.indices[field.name]!!)
            writeInt(field.binaryType)
            writeInt(field.flags)
            writeInt(field.alignment)
        }
    }

    override fun ByteArrayStream.readItem(
            stringTable: Array<String>,
            file: SerializedFileReference,
            signature: IdSignature,
    ): SerializedClassInfo {
        val flags = readInt()
        val initFlags = SerializedClassInfo.ClassInitFlags(
                hasGlobalInit = flags and FLAG_HAS_GLOBAL_INIT != 0,
                hasThreadLocalInit = flags and FLAG_HAS_THREAD_LOCAL_INIT != 0,
        )
        val outerThisIndex = readInt()
        val fieldsCount = readInt()
        val fields = if (fieldsCount == NO_FIELDS) null else Array(fieldsCount) {
            val name = stringTable[readInt()]
            val binaryType = readInt()
            val fieldFlags = readInt()
            val alignment = readInt()
            SerializedClassFieldInfo(name, binaryType, fieldFlags, alignment)
        }
        return SerializedClassInfo(file, signature, initFlags, outerThisIndex, fields)
    }
}

class SerializedEagerInitializedFile(val file: SerializedFileReference)

/**
 * A `@BindReverseBridgeToMethod` bridge of a [SerializedObjCAdapter], described by everything
 * the final binary needs to rebuild a `KotlinToObjCMethodAdapter` for it.
 */
class SerializedObjCReverseBridge(
        val selector: String,
        val impl: String,
        val interfaceId: Int,
        val itableSize: Int,
        val itableIndex: Int,
        val vtableIndex: Int,
)

/**
 * A `@BindClassToObjCName` adapter of a cached library, described in full, so that the final binary can rebuild it
 * without any of the IR it was computed from. See `emitBindClassToObjCNameAdaptersFromCaches`.
 */
class SerializedObjCAdapter(
        file: SerializedFileReference,
        val objCName: String,
        val isInterface: Boolean,
        val typeInfoSymbolName: String,
        val vtableSize: Int,
        val itableSize: Int,
        val reverseBridges: List<SerializedObjCReverseBridge>,
) : FileAwareSerializedData(file)

internal object ObjCAdapterSerializer {
    private const val FLAG_IS_INTERFACE = 1

    private val SerializedObjCAdapter.payloadSize: Int
        get() = Int.SIZE_BYTES * (8 + 6 * reverseBridges.size)

    fun serialize(adapters: List<SerializedObjCAdapter>): ByteArray {
        val stringTable = buildStringTable {
            adapters.forEach {
                +it.file.fqName
                +it.file.path
                +it.objCName
                +it.typeInfoSymbolName
                it.reverseBridges.forEach { bridge ->
                    +bridge.selector
                    +bridge.impl
                }
            }
        }
        val stream = ByteArrayStream(ByteArray(stringTable.sizeBytes + adapters.sumOf { it.payloadSize }))
        stringTable.serialize(stream)
        adapters.forEach { adapter ->
            with(stream) {
                writeInt(stringTable.indices[adapter.file.fqName]!!)
                writeInt(stringTable.indices[adapter.file.path]!!)
                writeInt(stringTable.indices[adapter.objCName]!!)
                writeInt(if (adapter.isInterface) FLAG_IS_INTERFACE else 0)
                writeInt(stringTable.indices[adapter.typeInfoSymbolName]!!)
                writeInt(adapter.vtableSize)
                writeInt(adapter.itableSize)
                writeInt(adapter.reverseBridges.size)
                adapter.reverseBridges.forEach { bridge ->
                    writeInt(stringTable.indices[bridge.selector]!!)
                    writeInt(stringTable.indices[bridge.impl]!!)
                    writeInt(bridge.interfaceId)
                    writeInt(bridge.itableSize)
                    writeInt(bridge.itableIndex)
                    writeInt(bridge.vtableIndex)
                }
            }
        }
        return stream.toByteArray()
    }

    fun deserializeTo(data: ByteArray, result: MutableList<SerializedObjCAdapter>) {
        val stream = ByteArrayStream(data)
        val stringTable = StringTable.deserialize(stream)
        while (stream.hasData()) {
            with(stream) {
                result.add(SerializedObjCAdapter(
                        file = SerializedFileReference(stringTable[readInt()], stringTable[readInt()]),
                        objCName = stringTable[readInt()],
                        isInterface = readInt() and FLAG_IS_INTERFACE != 0,
                        typeInfoSymbolName = stringTable[readInt()],
                        vtableSize = readInt(),
                        itableSize = readInt(),
                        reverseBridges = List(readInt()) {
                            SerializedObjCReverseBridge(
                                    selector = stringTable[readInt()],
                                    impl = stringTable[readInt()],
                                    interfaceId = readInt(),
                                    itableSize = readInt(),
                                    itableIndex = readInt(),
                                    vtableIndex = readInt(),
                            )
                        },
                ))
            }
        }
    }
}

class SerializedRawValGetter(
        file: SerializedFileReference, val getterSignature: IdSignature
) : FileAwareSerializedData(file)

internal object RawValGettersSerializer : IdSignatureAwareSerializer<SerializedRawValGetter>() {
    override fun signatureOf(item: SerializedRawValGetter) = item.getterSignature

    override fun ByteArrayStream.readItem(
            stringTable: Array<String>,
            file: SerializedFileReference,
            signature: IdSignature,
    ): SerializedRawValGetter = SerializedRawValGetter(file, signature)
}

internal class RawValGetterDeserializer(
        val cachedLibraries: CachedLibraries,
        val deserializer: KonanPartialModuleDeserializer,
) {
    val rawValGetterSignatures: Set<IdSignature> by lazy {
        val cache = cachedLibraries.getLibraryCache(deserializer.klib, allowIncomplete = true)
                ?: error("No cache for ${deserializer.klib.path}")
        cache.serializedRawValGetters.mapTo(hashSetOf()) { it.getterSignature }
    }
}

internal object EagerInitializedPropertySerializer {
    fun serialize(properties: List<SerializedEagerInitializedFile>): ByteArray {
        val stringTable = buildStringTable {
            properties.forEach {
                +it.file.fqName
                +it.file.path
            }
        }
        val size = stringTable.sizeBytes + properties.sumOf { Int.SIZE_BYTES * 2 }
        val stream = ByteArrayStream(ByteArray(size))
        stringTable.serialize(stream)
        properties.forEach {
            stream.writeInt(stringTable.indices[it.file.fqName]!!)
            stream.writeInt(stringTable.indices[it.file.path]!!)
        }
        return stream.toByteArray()
    }

    fun deserializeTo(data: ByteArray, result: MutableList<SerializedEagerInitializedFile>) {
        val stream = ByteArrayStream(data)
        val stringTable = StringTable.deserialize(stream)
        while (stream.hasData()) {
            val fileFqName = stringTable[stream.readInt()]
            val filePath = stringTable[stream.readInt()]
            result.add(SerializedEagerInitializedFile(SerializedFileReference(fileFqName, filePath)))
        }
    }
}

class CacheMetadata(
        val hash: FingerprintHash,
        val host: KonanTarget,
        val target: KonanTarget,
        val compilerFingerprint: String,
        val runtimeFingerprint: String?, // only present in caches using the runtime (i.e. for stdlib)
        // Combined fingerprint of the monolithically cached dependencies (auto-cached external libraries
        // and IC'ed cinterop libraries) the cache was built against.
        val dependenciesFingerprint: FingerprintHash?,
        // Whether the cached library uses the new companion initialization order.
        // It is only recorded in the klib manifest and affects the generated code.
        val newCompanionInitialization: Boolean,
)

object CacheMetadataSerializer {
    fun serialize(writer: Writer, metadata: CacheMetadata) {
        // Serializing as `Properties` prepends current date. This makes the resulting artifact
        // depend on more than just the inputs, breaking reproducibility.
        listOfNotNull(
                "hash" to metadata.hash.toString(),
                "host" to metadata.host.toString(),
                "target" to metadata.target.toString(),
                "compilerFingerprint" to metadata.compilerFingerprint,
                metadata.runtimeFingerprint?.let { "runtimeFingerprint" to it },
                metadata.dependenciesFingerprint?.let { "dependenciesFingerprint" to it.toString() },
                ("newCompanionInitialization" to "true").takeIf { metadata.newCompanionInitialization },
        ).forEach { [key, value] ->
            writer.appendLine("$key=$value")
        }
    }

    fun deserialize(reader: Reader): CacheMetadata {
        return Properties().run {
            load(reader)
            CacheMetadata(
                    hash = FingerprintHash.fromString(this["hash"] as String)!!,
                    host = KonanTarget.predefinedTargets[this["host"] as String]!!,
                    target = KonanTarget.predefinedTargets[this["target"] as String]!!,
                    compilerFingerprint = this["compilerFingerprint"] as String,
                    runtimeFingerprint = this["runtimeFingerprint"] as String?,
                    dependenciesFingerprint = (this["dependenciesFingerprint"] as String?)?.let { FingerprintHash.fromString(it) },
                    newCompanionInitialization = (this["newCompanionInitialization"] as String?)?.toBoolean() == true,
            )
        }
    }
}

/**
 * A single class or interface of the hierarchy piece a compilation contributes to its cache.
 * - Every compilation records its own classes, the final compilation stitches the hierarchy together.
 * - Classes are identified by their `className`
 * - External ObjC classes and protocols are never recorded, and never expected to be present in the hierarchy.
 *   GHA should handle them separately.
 * - `superClassName == null` means "the parent in the hierarchy is `Any`, or there is no parent":
 *   - `Any` itself
 *   - direct children of `Any`
 *   - Kotlin <: ObjC classes - in the absence of external ObjC classes hierarchy numbering sees this case just as "children of Any""
 */
data class SerializedClassHierarchyRecord(
        val className: String,
        val isInterface: Boolean,
        /** `null` for interfaces and for the direct children of `Any`: `Any` is never recorded as a superclass. */
        val superClassName: String?,
        val interfaceNames: List<String>,
        /** The number of methods in the vtable of this interface; zero for a class. */
        val interfaceVTableSize: Int,
        val hasInterfaceLookupTable: Boolean,
)

internal object ClassHierarchySerializer {
    fun serialize(records: List<SerializedClassHierarchyRecord>): ByteArray {
        val stringTable = buildStringTable {
            records.forEach { record ->
                +record.className
                record.superClassName?.let { +it }
                record.interfaceNames.forEach { +it }
            }
        }
        val size = stringTable.sizeBytes + records.sumOf { Int.SIZE_BYTES * (6 + it.interfaceNames.size) }
        val stream = ByteArrayStream(ByteArray(size))
        stringTable.serialize(stream)
        records.forEach { record ->
            stream.writeInt(stringTable.indices[record.className]!!)
            stream.writeInt(if (record.isInterface) 1 else 0)
            stream.writeInt(record.superClassName?.let { stringTable.indices[it]!! } ?: INVALID_INDEX)
            stream.writeIntArray(record.interfaceNames.map { stringTable.indices[it]!! }.toIntArray())
            stream.writeInt(record.interfaceVTableSize)
            stream.writeInt(if (record.hasInterfaceLookupTable) 1 else 0)
        }
        return stream.toByteArray()
    }

    fun deserializeTo(data: ByteArray, result: MutableList<SerializedClassHierarchyRecord>) {
        val stream = ByteArrayStream(data)
        val stringTable = StringTable.deserialize(stream)
        while (stream.hasData()) {
            val className = stringTable[stream.readInt()]
            val isInterface = stream.readInt() != 0
            val superClassIndex = stream.readInt()
            val interfaceNames = stream.readIntArray().map { stringTable[it] }
            val interfaceVTableSize = stream.readInt()
            val hasInterfaceLookupTable = stream.readInt() != 0
            result.add(SerializedClassHierarchyRecord(
                    className = className,
                    isInterface = isInterface,
                    superClassName = if (superClassIndex == INVALID_INDEX) null else stringTable[superClassIndex],
                    interfaceNames = interfaceNames,
                    interfaceVTableSize = interfaceVTableSize,
                    hasInterfaceLookupTable = hasInterfaceLookupTable,
            ))
        }
    }
}
