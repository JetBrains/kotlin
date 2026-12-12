/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.light.classes.symbol.classes

import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.util.ModificationTracker
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiField
import com.intellij.psi.PsiManager
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiReferenceList
import com.intellij.psi.PsiReferenceList.Role.PERMITS_LIST
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationValue
import org.jetbrains.kotlin.analysis.api.javaInterop.asPsiClass
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaScriptModule
import org.jetbrains.kotlin.analysis.api.projectStructure.KaSourceModule
import org.jetbrains.kotlin.analysis.api.projectStructure.baseContextModuleOrSelf
import org.jetbrains.kotlin.analysis.api.scopes.combinedDeclaredMemberScope
import org.jetbrains.kotlin.analysis.api.scopes.staticDeclaredMemberScope
import org.jetbrains.kotlin.analysis.api.session.canBeAnalysed
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaAnnotatedSymbol
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaDeclarationContainerSymbol
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.asJava.KotlinAsJavaSupport
import org.jetbrains.kotlin.asJava.classes.KotlinLightReferenceListBuilder
import org.jetbrains.kotlin.asJava.classes.KotlinSuperTypeListBuilder
import org.jetbrains.kotlin.asJava.classes.KtLightClass
import org.jetbrains.kotlin.asJava.classes.METHOD_INDEX_BASE
import org.jetbrains.kotlin.asJava.classes.findEntry
import org.jetbrains.kotlin.asJava.mangleInternalName
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.config.JvmDefaultMode
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.jetbrains.kotlin.config.MavenComparableVersion
import org.jetbrains.kotlin.config.jvmDefaultMode
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.light.classes.symbol.annotations.getIntroducedAtVersionFromAnnotation
import org.jetbrains.kotlin.light.classes.symbol.annotations.hasJvmOverloadsAnnotation
import org.jetbrains.kotlin.light.classes.symbol.annotations.hasJvmSyntheticAnnotation
import org.jetbrains.kotlin.light.classes.symbol.fields.SymbolLightField
import org.jetbrains.kotlin.light.classes.symbol.fields.SymbolLightFieldForEnumEntry
import org.jetbrains.kotlin.light.classes.symbol.fields.SymbolLightFieldForProperty
import org.jetbrains.kotlin.light.classes.symbol.methods.SymbolLightAccessorMethod.Companion.createPropertyAccessors
import org.jetbrains.kotlin.light.classes.symbol.methods.SymbolLightSimpleMethod.Companion.createSimpleMethods
import org.jetbrains.kotlin.light.classes.symbol.utils.*
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.JvmStandardClassIds
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.jvm.JdkPlatform
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.utils.SmartList
import org.jetbrains.kotlin.utils.addToStdlib.applyIf
import org.jetbrains.kotlin.utils.exceptions.requireWithAttachment
import org.jetbrains.kotlin.utils.exceptions.withPsiEntry
import org.jetbrains.kotlin.utils.findIsInstanceAnd
import java.util.*

context(_: KaSession)
internal fun createSymbolLightClassNoCache(classOrObject: KaClassSymbol, useSiteModule: KaModule): KtLightClass? = when (classOrObject) {
    is KaAnonymousObjectSymbol -> when (val containingSymbol = classOrObject.containingSymbol) {
        is KaEnumEntrySymbol -> lightClassForEnumEntryInitializer(containingSymbol)
        else -> SymbolLightClassForAnonymousObject(classOrObject, useSiteModule)
    }
    is KaNamedClassSymbol -> createLightClassNoCache(
        classOrObject,
        useSiteModule,
    )
}

internal fun KtClassOrObject.contentModificationTrackers(): List<ModificationTracker> {
    val outOfBlockTracker = KotlinAsJavaSupport.getInstance(project).sourceModificationTracker()
    return if (isLocal) {
        val file = containingKtFile
        listOf(outOfBlockTracker, ModificationTracker { file.modificationStamp })
    } else {
        listOf(outOfBlockTracker)
    }
}

internal fun createLightClassNoCache(
    classSymbol: KaNamedClassSymbol,
    useSiteModule: KaModule,
): SymbolLightClassBase = when (classSymbol.classKind) {
    KaClassKind.INTERFACE -> SymbolLightClassForInterface(
        useSiteModule = useSiteModule,
        classSymbol = classSymbol,
    )

    KaClassKind.ANNOTATION_CLASS -> SymbolLightClassForAnnotationClass(
        useSiteModule = useSiteModule,
        classSymbol = classSymbol,
    )

    else -> SymbolLightClassForClassOrObject(
        useSiteModule = useSiteModule,
        classSymbol = classSymbol,
    )
}

context(_: KaSession)
private fun lightClassForEnumEntryInitializer(enumEntrySymbol: KaEnumEntrySymbol): KtLightClass? {
    if (enumEntrySymbol.initializer == null) return null

    val symbolLightClass =
        (enumEntrySymbol.containingSymbol as? KaClassSymbol)?.asPsiClass() as? SymbolLightClassForClassOrObject ?: return null
    val enumEntryPsi = enumEntrySymbol.realPsi as? KtEnumEntry
    val enumEntrySymbolPointer = enumEntrySymbol.createPointer()

    // `SymbolLightClassForClassOrObject.addFieldsForEnumEntries` creates the field of the entry with this `kotlinOrigin`, so the
    // cached lookup by it replaces a scan of all fields for each entry. The filter also matches fields by a different `enumEntryPsi`.
    val kotlinOrigin = enumEntrySymbol.sourcePsiSafe<KtEnumEntry>()
    val candidateFields = when {
        kotlinOrigin == null -> symbolLightClass.ownFields
        enumEntryPsi != null && enumEntryPsi != kotlinOrigin && symbolLightClass.findOwnFieldsByKotlinOrigin(enumEntryPsi).isNotEmpty() ->
            symbolLightClass.ownFields
        else -> symbolLightClass.findOwnFieldsByKotlinOrigin(kotlinOrigin)
    }

    val targetField = candidateFields.firstOrNull { psiField ->
        psiField is SymbolLightFieldForEnumEntry &&
                (psiField.kotlinOrigin == enumEntryPsi || psiField.symbolPointer.pointsToTheSameSymbolAs(enumEntrySymbolPointer))
    } ?: return null

    return (targetField as? SymbolLightFieldForEnumEntry)?.initializingClass as? KtLightClass
}

