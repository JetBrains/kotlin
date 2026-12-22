/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.builder

import com.intellij.util.PathUtil
import org.jetbrains.kotlin.ObsoleteTestInfrastructure
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.fir.renderer.FirRenderer
import org.jetbrains.kotlin.fir.session.FirSessionFactoryHelper
import org.jetbrains.kotlin.test.TestDataAssertions
import org.jetbrains.kotlin.test.util.trimTrailingWhitespacesAndRemoveRedundantEmptyLinesAtTheEnd
import org.jetbrains.kotlin.utils.FileUtilKt
import java.io.File
import java.nio.file.Paths
import kotlin.io.path.readText

abstract class AbstractMultiplatformParsing2FirConverterTestCase : AbstractRawFirBuilderTestCase() {
    @OptIn(ObsoleteTestInfrastructure::class)
    override fun runTest(filePath: String) {
        myFileExt = FileUtilKt.getExtension(PathUtil.getFileName(filePath))
        val absolutePath = ForTestCompileRuntime.transformTestDataPath(filePath).path
        val path = Paths.get(absolutePath)
        val session = FirSessionFactoryHelper.createEmptySession(parseLanguageFeatures(path.readText()))
        session.registerReplSnippetConfiguratorForReplFixture(filePath)
        val firFile = MultiplatformParsing2Fir(
            session = session,
            scopeProvider = StubFirScopeProvider,
            diagnosticsReporter = null
        ).buildFirFile(path)
        val firDump = FirRenderer.withDeclarationAttributes().renderElementAsString(firFile)

        val originalExpectedFile = File(expectedPath(absolutePath, ".txt"))
        val lightSyntaxTreeExpectedFile = File(expectedPath(absolutePath, ".lst.txt"))
        val expectedFile = lightSyntaxTreeExpectedFile.takeIf { it.exists() } ?: originalExpectedFile
        TestDataAssertions.assertEqualsToFile(expectedFile, firDump)

        if (lightSyntaxTreeExpectedFile.exists()) {
            val lightTreeFileContent = lightSyntaxTreeExpectedFile.readText().trimTrailingWhitespacesAndRemoveRedundantEmptyLinesAtTheEnd()
            val originalFileContent = originalExpectedFile.readText().trimTrailingWhitespacesAndRemoveRedundantEmptyLinesAtTheEnd()
            if (lightTreeFileContent == originalFileContent) {
                error(
                    "'${lightSyntaxTreeExpectedFile.name}' has the same content as '${originalExpectedFile.name}'. " +
                            "Remove '${lightSyntaxTreeExpectedFile.name}'"
                )
            }
        }

        checkAnnotationOwners(absolutePath, firFile)
        checkCallableIdLocality(firFile)
        checkLocalVisibility(firFile)
    }
}
