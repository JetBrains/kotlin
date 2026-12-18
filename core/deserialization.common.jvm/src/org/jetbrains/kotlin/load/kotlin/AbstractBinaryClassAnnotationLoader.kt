/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.load.kotlin

import org.jetbrains.kotlin.SpecialJvmAnnotations
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.*
import org.jetbrains.kotlin.metadata.jvm.JvmProtoBuf.propertySignature
import org.jetbrains.kotlin.metadata.jvm.deserialization.ClassMapperLite
import org.jetbrains.kotlin.metadata.jvm.deserialization.JvmProtoBufUtil
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.protobuf.MessageLite
import org.jetbrains.kotlin.serialization.deserialization.AnnotatedCallableKind
import org.jetbrains.kotlin.serialization.deserialization.AnnotationLoader
import org.jetbrains.kotlin.serialization.deserialization.ProtoContainer

abstract class AbstractBinaryClassAnnotationLoader<A : Any, S : AbstractBinaryClassAnnotationLoader.AnnotationsContainer<A>>(
    protected val kotlinClassFinder: KotlinClassFinder
) : AnnotationLoader<A> {
    abstract val metadataVersion: MetadataVersion

    protected abstract fun getAnnotationsContainer(binaryClass: KotlinJvmBinaryClass): S

    protected abstract fun loadAnnotation(
        annotationClassId: ClassId,
        source: SourceElement,
        result: MutableList<A>
    ): KotlinJvmBinaryClass.AnnotationArgumentVisitor?

    abstract override fun loadAnnotation(proto: ProtoBuf.Annotation, nameResolver: NameResolver): A

    protected fun loadAnnotationIfNotSpecial(
        annotationClassId: ClassId,
        source: SourceElement,
        result: MutableList<A>
    ): KotlinJvmBinaryClass.AnnotationArgumentVisitor? {
        if (annotationClassId in SpecialJvmAnnotations.SPECIAL_ANNOTATIONS) return null

        return loadAnnotation(annotationClassId, source, result)
    }

    private fun ProtoContainer.Class.toBinaryClass(): KotlinJvmBinaryClass? =
        (source as? KotlinJvmBinarySourceElement)?.binaryClass

    protected open fun getCachedFileContent(kotlinClass: KotlinJvmBinaryClass): ByteArray? = null

    override fun loadClassAnnotations(container: ProtoContainer.Class): List<A> {
        if (noClassAnnotationsInBytecode(container.classProto.flags)) return emptyList()
        val kotlinClass = container.toBinaryClass() ?: error("Class for loading annotations is not found: ${container.debugFqName()}")

        val result = ArrayList<A>(1)

        kotlinClass.loadClassAnnotations(object : KotlinJvmBinaryClass.AnnotationVisitor {
            override fun visitAnnotation(classId: ClassId, source: SourceElement): KotlinJvmBinaryClass.AnnotationArgumentVisitor? {
                return loadAnnotationIfNotSpecial(classId, source, result)
            }

            override fun visitEnd() {
            }
        }, getCachedFileContent(kotlinClass))

        return result
    }

    override fun loadCallableAnnotations(container: ProtoContainer, proto: MessageLite, kind: AnnotatedCallableKind): List<A> {
        val flags = proto.getCallableAnnotationFlags(kind)
        if (noAnnotationsInBytecode(flags) && !maySynthesizeExtraCallableAnnotations(kind)) return emptyList()

        if (kind == AnnotatedCallableKind.PROPERTY) {
            return loadPropertyAnnotations(container, proto as ProtoBuf.Property, PropertyRelatedElement.PROPERTY)
        }

        val signature = getCallableSignature(proto, container.nameResolver, container.typeTable, kind) ?: return emptyList()
        return findClassAndLoadMemberAnnotations(container, signature)
    }

    abstract fun maySynthesizeExtraCallableAnnotations(kind: AnnotatedCallableKind): Boolean

    override fun loadPropertyBackingFieldAnnotations(container: ProtoContainer, proto: ProtoBuf.Property): List<A> =
        loadAnnotationsIfPresentInBytecode(proto.flags) {
            loadPropertyAnnotations(container, proto, PropertyRelatedElement.BACKING_FIELD)
        }

    override fun loadPropertyDelegateFieldAnnotations(container: ProtoContainer, proto: ProtoBuf.Property): List<A> =
        loadAnnotationsIfPresentInBytecode(proto.flags) {
            loadPropertyAnnotations(container, proto, PropertyRelatedElement.DELEGATE_FIELD)
        }

    private enum class PropertyRelatedElement {
        PROPERTY,
        BACKING_FIELD,
        DELEGATE_FIELD,
    }

    private fun loadPropertyAnnotations(container: ProtoContainer, proto: ProtoBuf.Property, element: PropertyRelatedElement): List<A> {
        val isConst = Flags.IS_CONST.get(proto.flags)
        val isMovedFromInterfaceCompanion = JvmProtoBufUtil.isMovedFromInterfaceCompanion(proto)
        val isStaticProperty = Flags.IS_STATIC_PROPERTY.get(proto.flags)
        if (element == PropertyRelatedElement.PROPERTY) {
            val syntheticFunctionSignature =
                getPropertySignature(proto, container.nameResolver, container.typeTable, synthetic = true) ?: return emptyList()
            return findClassAndLoadMemberAnnotations(
                container, syntheticFunctionSignature, property = true, isConst = isConst,
                isMovedFromInterfaceCompanion = isMovedFromInterfaceCompanion,
                isStaticProperty = isStaticProperty,
            )
        }

        val fieldSignature = getPropertyFieldSignature(
            proto = proto,
            nameResolver = container.nameResolver,
            typeTable = container.typeTable,
            delegateField = element == PropertyRelatedElement.DELEGATE_FIELD,
        ) ?: return emptyList()

        return findClassAndLoadMemberAnnotations(
            container, fieldSignature, property = true, field = true, isConst = isConst,
            isMovedFromInterfaceCompanion = isMovedFromInterfaceCompanion,
            isStaticProperty = isStaticProperty,
        )
    }

    override fun loadEnumEntryAnnotations(container: ProtoContainer, proto: ProtoBuf.EnumEntry): List<A> {
        val signature = MemberSignature.fromFieldNameAndDesc(
            container.nameResolver.getString(proto.name),
            ClassMapperLite.mapClass((container as ProtoContainer.Class).classId.asString())
        )
        return findClassAndLoadMemberAnnotations(container, signature)
    }

    private fun findClassAndLoadMemberAnnotations(
        container: ProtoContainer,
        signature: MemberSignature,
        property: Boolean = false,
        field: Boolean = false,
        isConst: Boolean? = null,
        isMovedFromInterfaceCompanion: Boolean = false,
        isStaticProperty: Boolean = false,
    ): List<A> {
        val specialCase = getSpecialCaseContainerClass(
            container,
            property,
            field,
            isConst,
            isMovedFromInterfaceCompanion,
            kotlinClassFinder, metadataVersion,
            isStaticProperty,
        )
        return specialCase
            ?.let { getAnnotationsContainer(it).memberAnnotations[signature] }
            ?: (container as? ProtoContainer.Class)?.toBinaryClass()?.let(::getAnnotationsContainer)?.memberAnnotations[signature]
            ?: listOf()
    }

    override fun loadValueParameterAnnotations(
        container: ProtoContainer,
        callableProto: MessageLite,
        kind: AnnotatedCallableKind,
        parameterIndex: Int,
        proto: ProtoBuf.ValueParameter,
    ): List<A> = loadAnnotationsIfPresentInBytecode(proto.flags) {
        loadParameterAnnotations(container, callableProto, kind, parameterIndex + computeJvmParameterIndexShift(container, callableProto))
    }

    private fun computeJvmParameterIndexShift(container: ProtoContainer, message: MessageLite): Int {
        return message.contextParameterCount + when (message) {
            is ProtoBuf.Function -> if (message.hasReceiver()) 1 else 0
            is ProtoBuf.Property -> if (message.hasReceiver()) 1 else 0
            is ProtoBuf.Constructor -> when {
                (container as ProtoContainer.Class).kind == ProtoBuf.Class.Kind.ENUM_CLASS -> 2
                container.isInner -> 1
                else -> 0
            }
            else -> throw UnsupportedOperationException("Unsupported message: ${message::class.java}")
        }
    }

    override fun loadExtensionReceiverParameterAnnotations(
        container: ProtoContainer, proto: MessageLite, kind: AnnotatedCallableKind,
    ): List<A> =
        loadParameterAnnotations(container, proto, kind, proto.contextParameterCount)

    override fun loadContextParameterAnnotations(
        container: ProtoContainer,
        callableProto: MessageLite,
        kind: AnnotatedCallableKind,
        parameterIndex: Int,
        proto: ProtoBuf.ValueParameter?,
    ): List<A> =
        loadAnnotationsIfPresentInBytecode(proto?.flags ?: 0) {
            loadParameterAnnotations(container, callableProto, kind, parameterIndex)
        }

    private fun loadParameterAnnotations(
        container: ProtoContainer, callableProto: MessageLite, kind: AnnotatedCallableKind, parameterIndex: Int,
    ): List<A> {
        val methodSignature = getCallableSignature(callableProto, container.nameResolver, container.typeTable, kind) ?: return emptyList()
        val paramSignature = MemberSignature.fromMethodSignatureAndParameterIndex(methodSignature, parameterIndex)
        return findClassAndLoadMemberAnnotations(container, paramSignature)
    }

    private val MessageLite.contextParameterCount: Int
        get() = when (this) {
            is ProtoBuf.Function -> contextParameterCount
            is ProtoBuf.Property -> contextParameterCount
            else -> 0
        }

    private fun MessageLite.getCallableAnnotationFlags(kind: AnnotatedCallableKind) = when (this) {
        is ProtoBuf.Constructor -> flags
        is ProtoBuf.Function -> flags
        is ProtoBuf.Property -> getPropertyFlags(kind)
        else -> 0
    }

    private fun ProtoBuf.Property.getPropertyFlags(kind: AnnotatedCallableKind) = when (kind) {
        AnnotatedCallableKind.PROPERTY_GETTER -> if (hasGetterFlags()) getterFlags else flags
        AnnotatedCallableKind.PROPERTY_SETTER -> if (hasSetterFlags()) setterFlags else flags
        else -> flags
    }

    private fun loadAnnotationsIfPresentInBytecode(flags: Int, loadAnnotations: () -> List<A>): List<A> =
        if (noAnnotationsInBytecode(flags)) emptyList() else loadAnnotations()

    private fun noAnnotationsInBytecode(flags: Int): Boolean =
        !Flags.HAS_ANNOTATIONS.get(flags)

    protected open fun noClassAnnotationsInBytecode(classFlags: Int): Boolean =
        noAnnotationsInBytecode(classFlags)

    override fun loadTypeAnnotations(proto: ProtoBuf.Type, nameResolver: NameResolver): List<A> {
        return proto.annotationList.map { loadAnnotation(it, nameResolver) }
    }

    override fun loadTypeParameterAnnotations(proto: ProtoBuf.TypeParameter, nameResolver: NameResolver): List<A> {
        return proto.annotationList.map { loadAnnotation(it, nameResolver) }
    }

    protected fun findClassWithAnnotationsAndInitializers(
        container: ProtoContainer, specialCase: KotlinJvmBinaryClass?
    ): KotlinJvmBinaryClass? {
        return when {
            specialCase != null -> specialCase
            container is ProtoContainer.Class -> container.toBinaryClass()
            else -> null
        }
    }

    protected fun getCallableSignature(
        proto: MessageLite,
        nameResolver: NameResolver,
        typeTable: TypeTable,
        kind: AnnotatedCallableKind,
        requireHasFieldFlagForField: Boolean = false
    ): MemberSignature? {
        return when (proto) {
            is ProtoBuf.Constructor -> {
                MemberSignature.fromJvmMemberSignature(
                    JvmProtoBufUtil.getJvmConstructorSignature(proto, nameResolver, typeTable) ?: return null
                )
            }
            is ProtoBuf.Function -> {
                MemberSignature.fromJvmMemberSignature(JvmProtoBufUtil.getJvmMethodSignature(proto, nameResolver, typeTable) ?: return null)
            }
            is ProtoBuf.Property -> {
                val signature = proto.getExtensionOrNull(propertySignature) ?: return null
                when (kind) {
                    AnnotatedCallableKind.PROPERTY_GETTER ->
                        if (signature.hasGetter()) MemberSignature.fromMethod(nameResolver, signature.getter) else null
                    AnnotatedCallableKind.PROPERTY_SETTER ->
                        if (signature.hasSetter()) MemberSignature.fromMethod(nameResolver, signature.setter) else null
                    AnnotatedCallableKind.PROPERTY ->
                        getPropertySignature(proto, nameResolver, typeTable, true, true, requireHasFieldFlagForField)
                    else -> null
                }
            }
            else -> null
        }
    }

    protected fun isImplicitRepeatableContainer(classId: ClassId): Boolean {
        if (classId.outerClassId == null ||
            classId.shortClassName.asString() != JvmAbi.REPEATABLE_ANNOTATION_CONTAINER_NAME
        ) return false

        val klass = kotlinClassFinder.findKotlinClass(classId, metadataVersion)
        return klass != null && SpecialJvmAnnotations.isAnnotatedWithContainerMetaAnnotation(klass)
    }

    abstract class AnnotationsContainer<out A> {
        abstract val memberAnnotations: Map<MemberSignature, List<A>>
    }

    companion object {
        /**
         * Rules for `$annotations` methods are as follows:
         *  - For annotation classes, both companion consts and annotation parameters go to `$DefaultImpls`.
         *  - For interfaces, companion properties always go to the interface itself.
         *  - For interfaces, instance properties go to `$DefaultImpls` if `-jvm-default=enable|disable`.
         *  - For interfaces, instance properties go to the interface itself if `-jvm-default=no-compatibility`.
         *
         *  Note, however, that this function returns `false` for annotation parameters. This is intentional:
         *  the compiler does not load annotations on annotation parameters by default (it only does it under
         *  `LanguageFeature.JvmLoadAnnotationsOnAnnotationProperties`), so for consistency we do the same
         *  here.
         *
         *  This function does not consider compatibility mode of the interface so it can return `true` when in fact
         *  the method is not moved there. It is safe: if compatibility is off, there are no `$annotations` methods
         *  in the `$DefaultImpls` so the subsequent lookup will return `null` anyway.
         *
         *  Vice versa, [isStaticProperty] is important. Consider
         *  ```kotlin
         * annotation class MarkInstance
         * annotation class MarkCompanion
         *
         * interface I {
         *     @MarkInstance
         *     val x: Int
         *
         *     companion {
         *         @MarkCompanion
         *         const val X = 42
         *     }
         * }
         * ```
         *
         * Here, `$DefaultImpls` _does_ contain "conflicting" `getX$annotations` which confuses the reader of `I.X`.
         */
        private fun ProtoContainer.Class.isInDefaultImpls(isStaticProperty: Boolean, field: Boolean): Boolean = when (kind) {
            INTERFACE -> !isStaticProperty
            ANNOTATION_CLASS -> isStaticProperty && !field
            else -> false
        }

        fun getSpecialCaseContainerClass(
            container: ProtoContainer,
            property: Boolean,
            field: Boolean,
            isConst: Boolean?,
            isMovedFromInterfaceCompanion: Boolean,
            kotlinClassFinder: KotlinClassFinder,
            metadataVersion: MetadataVersion,
            isStaticProperty: Boolean,
        ): KotlinJvmBinaryClass? {
            if (property) {
                checkNotNull(isConst) { "isConst should not be null for property (container=$container)" }
                if (container is ProtoContainer.Class && container.isInDefaultImpls(isStaticProperty, field)) {
                    return kotlinClassFinder.findKotlinClass(
                        container.classId.createNestedClassId(Name.identifier(JvmAbi.DEFAULT_IMPLS_CLASS_NAME)),
                        metadataVersion
                    )
                }
                if (isConst && container is ProtoContainer.Package) {
                    // Const properties in multifile classes are generated into the facade class
                    val facadeClassName = (container.source as? JvmPackagePartSource)?.facadeClassName
                    if (facadeClassName != null) {
                        // Converting '/' to '.' is fine here because the facade class has a top level ClassId
                        return kotlinClassFinder.findKotlinClass(
                            ClassId.topLevel(FqName(facadeClassName.internalName.replace('/', '.'))),
                            metadataVersion
                        )
                    }
                }
            }
            if (field && container is ProtoContainer.Class && container.kind == ProtoBuf.Class.Kind.COMPANION_OBJECT) {
                val outerClass = container.outerClass
                if (outerClass != null &&
                    (outerClass.kind == ProtoBuf.Class.Kind.CLASS || outerClass.kind == ProtoBuf.Class.Kind.ENUM_CLASS ||
                            (isMovedFromInterfaceCompanion &&
                                    (outerClass.kind == ProtoBuf.Class.Kind.INTERFACE ||
                                            outerClass.kind == ProtoBuf.Class.Kind.ANNOTATION_CLASS)))
                ) {
                    // Backing fields of properties of a companion object in a class are generated in the outer class
                    return (outerClass.source as? KotlinJvmBinarySourceElement)?.binaryClass
                }
            }
            if (container is ProtoContainer.Package && container.source is JvmPackagePartSource) {
                val jvmPackagePartSource = container.source as JvmPackagePartSource

                return jvmPackagePartSource.knownJvmBinaryClass
                    ?: kotlinClassFinder.findKotlinClass(jvmPackagePartSource.classId, metadataVersion)
            }
            return null
        }
    }
}

