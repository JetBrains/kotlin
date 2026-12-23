/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.translators

import org.jetbrains.dokka.analysis.kotlin.symbols.utils.getLocation
import org.jetbrains.dokka.links.DRI
import org.jetbrains.dokka.links.withEnumEntryExtra
import org.jetbrains.dokka.model.*
import org.jetbrains.dokka.model.ClassValue
import org.jetbrains.dokka.utilities.DokkaLogger
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.*
import org.jetbrains.kotlin.analysis.api.base.KaConstantValue
import org.jetbrains.kotlin.analysis.api.symbols.KaPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbolOrigin
import org.jetbrains.kotlin.analysis.api.symbols.findClass
import org.jetbrains.kotlin.analysis.api.symbols.symbol
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.descriptors.annotations.AnnotationUseSiteTarget
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtFile

/**
 * Map [KaAnnotation] to Dokka [Annotations.Annotation]
 */
internal class AnnotationTranslator(private val logger: DokkaLogger) {
    context(_: KaSession)
    private fun getFileLevelAnnotationsFrom(symbol: KaSymbol) =
        if (symbol.origin != KaSymbolOrigin.SOURCE)
            null
        else
            (symbol.psi?.containingFile as? KtFile)?.symbol?.annotations
                ?.filter { mustBeDocumented(it) }
                ?.map { toDokkaAnnotation(it) }

    context(_: KaSession)
    private fun getDirectAnnotationsFrom(annotated: KaAnnotated) =
        annotated.annotations
            .filter { mustBeDocumented(it) }
            .map { toDokkaAnnotation(it) }

    /**
     * The examples of annotations from backing field are [JvmField], [JvmSynthetic].
     *
     * @return direct annotations and annotations from backing field
     */
    context(_: KaSession)
    fun getAllAnnotationsFrom(annotated: KaAnnotated): List<Annotations.Annotation> {
        val directAnnotations = getDirectAnnotationsFrom(annotated)
        val backingFieldAnnotations =
            (annotated as? KaPropertySymbol)?.backingFieldSymbol?.let { getDirectAnnotationsFrom(it) }.orEmpty()
        val fileLevelAnnotations = (annotated as? KaSymbol)?.let { getFileLevelAnnotationsFrom(it) }.orEmpty()
        return directAnnotations + backingFieldAnnotations + fileLevelAnnotations
    }

    private fun KaAnnotation.isNoExistedInKotlinSource() = psi == null
    private fun AnnotationUseSiteTarget.toDokkaAnnotationScope(): Annotations.AnnotationScope = when (this) {
        AnnotationUseSiteTarget.PROPERTY_GETTER -> Annotations.AnnotationScope.DIRECT // due to compatibility with Dokka K1
        AnnotationUseSiteTarget.PROPERTY_SETTER -> Annotations.AnnotationScope.DIRECT // due to compatibility with Dokka K1
        AnnotationUseSiteTarget.FILE -> Annotations.AnnotationScope.FILE
        else -> Annotations.AnnotationScope.DIRECT
    }

    context(_: KaSession)
    private fun mustBeDocumented(annotation: KaAnnotation): Boolean {
        /**
         * Do not document the synthetic [StandardNames.FqNames.parameterNameClassId] annotation since Dokka K1 ignores it too.
         * The annotation can be added by the compiler during "desugaring" functional types.
         * e.g., `(x: Int) -> Unit` becomes `Function1<@ParameterName("x") Int, Unit>`
         * @see ParameterName
         */
        if (annotation.classId == StandardNames.FqNames.parameterNameClassId && annotation.isNoExistedInKotlinSource()) return false
        /**
         * Because of the bug in stdlib `Throws` annotation is not marked as `MustBeDocumented`. We forcefully preserve it here for now.
         * TODO: remove this workaround after KT-93146 is fixed
         */
        if (annotation.classId == JvmStandardClassIds.Annotations.ThrowsAlias || annotation.classId == JvmStandardClassIds.Annotations.Throws) return true

        val annotationClass = findClass(annotation.classId ?: return false)
        return annotationClass?.let { mustBeDocumentedAnnotation in it.annotations } == true
    }

