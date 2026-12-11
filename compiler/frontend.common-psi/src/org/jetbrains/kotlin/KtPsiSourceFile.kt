/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin

import com.intellij.psi.PsiFile
import java.io.InputStream

class KtPsiSourceFile(val psiFile: PsiFile) : KtSourceFile {
    override val name: String
        get() = psiFile.name

    override val path: String?
        get() = psiFile.virtualFile?.path

    override val extension: String
        get() = psiFile.virtualFile?.extension ?: ""

    override fun getContentsAsStream(): InputStream = psiFile.virtualFile.inputStream

    override fun equals(other: Any?): Boolean {
        return this === other || (other as? KtPsiSourceFile)?.psiFile == psiFile
    }

    override fun hashCode(): Int {
        return psiFile.hashCode()
    }
}
