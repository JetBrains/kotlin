/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UnstableApiUsage")

package org.jetbrains.kotlin.load.java

import com.intellij.java.syntax.JavaSyntaxDefinition
import com.intellij.java.syntax.element.JavaSyntaxTokenType
import com.intellij.java.syntax.parser.JavaKeywords
import com.intellij.platform.syntax.SyntaxElementType
import com.intellij.platform.syntax.element.SyntaxTokenTypes
import com.intellij.platform.syntax.syntaxElementTypeSetOf
import com.intellij.pom.java.LanguageLevel

class JavaSourceFileInfo(
    val packageName: String?,
    val topLevelClassNames: Set<String>,
)

/**
 * A leading UTF-8 byte order mark is skipped, as in VFS-based PSI Java view.
 */
fun decodeJavaSourceText(bytes: ByteArray): String = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")

private val TOP_LEVEL_TYPE_KEYWORDS = syntaxElementTypeSetOf(
    JavaSyntaxTokenType.CLASS_KEYWORD, JavaSyntaxTokenType.INTERFACE_KEYWORD, JavaSyntaxTokenType.ENUM_KEYWORD
)

/**
 * Reads package and top-level type names via Java lexer, without a parse.
 * For PSI error-tolerant parity, tolerates a missing package `;` and unmatched closing braces/parentheses.
 */
fun readJavaSourceFileInfo(content: CharSequence): JavaSourceFileInfo {
    val lexer = JavaSyntaxDefinition.createLexer(LanguageLevel.JDK_X).apply { start(content) }

    var braceBalance = 0
    var parenthesisBalance = 0

    fun at(type: SyntaxElementType): Boolean = lexer.getTokenType() == type
    fun end(): Boolean = lexer.getTokenType() == null

    fun advance() {
        // Balances limited to be non-negative: to tolerate extra closing brackets while still being able to extract subsequent class names.
        when (lexer.getTokenType()) {
            JavaSyntaxTokenType.LBRACE -> braceBalance++
            JavaSyntaxTokenType.RBRACE -> if (braceBalance > 0) braceBalance--
            JavaSyntaxTokenType.LPARENTH -> parenthesisBalance++
            JavaSyntaxTokenType.RPARENTH -> if (parenthesisBalance > 0) parenthesisBalance--
        }
        lexer.advance()
    }

    // "record" is a soft keyword (IDENTIFIER); treat as a type only at top level.
    fun atRecord(): Boolean = at(JavaSyntaxTokenType.IDENTIFIER) && lexer.getTokenText() == JavaKeywords.RECORD

    fun atTypeDeclaration(): Boolean =
        braceBalance == 0 && parenthesisBalance == 0 && (lexer.getTokenType() in TOP_LEVEL_TYPE_KEYWORDS || atRecord())

    while (!end() && !at(JavaSyntaxTokenType.PACKAGE_KEYWORD) && !atTypeDeclaration()) {
        advance()
    }

    var packageName: String? = null
    if (at(JavaSyntaxTokenType.PACKAGE_KEYWORD)) {
        val segments = mutableListOf<String>()
        advance()
        loop@ while (!end() && !at(JavaSyntaxTokenType.SEMICOLON)) {
            when (lexer.getTokenType()) {
                JavaSyntaxTokenType.IDENTIFIER -> segments.add(lexer.getTokenText())
                JavaSyntaxTokenType.DOT, SyntaxTokenTypes.WHITE_SPACE, in JavaSyntaxDefinition.comments -> Unit
                else -> break@loop
            }
            advance()
        }
        packageName = segments.takeIf { it.isNotEmpty() }?.joinToString(".")
    }

    val classNames = linkedSetOf<String>()
    while (true) {
        while (!end() && !atTypeDeclaration()) advance()
        if (end()) break
        advance()
        while (!end() && !at(JavaSyntaxTokenType.IDENTIFIER)) advance()
        if (end()) break
        classNames.add(lexer.getTokenText())
    }

    return JavaSourceFileInfo(packageName, classNames)
}
