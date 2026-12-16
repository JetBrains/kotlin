/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.reflect.jvm.internal

import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.builtins.jvm.JvmBuiltInsSignatures
import org.jetbrains.kotlin.descriptors.CallableMemberDescriptor
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.runtime.structure.classId
import org.jetbrains.kotlin.incremental.components.NoLookupLocation
import org.jetbrains.kotlin.load.java.BuiltinSpecialProperties
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.java.SpecialGenericSignatures
import org.jetbrains.kotlin.load.java.SpecialGenericSignatures.Companion.sameAsRenamedInJvmBuiltin
import org.jetbrains.kotlin.load.java.getPropertyNamesCandidatesByAccessorName
import org.jetbrains.kotlin.load.kotlin.SignatureBuildingComponents
import org.jetbrains.kotlin.load.kotlin.internalName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.resolve.scopes.MemberScope
import org.jetbrains.kotlin.util.OperatorNameConventions
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.jvm.internal.CallableReference.NO_RECEIVER
import kotlin.metadata.ClassKind
import kotlin.metadata.kind
import kotlin.reflect.KMutableProperty
import kotlin.reflect.KProperty1
import kotlin.reflect.KVisibility
import kotlin.reflect.full.isSubtypeOf
import kotlin.reflect.full.valueParameters
import kotlin.reflect.jvm.internal.MemberBelonginess.DECLARED
import kotlin.reflect.jvm.internal.MemberBelonginess.INHERITED
import kotlin.reflect.jvm.internal.types.KTypeSubstitutor
import kotlin.reflect.jvm.internal.types.MutableCollectionKClass
import kotlin.reflect.jvm.internal.types.areEqualKTypes
import java.lang.Deprecated as JavaLangDeprecated

private const val ENUM_ENTRIES_PROPERTY_NAME = "entries"

internal fun MemberContainer<*>.computeDeclaredMembers(): Collection<ReflectKCallable<*>> =
    declaredMemberNames.flatMap(this::getDeclaredMembersByName)

internal fun MemberContainer<*>.computeAllMembers(): Collection<ReflectKCallable<*>> {
    val names: Collection<String> =
        if (this is KClassImpl<*> && (useK1Implementation || isComplicatedBuiltinSubclass)) {
            getMemberNamesFromDescriptors()
        } else buildSet {
            // All member names of this class are the _declared_ member names of this class plus declared member names of all its direct and
            // indirect supertypes. We can't obtain names from each supertype's `members`, because those have already had inherited statics
            // and cross-package package-private members filtered out, even though such members may still be visible in a subclass (e.g. a
            // Java static method inherited through a Kotlin class).
            collectDeclaredMemberNamesTransitively(this, hashSetOf())
        }
    return names.flatMap(this::getMembersByName)
}

private fun MemberContainer<*>.collectDeclaredMemberNamesTransitively(
    result: MutableSet<String>,
    visited: MutableSet<MemberContainer<*>>,
) {
    if (!visited.add(this)) return
    result.addAll(declaredMemberNames)
    for (supertype in supertypes) {
        supertype.memberContainer?.collectDeclaredMemberNamesTransitively(result, visited)
    }
}

