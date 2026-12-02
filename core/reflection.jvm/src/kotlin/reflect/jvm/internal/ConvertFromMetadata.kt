/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.reflect.jvm.internal

import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap
import org.jetbrains.kotlin.descriptors.runtime.structure.parameterizedTypeArguments
import org.jetbrains.kotlin.descriptors.runtime.structure.primitiveByWrapper
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.java.isCompilerInternalSyntheticAnnotation
import org.jetbrains.kotlin.metadata.jvm.deserialization.JvmProtoBufUtil
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.NameUtils
import org.jetbrains.kotlin.resolve.jvm.JvmPrimitiveType
import org.jetbrains.kotlin.types.model.TypeConstructorMarker
import java.lang.reflect.GenericArrayType
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import kotlin.LazyThreadSafetyMode.PUBLICATION
import kotlin.coroutines.Continuation
import kotlin.jvm.internal.CallableReference
import kotlin.metadata.*
import kotlin.metadata.jvm.*
import kotlin.reflect.*
import kotlin.reflect.jvm.internal.calls.createAnnotationInstance
import kotlin.reflect.jvm.internal.types.AbstractKType
import kotlin.reflect.jvm.internal.types.FlexibleKType
import kotlin.reflect.jvm.internal.types.MutableCollectionKClass
import kotlin.reflect.jvm.internal.types.SimpleKType

internal fun ClassName.toClassId(): ClassId {
    val isLocal = startsWith(".")
    val fullName = if (isLocal) substring(1) else this
    return ClassId(
        FqName(fullName.substringBeforeLast('/', "").replace('/', '.')),
        FqName(fullName.substringAfterLast('/')),
        isLocal,
    )
}

internal fun ClassName.toNonLocalSimpleName(): String {
    require(!startsWith(".")) { "Local class is not supported: $this" }
    return substringAfterLast('/').substringAfterLast('.')
}

internal fun ClassLoader.loadKClass(name: ClassName, forceWrapperClass: Boolean = false): KClass<*>? =
    loadClass(name.toClassId())
        ?.let {
            // For Kotlin code that uses Java wrappers (like Integer), don't return the primitive
            if (forceWrapperClass || JvmPrimitiveType.isWrapperClassInternalName(name)) {
                it
            } else {
                it.primitiveByWrapper ?: it
            }
        }
        ?.kotlin

/**
 * Provides the access to the type parameters of a Kotlin declaration, and allows to obtain a type parameter given its id.
 *
 * @property ownTypeParameters the list of type parameters of this declaration. In case of a class member or an inner class, does not
 *   include type parameters of the enclosing class.
 * @property map the mapping from type parameter "id" to [KTypeParameter] objects. Note that the integer key is not the type parameter's
 *   index, it's the **id** as returned by [KmTypeParameter.id].
 * @property parent the type parameter table of the enclosing declaration, or `null` if there's none.
 */
internal class TypeParameterTable private constructor(
    val ownTypeParameters: List<KTypeParameterImpl>,
    private val map: Map<Int, KTypeParameter>,
    private val parent: TypeParameterTable?,
) {
    /**
     * Provides the mapping from type parameter "id" ([KmTypeParameter.id]) to [KTypeParameter] objects, allowing to look for
     * type parameters not only in the immediate container, but also its containers.
     */
    operator fun get(id: Int): KTypeParameter? = map[id] ?: parent?.get(id)

    companion object {
        @JvmField
        val EMPTY = TypeParameterTable(emptyList(), emptyMap(), null)

        fun create(
            kmTypeParameters: List<KmTypeParameter>,
            parent: TypeParameterTable?,
            container: KTypeParameterOwnerImpl,
            classLoader: ClassLoader,
        ): TypeParameterTable {
            val kTypeParameters = kmTypeParameters.map { km ->
                val unbound = (container as? ReflectKCallable<*>)?.unbind() ?: container
                KTypeParameterImpl(unbound, km.name, km.variance.toKVariance(), km.isReified)
            }
            val map = kmTypeParameters.withIndex().associate { (index, km) -> km.id to kTypeParameters[index] }
            // If we're creating type parameters of a callable that is a fake override, their upper bounds should be substituted with the
            // callable's type substitutor.
            val substitutor = (container as? ReflectKCallable<*>)?.overriddenStorage?.getTypeSubstitutor(kTypeParameters, container.name)
            return TypeParameterTable(kTypeParameters, map, parent).also { table ->
                for ((i, typeParameter) in kTypeParameters.withIndex()) {
                    typeParameter.upperBounds = kmTypeParameters[i].upperBounds.map {
                        // Upper bounds of type parameters should always have underlying wrapper (not primitive) classes.
                        val type = it.toKType(classLoader, table, forceWrapperClass = true)
                        substitutor?.substituteTopLevelType(type) ?: type
                    }.ifEmpty { listOf(StandardKTypes.NULLABLE_ANY) }
                }
            }
        }
    }
}

