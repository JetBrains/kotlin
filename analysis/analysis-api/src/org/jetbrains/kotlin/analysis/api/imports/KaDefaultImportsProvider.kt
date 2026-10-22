/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.imports

import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.analysis.api.KaIdeApi
import org.jetbrains.kotlin.analysis.api.KaImplementationDetail
import org.jetbrains.kotlin.platform.TargetPlatform

/**
 * Provides a list of default imports for a specific [TargetPlatform].
 *
 * @since Kotlin 2.1.20 and IntelliJ IDEA 2025.1
 */
@KaIdeApi
@SubclassOptInRequired(KaImplementationDetail::class)
public interface KaDefaultImportsProvider {
    /**
     * @see org.jetbrains.kotlin.analysis.api.imports.getDefaultImports
     */
    public fun getDefaultImports(targetPlatform: TargetPlatform): KaDefaultImports

    @KaIdeApi
    public companion object {
        public fun getService(project: Project): KaDefaultImportsProvider =
            project.service()
    }
}

/**
 * Provides a list of default imports for a specific [TargetPlatform].
 *
 * This list may vary for each platform.
 * See the [documentation page](https://kotlinlang.org/docs/packages.html#default-imports) for details.
 *
 * Some declarations imported by default are excluded; see [KaDefaultImports.excludedFromDefaultImports].
 *
 * @since Kotlin 2.1.20 and IntelliJ IDEA 2025.1
 */
@KaIdeApi
public fun TargetPlatform.getDefaultImports(project: Project): KaDefaultImports =
    KaDefaultImportsProvider.getService(project).getDefaultImports(this)
