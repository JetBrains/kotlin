/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.types

import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.codegen.signature.AsmTypeFactory
import org.jetbrains.kotlin.codegen.signature.JvmSignatureWriter
import org.jetbrains.kotlin.load.kotlin.JvmDescriptorTypeWriter
import org.jetbrains.kotlin.load.kotlin.NON_EXISTENT_CLASS_NAME
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode
import org.jetbrains.kotlin.load.kotlin.mapBuiltInType
import org.jetbrains.kotlin.resolve.jvm.AsmTypes
import org.jetbrains.kotlin.types.model.*
import org.jetbrains.kotlin.types.typeUtil.getEffectiveVariance
import org.jetbrains.kotlin.utils.addToStdlib.zipWithNulls
import org.jetbrains.org.objectweb.asm.Type

interface TypeMappingContext<Writer : JvmDescriptorTypeWriter<Type>> {
    val typeContext: TypeSystemCommonBackendContextForTypeMapping

    fun getClassInternalName(typeConstructor: TypeConstructorMarker): String
    fun getScriptInternalName(typeConstructor: TypeConstructorMarker): String

    // NB: The counterpart, [KotlinTypeMapper#writeGenericType], doesn't have restriction on [type]
    fun Writer.writeGenericType(type: KotlinTypeMarker, asmType: Type, mode: TypeMappingMode)
}

object AbstractTypeMapper {
    fun <Writer : JvmDescriptorTypeWriter<Type>> mapClass(
        context: TypeMappingContext<Writer>,
        typeConstructor: TypeConstructorMarker,
        materialized: Boolean
    ): Type {
        return with(context.typeContext) {
            when {
                typeConstructor.isClassTypeConstructor() -> {
                    mapType(context, typeConstructor.defaultType(), TypeMappingMode.CLASS_DECLARATION, materialized = materialized)
                }
                typeConstructor.isTypeParameter() -> {
                    mapType(context, typeConstructor.defaultType(), materialized = materialized)
                }
                else -> error("Unknown type constructor: $typeConstructor")
            }
        }
    }

    fun <Writer : JvmDescriptorTypeWriter<Type>> mapType(
        context: TypeMappingContext<Writer>,
        type: KotlinTypeMarker,
        mode: TypeMappingMode = TypeMappingMode.DEFAULT,
        sw: Writer? = null,
        materialized: Boolean = true,
    ): Type = context.typeContext.mapType(context, type, mode, sw, materialized)