internal fun KmType.toKType(
    classLoader: ClassLoader,
    typeParameterTable: TypeParameterTable,
    forceWrapperClass: Boolean = false,
    computeJavaType: (() -> Type)? = null,
): AbstractKType {
    lateinit var result: SimpleKType
    val arguments = generateSequence(this) { it.outerType }
        .flatMap { it.arguments }
        .mapIndexed { i, typeArgument ->
            if (typeArgument == KmTypeProjection.STAR)
                KTypeProjection.STAR
            else {
                // Non-null type `kotlin/Int` should have a `KClass` with a primitive class (`int.class` or `Integer.TYPE`), except for the
                // case when it's a generic type argument, where it should be a `KClass` over the wrapper class.
                val argumentType = typeArgument.type?.toKType(
                    classLoader,
                    typeParameterTable,
                    forceWrapperClass = true,
                    if (computeJavaType == null) null else convertTypeArgumentToJavaType({ result }, i),
                )
                KTypeProjection(typeArgument.variance?.toKVariance(), argumentType)
            }
        }
        .toList()

    // Nullable type `kotlin/Int?` should always have a `KClass` with underlying wrapper class (`Integer.class` in Java syntax).
    val kClassifier = classifier.toClassifier(classLoader, typeParameterTable, arguments, isNullable || forceWrapperClass)

    result = SimpleKType(
        kClassifier,
        arguments,
        isNullable,
        lazy(PUBLICATION) {
            annotations
                .filter { !it.className.toClassId().asSingleFqName().isCompilerInternalSyntheticAnnotation }
                .map { it.toAnnotation(classLoader) }
        },
        abbreviatedType?.toKType(classLoader, typeParameterTable),
        isDefinitelyNonNull,
        (classifier as? KmClassifier.Class)?.name == "kotlin/Nothing",
        isSuspend,
        classifier.toMutableCollectionKClass(kClassifier),
        computeJavaType?.let { lazy(PUBLICATION, it) },
    )
    if (isSuspend) {
        // Suspend function types are represented in metadata in a non-trivial way, see kdoc on [KmType.isSuspend].
        result = unwrapSuspendFunctionType(result, computeJavaType)
            ?: throw KotlinReflectionInternalError("Invalid suspend function type: $result")
    }
    flexibleTypeUpperBound?.let { upperBound ->
        if (upperBound.typeFlexibilityId == JvmProtoBufUtil.PLATFORM_TYPE_ID) {
            return FlexibleKType.create(
                result, upperBound.type.toKType(classLoader, typeParameterTable), isRaw, computeJavaType?.let { lazy(PUBLICATION, it) },
            )
        }
    }
    return result
}

