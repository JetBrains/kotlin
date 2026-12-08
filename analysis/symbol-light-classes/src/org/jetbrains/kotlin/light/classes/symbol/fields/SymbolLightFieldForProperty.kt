/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.light.classes.symbol.fields

import com.intellij.psi.*
import kotlinx.collections.immutable.persistentHashMapOf
import org.jetbrains.kotlin.analysis.api.KaConstantInitializerValue
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.annotations.KaAnnotationValue
import org.jetbrains.kotlin.analysis.api.base.KaConstantValue
import org.jetbrains.kotlin.analysis.api.components.asPsiType
import org.jetbrains.kotlin.analysis.api.evaluation.evaluateAsAnnotationValue
import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.javaInterop.isPrimitiveBacked
import org.jetbrains.kotlin.analysis.api.scopes.declaredMemberScope
import org.jetbrains.kotlin.analysis.api.scopes.staticDeclaredMemberScope
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.KaTypeMappingMode
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.asJava.builder.LightMemberOrigin
import org.jetbrains.kotlin.asJava.classes.lazyPub
import org.jetbrains.kotlin.light.classes.symbol.annotations.*
import org.jetbrains.kotlin.light.classes.symbol.classes.SymbolLightClassBase
import org.jetbrains.kotlin.light.classes.symbol.classes.SymbolLightClassForNamedClassLike
import org.jetbrains.kotlin.light.classes.symbol.classes.hasFieldInClassFile
import org.jetbrains.kotlin.light.classes.symbol.modifierLists.GranularModifiersBox
import org.jetbrains.kotlin.light.classes.symbol.modifierLists.SymbolLightMemberModifierList
import org.jetbrains.kotlin.light.classes.symbol.modifierLists.with
import org.jetbrains.kotlin.light.classes.symbol.utils.*
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.java.structure.impl.NotEvaluatedConstAware
import org.jetbrains.kotlin.name.JvmStandardClassIds.TRANSIENT_ANNOTATION_CLASS_ID
import org.jetbrains.kotlin.name.JvmStandardClassIds.VOLATILE_ANNOTATION_CLASS_ID
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtProperty

