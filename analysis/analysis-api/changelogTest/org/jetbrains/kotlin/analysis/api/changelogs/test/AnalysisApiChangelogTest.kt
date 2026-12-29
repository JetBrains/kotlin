/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.test

import com.intellij.psi.PsiFile
import org.jetbrains.kotlin.AbstractAnalysisApiCodebaseValidationTest
import org.jetbrains.kotlin.analysis.api.changelogs.ApiDeclaration
import org.jetbrains.kotlin.analysis.api.changelogs.ApiDeclarationCollector
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.ChangelogFormatException
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.InconsistentEntryException
import org.jetbrains.kotlin.analysis.api.changelogs.model.Product
import org.jetbrains.kotlin.analysis.api.changelogs.model.ProductChangelog
import org.jetbrains.kotlin.analysis.api.changelogs.model.SINCE_TAG
import org.jetbrains.kotlin.analysis.api.changelogs.model.ShapeAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationShape
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblem
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblemSink
import org.jetbrains.kotlin.analysis.api.changelogs.model.parseChangelog
import org.jetbrains.kotlin.analysis.api.changelogs.model.reconcile
import org.jetbrains.kotlin.analysis.api.changelogs.model.replay
import org.jetbrains.kotlin.analysis.api.changelogs.planTagInsertions
import org.jetbrains.kotlin.analysis.test.data.manager.ManagedTest
import org.jetbrains.kotlin.analysis.test.data.manager.ManagedTestAssertions
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.test.services.JUnit5Assertions
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.junit.jupiter.api.Test
import org.opentest4j.AssertionFailedError
import java.io.File
import kotlin.test.fail

private const val CONVENTIONS_HINT = """
    Every public declaration has to be available since specific Kotlin and IntelliJ IDEA releases, recorded as the last line of its
    KDoc ('$SINCE_TAG Kotlin 2.4 and IntelliJ IDEA 2026.2'-like, after an empty line) or inherited from a containing class or object.
    See the 'Availability Information' section in 'analysis/docs/contribution-guide/api-development.md'.
"""

/**
 * Keeps the shape changelogs under `api/` in line with the public declarations of the Analysis API,
 * and the `@since` tags of the declarations in line with the changelogs.
 *
 * The changelogs, one per product (see [Product]) with a file per release,
 * record every public declaration except overrides and companion objects (whose members are recorded).
 * A declaration is added, qualified by its own markers and `@Deprecated` level, in the release that its own `@since` tag names,
 * or else in the current release: the newest file, the one the current branch is bundled into.
 * A member of a class added at the same time is added in the release of the class.
 * Later, the removal of a declaration and the changes of its markers and deprecation level are recorded in the current release.
 * See [reconcile] for the rules.
 * The newest file is the only one which can be empty:
 * an empty `<release>.md` is added to both changelog directories right after a release branch is cut, and the update writes its title.
 *
 * The releases a declaration is available since are recorded in the `@since Kotlin X.Y and IntelliJ IDEA YYYY.N` tag
 * on the last line of its KDoc, after any other tags and separated from the preceding content by an empty line.
 * A declaration is covered either by its own tag or, transitively, by the tag of the closest containing class or object.
 * The test inserts the missing tags with the releases recorded in the changelogs:
 * every top-level declaration gets one, and a member only when its releases differ from the ones it inherits (see [planTagInsertions]).
 * A public primary constructor and the properties declared in it share the releases of the class:
 * a tag in a `@constructor` section would be rendered as a section of the whole KDoc,
 * so a later change of the constructor advances the tag of the class instead.
 * A secondary constructor is a member with a KDoc of its own.
 * A tag disagreeing with the changelogs wins: the lines of the declaration move to the files of the tag.
 *
 * Malformed, misplaced, redundant, and too new tags, and tags on `@KaImplementationDetail` declarations
 * (which are not meant to be called by users, so neither they nor their members carry one), are reported as problems to fix by hand.
 *
 * The changelogs and the source files are managed test data (see [ManagedTestAssertions]):
 * the test data manager (`test-data-manager update --path analysis/analysis-api/api`) and `updateApiSurface` rewrite them.
 */
