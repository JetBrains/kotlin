/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.reflect.jvm.internal

import org.jetbrains.kotlin.descriptors.runtime.structure.safeClassLoader
import org.jetbrains.kotlin.load.java.SpecialGenericSignatures.Companion.sameAsRenamedInJvmBuiltin
import org.jetbrains.kotlin.name.Name
import java.lang.reflect.Method
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.TypeVariable
import kotlin.LazyThreadSafetyMode.PUBLICATION
import kotlin.metadata.ClassKind
import kotlin.metadata.Modality
import kotlin.reflect.*
import kotlin.reflect.full.createType
import kotlin.reflect.full.isSubtypeOf
import kotlin.reflect.jvm.internal.types.AbstractKType
import kotlin.reflect.jvm.internal.types.KTypeSubstitutor
import kotlin.reflect.jvm.internal.types.ReflectTypeSystemContext
import kotlin.reflect.jvm.internal.types.areEqualKTypes
import kotlin.reflect.jvm.javaField

private object CovariantOverrideComparator : Comparator<ReflectKCallable<*>> {
    override fun compare(a: ReflectKCallable<*>, b: ReflectKCallable<*>): Int {
        val typeParametersEliminator = a.typeParameters.substitutedWith(b.typeParameters) ?: return 0
        val aReturnType = typeParametersEliminator.substituteTopLevelType(a.returnType, a.name)
        val bReturnType = b.returnType

        val aIsSubtypeOfB = aReturnType.isSubtypeOf(bReturnType)
        val bIsSubtypeOfA = bReturnType.isSubtypeOf(aReturnType)
        if (aIsSubtypeOfB && !bIsSubtypeOfA) return -1
        if (bIsSubtypeOfA && !aIsSubtypeOfB) return 1

        val isAFlexible = with(ReflectTypeSystemContext) { (aReturnType as? AbstractKType)?.isFlexible() == true }
        val isBFlexible = with(ReflectTypeSystemContext) { (bReturnType as? AbstractKType)?.isFlexible() == true }
        if (isBFlexible && !isAFlexible) return -1
        if (isAFlexible && !isBFlexible) return 1

        return 0
    }
}

internal typealias MembersJavaSignatureMap = Map<EquatableCallableSignature<EqualityMode.JavaSignature>, ReflectKCallable<*>>
private typealias MutableMembersJavaSignatureMap = MutableMap<EquatableCallableSignature<EqualityMode.JavaSignature>, ReflectKCallable<*>>

private fun ReflectKCallable<*>.isStaticMethodInInterface(kClass: MemberContainer<*>): Boolean =
    isStatic && kClass.classKind == ClassKind.INTERFACE && !isJavaField

/**
 * Non-transitive members don't inherit transitively but appear in the 'members' list of the immediate KClass
 */
internal fun isNonTransitiveMember(kClass: MemberContainer<*>, member: ReflectKCallable<*>): Boolean =
    member.visibility == KVisibility.PRIVATE ||
            // static methods (but not fields) in interfaces are never inherited (neither in Java nor in Kotlin)
            member.isStaticMethodInInterface(kClass)

/**
 * Builds the "transitive" member map, for a single member [name], used to compute 'KClass.members' for every KClass.
 *
 * User facing 'KClass.members' is not "transitive". This map is "transitive".
 *
 * By "transitive" we mean that the map of every inheritor class/interface is a strict superset
 * of their parent classes' maps.
 */
