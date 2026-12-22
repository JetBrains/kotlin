/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.builder

import com.intellij.psi.PsiFile
import com.intellij.util.PathUtil
import org.jetbrains.kotlin.KtPsiSourceElement
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.KtSourceFile
import org.jetbrains.kotlin.ObsoleteTestInfrastructure
import org.jetbrains.kotlin.checkers.collectLanguageFeatureMap
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.*
import org.jetbrains.kotlin.fir.contracts.FirContractDescription
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.FirFileBuilder
import org.jetbrains.kotlin.fir.declarations.builder.FirReplSnippetBuilder
import org.jetbrains.kotlin.fir.declarations.impl.FirResolvedCallableDeclarationStatusImpl
import org.jetbrains.kotlin.fir.declarations.utils.isLocal
import org.jetbrains.kotlin.fir.expressions.*
import org.jetbrains.kotlin.fir.expressions.builder.FirBlockBuilder
import org.jetbrains.kotlin.fir.expressions.impl.FirContractCallBlock
import org.jetbrains.kotlin.fir.extensions.PluginServicesInitialization
import org.jetbrains.kotlin.fir.extensions.extensionService
import org.jetbrains.kotlin.fir.references.impl.FirStubReference
import org.jetbrains.kotlin.fir.renderer.FirRenderer
import org.jetbrains.kotlin.fir.session.FirSessionFactoryHelper
import org.jetbrains.kotlin.fir.symbols.impl.FirBackingFieldSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirFunctionWithoutNameSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirReceiverParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.types.FirTypeProjection
import org.jetbrains.kotlin.fir.types.FirTypeRef
import org.jetbrains.kotlin.fir.types.isExtensionFunctionAnnotationCall
import org.jetbrains.kotlin.fir.visitors.FirTransformer
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.ClassIdBasedLocality
import org.jetbrains.kotlin.name.isLocal
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPropertyDelegate
import org.jetbrains.kotlin.test.InTextDirectivesUtils
import org.jetbrains.kotlin.test.TestDataAssertions
import org.jetbrains.kotlin.test.services.JUnit5Assertions
import org.jetbrains.kotlin.test.testFramework.KtParsingTestCase
import org.jetbrains.kotlin.utils.FileUtilKt
import org.jetbrains.kotlin.utils.addToStdlib.joinToWithBuffer
import java.io.File
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.isAccessible

@OptIn(ObsoleteTestInfrastructure::class)
abstract class AbstractRawFirBuilderTestCase : KtParsingTestCase("", "kt") {
    private fun createFile(filePath: String): PsiFile {
        val file = File(filePath)
        return createPsiFile(FileUtilKt.getNameWithoutExtension(PathUtil.getFileName(filePath)), loadFile(file))
    }

    protected open fun runTest(filePath: String) {
        val absolutePath = ForTestCompileRuntime.transformTestDataPath(filePath).path
        val file = createKtFile(absolutePath)
        val session = FirSessionFactoryHelper.createEmptySession(parseLanguageFeatures(file.text))
        session.registerReplSnippetConfiguratorForReplFixture(filePath)
        val firFile = file.toFirFile(session, BodyBuildingMode.NORMAL)
        val firFileDump = dumpFirFile(firFile)
        val expectedPath = expectedPath(absolutePath, ".txt")
        TestDataAssertions.assertEqualsToFile(File(expectedPath), firFileDump)
        checkAnnotationOwners(absolutePath, firFile)
        checkCallableIdLocality(firFile)
        checkLocalVisibility(firFile)
    }

    /**
     * Raw FIR builders decide between a script and a REPL snippet through the registered [FirReplSnippetConfiguratorExtension]s,
     * so a no-op one accepting every source is registered for `*.repl.kts` fixtures.
     */
    @OptIn(PluginServicesInitialization::class)
    protected fun FirSession.registerReplSnippetConfiguratorForReplFixture(filePath: String) {
        if (!filePath.endsWith(".repl.kts")) return
        extensionService.registerExtensions(
            FirReplSnippetConfiguratorExtension::class,
            listOf(FirReplSnippetConfiguratorExtension.Factory { TestReplSnippetConfigurator(it) }),
        )
    }

