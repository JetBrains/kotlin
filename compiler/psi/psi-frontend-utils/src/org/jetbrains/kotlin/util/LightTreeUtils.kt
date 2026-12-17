/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import com.intellij.lang.LighterASTNode
import com.intellij.openapi.util.Ref
import com.intellij.util.diff.FlyweightCapableTreeStructure

/** Returns the children of the node in the [tree], or an empty list if there are none. */
fun LighterASTNode.getChildren(tree: FlyweightCapableTreeStructure<LighterASTNode>): List<LighterASTNode> {
    val children = Ref<Array<LighterASTNode?>>()
    val count = tree.getChildren(this, children)
    if (count <= 0) return emptyList()
    // The array may have unused `null` elements after the first `count` ones.
    // `subList` cuts them off without copying the children, unlike `take`.
    @Suppress("UNCHECKED_CAST")
    return (children.get().asList() as List<LighterASTNode>).subList(0, count)
}

/**
 * Returns the sibling that precedes the node in the [tree],
 * or `null` if the node is the first child of its parent or the root.
 */
fun LighterASTNode.getPreviousSibling(tree: FlyweightCapableTreeStructure<LighterASTNode>): LighterASTNode? {
    val parent = tree.getParent(this) ?: return null
    val children = parent.getChildren(tree)
    val index = children.indexOf(this)
    return children.elementAtOrNull(index - 1)
}
