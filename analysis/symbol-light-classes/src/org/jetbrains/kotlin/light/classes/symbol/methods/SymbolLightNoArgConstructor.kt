/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.light.classes.symbol.methods

import com.intellij.psi.*
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.isDeprecated
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.asJava.builder.LightMemberOrigin
import org.jetbrains.kotlin.asJava.classes.METHOD_INDEX_FOR_DEFAULT_CTOR
import org.jetbrains.kotlin.asJava.classes.lazyPub
import org.jetbrains.kotlin.asJava.elements.KtLightIdentifier
import org.jetbrains.kotlin.light.classes.symbol.annotations.*
import org.jetbrains.kotlin.light.classes.symbol.classes.SymbolLightClassBase
import org.jetbrains.kotlin.light.classes.symbol.modifierLists.InitializedModifiersBox
import org.jetbrains.kotlin.light.classes.symbol.modifierLists.SymbolLightMemberModifierList
import org.jetbrains.kotlin.light.classes.symbol.parameters.SymbolLightParameterList
import org.jetbrains.kotlin.light.classes.symbol.utils.cachedValue
import org.jetbrains.kotlin.light.classes.symbol.utils.withSymbol

internal abstract class SymbolLightNoArgConstructorBase<out SType : KaSymbol>(
    lightMemberOrigin: LightMemberOrigin?,
    containingClass: SymbolLightClassBase,
    private val visibility: String,
    methodIndex: Int,
    generationMode: MethodGenerationMode,
    private val constructorSymbolPointer: KaSymbolPointer<KaConstructorSymbol>?,
) : SymbolLightMethodBaseImpl<SType>(
    lightMemberOrigin = lightMemberOrigin,
    containingClass = containingClass,
    methodIndex = methodIndex,
    generationMode = generationMode,
) {
    override fun getName(): String = containingClass.name ?: ""

    override fun isConstructor(): Boolean = true

    /**
     * The constructor is a default one only if it is synthesized for a class without any constructor declaration
     * ([METHOD_INDEX_FOR_DEFAULT_CTOR]).
     *
     * The other kind of no-arg constructor represented by this class is an overload of a primary constructor with default parameter
     * values, so the class does declare a constructor, and the overload is not a default one.
     */
    override fun isDefaultConstructor(): Boolean = methodIndex == METHOD_INDEX_FOR_DEFAULT_CTOR

    override fun hasTypeParameters(): Boolean = false
    override fun isVarArgs(): Boolean = false
    override fun getTypeParameterList(): PsiTypeParameterList? = null
    override fun getTypeParameters(): Array<PsiTypeParameter> = PsiTypeParameter.EMPTY_ARRAY

    override fun getNameIdentifier(): PsiIdentifier = KtLightIdentifier(this, ktDeclaration = null)

    override fun getModifierList(): PsiModifierList = cachedValue {
        SymbolLightMemberModifierList(
            containingDeclaration = this,
            modifiersBox = InitializedModifiersBox(visibility),
            annotationsBox = if (constructorSymbolPointer == null) {
                EmptyAnnotationsBox
            } else {
                GranularAnnotationsBox(
                    annotationsProvider = SymbolAnnotationsProvider(
                        useSiteModule = useSiteModule,
                        annotatedSymbolPointer = constructorSymbolPointer,
                    ),
                    annotationFilter = jvmExposeBoxedAwareAnnotationFilter,
                    additionalAnnotationsProvider = JvmExposeBoxedAdditionalAnnotationsProvider,
                )
            }
        )
    }

    private val _parameterList: PsiParameterList by lazyPub {
        SymbolLightParameterList(parent = this)
    }

    override fun getParameterList(): PsiParameterList = _parameterList

    override fun getReturnType(): PsiType? = null

    override fun equals(other: Any?): Boolean =
        this === other || other is SymbolLightNoArgConstructorBase<*> &&
                generationMode == other.generationMode &&
                containingClass == other.containingClass

    override fun hashCode(): Int = containingClass.hashCode()

    override fun isValid(): Boolean = super.isValid() && containingClass.isValid

    override fun isOverride(): Boolean = false
}

internal class SymbolLightNoArgConstructor(
    lightMemberOrigin: LightMemberOrigin?,
    containingClass: SymbolLightClassBase,
    visibility: String,
    methodIndex: Int,
    generationMode: MethodGenerationMode,
    override val symbolPointer: KaSymbolPointer<KaConstructorSymbol>,
) : SymbolLightNoArgConstructorBase<KaConstructorSymbol>(
    lightMemberOrigin,
    containingClass,
    visibility,
    methodIndex,
    generationMode,
    constructorSymbolPointer = symbolPointer
) {
    private val _isDeprecated: Boolean by lazyPub {
        symbolPointer.withSymbol(useSiteModule) { it.isDeprecated }
    }

    override fun isDeprecated(): Boolean = _isDeprecated
}

internal class SymbolLightDefaultNoArgConstructor(
    lightMemberOrigin: LightMemberOrigin?,
    containingClass: SymbolLightClassBase,
    visibility: String,
    methodIndex: Int,
    generationMode: MethodGenerationMode,
) : SymbolLightNoArgConstructorBase<KaSymbol>(
    lightMemberOrigin,
    containingClass,
    visibility,
    methodIndex,
    generationMode,
    constructorSymbolPointer = null
) {
    override val symbolPointer: KaSymbolPointer<KaSymbol>
        get() = containingClass.symbolPointer

    override fun isDeprecated(): Boolean = false
}