    // NB: The counterpart, [descriptorBasedTypeSignatureMapping#mapType] doesn't have restriction on [type].
    private fun <Writer : JvmDescriptorTypeWriter<Type>> TypeSystemCommonBackendContextForTypeMapping.mapType(
        context: TypeMappingContext<Writer>,
        type: KotlinTypeMarker,
        mode: TypeMappingMode,
        sw: Writer?,
        materialized: Boolean,
    ): Type {
        if (type.isError()) {
            val name = type.getNameForErrorType() ?: NON_EXISTENT_CLASS_NAME
            val jvmType = Type.getObjectType(name)
            with(context) { sw?.writeGenericType(type, jvmType, mode) }
            return jvmType
        }

        val typeConstructor = type.typeConstructor()

        if (type is RigidTypeMarker) {
            if (type.isSuspendFunction()) {
                // Recurse after adding the continuation and Object return type and changing to non-suspend Function<N> type
                return mapSuspendFunctionType(type, context, mode, sw, materialized)
            }

            val builtInType = mapBuiltInType(type, AsmTypeFactory, mode)
            if (builtInType != null) {
                val asmType = boxTypeIfNeeded(builtInType, mode.needPrimitiveBoxing)
                with(context) { sw?.writeGenericType(type, asmType, mode) }
                return asmType
            }

            if (type.isArrayOrNullableArray()) {
                return mapArrayType(type, sw, context, mode, materialized)
            }

            if (typeConstructor.isClassTypeConstructor()) {
                return mapClassType(typeConstructor, mode, type, context, sw, materialized)
            }
        }

        return when {
            typeConstructor.isTypeParameter() -> {
                val typeParameter = typeConstructor.asTypeParameter()
                val newType = if (mode.ignoreTypeArgumentsBounds) {
                    nullableAnyType()
                } else {
                    val upperBound = typeParameter.representativeUpperBound()
                    val upperBoundIsPrimitiveOrInlineClass =
                        upperBound.typeConstructor().isInlineClass() || upperBound is SimpleTypeMarker && upperBound.isPrimitiveType()

                    if (upperBoundIsPrimitiveOrInlineClass && type.isNullableType()) {
                        upperBound.makeNullable()
                    } else {
                        upperBound
                    }
                }

                val asmType = mapType(context, newType, mode, null, materialized)
                sw?.writeTypeVariable(typeParameter.getName(), asmType)
                asmType
            }

            type.isFlexible() -> {
                mapType(context, type.upperBoundIfFlexible(), mode, sw, materialized)
            }

            type is DefinitelyNotNullTypeMarker ->
                mapType(context, type.original(), mode, sw, materialized)

            typeConstructor.isScript() ->
                Type.getObjectType(context.getScriptInternalName(typeConstructor)).let {
                    sw?.writeClass(it)
                    it
                }

            typeConstructor.isUnion() ->
                mapType(
                    context,
                    if (type.isMarkedNullable()) nullableAnyType() else nullableAnyType().withNullability(false),
                    mode,
                    sw,
                    materialized
                )

            else ->
                throw UnsupportedOperationException("Unknown type $type")
        }
    }

    private fun <Writer : JvmDescriptorTypeWriter<Type>> TypeSystemCommonBackendContextForTypeMapping.mapSuspendFunctionType(
        type: RigidTypeMarker,
        context: TypeMappingContext<Writer>,
        mode: TypeMappingMode,
        sw: Writer?,
        materialized: Boolean,
    ): Type {
        val argumentsCount = type.argumentsCount()
        val argumentsList = type.asArgumentList()
        val runtimeFunctionType = suspendFunctionRuntimeType(List(argumentsCount) { argumentsList[it].adjustedType() })
        return mapType(context, runtimeFunctionType, mode, sw, materialized)
    }

    private fun <Writer : JvmDescriptorTypeWriter<Type>> TypeSystemCommonBackendContextForTypeMapping.mapArrayType(
        type: RigidTypeMarker,
        sw: Writer?,
        context: TypeMappingContext<Writer>,
        mode: TypeMappingMode,
        materialized: Boolean
    ): Type {
        val typeArgument = type.asArgumentList()[0]
        val variance: Variance
        val memberType: KotlinTypeMarker

        val type = typeArgument.getType()
        if (type == null) {
            variance = Variance.OUT_VARIANCE
            memberType = nullableAnyType()
        } else {
            variance = typeArgument.getVariance().toVariance()
            memberType = type
        }

        val arrayElementType: Type
        sw?.writeArrayType()
        if (variance == Variance.IN_VARIANCE) {
            arrayElementType = AsmTypes.OBJECT_TYPE
            sw?.writeClass(arrayElementType)
        } else {
            arrayElementType = mapType(context, memberType, mode.toGenericArgumentMode(variance, ofArray = true), sw, materialized)
        }
        sw?.writeArrayEnd()
        return AsmUtil.getArrayType(arrayElementType)
    }

    private fun <Writer : JvmDescriptorTypeWriter<Type>> TypeSystemCommonBackendContextForTypeMapping.mapClassType(
        typeConstructor: TypeConstructorMarker,
        mode: TypeMappingMode,
        type: RigidTypeMarker,
        context: TypeMappingContext<Writer>,
        sw: Writer?,
        materialized: Boolean
    ): Type {
        if (typeConstructor.isInlineClass() && !mode.needInlineClassWrapping) {
            val expandedType = computeExpandedTypeForInlineClass(type)
            require(expandedType is RigidTypeMarker?)
            if (expandedType != null) {
                return mapType(context, expandedType, mode.wrapInlineClassesMode(), sw, materialized)
            }
        }

        val asmType = if (mode.isForAnnotationParameter && type.isKClass())
            AsmTypes.JAVA_CLASS_TYPE
        else
            Type.getObjectType(context.getClassInternalName(typeConstructor))

        with(context) { sw?.writeGenericType(type, asmType, mode) }
        return asmType
    }