internal fun KClassImpl<*>.computeDeclaredMembersByName(name: String): Collection<ReflectKCallable<*>> = buildList {
    val kClass = this@computeDeclaredMembersByName
    // TODO: This is a temporary workaround for KT-89979.
    //  Otherwise, `Array::class.members` fails with `java.lang.ClassNotFoundException: kotlin.Array`.
    //  This explicit check hides that particular case. Direct usages of `Array::of`, `List::of` etc.
    //  are still broken.
    val isOperatorOfInArray = classId == StandardClassIds.Array && name == OperatorNameConventions.OF.asString()
    if (isOperatorOfInArray) return@buildList
    if (useK1Implementation || isComplicatedBuiltinSubclass) {
        addAll(getDescriptorBasedFunctions(memberScope, DECLARED, name))
        addAll(getDescriptorBasedProperties(memberScope, DECLARED, name))
        addAll(getDescriptorBasedFunctions(staticScope, DECLARED, name))
        addAll(getDescriptorBasedProperties(staticScope, DECLARED, name))
    } else if (kmClass != null) {
        addAll(computeDeclaredMembersFromMetadata(name))
    } else {
        searchMethodsByNameWithoutBuiltinMagic(name).filterTo(this) { isVisibleAsFunctionInCurrentClass(it) }
        if (Name.identifier(name).isSpecialBuiltinName) {
            addOverriddenSpecialMethods(name, this, this, ::searchMethodsByNameWithoutBuiltinMagic)
        }
        for (method in declaredJavaMethods) {
            if (method.name == name && Modifier.isStatic(method.modifiers) && !method.isSynthetic) {
                add(JavaKNamedFunction(kClass, method, NO_RECEIVER, KCallableOverriddenStorage.EMPTY))
            }
        }

        for (field in declaredJavaFields) {
            if (field.isEnumConstant || field.isSynthetic || field.name != name) continue
            when {
                Modifier.isStatic(field.modifiers) -> when {
                    Modifier.isFinal(field.modifiers) ->
                        add(JavaFieldKProperty0<Any?>(kClass, field, NO_RECEIVER, KCallableOverriddenStorage.EMPTY))
                    else ->
                        add(JavaFieldKMutableProperty0<Any?>(kClass, field, NO_RECEIVER, KCallableOverriddenStorage.EMPTY))
                }
                else -> when {
                    Modifier.isFinal(field.modifiers) ->
                        add(JavaFieldKProperty1<Any?, Any?>(kClass, field, NO_RECEIVER, KCallableOverriddenStorage.EMPTY))
                    else ->
                        add(JavaFieldKMutableProperty1<Any?, Any?>(kClass, field, NO_RECEIVER, KCallableOverriddenStorage.EMPTY))
                }
            }
        }

        val propertiesFromSupertypes = getPropertiesFromSupertypes(name)
        if (propertiesFromSupertypes.isNotEmpty()) {
            addPropertyOverrideByMethod(propertiesFromSupertypes, this, handledProperties = null) {
                searchMethodsByNameWithoutBuiltinMagic(it)
            }
        }

        if (jClass.isEnum && name == ENUM_ENTRIES_PROPERTY_NAME) {
            @Suppress("UNCHECKED_CAST")
            add(JavaEnumEntriesKProperty(kClass as KClassImpl<out Enum<*>>))
        }

        if (jClass.isAnnotation) {
            for (method in declaredJavaMethods) {
                if (method.name == name && !method.isSynthetic) {
                    add(JavaAnnotationMethodKProperty1<Any?, Any?>(kClass, method, NO_RECEIVER, KCallableOverriddenStorage.EMPTY))
                }
            }
        }
    }
}

/**
 * Returns properties inherited from supertypes of this Java class, whose accessors are overridden by methods which are also inherited
 * from supertypes (see example in KT-91809).
 */
internal fun MemberContainer<*>.computePropertiesOverridesFromSupertypes(name: String): Collection<ReflectKCallable<*>> {
    val propertiesFromSupertypes = getPropertiesFromSupertypes(name)
    if (propertiesFromSupertypes.isEmpty()) return emptyList()

    val handledProperties = hashSetOf<KProperty1<*, *>>()

    addPropertyOverrideByMethod(propertiesFromSupertypes, arrayListOf(), handledProperties) {
        searchMethodsByNameWithoutBuiltinMagic(it)
    }

    val propertiesOverridesFromSuperTypes = arrayListOf<ReflectKCallable<*>>()

    addPropertyOverrideByMethod(propertiesFromSupertypes - handledProperties, propertiesOverridesFromSuperTypes, handledProperties = null) {
        searchMethodsInSupertypesWithoutBuiltinMagic(it)
    }

    return propertiesOverridesFromSuperTypes.map { it.createFakeOverride(this, KTypeSubstitutor.EMPTY) }
}

internal fun MemberContainer<*>.computeDeclaredMembersFromMetadata(name: String): Collection<ReflectKCallable<*>> = buildList {
    val kClass = this@computeDeclaredMembersFromMetadata
    val kmClass = kmClass ?: throw KotlinReflectionInternalError("Should be called only for Kotlin classes: $kClass")
    for (function in kmClass.functions) {
        if (function.name == name) {
            add(createUnboundFunction(function, kClass))
        }
    }
    for (property in kmClass.properties) {
        if (property.name == name) {
            add(createUnboundProperty(property, kClass))
        }
    }
    if (kmClass.kind == ClassKind.ENUM_CLASS) {
        when (name) {
            StandardNames.ENUM_VALUES.asString() -> add(createUnboundFunction(createEnumValuesKmFunction(kClass), kClass))
            StandardNames.ENUM_VALUE_OF.asString() -> add(createUnboundFunction(createEnumValueOfKmFunction(kClass), kClass))
            StandardNames.ENUM_ENTRIES.asString() -> add(createUnboundProperty(createEnumEntriesKmProperty(kClass), kClass))
        }
    }
    additionalFunctions.filterTo(this) { it.name == name }
}

