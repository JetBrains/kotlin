/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.nodejs

import java.io.File

/**
 * The bin directory of npm bundled with the Node.js distribution in this directory.
 */
internal fun File.computeNodeLibBinDir(isWindows: Boolean) = if (isWindows) {
    resolve("node_modules/npm/bin")
} else {
    resolve("lib/node_modules/npm/bin")
}