/**
 * @param staticsFromCompanion whether this function was called to materialize static members from a companion object
 * inside the containing class
 */
context(_: KaSession)
internal fun createMethods(
    lightClass: SymbolLightClassBase,
    declarations: Sequence<KaCallableSymbol>,
    result: MutableList<PsiMethod>,
    isTopLevel: Boolean = false,
    suppressStatic: Boolean = false,
    staticsFromCompanion: Boolean = false,
) {
    val [ctorProperties, regularMembers] = declarations.partition {
        it is KaKotlinPropertySymbol && it.primaryConstructorParameter != null
    }

    context(_: KaSession)
    fun handleDeclaration(declaration: KaCallableSymbol) {
        when (declaration) {
            is KaNamedFunctionSymbol -> createSimpleMethods(
                containingClass = lightClass,
                functionSymbol = declaration,
                result = result,
                lightMemberOrigin = null,
                methodIndex = METHOD_INDEX_BASE,
                isTopLevel = isTopLevel,
                suppressStatic = suppressStatic,
                staticsFromCompanion = staticsFromCompanion,
            )

            is KaPropertySymbol -> createPropertyAccessors(
                lightClass,
                result,
                declaration,
                isTopLevel = isTopLevel,
                suppressStatic = suppressStatic,
                staticsFromCompanion = staticsFromCompanion,
            )

            is KaConstructorSymbol -> error("Constructors should be handled separately and not passed to this function")
            else -> {}
        }
    }

    // Regular members
    regularMembers.forEach {
        handleDeclaration(it)
    }
    // Then, properties from the primary constructor parameters
    ctorProperties.forEach {
        handleDeclaration(it)
    }
}

internal fun interface LightMethodCreator {
    /**
     * Creates a method representation based on the provided parameters.
     *
     * @param methodIndex The index of the method to be created.
     * @param valueParameterPickMask An optional [BitSet] that specifies arguments to pick; can be null
     * @param hasInlineClassInParameterType Indicates whether the method has an inline class in its parameters.
     */
    fun create(
        methodIndex: Int,
        valueParameterPickMask: BitSet?,
        hasInlineClassInParameterType: Boolean,
    )
}

/** @see LightMethodCreator */
context(_: KaSession)
internal fun <T : KaFunctionSymbol> createMethodsJvmOverloadsAware(
    declaration: T,
    methodIndexBase: Int,
    lightMethodCreator: LightMethodCreator,
) {
    val hasJvmOverloadsAnnotation = declaration.hasJvmOverloadsAnnotation()
    val hasInlineClassInParameterType = hasInlineClassInSignature(
        declaration,
        // value parameters would be checked separately for each overload
        skipValueParametersCheck = hasJvmOverloadsAnnotation,

        // return type processing is up to the call site
        skipReturnTypeCheck = true,
    )

    val valueParameters = declaration.valueParameters
    val parameterCount = valueParameters.size
    val inlineClassMask = if (hasInlineClassInParameterType) {
        // Optimization to avoid redundant iteration if the signature anyway has an inline class
        null
    } else {
        BitSet(parameterCount).apply {
            valueParameters.forEachIndexed { index, valueParameter ->
                if (typeForInlineClass(valueParameter.returnType)) {
                    set(index)
                }
            }
        }
    }

    // Default method with all arguments
    lightMethodCreator.create(
        methodIndex = methodIndexBase,
        valueParameterPickMask = null,
        hasInlineClassInParameterType = hasInlineClassInParameterType || inlineClassMask?.isEmpty == false,
    )

    if (!hasJvmOverloadsAnnotation) return

    var methodIndex = methodIndexBase
    val pickMask = BitSet(parameterCount)
    pickMask.set(0, parameterCount)

    val parameterMaskFilter = valueParameterMaskFilter(valueParameters, parameterCount)

    val defaultValueMask = defaultParameterValueMask(declaration)
    for (index in parameterCount - 1 downTo 0) {
        if (!defaultValueMask[index] || !pickMask[index]) continue
        pickMask.clear(index)

        if (parameterMaskFilter.accepts(pickMask)) {
            lightMethodCreator.create(
                methodIndex = methodIndex++,
                valueParameterPickMask = pickMask.copy(),
                hasInlineClassInParameterType = hasInlineClassInParameterType || inlineClassMask?.intersects(pickMask) == true,
            )
        }
    }
}

/**
 * For each value parameter of the [declaration] (a function or a constructor), tells whether it has a default value
 * that the compiler takes into account when generating `@JvmOverloads` variants (or the synthetic no-arg constructor)
 * *on this very declaration*.
 *
 * - A default value declared on the parameter itself always counts;
 * - For an `actual` declaration, a default value declared on the corresponding `expect` parameter counts, because the
 *   overloads are emitted on the `actual` declaration (the `expect` one has no body);
 * - A default value inherited from an *overridden* function is intentionally ignored: `@JvmOverloads` has no effect on
 *   an override, the overloads belong to the base declaration.
 */