internal fun MemberContainer<*>.computeMembersByName(name: String): Collection<ReflectKCallable<*>> =
    if (this is KClassImpl<*> && (useK1Implementation || isComplicatedBuiltinSubclass)) {
        buildList {
            addAll(getDeclaredMembersByName(name))
            addAll(getDescriptorBasedFunctions(memberScope, INHERITED, name))
            addAll(getDescriptorBasedProperties(memberScope, INHERITED, name))
            addAll(getDescriptorBasedFunctions(staticScope, INHERITED, name))
            addAll(getDescriptorBasedProperties(staticScope, INHERITED, name))
        }
    } else {
        val isKotlin = isKotlin
        val members = getFakeOverrideMembersByName(name).filterNot { (_, member) ->
            // Kotlin classes never inherit static members (neither from Java, nor from Kotlin).
            (isKotlin && member.isStatic && member.overriddenStorage.isFakeOverride) ||
                    (member.isPackagePrivate && member.originalContainer.jClass.`package` != java.`package`)
        }
        members.values + getDeclaredMembersByName(name).filter { isNonTransitiveMember(this, it) }
    }

internal fun KClassImpl<*>.computeDeclaredMemberNames(): Set<String> =
    if (useK1Implementation || isComplicatedBuiltinSubclass) {
        getMemberNamesFromDescriptors()
    } else if (kmClass != null) {
        computeDeclaredMemberNamesFromMetadata()
    } else buildSet {
        for (method in declaredJavaMethods) {
            if (!method.isSynthetic) add(method.name)
        }
        for (field in declaredJavaFields) {
            if (!field.isEnumConstant && !field.isSynthetic) add(field.name)
        }
        val visited = hashSetOf<MemberContainer<*>>()
        for (supertype in supertypes) {
            // Declared method `getX` in a Java class won't be loaded as a KFunction if it overrides a property getter from the base Kotlin
            // class (see `isVisibleAsFunctionInCurrentClass`), it will be loaded as a property getter instead. We cannot deduce the name
            // of the property from the name of the getter (`getX` -> `x` or `X`?), so we get all property names from supertypes.
            supertype.memberContainer?.collectDeclaredMemberNamesTransitively(this, visited)
        }
        if (jClass.isEnum) {
            add(ENUM_ENTRIES_PROPERTY_NAME)
        }
    }

internal fun MemberContainer<*>.computeDeclaredMemberNamesFromMetadata(): Set<String> = buildSet {
    val kmClass = kmClass ?: throw KotlinReflectionInternalError("Should be called only for Kotlin classes: $this")
    for (function in kmClass.functions) {
        add(function.name)
    }
    for (property in kmClass.properties) {
        add(property.name)
    }
    if (kmClass.kind == ClassKind.ENUM_CLASS) {
        add(StandardNames.ENUM_VALUES.asString())
        add(StandardNames.ENUM_VALUE_OF.asString())
        add(StandardNames.ENUM_ENTRIES.asString())
    }
    additionalFunctions.mapTo(this, ReflectKCallable<*>::name)
}

private fun KClassImpl<*>.getMemberNamesFromDescriptors(): Set<String> = buildSet {
    memberScope.getFunctionNames().mapTo(this, Name::asString)
    memberScope.getVariableNames().mapTo(this, Name::asString)
    staticScope.getFunctionNames().mapTo(this, Name::asString)
    staticScope.getVariableNames().mapTo(this, Name::asString)
}

private fun KClassImpl<*>.getDescriptorBasedFunctions(
    scope: MemberScope, belonginess: MemberBelonginess, name: String,
): Collection<DescriptorKFunction> =
    scope.getContributedFunctions(Name.identifier(name), NoLookupLocation.FROM_REFLECTION).createCallables(this, belonginess)

private fun KClassImpl<*>.getDescriptorBasedProperties(
    scope: MemberScope, belonginess: MemberBelonginess, name: String,
): Collection<DescriptorKProperty<*>> =
    scope.getContributedVariables(Name.identifier(name), NoLookupLocation.FROM_REFLECTION).createCallables(this, belonginess)

private inline fun <reified T : DescriptorKCallable<*>> Collection<CallableMemberDescriptor>.createCallables(
    container: KClassImpl<*>, belonginess: MemberBelonginess,
): List<T> = mapNotNull { descriptor ->
    if (descriptor.visibility != DescriptorVisibilities.INVISIBLE_FAKE && belonginess.accept(descriptor))
        descriptor.accept(CreateNonConstructorKCallableVisitor(container), Unit) as T else null
}