internal class SymbolLightFieldForProperty private constructor(
    private val propertySymbolPointer: KaSymbolPointer<KaPropertySymbol>,
    private val fieldName: String,
    containingClass: SymbolLightClassBase,
    lightMemberOrigin: LightMemberOrigin?,
    private val isStatic: Boolean,
    override val kotlinOrigin: KtCallableDeclaration?,
    override val symbolPointer: KaSymbolPointer<KaBackingFieldSymbol>,
) : SymbolLightField<KaBackingFieldSymbol>(containingClass, lightMemberOrigin), NotEvaluatedConstAware {
    internal constructor(
        propertySymbol: KaPropertySymbol,
        backingFieldSymbol: KaBackingFieldSymbol,
        fieldName: String,
        containingClass: SymbolLightClassBase,
        lightMemberOrigin: LightMemberOrigin?,
        isStatic: Boolean,
    ) : this(
        propertySymbolPointer = propertySymbol.createPointer(),
        fieldName = fieldName,
        containingClass = containingClass,
        lightMemberOrigin = lightMemberOrigin,
        isStatic = isStatic,
        // `LightClassMemberUtils.lightMemberKotlinOrigin` relies on this `kotlinOrigin`
        kotlinOrigin = propertySymbol.sourcePsiSafe<KtCallableDeclaration>(),
        symbolPointer = backingFieldSymbol.createPointer(),
    )

    private inline fun <T> withPropertySymbol(crossinline action: context(KaSession) (KaPropertySymbol) -> T): T {
        return propertySymbolPointer.withSymbol(useSiteModule, action)
    }

    private val _returnedType: PsiType by lazyPub {
        withPropertySymbol { propertySymbol ->
            val isDelegated = (propertySymbol as? KaKotlinPropertySymbol)?.isDelegated == true
            // The field of a `lateinit val` holds either the value or a marker of the uninitialized state
            if (propertySymbol.isLateinitVal && !isDelegated) {
                return@withPropertySymbol PsiType.getJavaLangObject(manager, resolveScope)
            }

            val ktType = if (isDelegated)
                (kotlinOrigin as? KtProperty)?.delegateExpression?.expressionType
            else
                propertySymbol.returnType
            // See [KotlinTypeMapper#writeFieldSignature]
            val typeMappingMode = if (propertySymbol.isVal)
                KaTypeMappingMode.RETURN_TYPE
            else
                KaTypeMappingMode.VALUE_PARAMETER
            ktType?.asPsiType(
                this@SymbolLightFieldForProperty,
                allowErrorTypes = true,
                typeMappingMode,
                suppressWildcards = suppressWildcardMode(propertySymbol),
                allowNonJvmPlatforms = true,
            )
        } ?: nonExistentType()
    }

    private val _isDeprecated: Boolean by lazyPub {
        withPropertySymbol { propertySymbol ->
            // `isDeprecated` is `false` for backing fields by design (KT-83460), so their `@java.lang.Deprecated` is checked explicitly
            propertySymbol.isDeprecated || propertySymbol.backingFieldSymbol?.hasJavaDeprecatedAnnotation() == true
        }
    }

    override fun isEquivalentTo(another: PsiElement?): Boolean {
        return super.isEquivalentTo(another) ||
                basicIsEquivalentTo(this, another as? PsiMethod) ||
                isOriginEquivalentTo(another)
    }

    override fun isDeprecated(): Boolean = _isDeprecated

    override fun getType(): PsiType = _returnedType

    private val _name: String by lazyPub {
        withPropertySymbol { symbol ->
            val propertyName = symbol.name
            if (symbol.hasPublicApiField) {
                return@withPropertySymbol propertyName.asString()
            }

            val isDelegated = symbol.isDelegated
            val baseFieldName = propertyName.asString() + if (isDelegated) {
                JvmAbi.DELEGATED_PROPERTY_NAME_SUFFIX
            } else {
                ""
            }

            val containingClass = this@SymbolLightFieldForProperty.containingClass as? SymbolLightClassForNamedClassLike
                ?: return@withPropertySymbol baseFieldName

            if (hasClash(propertyName, isDelegated, containingClass)) "$baseFieldName$1" else baseFieldName
        }
    }

    /**
     * Whether the JVM backend renames the field of this property because another field of the class has the same name.
     *
     * `RenameFieldsLowering` lets public API fields claim their names first, then static fields, and then instance fields, and it renames a
     * field whose name is already claimed:
     * - A public API field, see [hasPublicApiField], keeps its name, so it isn't checked here.
     * - The static field of a companion object or companion block property is renamed if a public API instance field, such as a `@JvmField`
     *   or `lateinit var` one, or an enum entry has the same name. Neither of them is delegated, so the `$delegate` field of a delegated
     *   property never clashes with them.
     * - An instance field is renamed if a static field has the same name, see [hasFieldWithSameName].
     *
     * [isDelegated] tells whether this property is delegated, which gives its field the `$delegate` suffix.
     */
    private fun hasClash(propertyName: Name, isDelegated: Boolean, containingClass: SymbolLightClassForNamedClassLike): Boolean {
        if (isStatic && isDelegated) return false

        return containingClass.withClassSymbol { classSymbol ->
            if (isStatic) {
                classSymbol.declaredMemberScope
                    .callables(propertyName)
                    .filterIsInstance<KaPropertySymbol>()
                    .any(KaPropertySymbol::hasPublicApiField) ||
                        (containingClass.isEnum &&
                                classSymbol.staticDeclaredMemberScope
                                    .callables(propertyName)
                                    .filterIsInstance<KaEnumEntrySymbol>()
                                    .any())
            } else {
                val companionObjectProperties = classSymbol.companionObject?.declaredMemberScope?.callables(propertyName).orEmpty()
                val companionBlockProperties = classSymbol.staticDeclaredMemberScope.callables(propertyName)
                (companionObjectProperties + companionBlockProperties)
                    .filterIsInstance<KaPropertySymbol>()
                    .any { it.hasFieldWithSameName(isDelegated) }
            }
        }
    }

    /**
     * Whether the field of this property in the class file has the same name as the light field, given that both properties have the same
     * name. The field of a delegated property has the `$delegate` suffix, so it doesn't clash with the field of a regular property, and
     * [isDelegated] tells whether the property of the light field is delegated. A `@JvmSynthetic` field has no light field, but it still
     * takes its name in the class file.
     */
    private fun KaPropertySymbol.hasFieldWithSameName(isDelegated: Boolean): Boolean =
        this.isDelegated == isDelegated && hasFieldInClassFile

    override fun getName(): String = _name

    private fun computeModifiers(modifier: String): Map<String, Boolean>? = when (modifier) {
        in GranularModifiersBox.VISIBILITY_MODIFIERS -> {
            val visibility = withPropertySymbol { it.fieldVisibility.toPsiVisibilityForMember() }
            GranularModifiersBox.VISIBILITY_MODIFIERS_MAP.with(visibility)
        }

        in GranularModifiersBox.MODALITY_MODIFIERS -> {
            val modality = withPropertySymbol { propertySymbol ->
                if (propertySymbol.isVal && !propertySymbol.isLateinitVal || propertySymbol.isDelegated) {
                    PsiModifier.FINAL
                } else {
                    propertySymbol.computeSimpleModality()?.takeIf { it != PsiModifier.FINAL }
                }
            }

            GranularModifiersBox.MODALITY_MODIFIERS_MAP.with(modality)
        }

        PsiModifier.VOLATILE -> withPropertySymbol { propertySymbol ->
            val hasAnnotation = propertySymbol.backingFieldSymbol?.annotations?.contains(
                VOLATILE_ANNOTATION_CLASS_ID,
            ) == true

            mapOf(modifier to hasAnnotation)
        }

        PsiModifier.TRANSIENT -> withPropertySymbol { propertySymbol ->
            val hasAnnotation = propertySymbol.backingFieldSymbol?.annotations?.contains(
                TRANSIENT_ANNOTATION_CLASS_ID,
            ) == true

            mapOf(modifier to hasAnnotation)
        }

        else -> null
    }

    override fun getModifierList(): PsiModifierList = cachedValue {
        SymbolLightMemberModifierList(
            containingDeclaration = this,
            modifiersBox = GranularModifiersBox(
                initialValue = persistentHashMapOf(PsiModifier.STATIC to isStatic),
                computer = ::computeModifiers,
            ),
            annotationsBox = GranularAnnotationsBox(
                annotationsProvider = SymbolAnnotationsProvider(useSiteModule = useSiteModule, annotatedSymbolPointer = (symbolPointer)),
                additionalAnnotationsProvider = NullabilityAnnotationsProvider {
                    withPropertySymbol { propertySymbol ->
                        when {
                            propertySymbol.isDelegated -> NullabilityAnnotation.NON_NULLABLE
                            !(propertySymbol is KaKotlinPropertySymbol && propertySymbol.isLateInit) -> getRequiredNullabilityAnnotation(
                                propertySymbol.returnType
                            )
                            else -> NullabilityAnnotation.NOT_REQUIRED
                        }
                    }
                }
            ),
        )
    }

    private val _initializerValue: KaConstantValue? by lazyPub {
        withPropertySymbol { propertySymbol ->
            if (propertySymbol !is KaKotlinPropertySymbol) return@withPropertySymbol null
            (propertySymbol.initializer as? KaConstantInitializerValue)?.constant
        }
    }

    private val _initializer by lazyPub {
        _initializerValue?.createPsiExpression(this) ?: withPropertySymbol { propertySymbol ->
            if (propertySymbol !is KaKotlinPropertySymbol) return@withPropertySymbol null
            val initializerExpression = (kotlinOrigin as? KtProperty)?.initializer
            initializerExpression?.evaluateAsAnnotationValue()?.let(::toPsiExpression)
        }
    }

    private fun toPsiExpression(value: KaAnnotationValue): PsiExpression? =
        project.withElementFactorySafe {
            when (value) {
                is KaAnnotationValue.ConstantValue ->
                    value.value.createPsiExpression(this@SymbolLightFieldForProperty)
                is KaAnnotationValue.EnumEntryValue ->
                    value.callableId?.let { createExpressionFromText(it.asSingleFqName().asString(), this@SymbolLightFieldForProperty) }
                is KaAnnotationValue.ArrayValue ->
                    createExpressionFromText(
                        value.values
                            .map { toPsiExpression(it)?.text ?: return@withElementFactorySafe null }
                            .joinToString(", ", "{", "}"),
                        this@SymbolLightFieldForProperty
                    )
                else -> null
            }
        }

    override fun getInitializer(): PsiExpression? = _initializer

    private val _constantValue by lazyPub {
        _initializerValue?.jvmValue?.takeIf {
            withPropertySymbol { propertySymbol ->
                // val => final
                propertySymbol.isVal &&
                        // NB: not as?, since _initializerValue already checks that
                        (propertySymbol as KaKotlinPropertySymbol).isConst &&
                        // javac rejects all non-primitive and non String constants
                        (propertySymbol.returnType.isPrimitiveBacked ||
                                propertySymbol.returnType.classId == KaStandardTypeClassIds.STRING)
            }
        }
    }

    override fun computeConstantValue(): Any? = _constantValue

    override fun isNotYetComputed(): Boolean {
        return withPropertySymbol { propertySymbol -> (propertySymbol as? KaKotlinPropertySymbol)?.isConst == true }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SymbolLightFieldForProperty || other.useSiteModule != useSiteModule || other.fieldName != fieldName) return false
        if (kotlinOrigin != null || other.kotlinOrigin != null) {
            return kotlinOrigin == other.kotlinOrigin
        }

        return containingClass == other.containingClass &&
                compareSymbolPointers(propertySymbolPointer, other.propertySymbolPointer)
    }

    override fun hashCode(): Int = kotlinOrigin?.hashCode() ?: fieldName.hashCode()

    override fun isValid(): Boolean = super.isValid() && kotlinOrigin?.isValid ?: propertySymbolPointer.isValid(useSiteModule)
}

/**
 * The Kotlin visibility of the field of this property.
 */
private val KaPropertySymbol.fieldVisibility: KaSymbolVisibility
    get() = when {
        visibility == KaSymbolVisibility.PRIVATE || !canHaveNonPrivateField -> KaSymbolVisibility.PRIVATE
        else -> (setter ?: this).visibility
    }

/**
 * Whether the field of this property is public API, i.e., public or protected, so the JVM backend keeps its name on a clash.
 */
private val KaPropertySymbol.hasPublicApiField: Boolean
    get() = when (fieldVisibility) {
        KaSymbolVisibility.PUBLIC, KaSymbolVisibility.PROTECTED -> true
        else -> false
    }