context(_: KaSession)
internal fun defaultParameterValueMask(declaration: KaFunctionSymbol): BitSet {
    val valueParameters = declaration.valueParameters
    val mask = BitSet(valueParameters.size)

    valueParameters.forEachIndexed { index, valueParameter ->
        if (valueParameter.hasDeclaredDefaultValue) {
            mask.set(index)
        }
    }

    if (declaration.isActual) {
        for (expectSymbol in declaration.getExpectsForActual()) {
            val expectParameters = (expectSymbol as? KaFunctionSymbol)?.valueParameters ?: continue
            for (index in valueParameters.indices) {
                if (!mask[index] && expectParameters.getOrNull(index)?.hasDeclaredDefaultValue == true) {
                    mask.set(index)
                }
            }
        }
    }

    return mask
}

private sealed class ValueParameterMaskFilter {
    abstract fun accepts(pickMask: BitSet): Boolean

    object AcceptAll : ValueParameterMaskFilter() {
        override fun accepts(pickMask: BitSet): Boolean = true
    }
}


private val ERROR_CLASS_ID: ClassId = ClassId.topLevel(StandardNames.NON_EXISTENT_CLASS)

/**
 * Represents a filter for value parameter masks based on [IntroducedAt] annotations.
 *
 * @param deprecatedMasks a set of masks that represent deprecated versions of the method
 * @param valueParameters value parameters of the method
 * @param isAscending whether the version ordering is ascending (from oldest to newest)
 * @param session the session in which [valueParameters] were obtained
 */
private class ValueParameterMaskFilterByIntroducedAt(
    private val deprecatedMasks: Set<BitSet>,
    private val valueParameters: List<KaValueParameterSymbol>,
    isAscending: Boolean,
    private val session: KaSession,
) : ValueParameterMaskFilter() {
    /**
     * In the case of non-ascending version order, it is not enough to just check the signature mask because
     * the real deprecated mask might be different if the parameter types are the same.
     *
     * ### Example
     * ```kotlin
     * @JvmOverloads
     * fun randomSameType(
     *     a: Int = 1,
     *     @IntroducedAt("3") b: Int = 3,
     *     @IntroducedAt("2") c: Int = 2,
     *     @IntroducedAt("4") d: Int = 4,
     * ) {
     * }
     * ```
     *
     * in this case the basic ([deprecatedMasks]) will cover only [(1000), (1010), (1110)] cases, but the real
     * deprecated mask will be [(1000), (1100), (1110)] since we have parameter types clash.
     */
    private val nonAscendingDeprecatedSignatures = if (isAscending) {
        null
    } else {
        lazy(LazyThreadSafetyMode.NONE) {
            deprecatedMasks.mapTo(HashSet()) { pickMask ->
                createSignature(pickMask)
            }
        }
    }

    /**
     * Represents a value-parameter-only signature of a method.
     *
     * The dedicated class is mostly needed to improve performance
     */
    private class MethodSignature(private val parameterClassIds: List<ClassId>) {
        override fun equals(other: Any?): Boolean = when {
            this === other -> true
            other !is MethodSignature -> false
            else -> {
                val otherParameterClassIds = other.parameterClassIds
                parameterClassIds.size == otherParameterClassIds.size && parameterClassIds == other.parameterClassIds
            }
        }

        private var hashCode: Int? = null
        override fun hashCode(): Int = hashCode ?: parameterClassIds.hashCode().also { hashCode = it }
    }

    private fun createSignature(pickMask: BitSet): MethodSignature {
        val classIds = if (pickMask.isEmpty) {
            emptyList()
        } else {
            valueParameters.mapIndexedNotNullTo(ArrayList(pickMask.length())) { index, symbol ->
                if (pickMask[index]) context(session) {
                    symbol.returnType.expandedSymbol?.classId ?: ERROR_CLASS_ID
                } else {
                    null
                }
            }
        }

        return classIds.let(::MethodSignature)
    }

    override fun accepts(pickMask: BitSet): Boolean {
        if (pickMask in deprecatedMasks) {
            return false
        }

        val deprecatedSignatures = nonAscendingDeprecatedSignatures?.value ?: return true
        val signatureToCheck = createSignature(pickMask)
        return signatureToCheck !in deprecatedSignatures
    }
}

/**
 * Returns a set of parameter masks for already generated by [IntroducedAt] feature hidden functions
 */
context(session: KaSession)
private fun valueParameterMaskFilter(
    valueParameters: List<KaValueParameterSymbol>,
    parameterCount: Int,
): ValueParameterMaskFilter {
    val versionSortedMap = TreeMap<MavenComparableVersion?, MutableList<Int>>(
        nullsFirst(compareBy { it }),
    ).apply {
        // We always have the base method without versions
        put(null, mutableListOf())

        valueParameters.forEachIndexed { index, valueParameter ->
            val version = if (valueParameter.hasDeclaredDefaultValue) {
                valueParameter.getIntroducedAtVersionFromAnnotation()?.let(::MavenComparableVersion)
            } else {
                null
            }

            getOrPut(version) { mutableListOf() }.add(index)
        }
    }

    val lastIndex = versionSortedMap.size - 1

    // We always have the base method without versions
    val hasVersioning = lastIndex > 0
    return if (hasVersioning) {
        var isAscending = true
        val deprecatedMaks = HashSet<BitSet>().apply {
            var currentMask = BitSet(parameterCount)
            versionSortedMap.values.forEachIndexed { index, indices ->
                // The last iteration represents the actual non-deprecated method
                if (index == lastIndex) {
                    return@forEachIndexed
                }

                // To accurately exclude the exact method signature
                val newMask = currentMask.copyAndModify {
                    indices.forEach(this::set)
                }

                currentMask = newMask.also(this::add)

                // The last parameter wasn't changed -> the change is not ascending
                if (currentMask.length() == newMask.length()) {
                    isAscending = false
                }
            }
        }

        ValueParameterMaskFilterByIntroducedAt(
            deprecatedMasks = deprecatedMaks,
            valueParameters = valueParameters,
            isAscending = isAscending,
            session = session,
        )
    } else {
        ValueParameterMaskFilter.AcceptAll
    }
}