private enum class MemberBelonginess {
    DECLARED,
    INHERITED;

    fun accept(member: CallableMemberDescriptor): Boolean =
        member.kind.isReal == (this == DECLARED)
}

internal fun MemberContainer<*>.isVisibleAsFunctionInCurrentClass(function: ReflectKFunction): Boolean {
    if (getPropertyNamesCandidatesByAccessorName(Name.identifier(function.name)).any { propertyName ->
            getPropertiesFromSupertypes(propertyName.asString()).any { property ->
                doesClassOverrideProperty(property) { accessorName ->
                    // This lambda should return property accessors available in this class by their name
                    // If 'accessorName' is current function we return only it just because we check exactly
                    // that current method is override of accessor
                    if (function.name == accessorName)
                        listOf(function)
                    else
                        searchMethodsByNameWithoutBuiltinMagic(accessorName) + searchMethodsInSupertypesWithoutBuiltinMagic(accessorName)
                } && (property is KMutableProperty<*> || !JvmAbi.isSetterName(function.name))
            }
        }) return false

    // Only Java methods can override special built-in functions by the JVM name or by the JVM descriptor with erased value parameters.
    if (function !is JavaKNamedFunction) return true

    return !doesOverrideRenamedBuiltins(function) &&
            !shouldBeVisibleAsOverrideOfBuiltInWithErasedValueParameters(function)
}

private fun MemberContainer<*>.searchMethodsInSupertypesWithoutBuiltinMagic(name: String): Collection<ReflectKFunction> =
    getFunctionsFromSupertypes(name).filterNot {
        it.doesOverrideBuiltinWithDifferentJvmName() || it.getOverriddenBuiltinFunctionWithErasedValueParametersInJava() != null
    }

// See `LazyJavaClassMemberScope.shouldBeVisibleAsOverrideOfBuiltInWithErasedValueParameters`.
private fun MemberContainer<*>.shouldBeVisibleAsOverrideOfBuiltInWithErasedValueParameters(function: JavaKNamedFunction): Boolean {
    if (!Name.identifier(function.name).sameAsBuiltinMethodWithErasedValueParameters) return false
    return getFunctionsFromSupertypes(function.name).any { candidate ->
        val overriddenBuiltin = candidate.getOverriddenBuiltinFunctionWithErasedValueParametersInJava()
        overriddenBuiltin != null && function.hasSameJvmDescriptorButDoesNotOverride(overriddenBuiltin, candidate)
    }
}

// See `LazyJavaClassMemberScope.hasSameJvmDescriptorButDoesNotOverride`.
private fun JavaKNamedFunction.hasSameJvmDescriptorButDoesNotOverride(
    builtinWithErasedParameters: ReflectKFunction,
    superDescriptor: ReflectKFunction,
): Boolean =
    signature.substringBeforeLast(')') == builtinWithErasedParameters.signature.substringBeforeLast(')') &&
            !doesOverride(superDescriptor)

// See `LazyJavaClassMemberScope.doesOverride`.
private fun ReflectKFunction.doesOverride(superDescriptor: ReflectKFunction): Boolean =
    toEquatableCallableSignature(EqualityMode.KotlinSignature) == superDescriptor.toEquatableCallableSignature(EqualityMode.KotlinSignature)

// See `LazyJavaClassMemberScope.doesOverrideRenamedBuiltins`.
private fun MemberContainer<*>.doesOverrideRenamedBuiltins(function: JavaKNamedFunction): Boolean {
    // e.g. 'removeAt' or 'toInt'
    val builtinName =
        SpecialGenericSignatures.getBuiltinFunctionNamesByJvmName(Name.identifier(function.name))?.asString() ?: return false
    val builtinSpecialFromSuperTypes =
        getFunctionsFromSupertypes(builtinName).filter { it.doesOverrideBuiltinWithDifferentJvmName() }
    if (builtinSpecialFromSuperTypes.isEmpty()) return false

    val functionWithKotlinName = function.createRenamedCopy(builtinName)

    return builtinSpecialFromSuperTypes.any { doesOverrideRenamedFunction(it, functionWithKotlinName) }
}

