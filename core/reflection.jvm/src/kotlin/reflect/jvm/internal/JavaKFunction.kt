/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.reflect.jvm.internal

import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.descriptors.runtime.structure.Java8ParameterNamesLoader
import org.jetbrains.kotlin.load.java.AnnotationQualifierApplicabilityType.METHOD_RETURN_TYPE
import org.jetbrains.kotlin.load.java.AnnotationQualifierApplicabilityType.VALUE_PARAMETER
import org.jetbrains.kotlin.load.java.typeEnhancement.PredefinedFunctionEnhancementInfo
import java.lang.reflect.*
import kotlin.LazyThreadSafetyMode.PUBLICATION
import kotlin.jvm.internal.FunctionBase
import kotlin.reflect.KParameter
import kotlin.reflect.KType
import kotlin.reflect.KTypeParameter
import kotlin.reflect.KTypeProjection
import kotlin.reflect.full.createType
import kotlin.reflect.jvm.internal.calls.arity
import kotlin.reflect.jvm.internal.types.AbstractKType
import kotlin.reflect.jvm.internal.types.KTypeSubstitutor
import kotlin.reflect.jvm.internal.types.MutableCollectionKClassImpl
import kotlin.reflect.jvm.internal.types.createPlatformKType

internal abstract class JavaKFunction(
    container: KDeclarationContainerImpl,
    member: Member,
    rawBoundReceiver: Any?,
    overriddenStorage: KCallableOverriddenStorage,
) : JavaKCallable<Any?>(container, member, rawBoundReceiver, overriddenStorage),
    ReflectKFunction, FunctionBase<Any?>, FunctionWithAllInvokes {
    abstract val parameterTypes: Array<out Class<*>>
    abstract val genericParameterTypes: Array<Type>
    abstract val javaTypeParameters: Array<out TypeVariable<*>>
    abstract val isVararg: Boolean

    abstract val originalParameters: List<KParameter>

    open val originalReturnType: AbstractKType?
        get() = null

    open val overriddenBuiltinValueParameterTypes: List<KType>?
        get() = null

    protected open val predefinedEnhancementInfo: PredefinedFunctionEnhancementInfo?
        get() = null

    protected open fun computeOverriddenFunctionsForEnhancement(): Collection<ReflectKFunction> = emptyList()

    protected val enhancedSignature: EnhancedSignature? by lazy(PUBLICATION) {
        val predefinedEnhancementInfo = predefinedEnhancementInfo
        val isKotlinContainer = (container as MemberContainer<*>).isKotlin
        val overridden = when {
            // Fake override is enhanced only in case it's an intersection override in a Java class
            // (see `FirSignatureEnhancement.isEnhanceableIntersection`).
            overriddenStorage.isFakeOverride -> {
                if (isKotlinContainer) return@lazy null
                overriddenStorage.intersectedFakeOverrides.ifEmpty { return@lazy null }
            }
            isKotlinContainer -> {
                // Callables in Kotlin classes are not enhanced from nullability annotations. Only the predefined enhancement of
                // additional built-in members applies to them (see `getAdditionalFunctions`): either their own, or the one of
                // the additional built-in members they override (e.g. `Collection.spliterator` is enhanced from `Iterable.spliterator`).
                val overridden = computeOverriddenFunctionsForEnhancement()
                if (predefinedEnhancementInfo == null && overridden.isEmpty()) return@lazy null
                overridden
            }
            else -> computeOverriddenFunctionsForEnhancement()
        }

        val overriddenTypeSubstitutor =
            if (isKotlinContainer && overridden.isNotEmpty())
                KTypeSubstitutor(container.typeParameters.associateWith { typeParameter ->
                    KTypeProjection.invariant(
                        createPlatformKType(typeParameter.createType(), typeParameter.createType(nullable = true), isRawType = false)
                    )
                })
            else null

        fun KType.asOverriddenType(): AbstractKType =
            (overriddenTypeSubstitutor?.substituteTopLevelType(this) ?: this) as AbstractKType

        val enhancedReturnType = originalReturnType?.let { originalReturnType ->
            val returnTypeAnnotations =
                if (isKotlinContainer) emptyList() else (member as Method).declaredAnnotations.toList()
            with(ReflectSignatureParts(METHOD_RETURN_TYPE, returnTypeAnnotations)) {
                val qualifiers = originalReturnType.computeIndexedQualifiers(
                    overridden.map { it.returnType.asOverriddenType() }, predefinedEnhancementInfo?.returnTypeInfo,
                )
                originalReturnType.enhance(qualifiers)
            }
        }

        val parameterAnnotations: Array<Array<Annotation>>? = when {
            isKotlinContainer -> null
            member is Method -> member.parameterAnnotations
            member is Constructor<*> -> member.parameterAnnotations
            else -> null
        }

        val hasInstanceParameter = originalParameters.firstOrNull() is InstanceParameter

        var valueParameterIndex = 0
        val enhancedParameters = originalParameters.map { p ->
            // Dispatch receiver parameter (InstanceParameter) type cannot be enhanced.
            if (p !is JavaKParameter) return@map p

            // `parametersInfo` is indexed by value parameter, while `p.index` also counts the instance parameter.
            val predefinedParameterInfo = predefinedEnhancementInfo?.parametersInfo?.getOrNull(valueParameterIndex++)
            // `originalParameters` always include the instance parameter (even for bound references, where it's removed later in
            // `parameters`), so `p.index` is the index in the unbound parameter list, and no shift for the bound receiver is needed.
            val annotations = parameterAnnotations
                ?.getOrNull(computeJavaParameterAnnotationIndexWithWorkarounds(member, p.index, hasInstanceParameter, isBound = false))
                ?.toList().orEmpty()
            with(ReflectSignatureParts(VALUE_PARAMETER, annotations, containerIsVarargParameter = p.isVararg)) {
                val type = p.type as AbstractKType
                val qualifiers = type.computeIndexedQualifiers(
                    overridden.map { it.parameters[p.index].type.asOverriddenType() }, predefinedParameterInfo,
                )
                val enhancedType = type.enhance(qualifiers)
                if (type === enhancedType) p
                else JavaKParameter(p.callable, p.name, enhancedType, p.index, p.kind, p.isVararg)
            }
        }

        // Java type parameter bounds are not enhanced from annotations because JSR-305 type qualifier defaults
        // (e.g. `@ParametersAreNonnullByDefault`) are not supported in kotlin-reflect, and nullability annotations directly on type
        // parameter declarations are not loaded via `getParameterAnnotations`/`getDeclaredAnnotations`.
        EnhancedSignature(enhancedParameters, enhancedReturnType)
    }

    protected class EnhancedSignature(
        val allParameters: List<KParameter>,
        val returnType: KType?,
    )

    override val parameters: List<KParameter> by lazy(PUBLICATION) {
        val allParameters = allParameters
        if (!isReceiverBound) return@lazy allParameters
        // For bound references, recreate all parameters except the bound one, with the correct indices.
        check(allParameters.isNotEmpty()) { "Bound function reference has no parameters: $container.$name" }
        List(allParameters.size - 1) { i ->
            val parameter = allParameters[i + 1]
            check(parameter is JavaKParameter) { "Unexpected parameter type: ${parameter::class.simpleName} ($container.$name)" }
            JavaKParameter(parameter.callable, parameter.name, parameter.type, i, parameter.kind, parameter.isVararg)
        }
    }

    override val typeParameters: List<KTypeParameter> by lazy(PUBLICATION) {
        javaTypeParameters.toKTypeParameters(this)
    }

    override val arity: Int get() = caller.arity

    override val isInline: Boolean get() = false
    override val isExternal: Boolean get() = Modifier.isNative(member.modifiers)
    override val isInfix: Boolean get() = false

    override fun equals(other: Any?): Boolean {
        val that = other.asReflectFunction() ?: return false
        return container == that.container && name == that.name && signature == that.signature && rawBoundReceiver == that.rawBoundReceiver
    }

    override fun hashCode(): Int =
        (container.hashCode() * 31 + name.hashCode()) * 31 + signature.hashCode()

    override fun toString(): String =
        ReflectionObjectRenderer.renderFunction(this)
}

