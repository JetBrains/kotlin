/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:JvmName("KotlinParsingDiagnostics")

package org.jetbrains.kotlin.parsing

import com.intellij.lang.Language
import com.intellij.lang.PsiBuilder
import com.intellij.psi.ParsingDiagnostics
import org.jetbrains.kotlin.psi.KtImplementationDetail

/**
 * Runs [parse] on [builder] and reports the parse of [language] with its time to [ParsingDiagnostics].
 */
@KtImplementationDetail
@Suppress("UnstableApiUsage")
inline fun <T> parseAndReport(builder: PsiBuilder, language: Language, parse: (PsiBuilder) -> T): T {
    val startTime = System.nanoTime()
    val result = parse(builder)
    ParsingDiagnostics.registerParse(builder, language, System.nanoTime() - startTime)
    return result
}
