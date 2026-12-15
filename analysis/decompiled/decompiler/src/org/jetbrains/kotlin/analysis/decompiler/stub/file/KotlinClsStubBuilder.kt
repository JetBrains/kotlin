/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.decompiler.stub.file

import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.compiled.ClsStubBuilder
import com.intellij.psi.stubs.PsiFileStub
import com.intellij.util.indexing.FileContent
import org.jetbrains.kotlin.SpecialJvmAnnotations
import org.jetbrains.kotlin.analysis.decompiler.psi.text.createIncompatibleMetadataVersionDecompiledText
import org.jetbrains.kotlin.analysis.decompiler.stub.*
import org.jetbrains.kotlin.constant.*
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.kotlin.load.kotlin.*
import org.jetbrains.kotlin.load.kotlin.header.KotlinClassHeader
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.*
import org.jetbrains.kotlin.metadata.jvm.JvmProtoBuf
import org.jetbrains.kotlin.metadata.jvm.deserialization.JvmProtoBufUtil
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.protobuf.MessageLite
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.stubs.KotlinStubVersions
import org.jetbrains.kotlin.psi.stubs.impl.createConstantValue
import org.jetbrains.kotlin.serialization.deserialization.AnnotatedCallableKind
import org.jetbrains.kotlin.serialization.deserialization.MetadataFirstAnnotationLoader
import org.jetbrains.kotlin.serialization.deserialization.ProtoContainer
import org.jetbrains.kotlin.serialization.deserialization.getClassId
import org.jetbrains.kotlin.serialization.deserialization.getName
import org.jetbrains.kotlin.storage.LockBasedStorageManager

internal object KotlinClsStubBuilder : ClsStubBuilder() {
    override fun getStubVersion(): Int = KotlinStubVersions.CLASSFILE_STUB_VERSION

    override fun buildFileStub(content: FileContent): PsiFileStub<*>? {
        val virtualFile = content.file

        if (ClsClassFinder.isKotlinInternalCompiledFile(virtualFile, content.content)) {
            return null
        }

        if (isVersioned(virtualFile)) {
            // Kotlin can't build stubs for versioned class files, because list of versioned inner classes
            // might be incomplete
            return null
        }

        return doBuildFileStub(virtualFile, content.content)
    }

    private fun doBuildFileStub(file: VirtualFile, fileContent: ByteArray): PsiFileStub<KtFile>? {
        val kotlinClass = ClsKotlinBinaryClassCache.getInstance().getKotlinBinaryClass(file, fileContent)
            ?: error("Can't find binary class for Kotlin file: $file")
        val header = kotlinClass.classHeader
        val classId = kotlinClass.classId
        val packageFqName = header.packageName?.let { FqName(it) } ?: classId.packageFqName

        if (!header.metadataVersion.isCompatibleWithCurrentCompilerVersion()) {
            return createIncompatibleAbiVersionFileStub(createIncompatibleMetadataVersionDecompiledText(header.metadataVersion))
        }

        val components = createStubBuilderComponents(file, packageFqName, fileContent, header.metadataVersion)
        if (header.kind == KotlinClassHeader.Kind.MULTIFILE_CLASS) {
            val partFiles = ClsClassFinder.findMultifileClassParts(file, classId, header.multifilePartNames)
            return createMultifileClassStub(
                packageFqName = packageFqName,
                partFiles = partFiles,
                jvmFqName = classId.asSingleFqName(),
                components = components,
            )
        }

        val annotationData = header.data
        if (annotationData == null) {
            LOG.error("Corrupted kotlin header for file ${file.name}")
            return null
        }
        val strings = header.strings
        if (strings == null) {
            LOG.error("String table not found in file ${file.name}")
            return null
        }
        @OptIn(ClassIdBasedLocality::class)
        return when (header.kind) {
            KotlinClassHeader.Kind.CLASS -> {
                if (classId.isLocal) return null
                val [nameResolver, classProto] = JvmProtoBufUtil.readClassDataFrom(annotationData, strings)
                if (Flags.VISIBILITY.get(classProto.flags) == ProtoBuf.Visibility.LOCAL) {
                    // Older Kotlin compiler versions didn't put 'INNERCLASS' attributes in some cases (e.g. for cross-inline lambdas),
                    // so 'ClassFileViewProvider.isInnerClass()' pre-check won't find them (EA-105730).
                    // Example: `Timer().schedule(1000) { foo () }`.
                    return null
                }

                val context = components.createContext(
                    nameResolver,
                    packageFqName,
                    TypeTable(classProto.typeTable),
                    VersionRequirementTable.create(classProto.versionRequirementTable),
                    packagePartClassFileMajorVersion = null,
                )
                createTopLevelClassStub(classId, classProto, KotlinJvmBinarySourceElement(kotlinClass), context, header.isScript)
            }
            KotlinClassHeader.Kind.FILE_FACADE, KotlinClassHeader.Kind.MULTIFILE_CLASS_PART -> {
                val [nameResolver, packageProto] = JvmProtoBufUtil.readPackageDataFrom(annotationData, strings)
                val context = components.createContext(
                    nameResolver,
                    packageFqName,
                    TypeTable(packageProto.typeTable),
                    VersionRequirementTable.create(packageProto.versionRequirementTable),
                    packagePartClassFileMajorVersion = kotlinClass.classFileMajorVersion,
                )
                val facadeFqName = packageFqName.child(classId.shortClassName)
                createFileFacadeStub(
                    packageFqName = packageFqName,
                    packageProto = packageProto,
                    facadeFqName = facadeFqName,
                    jvmFqName = classId.asSingleFqName(),
                    c = context,
                )
            }
            else -> throw IllegalStateException("Should have processed " + file.path + " with header $header")
        }
    }

