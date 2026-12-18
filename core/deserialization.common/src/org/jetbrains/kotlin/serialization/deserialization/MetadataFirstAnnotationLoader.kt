/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.serialization.deserialization

import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.NameResolver
import org.jetbrains.kotlin.protobuf.MessageLite

/**
 * Loads the annotations of a declaration from its annotation list in the metadata, and from [fallback] when the list is empty:
 * metadata written without annotations in these lists keeps them elsewhere, e.g. in protocol extensions or in the JVM bytecode.
 */
abstract class MetadataFirstAnnotationLoader<out A : Any> : AnnotationLoader<A> {
    protected abstract val fallback: AnnotationLoader<A>

    override fun loadClassAnnotations(container: ProtoContainer.Class): List<A> =
        loadFromMetadata(container.classProto.annotationList, container.nameResolver)
            ?: fallback.loadClassAnnotations(container)

    override fun loadCallableAnnotations(container: ProtoContainer, proto: MessageLite, kind: AnnotatedCallableKind): List<A> {
        val annotations = when (proto) {
            is ProtoBuf.Constructor -> proto.annotationList
            is ProtoBuf.Function -> proto.annotationList
            is ProtoBuf.Property -> when (kind) {
                AnnotatedCallableKind.PROPERTY -> proto.annotationList
                AnnotatedCallableKind.PROPERTY_GETTER -> proto.getterAnnotationList
                AnnotatedCallableKind.PROPERTY_SETTER -> proto.setterAnnotationList
                else -> error("Unsupported callable kind with property proto")
            }
            else -> error("Unknown message: $proto")
        }

        return loadFromMetadata(annotations, container.nameResolver)
            ?: fallback.loadCallableAnnotations(container, proto, kind)
    }

    override fun loadPropertyBackingFieldAnnotations(container: ProtoContainer, proto: ProtoBuf.Property): List<A> =
        loadFromMetadata(proto.backingFieldAnnotationList, container.nameResolver)
            ?: fallback.loadPropertyBackingFieldAnnotations(container, proto)

    override fun loadPropertyDelegateFieldAnnotations(container: ProtoContainer, proto: ProtoBuf.Property): List<A> =
        loadFromMetadata(proto.delegateFieldAnnotationList, container.nameResolver)
            ?: fallback.loadPropertyDelegateFieldAnnotations(container, proto)

    override fun loadEnumEntryAnnotations(container: ProtoContainer, proto: ProtoBuf.EnumEntry): List<A> =
        loadFromMetadata(proto.annotationList, container.nameResolver)
            ?: fallback.loadEnumEntryAnnotations(container, proto)

    override fun loadValueParameterAnnotations(
        container: ProtoContainer,
        callableProto: MessageLite,
        kind: AnnotatedCallableKind,
        parameterIndex: Int,
        proto: ProtoBuf.ValueParameter,
    ): List<A> =
        loadFromMetadata(proto.annotationList, container.nameResolver)
            ?: fallback.loadValueParameterAnnotations(container, callableProto, kind, parameterIndex, proto)

    override fun loadExtensionReceiverParameterAnnotations(
        container: ProtoContainer,
        proto: MessageLite,
        kind: AnnotatedCallableKind,
    ): List<A> {
        val annotations = when (proto) {
            is ProtoBuf.Function -> proto.extensionReceiverAnnotationList
            is ProtoBuf.Property -> when (kind) {
                AnnotatedCallableKind.PROPERTY, AnnotatedCallableKind.PROPERTY_GETTER, AnnotatedCallableKind.PROPERTY_SETTER ->
                    proto.extensionReceiverAnnotationList
                else -> error("Unsupported callable kind with property proto for receiver annotations: $kind")
            }
            else -> error("Unknown message: $proto")
        }

        return loadFromMetadata(annotations, container.nameResolver)
            ?: fallback.loadExtensionReceiverParameterAnnotations(container, proto, kind)
    }

    override fun loadContextParameterAnnotations(
        container: ProtoContainer,
        callableProto: MessageLite,
        kind: AnnotatedCallableKind,
        parameterIndex: Int,
        proto: ProtoBuf.ValueParameter?,
    ): List<A> =
        proto?.let { loadFromMetadata(it.annotationList, container.nameResolver) }
            ?: fallback.loadContextParameterAnnotations(container, callableProto, kind, parameterIndex, proto)

    override fun loadTypeAnnotations(proto: ProtoBuf.Type, nameResolver: NameResolver): List<A> =
        loadFromMetadata(proto.annotationList, nameResolver)
            ?: fallback.loadTypeAnnotations(proto, nameResolver)

    override fun loadTypeParameterAnnotations(proto: ProtoBuf.TypeParameter, nameResolver: NameResolver): List<A> =
        loadFromMetadata(proto.annotationList, nameResolver)
            ?: fallback.loadTypeParameterAnnotations(proto, nameResolver)

    /**
     * Returns `null` for empty [annotations], so that the caller falls back to [fallback].
     */
    private fun loadFromMetadata(annotations: List<ProtoBuf.Annotation>, nameResolver: NameResolver): List<A>? =
        if (annotations.isEmpty()) null else annotations.map { loadAnnotation(it, nameResolver) }
}
