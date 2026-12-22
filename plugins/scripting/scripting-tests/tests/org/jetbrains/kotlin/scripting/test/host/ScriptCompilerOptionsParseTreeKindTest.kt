/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.test.host

import org.jetbrains.kotlin.cli.DEFAULT_PARSE_TREE_KIND
import org.jetbrains.kotlin.cli.FrontendConfigurationKeys
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.setupCommonArguments
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.updateWithCompilerOptions
import org.jetbrains.kotlin.syntax.KmpParseTreeKind
import org.jetbrains.kotlin.syntax.LightTreeParseTreeKind
import org.jetbrains.kotlin.syntax.PsiParseTreeKind
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class ScriptCompilerOptionsParseTreeKindTest {
    @Test
    fun defaultArgumentsSelectTheDefaultParseTreeKind() {
        // PSI is never selected by the arguments, so the check cannot pass just because the initial kind is retained.
        val configuration = CompilerConfiguration.create(parseTreeKind = PsiParseTreeKind)
        configuration.setupCommonArguments(K2JVMCompilerArguments())
        assertSame(DEFAULT_PARSE_TREE_KIND, configuration.get(FrontendConfigurationKeys.PARSE_TREE_KIND))
    }

    @Test
    fun unrelatedOptionsKeepTheHostParseTreeKind() {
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

    @Test
    fun disabledKmpParserOptionSelectsTheLightTreeParseTreeKind() {
        val configuration = CompilerConfiguration.create(parseTreeKind = KmpParseTreeKind)
        configuration.updateWithCompilerOptions(listOf("-Xuse-kmp-parser=false"))
        assertSame(LightTreeParseTreeKind, configuration.get(FrontendConfigurationKeys.PARSE_TREE_KIND))
    }
}