private inline fun BitSet.copyAndModify(block: BitSet.() -> Unit): BitSet {
    val copy = clone() as BitSet
    block(copy)
    return copy
}

internal fun createAndAddField(
    lightClass: SymbolLightClassBase,
    declaration: KaPropertySymbol,
    nameGenerator: SymbolLightField.FieldNameGenerator,
    isStatic: Boolean,
    result: MutableList<PsiField>,
) {
    val field = createField(lightClass, declaration, nameGenerator, isStatic) ?: return
    result += field
}

/**
 * Creates the light field for the backing field of [declaration], or returns `null` if the property has no backing field or its
 * backing field is `@JvmSynthetic`, which Java code can't access.
 */
internal fun createField(
    lightClass: SymbolLightClassBase,
    declaration: KaPropertySymbol,
    nameGenerator: SymbolLightField.FieldNameGenerator,
    isStatic: Boolean,
): SymbolLightFieldForProperty? {
    ProgressManager.checkCanceled()

    if (declaration.name.isSpecial) return null

    val backingFieldSymbol = declaration.backingFieldSymbol ?: return null
    if (backingFieldSymbol.hasJvmSyntheticAnnotation()) return null
    if (!declaration.hasFieldInClassFile) return null

    val fieldName = nameGenerator.generateUniqueFieldName(declaration.name.asString())
    return SymbolLightFieldForProperty(
        propertySymbol = declaration,
        backingFieldSymbol = backingFieldSymbol,
        fieldName = fieldName,
        containingClass = lightClass,
        lightMemberOrigin = null,
        isStatic = isStatic,
    )
}

/**
 * Whether this property has a backing field in the class file. A `@JvmSynthetic` backing field counts, although it gets no light
 * field, see [createField].
 */
internal val KaPropertySymbol.hasFieldInClassFile: Boolean
    get() {
        // Backing field for KaSyntheticJavaPropertySymbol is always `null`.
        // Thus, there is no point in proceeding further as `SymbolLightFieldForProperty` expects a non-null backing field pointer.
        if (this is KaSyntheticJavaPropertySymbol) return false

        requireWithAttachment(
            this is KaKotlinPropertySymbol,
            message = { "Expected ${KaKotlinPropertySymbol::class}" },
            buildAttachment = {
                withEntry("actualSymbolClassName", this@hasFieldInClassFile::class.qualifiedName ?: "<null>")
                withEntry("symbol", this@hasFieldInClassFile) { it.toString() }
            }
        )

        if (origin.cannotHaveBackingField() || isStatic) return false
        if (isLateInit || isDelegated || primaryConstructorParameter != null) return true
        val hasBackingFieldByPsi: Boolean? = psi?.hasBackingField()
        if (hasBackingFieldByPsi == false) {
            return hasBackingFieldByPsi
        }

        if (isExpect || modality == KaSymbolModality.ABSTRACT) return false

        return hasBackingFieldByPsi ?: hasBackingField
    }

private fun KaSymbolOrigin.cannotHaveBackingField(): Boolean =
    this == KaSymbolOrigin.SOURCE_MEMBER_GENERATED ||
            this == KaSymbolOrigin.DELEGATED ||
            this == KaSymbolOrigin.INTERSECTION_OVERRIDE ||
            this == KaSymbolOrigin.SUBSTITUTION_OVERRIDE

private fun PsiElement.hasBackingField(): Boolean {
    if (this is KtParameter) return true
    if (this !is KtProperty) return false

    return hasInitializer() || getter?.takeIf { it.hasBody() } == null || setter?.takeIf { it.hasBody() } == null && isVar
}