internal fun computeFakeOverrideMembersForName(kClass: MemberContainer<*>, name: String): MembersJavaSignatureMap {
    val (nonTransitiveMembers, declaredMembers) = kClass.getDeclaredMembersByName(name).partition { isNonTransitiveMember(kClass, it) }
    val declaredKotlinSignatures =
        if (kClass.isKotlin) declaredMembers.mapTo(HashSet()) { it.toEquatableCallableSignature(EqualityMode.KotlinSignature) }
        else emptySet()
    val javaSignatureMode = EqualityMode.JavaSignature(isKotlinClass = kClass.isKotlin)
    val isSpecialBuiltinName = Name.identifier(name).sameAsRenamedInJvmBuiltin
    val result: MutableMembersJavaSignatureMap = HashMap()
    for (supertype in kClass.supertypes) {
        val supertypeKClass = supertype.memberContainer
            ?: error(
                "Non-denotable supertypes are not possible. " +
                        "Supertype '$supertype' appears non-denotable in class '$kClass'"
            )
        val substitutor = KTypeSubstitutor.create(supertype)
        for (supertypeMember in getSupertypeMembersByName(supertype, supertypeKClass, name)) { // Recursive call
            val member = supertypeMember.createFakeOverride(kClass, substitutor)
            val kotlinSignature = member.toEquatableCallableSignature(EqualityMode.KotlinSignature)
            if (kotlinSignature in declaredKotlinSignatures) continue
            // A function inherited in a Java class is not visible as a function if it overrides an accessor of a property inherited
            // from another supertype. See `LazyJavaClassMemberScope.computeNonDeclaredFunctions`.
            if (!kClass.isKotlin && member is ReflectKFunction && !member.isStatic && !kClass.isVisibleAsFunctionInCurrentClass(member)) {
                continue
            }
            // Inherited signatures are always compared by the Java signatures. Even for Kotlin classes.
            val javaSignature = kotlinSignature.withEqualityMode(javaSignatureMode).let {
                if (isSpecialBuiltinName && member.isBuiltinWithDifferentJvmNameOverriddenByKotlinName(kClass)) it.withJvmName(name)
                else it
            }
            val existingMember = result[javaSignature]
            result[javaSignature] = if (existingMember == null) member else createIntersectionOverride(existingMember, member)
        }
    }
    if (!kClass.isKotlin) {
        for (member in kClass.computeSpecialBuiltinsFromSupertypes(name, declaredMembers) +
                kClass.computePropertiesOverridesFromSupertypes(name)) {
            val javaSignature = member.toEquatableCallableSignature(javaSignatureMode)
            val existingMember = result[javaSignature]
            result[javaSignature] = if (existingMember == null) member else createIntersectionOverride(existingMember, member)
        }
    }
    for (member in nonTransitiveMembers) {
        // A private Java field is not inherited in subclasses, but it hides fields with the same name inherited from supertypes.
        if (member.isJavaField) {
            result.remove(member.toEquatableCallableSignature(javaSignatureMode))
        }
    }
    for (member in declaredMembers) {
        result[member.toEquatableCallableSignature(javaSignatureMode)] = member
    }
    return result
}

private fun ReflectKCallable<*>.isBuiltinWithDifferentJvmNameOverriddenByKotlinName(kClass: MemberContainer<*>): Boolean {
    if (this !is ReflectKFunction || signature.substringBefore('(') == name) return false
    val overriddenBuiltin = getOverriddenBuiltinWithDifferentJvmName() ?: return false
    // Builtin functions with different JVM names are overridden by Kotlin names in Kotlin mapped builtin subclasses,
    // and by Java names in the rest of the classes.
    return kClass.isKotlin || kClass.hasRealKotlinSuperClassWithOverrideOf(overriddenBuiltin)
}

internal fun MemberContainer<*>.getFunctionsFromSupertypes(name: String): List<ReflectKFunction> = buildList {
    for (supertype in supertypes) {
        val supertypeKClass = supertype.memberContainer ?: continue
        val substitutor = KTypeSubstitutor.create(supertype)
        for (supertypeMember in getSupertypeMembersByName(supertype, supertypeKClass, name)) {
            if (supertypeMember is ReflectKFunction && !supertypeMember.isStatic) {
                add(supertypeMember.createFakeOverride(this@getFunctionsFromSupertypes, substitutor) as ReflectKFunction)
            }
        }
    }
}

internal fun ReflectKCallable<*>.createFakeOverride(subclass: MemberContainer<*>, substitutor: KTypeSubstitutor): ReflectKCallable<*> =
    shallowCopy(
        subclass,
        overriddenStorage.withChainedClassTypeParametersSubstitutor(substitutor).copy(
            isStatic = isStatic,
            originalContainerIfFakeOverride = originalContainer,
            originalCallableTypeParameters = typeParameters,
            overridden = listOf(this),
            intersectedFakeOverrides = emptyList(),
        ),
    )

