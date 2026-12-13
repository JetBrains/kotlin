/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

import kotlinx.schema.json.*
import kotlinx.schema.json.JsonSchemaConstants.JSON_SCHEMA_ID_DRAFT202012
import kotlinx.schema.json.JsonSchemaConstants.Keys.REF_PREFIX
import kotlinx.schema.json.JsonSchemaConstants.Types
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlin.reflect.KClass
import kotlin.reflect.full.findAnnotation

/**
 * Generates the JSON Schema (draft 2020-12) for the [descriptor].
 *
 * The output is the same as from `SerializationClassJsonSchemaGenerator` of `kotlinx-schema-generator-json`,
 * except for sealed subtypes: they are put into `$defs` under their FQNs instead of their serial names,
 * because subtypes of different sealed classes can have the same serial name (e.g. `classLike`).
 *
 * The FQNs of sealed subtypes are not available in descriptors, so [sealedClasses] must list all sealed classes
 * reachable from the [descriptor], and nothing else. Sealed classes must not have a `@SerialName`,
 * and their subtypes must have short one, to be used as discriminator values.
 *
 * Might be dropped in the future in case https://github.com/Kotlin/kotlinx-schema/issues/382 will be fixed somehow.
 */
internal fun generateSchemaToString(json: Json, descriptor: SerialDescriptor, sealedClasses: Collection<KClass<*>>): String {
    val sealedSubclassIds = sealedClasses.associate { sealedClass ->
        val sealedName = sealedClass.qualifiedName!!
        require(sealedClass.isSealed) { "'$sealedName' is not sealed" }
        require(sealedClass.findAnnotation<SerialName>() == null) { "Sealed class '$sealedName' must not have a '@SerialName'" }
        sealedName to sealedClass.sealedSubclasses.associate { subclass ->
            val subclassName = subclass.qualifiedName!!
            val serialName = requireNotNull(subclass.findAnnotation<SerialName>()?.value) {
                "Subclass '$subclassName' of '$sealedName' must have a short '@SerialName'"
            }
            serialName to subclassName
        }
    }
    val schema = SchemaBuilder(json.configuration.classDiscriminator, sealedSubclassIds).build(descriptor)
    return json.encodeToString(JsonSchema.serializer(), schema)
}