context(session: KaSession)
internal fun createInheritanceList(
    lightClass: SymbolLightClassForClassLike<*>,
    forExtendsList: Boolean,
    superTypes: List<KaType>,
): PsiReferenceList {
    val role = if (forExtendsList) PsiReferenceList.Role.EXTENDS_LIST else PsiReferenceList.Role.IMPLEMENTS_LIST

    val listBuilder = KotlinSuperTypeListBuilder(
        lightClass,
        kotlinOrigin = lightClass.kotlinOrigin?.getSuperTypeList(),
        manager = lightClass.manager,
        language = lightClass.language,
        role = role,
    )

    fun KaType.needToAddTypeIntoList(): Boolean {
        // Do not add redundant "extends java.lang.Object" anywhere
        if (this.classId == KaStandardTypeClassIds.ANY) return false
        // Interfaces have only extends lists
        if (lightClass.isInterface) return forExtendsList

        return when (this) {
            is KaClassType -> {
                // We don't have Enum among enums supertype in sources neither we do for decompiled class-files and light-classes
                if (lightClass.isEnum && this.classId == StandardClassIds.Enum) return false

                // NB: need to expand type alias, e.g., kotlin.Comparator<T> -> java.util.Comparator<T>
                val classKind = expandedSymbol?.classKind
                val isJvmInterface = classKind == KaClassKind.INTERFACE || classKind == KaClassKind.ANNOTATION_CLASS

                forExtendsList == !isJvmInterface
            }

            is KaClassErrorType -> {
                val superList = lightClass.kotlinOrigin?.getSuperTypeList() ?: return false
                val qualifierName = this.qualifiers.joinToString(".") { it.name.asString() }.takeIf { it.isNotEmpty() } ?: return false
                val isConstructorCall = superList.findEntry(qualifierName) is KtSuperTypeCallEntry

                forExtendsList == isConstructorCall
            }

            else -> false
        }
    }

    superTypes.asSequence()
        .filter { it.needToAddTypeIntoList() }
        .forEach { superType ->
            val mappedType = mapType(
                superType,
                lightClass,
                KaTypeMappingMode.SUPER_TYPE_KOTLIN_COLLECTIONS_AS_IS
            ) ?: return@forEach

            if (mappedType.canonicalText.startsWith("kotlin.collections.")) {
                val mappedToNoCollectionAsIs = mapType(superType, lightClass, KaTypeMappingMode.SUPER_TYPE)
                if (mappedToNoCollectionAsIs != null &&
                    mappedType.canonicalText != mappedToNoCollectionAsIs.canonicalText
                ) {
                    // The Kotlin collection type is mapped to a Java collection (e.g. `kotlin.collections.List` -> `java.util.List`).
                    // Drop the Kotlin collection supertype and add the Java one instead.

                    // Add java supertype
                    listBuilder.addReference(mappedToNoCollectionAsIs)
                    // Add marker interface
                    if (superType is KaClassType) {
                        listBuilder.addMarkerInterfaceIfNeeded(superType.classId)
                    }
                } else {
                    // A real `kotlin.collections` class without a dedicated Java mapping (e.g. `kotlin.collections.AbstractMap`).
                    // Just add it as a supertype.
                    listBuilder.addReference(mappedType)
                }
            } else {
                listBuilder.addReference(mappedType)
            }
        }

    return listBuilder
}

context(session: KaSession)
internal fun createPermitsList(
    lightClass: SymbolLightClassForNamedClassLike,
    classSymbol: KaNamedClassSymbol,
): PsiReferenceList? {
    if (!lightClass.isSealed) {
        return null
    }

    if (!lightClass.useSiteModule.targetPlatform.supportsSealedClasses()) {
        return null
    }

    val builder = KotlinLightReferenceListBuilder(PsiManager.getInstance(lightClass.project), PERMITS_LIST)
    for (inheritor in classSymbol.sealedClassInheritors) {
        val klass = inheritor.asPsiClass() ?: continue
        builder.addReference(klass)
    }

    return builder
}

context(session: KaSession)
internal fun createInnerClasses(
    declarationContainer: KaDeclarationContainerSymbol,
    containingClass: SymbolLightClassBase,
): List<SymbolLightClassBase> {
    val result = SmartList<SymbolLightClassBase>()

    declarationContainer.staticDeclaredMemberScope.classifiers.filterIsInstance<KaNamedClassSymbol>().mapNotNullTo(result) { symbol ->
        symbol.asPsiClass() as? SymbolLightClassBase
    }

    if (containingClass is SymbolLightClassForInterface && containingClass.hasDefaultImpls) {
        result.add(SymbolLightClassForInterfaceDefaultImpls(containingClass))
    }

    if (containingClass is SymbolLightClassForAnnotationClass &&
        declarationContainer is KaNamedClassSymbol &&
        StandardClassIds.Annotations.Repeatable in declarationContainer.annotations &&
        JvmStandardClassIds.Annotations.Java.Repeatable !in declarationContainer.annotations
    ) {
        result.add(SymbolLightClassForRepeatableAnnotationContainer(containingClass))
    }

    return result
}

/**
 * Whether the JVM backend generates the `DefaultImpls` class for this interface, see
 * `org.jetbrains.kotlin.backend.jvm.lower.InterfaceLowering`. The members it holds are computed by
 * [SymbolLightClassForInterfaceDefaultImpls.getOwnMethods]:
 * - With `-jvm-default=disable`, `DefaultImpls` holds the implementations of all members with a body, private ones included.
 * - With `-jvm-default=enable`, `DefaultImpls` holds only compatibility delegates to the non-private JVM default methods.
 * - With `-jvm-default=no-compatibility`, `DefaultImpls` isn't generated.
 *
 * The check is PSI-based to avoid resolving the members.
 */
private val SymbolLightClassForInterface.hasDefaultImpls: Boolean
    get() {
        val declaration = classOrObjectDeclaration ?: return false
        val includePrivateMembers = when (jvmDefaultMode) {
            JvmDefaultMode.DISABLE -> true
            JvmDefaultMode.ENABLE -> false
            JvmDefaultMode.NO_COMPATIBILITY -> return false
        }

        return declaration.declarations.any { member ->
            val hasBody = when (member) {
                is KtNamedFunction -> member.hasBody()
                is KtProperty -> member.hasDelegateExpressionOrInitializer() ||
                        member.getter?.hasBody() == true ||
                        member.setter?.hasBody() == true
                else -> false
            }

            hasBody && (includePrivateMembers || !member.hasModifier(KtTokens.PRIVATE_KEYWORD))
        }
    }

