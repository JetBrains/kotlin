/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.extensions

/**
 * Provides file name extensions, besides `kt` and `kts`, of the files that the CLI collects as Kotlin sources from the
 * source roots, e.g. the extensions of custom script definitions.
 *
 * An extension is spelled without the leading dot, e.g. `foo` for `script.foo`, and is matched against the part of the file
 * name after its last dot.
 */
interface KotlinSourceFileExtensionsProvider {
    companion object : ExtensionPointDescriptor<KotlinSourceFileExtensionsProvider>(
        "org.jetbrains.kotlin.kotlinSourceFileExtensionsProvider",
        KotlinSourceFileExtensionsProvider::class.java
    )

    fun getKotlinSourceFileExtensions(): Collection<String>
}