    private fun boxTypeIfNeeded(possiblyPrimitiveType: Type, needBoxedType: Boolean): Type =
        if (needBoxedType) AsmUtil.boxType(possiblyPrimitiveType) else possiblyPrimitiveType

    private fun TypeVariance.toVariance(): Variance = when (this) {
        TypeVariance.IN -> Variance.IN_VARIANCE
        TypeVariance.OUT -> Variance.OUT_VARIANCE
        TypeVariance.INV -> Variance.INVARIANT
    }

    fun <Writer : JvmDescriptorTypeWriter<Type>> isPrimitiveBacked(
        context: TypeMappingContext<Writer>,
        type: KotlinTypeMarker
    ): Boolean = context.typeContext.isPrimitiveBacked(type)

    private fun TypeSystemCommonBackendContext.isPrimitiveBacked(
        type: KotlinTypeMarker,
        visited: HashSet<TypeConstructorMarker> = hashSetOf()
    ): Boolean {
        if (type.isNullableType()) {
            return false
        }

        if (type is SimpleTypeMarker && type.isPrimitiveType()) {
            return true
        }

        val typeConstructor = type.typeConstructor()

        return visited.add(typeConstructor) &&
                typeConstructor.isInlineClass() &&
                typeConstructor.getValueClassProperties()?.singleOrNull()
                    ?.let { isPrimitiveBacked(it.second, visited) } == true
    }

    fun TypeSystemContext.hasNothingInNonContravariantPosition(type: KotlinTypeMarker): Boolean {
        if (type.isError()) {
            // We cannot access type arguments for an unresolved type
            return false
        }

        val typeConstructor = type.typeConstructor()

        for (i in 0 until type.argumentsCount()) {
            val projection = type.getArgument(i)
            val argument = projection.getType() ?: continue

            if (argument.isNullableNothing() ||
                argument.isNothing() && typeConstructor.getParameter(i).getVariance() != TypeVariance.IN
            ) return true
        }

        return false
    }

    fun TypeSystemCommonBackendContext.writeGenericArguments(
        signatureVisitor: JvmSignatureWriter,
        arguments: List<TypeArgumentMarker>,
        parameters: List<TypeParameterMarker>,
        mode: TypeMappingMode,
        mapType: (KotlinTypeMarker, JvmSignatureWriter, TypeMappingMode) -> Unit
    ) {
        processGenericArguments(
            arguments,
            parameters,
            mode,
            processUnboundedWildcard = {
                signatureVisitor.writeUnboundedWildcard()
            },
            processTypeArgument = { _, type, projectionKind, _, newMode ->
                signatureVisitor.writeTypeArgument(projectionKind)
                mapType(type, signatureVisitor, newMode)
                signatureVisitor.writeTypeArgumentEnd()
            }
        )
    }

    fun TypeSystemCommonBackendContext.processGenericArguments(
        arguments: List<TypeArgumentMarker>,
        parameters: List<TypeParameterMarker>,
        mode: TypeMappingMode,
        processUnboundedWildcard: () -> Unit,
        processTypeArgument: (index: Int, type: KotlinTypeMarker, projectionKind: Variance, parameterVariance: Variance, mode: TypeMappingMode) -> Unit,
    ) {
        for ([index, pair] in parameters.zipWithNulls(arguments).withIndex()) {
            val [parameter, argument] = pair
            if (argument == null) break
            val type = argument.getType()
            if (type == null ||
                // In<Nothing, Foo> == In<*, Foo> -> In<?, Foo>
                type.isNothing() && parameter?.getVariance() == TypeVariance.IN
            ) {
                processUnboundedWildcard()
            } else {
                val argumentMode = mode.updateArgumentModeFromAnnotations(type, this)
                val projectionKind = getVarianceForWildcard(parameter, argument, argumentMode)
                val parameterVariance = parameter?.getVariance()?.convertVariance() ?: Variance.INVARIANT
                val newMode = argumentMode.toGenericArgumentMode(
                    getEffectiveVariance(parameterVariance, argument.getVariance().convertVariance())
                )
                processTypeArgument(index, type, projectionKind, parameterVariance, newMode)
            }
        }
    }