// See `LazyJavaClassMemberScope.doesOverrideRenamedDescriptor`.
private fun doesOverrideRenamedFunction(superFunction: ReflectKFunction, subFunction: JavaKNamedFunction): Boolean {
    // Compare Java signatures by JVM names and parameter types, which allows to distinguish `remove(int)` and `remove(E)` in Java.
    val equalityMode = EqualityMode.JavaSignature(isKotlinClass = false)
    return superFunction.toEquatableCallableSignature(equalityMode) == subFunction.toEquatableCallableSignature(equalityMode)
}

private val Name.isSpecialBuiltinName: Boolean
    get() = sameAsRenamedInJvmBuiltin || sameAsBuiltinMethodWithErasedValueParameters

/**
 * Returns overrides of special builtin functions (which have a different name, or erased value parameters in JVM), which are inherited
 * from supertypes of this Java class, by methods which are also inherited from supertypes. E.g. `B.contains`:
 *
 *     // FILE: A.java
 *     public class A {
 *         public boolean contains(Object o) { return true; }
 *     }
 *     // FILE: B.java
 *     public abstract class B extends A implements java.util.Collection<String> {}
 *
 * See `LazyJavaClassMemberScope.computeNonDeclaredFunctions`.
 */
internal fun MemberContainer<*>.computeSpecialBuiltinsFromSupertypes(
    name: String,
    alreadyDeclaredFunctions: Collection<ReflectKCallable<*>>,
): Collection<ReflectKFunction> {
    if (!Name.identifier(name).isSpecialBuiltinName) return emptyList()

    val specialBuiltinsFromSuperTypes = arrayListOf<JavaKNamedFunction>()
    addOverriddenSpecialMethods(
        name, alreadyDeclaredFunctions, specialBuiltinsFromSuperTypes, ::searchMethodsInSupertypesWithoutBuiltinMagic,
    )
    return specialBuiltinsFromSuperTypes
}

// See `LazyJavaClassMemberScope.addOverriddenSpecialMethods`.
private fun MemberContainer<*>.addOverriddenSpecialMethods(
    name: String,
    alreadyDeclaredFunctions: Collection<ReflectKCallable<*>>,
    result: MutableCollection<in JavaKNamedFunction>,
    functions: (String) -> Collection<ReflectKFunction>,
) {
    val methods = hashSetOf<Method>()
    for (function in getFunctionsFromSupertypes(name)) {
        for (override in listOfNotNull(
            obtainOverrideForBuiltinWithDifferentJvmName(function, functions, name),
            obtainOverrideForBuiltInWithErasedValueParametersInJava(function, functions, alreadyDeclaredFunctions),
        )) {
            if (methods.add(override.jMethod)) {
                result.add(override)
            }
        }
    }
}

// See `LazyJavaClassMemberScope.obtainOverrideForBuiltInWithErasedValueParametersInJava`.
private fun MemberContainer<*>.obtainOverrideForBuiltInWithErasedValueParametersInJava(
    function: ReflectKFunction,
    functions: (String) -> Collection<ReflectKFunction>,
    alreadyDeclaredFunctions: Collection<ReflectKCallable<*>>,
): JavaKNamedFunction? {
    val overriddenBuiltin = function.getOverriddenBuiltinFunctionWithErasedValueParametersInJava() ?: return null

    return createOverrideForBuiltinFunctionWithErasedParameterIfNeeded(overriddenBuiltin, function, functions)
        ?.takeIf(::isVisibleAsFunctionInCurrentClass)
        // Unlike in the compiler, there are no hidden declarations in reflection, so we don't create hidden function here.
        ?.takeIf { override ->
            alreadyDeclaredFunctions.none { it is JavaKNamedFunction && it.jMethod != override.jMethod && it.doesOverride(function) }
        }
}

// See `LazyJavaClassMemberScope.createOverrideForBuiltinFunctionWithErasedParameterIfNeeded`.
private fun createOverrideForBuiltinFunctionWithErasedParameterIfNeeded(
    overriddenBuiltin: ReflectKFunction,
    overridden: ReflectKFunction,
    functions: (String) -> Collection<ReflectKFunction>,
): JavaKNamedFunction? =
    functions(overridden.name).firstNotNullOfOrNull { function ->
        (function as? JavaKNamedFunction)?.takeIf { it.hasSameJvmDescriptorButDoesNotOverride(overriddenBuiltin, overridden) }
    }?.createCopyWithValueParameterTypes(overridden.valueParameters.map { it.type })

