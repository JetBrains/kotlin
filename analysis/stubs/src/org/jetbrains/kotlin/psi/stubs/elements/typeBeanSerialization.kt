/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.elements

import com.intellij.psi.stubs.StubInputStream
import com.intellij.psi.stubs.StubOutputStream
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtProjectionKind
import org.jetbrains.kotlin.psi.stubs.StubUtils
import org.jetbrains.kotlin.psi.stubs.impl.*

internal enum class KotlinTypeBeanKind {
    // The order of entries is important, as an entry's ordinal is used to serialize/deserialize it.
    CLASS,
    TYPE_PARAMETER,
    FLEXIBLE,
    NONE,
    UNION;

    companion object {
        fun fromBean(typeBean: KotlinTypeBean?): KotlinTypeBeanKind = when (typeBean) {
            null -> NONE
            is KotlinTypeParameterTypeBean -> TYPE_PARAMETER
            is KotlinClassTypeBean -> CLASS
            is KotlinFlexibleTypeBean -> FLEXIBLE
            is KotlinUnionTypeBean -> UNION
        }
    }
}

internal fun serializeTypeBean(dataStream: StubOutputStream, type: KotlinTypeBean?) {
    dataStream.writeVarInt(KotlinTypeBeanKind.fromBean(type).ordinal)

    when (type) {
        null -> {}

        is KotlinClassTypeBean -> {
            StubUtils.serializeClassId(dataStream, type.classId)
            dataStream.writeBoolean(type.nullable)
            dataStream.writeVarInt(type.arguments.size)
            for (argument in type.arguments) {
                dataStream.writeVarInt(argument.projectionKind.ordinal)
                if (argument.projectionKind != KtProjectionKind.STAR) {
                    serializeTypeBean(dataStream, argument.type)
                }
            }
            serializeTypeBean(dataStream, type.abbreviatedType)
            serializeAnnotationBeans(dataStream, type.annotations)
        }

        is KotlinTypeParameterTypeBean -> {
            dataStream.writeName(type.typeParameterName)
            dataStream.writeBoolean(type.nullable)
            dataStream.writeBoolean(type.definitelyNotNull)
            serializeAnnotationBeans(dataStream, type.annotations)
        }

        is KotlinFlexibleTypeBean -> {
            serializeTypeBean(dataStream, type.lowerBound)
            serializeTypeBean(dataStream, type.upperBound)
            dataStream.writeBoolean(type.isRaw)
        }

        is KotlinUnionTypeBean -> {
            serializeTypeBean(dataStream, type.primaryType)
            dataStream.writeVarInt(type.errorTypes.size)
            for (errorType in type.errorTypes) {
                serializeTypeBean(dataStream, errorType)
            }
            serializeTypeBean(dataStream, type.abbreviatedType)
            serializeAnnotationBeans(dataStream, type.annotations)
        }
    }
}

private fun serializeAnnotationBeans(dataStream: StubOutputStream, annotations: List<KotlinAnnotationBean>) {
    dataStream.writeVarInt(annotations.size)
    for (annotation in annotations) {
        StubUtils.serializeClassId(dataStream, annotation.classId)
        dataStream.writeVarInt(annotation.arguments.size)
        for ([name, value] in annotation.arguments) {
            dataStream.writeName(name.asString())
            serializeConstantValue(value, dataStream)
        }
    }
}

private fun deserializeAnnotationBeans(dataStream: StubInputStream): List<KotlinAnnotationBean> = List(dataStream.readVarInt()) {
    val classId = requireNotNull(StubUtils.deserializeClassId(dataStream))
    val arguments = buildMap {
        repeat(dataStream.readVarInt()) {
            put(Name.identifier(requireNotNull(dataStream.readNameString())), requireNotNull(deserializeConstantValue(dataStream)))
        }
    }

    KotlinAnnotationBean(classId, arguments)
}

internal fun deserializeClassTypeBean(dataStream: StubInputStream): KotlinClassTypeBean? {
    // Ignore non-class types defensively to avoid throwing an exception from stub deserialization.
    return deserializeTypeBean(dataStream) as? KotlinClassTypeBean
}

internal fun deserializeTypeBean(dataStream: StubInputStream): KotlinTypeBean? {
    val typeKind = KotlinTypeBeanKind.entries[dataStream.readVarInt()]

    return when (typeKind) {
        KotlinTypeBeanKind.CLASS -> {
            val classId = requireNotNull(StubUtils.deserializeClassId(dataStream))
            val isNullable = dataStream.readBoolean()
            val count = dataStream.readVarInt()
            val arguments = buildList {
                repeat(count) {
                    add(deserializeTypeArgumentBean(dataStream))
                }
            }
            val abbreviatedType = deserializeClassTypeBean(dataStream)
            val annotations = deserializeAnnotationBeans(dataStream)

            KotlinClassTypeBean(classId, arguments, isNullable, abbreviatedType, annotations)
        }

        KotlinTypeBeanKind.TYPE_PARAMETER -> {
            val typeParameterName = requireNotNull(dataStream.readNameString())
            val nullable = dataStream.readBoolean()
            val definitelyNotNull = dataStream.readBoolean()
            val annotations = deserializeAnnotationBeans(dataStream)

            KotlinTypeParameterTypeBean(typeParameterName, nullable, definitelyNotNull, annotations)
        }

        KotlinTypeBeanKind.FLEXIBLE -> KotlinFlexibleTypeBean(
            lowerBound = requireNotNull(deserializeTypeBean(dataStream)),
            upperBound = requireNotNull(deserializeTypeBean(dataStream)),
            isRaw = dataStream.readBoolean(),
        )

        KotlinTypeBeanKind.UNION -> {
            val primaryType = requireNotNull(deserializeTypeBean(dataStream)) as KotlinRigidTypeBean
            val count = dataStream.readVarInt()
            val errorTypes = buildList {
                repeat(count) {
                    add(requireNotNull(deserializeTypeBean(dataStream)))
                }
            }
            val abbreviatedType = deserializeClassTypeBean(dataStream)
            val annotations = deserializeAnnotationBeans(dataStream)

            KotlinUnionTypeBean(primaryType, errorTypes, abbreviatedType, annotations)
        }

        KotlinTypeBeanKind.NONE -> null
    }
}

private fun deserializeTypeArgumentBean(dataStream: StubInputStream): KotlinTypeArgumentBean {
    val projectionKind = KtProjectionKind.entries[dataStream.readVarInt()]
    val type = if (projectionKind != KtProjectionKind.STAR) deserializeTypeBean(dataStream) else null
    return KotlinTypeArgumentBean(projectionKind, type)
}
