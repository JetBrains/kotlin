/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.decompiler.stub

import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.PsiElement
import com.intellij.psi.stubs.StubElement
import com.intellij.util.io.StringRef
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.analysis.decompiler.stub.flags.FlagsToModifiers
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.lexer.KtModifierKeywordToken
import org.jetbrains.kotlin.load.kotlin.FacadeClassSource
import org.jetbrains.kotlin.load.kotlin.JvmClassFileBacked
import org.jetbrains.kotlin.load.kotlin.JvmPackagePartSource
import org.jetbrains.kotlin.load.kotlin.KotlinJvmBinaryClass
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.Flags
import org.jetbrains.kotlin.metadata.deserialization.TypeTable
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirementTable
import org.jetbrains.kotlin.metadata.jvm.deserialization.JvmProtoBufUtil
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.protobuf.MessageLite
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.stubs.KotlinModifierListStub
import org.jetbrains.kotlin.psi.stubs.KotlinUserTypeStub
import org.jetbrains.kotlin.psi.stubs.impl.*
import org.jetbrains.kotlin.resolve.jvm.JvmClassName
import org.jetbrains.kotlin.serialization.deserialization.AnnotatedCallableKind
import org.jetbrains.kotlin.serialization.deserialization.ProtoContainer

internal fun createTopLevelClassStub(
    classId: ClassId,
    classProto: ProtoBuf.Class,
    source: SourceElement?,
    context: ClsStubBuilderContext,
    isScript: Boolean,
): KotlinFileStubImpl {
    ProgressManager.checkCanceled()

    val fileStub = createFileStub(classId.packageFqName, isScript)
    createClassStub(fileStub, classProto, context.nameResolver, classId, source, context)
    return fileStub
}

internal fun createPackageFacadeStub(
    packageProto: ProtoBuf.Package,
    packageFqName: FqName,
    c: ClsStubBuilderContext,
): KotlinFileStubImpl {
    ProgressManager.checkCanceled()

    val fileStub = KotlinFileStubImpl.forFile(packageFqName)
    setupFileStub(fileStub)
    createPackageDeclarationsStubs(
        fileStub, c, ProtoContainer.Package(packageFqName, c.nameResolver, c.typeTable, source = null), packageProto
    )
    return fileStub
}

internal fun createFileFacadeStub(
    packageFqName: FqName,
    packageProto: ProtoBuf.Package,
    facadeFqName: FqName,
    jvmFqName: FqName,
    c: ClsStubBuilderContext,
): KotlinFileStubImpl {
    ProgressManager.checkCanceled()

    val fileStub = KotlinFileStubImpl.forFacade(
        packageFqName = packageFqName,
        facadeFqName = jvmFqName,
    )

    setupFileStub(fileStub)
    val container = ProtoContainer.Package(
        packageFqName, c.nameResolver, c.typeTable,
        JvmPackagePartSource(
            className = JvmClassName.byClassId(ClassId.topLevel(facadeFqName)),
            facadeClassName = null,
            jvmClassName = JvmClassName.byClassId(ClassId.topLevel(jvmFqName)),
            packageProto,
            c.nameResolver
        )
    )

    createPackageDeclarationsStubs(fileStub, c, container, packageProto)
    return fileStub
}

internal fun createMultifileClassStub(
    packageFqName: FqName,
    partFiles: List<KotlinJvmBinaryClass>,
    jvmFqName: FqName,
    components: ClsStubBuilderComponents,
): KotlinFileStubImpl {
    ProgressManager.checkCanceled()

    val partNames = partFiles.map { it.classId.shortClassName.asString() }
    val fileStub = KotlinFileStubImpl.forMultifileClass(
        packageFqName = packageFqName,
        facadeFqName = jvmFqName,
        partNames = partNames,
    )

    setupFileStub(fileStub)
    for (partFile in partFiles) {
        ProgressManager.checkCanceled()

        val partHeader = partFile.classHeader
        val [nameResolver, packageProto] = JvmProtoBufUtil.readPackageDataFrom(partHeader.data!!, partHeader.strings!!)
        val partContext = components.createContext(
            nameResolver,
            packageFqName,
            TypeTable(packageProto.typeTable),
            VersionRequirementTable.create(packageProto.versionRequirementTable),
            packagePartClassFileMajorVersion = partFile.classFileMajorVersion,
        )
        val container = ProtoContainer.Package(
            packageFqName, partContext.nameResolver, partContext.typeTable,
            JvmPackagePartSource(partFile, packageProto, nameResolver)
        )
        createPackageDeclarationsStubs(fileStub, partContext, container, packageProto)
    }
    return fileStub
}

internal fun createIncompatibleAbiVersionFileStub(errorMessage: String): KotlinFileStubImpl {
    val fileStub = KotlinFileStubImpl.forInvalid(errorMessage)
    setupFileStub(fileStub)
    return fileStub
}