class AnnotationsContainerWithConstants<out A, out C>(
    override val memberAnnotations: Map<MemberSignature, List<A>>,
    val propertyConstants: Map<MemberSignature, C>,
    val annotationParametersDefaultValues: Map<MemberSignature, C>
) : AbstractBinaryClassAnnotationLoader.AnnotationsContainer<A>()

fun getPropertyFieldSignature(
    proto: ProtoBuf.Property,
    nameResolver: NameResolver,
    typeTable: TypeTable,
    delegateField: Boolean,
): MemberSignature? {
    val fieldSignature = getPropertySignature(proto, nameResolver, typeTable, field = true) ?: return null

    // TODO: check delegate presence in some other way
    val isDelegated = JvmAbi.DELEGATED_PROPERTY_NAME_SUFFIX in fieldSignature.signature
    return fieldSignature.takeIf { isDelegated == delegateField }
}

fun getPropertySignature(
    proto: ProtoBuf.Property,
    nameResolver: NameResolver,
    typeTable: TypeTable,
    field: Boolean = false,
    synthetic: Boolean = false,
    requireHasFieldFlagForField: Boolean = true
): MemberSignature? {
    val signature = proto.getExtensionOrNull(propertySignature) ?: return null

    if (field) {
        val fieldSignature =
            JvmProtoBufUtil.getJvmFieldSignature(proto, nameResolver, typeTable, requireHasFieldFlagForField) ?: return null
        return MemberSignature.fromJvmMemberSignature(fieldSignature)
    } else if (synthetic && signature.hasSyntheticMethod()) {
        return MemberSignature.fromMethod(nameResolver, signature.syntheticMethod)
    }

    return null
}