private fun createIntersectionOverride(a: ReflectKCallable<*>, b: ReflectKCallable<*>): ReflectKCallable<*> {
    val result = minOf(a, b, CovariantOverrideComparator)
    val other = if (result === a) b else a
    val overriddenStorage = result.overriddenStorage.copy(
        modality = computeIntersectionOverrideModality(a, b),
        overridden = result.overriddenStorage.overridden + other.overriddenStorage.overridden,
        intersectedFakeOverrides =
            result.overriddenStorage.intersectedFakeOverrides.ifEmpty { listOf(result) } +
                    other.overriddenStorage.intersectedFakeOverrides.ifEmpty { listOf(other) },
    )
    return when {
        a is ReflectKFunction && b is ReflectKFunction -> result.shallowCopy(
            result.container,
            overriddenStorage.copy(
                forceIsExternal = a.isExternal || b.isExternal,
                forceIsOperator = a.isOperator || b.isOperator,
                forceIsInfix = a.isInfix || b.isInfix,
                forceIsInline = a.isInline || b.isInline,
            ),
        )
        a is ReflectKProperty<*> && b is ReflectKProperty<*> && !a.isJavaField && !b.isJavaField ->
            result.shallowCopy(result.container, overriddenStorage)
        else -> result
    }
}

// See `OverridingUtil.determineModalityForFakeOverride`.
private fun computeIntersectionOverrideModality(a: ReflectKCallable<*>, b: ReflectKCallable<*>): Modality {
    val aModality = a.modality
    val bModality = b.modality
    if (aModality == bModality) return aModality
    if (aModality == Modality.FINAL || bModality == Modality.FINAL) return Modality.FINAL

    // One of the members is open, and the other is abstract. The result is open if there's an open declaration in the hierarchy which is
    // not overridden by any abstract declaration. Otherwise, it's abstract.
    val declarations = LinkedHashSet<ReflectKCallable<*>>()
    a.collectOverriddenDeclarations(declarations, transitively = false)
    b.collectOverriddenDeclarations(declarations, transitively = false)
    val overriddenByOtherDeclarations = HashSet<ReflectKCallable<*>>()
    for (declaration in declarations) {
        for (overridden in declaration.overridden) {
            overridden.collectOverriddenDeclarations(overriddenByOtherDeclarations, transitively = true)
        }
    }
    return if (declarations.any { it.modality == Modality.OPEN && it !in overriddenByOtherDeclarations })
        Modality.OPEN
    else
        Modality.ABSTRACT
}

private fun ReflectKCallable<*>.collectOverriddenDeclarations(result: MutableSet<ReflectKCallable<*>>, transitively: Boolean) {
    if (!overriddenStorage.isFakeOverride) {
        if (!result.add(this) || !transitively) return
    }
    for (overridden in overridden) {
        overridden.collectOverriddenDeclarations(result, transitively)
    }
}

internal fun <T : ReflectKCallable<*>> computeOverriddenCallables(callable: ReflectKCallable<*>): Collection<T> {
    if (callable.overriddenStorage.isFakeOverride) {
        @Suppress("UNCHECKED_CAST")
        return callable.overriddenStorage.overridden as Collection<T>
    }

    val container = callable.container as? MemberContainer<*> ?: return emptyList()
    val thisKotlinSignature = callable.toEquatableCallableSignature(EqualityMode.KotlinSignature)
    return computeOverriddenCallables(container, thisKotlinSignature, substituted = false)
}

internal fun <T : ReflectKCallable<*>> computeOverriddenCallables(
    container: MemberContainer<*>,
    signature: EquatableCallableSignature<EqualityMode.KotlinSignature>,
    substituted: Boolean,
): Collection<T> {
    val result = mutableListOf<T>()
    for (supertype in container.supertypes) {
        val supertypeKClass = supertype.memberContainer ?: continue
        val substitutor = KTypeSubstitutor.create(supertype)
        for (supertypeMember in getSupertypeMembersByName(supertype, supertypeKClass, signature.name)) {
            val isSameKind = when (signature.kind) {
                SignatureKind.FUNCTION -> supertypeMember is ReflectKFunction
                SignatureKind.PROPERTY, SignatureKind.FIELD_IN_JAVA_CLASS -> supertypeMember is ReflectKProperty<*>
            }
            if (!isSameKind) continue
            val fakeOverride = supertypeMember.createFakeOverride(container, substitutor)
            if (signature == fakeOverride.toEquatableCallableSignature(EqualityMode.KotlinSignature)) {
                @Suppress("UNCHECKED_CAST")
                result.add((if (substituted) fakeOverride else supertypeMember) as T)
            }
        }
    }
    return result
}