// See `LazyJavaClassMemberScope.obtainOverrideForBuiltinWithDifferentJvmName`.
// Note that as opposed to the compiler, we don't create a hidden copy if the builtin is already accidentally overridden by a Java method
// with the Kotlin name (e.g. `java.nio.CharBuffer.get`), because there are no hidden declarations in reflection.
private fun obtainOverrideForBuiltinWithDifferentJvmName(
    function: ReflectKFunction,
    functions: (String) -> Collection<ReflectKFunction>,
    name: String,
): JavaKNamedFunction? {
    val overriddenBuiltin = function.getOverriddenBuiltinWithDifferentJvmName() ?: return null

    val nameInJava = getJvmMethodNameIfSpecial(overriddenBuiltin)!!
    for (method in functions(nameInJava)) {
        if (method !is JavaKNamedFunction) continue

        val renamedCopy = method.createRenamedCopy(name)

        if (doesOverrideRenamedFunction(function, renamedCopy)) {
            return renamedCopy
        }
    }

    return null
}

private fun MemberContainer<*>.searchMethodsByNameWithoutBuiltinMagic(name: String? = null): List<JavaKNamedFunction> {
    require(kmClass == null) { "Should be called only for Java classes: $this" }
    if (jClass.isAnnotation) return emptyList()
    return declaredJavaMethods.mapNotNull { method ->
        if ((name != null && method.name != name) || Modifier.isStatic(method.modifiers) || method.isSynthetic) null
        else JavaKNamedFunction(this, method, NO_RECEIVER, KCallableOverriddenStorage.EMPTY)
    }
}

internal fun MemberContainer<*>.getPropertiesFromSupertypes(name: String): List<KProperty1<*, *>> =
    supertypes.flatMap { supertype ->
        val supertypeKClass = supertype.memberContainer ?: return@flatMap emptyList()
        val substitutor = KTypeSubstitutor.create(supertype)
        supertypeKClass.getMembersByName(name).mapNotNull { property ->
            if (property is KProperty1<*, *> && property is ReflectKProperty<*> && property.visibility != KVisibility.PRIVATE)
                property.createFakeOverride(this, substitutor) as KProperty1<*, *>
            else null
        }
    }

private fun MemberContainer<*>.doesClassOverrideProperty(
    property: KProperty1<*, *>,
    functions: (String) -> Collection<ReflectKFunction>,
): Boolean {
    // Java fields cannot be overridden.
    if (property is JavaFieldKProperty<*>) return false

    val getter = property.findGetterOverride(this, functions)
    val setter = property.findSetterOverride(functions)

    if (getter == null) return false
    if (property !is KMutableProperty<*>) return true

    return setter != null && setter.modality == getter.modality
}

private fun KProperty1<*, *>.findGetterOverride(
    container: MemberContainer<*>,
    functions: (String) -> Collection<ReflectKFunction>,
): ReflectKFunction? {
    val overriddenBuiltinProperty = getOverriddenBuiltinPropertyWithDifferentJvmName(name, container)
    val specialGetterName = overriddenBuiltinProperty?.second?.let { fqName ->
        BuiltinSpecialProperties.PROPERTY_FQ_NAME_TO_JVM_GETTER_NAME_MAP[fqName]?.asString()
    }
    if (specialGetterName != null && !container.hasRealKotlinSuperClassWithOverrideOf(overriddenBuiltinProperty.first)) {
        return findGetterByName(specialGetterName, functions)
    }

    return findGetterByName(JvmAbi.getterName(name), functions)
}

private fun KProperty1<*, *>.findGetterByName(
    getterName: String,
    functions: (String) -> Collection<ReflectKFunction>,
): ReflectKFunction? =
    functions(getterName).firstOrNull { function ->
        function.valueParameters.isEmpty() && function.returnType.isSubtypeOf(returnType)
    }

private fun KProperty1<*, *>.findSetterOverride(
    functions: (String) -> Collection<ReflectKFunction>,
): ReflectKFunction? =
    functions(JvmAbi.setterName(name)).firstOrNull { function ->
        val valueParameters = function.valueParameters
        valueParameters.size == 1 && function.returnType == StandardKTypes.UNIT_RETURN_TYPE &&
                areEqualKTypes(valueParameters.single().type, returnType)
    }

