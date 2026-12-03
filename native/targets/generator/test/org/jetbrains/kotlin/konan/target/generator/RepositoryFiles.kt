/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target.generator

import java.nio.file.Path
import kotlin.io.path.Path

/**
 * A file of the repository, whose path the Gradle test task passes in the system [property].
 */
internal fun repositoryFile(property: String): Path =
    Path(System.getProperty(property) ?: error("System property '$property' is not set. Run the test with Gradle."))
