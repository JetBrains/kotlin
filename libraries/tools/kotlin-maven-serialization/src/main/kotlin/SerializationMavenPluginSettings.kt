/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test

import org.jetbrains.kotlin.maven.CompilerPluginSettings
import org.jetbrains.kotlin.maven.KotlinMavenPluginExtension
import org.jetbrains.kotlin.maven.PluginOption

class SerializationSettings : CompilerPluginSettings() {
    companion object {
        const val TAG_NAME = "kotlinx-serialization"
    }

    // kotlinx-serialization has no options; the presence of the tag enables the extension

    override fun getTagName(): String = TAG_NAME

    override fun toPluginOptions(extension: KotlinMavenPluginExtension): List<PluginOption> = emptyList()
}
