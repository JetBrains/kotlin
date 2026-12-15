/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.standalone.fir.java

import com.intellij.openapi.project.Project
import com.intellij.psi.PsiClass
import org.jetbrains.kotlin.analysis.decompiled.light.classes.DecompiledLightClassesFactory
import org.jetbrains.kotlin.analysis.decompiler.psi.file.KtClsFile
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFileClassProvider
import org.jetbrains.kotlin.psi.KtPlatformInterface

/**
 * Provides Java classes for decompiled Kotlin class files.
 *
 * Kotlin class files are decompiled into [KtClsFile]s instead of Java class files, so the Java class finder, which looks up classes in a
 * class file via [KtFile.getClasses], relies on this provider to find any Kotlin class from a binary library.
 *
 * The provided classes are the Java PSI of the class files ([ClsClassImpl][com.intellij.psi.impl.compiled.ClsClassImpl]s, as for classes
 * compiled from Java), not light classes: the same Java class finder is used by the compiler's Java resolution, which must not be given
 * light classes.
 *
 * Classes for source files are not provided here, as their light classes are found by
 * [JavaElementFinder][org.jetbrains.kotlin.asJava.finder.JavaElementFinder].
 */
internal class KotlinStandaloneFileClassProvider(private val project: Project) : KtFileClassProvider {
    @OptIn(KtPlatformInterface::class)
    override fun getFileClasses(file: KtFile): Array<PsiClass> {
        if (file !is KtClsFile) return PsiClass.EMPTY_ARRAY
        val virtualFile = file.virtualFile ?: return PsiClass.EMPTY_ARRAY

        val javaClass = DecompiledLightClassesFactory.createClsJavaClassFromVirtualFile(file, virtualFile, project) {
            file.declarations.filterIsInstance<KtClassOrObject>().singleOrNull()
        } ?: return PsiClass.EMPTY_ARRAY

        return arrayOf(javaClass)
    }
}