internal val JavaKFunction.knownTypeParameters: Map<TypeVariable<*>, KTypeParameter>
    get() {
        val ownTypeParameters = javaTypeParameters.zip(typeParameters).toMap()
        val container = container as? MutableCollectionKClassImpl<*> ?: return ownTypeParameters
        return ownTypeParameters + container.jClass.typeParameters.zip(container.typeParameters)
    }

internal fun JavaKFunction.computeParameters(): List<KParameter> = buildList {
    val function = this@computeParameters

    val isInnerClassConstructor = member is Constructor<*> && member.declaringClass.isInner
    val knownTypeParameters = knownTypeParameters

    val isEnumValuesValueOfMethod = member.isEnumValuesValueOfMethod()
    val parameterKTypes = overriddenBuiltinValueParameterTypes ?: run {
        val unsubstitutedParameterKTypes =
            if (overriddenStorage.isFakeOverride)
                overriddenStorage.overridden.first().parameters.filter { it.kind == KParameter.Kind.VALUE }.map { it.type }
            else
                genericParameterTypes.map { type ->
                    val nullability = if (isEnumValuesValueOfMethod) TypeNullability.NOT_NULL else TypeNullability.FLEXIBLE
                    type.toKType(knownTypeParameters, nullability)
                }

        unsubstitutedParameterKTypes.map(function::substituteType)
    }

    if (isInnerClassConstructor) {
        add(InstanceParameter(function, member.declaringClass.declaringClass.kotlin))
    } else if (member is Method && !Modifier.isStatic(member.modifiers)) {
        add(InstanceParameter(function, container as MemberContainer<*>))
    }

    val names = Java8ParameterNamesLoader.loadParameterNames(member)
    // Skip synthetic parameters, such as outer class instance and enum name/ordinal.
    val shift = names?.size?.minus(parameterKTypes.size) ?: 0

    for ((i, type) in parameterKTypes.withIndex()) {
        // If constructor is generic, its `genericParameterTypes` does not have the outer class instance parameter.
        // If it's not generic, `genericParameterTypes` delegates to `parameterTypes`, which has the outer class instance parameter. We need
        // to skip this parameter because we've added it as `InstanceParameter` above.
        if (i == 0 && isInnerClassConstructor && parameterKTypes.size == parameterTypes.size) continue

        // Normally, enum name/ordinal parameters are absent in `genericParameterTypes`, however for some reason, they are present for
        // classes compiled by Groovy (see the test `SimpleKotlinGradleIT.testGroovyInterop`). In this case, we must manually skip them.
        // We detect this case by the fact that `genericParameterTypes` and `parameterTypes` have the same size (note that `parameterTypes`
        // always has the types of name/ordinal, `String` and `int`).
        if (i < 2 && member.declaringClass.isEnum && member is Constructor<*> && parameterKTypes.size == parameterTypes.size) continue

        val name = when {
            isEnumValuesValueOfMethod -> StandardNames.DEFAULT_VALUE_PARAMETER.asString()
            names != null -> names.getOrNull(i + shift) ?: error("No parameter with index $i+$shift (name=$name type=$type) in $member")
            else -> "arg$i"
        }

        val isVararg = i == parameterKTypes.lastIndex && isVararg
        add(JavaKParameter(function, name, type, size, KParameter.Kind.VALUE, isVararg = isVararg))
    }
}

private val Class<*>.isInner: Boolean
    get() = declaringClass != null && !Modifier.isStatic(modifiers)
