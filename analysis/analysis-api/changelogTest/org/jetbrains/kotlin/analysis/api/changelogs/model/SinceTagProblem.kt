/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.changelogs.model

import com.intellij.openapi.util.Version

/** The KDoc tag that records the releases a declaration is available since. */
internal const val SINCE_TAG = "@since"

private const val TOO_NEW_HINT = "right after a release branch is cut, add an empty '<release>.md' file to both changelog " +
        "directories; otherwise adjust the version of a backported declaration to the release of this branch"

/**
 * A problem of a `@since` tag that the update cannot fix; the [message] says how to fix it by hand.
 * A `declaration` property names the declaration as messages do (see `presentableName`).
 */
internal sealed class SinceTagProblem {
    abstract val message: String

    final override fun toString(): String = message

    /** Of several tags, the last one counts. */
    data class RepeatedTag(val declaration: String) : SinceTagProblem() {
        override val message: String
            get() = "$declaration has more than one '$SINCE_TAG' tag"
    }

    /** The tag still counts. */
    data class TagNotLast(val declaration: String) : SinceTagProblem() {
        override val message: String
            get() = "$declaration: the '$SINCE_TAG' tag has to be the last line of its KDoc, after any other tags"
    }

    /** The tag still counts. */
    data class TagWithoutEmptyLine(val declaration: String) : SinceTagProblem() {
        override val message: String
            get() = "$declaration: the '$SINCE_TAG' tag has to be preceded by an empty line"
    }

    data class MalformedTag(val declaration: String, val content: String) : SinceTagProblem() {
        override val message: String
            get() = "$declaration has a malformed tag '$SINCE_TAG $content'; " +
                    "expected '$SINCE_TAG Kotlin X.Y[.Z] and IntelliJ IDEA YYYY.N', e.g., '$SINCE_TAG Kotlin 2.4 and IntelliJ IDEA 2026.2'"
    }

    /** The tag names a [version] of [product] newer than [currentVersion], the newest file of its changelog. */
    data class TooNewTag(val declaration: String, val product: Product, val version: Version, val currentVersion: Version) :
        SinceTagProblem() {
        override val message: String
            get() = "$declaration has the ${product.displayName} version '${version.toCompactString()}' which is newer than the current " +
                    "'${currentVersion.toCompactString()}', the newest file of '${product.changelogDirectory}'; $TOO_NEW_HINT"
    }

    /** The tag repeats the [availability] the declaration inherits from its container. */
    data class RedundantTag(val declaration: String, val availability: ApiAvailability) : SinceTagProblem() {
        override val message: String
            get() = "$declaration repeats the releases '$availability' inherited from its container; remove the redundant '$SINCE_TAG' tag"
    }

    /** A property of a public primary constructor shares the releases of the class and cannot have a tag of its own. */
    data class ConstructorPropertyWithTag(val declaration: String) : SinceTagProblem() {
        override val message: String
            get() = "$declaration is a property of the public primary constructor and shares the releases of the class; " +
                    "remove the '$SINCE_TAG' tag"
    }

    /** The changelogs record a property of a public primary constructor as added in [availability], later than its class. */
    data class ConstructorPropertyAddedLater(val declaration: String, val availability: ApiAvailability) : SinceTagProblem() {
        override val message: String
            get() = "$declaration is a property of the public primary constructor and shares the releases of the class, but the " +
                    "changelogs record it as added in '$availability'; advance the '$SINCE_TAG' tag of the class"
    }

    /** An implementation detail, or a declaration nested in one, is not meant to be called by users and has no tag. */
    data class ImplementationDetailWithTag(val declaration: String) : SinceTagProblem() {
        override val message: String
            get() = "$declaration is an implementation detail and must not have a '$SINCE_TAG' tag; remove the tag"
    }

    /**
     * The changelog of [product] records a change of [id] in [changedIn], before [taggedVersion], the one its tag names,
     * so the declaration cannot have appeared that late.
     */
    data class TagAfterRecordedChange(val id: DeclarationId, val product: Product, val taggedVersion: Version, val changedIn: Version) :
        SinceTagProblem() {
        override val message: String
            get() = "$id is tagged with ${product.displayName} ${taggedVersion.toCompactString()}, but the changelog records a change " +
                    "of it in ${changedIn.toCompactString()}, so it cannot have appeared later than that; fix the tag or the changelog"
    }

    /** The changelog of [product] records [id] as removed in [removedIn], not before the release its tag names. */
    data class TagNotAfterRemoval(val id: DeclarationId, val product: Product, val removedIn: Version) : SinceTagProblem() {
        override val message: String
            get() = "$id was removed in ${product.displayName} ${removedIn.toCompactString()} according to the changelog; a declaration " +
                    "added again is available since the release it reappears in, so tag it with a later release"
    }
}