private fun unwrapSuspendFunctionType(type: SimpleKType, computeJavaType: (() -> Type)?): SimpleKType? {
    require(type.isSuspendFunctionType) { "Not a suspend function type: $type" }
    val continuationArgument = type.arguments.getOrNull(type.arguments.size - 2)?.type ?: return null
    if (continuationArgument.classifier != Continuation::class) return null
    val returnType = continuationArgument.arguments.singleOrNull()?.type ?: return null
    return SimpleKType(
        type.classifier,
        type.arguments.dropLast(2) + KTypeProjection.invariant(returnType),
        type.isMarkedNullable,
        type.lazyAnnotations,
        type.abbreviation,
        type.isDefinitelyNotNullType,
        type.isNothingType,
        isSuspendFunctionType = true,
        type.mutableCollectionClass,
        computeJavaType?.let { lazy(PUBLICATION, it) },
    )
}

internal fun convertTypeArgumentToJavaType(computeType: () -> AbstractKType, index: Int): () -> Type = {
    val type = computeType()
    val javaParameterizedTypeArguments: List<Type> by lazy(PUBLICATION) { type.javaType!!.parameterizedTypeArguments }
    when (val javaType = type.javaType) {
        is Class<*> -> {
            // It's either an array or a raw type.
            // TODO: return upper bound of the corresponding parameter for a raw type?
            if (javaType.isArray) javaType.componentType else Any::class.java
        }
        is GenericArrayType -> {
            if (index != 0) throw KotlinReflectionInternalError("Array type has been queried for a non-0th argument: $type")
            javaType.genericComponentType
        }
        is ParameterizedType -> {
            val argument = javaParameterizedTypeArguments[index]
            // In "Foo<out Bar>", the JVM type of the first type argument should be "Bar", not "? extends Bar"
            if (argument !is WildcardType) argument
            else argument.lowerBounds.firstOrNull() ?: argument.upperBounds.first()
        }
        else -> throw KotlinReflectionInternalError("Non-generic type has been queried for arguments: $type")
    }
}

private fun KmClassifier.toClassifier(
    classLoader: ClassLoader,
    typeParameterTable: TypeParameterTable,
    typeArguments: List<KTypeProjection>,
    forceWrapperClass: Boolean,
): KClassifier = when (this) {
    is KmClassifier.Class ->
        if (name == "kotlin/Array")
            computeArrayClassifier(typeArguments)
        else
            classLoader.loadKClass(name, forceWrapperClass)
                ?: throw KotlinReflectionInternalError("Class not found: $name")
    is KmClassifier.TypeAlias ->
        KTypeAliasImpl(name.toClassId().asSingleFqName())
    is KmClassifier.TypeParameter ->
        typeParameterTable[id] ?: run {
            // Do not throw exception here until KT-47030 is supported.
            ErrorTypeParameter(id)
        }
}

internal class ErrorTypeParameter(private val id: Int) : KClassifier, TypeConstructorMarker {
    override fun toString(): String = "[Error type parameter $id]"
}

internal fun KmVariance.toKVariance(): KVariance = when (this) {
    KmVariance.IN -> KVariance.IN
    KmVariance.OUT -> KVariance.OUT
    KmVariance.INVARIANT -> KVariance.INVARIANT
}

private fun KmClassifier.toMutableCollectionKClass(kClassifier: KClassifier): MutableCollectionKClass<*>? {
    val classId = (this as? KmClassifier.Class)?.name?.toClassId() ?: return null
    if (!JavaToKotlinClassMap.isMutable(classId)) return null
    return getMutableCollectionKClass(kClassifier as KClass<*>)
}

internal fun KmAnnotation.toAnnotation(classLoader: ClassLoader): Annotation =
    createAnnotationInstance(
        classLoader.loadClass(className.toClassId())
            ?: throw KotlinReflectionInternalError("Annotation class not found: $className"),
        arguments.mapValues { (name, arg) -> arg.toAnnotationArgument(className, name, classLoader) },
    ) as Annotation

