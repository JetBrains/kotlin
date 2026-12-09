/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.syntax

import org.jetbrains.kotlin.KtSourceElement

context(syntax: SyntaxService<*>)
fun KtSourceElement.getChild(type: SyntaxId, index: Int = 0, depth: Int = -1, reverse: Boolean = false): KtSourceElement? =
    getChildMatching(index, depth, reverse) { it == type }

context(syntax: SyntaxService<*>)
fun KtSourceElement.getChild(types: SyntaxIdSet, index: Int = 0, depth: Int = -1, reverse: Boolean = false): KtSourceElement? =
    getChildMatching(index, depth, reverse) { it in types }

context(syntax: SyntaxService<*>)
private fun KtSourceElement.getChildMatching(
    index: Int,
    depth: Int,
    reverse: Boolean,
    isTargetType: SyntaxIdPredicate,
): KtSourceElement? {
    var idx = index
    var result: KtSourceElement? = null

    with(syntax) {
        forEachChildMatching(depth, reverse, isTargetType) {
            if (idx-- == 0) {
                result = it
                false
            } else {
                true
            }
        }
    }

    return result
}

/**
 * Iterates recursively over all children up to the given [depth] or indefinitely if [depth] is -1.
 * [processChild] is invoked for each child having a type in the [types] set.
 */
context(syntax: SyntaxService<*>)
fun KtSourceElement.forEachChildOfType(
    types: SyntaxIdSet,
    depth: Int,
    reverse: Boolean = false,
    processChild: (KtSourceElement) -> Unit,
) {
    with(syntax) {
        forEachChildMatching(depth, reverse, isTargetType = { it in types }) {
            processChild(it)
            true
        }
    }
}