// Additional functions are the Java methods of a built-in class's Java analogue that should be visible on the Kotlin class but are not
// declared in its metadata. This is the reflection counterpart of `JvmBuiltInsCustomizer.getAdditionalFunctions`.
internal fun MemberContainer<*>.getAdditionalFunctions(): List<ReflectKFunction> {
    if (!isMappedBuiltin || this == Any::class) return emptyList()
    val kmClass = kmClass ?: return emptyList()

    // Property accessors must not be loaded as functions; the compiler filters them out because they override the corresponding
    // property accessors declared in this class. Unlike functions (handled below), reflection keeps properties and functions separate,
    // so they are not deduplicated against each other automatically.
    val getterLikeNames = HashSet<String>()   // matched against 0-arg methods, e.g. Enum.name()/ordinal() and Throwable.getMessage()
    val setterLikeNames = HashSet<String>()   // matched against 1-arg methods
    for (property in kmClass.properties) {
        getterLikeNames += property.name
        getterLikeNames += JvmAbi.getterName(property.name)
        getBuiltinSpecialPropertyGetterName(property.name, this)?.let(getterLikeNames::add)
        setterLikeNames += JvmAbi.setterName(property.name)
    }

    // JVM signatures of functions declared in this class's metadata, used to avoid replacing a Kotlin function (which has proper
    // Kotlin types) with a Java method (which has flexible types), e.g. `Enum.clone`.
    val declaredJvmSignatures = kmClass.functions.mapTo(HashSet()) {
        it.mapSignature(kmClass).toString()
    }

    val declaredMethods = if (methodOwner == jClass) declaredJavaMethods else methodOwner.declaredMethods.asList()
    return declaredMethods.mapNotNull { method ->
        if (Modifier.isStatic(method.modifiers) || method.isSynthetic) return@mapNotNull null
        if (!Modifier.isPublic(method.modifiers) && !Modifier.isProtected(method.modifiers)) return@mapNotNull null
        if (method.isAnnotationPresent(JavaLangDeprecated::class.java)) return@mapNotNull null

        val parameterCount = method.parameterTypes.size
        if (parameterCount == 0 && method.name in getterLikeNames) return@mapNotNull null
        if (parameterCount == 1 && method.name in setterLikeNames) return@mapNotNull null

        // Skip a Java method if it corresponds to a function already present in the Kotlin class: either declared in its metadata, or
        // inherited from a supertype (e.g. `equals`/`hashCode`/`toString` from `kotlin.Any`, or `compareTo` from `Comparable`).
        // Otherwise the Java-based function, which has flexible types (`equals(Any!)` instead of `equals(Any?)`), would replace the
        // Kotlin one. This mirrors the `kotlinVersions` check in `JvmBuiltInsCustomizer.getAdditionalFunctions`.
        if (method.jvmSignature in declaredJvmSignatures) return@mapNotNull null

        // Skip a Java method which is an override of a Kotlin builtin function with a different JVM name, e.g. `java.lang.Byte.byteValue()`
        // for `kotlin.Number.toByte()`. The compiler never loads such methods as separate functions (see
        // `LazyJavaClassMemberScope.isVisibleAsFunction`), and the Kotlin function (`toByte`) is already present in the Kotlin class.
        // It can't be detected via `overridden` below because the Kotlin name differs from the Java one.
        if (method.doesOverrideRenamedBuiltins(methodOwner)) return@mapNotNull null

        if (isMutabilityViolation(method)) return@mapNotNull null

        when (method.getJdkMethodStatus(methodOwner)) {
            JdkMemberStatus.DROP -> return@mapNotNull null
            // Hidden-for-resolution members are still listed by reflection, except in final classes where the compiler drops them.
            JdkMemberStatus.HIDDEN -> if (isFinal) return@mapNotNull null
            JdkMemberStatus.VISIBLE, JdkMemberStatus.DEPRECATED_LIST_METHODS, JdkMemberStatus.NOT_CONSIDERED -> {}
        }

        // Note that it's fine to override another additional function, e.g. `java.lang.String.chars` overrides `CharSequence.chars`.
        val function = JavaKNamedFunction(this, method, NO_RECEIVER, KCallableOverriddenStorage.EMPTY)
        if (function.overridden.any { it !is JavaKNamedFunction }) return@mapNotNull null

        function
    }
}

// See `JvmBuiltInsCustomizer.isMutabilityViolation`.
private fun MemberContainer<*>.isMutabilityViolation(method: Method): Boolean {
    val isMutable = this is MutableCollectionKClass<*>
    val jvmDescriptor = method.jvmSignature
    val signature = SignatureBuildingComponents.signature(methodOwner.classId.internalName, jvmDescriptor)
    if ((signature in JvmBuiltInsSignatures.MUTABLE_METHOD_SIGNATURES) xor isMutable) return true

    val mutableClass = (if (isMutable) this else getMutableCollectionKClass(this)) as? MemberContainer<*> ?: return false
    return mutableClass.hasFunctionWithSignatureInHierarchy(jvmDescriptor, hashSetOf())
}

