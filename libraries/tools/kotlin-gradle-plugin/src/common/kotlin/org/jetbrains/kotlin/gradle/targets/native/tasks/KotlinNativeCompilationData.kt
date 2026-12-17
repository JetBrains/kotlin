/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.native.tasks

import org.gradle.api.file.FileCollection
import org.jetbrains.kotlin.gradle.tasks.CompilerPluginOptions

internal class CompilerPluginData(
    val files: FileCollection,
    val options: CompilerPluginOptions,
)

internal class SharedCompilationData(
    val refinesPaths: FileCollection,
)