internal fun createFileStub(packageFqName: FqName, isScript: Boolean): KotlinFileStubImpl {
    val fileStub = if (isScript) {
        KotlinFileStubImpl.forScript(packageFqName)
    } else {
        KotlinFileStubImpl.forFile(packageFqName)
    }

    setupFileStub(fileStub)
    return fileStub
}

private fun setupFileStub(fileStub: KotlinFileStubImpl) {
    val packageDirectiveStub = KotlinPlaceHolderStubImpl<KtPackageDirective>(parent = fileStub, elementType = KtNodeTypes.PACKAGE_DIRECTIVE)
    createStubForPackageName(packageDirectiveStub, fileStub.getPackageFqName())
    KotlinPlaceHolderStubImpl<KtImportList>(parent = fileStub, elementType = KtNodeTypes.IMPORT_LIST)
}

internal fun createStubForPackageName(packageDirectiveStub: KotlinPlaceHolderStubImpl<KtPackageDirective>, packageFqName: FqName) {
    val segments = packageFqName.pathSegments()
    val iterator = segments.listIterator(segments.size)

    fun recCreateStubForPackageName(current: StubElement<out PsiElement>) {
        when (iterator.previousIndex()) {
            -1 -> return
            0 -> {
                KotlinNameReferenceExpressionStubImpl(
                    parent = current,
                    referencedNameRef = iterator.previous().ref(),
                    kind = KotlinNameReferenceKind.PACKAGE,
                )

                return
            }
            else -> {
                val lastSegment = iterator.previous()
                val receiver = KotlinPlaceHolderStubImpl<KtDotQualifiedExpression>(
                    parent = current,
                    elementType = KtNodeTypes.DOT_QUALIFIED_EXPRESSION,
                )
                recCreateStubForPackageName(receiver)
                KotlinNameReferenceExpressionStubImpl(
                    parent = receiver,
                    referencedNameRef = lastSegment.ref(),
                    kind = KotlinNameReferenceKind.PACKAGE,
                )
            }
        }
    }

    recCreateStubForPackageName(packageDirectiveStub)
}

/**
 * @param abbreviatedType The abbreviated type of the expanded type [typeClassId], if applicable. The abbreviated type always applies to the
 *  innermost type. For example, if we have `typealias Alias = Map.Entry`, `Alias` refers to `Entry` but not `Map`. It would be correct to
 *  refer back from `Entry` to `Alias`, but not from `Map` to `Alias`.
 *
 *  Furthermore, an outer type in an already expanded type (e.g. `Map` in `Map.Entry`) cannot have originated from a type alias, because
 *  nested types cannot be accessed from type aliases. (Although this would change with KT-34281.)
 *
 * @param isRaw Whether [typeClassId] is the lower bound of a raw type. Like [abbreviatedType], it applies to the innermost type.
 */
internal fun createStubForTypeName(
    typeClassId: ClassId,
    parent: StubElement<out PsiElement>,
    abbreviatedType: KotlinClassTypeBean? = null,
    upperBoundFun: ((Int) -> KotlinTypeBean?)? = null,
    isRaw: Boolean = false,
    bindTypeArguments: (KotlinUserTypeStub, Int) -> Unit = { _, _ -> },
): KotlinUserTypeStub {
    @OptIn(ClassIdBasedLocality::class)
    val substituteWithAny = typeClassId.isLocal

    val fqName = if (substituteWithAny) {
        StandardNames.FqNames.any
    } else {
        typeClassId.asSingleFqName().toUnsafe()
    }

    val segments = fqName.pathSegments().asReversed()
    assert(segments.isNotEmpty())
    val classesNestedLevel = segments.size - if (substituteWithAny) 1 else typeClassId.packageFqName.pathSegments().size

    fun recCreateStubForType(current: StubElement<*>, level: Int): KotlinUserTypeStub {
        val lastSegment = segments[level]
        val userTypeStub = KotlinUserTypeStubImpl(
            parent = current,
            upperBound = upperBoundFun?.invoke(level),
            isRaw = isRaw && level == 0,
            abbreviatedType = abbreviatedType.takeIf { level == 0 },
        )

        if (level + 1 < segments.size) {
            recCreateStubForType(userTypeStub, level + 1)
        }

        KotlinNameReferenceExpressionStubImpl(
            parent = userTypeStub,
            referencedNameRef = lastSegment.ref(),
            kind = if (level < classesNestedLevel) KotlinNameReferenceKind.CLASS else KotlinNameReferenceKind.PACKAGE,
        )

        if (!substituteWithAny) {
            bindTypeArguments(userTypeStub, level)
        }

        return userTypeStub
    }

    return recCreateStubForType(parent, level = 0)
}

internal fun createModifierListStubForDeclaration(
    parent: StubElement<out PsiElement>,
    flags: Int,
    flagsToTranslate: List<FlagsToModifiers>,
    additionalModifiers: List<KtModifierKeywordToken>,
    returnValueStatus: Flags.FlagField<ProtoBuf.ReturnValueStatus>?,
): KotlinModifierListStubImpl {
    assert(flagsToTranslate.isNotEmpty())

    val modifiers = flagsToTranslate.mapNotNull { it.getModifiers(flags) } + additionalModifiers
    return createModifierListStub(
        parent,
        modifiers,
        returnValueStatus?.get(flags) ?: ProtoBuf.ReturnValueStatus.UNSPECIFIED,
    )!!
}

