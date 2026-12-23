/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.java.util

import com.intellij.psi.*
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.dokka.analysis.kotlin.symbols.translators.getDRIFromSymbol
import org.jetbrains.dokka.links.*
import org.jetbrains.dokka.model.DocumentableSource
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.javaInterop.callableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.javaInterop.namedClassSymbol
import org.jetbrains.kotlin.analysis.api.session.canBeAnalysed
import org.jetbrains.kotlin.asJava.classes.KtLightClassForFacade
import org.jetbrains.kotlin.asJava.elements.KtLightElement
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.psiUtil.parents

/**
 * Creates a [DRI] for the given resolved [psi] element using Analysis API symbols exclusively,
 * or `null` if no symbol can be obtained for [psi].
 *
 * Requires an ambient [KaSession] which must see [psi] (for binary declarations,
 * a session of a source module that has the declaration on its classpath). Elements outside
 * the session's analysis scope (e.g. a source class of another module) have no symbol and
 * yield `null`.
 */
context(_: KaSession)
internal fun DRI.Companion.from(psi: PsiElement): DRI? {
    val symbol = psi.toKaSymbol() ?: return null
    return getDRIFromSymbol(symbol)
}

/**
 * Returns a [KaSymbol] corresponding to the given [PsiElement].
 *
 * Kotlin light elements (Javadoc references on Kotlin declarations are resolved to those)
 * are unwrapped to their original Kotlin PSI, so both Kotlin and Java declarations
 * are represented by symbols.
 */
context(_: KaSession)
internal fun PsiElement.toKaSymbol(): KaSymbol? {
    fun containingDeclarationSymbol(): KaSymbol? =
        parents.firstOrNull { it is PsiClass || it is PsiMethod }?.toKaSymbol()

    ((this as? KtLightElement<*, *>)?.kotlinOrigin as? KtDeclaration)?.let { return it.symbol }
    return when (this) {
        // A JVM file facade (e.g. `example.TestKt`) has no class symbol: its declarations are
        // top-level callables of the package, so the package symbol is the closest representation.
        is KtLightClassForFacade -> findPackage(facadeClassFqName.parent())
        is PsiPackage -> findPackage(FqName(qualifiedName))
        is PsiTypeParameter -> (containingDeclarationSymbol() as? KaDeclarationSymbol)
            ?.typeParameters?.firstOrNull { it.psi == this }
        is PsiParameter -> (containingDeclarationSymbol() as? KaFunctionSymbol)
            ?.valueParameters?.firstOrNull { it.psi == this }
        is PsiClass -> classSymbol()
        is PsiMember -> memberSymbol()
        else -> null
    }
}

/**
 * Returns a class symbol for the given [PsiClass], or `null` if it is outside the analysis scope of the current [KaSession].
 */
context(_: KaSession)
private fun PsiClass.classSymbol(): KaNamedClassSymbol? =
// Java resolution ignores module dependencies, so a Javadoc link can resolve to a source class of an unrelated module,
// for which [namedClassSymbol] throws.
    if (canBeAnalysed()) namedClassSymbol else null

/**
 * Returns a callable symbol for the given [PsiMember], or `null` if it is outside the analysis scope of the current [KaSession].
 */
context(_: KaSession)
private fun PsiMember.memberSymbol(): KaCallableSymbol? =
    if (canBeAnalysed()) callableSymbol else null

internal class PsiDocumentableSource(
    val psi: PsiNamedElement
) : DocumentableSource {
    override val path: String = psi.containingFile.virtualFile.path

    override fun computeLineNumber(): Int? {
        val range = psi.getChildOfType<PsiIdentifier>()?.textRange ?: psi.textRange
        val doc = PsiDocumentManager.getInstance(psi.project).getDocument(psi.containingFile)
        // IJ uses 0-based line-numbers; external source browsers use 1-based
        return doc?.getLineNumber(range.startOffset)?.plus(1)
    }
}

internal inline fun <reified T : PsiElement> PsiElement.getChildOfType(): T? {
    return PsiTreeUtil.getChildOfType(this, T::class.java)
}

internal fun PsiElement.getKotlinFqName(): String? = this.kotlinFqNameProp

//// from import org.jetbrains.kotlin.idea.base.psi.kotlinFqName
internal val PsiElement.kotlinFqNameProp: String?
    get() = when (val element = this) {
        is PsiPackage -> element.qualifiedName
        is PsiClass -> element.qualifiedName
        is PsiMember -> element.name?.let { name ->
            val prefix = element.containingClass?.qualifiedName
            if (prefix != null) "$prefix.$name" else name
        }
//        is KtNamedDeclaration -> element.fqName TODO [beresnev] decide what to do with it
        is PsiQualifiedNamedElement -> element.qualifiedName
        else -> null
    }

/**
 * Copy-paste from [org.jetbrains.dokka.analysis.kotlin.symbols.utils.getLocation]
 * @return a string in the format `file://file.kt:<line>:<column>`,
 * or `null` if [psiElement] is not from a source file
 */
internal fun getLocation(psiElement: PsiElement): String? {
    val filePath = psiElement.containingFile?.virtualFile?.path ?: return null
    val offset = psiElement.textOffset
    val fileDocument = psiElement.containingFile?.fileDocument
    val lineNumber = fileDocument?.getLineNumber(offset)

    return if (lineNumber != null) {
        val column =  offset - fileDocument.getLineStartOffset(lineNumber)
        "file:///$filePath:${lineNumber + 1}:${column + 1}"
    } else
        "file:///$filePath"
}