internal val KType.memberContainer: MemberContainer<*>?
    get() = (this as? AbstractKType)?.mutableCollectionClass as? MemberContainer<*>
        ?: classifier as? MemberContainer<*>

private fun getSupertypeMembersByName(
    supertype: KType,
    supertypeKClass: MemberContainer<*>,
    name: String,
): Collection<ReflectKCallable<*>> {
    // There are no KClass instances for suspend function types before KT-79225, so we create suspend invoke manually.
    if (name == "invoke" && (supertype as? AbstractKType)?.isSuspendFunctionType == true) {
        val functionKmClass = supertypeKClass.kmClass
            ?: throw KotlinReflectionInternalError("No metadata found for function class '$supertypeKClass'")
        val invokeKmFunction = createSuspendFunctionInvoke(supertype.arguments.size - 1, functionKmClass)
        return listOf(createUnboundFunction(invokeKmFunction, supertypeKClass))
    }
    return supertypeKClass.getFakeOverrideMembersByName(name).values
}

internal val ReflectKCallable<*>.originalContainer: KDeclarationContainerImpl
    get() = overriddenStorage.originalContainerIfFakeOverride ?: container

internal val ReflectKCallable<*>.isStatic: Boolean
    get() = overriddenStorage.isStatic ?: run {
        val parameters = (this as? JavaKFunction)?.originalParameters ?: allParameters
        parameters.firstOrNull()?.kind != KParameter.Kind.INSTANCE
    }

private val ReflectKCallable<*>.isJavaField: Boolean
    get() = this is KProperty<*> && this.javaField?.declaringClass?.isKotlinClassOrPackage == false

internal fun <T : EqualityMode> ReflectKCallable<*>.toEquatableCallableSignature(equalityMode: T): EquatableCallableSignature<T> {
    val parameters = (this as? JavaKFunction)?.originalParameters ?: allParameters
    val kotlinParameterTypes = parameters.filter { it.kind != KParameter.Kind.INSTANCE }.map { it.type }
    val kind = when {
        isJavaField -> SignatureKind.FIELD_IN_JAVA_CLASS
        this is KProperty<*> -> SignatureKind.PROPERTY
        this is KFunction<*> -> SignatureKind.FUNCTION
        else -> error("Unknown kind for ${this::class}")
    }
    val isSuspend = (this as? KFunction<*>)?.isSuspend == true
    val functionJvmSignature = (this as? ReflectKFunction)?.signature
    val jvmNameIfFunction = functionJvmSignature?.substringBeforeLast('(')
    val functionJvmDescriptor = functionJvmSignature?.substring(jvmNameIfFunction!!.length)
    val jvmParameterTypes = functionJvmDescriptor?.let {
        container.jClass.safeClassLoader.parseAndLoadDescriptor(it, loadReturnType = false).parameters
    }.orEmpty()
    // JVM signature of an inline class function is the signature of the static "-impl" method, whose first parameter is the receiver.
    val hasReceiverInJvmSignature = functionJvmSignature != null &&
            (originalContainer as? KClassImpl<*>)?.isJvmInlineValue == true &&
            parameters.any { it.kind == KParameter.Kind.INSTANCE } &&
            jvmParameterTypes.size == kotlinParameterTypes.size + (if (isSuspend) 1 else 0) + 1
    val javaParameterTypes = jvmParameterTypes.alignWithKotlinParameters(isSuspend, hasReceiverInJvmSignature)
    return EquatableCallableSignature(
        kind,
        name,
        jvmNameIfFunction,
        typeParameters,
        kotlinParameterTypes,
        javaParameterTypes,
        {
            // Workaround KT-13077: `javaMethod` doesn't work for builtins, so find the method manually, falling back to erased types.
            val method = when (this) {
                is JavaKNamedFunction -> jMethod
                is ReflectKFunction -> findOriginalJavaMethod(jvmNameIfFunction!!, functionJvmDescriptor!!)
                else -> null
            }
            method?.genericParameterTypes?.toList()?.alignWithKotlinParameters(isSuspend, hasReceiverInJvmSignature) ?: javaParameterTypes
        },
        lazy(PUBLICATION) {
            this is ReflectKFunction && getOverriddenBuiltinFunctionWithErasedValueParametersInJava() != null
        },
        isSuspend,
        isStatic,
        equalityMode,
    )
}