internal fun createModifierListStub(
    parent: StubElement<out PsiElement>,
    modifiers: Collection<KtModifierKeywordToken>,
    returnValueStatus: ProtoBuf.ReturnValueStatus,
): KotlinModifierListStubImpl? {
    if (modifiers.isEmpty()) {
        return null
    }

    val regularMask = ModifierMaskUtils.computeMask { it in modifiers }

    val specialMask = ModifierMaskUtils.computeMaskForSpecialFlags { flag ->
        when (flag) {
            KotlinModifierListStub.SpecialFlag.MustUseReturnValue   -> returnValueStatus == ProtoBuf.ReturnValueStatus.MUST_USE
            KotlinModifierListStub.SpecialFlag.IgnorableReturnValue -> returnValueStatus == ProtoBuf.ReturnValueStatus.EXPLICITLY_IGNORABLE
        }
    }

    return KotlinModifierListStubImpl(
        parent = parent,
        mask = regularMask or specialMask,
    )
}

internal fun createEmptyModifierListStub(parent: KotlinStubBaseImpl<*>): KotlinModifierListStubImpl {
    return KotlinModifierListStubImpl(
        parent = parent,
        mask = ModifierMaskUtils.computeMask { false },
    )
}

internal fun createAnnotationStubs(annotations: List<AnnotationWithArgs>, parent: KotlinStubBaseImpl<*>) {
    return createTargetedAnnotationStubs(annotations.map { AnnotationWithTarget(it, null) }, parent)
}

internal fun createTargetedAnnotationStubs(
    annotations: List<AnnotationWithTarget>,
    parent: KotlinStubBaseImpl<*>,
) {
    if (annotations.isEmpty()) return

    annotations.forEach { annotation ->
        val (annotationWithArgs, target) = annotation
        val args = annotationWithArgs.args
        val hasStubBasedArguments = args.isNotEmpty() && args.areRepresentableAsStubs()
        val annotationEntryStubImpl = KotlinAnnotationEntryStubImpl(
            parent,
            shortNameRef = annotationWithArgs.classId.shortClassName.ref(),
            hasValueArguments = hasStubBasedArguments,
            args,
        )
        if (target != null) {
            KotlinAnnotationUseSiteTargetStubImpl(annotationEntryStubImpl, StringRef.fromString(target.name)!!)
        }
        val constructorCallee =
            KotlinPlaceHolderStubImpl<KtConstructorCalleeExpression>(
                parent = annotationEntryStubImpl,
                elementType = KtNodeTypes.CONSTRUCTOR_CALLEE,
            )
        val typeReference = KotlinPlaceHolderStubImpl<KtTypeReference>(parent = constructorCallee, elementType = KtNodeTypes.TYPE_REFERENCE)
        createStubForTypeName(annotationWithArgs.classId, typeReference)

        if (hasStubBasedArguments) {
            createValueArgumentListStub(annotationEntryStubImpl, args)
        }
    }
}

internal fun createStubOrigin(protoContainer: ProtoContainer, c: ClsStubBuilderContext): KotlinStubOrigin? {
    if (protoContainer is ProtoContainer.Package) {
        val source = protoContainer.source
        if (source is FacadeClassSource) {
            val className = source.className.internalName
            val facadeClassName = source.facadeClassName?.internalName
            if (facadeClassName != null) {
                return KotlinStubOrigin.MultiFileFacade(className, facadeClassName, c.packagePartClassFileMajorVersion)
            }
            val jvmClassName = if (source is JvmPackagePartSource) source.jvmClassName?.internalName else null
            return KotlinStubOrigin.Facade(
                className = className,
                jvmClassName = if (jvmClassName != className) jvmClassName else null,
                classFileMajorVersion = c.packagePartClassFileMajorVersion,
            )
        }
    }

    return null
}

internal val KotlinJvmBinaryClass.classFileMajorVersion: Int?
    get() = (this as? JvmClassFileBacked)?.classFileMajorVersion

internal val MessageLite.annotatedCallableKind: AnnotatedCallableKind
    get() = when (this) {
        is ProtoBuf.Property -> AnnotatedCallableKind.PROPERTY
        is ProtoBuf.Function, is ProtoBuf.Constructor -> AnnotatedCallableKind.FUNCTION
        else -> throw IllegalStateException("Unsupported message: $this")
    }

internal fun Name.ref() = StringRef.fromString(this.asString())!!

internal fun FqName.ref() = StringRef.fromString(this.asString())!!

internal fun computeParameterName(name: Name): Name = when {
    name == SpecialNames.IMPLICIT_SET_PARAMETER -> StandardNames.DEFAULT_VALUE_PARAMETER
    name == SpecialNames.UNDERSCORE_FOR_UNUSED_VAR || SpecialNames.isAnonymousParameterName(name) -> Name.identifier("_")
    else -> name
}
