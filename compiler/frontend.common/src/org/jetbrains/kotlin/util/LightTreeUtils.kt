/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import com.intellij.lang.LighterASTNode
import com.intellij.openapi.util.Ref
import com.intellij.util.diff.FlyweightCapableTreeStructure

/**
 * Returns the children of the node. The result is a view over the array filled by the [tree], so the children are not copied.
 */
fun LighterASTNode.getChildren(tree: FlyweightCapableTreeStructure<LighterASTNode>): List<LighterASTNode> {
    val children = Ref<Array<LighterASTNode?>>()
    val count = tree.getChildren(this, children)
    if (count <= 0) return emptyList()
    // The first `count` elements of the array are not null, the rest is unused
    @Suppress("UNCHECKED_CAST")
    return (children.get().asList() as List<LighterASTNode>).subList(0, count)
}

fun LighterASTNode.getSingleChildOrNull(tree: FlyweightCapableTreeStructure<LighterASTNode>): LighterASTNode? {
    val children = Ref<Array<LighterASTNode?>>(arrayOf(null))
    val count = tree.getChildren(this, children)
    return if (count == 1) children.get()[0] else null
}

fun LighterASTNode.getPreviousSibling(tree: FlyweightCapableTreeStructure<LighterASTNode>): LighterASTNode? {
    val parent = tree.getParent(this) ?: return null
    val children = parent.getChildren(tree)
    val index = children.indexOf(this)
    return children.elementAtOrNull(index - 1)
}