    private fun createStubBuilderComponents(
        file: VirtualFile,
        packageFqName: FqName,
        fileContent: ByteArray,
        metadataVersion: MetadataVersion
    ): ClsStubBuilderComponents {
        val classFinder = DirectoryBasedClassFinder(file.parent!!, packageFqName)
        val classDataFinder = DirectoryBasedDataFinder(classFinder, LOG, metadataVersion)
        val annotationLoader = JvmClsAnnotationLoader(classFinder, file, fileContent, metadataVersion)
        return ClsStubBuilderComponents(classDataFinder, annotationLoader, file)
    }

    private val LOG = logger<KotlinClsStubBuilder>()

    // Archive separator + META-INF + versions
    private const val VERSIONED_PATH_MARKER = "!/META-INF/versions/"

    fun isVersioned(virtualFile: VirtualFile): Boolean = VERSIONED_PATH_MARKER in virtualFile.path
}

/**
 * Loads the annotations of declarations from the metadata when it has them, and from the bytecode otherwise, as
 * `JvmBinaryAnnotationDeserializer` does. Only the metadata keeps unsigned arguments unsigned: the bytecode stores them as
 * their underlying signed primitives. Libraries compiled without `AnnotationsInMetadata` (before 2.4 by default) have no
 * annotations in the metadata.
 */
private class JvmClsAnnotationLoader(
    kotlinClassFinder: KotlinClassFinder,
    cachedFile: VirtualFile,
    cachedFileContent: ByteArray,
    metadataVersion: MetadataVersion,
) : MetadataFirstAnnotationLoader<AnnotationWithArgs>(), ClsAnnotationLoader {
    override val fallback = JvmClsBytecodeAnnotationLoader(kotlinClassFinder, cachedFile, cachedFileContent, metadataVersion)

    /**
     * Adds `@kotlin.jvm.Throws`, which the metadata doesn't have: it has the source retention and is synthesized from the
     * `Exceptions` attribute of the method. The property annotations of annotation parameters aren't read from the metadata,
     * as the compiler reads them only under `JvmLoadAnnotationsOnAnnotationProperties`; the bytecode lookup doesn't find them.
     */
    override fun loadCallableAnnotations(
        container: ProtoContainer,
        proto: MessageLite,
        kind: AnnotatedCallableKind,
    ): List<AnnotationWithArgs> {
        val annotations = if (kind == PROPERTY && proto is ProtoBuf.Property && isAnnotationParameter(container, proto)) {
            fallback.loadCallableAnnotations(container, proto, kind)
        } else {
            super.loadCallableAnnotations(container, proto, kind)
        }

        val throwsAnnotation = fallback.loadThrowsAnnotation(container, proto, kind) ?: return annotations
        return annotations + throwsAnnotation
    }

    override fun loadPropertyBackingFieldAnnotations(container: ProtoContainer, proto: ProtoBuf.Property): List<AnnotationWithArgs> =
        if (hasField(container, proto, delegateField = false)) super.loadPropertyBackingFieldAnnotations(container, proto) else emptyList()

    override fun loadPropertyDelegateFieldAnnotations(container: ProtoContainer, proto: ProtoBuf.Property): List<AnnotationWithArgs> =
        if (hasField(container, proto, delegateField = true)) super.loadPropertyDelegateFieldAnnotations(container, proto) else emptyList()

    private fun hasField(container: ProtoContainer, proto: ProtoBuf.Property, delegateField: Boolean): Boolean =
        getPropertyFieldSignature(
            proto = proto,
            nameResolver = container.nameResolver,
            typeTable = container.typeTable,
            delegateField = delegateField,
        ) != null

    override fun loadAnnotation(proto: ProtoBuf.Annotation, nameResolver: NameResolver): AnnotationWithArgs =
        fallback.loadAnnotation(proto, nameResolver)

    override fun loadPropertyInitializer(container: ProtoContainer, proto: ProtoBuf.Property): ConstantValue<*>? =
        fallback.loadPropertyInitializer(container, proto)
}

