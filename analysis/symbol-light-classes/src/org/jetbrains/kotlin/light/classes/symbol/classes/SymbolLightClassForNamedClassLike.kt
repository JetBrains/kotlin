/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.light.classes.symbol.classes

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiField
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiModifier
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.projectStructure.KaModule
import org.jetbrains.kotlin.analysis.api.scopes.declaredMemberScope
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.pointers.KaSymbolPointer
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.light.classes.symbol.fields.SymbolLightField
import org.jetbrains.kotlin.light.classes.symbol.fields.SymbolLightFieldForObject
import org.jetbrains.kotlin.light.classes.symbol.modifierLists.GranularModifiersBox
import org.jetbrains.kotlin.light.classes.symbol.utils.getParentForLocalDeclaration
import org.jetbrains.kotlin.light.classes.symbol.utils.isConstOrJvmField
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.utils.addToStdlib.applyIf

internal abstract class SymbolLightClassForNamedClassLike : SymbolLightClassForClassLike<KaNamedClassSymbol> {
    constructor(
        useSiteModule: KaModule,
        classSymbol: KaNamedClassSymbol,
    ) : super(
        useSiteModule = useSiteModule,
        classSymbol = classSymbol,
    )

    protected constructor(
        classOrObjectDeclaration: KtClassOrObject?,
        classSymbolPointer: KaSymbolPointer<KaNamedClassSymbol>,
        useSiteModule: KaModule,
    ) : super(
        classOrObjectDeclaration = classOrObjectDeclaration,
        symbolPointer = classSymbolPointer,
        useSiteModule = useSiteModule,
    )

    protected val isLocal: Boolean get() = withClassSymbol { it.isLocal }

    override fun getParent(): PsiElement? {
        if (isLocal) {
            return classOrObjectDeclaration?.let { getParentForLocalDeclaration(it, useSiteModule) }
        }

        return containingClass ?: containingFile
    }

    context(session: KaSession)
    protected fun addMethodsFromCompanionIfNeeded(
        result: MutableList<PsiMethod>,
        classSymbol: KaNamedClassSymbol,
    ) {
        val companionObjectSymbol = classSymbol.companionObject ?: return
        val methods = companionObjectSymbol.declaredMemberScope
            .callables
            .filter { it is KaNamedFunctionSymbol || it is KaPropertySymbol }

        createMethods(
            this@SymbolLightClassForNamedClassLike,
            methods,
            result,
            staticsFromCompanion = true,
        )
    }

    private val isInner: Boolean get() = withClassSymbol { it.isInner }

    internal val isSealed: Boolean get() = withClassSymbol { it.modality == KaSymbolModality.SEALED }

    context(session: KaSession)
    internal fun addFieldsFromCompanionObjectIfNeeded(
        result: MutableList<PsiField>,
        classSymbol: KaNamedClassSymbol,
        nameGenerator: SymbolLightField.FieldNameGenerator,
    ) {
        classSymbol.companionObject
            ?.declaredMemberScope
            ?.callables
            ?.filterIsInstance<KaPropertySymbol>()
            ?.applyIf(isInterface) {
                filter { it.isConstOrJvmField }
            }
            ?.forEach {
                createAndAddField(
                    lightClass = this@SymbolLightClassForNamedClassLike,
                    declaration = it,
                    nameGenerator = nameGenerator,
                    isStatic = true,
                    result = result
                )
            }
    }

    context(session: KaSession)
    protected fun addCompanionObjectFieldIfNeeded(result: MutableList<PsiField>, classSymbol: KaNamedClassSymbol) {
        // The declaration is preferred over the symbol as erroneous code may declare several companion objects,
        // while the symbol always exposes only the first one.
        // An empty list means that nothing is declared in the source code, so the companion object,
        // if any, comes from a compiler plugin and has no PSI counterpart.
        val companionObjectSymbols = classOrObjectDeclaration?.companionObjects
            ?.mapNotNull { it.namedClassSymbol }
            ?.takeIf { it.isNotEmpty() }
            ?: classSymbol.companionObject?.let(::listOf)

        companionObjectSymbols?.forEach {
            result.add(
                SymbolLightFieldForObject(
                    objectSymbol = it,
                    containingClass = this@SymbolLightClassForNamedClassLike,
                    name = it.name.asString(),
                    lightMemberOrigin = null,
                    isCompanion = true,
                )
            )
        }
    }

    internal fun computeModifiers(modifier: String): Map<String, Boolean>? = when (modifier) {
        in GranularModifiersBox.VISIBILITY_MODIFIERS -> {
            GranularModifiersBox.computeVisibilityForClass(useSiteModule, symbolPointer, isTopLevel)
        }

        PsiModifier.SEALED -> {
            if (!useSiteModule.targetPlatform.supportsSealedClasses()) {
                return null
            }

            if (!isSealed || permitsList == null) {
                return null
            }

            mapOf(PsiModifier.SEALED to true)
        }

        PsiModifier.NON_SEALED -> {
            if (!useSiteModule.targetPlatform.supportsSealedClasses()) {
                return null
            }

            withClassSymbol { classSymbol ->
                when (classSymbol.modality) {
                    FINAL, SEALED -> null
                    OPEN, ABSTRACT -> {
                        // we need to use non-sealed if any of the parent types is sealed
                        if (classSymbol.superTypes.any { it.symbol?.modality == SEALED }) {
                            mapOf(PsiModifier.NON_SEALED to true)
                        } else {
                            null
                        }
                    }
                }
            }
        }

        in GranularModifiersBox.MODALITY_MODIFIERS -> {
            GranularModifiersBox.computeSimpleModality(useSiteModule, symbolPointer)
        }

        PsiModifier.STATIC -> {
            val isStatic = !isTopLevel && !isInner
            mapOf(modifier to isStatic)
        }

        else -> null
    }
}
