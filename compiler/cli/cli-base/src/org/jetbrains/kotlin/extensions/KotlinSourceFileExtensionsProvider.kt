/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.extensions

/**
 * Provides file name extensions, besides `kt` and `kts`, of the files that the CLI collects as Kotlin sources from the
 * source roots, e.g. the extensions of custom script definitions.
 *
 * Used by the source collection of the tree-based parse kinds instead of the file types that
 * [CompilerConfigurationExtension.updateFileRegistry] registers in the application.
 * A file is a Kotlin source when its last extension is one of the provided ones.
 */
interface KotlinSourceFileExtensionsProvider {
    companion object : ExtensionPointDescriptor<KotlinSourceFileExtensionsProvider>(
        "org.jetbrains.kotlin.kotlinSourceFileExtensionsProvider",
        KotlinSourceFileExtensionsProvider::class.java
    )

    fun getKotlinSourceFileExtensions(): Collection<String>
}
