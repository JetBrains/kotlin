/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.jvm.compiler

import com.intellij.openapi.extensions.ExtensionPoint
import com.intellij.openapi.util.Disposer
import com.intellij.psi.PsiElementFinder
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.SessionConfiguration
import org.jetbrains.kotlin.fir.java.FirJavaElementFinder
import org.jetbrains.kotlin.fir.java.FirJavaFacade
import org.jetbrains.kotlin.fir.java.FirJavaFacadeForModule
import org.jetbrains.kotlin.fir.java.javaAnnotationProvider
import org.jetbrains.kotlin.fir.session.FirJavaInterop
import org.jetbrains.kotlin.jvm.environment.JvmClasspath
import org.jetbrains.kotlin.load.java.createJavaClassFinder

/**
 * [withJavaSources] says whether this compilation has `.java` sources of its own at all: it has them by
 * default, and it has none in scripting and the REPL. There is nothing in between, because the Kotlin half
 * of a narrower scope is unobservable — [org.jetbrains.kotlin.load.JavaClassFinderImpl] wraps whatever scope
 * it is given in `FilterOutKotlinSourceFilesScope` — and the Java half is always all `.java` files.
 */
fun VfsBasedProjectEnvironment.psiJavaInterop(
    withJavaSources: Boolean = true,
): FirJavaInterop = object : FirJavaInterop {
    @OptIn(K1Deprecation::class)
    override fun createBinaryJavaFacade(
        session: FirSession,
        moduleData: FirModuleData,
        classpath: JvmClasspath,
    ): FirJavaFacade = createJavaFacade(session, moduleData, psiSearchScope(classpath))

    override fun createJavaSourcesFacade(
        session: FirSession,
        moduleData: FirModuleData,
    ): FirJavaFacade = createJavaFacade(
        session, moduleData,
        if (withJavaSources) AllJavaSourcesInProjectScope(project) else GlobalSearchScope.EMPTY_SCOPE,
    )

    private fun createJavaFacade(session: FirSession, moduleData: FirModuleData, scope: GlobalSearchScope): FirJavaFacade {
        val javaClassFinder = project.createJavaClassFinder(scope, session.javaAnnotationProvider)
        return FirJavaFacadeForModule(session, moduleData, javaClassFinder)
    }

    @OptIn(SessionConfiguration::class)
    override fun registerKotlinDeclarationsForJava(session: FirSession) {
        val psiFinderExtensionPoint = PsiElementFinder.EP.getPoint(project)
        psiFinderExtensionPoint.unregisterFinders<FirJavaElementFinder>()

        val firJavaElementFinder = FirJavaElementFinder(session, PsiManager.getInstance(project))
        session.register(FirJavaElementFinder::class, firJavaElementFinder)
        // see comment and TODO in KotlinCoreEnvironment.registerKotlinLightClassSupport (KT-64296)
        @Suppress("DEPRECATION")
        PsiElementFinder.EP.getPoint(project).registerExtension(firJavaElementFinder)
        Disposer.register(project) {
            psiFinderExtensionPoint.unregisterFinders<FirJavaElementFinder>()
        }
    }
}

inline fun <reified T : PsiElementFinder> ExtensionPoint<PsiElementFinder>.unregisterFinders() {
    if (extensionList.any { it is T }) {
        unregisterExtension(T::class.java)
    }
}