@OptIn(ExperimentalSerializationApi::class)
private class SchemaBuilder(
    private val classDiscriminator: String,
    // sealed class serial name -> subclass serial name (discriminator value) -> subclass definition ID
    private val sealedSubclassIds: Map<String, Map<String, String>>,
) {
    // definition ID -> the descriptor registered under it; used for checking uniqueness of generated IDs
    private val descriptors = mutableMapOf<String, SerialDescriptor>()
    private val definitions = linkedMapOf<String, PropertyDefinition>()

    fun build(root: SerialDescriptor): JsonSchema {
        require(root.kind == StructureKind.CLASS && !root.isNullable) { "The root must be a non-nullable class: $root" }
        val rootDefinition = classDefinition(root)
        return JsonSchema(
            schema = JSON_SCHEMA_ID_DRAFT202012,
            id = root.serialName,
            properties = rootDefinition.properties.orEmpty(),
            required = rootDefinition.required.orEmpty(),
            additionalProperties = rootDefinition.additionalProperties,
            defs = definitions,
        )
    }

    private fun convert(descriptor: SerialDescriptor): PropertyDefinition {
        return convertNonNullable(descriptor.nonNullOriginal, isNullable = descriptor.isNullable)
    }

    private fun convertNonNullable(descriptor: SerialDescriptor, isNullable: Boolean): PropertyDefinition {
        fun maybeNullableType(type: String): List<String> = if (isNullable) listOf(type, Types.NULL) else listOf(type)
        fun maybeNullableReference(reference: ReferencePropertyDefinition): PropertyDefinition {
            return if (isNullable) {
                OneOfPropertyDefinition(oneOf = listOf(StringPropertyDefinition(type = Types.NULL_TYPE), reference))
            } else {
                reference
            }
        }

        if (descriptor.isInline) {
            // inline classes are serialized as their only property
            val element = descriptor.getElementDescriptor(0)
            return convert(if (isNullable) element.nullable else element)
        }

        return when (val kind = descriptor.kind) {
            PrimitiveKind.STRING, PrimitiveKind.CHAR -> StringPropertyDefinition(
                type = maybeNullableType(Types.STRING)
            )
            PrimitiveKind.BOOLEAN -> BooleanPropertyDefinition(
                type = maybeNullableType(Types.BOOLEAN)
            )
            PrimitiveKind.BYTE, PrimitiveKind.SHORT, PrimitiveKind.INT, PrimitiveKind.LONG -> NumericPropertyDefinition(
                type = maybeNullableType(Types.INTEGER)
            )
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> NumericPropertyDefinition(
                type = maybeNullableType(Types.NUMBER)
            )

            StructureKind.LIST -> ArrayPropertyDefinition(
                type = maybeNullableType(Types.ARRAY),
                items = convert(descriptor.getElementDescriptor(0)),
            )
            StructureKind.MAP -> ObjectPropertyDefinition(
                type = maybeNullableType(Types.OBJECT),
                // index 0 = key descriptor; index 1 = value descriptor
                additionalProperties = AdditionalPropertiesSchema(convert(descriptor.getElementDescriptor(1))),
            )

            SerialKind.ENUM -> maybeNullableReference(
                referenceDefinition(descriptor) { enumDefinition(descriptor) }
            )
            StructureKind.CLASS, StructureKind.OBJECT -> maybeNullableReference(
                referenceDefinition(descriptor) { classDefinition(descriptor) }
            )
            PolymorphicKind.SEALED -> maybeNullableReference(
                referenceDefinition(descriptor) { sealedDefinition(descriptor) }
            )

            else -> error("Unsupported kind $kind of $descriptor")
        }
    }

    private fun enumDefinition(descriptor: SerialDescriptor): PropertyDefinition {
        return StringPropertyDefinition(
            type = Types.STRING_TYPE,
            enum = descriptor.elementNames.toList()
        )
    }

    private fun classDefinition(descriptor: SerialDescriptor, discriminator: String? = null): ObjectPropertyDefinition {
        val properties = mutableMapOf<String, PropertyDefinition>()
        val required = mutableListOf<String>()
        if (discriminator != null) {
            properties[classDiscriminator] = StringPropertyDefinition(constValue = JsonPrimitive(discriminator))
            required += classDiscriminator
        }
        for (index in 0 until descriptor.elementsCount) {
            val name = descriptor.getElementName(index)
            properties[name] = convert(descriptor.getElementDescriptor(index))
            if (!descriptor.isElementOptional(index)) required += name
        }
        return ObjectPropertyDefinition(
            type = Types.OBJECT_TYPE,
            properties = properties,
            required = required,
            additionalProperties = DenyAdditionalProperties,
        )
    }

    /**
     * [Sealed serializers][kotlinx.serialization.SealedClassSerializer] have `type` descriptor in index = 0,
     * and `value` descriptor in index = 1, which contains subclasses descriptors.
     */
    private fun sealedDefinition(descriptor: SerialDescriptor): PropertyDefinition {
        val subclassIds = sealedSubclassIds[descriptor.serialName]
            ?: error("No subclass definition IDs for sealed class ${descriptor.serialName}")

        return OneOfPropertyDefinition(
            oneOf = descriptor.getElementDescriptor(1).elementDescriptors.map { subclassDescriptor ->
                referenceDefinition(subclassDescriptor, id = subclassIds.getValue(subclassDescriptor.serialName)) {
                    classDefinition(subclassDescriptor, discriminator = subclassDescriptor.serialName)
                }
            }
        )
    }

    /**
     * Puts the definition of the [descriptor] into `$defs` under the [id], if it's not there yet, and returns a reference to it.
     */
    private fun referenceDefinition(
        descriptor: SerialDescriptor,
        id: String = descriptor.serialName,
        definition: () -> PropertyDefinition,
    ): ReferencePropertyDefinition {
        when (val registered = descriptors.putIfAbsent(id, descriptor)) {
            null -> {
                definitions[id] = ReferencePropertyDefinition() // placeholder to keep the order of definitions for recursive types
                definitions[id] = definition()
            }
            else -> check(registered == descriptor) {
                "Two different types have the same definition ID '$id': $registered and $descriptor"
            }
        }
        return ReferencePropertyDefinition(ref = REF_PREFIX + id)
    }
}
