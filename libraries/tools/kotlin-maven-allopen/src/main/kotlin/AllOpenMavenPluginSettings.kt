/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.maven.CompilerPluginSettings
import org.jetbrains.kotlin.maven.KotlinMavenPluginExtension
import org.jetbrains.kotlin.maven.PluginOption

class AllOpenSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "all-open"
        private const val ANNOTATION_OPTION_NAME = "annotation"
        private const val PRESET_OPTION_NAME = "preset"
    }

    /** Annotation qualified names that make the annotated class open. */
    @JvmField
    var annotation: List<String>? = null

    /** Preset name, e.g. "spring". */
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

class SpringSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "spring"
        private const val ANNOTATION_OPTION_NAME = "annotation"
    }

    /** Additional annotation qualified names on top of the Spring preset. */
    @JvmField
    var annotation: List<String>? = null

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> =
        annotation.orEmpty().map { PluginOption(TAG_NAME, extension.compilerPluginId, ANNOTATION_OPTION_NAME, it) }
}
