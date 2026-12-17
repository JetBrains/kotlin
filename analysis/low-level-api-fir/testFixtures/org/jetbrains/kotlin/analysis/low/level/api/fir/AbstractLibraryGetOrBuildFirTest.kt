/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import com.intellij.psi.PsiElement
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.analysis.low.level.api.fir.services.FirRenderingOptions
import org.jetbrains.kotlin.analysis.low.level.api.fir.services.firRenderingOptions
import org.jetbrains.kotlin.analysis.low.level.api.fir.sessions.cache.LLFirSessionCache
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.AnalysisApiFirLibraryBinaryDecompiledTestConfigurator
import org.jetbrains.kotlin.analysis.low.level.api.fir.util.FirDeclarationForCompiledElementSearcher
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.libraries.CompiledLibraryProvider
import org.jetbrains.kotlin.analysis.test.framework.services.libraries.TestModuleDecompiler
import org.jetbrains.kotlin.analysis.test.framework.services.libraries.TestModuleDecompilerDirectory
import org.jetbrains.kotlin.analysis.test.framework.test.configurators.AnalysisApiMode
import org.jetbrains.kotlin.analysis.test.framework.test.configurators.AnalysisApiTestConfigurator
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.versionRequirements
import org.jetbrains.kotlin.fir.render
import org.jetbrains.kotlin.platform.CommonPlatforms
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.*

abstract class AbstractLibraryGetOrBuildFirTest : AbstractAnalysisApiBasedTest() {
    override val configurator: AnalysisApiTestConfigurator = AnalysisApiFirLibraryBinaryDecompiledTestConfigurator()

    override fun configureTest(builder: TestConfigurationBuilder) {
        val renderingOptionsBuilder = FirRenderingOptions.Builder().apply {
            renderKtText = true

            // The FIR source kind of a library declaration only depends on the test mode: the IDE mode builds FIR from stubs, which
            // have a source, while the Standalone mode deserializes FIR from library files without one. `checkSourceKind` checks it
            // in all tests, and it's only rendered for the tests that check where library declarations come from, so that the
            // Standalone tests share the results of the IDE mode tests otherwise.
            renderSourceKind = false
        }

        builder.forTestsMatching("*/js/*") {
            this.defaultsProviderBuilder.targetPlatform = JsPlatforms.defaultJsPlatform
        }
        builder.forTestsMatching("*/jvm/*") {
            this.defaultsProviderBuilder.targetPlatform = JvmPlatforms.defaultJvmPlatform
        }
        builder.forTestsMatching("*/metadata/*") {
            this.defaultsProviderBuilder.targetPlatform = CommonPlatforms.defaultCommonPlatform
            this.useAdditionalService<TestModuleDecompiler> { TestModuleDecompilerDirectory() }
        }
        builder.forTestsMatching("*/containerSource/*") {
            renderingOptionsBuilder.renderKtFileName = true
            renderingOptionsBuilder.renderContainerSource = true
            renderingOptionsBuilder.renderSourceKind = true
        }
        super.configureTest(builder)
        with(builder) {
            useDirectives(Directives)
            useAdditionalServices(
                service(::CompiledLibraryProvider),
                service<FirRenderingOptions> { _ -> renderingOptionsBuilder.build() }
            )
        }
    }

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val declaration = getElementToSearch(mainFile, testServices.moduleStructure)!!

        val ktModule = mainModule.ktModule
        val session = LLFirSessionCache.getInstance(mainModule.ktModule.project).getSession(ktModule, preferBinary = true)
        val fir = FirDeclarationForCompiledElementSearcher(session).findNonLocalDeclaration(declaration)

        checkSourceKind(fir, testServices)
        val actual = buildString {
            append(renderActualFir(fir, declaration, testServices.firRenderingOptions))
            if (Directives.RENDER_TYPE_REFERENCES in testServices.moduleStructure.allDirectives) {
                appendTypeReferences(declaration, FirDeclarationForCompiledElementSearcher(session))
            }
            if (Directives.RENDER_VERSION_REQUIREMENTS in testServices.moduleStructure.allDirectives) {
                appendVersionRequirements(fir)
            }
        }

