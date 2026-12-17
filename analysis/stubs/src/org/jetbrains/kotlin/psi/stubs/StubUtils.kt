/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs

import com.intellij.psi.stubs.StubElement
import com.intellij.psi.stubs.StubInputStream
import com.intellij.psi.stubs.StubOutputStream
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.contracts.description.KtContractDescriptionElement
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtClassLikeDeclaration
import org.jetbrains.kotlin.psi.KtEnumEntry
import org.jetbrains.kotlin.psi.KtObjectDeclaration
import org.jetbrains.kotlin.psi.stubs.impl.KotlinContractEffectType
import org.jetbrains.kotlin.psi.stubs.impl.KotlinContractSerializationVisitor
import org.jetbrains.kotlin.psi.stubs.impl.KotlinTypeBean

internal object StubUtils {
    @JvmStatic
    fun deserializeClassId(dataStream: StubInputStream): ClassId? {
        val classId = dataStream.readName() ?: return null
        return ClassId.fromString(classId.string)
    }

    @JvmStatic
    fun serializeClassId(dataStream: StubOutputStream, classId: ClassId?) {
        dataStream.writeName(classId?.asString())
    }

    @JvmStatic
    fun StubOutputStream.serializeKdocText(kdocText: String?) {
        writeBoolean(kdocText != null)
        if (kdocText != null) {
            writeUTFFast(kdocText)
        }
    }

    @JvmStatic
    fun StubInputStream.deserializeKdocText(): String? {
        return if (readBoolean()) readUTFFast() else null
    }

    @JvmStatic
    fun createClassId(parentStub: StubElement<*>, currentDeclaration: KtClassLikeDeclaration): ClassId? {
        if (currentDeclaration is KtObjectDeclaration && currentDeclaration.isObjectLiteral()) {
            return null
        }

        return when (parentStub) {
            is KotlinFileStub -> parentStub.createTopLevelClassId(currentDeclaration)
            is KotlinScriptStub -> parentStub.createClassId(currentDeclaration)
            is KotlinPlaceHolderStub<*> if parentStub.elementType == KtNodeTypes.CLASS_BODY -> {
                when (val containingStub = parentStub.parentStub) {
                    // As in `ClassIdCalculator`, a `companion { }` block doesn't contribute to the class ID of its declarations
                    is KotlinPlaceHolderStub<*> if containingStub.elementType == KtNodeTypes.COMPANION_BLOCK -> {
                        containingStub.parentStub?.let { createClassId(it, currentDeclaration) }
                    }
                    is KotlinClassifierStub if currentDeclaration !is KtEnumEntry -> {
                        containingStub.classId?.createNestedClassId(currentDeclaration.nameAsSafeName)
                    }
                    else -> null
                }
            }
            else -> null
        }
    }

    private fun KotlinFileStub.createTopLevelClassId(currentDeclaration: KtClassLikeDeclaration): ClassId {
        return ClassId(getPackageFqName(), currentDeclaration.nameAsSafeName)
    }

    private fun KotlinScriptStub.createClassId(currentDeclaration: KtClassLikeDeclaration): ClassId? {
        val fileStub = parentStub as? KotlinFileStub ?: return null
        return fileStub.createTopLevelClassId(currentDeclaration)
    }

    @JvmStatic
    internal fun StubOutputStream.writeNullableBoolean(value: Boolean?) {
        val byte = when (value) {
            true -> 0
            false -> 1
            null -> 2
        }

        writeByte(byte)
    }

    @JvmStatic
    internal fun StubInputStream.readNullableBoolean(): Boolean? = when (readByte().toInt()) {
        0 -> true
        1 -> false
        else -> null
    }

    @JvmStatic
    internal fun StubOutputStream.writeNullableNonNegativeVarInt(value: Int?) {
        require(value == null || value >= 0) { "Negative value: $value" }
        writeVarInt(value?.plus(1) ?: 0) // +1 since 0 is reserved for null value
    }

    @JvmStatic
    internal fun StubInputStream.readNullableNonNegativeVarInt(): Int? = readVarInt().takeIf { it != 0 }?.minus(1)

    @JvmStatic
    internal fun StubInputStream.readFqName(): FqName = FqName(readNameString()!!)

    @JvmStatic
    internal fun StubInputStream.readNullableFqName(): FqName? = readNameString()?.let(::FqName)