// Returns the same method as `javaMethod`, unless the latter is a bridge method, in which case, for a fake override, returns the Java
// method of the original declaration in the class where the member is really declared. For example, for the fake override `invoke` in
// a Java class implementing `Function1<String, Integer>`, `javaMethod` returns the synthetic bridge `invoke(Object): Object` declared
// in the Java class, whose generic parameter types are erased, while this property returns `Function1.invoke(P1)` whose generic
// parameter type is the type variable `P1`.
private fun ReflectKFunction.findOriginalJavaMethod(name: String, desc: String): Method? {
    val method = container.findMethodBySignature(name, desc) ?: return null
    if (!method.isBridge) return method
    val originalContainer = overriddenStorage.originalContainerIfFakeOverride ?: return method
    val jvmName = signature.substringBeforeLast('(')
    return originalContainer.findMethodBySignature(jvmName, signature.substring(jvmName.length)) ?: method
}

// JVM signature of suspend functions has a continuation parameter, and JVM signature of inline class members has a receiver parameter,
// both of which are absent in `kotlinParameterTypes`, so we drop them to keep Java and Kotlin parameter lists aligned.
private fun <T> List<T>.alignWithKotlinParameters(isSuspend: Boolean, hasReceiver: Boolean): List<T> =
    subList(if (hasReceiver) 1 else 0, if (isSuspend) size - 1 else size)

internal val Class<*>.isKotlinClassOrPackage: Boolean
    get() = getAnnotation(Metadata::class.java) != null

internal fun List<KTypeParameter>.substitutedWith(arguments: List<KTypeParameter>): KTypeSubstitutor? {
    if (size != arguments.size) return null
    if (isEmpty()) return KTypeSubstitutor.EMPTY
    val substitutionMap = zip(arguments).associate { (x, y) -> Pair(x, KTypeProjection.invariant(y.createType())) }
    return KTypeSubstitutor(substitutionMap)
}

internal enum class SignatureKind {
    FUNCTION, PROPERTY, FIELD_IN_JAVA_CLASS
}

internal sealed class EqualityMode {
    /**
     * For declared members in Kotlin classes
     */
    data object KotlinSignature : EqualityMode()

    /**
     * For inherited members and declared members in Java classes; and for inherited members in Kotlin classes
     *
     * There is also the third kind of signatures: JVM signatures
     * JVM signature is a plain triple: (jvmName: String, parameters: List<Class<*>>, returnType: Class<*>)
     * Contrary to JVM signature, Java signature doesn't include `returnType`,
     * and Java signatures respect non-raw generic parameter types and method type parameters (including their bounds, see JLS 8.4.4).
     *
     * @param isKotlinClass whether the members belong to a Kotlin class. In Java, a generic method can be overridden by a method whose
     *   signature is the erasure of the generic one (JLS 8.4.2).
     */
    data class JavaSignature(val isKotlinClass: Boolean) : EqualityMode()
}

