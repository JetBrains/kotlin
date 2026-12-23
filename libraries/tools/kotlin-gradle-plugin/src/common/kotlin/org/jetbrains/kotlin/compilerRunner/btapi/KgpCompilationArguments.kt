/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi

import org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments
import org.jetbrains.kotlin.gradle.InternalKotlinGradlePluginApi
import java.io.Serializable

/**
 * Typed input of a compilation via the Build Tools API, passed into Gradle workers.
 */
@InternalKotlinGradlePluginApi
interface KgpCompilationArguments : Serializable {
    /**
     * Converts these arguments to the compiler CLI arguments, e.g. for the IDE import, build reports and statistics.
     */
    @InternalKotlinGradlePluginApi
    fun toCompilerArguments(): CommonToolArguments
}
