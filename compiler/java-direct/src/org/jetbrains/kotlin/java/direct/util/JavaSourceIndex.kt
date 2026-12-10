/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.java.direct.util

import org.jetbrains.kotlin.load.java.JavaSourceFileInfo
import org.jetbrains.kotlin.load.java.readJavaSourceFileInfo
import java.nio.file.Path

internal fun extractFileInfoLightweight(file: Path): JavaSourceFileInfo? {
    val fileContent = readJavaSourceFileText(file) ?: return null
    return readJavaSourceFileInfo(fileContent).takeIf { it.topLevelClassNames.isNotEmpty() }
}
