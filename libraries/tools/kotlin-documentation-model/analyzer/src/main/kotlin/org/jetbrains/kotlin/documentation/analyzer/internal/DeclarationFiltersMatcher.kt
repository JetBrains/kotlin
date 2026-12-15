/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer.internal

internal class DeclarationsMatcher(
    declarationPatterns: Set<String>,
    annotationPatterns: Set<String>,
) {
    private val declarationPatterns = PatternMatcher(declarationPatterns)
    private val annotationPatterns = PatternMatcher(annotationPatterns)

    val isEmpty: Boolean get() = declarationPatterns.isEmpty && annotationPatterns.isEmpty
    val isNotEmpty: Boolean get() = !isEmpty

    fun matches(declarationName: String, annotationNames: Set<String>, ifEmpty: Boolean = false): Boolean =
        when {
            isEmpty -> ifEmpty
            declarationPatterns.isNotEmpty && declarationPatterns.matchesAny(setOf(declarationName)) -> true
            annotationPatterns.isNotEmpty && annotationPatterns.matchesAny(annotationNames) -> true
            else -> false
        }
}

internal class PatternMatcher(patterns: Set<String>) {
    val exact: Set<String> = patterns.filterTo(mutableSetOf()) { it.none(WILDCARD_CHARS::contains) }
    val patterns: List<Regex> = patterns.filter { it.any(WILDCARD_CHARS::contains) }.map { it.wildcardsToRegex() }

    val isEmpty: Boolean = exact.isEmpty() && patterns.isEmpty()
    val isNotEmpty: Boolean = !isEmpty

    private companion object {
        val WILDCARD_CHARS = charArrayOf('*', '?')
    }

    fun matchesAny(names: Set<String>): Boolean = when {
        isEmpty -> false
        exact.isNotEmpty() && names.any(exact::contains) -> true
        else -> patterns.any { pattern -> names.any(pattern::matches) }
    }
}

private fun String.wildcardsToRegex(): Regex =
    split("**").joinToString(".*") { segment ->
        segment.split("*").joinToString("[^.]*") { part ->
            part.split("?").joinToString(".") { Regex.escape(it) }
        }
    }.toRegex()
