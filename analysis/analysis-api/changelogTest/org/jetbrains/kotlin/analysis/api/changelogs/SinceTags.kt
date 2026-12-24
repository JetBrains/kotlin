/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs

import com.intellij.openapi.util.Version
import org.jetbrains.kotlin.AbstractAnalysisApiCodebaseTest.CodebaseDeclarationKDocTag
import org.jetbrains.kotlin.analysis.api.changelogs.model.ApiAvailability
import org.jetbrains.kotlin.analysis.api.changelogs.model.DeclarationId
import org.jetbrains.kotlin.analysis.api.changelogs.model.Product
import org.jetbrains.kotlin.analysis.api.changelogs.model.SINCE_TAG
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblem
import org.jetbrains.kotlin.analysis.api.changelogs.model.SinceTagProblemSink
import org.jetbrains.kotlin.psi.KtDeclaration
import java.io.File

/** The content of a `@since` tag, e.g. `Kotlin 2.4 and IntelliJ IDEA 2026.2`. */
private val TAG_CONTENT_REGEX = Regex("Kotlin (\\S+) and IntelliJ IDEA (\\S+)")

/**
 * How a `@since` tag dates a declaration: the declaration's own tag ([ApiDeclaration.ownTag]),
 * or the own tag, else the one of the closest container that has one ([ApiDeclaration.status]).
 */
internal sealed class SinceTagStatus {
    class Tagged(val availability: ApiAvailability) : SinceTagStatus()

    object Untagged : SinceTagStatus()

    /**
     * A malformed tag, or one naming a release newer than the current ones:
     * it is reported, and the declaration is left as the changelogs record it.
     */
    object Invalid : SinceTagStatus()
}

/** The content lines of the declaration's KDoc, without the comment markers and the leading asterisks. */
private fun KtDeclaration.kdocLines(): List<String> {
    val kdoc = docComment ?: return emptyList()
    return kdoc.text.lines().map { it.trim().removePrefix("/**").removeSuffix("*/").trim().removePrefix("*").trim() }
}

/** Whether the declaration's KDoc has a `@since` tag, wherever it is. */
internal fun KtDeclaration.hasSinceTag(): Boolean = kdocLines().any { it.startsWith(SINCE_TAG) }

/**
 * Returns the declaration's own `@since` tag, checked against [current], the releases the current branch is bundled into.
 * A malformed or too new tag is reported to [problems] and is [SinceTagStatus.Invalid]; a misplaced one is reported and still counts;
 * of several tags, the last one counts.
 */
internal fun KtDeclaration.sinceTag(current: ApiAvailability, problems: SinceTagProblemSink): SinceTagStatus {
    val lines = kdocLines()
    val tagIndices = lines.indices.filter { lines[it].startsWith(SINCE_TAG) }
    if (tagIndices.isEmpty()) return SinceTagStatus.Untagged

    if (tagIndices.size > 1) {
        problems.register(SinceTagProblem.RepeatedTag(presentableName()))
    }
    val tagIndex = tagIndices.last()
    val content = lines[tagIndex].removePrefix(SINCE_TAG).trim()

    if (lines.drop(tagIndex + 1).any { it.isNotEmpty() }) {
        problems.register(SinceTagProblem.TagNotLast(presentableName()))
    }
    val precedingLines = lines.take(tagIndex)
    if (precedingLines.any { it.isNotEmpty() } && precedingLines.last().isNotEmpty()) {
        problems.register(SinceTagProblem.TagWithoutEmptyLine(presentableName()))
    }

    val match = TAG_CONTENT_REGEX.matchEntire(content)
    val kotlin = match?.let { Product.KOTLIN.parseVersion(it.groupValues[1]) }
    val intellij = match?.let { Product.INTELLIJ_IDEA.parseVersion(it.groupValues[2]) }
    if (kotlin == null || intellij == null) {
        problems.register(SinceTagProblem.MalformedTag(presentableName(), content))
        return SinceTagStatus.Invalid
    }
    val availability = ApiAvailability(kotlin, intellij)
    val isTooNew = reportIfNewerThanCurrent(Product.KOTLIN, availability.kotlin, current, problems) or
            reportIfNewerThanCurrent(Product.INTELLIJ_IDEA, availability.intellij, current, problems)
    return if (isTooNew) SinceTagStatus.Invalid else SinceTagStatus.Tagged(availability)
}

