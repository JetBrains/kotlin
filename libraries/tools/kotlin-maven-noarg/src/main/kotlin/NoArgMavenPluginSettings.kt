/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.maven.CompilerPluginSettings
import org.jetbrains.kotlin.maven.KotlinMavenPluginExtension
import org.jetbrains.kotlin.maven.PluginOption

class NoArgSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "no-arg"
        private const val ANNOTATION_OPTION_NAME = "annotation"
        private const val PRESET_OPTION_NAME = "preset"
        private const val INVOKE_INITIALIZERS_OPTION_NAME = "invokeInitializers"
    }

    /** Annotation qualified names that make the compiler generate a no-arg constructor. */
    @JvmField
    var annotation: List<String>? = null

    /** Preset name, e.g. "jpa". */
    @JvmField
    var preset: String? = null

    /** Whether to invoke instance initializers in the generated no-arg constructor. */
    @JvmField
    var invokeInitializers: Boolean? = null

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> = buildList {
        annotation.orEmpty().forEach {
            add(PluginOption(TAG_NAME, extension.compilerPluginId, ANNOTATION_OPTION_NAME, it))
        }
        preset?.let { add(PluginOption(TAG_NAME, extension.compilerPluginId, PRESET_OPTION_NAME, it)) }
        invokeInitializers?.let {
            add(PluginOption(TAG_NAME, extension.compilerPluginId, INVOKE_INITIALIZERS_OPTION_NAME, it.toString()))
        }
    }
}

class JpaSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "jpa"
        private const val ANNOTATION_OPTION_NAME = "annotation"
    }

    /** Additional annotation qualified names on top of the JPA preset. */
    @JvmField
    var annotation: List<String>? = null

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> =
        annotation.orEmpty().map { PluginOption(TAG_NAME, extension.compilerPluginId, ANNOTATION_OPTION_NAME, it) }
}
