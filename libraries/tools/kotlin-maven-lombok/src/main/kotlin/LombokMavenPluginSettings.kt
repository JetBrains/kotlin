/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.maven.CompilerPluginSettings
import org.jetbrains.kotlin.maven.KotlinMavenPluginExtension
import org.jetbrains.kotlin.maven.PluginOption

class LombokSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "lombok"
        private const val CONFIG_OPTION_NAME = "config"
    }

    /** Path to the lombok.config file. */
    @JvmField
    var config: String? = null

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> =
        config?.let { listOf(PluginOption(TAG_NAME, extension.compilerPluginId, CONFIG_OPTION_NAME, it)) }.orEmpty()
}
