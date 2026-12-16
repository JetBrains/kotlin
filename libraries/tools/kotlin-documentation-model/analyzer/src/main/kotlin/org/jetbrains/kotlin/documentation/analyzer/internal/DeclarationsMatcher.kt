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

    val isEmpty: Boolean = this.declarationPatterns.isEmpty && this.annotationPatterns.isEmpty

    fun matchesDeclaration(declarationName: String): Boolean = declarationPatterns.matches(declarationName)

    fun matchesAnnotations(annotationNames: Sequence<String>): Boolean = annotationPatterns.matchesAny(annotationNames)
}

private class PatternMatcher(patterns: Set<String>) {
    private val exact: Set<String> = patterns.filterTo(mutableSetOf()) { it.none(WILDCARD_CHARS::contains) }
    private val regexes: List<Regex> = patterns.filter { it.any(WILDCARD_CHARS::contains) }.map { it.wildcardsToRegex() }

    val isEmpty: Boolean = exact.isEmpty() && regexes.isEmpty()

    fun matches(name: String): Boolean = name in exact || regexes.any { it.matches(name) }

    fun matchesAny(names: Sequence<String>): Boolean = !isEmpty && names.any(::matches)

    private companion object {
        val WILDCARD_CHARS = charArrayOf('*', '?')
    }
}

private fun String.wildcardsToRegex(): Regex =
    split("**").joinToString(".*") { segment ->
        segment.split("*").joinToString("[^.]*") { part ->
            part.split("?").joinToString(".") { Regex.escape(it) }
        }
    }.toRegex()