/**
 * Whether [proto] is a parameter of an annotation class, as opposed to a property of its companion.
 */
private fun isAnnotationParameter(container: ProtoContainer, proto: ProtoBuf.Property): Boolean =
    container is ProtoContainer.Class
            && container.kind == ProtoBuf.Class.Kind.ANNOTATION_CLASS
            && !Flags.IS_STATIC_PROPERTY.get(proto.flags)

private class JvmClsBytecodeAnnotationLoader(
    kotlinClassFinder: KotlinClassFinder,
    private val cachedFile: VirtualFile,
    private val cachedFileContent: ByteArray,
    override val metadataVersion: MetadataVersion
) : AbstractBinaryClassAnnotationLoader<AnnotationWithArgs, AnnotationsContainerWithConstants<AnnotationWithArgs, ConstantValue<*>>>(
    kotlinClassFinder
) {

    private class CachedData(
        val container: AnnotationsContainerWithConstants<AnnotationWithArgs, ConstantValue<*>>,
        val fieldInitializers: Map<Name, ConstantValue<*>>,
        val annotationDefaults: Map<Name, ConstantValue<*>>,
        val throwsAnnotations: Map<MemberSignature, AnnotationWithArgs>,
    )

    private val storage =
        LockBasedStorageManager.NO_LOCKS.createMemoizedFunction<KotlinJvmBinaryClass, CachedData> { kotlinClass ->
            loadAnnotationsAndInitializers(kotlinClass)
        }

    override fun getAnnotationsContainer(binaryClass: KotlinJvmBinaryClass): AnnotationsContainerWithConstants<AnnotationWithArgs, ConstantValue<*>> {
        return storage(binaryClass).container
    }

    // @kotlin.jvm.Throws is synthesized separately, see loadThrowsAnnotation
    override fun maySynthesizeExtraCallableAnnotations(kind: AnnotatedCallableKind): Boolean = false

    /**
     * Returns `@kotlin.jvm.Throws` synthesized from the `Exceptions` attribute of the method of [proto].
     */
    fun loadThrowsAnnotation(container: ProtoContainer, proto: MessageLite, kind: AnnotatedCallableKind): AnnotationWithArgs? {
        if (kind == PROPERTY) return null

        val signature = getCallableSignature(proto, container.nameResolver, container.typeTable, kind) ?: return null
        val specialCase = getSpecialCaseContainerClass(
            container = container,
            property = false,
            field = false,
            isConst = null,
            isMovedFromInterfaceCompanion = false,
            kotlinClassFinder = kotlinClassFinder,
            metadataVersion = metadataVersion,
            isStaticProperty = false,
        )
        val kotlinClass = findClassWithAnnotationsAndInitializers(container, specialCase) ?: return null
        return storage(kotlinClass).throwsAnnotations[signature]
    }

    /**
     * The JVM backend adds `@kotlin.jvm.JvmInline` to inline classes, which their `HAS_ANNOTATIONS` flag doesn't account for, so the
     * bytecode of a value class is read even without the flag, as `JvmBinaryAnnotationDeserializer` does.
     */
    override fun noClassAnnotationsInBytecode(classFlags: Int): Boolean =
        super.noClassAnnotationsInBytecode(classFlags) && !Flags.IS_VALUE_CLASS.get(classFlags)

    fun loadPropertyInitializer(container: ProtoContainer, proto: ProtoBuf.Property): ConstantValue<*>? {
        val initializer = loadStoredPropertyInitializer(container, proto) ?: return null
        return normalizePropertyInitializer(initializer, proto.returnType(container.typeTable), container.nameResolver)
    }

    private fun loadStoredPropertyInitializer(container: ProtoContainer, proto: ProtoBuf.Property): ConstantValue<*>? {
        val specialCase = getSpecialCaseContainerClass(
            container, property = true, field = true,
            isConst = Flags.IS_CONST.get(proto.flags),
            isMovedFromInterfaceCompanion = JvmProtoBufUtil.isMovedFromInterfaceCompanion(proto),
            kotlinClassFinder, metadataVersion,
            isStaticProperty = Flags.IS_STATIC_PROPERTY.get(proto.flags),
        )
        val kotlinClass = findClassWithAnnotationsAndInitializers(container, specialCase) ?: return null
        val cached = storage(kotlinClass)
        val callableName = container.nameResolver.getName(proto.name)

        // Annotation default — only for annotation class properties
        if (isAnnotationParameter(container, proto)) {
            val getterName = proto.getExtensionOrNull(JvmProtoBuf.propertySignature)
                ?.let { if (it.hasGetter()) container.nameResolver.getName(it.getter.name) else null }
            return getterName?.let { cached.annotationDefaults[it] }
        }

        // Field initializer (regular properties) — match by property name
        return cached.fieldInitializers[callableName]
    }

    override fun getCachedFileContent(kotlinClass: KotlinJvmBinaryClass): ByteArray? {
        if ((kotlinClass as? VirtualFileKotlinClass)?.file == cachedFile) {
            return cachedFileContent
        }
        return null
    }

    override fun loadAnnotation(proto: ProtoBuf.Annotation, nameResolver: NameResolver): AnnotationWithArgs {
        val args = proto.argumentList.associate { nameResolver.getName(it.nameId) to createConstantValue(it.value, nameResolver) }
        return AnnotationWithArgs(nameResolver.getClassId(proto.id), args)
    }

    override fun loadAnnotation(
        annotationClassId: ClassId, source: SourceElement, result: MutableList<AnnotationWithArgs>
    ): KotlinJvmBinaryClass.AnnotationArgumentVisitor = object : KotlinJvmAnnotationArgumentsCollector() {
        override fun visitEnd() {
            when {
                isRepeatableWithImplicitContainer(annotationClassId, args) -> {
                    // do not add `java.lang.annotation.Repeatable` to stub for a repeatable annotation class
                }
                !isImplicitRepeatableContainer(annotationClassId) -> {
                    result.add(AnnotationWithArgs(annotationClassId, args))
                }
                else -> {
                    extractRepeatableAnnotationsFromRepeatableContainer()
                }
            }
        }

        private fun isRepeatableWithImplicitContainer(annotationClassId: ClassId, arguments: Map<Name, ConstantValue<*>>): Boolean {
            if (annotationClassId != SpecialJvmAnnotations.JAVA_LANG_ANNOTATION_REPEATABLE) return false

            val containerKClassValue = arguments[JvmAnnotationNames.DEFAULT_ANNOTATION_MEMBER_NAME] as? KClassValue ?: return false
            return isImplicitRepeatableContainer((containerKClassValue.value as KClassValue.Value.NormalClass).classId)
        }

        private fun extractRepeatableAnnotationsFromRepeatableContainer() {
            val arrayValue = args[Name.identifier("value")] as? ArrayValue ?: return
            for (annotationValue in arrayValue.value) {
                if (annotationValue !is AnnotationValue) continue
                val value = annotationValue.value
                result += AnnotationWithArgs(value.classId, value.argumentsMapping)
            }
        }
    }

    private fun loadAnnotationsAndInitializers(kotlinClass: KotlinJvmBinaryClass): CachedData {
        val memberAnnotations = HashMap<MemberSignature, MutableList<AnnotationWithArgs>>()
        val fieldInitializers = HashMap<Name, ConstantValue<*>>()
        val annotationDefaults = HashMap<Name, ConstantValue<*>>()
        val throwsAnnotations = HashMap<MemberSignature, AnnotationWithArgs>()

        ProgressManager.checkCanceled()
        kotlinClass.visitMembers(object : KotlinJvmBinaryClass.MemberVisitor {
            override fun visitMethod(name: Name, desc: String, exceptions: List<ClassId>): KotlinJvmBinaryClass.MethodAnnotationVisitor {
                ProgressManager.checkCanceled()

                val signature = MemberSignature.fromMethodNameAndDesc(name.asString(), desc)
                if (exceptions.isNotEmpty()) {
                    throwsAnnotations[signature] = AnnotationWithArgs(
                        JvmStandardClassIds.Annotations.Throws,
                        mapOf(Name.identifier("exceptionClasses") to ArrayValue(exceptions.map { KClassValue(it, arrayDimensions = 0) })),
                    )
                }

                return AnnotationVisitorForMethod(methodName = name, signature = signature)
            }

            override fun visitField(name: Name, desc: String, initializer: Any?): KotlinJvmBinaryClass.AnnotationVisitor {
                ProgressManager.checkCanceled()

                if (initializer != null) {
                    fieldInitializers[name] = createConstantValue(normalizeFieldInitializer(desc, initializer))
                }

                val signature = MemberSignature.fromFieldNameAndDesc(name.asString(), desc)
                return MemberAnnotationVisitor(signature)
            }

            inner class AnnotationVisitorForMethod(
                private val methodName: Name,
                signature: MemberSignature,
            ) : MemberAnnotationVisitor(signature),
                KotlinJvmBinaryClass.MethodAnnotationVisitor {

                override fun visitParameterAnnotation(
                    index: Int, classId: ClassId, source: SourceElement
                ): KotlinJvmBinaryClass.AnnotationArgumentVisitor? {
                    val paramSignature = MemberSignature.fromMethodSignatureAndParameterIndex(signature, index)
                    var result = memberAnnotations[paramSignature]
                    if (result == null) {
                        result = ArrayList()
                        memberAnnotations[paramSignature] = result
                    }
                    return loadAnnotationIfNotSpecial(classId, source, result)
                }

                override fun visitAnnotationMemberDefaultValue(): KotlinJvmBinaryClass.AnnotationArgumentVisitor {
                    return object : KotlinJvmAnnotationArgumentsCollector() {
                        override fun visitEnd() {
                            val value = args.values.firstOrNull()
                            if (value != null) {
                                annotationDefaults[methodName] = value
                            }
                        }
                    }
                }
            }

            open inner class MemberAnnotationVisitor(protected val signature: MemberSignature) :
                KotlinJvmBinaryClass.AnnotationVisitor {

                private val result = ArrayList<AnnotationWithArgs>()

                override fun visitAnnotation(classId: ClassId, source: SourceElement): KotlinJvmBinaryClass.AnnotationArgumentVisitor? {
                    return loadAnnotationIfNotSpecial(classId, source, result)
                }

                override fun visitEnd() {
                    if (result.isNotEmpty()) {
                        memberAnnotations[signature] = result
                    }
                }
            }
        }, getCachedFileContent(kotlinClass))

        return CachedData(
            AnnotationsContainerWithConstants(
                memberAnnotations = memberAnnotations,
                propertyConstants = emptyMap(),
                annotationParametersDefaultValues = emptyMap(),
            ),
            fieldInitializers,
            annotationDefaults,
            throwsAnnotations,
        )
    }
}

