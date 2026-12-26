/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.pipeline

import com.intellij.openapi.Disposable
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.VfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.toVfsBasedProjectEnvironment
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.compiler.plugin.tryApplyPluginConfigurationUpdates
import org.jetbrains.kotlin.config.CompilerConfiguration

/**
 * The project environment of a frontend which reads no classpath through the project: created on the first request, or at once if
 * the parser or a plugin needs it. With the KMP parse tree kind the plugin configuration updates are applied first, since they
 * may change the parse tree kind.
 */
fun CompilerConfiguration.lazyFrontendProjectEnvironment(rootDisposable: Disposable): Lazy<VfsBasedProjectEnvironment> {
    @OptIn(CoreEnvironmentDeprecation::class)
    val environment = lazy(LazyThreadSafetyMode.NONE) {
        KotlinCoreEnvironment.create(rootDisposable, this).toVfsBasedProjectEnvironment()
    }
    val pluginsNeedProject = parseTreeKind.isKmp && !tryApplyPluginConfigurationUpdates(rootDisposable)
    // the light-tree and PSI parsers need the project
    if (pluginsNeedProject || !parseTreeKind.isKmp) {
        environment.value
    }
    return environment
}