// Signatures that you can test for equality
internal class EquatableCallableSignature<T : EqualityMode>(
    val kind: SignatureKind,
    val name: String,
    val jvmNameIfFunction: String?,
    val typeParameters: List<KTypeParameter>,
    val kotlinParameterTypes: List<KType>,
    val javaErasedParameterTypes: List<Class<*>>,
    private val computeJavaGenericParameterTypes: () -> List<Type>,
    // E.g. Kotlin's `Collection.contains(E)` is `Collection.contains(Object)` in Java.
    private val overridesBuiltinWithErasedValueParameters: Lazy<Boolean>,
    val isSuspend: Boolean,
    val isStatic: Boolean,
    val equalityMode: T,
) {
    private val javaGenericParameterTypes: List<Type> by lazy(PUBLICATION) {
        computeJavaGenericParameterTypes().also {
            check(it.size == javaErasedParameterTypes.size && javaErasedParameterTypes.size == kotlinParameterTypes.size) {
                "javaGenericParameterTypes.size (${it.size}), javaErasedParameterTypes.size (${javaErasedParameterTypes.size}) and " +
                        "kotlinParameterTypes.size (${kotlinParameterTypes.size}) must be equal. " +
                        "For member: '$name'"
            }
        }
    }

    private val isJavaFunctionSignature: Boolean
        get() = equalityMode is EqualityMode.JavaSignature && kind == SignatureKind.FUNCTION

    init {
        check(
            kind != SignatureKind.FIELD_IN_JAVA_CLASS ||
                    kotlinParameterTypes.isEmpty() && typeParameters.isEmpty() && javaErasedParameterTypes.isEmpty()
        ) {
            "Inconsistent combination of EquatableCallableSignature values. kind: ${kind}, " +
                    "kotlinParameterTypes.isEmpty(): ${kotlinParameterTypes.isEmpty()}," +
                    "typeParameters.isEmpty(): ${typeParameters.isEmpty()}, " +
                    "javaErasedParameterTypes.isEmpty(): ${javaErasedParameterTypes.isEmpty()}." +
                    "For member: '$name'"
        }
    }

    fun <T : EqualityMode> withEqualityMode(equalityMode: T): EquatableCallableSignature<T> =
        EquatableCallableSignature(
            kind, name, jvmNameIfFunction, typeParameters, kotlinParameterTypes, javaErasedParameterTypes, computeJavaGenericParameterTypes,
            overridesBuiltinWithErasedValueParameters, isSuspend, isStatic, equalityMode,
        )

    fun withJvmName(jvmName: String): EquatableCallableSignature<T> =
        EquatableCallableSignature(
            kind, name, jvmName, typeParameters, kotlinParameterTypes, javaErasedParameterTypes, computeJavaGenericParameterTypes,
            overridesBuiltinWithErasedValueParameters, isSuspend, isStatic, equalityMode,
        )

    override fun hashCode(): Int =
        arrayOf<Any>(kind, kotlinParameterTypes.size, isStatic, if (isJavaFunctionSignature) jvmNameIfFunction ?: "" else name)
            .contentHashCode()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EquatableCallableSignature<*>) return false
        check(equalityMode == other.equalityMode) {
            "Equality modes must be the same for member '$name'. Please recreate signatures on inheritance"
        }
        if (kind != other.kind) return false
        if (isSuspend != other.isSuspend) return false
        if (isStatic != other.isStatic) return false
        if (kotlinParameterTypes.size != other.kotlinParameterTypes.size) return false
        return if (isJavaFunctionSignature) equalsByJavaSignature(other) else equalsByKotlinSignature(other)
    }

    private fun equalsByJavaSignature(other: EquatableCallableSignature<*>): Boolean {
        if (jvmNameIfFunction != other.jvmNameIfFunction) return false
        val substitutor = typeParameters.substitutedWith(other.typeParameters)
            ?: return isOverrideEquivalentByErasure(other)
        // Per JLS 8.4.4, methods have the same type parameters only if their bounds are equal after renaming.
        return areEqualTypeParameterBounds(substitutor, other) &&
                javaErasedParameterTypes.indices.all { i -> areEqualJavaParameterTypes(i, other, substitutor) }
    }

    // Per JLS 8.4.2, methods with different type parameters are override-equivalent only if the signature of one of them is the erasure
    // of the signature of the other. This is only possible in Java, see `EqualityMode.JavaSignature`.
    private fun isOverrideEquivalentByErasure(other: EquatableCallableSignature<*>): Boolean =
        !(equalityMode as EqualityMode.JavaSignature).isKotlinClass &&
                (isErasedSignature || other.isErasedSignature) &&
                javaErasedParameterTypes.indices.all { i -> areEqualErasedJavaParameterTypes(i, other) }

    private val isErasedSignature: Boolean
        get() = typeParameters.isEmpty() && javaGenericParameterTypes.all { it is Class<*> }

    private fun areEqualJavaParameterTypes(i: Int, other: EquatableCallableSignature<*>, substitutor: KTypeSubstitutor): Boolean {
        if (!areEqualErasedJavaParameterTypes(i, other)) return false
        // Non-generic types are compared only by erasure. If one of parameter types is raw, they are considered equal,
        // because in Java, it's possible to override generic with raw.
        if (javaGenericParameterTypes[i] !is ParameterizedType || other.javaGenericParameterTypes[i] !is ParameterizedType) return true
        return areEqualKTypes(
            substitutor.substituteTopLevelType(kotlinParameterTypes[i], name),
            other.kotlinParameterTypes[i],
        )
    }

    private fun areEqualErasedJavaParameterTypes(i: Int, other: EquatableCallableSignature<*>): Boolean =
        if (javaGenericParameterTypes[i].isClassTypeParameter || other.javaGenericParameterTypes[i].isClassTypeParameter ||
            // E.g. the original JDK method of `ArrayList<Int>.remove(Int)` is `remove(Object)`, but it's override-equivalent to a method
            // `remove(Integer)` inherited from another supertype.
            overridesBuiltinWithErasedValueParameters.value || other.overridesBuiltinWithErasedValueParameters.value
        ) {
            // The erasure of a class type parameter is its bound, which is useless after the substitution in a subclass,
            // so we compare the substituted Kotlin types instead.
            // Since we don't have type substitutors for Java types, here we abuse KTypes for this purpose
            javaErasedParameterTypes[i].isPrimitive == other.javaErasedParameterTypes[i].isPrimitive &&
                    areEqualKTypes(kotlinParameterTypes[i], other.kotlinParameterTypes[i])
        } else {
            javaErasedParameterTypes[i] == other.javaErasedParameterTypes[i]
        }

    private fun equalsByKotlinSignature(other: EquatableCallableSignature<*>): Boolean {
        if (name != other.name) return false
        val functionTypeParametersEliminator = typeParameters.substitutedWith(other.typeParameters) ?: return false
        if (!areEqualTypeParameterBounds(functionTypeParametersEliminator, other)) return false
        for (i in kotlinParameterTypes.indices) {
            val a = functionTypeParametersEliminator.substituteTopLevelType(kotlinParameterTypes[i], name)
            val b = other.kotlinParameterTypes[i]
            if (!areEqualKTypes(a, b)) return false
        }
        return true
    }

    private fun areEqualTypeParameterBounds(substitutor: KTypeSubstitutor, other: EquatableCallableSignature<*>): Boolean {
        for (i in typeParameters.indices) {
            val typeParameterA = typeParameters[i]
            val typeParameterB = other.typeParameters[i]
            if (typeParameterA.upperBounds.size != typeParameterB.upperBounds.size) return false
            val equalUpperBounds = typeParameterA.upperBounds
                .map { substitutor.substituteTopLevelType(it, name) }
                .sortedUpperBounds(memberNameForDebug = name)
                .zip(typeParameterB.upperBounds.sortedUpperBounds(memberNameForDebug = other.name))
                .all { areEqualKTypes(it.first, it.second) }
            if (!equalUpperBounds) return false
        }
        return true
    }
}

private val Type.isClassTypeParameter: Boolean
    get() = this is TypeVariable<*> && genericDeclaration is Class<*>

/**
 * Those upper bounds are already substituted, so equal lists of upper bounds must also have equal names.
 * The necessary condition for equal upper bounds is equal names.
 *
 * The only false negative case that we are afraid of is when different upper bounds accidentally have the same name.
 * In that case, the list of bounds will be discarded later by areEqualTypes anyway.
 */
private fun List<KType>.sortedUpperBounds(memberNameForDebug: String): List<KType> =
    sortedBy {
        when (
            val classifier = it.classifier ?: error(
                "Upper bounds are always denotable. " +
                        "Upper bounds appear non-denotable for member: '$memberNameForDebug'"
            )
        ) {
            is KClass<*> -> classifier.java.name
            is KTypeParameter -> classifier.name
            else -> error("Unknown upper bound classifier: ${classifier::class}")
        }
    }