        testServices.assertions.assertEqualsToTestOutputFile(actual)
    }

    /**
     * Renders the deserialized type ref of each type reference of [declaration], except the ones of annotations,
     * or `null` if it has none.
     *
     * `getOrBuildFir` returns it for a type reference of a binary dependency. The library module of this test is analyzed by itself,
     * so the [searcher] is called directly.
     */
    private fun StringBuilder.appendTypeReferences(declaration: KtDeclaration, searcher: FirDeclarationForCompiledElementSearcher) {
        val typeReferences = buildList {
            declaration.accept(object : KtTreeVisitorVoid() {
                override fun visitAnnotationEntry(annotationEntry: KtAnnotationEntry) {}

                override fun visitTypeReference(typeReference: KtTypeReference) {
                    add(typeReference)
                    super.visitTypeReference(typeReference)
                }
            })
        }

        appendLine()
        appendLine("TYPE REFERENCES:")
        for (typeReference in typeReferences) {
            val fir = searcher.findTypeReference(typeReference)
            appendLine("${typeReference.text} -> ${fir?.render() ?: "null"}")
        }
    }

    /**
     * Renders the version requirements of [fir], which the FIR renderer doesn't render.
     */
    private fun StringBuilder.appendVersionRequirements(fir: FirDeclaration) {
        appendLine()
        appendLine("VERSION REQUIREMENTS:")
        for (requirement in fir.versionRequirements.orEmpty()) {
            appendLine("${requirement.kind} $requirement")
        }
    }

    /**
     * Checks that the source kind of [fir] is the one expected in the test mode, as most tests don't render it.
     */
    private fun checkSourceKind(fir: FirDeclaration, testServices: TestServices) {
        val expectedSourceKind = when (configurator.analysisApiMode) {
            AnalysisApiMode.Ide -> KtRealSourceElementKind
            AnalysisApiMode.Standalone -> null
        }
        testServices.assertions.assertEquals(expectedSourceKind, fir.source?.kind) {
            "Unexpected FIR source kind of a library declaration in ${configurator.analysisApiMode} mode"
        }
    }

    private fun getElementToSearch(ktFile: KtFile, moduleStructure: TestModuleStructure): KtDeclaration? {
        val expectedType = moduleStructure.allDirectives[Directives.DECLARATION_TYPE].firstOrNull()
            ?: error("Compiled code should have element type specified")
        @Suppress("UNCHECKED_CAST") val expectedClass = Class.forName(expectedType) as Class<out PsiElement>
        val index = moduleStructure.allDirectives[Directives.DECLARATION_INDEX].firstOrNull() ?: 0
        return findDeclarations(ktFile.declarations, expectedClass).elementAtOrNull(index)
    }

    /**
     * Finds the declarations of [expectedClass] among [declarations], and then among the nested declarations of each of them in turn.
     */
    private fun findDeclarations(
        declarations: List<KtDeclaration>,
        expectedClass: Class<out PsiElement>,
    ): Sequence<KtDeclaration> = sequence {
        declarations.filterIsInstance(expectedClass).forEach { yield(it as KtDeclaration) }
        declarations.forEach { decl ->
            if (decl is KtDeclarationContainer) {
                yieldAll(findDeclarations(decl.declarations, expectedClass))
            }
            if (decl is KtCallableDeclaration) {
                yieldAll(findDeclarations(decl.contextParameters, expectedClass))
            }
            if (decl is KtFunction) {
                yieldAll(findDeclarations(decl.valueParameters, expectedClass))
            }
            if (decl is KtProperty) {
                yieldAll(findDeclarations(decl.accessors, expectedClass))
            }
            if (decl is KtTypeParameterListOwner) {
                yieldAll(findDeclarations(decl.typeParameters, expectedClass))
            }
            if (decl is KtClass && KtConstructor::class.java.isAssignableFrom(expectedClass)) {
                decl.primaryConstructor?.let { yield(it) }
            }
        }
    }

    private object Directives : SimpleDirectivesContainer() {
        val DECLARATION_TYPE by stringDirective("DECLARATION_TYPE")

        val DECLARATION_INDEX by valueDirective(
            "The zero-based index of the requested declaration among the declarations of DECLARATION_TYPE, in the order of their search",
            parser = String::toIntOrNull,
        )

        // The cases with this directive should move to the Analysis API `typeReferenceInResolvedDeclaration` tests, and the directive
        // should be dropped, once the Analysis API supports union types
        val RENDER_TYPE_REFERENCES by directive("Render the deserialized type ref of each type reference of the declaration")

        val RENDER_VERSION_REQUIREMENTS by directive("Render the version requirements of the declaration")
    }
}