    context(_: KaSession)
    private fun toDokkaAnnotation(annotation: KaAnnotation) =
        Annotations.Annotation(
            dri = run {
                val classId = annotation.classId
                // classId might be null on a non-existing annotation call,
                if (classId != null && classId != errorClassId) {
                    classId.createDRI()
                } else {
                    val psi = annotation.psi
                    val location = psi?.let { getLocation(it) }
                    val text = psi?.text?.replace(whitespaceRegex, " ").orEmpty()
                    logger.warn("Unknown annotation `$text` in $location")
                    logger.debug(
                        "Unknown annotation `$text` in ${location}\n" + Thread.currentThread().stackTrace.drop(1)
                            .joinToString("\n")
                    )
                    DRI(packageName = "", classNames = ERROR_CLASS_NAME)
                }
            },
            params = annotation.arguments.associate {
                it.name.asString() to toDokkaAnnotationValue(
                    it.expression,
                    annotation
                )
            },
            scope = (annotation.psi as? KtAnnotationEntry)?.useSiteTarget?.getAnnotationUseSiteTarget()
                ?.toDokkaAnnotationScope() ?: Annotations.AnnotationScope.DIRECT
        )

    @OptIn(ExperimentalUnsignedTypes::class)
    context(_: KaSession)
    private fun toDokkaAnnotationValue(annotationValue: KaAnnotationValue, containingAnnotation: KaAnnotation): AnnotationParameterValue =
        when (annotationValue) {
            is KaAnnotationValue.ConstantValue -> {
                when (val value = annotationValue.value) {
                    is KaConstantValue.NullValue -> NullValue
                    is KaConstantValue.FloatValue -> FloatValue(value.value)
                    is KaConstantValue.DoubleValue -> DoubleValue(value.value)
                    is KaConstantValue.LongValue -> LongValue(value.value)
                    is KaConstantValue.IntValue -> IntValue(value.value)
                    is KaConstantValue.BooleanValue -> BooleanValue(value.value)
                    is KaConstantValue.ByteValue -> IntValue(value.value.toInt())
                    is KaConstantValue.CharValue -> StringValue(value.value.toString())
                    is KaConstantValue.ErrorValue -> StringValue(value.render())
                    is KaConstantValue.ShortValue -> IntValue(value.value.toInt())
                    is KaConstantValue.StringValue -> StringValue(value.value)
                    is KaConstantValue.UByteValue -> IntValue(value.value.toInt())
                    is KaConstantValue.UIntValue -> IntValue(value.value.toInt())
                    is KaConstantValue.ULongValue -> LongValue(value.value.toLong())
                    is KaConstantValue.UShortValue -> IntValue(value.value.toInt())
                }
            }

            is KaAnnotationValue.EnumEntryValue -> EnumValue(
                with(annotationValue.callableId) { this?.className?.asString() + "." + this?.callableName?.asString() },
                getDRIFrom(annotationValue)
            )

            is KaAnnotationValue.ArrayValue -> ArrayValue(annotationValue.values.map { toDokkaAnnotationValue(it, containingAnnotation) })
            is KaAnnotationValue.NestedAnnotationValue -> AnnotationValue(toDokkaAnnotation(annotationValue.annotation))
            is KaAnnotationValue.ClassLiteralValue -> when (val type: KaType = annotationValue.type) {
                is KaClassType -> ClassValue(
                    type.classId.relativeClassName.asString(),
                    type.classId.createDRI()
                )
                else -> {
                    val psi = annotationValue.sourcePsi ?: containingAnnotation.psi
                    val location = psi?.let { getLocation(it) }
                    logger.warn("Unknown annotation value `${psi?.text?.replace(whitespaceRegex, " ").orEmpty()}` in $location")

                    ClassValue(
                        type.toString(),
                        DRI(packageName = "", classNames = ERROR_CLASS_NAME)
                    )
                }
            }
            is KaAnnotationValue.UnsupportedValue -> {
                val psi = annotationValue.sourcePsi ?: containingAnnotation.psi
                val location = psi?.let { getLocation(it) }
                logger.warn("Unsupported annotation value `${psi?.text?.replace(whitespaceRegex, " ").orEmpty()}` in $location")

                ClassValue(
                    "<Unsupported Annotation Value>",
                    DRI(packageName = "", classNames = ERROR_CLASS_NAME)
                )
            }
        }

    private fun getDRIFrom(enumEntry: KaAnnotationValue.EnumEntryValue): DRI {
        val callableId =
            enumEntry.callableId ?: throw IllegalStateException("Can't get `callableId` for enum entry from annotation")
        return DRI(
            packageName = callableId.packageName.asString(),
            classNames = callableId.className?.asString() + "." + callableId.callableName.asString(),
        ).withEnumEntryExtra()
    }

    companion object {
        val errorClassId = ClassId.fromString("<error>") // https://youtrack.jetbrains.com/issue/KT-84186/Unresolved-annotation-ClassId-returns-error

        private val whitespaceRegex = Regex("\\s+")

        val mustBeDocumentedAnnotation = ClassId(StandardNames.ANNOTATION_PACKAGE_FQ_NAME, FqName("MustBeDocumented"), false)
    }
}
