/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.reflect.jvm.internal

import org.jetbrains.kotlin.builtins.CompanionObjectMapping
import org.jetbrains.kotlin.builtins.isMappedIntrinsicCompanionObjectClassId
import org.jetbrains.kotlin.descriptors.runtime.structure.safeClassLoader
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.name.JvmStandardClassIds
import java.lang.reflect.*
import kotlin.LazyThreadSafetyMode.PUBLICATION
import kotlin.metadata.*
import kotlin.metadata.jvm.*
import kotlin.reflect.*
import kotlin.reflect.ExperimentalCompanionExtensions
import kotlin.reflect.jvm.internal.calls.*

internal abstract class KotlinKProperty<out V>(
    override val container: KDeclarationContainerImpl,
    override val signature: String,
    override val rawBoundReceiver: Any?,
    override val rawBoundContextArguments: List<Any?>,
    val kmProperty: KmProperty,
    overriddenStorage: KCallableOverriddenStorage,
) : KotlinKCallable<V>(overriddenStorage), ReflectKProperty<V> {
    override val name: String get() = kmProperty.name

    protected val hasContextParameters: Boolean get() = kmProperty.contextParameters.isNotEmpty()

    private val extensionReceiverType: KmType? get() = kmProperty.receiverParameterType

    override val allParameters: List<KParameter> by lazy(PUBLICATION) {
        computeParameters(this, includeReceiver = true, includeContext = true)
    }

    override val parameters: List<KParameter> by lazy(PUBLICATION) {
        if (isBound) computeParameters(this, includeReceiver = !isReceiverBound, includeContext = !isContextBound) else allParameters
    }

    private fun computeParameters(propertyOrAccessor: KotlinKCallable<*>, includeReceiver: Boolean, includeContext: Boolean): List<KParameter> =
        propertyOrAccessor.computeParameters(
            kmProperty.contextParameters, extensionReceiverType, valueParameters = emptyList(), typeParameterTable.value,
            includeReceiver, includeContext,
        )

    override val returnType: KType by lazy(PUBLICATION) {
        substituteType(
            kmProperty.returnType.toKType(
                container.jClass.safeClassLoader, typeParameterTable.value,
                computeJavaType = if (isLocalDelegated) null else fun(): Type = caller.returnType,
            )
        )
    }

    val typeParameterTable: Lazy<TypeParameterTable> = lazy(PUBLICATION) {
        val parent = (originalContainer as? MemberContainer<*>)?.typeParameterTable
        TypeParameterTable.create(kmProperty.typeParameters, parent, this, container.jClass.safeClassLoader)
    }

    override val typeParameters: List<KTypeParameter> get() = typeParameterTable.value.ownTypeParameters

    override val visibility: KVisibility? get() = kmProperty.visibility.toKVisibility()
    override val modality: Modality get() = overriddenStorage.modality ?: kmProperty.modality
    override val overridden: Collection<ReflectKProperty<*>> by lazy(PUBLICATION) {
        if (isLocalDelegated) emptyList() else computeOverriddenCallables(this)
    }
    override val isSuspend: Boolean get() = false
    override val isLateinit: Boolean get() = kmProperty.isLateinit
    override val isConst: Boolean get() = kmProperty.isConst

    @OptIn(kotlin.metadata.ExperimentalCompanionExtensions::class)
    @ExperimentalCompanionExtensions
    override val companionExtensionClass: KClass<*>?
        get() = (kmProperty.companionExtensionReceiverType?.classifier as KmClassifier.Class?)?.let {
            container.jClass.safeClassLoader.loadKClass(it.name)
        }

    abstract override val getter: Getter<V>

    override val javaField: Field? by lazy(PUBLICATION) {
        if (isLocalDelegated) return@lazy null
        val fieldSignature = kmProperty.fieldSignature ?: return@lazy null
        val owner =
            if (kmProperty.isMovedFromInterfaceCompanion || isPropertyWithBackingFieldInOuterClass())
                originalContainer.jClass.enclosingClass
            else
                originalContainer.jClass
        owner.getDeclaredFieldOrNull(fieldSignature.name, isStatic)
    }

    private fun isPropertyWithBackingFieldInOuterClass(): Boolean {
        val container = container as? KClassImpl<*> ?: return false
        return overriddenStorage == KCallableOverriddenStorage.EMPTY &&
                isClassCompanionObjectWithBackingFieldsInOuter(container)
    }

    private fun isClassCompanionObjectWithBackingFieldsInOuter(klass: KClassImpl<*>): Boolean =
        klass.isCompanion && klass.java.enclosingClass.kotlin.isClassOrEnumClass &&
                !CompanionObjectMapping.isMappedIntrinsicCompanionObjectClassId(klass.classId)

    private val KClass<*>.isClassOrEnumClass: Boolean
        get() = this is KClassImpl<*> && (classKind == ClassKind.CLASS || classKind == ClassKind.ENUM_CLASS)

    protected fun computeDelegateSource(): Member? {
        if (!kmProperty.isDelegated) return null
        val method = kmProperty.syntheticMethodForDelegate
        if (method != null) {
            return container.findMethodBySignature(method.name, method.descriptor)
        }
        return javaField
    }

    override val caller: Caller<*> get() = getter.caller

    override val callerWithDefaults: Caller<*>? get() = getter.callerWithDefaults

    override val annotations: List<Annotation>
        get() {
            if (!kmProperty.hasAnnotationsInBytecode) return emptyList()

            if (isLocalDelegated || container.jClass.isAnnotation) {
                // Annotations on local delegated properties and annotation constructor properties are present only in the metadata.
                return kmProperty.annotations.map { it.toAnnotation(container.jClass.safeClassLoader) }
            }

            if (kmProperty.syntheticMethodForAnnotations == null) return emptyList()
            val annotations = findSyntheticMethodForAnnotations()?.annotations?.toList()
                ?: throw KotlinReflectionInternalError("No synthetic method found: $this")
            return annotations.unwrapKotlinRepeatableAnnotations()
        }

    @OptIn(ExperimentalCompanionBlocks::class)
    override val isCompanionBlockMember: Boolean
        get() = container is MemberContainer<*> && kmProperty.isCompanionBlockMember

    abstract class Accessor<out PropertyType, out ReturnType> :
        KotlinKCallable<ReturnType>(KCallableOverriddenStorage.EMPTY), KProperty.Accessor<PropertyType>, KFunction<ReturnType> {
        abstract override val property: KotlinKProperty<PropertyType>

        abstract val accessor: KmPropertyAccessorAttributes?

        override val container: KDeclarationContainerImpl get() = property.container

        override val callerWithDefaults: Caller<*>? get() = null

        override val rawBoundReceiver: Any? get() = property.rawBoundReceiver

        override val rawBoundContextArguments: List<Any?> get() = property.rawBoundContextArguments

        override val typeParameters: List<KTypeParameter> get() = property.typeParameters

        override val modality: Modality get() = property.overriddenStorage.modality ?: accessor?.modality ?: property.modality
        override val overridden: Collection<ReflectKCallable<*>> get() = computeOverriddenAccessors()
        override val visibility: KVisibility? get() = accessor?.visibility?.toKVisibility() ?: property.visibility
        override val isInline: Boolean get() = accessor?.isInline == true
        override val isExternal: Boolean get() = accessor?.isExternal == true
        override val isOperator: Boolean get() = false
        override val isInfix: Boolean get() = false
        override val isSuspend: Boolean get() = false

        override val isCompanionBlockMember: Boolean get() = property.isCompanionBlockMember

        @ExperimentalCompanionExtensions
        override val companionExtensionClass: KClass<*>? get() = property.companionExtensionClass

        final override fun shallowCopy(
            container: KDeclarationContainerImpl, overriddenStorage: KCallableOverriddenStorage,
        ): ReflectKCallable<ReturnType> =
            error("Property accessors can only be copied by copying the corresponding property")

        override fun bindToLowerArity(boundReceiver: Any?, boundContextArguments: List<Any?>) =
            error("Property accessors can only be bound by copying the corresponding property")


        override val annotations: List<Annotation>
            get() {
                if (property.isLocalDelegated || accessor?.hasAnnotationsInBytecode != true) return emptyList()
                return (caller.member as? Method)?.annotations?.toList().orEmpty().unwrapKotlinRepeatableAnnotations()
            }
    }

    abstract class Getter<out V> : Accessor<V, V>(), KProperty.Getter<V> {
        override val name: String get() = "<get-${property.name}>"

        override val accessor: KmPropertyAccessorAttributes?
            get() = property.kmProperty.getter

        override val allParameters: List<KParameter> by lazy(PUBLICATION) {
            property.computeParameters(this, includeReceiver = true, includeContext = true)
        }
        override val parameters: List<KParameter> by lazy(PUBLICATION) {
            if (isBound) property.computeParameters(this, includeReceiver = !isReceiverBound, includeContext = !isContextBound) else allParameters
        }

        override val returnType: KType get() = property.returnType

        override val caller: Caller<*> by lazy(PUBLICATION) {
            computeCallerForAccessor(isGetter = true)
        }

        override fun equals(other: Any?): Boolean = other is KProperty.Getter<*> && property == other.property
        override fun hashCode(): Int = property.hashCode()
        override fun toString(): String = "getter of $property"
    }

    abstract class Setter<V> : Accessor<V, Unit>(), KMutableProperty.Setter<V> {
        override val name: String get() = "<set-${property.name}>"

        override val accessor: KmPropertyAccessorAttributes?
            get() = property.kmProperty.setter

        override val allParameters: List<KParameter> by lazy(PUBLICATION) {
            val propertyParameters = property.computeParameters(this, includeReceiver = true, includeContext = true)
            propertyParameters + createSetterParameter(propertyParameters.size)
        }
        override val parameters: List<KParameter> by lazy(PUBLICATION) {
            if (isBound) {
                val propertyParameters = property.computeParameters(this, includeReceiver = !isReceiverBound, includeContext = !isContextBound)
                propertyParameters + createSetterParameter(propertyParameters.size)
            } else allParameters
        }

        private fun createSetterParameter(index: Int): KParameter =
            property.kmProperty.setterParameter?.let {
                KotlinKParameter(this, it, index, KParameter.Kind.VALUE, property.typeParameterTable.value)
            } ?: DefaultSetterValueParameter(property, index)

        override val returnType: KType get() = StandardKTypes.UNIT_RETURN_TYPE

        override val caller: Caller<*> by lazy(PUBLICATION) {
            computeCallerForAccessor(isGetter = false)
        }

        override fun equals(other: Any?): Boolean = other is KMutableProperty.Setter<*> && property == other.property
        override fun hashCode(): Int = property.hashCode()
        override fun toString(): String = "setter of $property"
    }

    override fun equals(other: Any?): Boolean {
        val that = other.asReflectProperty() ?: return false
        return container == that.container && name == that.name && signature == that.signature &&
                rawBoundReceiver == that.rawBoundReceiver && rawBoundContextArguments == that.rawBoundContextArguments
    }

    override fun hashCode(): Int =
        (container.hashCode() * 31 + name.hashCode()) * 31 + signature.hashCode()

    override fun toString(): String =
        ReflectionObjectRenderer.renderProperty(this)
}