/** Reports a version newer than the current release of the product and returns whether it is. */
private fun KtDeclaration.reportIfNewerThanCurrent(
    product: Product,
    version: Version,
    current: ApiAvailability,
    problems: SinceTagProblemSink,
): Boolean {
    val currentVersion = current.versionOf(product)
    if (version <= currentVersion) return false

    problems.register(SinceTagProblem.TooNewTag(presentableName(), product, version, currentVersion))
    return true
}

/**
 * Plans the `@since` tags to insert for [declarations] and returns them by file, each with its declaration.
 * [recorded] holds, by changelog id, the releases in which the reconciled changelogs record a declaration as added.
 * The redundant tags, and the properties of a public primary constructor recorded later than their class
 * (they cannot carry a tag: the tag of the class has to advance), are reported to [problems].
 *
 * A top-level declaration always gets its tag,
 * a member only when its releases differ from the ones it inherits (see [EffectiveAvailabilities]).
 */
internal fun planTagInsertions(
    declarations: List<ApiDeclaration>,
    recorded: Map<DeclarationId, ApiAvailability>,
    problems: SinceTagProblemSink,
): Map<File, List<CodebaseDeclarationKDocTag>> {
    val effective = EffectiveAvailabilities(recorded)
    val insertions = sortedMapOf<File, MutableList<CodebaseDeclarationKDocTag>>()
    for (declaration in declarations) {
        val inherited = declaration.container?.let(effective::of)
        val ownTag = declaration.ownTag
        if (ownTag is SinceTagStatus.Tagged && ownTag.availability == inherited) {
            problems.register(SinceTagProblem.RedundantTag(declaration.presentableName, ownTag.availability))
        }
        if (ownTag != SinceTagStatus.Untagged || declaration.status == SinceTagStatus.Invalid) continue
        val releases = declaration.id?.let(recorded::get)
        if (releases == null) {
            check(declaration.id == null || declaration.status != SinceTagStatus.Untagged) {
                "${declaration.presentableName} is untagged, but the changelogs do not record it"
            }
            continue
        }
        if (declaration.container != null && releases == inherited) continue
        if (declaration.canCarryTag) {
            insertions.getOrPut(declaration.file) { mutableListOf() } +=
                CodebaseDeclarationKDocTag(declaration.declaration, "$SINCE_TAG $releases")
        } else {
            problems.register(SinceTagProblem.ConstructorPropertyAddedLater(declaration.presentableName, releases))
        }
    }
    return insertions
}

/**
 * The releases a declaration is available since once the missing tags are in: the ones of a valid tag of its own;
 * unknown (`null`) when the status of the declaration is invalid, even if the changelogs record it;
 * the [recorded] ones otherwise, or else the ones its container is available since.
 */
private class EffectiveAvailabilities(private val recorded: Map<DeclarationId, ApiAvailability>) {
    private val cache = HashMap<ApiDeclaration, ApiAvailability?>()

    fun of(declaration: ApiDeclaration): ApiAvailability? {
        if (declaration in cache) return cache.getValue(declaration)
        val ownTag = declaration.ownTag
        val availability = when {
            ownTag is SinceTagStatus.Tagged -> ownTag.availability
            declaration.status == SinceTagStatus.Invalid -> null
            else -> declaration.id?.let(recorded::get) ?: declaration.container?.let(::of)
        }
        cache[declaration] = availability
        return availability
    }
}