    private class TestReplSnippetConfigurator(session: FirSession) : FirReplSnippetConfiguratorExtension(session) {
        override fun isReplSnippetsSource(sourceFile: KtSourceFile?, scriptSource: KtSourceElement): Boolean = true
        override fun FirReplSnippetBuilder.configureContainingFile(fileBuilder: FirFileBuilder) {}
        override fun FirReplSnippetBuilder.configure(sourceFile: KtSourceFile?, context: Context<*>) {}
        override fun FirBlockBuilder.configureEvalBody(sourceFile: KtSourceFile?, scriptSource: KtSourceElement, context: Context<*>) {}
        override fun MutableList<FirElement>.configure(sourceFile: KtSourceFile?, scriptSource: KtSourceElement, context: Context<*>) {}
    }

    protected fun expectedPath(originalPath: String, newExtension: String): String {
        return originalPath.replace(".${myFileExt}", newExtension)
    }

    protected fun checkAnnotationOwners(filePath: String, firFile: FirFile) {
        val expectedPath = expectedPath(filePath, ".annotationOwners.txt")
        val expectedFile = File(expectedPath)
        val annotations = firFile.collectAnnotations()
        if (annotations.isEmpty()) {
            JUnit5Assertions.assertFileDoesntExist(expectedFile) {
                "No annotations found, but $expectedFile exists"
            }

            return
        }

        val actual = annotations.groupBy(AnnotationWithContext::annotation)
            .entries
            .joinToString(separator = "\n\n") { [annotation, contexts] ->
                buildString {
                    appendLine(annotation.render().trim())
                    append("owner -> ")
                    appendLine(annotation.containingDeclarationSymbol.let {
                        val parentSymbol = when (it) {
                            is FirValueParameterSymbol -> it.containingDeclarationSymbol
                            is FirReceiverParameterSymbol -> it.containingDeclarationSymbol
                            else -> null
                        }

                        if (parentSymbol != null) "$it from $parentSymbol" else it
                    })

                    contexts.joinToWithBuffer(buffer = this, separator = "\n") {
                        append("context -> ")
                        append(it.context)
                    }
                }
            }

        TestDataAssertions.assertEqualsToFile(expectedFile, actual)
    }