/**
 * Returns [initializer] converted to the type of the field with the [desc] descriptor,
 * as a class file stores the `ConstantValue` of a `boolean`, `char`, `byte` or `short` field as an `int`.
 */
private fun normalizeFieldInitializer(desc: String, initializer: Any): Any {
    val intValue = initializer as? Int ?: return initializer
    return when (desc) {
        "Z" -> intValue != 0
        "C" -> intValue.toChar()
        "B" -> intValue.toByte()
        "S" -> intValue.toShort()
        else -> initializer
    }
}

/**
 * Returns [value] normalized to the property [type]: a class file stores an unsigned constant as its underlying signed primitive.
 * Other values are returned as is. The compiler converts by the property type too: `FirMemberDeserializer` for constants
 * and `JvmBinaryAnnotationDeserializer.loadAnnotationPropertyDefaultValue` for annotation defaults.
 */
private fun normalizePropertyInitializer(value: ConstantValue<*>, type: ProtoBuf.Type, nameResolver: NameResolver): ConstantValue<*> {
    if (!type.hasClassName()) {
        return value
    }

    val classId = nameResolver.getClassId(type.className)
    return when {
        value is ByteValue && classId == StandardClassIds.UByte -> UByteValue(value.value)
        value is ShortValue && classId == StandardClassIds.UShort -> UShortValue(value.value)
        value is IntValue && classId == StandardClassIds.UInt -> UIntValue(value.value)
        value is LongValue && classId == StandardClassIds.ULong -> ULongValue(value.value)
        else -> value
    }
}