    /**
     * Builds the JVM runtime form of a suspend function type: `FunctionN+1<P1, ..., P_N, Continuation<R>, Any?>`
     * from the suspend function's own type arguments (the return type last), each already adjusted
     * (a star projection becomes `Any?`).
     */
    fun TypeSystemCommonBackendContextForTypeMapping.suspendFunctionRuntimeType(adjustedArguments: List<KotlinTypeMarker>): SimpleTypeMarker {
        val runtimeArguments = buildList {
            addAll(adjustedArguments.dropLast(1))
            add(continuationTypeConstructor().typeWithArguments(adjustedArguments.last()))
            add(nullableAnyType())
        }
        return functionNTypeConstructor(runtimeArguments.size - 1).typeWithArguments(runtimeArguments)
    }

    fun TypeSystemCommonBackendContext.getVarianceForWildcard(
        parameter: TypeParameterMarker?, projection: TypeArgumentMarker, mode: TypeMappingMode
    ): Variance {
        val projectionKind = projection.getVariance().convertVariance()
        val parameterVariance = parameter?.getVariance()?.convertVariance() ?: Variance.INVARIANT

        if (parameterVariance == Variance.INVARIANT) {
            return projectionKind
        }

        if (mode.skipDeclarationSiteWildcards) {
            return Variance.INVARIANT
        }

        if (projectionKind == Variance.INVARIANT || projectionKind == parameterVariance) {
            val type = projection.getType()
            if (mode.skipDeclarationSiteWildcardsIfPossible && type != null) {
                if (parameterVariance == Variance.OUT_VARIANCE && isMostPreciseCovariantArgument(type)) {
                    return Variance.INVARIANT
                }

                if (parameterVariance == Variance.IN_VARIANCE && isMostPreciseContravariantArgument(type)) {
                    return Variance.INVARIANT
                }
            }
            return parameterVariance
        }

        // In<out X> = In<*>
        // Out<in X> = Out<*>
        return Variance.OUT_VARIANCE
    }

    @JvmStatic
    fun TypeSystemCommonBackendContext.writeFormalTypeParameter(
        typeParameter: TypeParameterMarker,
        sw: JvmSignatureWriter,
        mapType: (KotlinTypeMarker, TypeMappingMode) -> Unit
    ) {
        sw.writeFormalTypeParameter(typeParameter.getName().asString())

        sw.writeClassBound()

        for (i in 0 until typeParameter.upperBoundCount()) {
            val type = typeParameter.getUpperBound(i)
            if (type.typeConstructor().getTypeParameterClassifier() == null && !type.isInterfaceOrAnnotationClass()) {
                mapType(type, TypeMappingMode.GENERIC_ARGUMENT)
                break
            }
        }

        // "extends Object" is optional according to ClassFileFormat-Java5.pdf
        // but javac complaints to signature:
        // <P:>Ljava/lang/Object;
        // TODO: avoid writing java/lang/Object if interface list is not empty

        sw.writeClassBoundEnd()

        for (i in 0 until typeParameter.upperBoundCount()) {
            val type = typeParameter.getUpperBound(i)
            if (type.typeConstructor().getTypeParameterClassifier() != null || type.isInterfaceOrAnnotationClass()) {
                sw.writeInterfaceBound()
                mapType(type, TypeMappingMode.GENERIC_ARGUMENT)
                sw.writeInterfaceBoundEnd()
            }
        }
    }
}
