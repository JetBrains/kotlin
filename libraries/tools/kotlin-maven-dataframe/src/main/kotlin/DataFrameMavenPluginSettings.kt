/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.maven.CompilerPluginSettings
import org.jetbrains.kotlin.maven.KotlinMavenPluginExtension
import org.jetbrains.kotlin.maven.PluginOption

class DataFrameSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "kotlin-dataframe"
        private const val DISABLE_TOP_LEVEL_EXTENSION_PROPERTIES_OPTION_NAME = "disableTopLevelExtensionProperties"
        private const val SCHEMAS_PATH_OPTION_NAME = "schemasPath"
    }

    /** Whether to disable generation of extension properties for @DataSchema-annotated declarations. */
    @JvmField
    var disableTopLevelExtensionProperties: Boolean? = null

    /** Path to a directory with dataframe schema JSON files. */
    @JvmField
    var schemasPath: String? = null

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> = buildList {
        disableTopLevelExtensionProperties?.let {
            add(PluginOption(TAG_NAME, extension.compilerPluginId, DISABLE_TOP_LEVEL_EXTENSION_PROPERTIES_OPTION_NAME, it.toString()))
        }
        schemasPath?.let { add(PluginOption(TAG_NAME, extension.compilerPluginId, SCHEMAS_PATH_OPTION_NAME, it)) }
    }
}