@TestMetadata("analysis/analysis-api")
class AnalysisApiChangelogTest : AbstractAnalysisApiCodebaseValidationTest(), ManagedTest {
    override val sourceDirectories: List<SourceDirectory.ForValidation> = listOf(
        SourceDirectory.ForValidation(sourcePaths = listOf("src")),
    )

    /** The collector of the public declarations, which [processFile] feeds; created once the current releases are known. */
    private lateinit var collector: ApiDeclarationCollector

    @Test
    @TestMetadata("api")
    fun testChangelog() {
        // Listed once: only the files read here can be the files of emptied releases, not the ones created during the run
        val changelogFiles = Product.entries.associateWith(::changelogFiles)
        val changelogs = changelogFiles.mapValues { (key, value) -> readChangelog(key, value) }
        collectDeclarations(
            current = ApiAvailability(
                kotlin = changelogs.getValue(Product.KOTLIN).currentVersion,
                intellij = changelogs.getValue(Product.INTELLIJ_IDEA).currentVersion,
            )
        )
        val problems = collector.problems.toMutableList()
        val recordedDeclarations = collector.declarations.filter { it.id != null }
        val reconciled = changelogs.mapValues { (key, value) ->
            reconcileChangelog(value, recordedDeclarations.map { it.forProduct(key) }, problems::add)
        }
        val insertions = planTagInsertions(collector.declarations, recordedAvailabilities(recordedDeclarations, reconciled), problems::add)
        deliver(reconciled, changelogFiles.values.flatten(), insertions.mapValues { fileTextWithKDocTags(it.value) }, problems)
    }

    private fun changelogDirectory(product: Product): File = File(KtTestUtil.getHomeDirectory(), product.changelogDirectory)

    /** The files of the changelog directory of [product], hidden files aside. */
    private fun changelogFiles(product: Product): List<File> =
        (changelogDirectory(product).listFiles() ?: emptyArray()).filter { it.isFile && !it.name.startsWith(".") }

    /** The changelog of [product] as its [files] are; the test fails when they deviate from the format. */
    private fun readChangelog(product: Product, files: List<File>): ProductChangelog {
        val texts = files.associate { it.name to it.readText() }
        return try {
            parseChangelog(product, changelogDirectory(product).path, texts)
        } catch (e: ChangelogFormatException) {
            fail(e.message)
        }
    }

    /**
     * Collects the public declarations of the sources, with their `@since` tags checked against [current];
     * the test fails when two of them have the same changelog id.
     */
    private fun collectDeclarations(current: ApiAvailability) {
        collector = ApiDeclarationCollector(current)
        doTest()
        for (group in collector.declarations.filter { it.id != null }.groupBy { it.id }.values) {
            if (group.size > 1) {
                fail(
                    "The declarations ${group.joinToString { it.presentableName }} have the same changelog id ${group.first().id}; " +
                            "extend the signature rendering of '${AnalysisApiChangelogTest::class.simpleName}' to tell them apart"
                )
            }
        }
    }

    /** The [changelog] reconciled with [declarations], checked to be stable; the test fails on a changelog contradicting itself. */
    private fun reconcileChangelog(
        changelog: ProductChangelog,
        declarations: List<DeclarationShape>,
        problems: SinceTagProblemSink,
    ): ProductChangelog {
        val reconciled = try {
            changelog.reconcile(declarations, problems)
        } catch (e: InconsistentEntryException) {
            fail("${File(changelogDirectory(changelog.product), e.release.fileName).path} records '${e.entry.render()}', but ${e.message}")
        }
        checkStable(reconciled, declarations)
        return reconciled
    }

