/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.java

import com.intellij.lang.jvm.annotation.JvmAnnotationAttribute
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiAnnotation
import org.jetbrains.dokka.DokkaConfiguration.DokkaSourceSet
import org.jetbrains.dokka.InternalDokkaApi
import org.jetbrains.dokka.analysis.java.util.NoopIntellijLoggerFactory
import org.jetbrains.dokka.plugability.*
import java.io.File


@InternalDokkaApi
internal interface ProjectProvider {
    fun getProject(sourceSet: DokkaSourceSet, context: DokkaContext): Project
}

@InternalDokkaApi
internal interface SourceRootsExtractor {
    fun extract(sourceSet: DokkaSourceSet, context: DokkaContext): List<File>
}

@InternalDokkaApi
internal interface BreakingAbstractionKotlinLightMethodChecker {
    // TODO [beresnev] not even sure it's needed, but left for compatibility and to preserve behaviour
    fun isLightAnnotation(annotation: PsiAnnotation): Boolean
    fun isLightAnnotationAttribute(attribute: JvmAnnotationAttribute): Boolean
}

@InternalDokkaApi
internal class JavaAnalysisPlugin : DokkaPlugin() {

    // single
    val projectProvider: ExtensionPoint<ProjectProvider> by extensionPoint()

    // single
    val sourceRootsExtractor: ExtensionPoint<SourceRootsExtractor> by extensionPoint()

    // TODO [beresnev] figure out a better way depending on what it's used for
    val kotlinLightMethodChecker: ExtensionPoint<BreakingAbstractionKotlinLightMethodChecker> by extensionPoint()

    @OptIn(DokkaPluginApiPreview::class)
    override fun pluginApiPreviewAcknowledgement(): PluginApiPreviewAcknowledgement = PluginApiPreviewAcknowledgement

    private companion object {
        init {
            // Suppress messages emitted by the IntelliJ logger since
            // there's not much the end user can do about it
            Logger.setFactory(NoopIntellijLoggerFactory())
        }
    }
}
