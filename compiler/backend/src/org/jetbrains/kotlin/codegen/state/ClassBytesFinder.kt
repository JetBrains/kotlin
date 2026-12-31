/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen.state

import org.jetbrains.kotlin.name.ClassId

/**
 * Finds the class files of the libraries, from which the inliner reads the bodies of inline functions.
 */
fun interface ClassBytesFinder {
    fun findClassBytes(classId: ClassId): ByteArray?
}