    /** The releases the reconciled [changelogs] record each present declaration of [declarations] as added in, by its id. */
    private fun recordedAvailabilities(
        declarations: List<ApiDeclaration>,
        changelogs: Map<Product, ProductChangelog>,
    ): Map<DeclarationId, ApiAvailability> {
        val kotlinStates = replay(changelogs.getValue(Product.KOTLIN).releases)
        val intellijStates = replay(changelogs.getValue(Product.INTELLIJ_IDEA).releases)
        return buildMap {
            for (declaration in declarations) {
                val id = requireNotNull(declaration.id)
                val kotlin = kotlinStates[id]?.takeIf { it.isPresent }?.addedIn ?: continue
                val intellij = intellijStates[id]?.takeIf { it.isPresent }?.addedIn ?: continue
                put(id, ApiAvailability(kotlin, intellij))
            }
        }
    }

    /**
     * Delivers the files of the [changelogs], in place of the [readFiles] they were read from, and the [sourceTexts]
     * to the test data manager, and fails with every mismatch and the [problems].
     * Every file is delivered before the test fails, so that an update rewrites all of them, and a check reports all of them:
     * the test data manager classifies the failures of a `MultipleFailuresError` one by one.
     */
    private fun deliver(
        changelogs: Map<Product, ProductChangelog>,
        readFiles: List<File>,
        sourceTexts: Map<File, String>,
        problems: List<SinceTagProblem>,
    ) {
        val renderedFiles = sortedMapOf<File, String>()
        for ([product, changelog] in changelogs) {
            for ([name, text] in changelog.render()) {
                renderedFiles[File(changelogDirectory(product), name)] = text
            }
        }

        val failures = mutableListOf<AssertionFailedError>()
        fun deliverFile(file: File, actual: String?) {
            try {
                ManagedTestAssertions.assertEqualsToTestDataFile(file.toPath(), actual, variantChain, file.extension)
            } catch (e: AssertionFailedError) {
                failures += e
            }
        }

        for ([file, text] in renderedFiles) {
            deliverFile(file, text)
        }
        // Every line of these releases moved to the release of a tag
        for (file in readFiles - renderedFiles.keys) {
            deliverFile(file, actual = null)
        }
        for ([file, text] in sourceTexts) {
            deliverFile(file, text)
        }

        val problemFailure = problems.takeIf { it.isNotEmpty() }?.let { found ->
            val report = found.map { it.message }.sorted().joinToString(separator = "\n") { "  - $it" }
            AssertionError("'$SINCE_TAG' problems:\n$report\n\n$CONVENTIONS_HINT")
        }
        JUnit5Assertions.failAll(failures + listOfNotNull(problemFailure))
    }

    /**
     * The reconciled changelog has to parse and reconcile to itself, both with the declarations as they are
     * and as they will be once the missing tags are inserted; anything else is a bug of the reconciliation.
     */
    private fun checkStable(reconciled: ProductChangelog, declarations: List<DeclarationShape>) {
        val directory = changelogDirectory(reconciled.product).path
        val rendered = reconciled.render()
        val reparsed = try {
            parseChangelog(reconciled.product, directory, rendered)
        } catch (e: ChangelogFormatException) {
            error("The reconciled changelog does not parse: ${e.message}")
        }
        val recordedStates = replay(reparsed.releases)
        val afterInsertion = declarations.map { declaration ->
            val addedIn = recordedStates[declaration.id]?.takeIf { it.isPresent }?.addedIn
            val availability = declaration.availability
            val keepsAvailability = availability is ShapeAvailability.Invalid ||
                    (availability is ShapeAvailability.Since && !availability.isInherited)
            if (keepsAvailability || addedIn == null) {
                declaration
            } else {
                DeclarationShape(declaration.id, ShapeAvailability.Since(addedIn), declaration.markers, declaration.deprecation)
            }
        }
        for (variant in listOf(declarations, afterInsertion)) {
            val again = try {
                reparsed.reconcile(variant) { }
            } catch (e: InconsistentEntryException) {
                error(
                    "The reconciled changelog '$directory' is inconsistent at '${e.entry.render()}' " +
                            "in '${e.release.version.toCompactString()}': ${e.message}"
                )
            }
            check(again.render() == rendered) { "The reconciliation of '$directory' is not stable" }
        }
    }

    override fun processFile(file: File, psiFile: PsiFile) {
        if (psiFile !is KtFile) return
        collector.collect(psiFile, file)
    }
}
