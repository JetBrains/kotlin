/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jklib.config

import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey

object JKlibConfigurationKeys {
    val JKLIB_OUTPUT_DESTINATION = CompilerConfigurationKey.create<String>("jklib output destination")
    val KLIB_PATHS = CompilerConfigurationKey.create<List<String>>("KLIB_PATHS")
    val JKLIB_MANIFEST_PROPERTIES =
        CompilerConfigurationKey.create<Map<String, String>>("jklib custom manifest properties")
    val JKLIB_NOPACK = CompilerConfigurationKey.create<Boolean>("jklib nopack")
}

var CompilerConfiguration.jklibOutputDestination: String?
    get() = get(JKlibConfigurationKeys.JKLIB_OUTPUT_DESTINATION)
    set(value) {
        putIfNotNull(JKlibConfigurationKeys.JKLIB_OUTPUT_DESTINATION, value)
    }

var CompilerConfiguration.klibPaths: List<String>
    get() = getList(JKlibConfigurationKeys.KLIB_PATHS)
    set(value) {
        put(JKlibConfigurationKeys.KLIB_PATHS, value)
    }

var CompilerConfiguration.jklibManifestProperties: Map<String, String>?
    get() = get(JKlibConfigurationKeys.JKLIB_MANIFEST_PROPERTIES)
    set(value) {
        putIfNotNull(JKlibConfigurationKeys.JKLIB_MANIFEST_PROPERTIES, value)
    }

var CompilerConfiguration.jklibNopack: Boolean
    get() = getBoolean(JKlibConfigurationKeys.JKLIB_NOPACK)
    set(value) {
        put(JKlibConfigurationKeys.JKLIB_NOPACK, value)
    }

