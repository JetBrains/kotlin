/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UnstableApiUsage")

package org.jetbrains.kotlin.java.direct.util

import com.intellij.java.syntax.JavaSyntaxDefinition
import com.intellij.java.syntax.element.JavaDocSyntaxElementType
import com.intellij.java.syntax.element.JavaSyntaxElementType
import com.intellij.java.syntax.element.JavaSyntaxTokenType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import org.jetbrains.kotlin.java.direct.model.JavaTypeParameterOverAst
import org.jetbrains.kotlin.java.direct.resolution.JavaResolutionContext
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.load.java.decodeJavaSourceText
import org.jetbrains.kotlin.load.java.structure.JavaTypeParameter
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes

/**
 * Returns `true` if [node] has a `DOC_COMMENT` child containing the `@deprecated` javadoc tag.
 * The KMP parser attaches the doc comment as a direct child of the declaration node.
 *
 * Shared by every [org.jetbrains.kotlin.load.java.structure.JavaAnnotationOwner] that implements
 * `isDeprecatedInJavaDoc` over the AST — classes, members, value parameters. Packages
 * ([org.jetbrains.kotlin.java.direct.model.JavaPackageOverAst]) return `false` unconditionally and don't use this helper.
 */
internal fun isDeprecatedInJavaDoc(tree: LightSyntaxTree, node: LightNode): Boolean =
    tree.findChildByType(node, JavaDocSyntaxElementType.DOC_COMMENT)?.let {
        tree.getText(it).toString().contains("@deprecated", ignoreCase = true)
    } == true

internal fun computeTypeParameters(
    node: LightNode,
    tree: LightSyntaxTree,
    resolutionContext: JavaResolutionContext,
): List<JavaTypeParameter> {
    val typeParamNodes = tree.findChildByType(node, JavaSyntaxElementType.TYPE_PARAMETER_LIST)
        ?.let { tree.getChildrenByType(it, JavaSyntaxElementType.TYPE_PARAMETER) }
        ?: return emptyList()

    // Create type parameter instances first
    val typeParams = typeParamNodes.map { JavaTypeParameterOverAst(it, tree, resolutionContext) }

    // Create a resolution context with ALL type parameters in scope.
    // This is needed for resolving bounds like `<E, S extends List<E>>`.
    val contextWithTypeParams = resolutionContext.withTypeParameters(typeParams)

    // Update each type parameter to use the enriched context for bounds resolution
    typeParams.forEach { it.updateResolutionContext(contextWithTypeParams) }

    return typeParams
}

/**
 * Finds a top-level class node by name in the compilation unit root.
 */
fun findTopLevelClassNode(tree: LightSyntaxTree, root: LightNode, name: Name): LightNode? {
    for (child in tree.getChildren(root)) {
        if (tree.getType(child) == JavaSyntaxElementType.CLASS) {
            val idNode = tree.findChildByType(child, JavaSyntaxTokenType.IDENTIFIER) ?: continue
            if (tree.textEquals(idNode, name.asString())) return child
        }
    }
    return null
}

internal fun readJavaSourceFileText(file: Path): String? = runIf(file.isRegularFile()) {
    decodeJavaSourceText(file.readBytes())
}

/** The dotted name [reference] spells: its segments joined by dots, without the whitespace or comments between them. */
internal fun LightSyntaxTree.nameOf(reference: LightNode): String =
    buildList { collectNameSegments(reference, this) }.joinToString(".")

private fun LightSyntaxTree.collectNameSegments(node: LightNode, segments: MutableList<String>) {
    for (child in getChildren(node)) {
        if (isComposite(child)) {
            collectNameSegments(child, segments)
            continue
        }
        when (getType(child)) {
            JavaSyntaxTokenType.DOT, SyntaxTokenTypes.WHITE_SPACE, in JavaSyntaxDefinition.comments -> Unit
            else -> segments += getText(child).toString()
        }
    }
}