    @JvmStatic
    internal inline fun <K : Any, V : Any> StubOutputStream.writeNullableMap(
        map: Map<K, V>?,
        keyWriter: StubOutputStream.(K) -> Unit,
        valueWriter: StubOutputStream.(V) -> Unit,
    ) {
        val nullableSize = map?.size?.plus(1) ?: 0 // +1 since 0 is reserved for null value
        writeVarInt(nullableSize)

        map?.forEach { entry ->
            keyWriter(entry.key)
            valueWriter(entry.value)
        }
    }

    @JvmStatic
    internal fun <K : Any, V : Any> StubInputStream.readNullableMap(
        keyReader: StubInputStream.() -> K,
        valueReader: StubInputStream.() -> V,
    ): Map<K, V>? = when (val nullableSize = readVarInt()) {
        0 -> null
        else -> when (val size = nullableSize - 1) { // -1 since 0 is reserved for null value
            0 -> emptyMap()
            1 -> mapOf(keyReader() to valueReader())
            else -> buildMap(size) {
                repeat(size) {
                    val key = keyReader()
                    val value = valueReader()
                    put(key, value)
                }
            }
        }
    }

    @JvmStatic
    internal inline fun <E : Any> StubOutputStream.writeNullableCollection(
        collection: Collection<E>?,
        elementWriter: StubOutputStream.(E) -> Unit,
    ) {
        val nullableSize = collection?.size?.plus(1) ?: 0 // +1 since 0 is reserved for null value
        writeVarInt(nullableSize)

        collection?.forEach { elementWriter(it) }
    }

    @JvmStatic
    internal fun <E : Any> StubInputStream.readNullableCollection(
        elementReader: StubInputStream.() -> E,
    ): List<E>? = when (val nullableSize = readVarInt()) {
        0 -> null
        else -> when (val size = nullableSize - 1) { // -1 since 0 is reserved for null value
            0 -> emptyList()
            1 -> listOf(elementReader())
            else -> buildList(size) {
                repeat(size) {
                    add(elementReader())
                }
            }
        }
    }

    @JvmStatic
    internal fun StubOutputStream.writeContract(contract: List<KtContractDescriptionElement<KotlinTypeBean, Nothing?>>?) {
        writeNullableCollection(contract) { effect ->
            effect.accept(KotlinContractSerializationVisitor(this), null)
        }
    }

    @JvmStatic
    internal fun StubInputStream.readContract(): List<KtContractDescriptionElement<KotlinTypeBean, Nothing?>>? = readNullableCollection {
        val effectType: KotlinContractEffectType = KotlinContractEffectType.entries[readVarInt()]
        effectType.deserialize(this@readContract)
    }

    @JvmStatic
    internal fun StubOutputStream.writeVersionRequirements(versionRequirements: List<VersionRequirement>?) {
        writeNullableCollection(versionRequirements) { requirement ->
            val version = requirement.version
            writeVarInt(version.major)
            writeVarInt(version.minor)
            writeVarInt(version.patch)
            writeVarInt(requirement.kind.number)
            writeVarInt(requirement.level.ordinal)
            writeBoolean(requirement.errorCode != null)
            requirement.errorCode?.let(::writeInt)
            writeName(requirement.message)
        }
    }

    @JvmStatic
    internal fun StubInputStream.readVersionRequirements(): List<VersionRequirement>? = readNullableCollection {
        val version = VersionRequirement.Version(major = readVarInt(), minor = readVarInt(), patch = readVarInt())
        VersionRequirement(
            version = version,
            kind = ProtoBuf.VersionRequirement.VersionKind.valueOf(readVarInt()),
            level = DeprecationLevel.entries[readVarInt()],
            errorCode = if (readBoolean()) readInt() else null,
            message = readNameString(),
        )
    }

    /**
     * Returns whether [first] and [second] contain the same requirements in the same order.
     * [VersionRequirement] has no structural equality of its own.
     */
    @JvmStatic
    internal fun areVersionRequirementsEquivalent(first: List<VersionRequirement>?, second: List<VersionRequirement>?): Boolean {
        if (first == null || second == null) return first === second
        return first.size == second.size && first.indices.all { index ->
            val a = first[index]
            val b = second[index]
            a.version == b.version && a.kind == b.kind && a.level == b.level && a.errorCode == b.errorCode && a.message == b.message
        }
    }
}
