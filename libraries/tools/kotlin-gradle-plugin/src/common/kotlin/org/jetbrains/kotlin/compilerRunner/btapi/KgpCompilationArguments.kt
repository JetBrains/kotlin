/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.compilerRunner.btapi

import java.io.Serializable

/**
 * Typed input of a compilation via the Build Tools API, passed into Gradle workers.
 */
internal interface KgpCompilationArguments : Serializable