private fun KmAnnotationArgument.toAnnotationArgument(
    annotationClassName: ClassName, argumentName: String?, classLoader: ClassLoader,
): Any = when (this) {
    is KmAnnotationArgument.AnnotationValue -> annotation.toAnnotation(classLoader)
    is KmAnnotationArgument.ArrayKClassValue -> {
        var klass = classLoader.loadKClass(className)?.java
            ?: throw KotlinReflectionInternalError("Unresolved class: $className")
        repeat(arrayDimensionCount) {
            klass = klass.createArrayType()
        }
        klass
    }
    is KmAnnotationArgument.ArrayValue -> {
        // We need to create an array of a correct type, and for that we need to look up the type of the corresponding annotation parameter.
        val annotation = classLoader.loadKClass(annotationClassName)?.takeIf { it.java.isAnnotation }
            ?: throw KotlinReflectionInternalError("Not an annotation class: $annotationClassName")
        val parameterType = annotation.constructors.singleOrNull()?.parameters?.singleOrNull { it.name == argumentName }?.type
            ?: throw KotlinReflectionInternalError("No parameter $argumentName found in annotation constructor of $annotationClassName")
        val arrayClass = (parameterType.classifier as? KClass<*>)?.java
            ?: throw KotlinReflectionInternalError("Array parameter type is not a class: $parameterType")
        val componentType =
            if (arrayClass.componentType == KClass::class.java) Class::class.java else arrayClass.componentType
        java.lang.reflect.Array.newInstance(componentType, elements.size).also { array ->
            for ((index, element) in elements.withIndex()) {
                java.lang.reflect.Array.set(array, index, element.toAnnotationArgument(annotationClassName, null, classLoader))
            }
        }
    }
    is KmAnnotationArgument.EnumValue -> {
        val enumClass = classLoader.loadClass(enumClassName.toClassId())
            ?: throw KotlinReflectionInternalError("Unresolved enum class: $enumClassName")
        enumClass.enumConstants.singleOrNull { (it as Enum<*>).name == enumEntryName }
            ?: throw KotlinReflectionInternalError("Unresolved enum entry: $enumClassName.$enumEntryName")
    }
    is KmAnnotationArgument.KClassValue ->
        classLoader.loadClass(className.toClassId())
            ?: throw KotlinReflectionInternalError("Unresolved class: $className")
    is KmAnnotationArgument.UByteValue -> value.toByte()
    is KmAnnotationArgument.UShortValue -> value.toShort()
    is KmAnnotationArgument.UIntValue -> value.toInt()
    is KmAnnotationArgument.ULongValue -> value.toLong()
    is KmAnnotationArgument.LiteralValue<*> -> value
}

internal fun Visibility.toKVisibility(): KVisibility? = when (this) {
    Visibility.INTERNAL -> KVisibility.INTERNAL
    Visibility.PRIVATE -> KVisibility.PRIVATE
    Visibility.PROTECTED -> KVisibility.PROTECTED
    Visibility.PUBLIC -> KVisibility.PUBLIC
    Visibility.PRIVATE_TO_THIS -> KVisibility.PRIVATE
    Visibility.LOCAL -> null
}

internal fun KmProperty.computeJvmSignature(container: KDeclarationContainerImpl): JvmMethodSignature {
    getterSignature?.let { return it }
    val fieldSignature = mapSignature((container as? MemberContainer<*>)?.kmClass)
    val getterName = getBuiltinSpecialPropertyGetterName(name, container)
        ?: (JvmAbi.getterName(fieldSignature.name) + getManglingSuffix(container))
    return JvmMethodSignature(getterName, "()" + fieldSignature.descriptor)
}

// For the complete set of mangling required to compute JVM signatures correctly, see the JVM backend implementation in
// `MethodSignatureMapper.mapFunctionName`. However, note that there are cases which are not applicable to kotlin-reflect.
// Also, we don't need to compute mangling caused by having inline classes in the signature, because such declarations always have the
// JVM signature in the metadata.
private fun KmProperty.getManglingSuffix(container: KDeclarationContainerImpl): String {
    if (visibility == Visibility.INTERNAL && container is KClassImpl<*>) {
        val moduleName = container.moduleName ?: JvmProtoBufUtil.DEFAULT_MODULE_NAME
        return "$" + NameUtils.sanitizeAsJavaIdentifier(moduleName)
    }
    if (visibility == Visibility.PRIVATE && container is KPackageImpl && container.isMultifilePart) {
        return "$" + container.jClass.simpleName
    }
    return ""
}