context(session: KaSession)
internal fun checkIsInheritor(
    classOrObject: KtClassOrObject,
    superClassOrigin: KtClassOrObject,
    checkDeep: Boolean,
): Boolean {
    if (classOrObject == superClassOrigin) return false
    if (superClassOrigin is KtEnumEntry) {
        return false // enum entry cannot have inheritors
    }
    if (!superClassOrigin.canBeAnalysed()) {
        return false
    }

    val superClassSymbol = superClassOrigin.classSymbol ?: return false

    when (classOrObject) {
        is KtEnumEntry -> {
            val enumEntrySymbol = classOrObject.symbol
            val classId = enumEntrySymbol.callableId?.classId ?: return false
            val enumClassSymbol = findClass(classId) ?: return false
            if (enumClassSymbol == superClassSymbol) return true
            return if (checkDeep) {
                enumClassSymbol.isSubClassOf(superClassSymbol)
            } else {
                false
            }
        }

        else -> {
            val subClassSymbol = classOrObject.classSymbol

            if (subClassSymbol == null || subClassSymbol == superClassSymbol) return false

            return if (checkDeep) {
                subClassSymbol.isSubClassOf(superClassSymbol)
            } else {
                subClassSymbol.isDirectSubClassOf(superClassSymbol)
            }
        }
    }
}

internal val KaDeclarationSymbol.hasReifiedParameters: Boolean
    get() = typeParameters.any { it.isReified }

context(session: KaSession)
internal fun addPropertyBackingFields(
    lightClass: SymbolLightClassBase,
    result: MutableList<PsiField>,
    containerSymbol: KaDeclarationContainerSymbol,
    nameGenerator: SymbolLightField.FieldNameGenerator,
    forceIsStaticTo: Boolean? = null,
) {
    val propertySymbols = containerSymbol.combinedDeclaredMemberScope.callables
        .filterIsInstance<KaPropertySymbol>()
        .applyIf(containerSymbol is KaClassSymbol && containerSymbol.classKind == KaClassKind.COMPANION_OBJECT) {
            // All fields for companion object of classes are generated to the containing class
            // For interfaces, only @JvmField-annotated properties are generated to the containing class
            // Probably, the same should work for const vals but it doesn't at the moment (see KT-28294)
            filter { lightClass.containingClass?.isInterface == true && !it.isJvmField }
        }

    val [ctorProperties, memberProperties] = propertySymbols.partition {
        it is KaKotlinPropertySymbol && it.primaryConstructorParameter != null
    }
    val containerIsObject = containerSymbol is KaClassSymbol && containerSymbol.classKind.isObject
    fun addPropertyBackingField(propertySymbol: KaPropertySymbol) {
        val isStatic = forceIsStaticTo ?: (containerIsObject || propertySymbol.isCompanion)
        createAndAddField(
            lightClass = lightClass,
            declaration = propertySymbol,
            nameGenerator = nameGenerator,
            isStatic = isStatic,
            result = result
        )
    }

    // First, properties from parameters
    ctorProperties.forEach(::addPropertyBackingField)
    // Then, regular member properties
    memberProperties.forEach(::addPropertyBackingField)
}

/**
 * Whether the [callableSymbol] has an inline class in its signature.
 *
 * @param skipValueParametersCheck whether to skip value parameter types of the callable symbol during the check
 * (effectively the same as [valueParameterPickMask] with bits for all parameters)
 * @param valueParameterPickMask a bit mask specifying which value parameters of the callable symbol should be picked during the check
 * @param skipReturnTypeCheck whether to skip the return type of the callable symbol during the check
 */
context(_: KaSession)
internal fun hasInlineClassInSignature(
    callableSymbol: KaCallableSymbol,
    skipValueParametersCheck: Boolean = false,
    valueParameterPickMask: BitSet? = null,
    skipReturnTypeCheck: Boolean = false,
): Boolean = !skipReturnTypeCheck && hasInlineClassInReturnType(callableSymbol) || hasInlineClassInParameterPosition(
    callableSymbol = callableSymbol,
    skipValueParametersCheck = skipValueParametersCheck,
    valueParameterPickMask = valueParameterPickMask,
) { typeForInlineClass(it) }

/**
 * Whether the name of the [callableSymbol] is mangled because of an inline class in a parameter position: a value parameter,
 * an extension receiver of a non-companion extension, or a context parameter.
 *
 * @param valueParameterPickMask a bit mask specifying which value parameters of the callable symbol should be picked during the check
 */
context(_: KaSession)
internal fun hasManglingInlineClassInParameterPosition(
    callableSymbol: KaCallableSymbol,
    valueParameterPickMask: BitSet? = null,
): Boolean = hasInlineClassInParameterPosition(
    callableSymbol = callableSymbol,
    skipValueParametersCheck = false,
    valueParameterPickMask = valueParameterPickMask,
) { parameterTypeRequiresMangling(it) }

/**
 * Whether [predicate] holds for the type of a parameter of the JVM method of [callableSymbol]: a context parameter, the extension receiver,
 * or a value parameter picked by [valueParameterPickMask], unless [skipValueParametersCheck] is `true`. A companion extension has no
 * receiver parameter on the JVM, see `SymbolLightParameterForReceiver`.
 */
private inline fun hasInlineClassInParameterPosition(
    callableSymbol: KaCallableSymbol,
    skipValueParametersCheck: Boolean,
    valueParameterPickMask: BitSet?,
    predicate: (KaType) -> Boolean,
): Boolean {
    val receiverType = callableSymbol.receiverType
    if (receiverType != null && !callableSymbol.isCompanionExtension && predicate(receiverType)) return true
    if (callableSymbol.contextParameters.any { predicate(it.returnType) }) return true
    if (!skipValueParametersCheck && callableSymbol is KaFunctionSymbol) {
        return callableSymbol.valueParameters.withIndex().any { [index, valueParameter] ->
            valueParameterPickMask?.get(index) != false && predicate(valueParameter.returnType)
        }
    }

    return false
}

