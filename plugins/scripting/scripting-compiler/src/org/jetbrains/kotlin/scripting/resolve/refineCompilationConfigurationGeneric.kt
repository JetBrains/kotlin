/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.scripting.resolve

import org.jetbrains.kotlin.*
import org.jetbrains.kotlin.scripting.compiler.plugin.impl.ScriptPsiSupport
import kotlin.script.experimental.api.SourceCode
import kotlin.script.experimental.host.FileScriptSource

fun KtSourceFile.toScriptSource(): SourceCode =
    ScriptPsiSupport.instance?.sourceFileToScriptSource(this)
        ?: when (this) {
            is KtVirtualFileSourceFile -> VirtualFileScriptSource(virtualFile)
            is KtIoFileSourceFile -> FileScriptSource(file)
            is KtInMemoryTextSourceFile -> LazyTextScriptSource(name, path) { text.toString() }
            else -> LazyTextScriptSource(name, path) { getContentsAsStream().use { it.reader().readText() } }
        }
