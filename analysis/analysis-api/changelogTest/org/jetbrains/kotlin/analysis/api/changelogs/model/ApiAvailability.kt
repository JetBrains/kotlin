/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import com.intellij.openapi.util.Version

/** The releases a declaration is available since: the content of a `@since` tag. */
internal data class ApiAvailability(val kotlin: Version, val intellij: Version) {
    fun versionOf(product: Product): Version = when (product) {
        Product.KOTLIN -> kotlin
        Product.INTELLIJ_IDEA -> intellij
    }

    override fun toString(): String = "Kotlin ${kotlin.toCompactString()} and IntelliJ IDEA ${intellij.toCompactString()}"
}
