/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer.internal

import org.jetbrains.dokka.links.DRI
import org.jetbrains.dokka.links.PointingToCallableParameters
import org.jetbrains.dokka.links.PointingToContextParameters
import org.jetbrains.dokka.links.PointingToDeclaration
import org.jetbrains.dokka.links.PointingToGenericParameters
import org.jetbrains.dokka.ExperimentalDokkaApi
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.documentation.KdDocumentationElement

/**
 * A [DRI] (Dokka Resource Identifier) already uniquely and deterministically identifies a declaration independently
 * of which source sets it ends up merged into, which is exactly what [KdElementId] needs: the same declaration gets
 * the same ID in every fragment it's accessible from (see `KdFragment`), other than the `actual typealias` case
 * covered by `KdExpectActualMapping`.
 *
 * TODO KT-90192
 */
internal fun DRI.toKdElementId(): KdElementId = KdElementId(toString())

/**
 * Converts a [DRI] to the structured target of a KDM documentation link.
 *
 * Parameter targets are represented structurally instead of being encoded in the opaque [KdElementId] string.
 */
@OptIn(ExperimentalDokkaApi::class)
internal fun DRI.toKdDocumentationLinkTarget(): KdDocumentationElement.Link.Target =
    when (val target = this.target) {
        is PointingToCallableParameters -> KdDocumentationElement.Link.Target.ValueParameter(target.parameterIndex)
        is PointingToContextParameters -> KdDocumentationElement.Link.Target.ContextParameter(target.parameterIndex)
        is PointingToGenericParameters -> KdDocumentationElement.Link.Target.TypeParameter(
            index = target.parameterIndex,
            containerElementId = copy(target = PointingToDeclaration).toKdElementId(),
        )
        else -> KdDocumentationElement.Link.Target.Element(toKdElementId())
    }
