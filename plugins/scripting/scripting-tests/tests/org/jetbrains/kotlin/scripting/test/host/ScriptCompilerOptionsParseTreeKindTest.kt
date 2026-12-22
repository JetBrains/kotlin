/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.host

import org.jetbrains.kotlin.cli.FrontendConfigurationKeys
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.updateWithCompilerOptions
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/**
 * Pins that script compiler options keep the parse tree kind of the hosting compilation unless they ask for the KMP parser.
 */
class ScriptCompilerOptionsParseTreeKindTest {
    @Test
    fun unrelatedOptionsKeepTheHostParseTreeKind() {
        // the option parsing resets the kind to light tree, so a KMP or PSI host shows whether the host kind is restored
        for (hostKind in listOf(KmpParseTreeKind, PsiParseTreeKind)) {
            val configuration = CompilerConfiguration.create(parseTreeKind = hostKind)
            configuration.updateWithCompilerOptions(listOf("-nowarn"))
            assertSame(hostKind, configuration.get(FrontendConfigurationKeys.PARSE_TREE_KIND))
        }
    }

    @Test
    fun kmpParserOptionSelectsTheKmpParseTreeKind() {
        val configuration = CompilerConfiguration.create(parseTreeKind = LightTreeParseTreeKind)
        configuration.updateWithCompilerOptions(listOf("-Xuse-kmp-parser"))
        assertSame(KmpParseTreeKind, configuration.get(FrontendConfigurationKeys.PARSE_TREE_KIND))
    }
}