context(_: KaSession)
internal fun hasInlineClassInReturnType(callableSymbol: KaCallableSymbol): Boolean {
    // A declaration without real PSI, e.g., a library or a generated one, always has its type at hand
    val psiDeclaration = callableSymbol.realPsi as? KtCallableDeclaration
    val shouldCheckType = psiDeclaration == null || psiDeclaration.typeReference != null
    // Only explicitly declared types can be checked to avoid contract violations
    return shouldCheckType && typeForInlineClass(callableSymbol.returnType)
}

/**
 * Whether a declaration would have a mangled name due to inline classes in its signature
 *
 * @param hasManglingInlineClassInParameterType whether there is an inline class in a parameter position that mangles the name
 * @see hasManglingInlineClassInParameterPosition
 */
internal fun hasMangledNameDueToInlineClassesInSignature(
    hasManglingInlineClassInParameterType: Boolean,
    hasInlineClassInReturnType: Boolean,
    isTopLevel: Boolean,
): Boolean = when {
    // Non-return type is an inline class -> mangled name
    hasManglingInlineClassInParameterType -> true

    // No inline class in signature at all -> no mangling
    !hasInlineClassInReturnType -> false

    // For top-level declarations an inline class in return position don't lead to mangling
    else -> !isTopLevel
}

/**
 * Applies [JvmName] and `internal` mangling to [defaultName].
 *
 * @param ignoreInlineClassMangling whether to compute the name as if inline classes did not require mangling
 * @return the computed Java method name, or `null` if inline-class mangling is required and
 * [ignoreInlineClassMangling] is `false`
 */
context(_: KaSession)
internal fun computeJavaMethodName(symbol: KaCallableSymbol, defaultName: String, ignoreInlineClassMangling: Boolean): String? {
    symbol.jvmNameFromAnnotation?.let { return it }

    // Neither of the manglings below applies to such accessors
    val property = (symbol as? KaPropertyAccessorSymbol)?.containingDeclaration as? KaPropertySymbol
    if (property?.hasPrefixlessAccessorNames == true) return defaultName

    // 'JvmName' above wins over inline class mangling, so the check has to be performed afterwards
    if (!ignoreInlineClassMangling && hasMangledNameDueToInlineClasses(symbol)) return null

    // Top-level declarations are placed into a file facade class, and their names are never mangled.
    // Note: script declarations are members of a script class, so they are affected by mangling
    if (jvmMethodOwner(symbol) == null) return defaultName

    // Only the current module has a name to mangle with; library declarations already have mangled names
    val module = symbol.containingModule.baseContextModuleOrSelf as? KaSourceModule ?: return defaultName
    if (StandardClassIds.Annotations.PublishedApi in symbol.annotations) return defaultName
    if (symbol.visibility != KaSymbolVisibility.INTERNAL) return defaultName

    return mangleInternalName(defaultName, module.stableModuleName ?: module.name)
}

/** The name provided by [JvmName], if any. */
internal val KaAnnotatedSymbol.jvmNameFromAnnotation: String?
    get() = stringArgumentFromAnnotation(JvmStandardClassIds.Annotations.JvmName)

private fun KaAnnotatedSymbol.stringArgumentFromAnnotation(classId: ClassId): String? {
    val annotation = annotations[classId].firstOrNull() ?: return null
    return (annotation.arguments.firstOrNull()?.expression as? KaAnnotationValue.ConstantValue)?.value?.value as? String
}

/**
 * Whether the JVM name of [symbol] is mangled because of inline classes.
 *
 * The suffix is either a hash of the signature, as in `classFunInParameter-5lyY9Q4`, or `impl` for a member of an inline class,
 * as in `funWithoutParameters-impl`. Both are computed by `org.jetbrains.kotlin.backend.jvm.InlineClassAbi`.
 *
 * Unlike [hasMangledNameDueToInlineClassesInSignature], the entire decision is made from [symbol] alone, so there is no way
 * to narrow the checked value parameters down.
 */
context(_: KaSession)
private fun hasMangledNameDueToInlineClasses(symbol: KaCallableSymbol): Boolean {
    // On the JVM, an accessor has the receiver, the context parameters, and the type of its property, while the symbol
    // itself only has the receiver
    val declaration = (symbol as? KaPropertyAccessorSymbol)?.containingDeclaration as? KaCallableSymbol ?: symbol
    val hasInlineClassInReturnType = hasInlineClassInReturnType(declaration)
    val isSetter = symbol is KaPropertySetterSymbol

    val owner = jvmMethodOwner(symbol)
    val isMangledBySignature = hasMangledNameDueToInlineClassesInSignature(
        hasManglingInlineClassInParameterType = hasManglingInlineClassInParameterPosition(declaration) ||
                // The type of a property is the parameter type of its setter
                isSetter && hasInlineClassInReturnType && parameterTypeRequiresMangling(declaration.returnType),
        // A setter has a 'Unit' return type
        hasInlineClassInReturnType = !isSetter && hasInlineClassInReturnType,
        // Note: script declarations are members of a script class, so they are affected by mangling
        isTopLevel = owner == null,
    )

    return isMangledBySignature || isNonMaterializedInlineClassMember(declaration, owner)
}

/**
 * Whether the accessors of this property are named after the property itself, without the `get`/`set` prefix, as for the
 * properties of annotation classes and [JvmRecord] classes.
 *
 * The JVM backend returns such names before applying any mangling,
 * see `org.jetbrains.kotlin.backend.jvm.mapping.MethodSignatureMapper.mapFunctionName`.
 */
