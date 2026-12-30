/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.codegen

import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.packRepeatedAnnotations
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.isInlineClass
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.isInferredTypeAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isBoxedArray
import org.jetbrains.kotlin.ir.util.isSuspendFunction
import org.jetbrains.kotlin.load.java.JvmAnnotationNames
import org.jetbrains.kotlin.load.java.NOT_NULL_ANNOTATIONS
import org.jetbrains.kotlin.load.java.NULLABLE_ANNOTATIONS
import org.jetbrains.kotlin.load.kotlin.FileBasedKotlinClass
import org.jetbrains.kotlin.load.kotlin.KotlinJvmBinarySourceElement
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode
import org.jetbrains.kotlin.types.AbstractTypeMapper.processGenericArguments
import org.jetbrains.kotlin.types.AbstractTypeMapper.suspendFunctionRuntimeType
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.types.computeExpandedTypeForInlineClass
import org.jetbrains.kotlin.utils.addToStdlib.ifNotEmpty
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.TypePath

internal class TypePathInfo<T>(
    val path: TypePath?,
    val annotations: List<T>
)

private class State<T>(val path: MutableList<String>) {
    val results = arrayListOf<TypePathInfo<T>>()

    fun addStep(step: String) {
        path.add(step)
    }

    fun removeStep() {
        path.removeAt(path.lastIndex)
    }

    fun rememberAnnotations(annotations: List<T>) {
        results.add(TypePathInfo(TypePath.fromString(path.joinToString("")), annotations))
    }
}

internal class IrTypeAnnotationCollector(private val context: JvmBackendContext) {
    private val state: State<IrAnnotation> = State(arrayListOf())

    fun collectTypeAnnotations(kotlinType: IrType, mode: TypeMappingMode): List<TypePathInfo<IrAnnotation>> {
        kotlinType.gatherTypeAnnotations(mode)
        return state.results.groupBy { it.path?.toString() }.values.map { infos ->
            val seen = hashSetOf<IrClassSymbol>()
            val annotations = infos.flatMap { it.annotations }.filter { annotation ->
                // There is no specification as to which duplicate annotation instance should be kept,
                // so we keep the first one encountered. It is consistent with the historical
                // behavior prior to the fix for KT-91070.
                annotation.isRepeatable() || seen.add(annotation.classSymbol)
            }
            TypePathInfo(infos.first().path, context.packRepeatedAnnotations(annotations))
        }
    }

    private fun IrAnnotation.isRepeatable(): Boolean {
        val annotationClass = classSymbol.owner
        return annotationClass.hasAnnotation(StandardNames.FqNames.repeatable) ||
                annotationClass.hasAnnotation(JvmAnnotationNames.REPEATABLE_ANNOTATION)
    }

    private fun IrType.gatherTypeAnnotations(typeMappingMode: TypeMappingMode) {
        if (classOrNull?.owner?.isInner == true) {
            // Skip inner classes for now. It's not clear whether type annotations on outer class should be supported.
            return
        }

        if (this is IrSimpleType && classOrNull?.owner?.isInlineClass == true && !typeMappingMode.needInlineClassWrapping) {
            val expandedType = context.typeSystem.computeExpandedTypeForInlineClass(this) as? IrType
            if (expandedType != null && expandedType != this) {
                // annotations shall be gathered and filtered using the substituted underlying type
                annotations.filterForJvmType(expandedType).ifNotEmpty(state::rememberAnnotations)
                expandedType.gatherTypeAnnotations(typeMappingMode.wrapInlineClassesMode())
                return
            }
        }

        annotations.filterForJvmType(this).ifNotEmpty(state::rememberAnnotations)
        if (this !is IrSimpleType) return

        if (isContravariantArray()) {
            // the element's type is erased to Object (see `AbstractTypeMapper.mapArrayType`), so no annotations survive
            return
        }

        val [arguments, parameters] = getJvmSignatureArgumentsAndParameters()

        context.typeSystem.processGenericArguments(
            arguments,
            parameters,
            typeMappingMode,
            processUnboundedWildcard = {
                // There's no syntax in Kotlin to annotate a wildcard.
            },
            processTypeArgument = { index, type, projectionKind, _, newMode ->
                val step = when {
                    isArray() || isNullableArray() -> "["
                    projectionKind == Variance.INVARIANT -> "$index;"
                    else -> "$index;*"
                }
                state.addStep(step)
                (type as IrType).gatherTypeAnnotations(newMode)
                state.removeStep()
            },
        )
    }

    private fun IrSimpleType.getJvmSignatureArgumentsAndParameters(): Pair<List<IrTypeArgument>, List<IrTypeParameterSymbol>> {
        if (isSuspendFunction()) {
            // suspend functions are converted to non-suspend FunctionN types
            val functionNType = with(context.defaultTypeMapper.typeContext) {
                suspendFunctionRuntimeType(arguments.map { it.adjustedType() })
            } as IrSimpleType

            return functionNType.getJvmSignatureArgumentsAndParameters()
        }

        if (context.defaultTypeMapper.isTypeMappedRaw(this)) {
            return emptyList<IrTypeArgument>() to emptyList()
        }

        val parameters = classOrNull?.owner?.typeParameters?.map { it.symbol }.orEmpty()
        return when {
            isFunctionTypeMappedWithOnlyReturnType() -> arguments.takeLast(1) to parameters.takeLast(1)
            else -> arguments to parameters
        }
    }

    private fun IrSimpleType.isFunctionTypeMappedWithOnlyReturnType(): Boolean {
        val classifier = classOrNull?.owner ?: return false
        return context.defaultTypeMapper.isFunctionTypeMappedWithOnlyReturnType(classifier, arguments.size)
    }

    private fun IrSimpleType.isContravariantArray(): Boolean =
        isBoxedArray && (arguments.single() as? IrTypeProjection)?.variance == Variance.IN_VARIANCE

    private fun List<IrAnnotation>.filterForJvmType(jvmType: IrType): List<IrAnnotation> {
        return filter {
            // Do not generate nullability annotations contradicting to the actual type nullability until they are explicitly specified
            if (it.isInferredTypeAnnotation && it.contradictsNullabilityOf(jvmType)) return@filter false

            val annotationClass = it.classSymbol.owner

            // We only generate annotations which have the TYPE_USE Java target.
            // Those are type annotations which were compiled with JVM target bytecode version 1.8 or greater
            (annotationClass.origin != IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB &&
                    annotationClass.origin != IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB) ||
                    annotationClass.isCompiledToJvm8OrHigher
        }
    }

    private fun IrAnnotation.contradictsNullabilityOf(type: IrType): Boolean {
        return when (classSymbol.owner.fqNameWhenAvailable) {
            in NOT_NULL_ANNOTATIONS -> type.nullabilityForAnnotation() == true
            in NULLABLE_ANNOTATIONS -> type.nullabilityForAnnotation() == false
            else -> false
        }
    }

    private fun isCompiledToJvm8OrHigher(source: SourceElement): Boolean =
        source !is KotlinJvmBinarySourceElement ||
                ((source.binaryClass as? FileBasedKotlinClass)?.classVersion?.major ?: 0) >= Opcodes.V1_8

    private val IrClass.isCompiledToJvm8OrHigher: Boolean
        get() =
            (origin == IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB || origin == IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB) &&
                    isCompiledToJvm8OrHigher(source)
}