internal fun createUnboundProperty(property: KmProperty, container: KDeclarationContainerImpl): KotlinKProperty<*> {
    @OptIn(ExperimentalCompanionBlocks::class)
    val receiverCount = when {
        property.contextParameters.isNotEmpty() -> -1
        property.isCompanionBlockMember -> 0
        else ->
            (if (property.receiverParameterType != null) 1 else 0) +
                    (if (container is MemberContainer<*>) 1 else 0)
    }
    val signature = property.computeJvmSignature(container).toString()
    val boundReceiver = CallableReference.NO_RECEIVER
    return when {
        !property.isVar -> when (receiverCount) {
            -1 -> KotlinKPropertyN(container, signature, boundReceiver, property, KCallableOverriddenStorage.EMPTY)
            0 -> KotlinKProperty0(container, signature, boundReceiver, rawBoundContextArguments = emptyList(), property, KCallableOverriddenStorage.EMPTY)
            1 -> KotlinKProperty1<Any?, Any?>(container, signature, boundReceiver, rawBoundContextArguments = emptyList(), property, KCallableOverriddenStorage.EMPTY)
            2 -> KotlinKProperty2<Any?, Any?, Any?>(container, signature, boundReceiver, property, KCallableOverriddenStorage.EMPTY)
            else -> null
        }
        else -> when (receiverCount) {
            -1 -> KotlinKMutablePropertyN(container, signature, boundReceiver, property, KCallableOverriddenStorage.EMPTY)
            0 -> KotlinKMutableProperty0(container, signature, boundReceiver, rawBoundContextArguments = emptyList(), property, KCallableOverriddenStorage.EMPTY)
            1 -> KotlinKMutableProperty1<Any?, Any?>(container, signature, boundReceiver, rawBoundContextArguments = emptyList(), property, KCallableOverriddenStorage.EMPTY)
            2 -> KotlinKMutableProperty2<Any?, Any?, Any?>(container, signature, boundReceiver, property, KCallableOverriddenStorage.EMPTY)
            else -> null
        }
    } ?: throw KotlinReflectionInternalError(
        "Unsupported property: name=${property.name} signature=$signature container=$container"
    )
}

internal fun KmFunction.computeJvmSignature(container: KDeclarationContainerImpl): JvmMethodSignature {
    val mapped = mapSignature((container as? MemberContainer<*>)?.kmClass)
    // When builtins metadata is read by kotlin-metadata-jvm, JVM signatures are computed and stored by
    // `JvmMetadataExtensions.readFunctionExtensions`, but this happens only in the case when they can be easily computed
    // (see `JvmProtoBufUtil.getJvmMethodSignature`). This lightweight computation doesn't support special builtin names, so it uses,
    // for example, `get` instead of `charAt` for `kotlin.CharSequence.get`. So, we need to manually fix the name here.
    val specialName = getBuiltinSpecialFunctionJvmName(name, mapped.descriptor, container) ?: return mapped
    return JvmMethodSignature(specialName, mapped.descriptor)
}

internal fun createUnboundFunction(function: KmFunction, container: KDeclarationContainerImpl): KotlinKFunction {
    val signature = function.computeJvmSignature(container)
    return KotlinKNamedFunction(
        container, signature.toString(), CallableReference.NO_RECEIVER, rawBoundContextArguments = emptyList(), function,
        KCallableOverriddenStorage.EMPTY,
    )
}

internal fun createUnboundConstructor(constructor: KmConstructor, container: KDeclarationContainerImpl): KotlinKFunction {
    val signature = constructor.signature?.toString()
        ?: throw KotlinReflectionInternalError(
            "No signature for constructor (${constructor.valueParameters.size} parameters, declared in $container)"
        )
    return KotlinKConstructor(container, signature, CallableReference.NO_RECEIVER, constructor)
}
