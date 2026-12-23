/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.projectStructure.builder

import com.intellij.core.CoreApplicationEnvironment
import com.intellij.openapi.project.Project
import org.jetbrains.kotlin.analysis.api.fir.utils.LibraryUtils
import org.jetbrains.kotlin.analysis.api.projectStructure.KaLibraryModule
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneWorkaroundApi
import org.jetbrains.kotlin.analysis.project.structure.builder.KtSdkModuleBuilder
import java.nio.file.Path

internal class KtSdkModuleBuilderImpl(
    private val coreApplicationEnvironment: CoreApplicationEnvironment,
    private val project: Project,
) : KtSdkModuleBuilder() {

    override fun addBinaryRootsFromJdkHome(jdkHome: Path, isJre: Boolean) {
        val jdkRoots = LibraryUtils.findClassesFromJdkHome(jdkHome, isJre)
        addBinaryRoots(jdkRoots)
    }

    @OptIn(StandaloneWorkaroundApi::class)
    override fun build(): KaLibraryModule = buildLibraryModule(
        directRegularDependencies,
        directDependsOnDependencies,
        directFriendDependencies,
        getBinaryRoots(),
        getBinaryVirtualFiles(),
        contentScope,
        libraryScopeConstructionMode,
        platform,
        libraryName,
        isSdk = true,
        coreApplicationEnvironment,
        project,
        librarySourcesProvider = { librarySources },
    )
}