context(_: KaSession)
internal val KaPropertySymbol.hasPrefixlessAccessorNames: Boolean
    get() {
        val containingClass = containingDeclaration as? KaClassSymbol ?: return false
        return containingClass.classKind == KaClassKind.ANNOTATION_CLASS ||
                JvmStandardClassIds.Annotations.JvmRecord in containingClass.annotations
    }

/**
 * Whether this property is a member of an annotation class, which the JVM backend compiles to an abstract annotation method.
 *
 * Unlike checking the light class that receives the accessor, this excludes the static accessors which `@JvmStatic` copies from
 * the companion object into the annotation class.
 */
context(_: KaSession)
internal val KaPropertySymbol.isAnnotationClassMember: Boolean
    get() = (containingDeclaration as? KaClassSymbol)?.classKind == KaClassKind.ANNOTATION_CLASS

/**
 * The declaration that owns the JVM method for [symbol], or `null` if the method is placed into a file facade class.
 *
 * For a property accessor, the owner of the property is used, as an accessor is never owned by its property on the JVM.
 */
context(_: KaSession)
private fun jvmMethodOwner(symbol: KaCallableSymbol): KaDeclarationSymbol? {
    val containingDeclaration = symbol.containingDeclaration
    return if (containingDeclaration is KaPropertySymbol) containingDeclaration.containingDeclaration else containingDeclaration
}

/**
 * Whether [declaration] is a member of an inline class that is replaced with a static `-impl` method instead of being materialized as is.
 *
 * Every member of an inline class is replaced, except for:
 * - Companion block members, which have no instance to unbox, so they are compiled to plain static methods.
 * - Overrides, as a member that implements a supertype member keeps an unmangled bridge method.
 * - The underlying property, which is materialized as a field, so its getter is not replaced.
 *
 * For a property accessor, the caller must pass its property as [declaration]: none of the exceptions above recognizes an accessor,
 * so it would always be reported as replaced.
 */
private fun isNonMaterializedInlineClassMember(declaration: KaCallableSymbol, owner: KaDeclarationSymbol?): Boolean {
    fun isOverride(): Boolean = when (declaration) {
        is KaNamedFunctionSymbol -> declaration.isOverride
        is KaPropertySymbol -> declaration.isOverride
        else -> false
    }

    return when {
        owner !is KaNamedClassSymbol || !owner.isInline -> false
        declaration.isCompanion -> false
        isOverride() -> false
        declaration is KaKotlinPropertySymbol && declaration.primaryConstructorParameter != null -> false
        else -> true
    }
}

/**
 * The inline value class behind [type] after erasure, or `null` if [type] is not represented by an inline value class.
 *
 * Only the inline representation counts: a full value class is a regular class on the JVM, so it neither mangles names
 * nor requires boxing, see [KaNamedClassSymbol.isInline].
 */
context(_: KaSession)
private fun inlineClassSymbol(type: KaType): KaNamedClassSymbol? {
    // An inline class is final, so it can only be an upper bound of a type parameter as is
    val candidates = if (type is KaTypeParameterType) type.symbol.upperBounds else listOf(type)
    return candidates.firstNotNullOfOrNull { candidate ->
        (candidate.expandedSymbol as? KaNamedClassSymbol)?.takeIf { it.isInline }
    }
}

context(_: KaSession)
internal fun typeForInlineClass(type: KaType): Boolean = inlineClassSymbol(type) != null

/**
 * Whether the [type] in a parameter position mangles the name of a declaration.
 *
 * Unlike a return type, such a position doesn't mangle a name because of `kotlin.Result`, as the JVM backend excludes it there.
 * The same check is performed by `org.jetbrains.kotlin.backend.jvm.getRequiresMangling`.
 */
context(_: KaSession)
internal fun parameterTypeRequiresMangling(type: KaType): Boolean {
    val symbol = inlineClassSymbol(type) ?: return false
    return symbol.classId != StandardClassIds.Result
}

internal inline fun <reified T : KaClassSymbol> KtClassOrObject.createSymbolPointer(
    module: KaModule,
): KaSymbolPointer<T> = analyzeForLightClasses(module) {
    val symbol = symbol
    requireWithAttachment(symbol is T, { "Unexpected symbol type" }) {
        withPsiEntry("declaration", this@createSymbolPointer)
        withEntry("symbol", symbol) { it.toString() }
        withEntry("expectedSymbolType", T::class.simpleName ?: "<null>")
    }

    @Suppress("UNCHECKED_CAST")
    symbol.createPointer() as KaSymbolPointer<T>
}

/** @see SymbolLightClassForClassOrObject.isInlineClass */
internal inline val SymbolLightClassBase.isInlineClass: Boolean
    get() = this is SymbolLightClassForClassOrObject && isInlineClass

/**
 * The `-jvm-default` mode the module of the light class is compiled with, or the default mode if the module has no
 * language settings (e.g., a library).
 */
internal val SymbolLightClassBase.jvmDefaultMode: JvmDefaultMode
    get() {
        val languageVersionSettings = when (val module = useSiteModule) {
            is KaSourceModule -> module.languageVersionSettings
            is KaScriptModule -> module.languageVersionSettings
            else -> LanguageVersionSettingsImpl.DEFAULT
        }

        return languageVersionSettings.jvmDefaultMode
    }

/**
 * For Java platforms, whether the underlying JVM target supports sealed classes.
 * For non-java platforms, always returns `false`.
 */
internal fun TargetPlatform.supportsSealedClasses(): Boolean {
    return componentPlatforms.any { it is JdkPlatform && it.targetVersion >= JvmTarget.JVM_17 }
}