private fun MemberContainer<*>.hasFunctionWithSignatureInHierarchy(
    jvmDescriptor: String, visited: MutableSet<MutableCollectionKClass<*>>,
): Boolean {
    if (this !is MutableCollectionKClass<*> || !visited.add(this)) return false
    val kmClass = kmClass ?: return false
    if (kmClass.functions.any { it.mapSignature(kmClass).toString() == jvmDescriptor }) return true
    return supertypes.any { it.memberContainer?.hasFunctionWithSignatureInHierarchy(jvmDescriptor, visited) == true }
}

private enum class JdkMemberStatus { HIDDEN, VISIBLE, DEPRECATED_LIST_METHODS, NOT_CONSIDERED, DROP }

// Mirrors `JvmBuiltInsCustomizer.getJdkMethodStatus`: walk the analogue's supertypes (which are themselves Java analogues) and match the
// method signature against the JDK member lists; the first match wins.
private fun Method.getJdkMethodStatus(startClass: Class<*>): JdkMemberStatus =
    findInHierarchy(startClass) { signature ->
        when (signature) {
            in JvmBuiltInsSignatures.HIDDEN_METHOD_SIGNATURES -> JdkMemberStatus.HIDDEN
            in JvmBuiltInsSignatures.VISIBLE_METHOD_SIGNATURES -> JdkMemberStatus.VISIBLE
            in JvmBuiltInsSignatures.DEPRECATED_LIST_METHODS -> JdkMemberStatus.DEPRECATED_LIST_METHODS
            in JvmBuiltInsSignatures.DROP_LIST_METHOD_SIGNATURES -> JdkMemberStatus.DROP
            else -> null
        }
    } ?: JdkMemberStatus.NOT_CONSIDERED

// See `LazyJavaClassMemberScope.doesOverrideRenamedBuiltins`.
private fun Method.doesOverrideRenamedBuiltins(startClass: Class<*>): Boolean =
    findInHierarchy(startClass) { signature ->
        signature.takeIf { it in SpecialGenericSignatures.JVM_SIGNATURES_FOR_RENAMED_BUILT_INS }
    } != null

private inline fun <T : Any> Method.findInHierarchy(startClass: Class<*>, compute: (signature: String) -> T?): T? {
    val jvmDescriptor = jvmSignature
    val visited = HashSet<Class<*>>()
    val queue = ArrayDeque<Class<*>>().apply { add(startClass) }
    while (queue.isNotEmpty()) {
        val clazz = queue.removeFirst()
        if (!visited.add(clazz)) continue
        compute(SignatureBuildingComponents.signature(clazz.classId.internalName, jvmDescriptor))?.let { return it }
        clazz.superclass?.let(queue::add)
        queue.addAll(clazz.interfaces)
    }
    return null
}

private fun MemberContainer<*>.addPropertyOverrideByMethod(
    propertiesFromSupertypes: List<KProperty1<*, *>>,
    result: MutableCollection<ReflectKCallable<*>>,
    handledProperties: MutableSet<KProperty1<*, *>>?,
    functions: (String) -> Collection<ReflectKFunction>
) {
    for (property in propertiesFromSupertypes) {
        val newProperty = createPropertyByMethods(property, functions)
        if (newProperty != null) {
            result.add(newProperty)
            handledProperties?.add(property)
            break
        }
    }
}

private fun MemberContainer<*>.createPropertyByMethods(
    overriddenProperty: KProperty1<*, *>,
    functions: (String) -> Collection<ReflectKFunction>,
): ReflectKProperty<*>? {
    if (!doesClassOverrideProperty(overriddenProperty, functions)) return null

    val getterMethod = overriddenProperty.findGetterOverride(this, functions)!!
    overriddenProperty as ReflectKProperty<*>
    return if (overriddenProperty is KMutableProperty<*>)
        JavaForKotlinOverrideKMutableProperty1<Any, Any>(
            this, rawBoundReceiver = NO_RECEIVER, KCallableOverriddenStorage.EMPTY, getterMethod,
            overriddenProperty.findSetterOverride(functions)!!, overriddenProperty,
        )
    else
        JavaForKotlinOverrideKProperty1<Any, Any>(
            this, rawBoundReceiver = NO_RECEIVER, KCallableOverriddenStorage.EMPTY, getterMethod, setterMethod = null, overriddenProperty,
        )
}
