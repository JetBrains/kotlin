/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The target of a documentation link: a declaration or one of its parts. */
@Serializable
sealed class KdDocumentationLinkTarget {
    /**
     * A whole API element.
     *
     * This is a complete [KdElement], such as a declaration or package, as opposed to one of the other
     * [KdDocumentationLinkTarget] variants that identify a part of the declaration whose documentation contains the link.
     *
     * @property elementId the opaque ID of the linked element, resolved in the context of the containing
     *   [KdFragment] or [KdBundle].
     */
    @Serializable
    @SerialName("element")
    data class Element(val elementId: KdElementId) : KdDocumentationLinkTarget()

    /** The extension receiver of the declaration whose documentation contains the link. */
    @Serializable
    @SerialName("receiver")
    data object Receiver : KdDocumentationLinkTarget()

    /**
     * A value parameter of the declaration whose documentation contains the link.
     *
     * @property index the zero-based index of the parameter in the declaration value-parameter list.
     */
    @Serializable
    @SerialName("valueParameter")
    data class ValueParameter(val index: Int) : KdDocumentationLinkTarget()

    /**
     * A context parameter of the declaration whose documentation contains the link.
     *
     * @property index the zero-based index of the parameter in the declaration context-parameter list.
     */
    @Serializable
    @SerialName("contextParameter")
    data class ContextParameter(val index: Int) : KdDocumentationLinkTarget()

    /**
     * A type parameter of an API element.
     *
     * @property index the zero-based index of the parameter in the element type-parameter list.
     * @property containerElementId the element declaring the type parameter.
     */
    @Serializable
    @SerialName("typeParameter")
    data class TypeParameter(
        val index: Int,
        val containerElementId: KdElementId,
    ) : KdDocumentationLinkTarget()
}