@OptIn(ExperimentalCompanionBlocks::class)
private fun KotlinKProperty<*>.findSyntheticMethodForAnnotations(): Method? {
    val (name, descriptor) = kmProperty.syntheticMethodForAnnotations ?: return null
    val container = originalContainer
    val specialAnnotationContainer = container
        .takeIf { (it as? MemberContainer<*>)?.classKind == ClassKind.INTERFACE && !kmProperty.isCompanionBlockMember }
        ?.jClass?.classes?.firstOrNull { it.simpleName == JvmAbi.DEFAULT_IMPLS_CLASS_NAME }
        ?.kotlin as KDeclarationContainerImpl?
    return specialAnnotationContainer?.findMethodBySignature(name, descriptor)
        ?: container.findMethodBySignature(name, descriptor)
}

internal val KotlinKProperty.Accessor<*, *>.boundReceiver: Any?
    get() = property.boundReceiver

internal fun KotlinKProperty.Accessor<*, *>.computeCallerForAccessor(isGetter: Boolean): Caller<*> {
    val property = property
    if (property.isLocalDelegated) return ThrowingCaller
    val kmProperty = property.kmProperty

    fun isJvmStaticProperty(): Boolean {
        if (container !is KClassImpl<*>) return false
        return kmProperty.annotations.any {
            it.className == JvmStandardClassIds.Annotations.JvmStatic.asString()
        } || (kmProperty.annotations.isEmpty() && kmProperty.hasAnnotationsInBytecode &&
                property.findSyntheticMethodForAnnotations()?.isAnnotationPresent(JvmStatic::class.java) == true)
    }

    fun isNotNullProperty(): Boolean =
        !property.returnType.isNullableType()

    fun computeFieldCaller(field: Field): CallerImpl<Field> = when {
        property.isJvmFieldPropertyInCompanionObject() || !Modifier.isStatic(field.modifiers) ->
            if (isGetter)
                if (isReceiverBound) CallerImpl.FieldGetter.BoundInstance(field, boundReceiver)
                else CallerImpl.FieldGetter.Instance(field)
            else
                if (isReceiverBound) CallerImpl.FieldSetter.BoundInstance(field, isNotNullProperty(), boundReceiver)
                else CallerImpl.FieldSetter.Instance(field, isNotNullProperty())
        isJvmStaticProperty() ->
            if (isGetter)
                if (isReceiverBound) CallerImpl.FieldGetter.BoundJvmStaticInObject(field)
                else CallerImpl.FieldGetter.JvmStaticInObject(field)
            else
                if (isReceiverBound) CallerImpl.FieldSetter.BoundJvmStaticInObject(field, isNotNullProperty())
                else CallerImpl.FieldSetter.JvmStaticInObject(field, isNotNullProperty())
        else ->
            if (isGetter) CallerImpl.FieldGetter.Static(field)
            else CallerImpl.FieldSetter.Static(field, isNotNullProperty())
    }

    val accessorSignature = when {
        isGetter -> kmProperty.getterSignature ?: run {
            // If both getter and field signatures are absent, it's a builtin property, so we need to compute the signature and use
            // the accessor only (which must be getter, as there are no builtin mutable properties so far).
            // The signature is computed for the class where the property is declared, because the property type may refer to type
            // parameters of that class (e.g. `Map.Entry.key` has type `K`), which are not resolvable in a subclass where the property
            // is inherited as a fake override.
            if (kmProperty.fieldSignature == null) kmProperty.computeJvmSignature(property.originalContainer) else null
        }
        else -> kmProperty.setterSignature
    }
    val accessor = accessorSignature?.let { signature ->
        property.container.findMethodBySignature(signature.name, signature.descriptor)
    }
    return when {
        accessor == null -> {
            if (property.isUnderlyingPropertyOfValueClass() && property.visibility == KVisibility.INTERNAL) {
                val unboxMethod = property.allParameters.single().type.toInlineClass()?.getInlineClassUnboxMethod(property)
                    ?: throw KotlinReflectionInternalError("Underlying property of inline class $property should have a field")
                if (isReceiverBound) InternalUnderlyingValOfInlineClass.Bound(unboxMethod, boundReceiver)
                else InternalUnderlyingValOfInlineClass.Unbound(unboxMethod)
            } else {
                val javaField = property.javaField
                    ?: throw KotlinReflectionInternalError("No accessors or field is found for property $property")
                computeFieldCaller(javaField)
            }
        }
        !Modifier.isStatic(accessor.modifiers) ->
            CallerImpl.Method.Instance(accessor, boundReceiver, boundContextArguments)
        isJvmStaticProperty() ->
            CallerImpl.Method.JvmStaticInObject(accessor, boundReceiver, boundContextArguments)
        else ->
            CallerImpl.Method.Static(
                accessor, isCallByToValueClassMangledMethod = false, boundReceiver, boundContextArguments, hasInstanceParameter
            )
    }.createValueClassAwareCallerIfNeeded(this, isDefault = false, forbidUnboxingForIndices = emptyList())
}

private fun KotlinKProperty<*>.isJvmFieldPropertyInCompanionObject(): Boolean {
    val container = container
    if (container !is KClassImpl<*> || container.classKind != ClassKind.COMPANION_OBJECT) return false

    val outerClass = container.java.enclosingClass.kotlin as? KClassImpl<*> ?: return false
    return when {
        outerClass.classKind == ClassKind.INTERFACE || outerClass.classKind == ClassKind.ANNOTATION_CLASS ->
            kmProperty.isMovedFromInterfaceCompanion
        else -> true
    }
}
