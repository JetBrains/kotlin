/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import org.jetbrains.kotlin.psi.KtCallableDeclaration
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtSecondaryConstructor
import org.jetbrains.kotlin.psi.KtTypeAlias
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject

/**
 * The identity of a declaration in a changelog: its signature and the fully qualified name of its container, a package or a class.
 * The signature is written as in Kotlin, without parameter names, type parameters, and context parameters:
 *
 * - `KaClassSymbol` in `org.jetbrains.kotlin.analysis.api.symbols`: a class, object, or type alias is a bare name;
 *   so is an enum entry, like `ANNOTATION_CLASS` in `org.jetbrains.kotlin.analysis.api.symbols.KaClassKind`,
 *   although the Analysis API counts it among the variable-like callables: it has no signature of its own;
 * - `classKind: KaClassKind` in `org.jetbrains.kotlin.analysis.api.symbols.KaClassSymbol`: a property, with its type;
 * - `analyze(KtElement, KaSession.() -> R): R` in `org.jetbrains.kotlin.analysis.api`: a function, with its parameter and return types;
 *   `KtElement.collectCallCandidates(): List<KaCallCandidateInfo>` in `org.jetbrains.kotlin.analysis.api.components.KaResolver`
 *   is an extension declared in `KaResolver`;
 *   a secondary constructor is `constructor(...)` with its parameter types.
 *
 * The order puts the functions, properties, and constructors of a container before its classes, objects, and enum entries,
 * each of which is followed by the declarations inside it: a class-like declaration sorts as the first one of the declarations inside it.
 */
internal data class DeclarationId(val signature: String, val container: String) : Comparable<DeclarationId> {
    /**
     * A bare name, unlike a function or a property: a class, object, or type alias, which can contain declarations, or an enum
     * entry, which cannot, although it is written the same way.
     */
    val isClassLike: Boolean get() = '(' !in signature && ':' !in signature

    /** Whether the declaration is a member of [classLike] or of a class nested in it. */
    fun isInside(classLike: DeclarationId): Boolean {
        if (!classLike.isClassLike) return false
        val fqName = "${classLike.container}.${classLike.signature}"
        return container == fqName || container.startsWith("$fqName.")
    }

    /** The path of the container, and of the declaration itself when it is class-like. */
    private val sortPath: List<String>
        get() = if (isClassLike) container.split('.') + signature else container.split('.')

    override fun compareTo(other: DeclarationId): Int {
        val path = sortPath
        val otherPath = other.sortPath
        for (index in 0 until minOf(path.size, otherPath.size)) {
            val difference = path[index].compareTo(otherPath[index])
            if (difference != 0) return difference
        }
        if (path.size != otherPath.size) return path.size.compareTo(otherPath.size)
        return (if (isClassLike) "" else signature).compareTo(if (other.isClassLike) "" else other.signature)
    }

    override fun toString(): String = "`$signature` in `$container`"

    companion object {
        /** The identity the changelogs record for the declaration: its signature in its container. */
        fun of(declaration: KtDeclaration): DeclarationId =
            DeclarationId(signature = declaration.renderSignature(), container = declaration.containerFqName())
    }
}

private val WHITESPACE_REGEX = Regex("\\s+")

/**
 * The container under which the changelogs record the declaration:
 * the package of a top-level declaration, the class or object otherwise.
 */
private fun KtDeclaration.containerFqName(): String =
    containingClassOrObject?.fqName?.asString() ?: containingKtFile.packageFqName.asString()

/**
 * The signature the changelogs record for the declaration, as in Kotlin, with the types as written:
 * `name(ParamTypes): ReturnType` for functions, `name: Type` for properties, `Receiver.` in front of extensions,
 * `constructor(ParamTypes)` for secondary constructors, and the name alone for classes, objects, enum entries, and type aliases.
 * Parameter names, type parameters, and context parameters are not a part of it.
 */
private fun KtDeclaration.renderSignature(): String = when (this) {
    is KtSecondaryConstructor -> "constructor" + renderParameterTypes()
    is KtNamedFunction -> renderReceiver() + name + renderParameterTypes() + ": " + renderReturnType()
    is KtProperty -> renderReceiver() + name + renderType()
    is KtParameter -> name + renderType()
    is KtClassOrObject, is KtTypeAlias -> (this as KtNamedDeclaration).name.orEmpty()
    else -> error("Unsupported declaration ${this::class.simpleName}")
}

private fun KtCallableDeclaration.renderReceiver(): String =
    receiverTypeReference?.text?.collapseWhitespace()?.let { "$it." }.orEmpty()

private fun KtCallableDeclaration.renderParameterTypes(): String =
    valueParameters.joinToString(separator = ", ", prefix = "(", postfix = ")") { parameter ->
        (if (parameter.isVarArg) "vararg " else "") + parameter.typeReference?.text?.collapseWhitespace().orEmpty()
    }

private fun KtCallableDeclaration.renderType(): String = typeReference?.text?.collapseWhitespace()?.let { ": $it" }.orEmpty()

private fun KtNamedFunction.renderReturnType(): String = typeReference?.text?.collapseWhitespace() ?: "Unit"

private fun String.collapseWhitespace(): String = replace(WHITESPACE_REGEX, " ")
