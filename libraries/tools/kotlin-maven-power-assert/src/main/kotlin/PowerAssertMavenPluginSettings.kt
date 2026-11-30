/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.maven.CompilerPluginSettings
import org.jetbrains.kotlin.maven.KotlinMavenPluginExtension
import org.jetbrains.kotlin.maven.PluginOption

class PowerAssertSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "power-assert"
        private const val FUNCTION_OPTION_NAME = "function"
    }

    /** Fully qualified names of the functions to transform, e.g. "kotlin.assert". */
    @JvmField
    var function: List<String>? = null

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> =
        function.orEmpty().map { PluginOption(TAG_NAME, extension.compilerPluginId, FUNCTION_OPTION_NAME, it) }
}