    /**
     * Checks that a callable is local iff its callable id is local or absent. Anonymous functions, accessors and backing fields
     * have special callable ids, so they are not checked.
     */
    @OptIn(ClassIdBasedLocality::class)
    protected fun checkCallableIdLocality(firFile: FirFile) {
        val inconsistentCallables = mutableListOf<String>()
        firFile.accept(object : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                if (element is FirCallableDeclaration &&
                    element !is FirAnonymousFunction &&
                    element !is FirPropertyAccessor &&
                    element !is FirBackingField &&
                    element.isLocal != element.symbol.callableId.isLocal
                ) {
                    inconsistentCallables += "isLocal = ${element.isLocal}, callable id = ${element.symbol.callableId}: " +
                            element.render().lineSequence().first()
                }

                element.acceptChildren(this)
            }
        })

        JUnit5Assertions.assertTrue(inconsistentCallables.isEmpty()) {
            "Callables whose locality differs from their callable id:\n" + inconsistentCallables.joinToString("\n")
        }
    }

    /**
     * Checks that a declaration with local visibility is local. The reverse doesn't hold: members of local classes are local but have
     * regular visibilities.
     */
    protected fun checkLocalVisibility(firFile: FirFile) {
        val inconsistentDeclarations = mutableListOf<String>()
        firFile.accept(object : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                if (element is FirMemberDeclaration && element.status.visibility == Visibilities.Local && !element.isLocal) {
                    inconsistentDeclarations += element.render().lineSequence().first()
                }

                element.acceptChildren(this)
            }
        })

        JUnit5Assertions.assertTrue(inconsistentDeclarations.isEmpty()) {
            "Non-local declarations with local visibility:\n" + inconsistentDeclarations.joinToString("\n")
        }
    }

    protected open fun createKtFile(filePath: String): KtFile {
        myFileExt = FileUtilKt.getExtension(PathUtil.getFileName(filePath))
        return (createFile(filePath) as KtFile).apply {
            myFile = this
        }
    }

    protected fun dumpFirFile(firFile: FirFile): String {
        val renderer = FirRenderer.withDeclarationAttributes()
        return renderer.renderElementAsString(firFile)
    }

    protected fun KtFile.toFirFile(
        bodyBuildingMode: BodyBuildingMode = BodyBuildingMode.NORMAL,
        features: Map<LanguageFeature, LanguageFeature.State> = emptyMap(),
    ): FirFile {
        val session = FirSessionFactoryHelper.createEmptySession(parseLanguageFeatures(this.text) + features)
        return toFirFile(session, bodyBuildingMode)
    }

    protected fun KtFile.toFirFile(session: FirSession, bodyBuildingMode: BodyBuildingMode = BodyBuildingMode.NORMAL): FirFile {
        return PsiRawFirBuilder(
            session,
            StubFirScopeProvider,
            bodyBuildingMode = bodyBuildingMode
        ).buildFirFile(this)
    }

    protected fun parseLanguageFeatures(text: String): Map<LanguageFeature, LanguageFeature.State> {
        val directives = InTextDirectivesUtils.findLinesWithPrefixesRemoved(text, "// LANGUAGE: ").ifEmpty { return emptyMap() }
        return collectLanguageFeatureMap(directives.joinToString(", "))
    }

    private fun FirElement.traverseChildren(result: MutableSet<FirElement> = hashSetOf()): MutableSet<FirElement> {
        if (!result.add(this)) {
            return result
        }
        for (property in this::class.memberProperties) {
            if (hasNoAcceptAndTransform(this::class.simpleName, property.name)) continue

            when (val childElement = property.getter.apply { isAccessible = true }.call(this)) {
                is FirElement -> childElement.traverseChildren(result)
                is List<*> -> childElement.filterIsInstance<FirElement>().forEach { it.traverseChildren(result) }
                else -> continue
            }

        }
        return result
    }

    private val firImplClassPropertiesWithNoAcceptAndTransform = mapOf(
        "FirResolvedImportImpl" to "delegate",
        "FirErrorTypeRefImpl" to "delegatedTypeRef",
        "FirResolvedTypeRefImpl" to "delegatedTypeRef"
    )

    private fun hasNoAcceptAndTransform(className: String?, propertyName: String): Boolean {
        if (className == null) return false
        return firImplClassPropertiesWithNoAcceptAndTransform[className] == propertyName
    }

    private fun FirFile.visitChildren(): Set<FirElement> {
        val result = HashSet<FirElement>()
        val processor = ConsistencyProcessor(result)
        accept(ConsistencyVisitor(processor))
        return result
    }

    private fun FirFile.transformChildren(): Set<FirElement> {
        val result = HashSet<FirElement>()
        val processor = ConsistencyProcessor(result)
        transform<FirFile, Unit>(ConsistencyTransformer(processor), Unit)
        return result
    }

    protected fun FirFile.checkChildren() {
        val children = traverseChildren()
        val visitedChildren = visitChildren()
        children.removeAll(visitedChildren)
        if (children.isNotEmpty()) {
            val element = children.firstOrNull { it !is FirAnnotationArgumentMapping } ?: return
            val elementDump = element.render()
            throw AssertionError("FirElement ${element.javaClass} is not visited: $elementDump")
        }
    }

    protected fun FirFile.checkTransformedChildren() {
        val children = traverseChildren()
        val transformedChildren = transformChildren()
        children.removeAll(transformedChildren)
        if (children.isNotEmpty()) {
            val element = children.firstOrNull { it !is FirAnnotationArgumentMapping } ?: return
            val elementDump = element.render()
            throw AssertionError("FirElement ${element.javaClass} is not transformed: $elementDump")
        }
    }

    private class ConsistencyVisitor(private val processor: ConsistencyProcessor) : FirVisitorVoid() {
        override fun visitElement(element: FirElement) {
            processor.process(element) { it.acceptChildren(this@ConsistencyVisitor) }
        }
    }

    private class ConsistencyTransformer(private val processor: ConsistencyProcessor) : FirTransformer<Unit>() {
        override fun <E : FirElement> transformElement(element: E, data: Unit): E {
            processor.process(element) { it.transformChildren(this@ConsistencyTransformer, Unit) }
            return element
        }
    }

    private class ConsistencyProcessor(private val result: MutableSet<FirElement>) {
        private var parent: FirElement? = null

        fun process(element: FirElement, processChildren: (FirElement) -> Unit) {
            if (!result.add(element)) {
                throwTwiceVisitingError(element, parent)
            } else {
                val oldParent = parent
                try {
                    parent = element
                    processChildren(element)
                } finally {
                    parent = oldParent
                }
            }
        }
    }

    companion object {
        fun FirElementWithResolveState.collectAnnotations(): Collection<AnnotationWithContext> {
            val result = mutableListOf<AnnotationWithContext>()
            val contextStack = ContextStack()

            this.accept(object : FirVisitorVoid() {
                override fun visitElement(element: FirElement) {
                    contextStack.withStack(element) {
                        if (element is FirAnnotationCall) {
                            result += AnnotationWithContext(element, contextStack.dumpContext())
                        }

                        element.acceptChildren(this)
                    }
                }
            })

            return result
        }

        class AnnotationWithContext(val annotation: FirAnnotationCall, val context: String)

        private class ContextStack {
            val stack = mutableListOf<FirDeclaration>()

            inline fun withStack(element: FirElement, action: () -> Unit) {
                if (element !is FirDeclaration) {
                    action()
                    return
                }

                stack += element
                try {
                    action()
                } finally {
                    val last = stack.removeLast()
                    if (last != element) {
                        error("Stack is corrupted")
                    }
                }
            }

            fun dumpContext(): String {
                val reversedStack = stack.asReversed().iterator()
                return buildString {
                    var declaration = reversedStack.next()
                    append(declaration.symbol)

                    while (declaration.shouldAddParentContext() && reversedStack.hasNext()) {
                        declaration = reversedStack.next()
                        append(" from ")
                        append(declaration.symbol)
                    }
                }
            }

            private fun FirDeclaration.shouldAddParentContext(): Boolean =
                symbol is FirFunctionWithoutNameSymbol || symbol is FirBackingFieldSymbol || isLocal
        }
    }
}

private fun throwTwiceVisitingError(element: FirElement, parent: FirElement?) {
    if (element is FirTypeRef || element is FirTypeParameter ||
        element is FirTypeProjection || element is FirValueParameter || element is FirAnnotation || element is FirFunctionTypeParameter ||
        element is FirStubReference || element.isExtensionFunctionAnnotation || element is FirEmptyArgumentList ||
        element === FirResolvedCallableDeclarationStatusImpl.DEFAULT_STATUS_FOR_STATUSLESS_DECLARATIONS ||
        ((parent is FirContractCallBlock || parent is FirContractDescription) && element is FirFunctionCall)
    ) {
        return
    }
    if (element is FirExpression) {
        val psiParent = (element.source as? KtPsiSourceElement)?.psi?.parent
        if (psiParent is KtPropertyDelegate || psiParent?.parent is KtPropertyDelegate) return
    }

    val elementDump = FirRenderer().renderElementAsString(element)
    throw AssertionError("FirElement ${element.javaClass} is visited twice: $elementDump")
}


private val FirElement.isExtensionFunctionAnnotation: Boolean
    get() = (this as? FirAnnotation)?.isExtensionFunctionAnnotationCall == true
