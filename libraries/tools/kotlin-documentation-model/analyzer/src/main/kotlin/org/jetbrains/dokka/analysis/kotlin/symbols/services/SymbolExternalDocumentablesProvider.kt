/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.services

import org.jetbrains.dokka.DokkaConfiguration.DokkaSourceSet
import org.jetbrains.dokka.analysis.java.JavaAnalysisPlugin
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.dokka.analysis.kotlin.symbols.plugin.SymbolsAnalysisPlugin
import org.jetbrains.dokka.analysis.kotlin.symbols.translators.DokkaSymbolVisitor
import org.jetbrains.kotlin.documentation.analyzer.ids.unescapeName
import org.jetbrains.dokka.model.DClasslike
import org.jetbrains.dokka.plugability.DokkaContext
import org.jetbrains.dokka.plugability.plugin
import org.jetbrains.dokka.plugability.querySingle
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.dokka.analysis.kotlin.documentable.ExternalDocumentableProvider
import org.jetbrains.kotlin.analysis.api.symbols.KaDeclarationSymbol
import org.jetbrains.kotlin.analysis.api.symbols.containingSymbol
import org.jetbrains.kotlin.analysis.api.symbols.findClass
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName

internal class SymbolExternalDocumentablesProvider(val context: DokkaContext) : ExternalDocumentableProvider {
    private val kotlinAnalysis = context.plugin<SymbolsAnalysisPlugin>().querySingle { kotlinAnalysis }
    private val lightMethodChecker = context.plugin<JavaAnalysisPlugin>().querySingle { kotlinLightMethodChecker }

    override fun getClasslike(declarationId: KdElementId, sourceSet: DokkaSourceSet): DClasslike? {
        // Only classifier IDs denote a classlike; package and callable IDs (e.g. a function ID used
        // by mistake) simply have no matching classlike.
        if (!isClassifierDeclarationId(declarationId)) return null
        val classId = classIdFromDeclarationId(declarationId)

        return analyze(kotlinAnalysis.getModule(sourceSet)) {
            val symbol = findClass(classId) ?: return@analyze null
            val translator = DokkaSymbolVisitor(
                sourceSet = sourceSet,
                moduleName = sourceSet.displayName,
                analysisContext = kotlinAnalysis,
                logger = context.logger,
                lightMethodChecker = lightMethodChecker,
                filters = context.configuration.filters,
            )

            with(translator) {
                return@analyze visitClassSymbol(symbol)
            }
        }
    }
    /**
     * Whether [declarationId] denotes a classifier: a `package/Class.Nested` ID, as opposed to a package,
     * callable, or synthetic ID.
     */
    private fun isClassifierDeclarationId(declarationId: KdElementId): Boolean =
        declarationId.value.contains('/') && !declarationId.value.contains('#')

    /**
     * Reconstructs the [ClassId] encoded in a classifier declaration ID; the inverse of the ID generation for
     * classifiers. Only valid for classifier IDs (see [isClassifierDeclarationId]).
     */
    private fun classIdFromDeclarationId(declarationId: KdElementId): ClassId {
        val relativeId = declarationId.value.substringAfter('/', "")
        require(relativeId.isNotEmpty()) { "Not a classifier declaration ID: $declarationId" }
        val packageName = declarationId.value.substringBefore('/').split('.').joinToString(".") { unescapeName(it) }
        val classNames = relativeId.split('.').joinToString(".") { unescapeName(it) }
        return ClassId(FqName(packageName), FqName(classNames), false)
    }
}
