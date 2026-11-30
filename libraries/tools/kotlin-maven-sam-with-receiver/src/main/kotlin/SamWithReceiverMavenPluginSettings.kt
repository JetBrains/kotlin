/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.maven.CompilerPluginSettings
import org.jetbrains.kotlin.maven.KotlinMavenPluginExtension
import org.jetbrains.kotlin.maven.PluginOption

class SamWithReceiverSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "sam-with-receiver"
        private const val ANNOTATION_OPTION_NAME = "annotation"
        private const val PRESET_OPTION_NAME = "preset"
    }

    /** Annotation qualified names that enable the SAM-with-receiver conversion. */
    @JvmField
    var annotation: List<String>? = null

    /** Preset name. */
    @JvmField
    var preset: String? = null

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> = buildList {
        annotation.orEmpty().forEach {
            add(PluginOption(TAG_NAME, extension.compilerPluginId, ANNOTATION_OPTION_NAME, it))
        }
        preset?.let { add(PluginOption(TAG_NAME, extension.compilerPluginId, PRESET_OPTION_NAME, it)) }
    }
}
