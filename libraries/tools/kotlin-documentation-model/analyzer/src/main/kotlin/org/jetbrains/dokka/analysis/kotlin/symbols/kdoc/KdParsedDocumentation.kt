/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.dokka.analysis.kotlin.symbols.kdoc

import org.jetbrains.dokka.DokkaConfiguration
import org.jetbrains.dokka.model.Documentable
import org.jetbrains.kotlin.documentation.KdDocumentationNode

/** Documentation content and block tags produced by the KDM documentation providers. */
internal data class KdParsedDocumentation(
    val content: List<KdDocumentationNode> = emptyList(),
    val tags: List<KdDocumentationNode.Tag> = emptyList(),
)

/** The KDM documentation of a Documentable in the given source set. */
internal fun Documentable.kdDocumentationIn(sourceSet: DokkaConfiguration.DokkaSourceSet): KdParsedDocumentation =
    documentation[sourceSet] ?: KdParsedDocumentation()
