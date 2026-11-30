/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A property, in a broad sense: an ordinary Kotlin property, a `const val`, a Java field,
 * or a Java synthetic property (combining Java getter/setter methods into one property).
 * Enum entries are represented by [KdEnumEntry].
 *
 * [getter] and [setter] are `null` for default accessors; see [KdPropertyAccessor].
 * They are always `null` for `const val` and Java fields.
 */
@Serializable
@SerialName("property")
data class KdProperty(
    val name: String,

    val isLateinit: Boolean,
    val isInline: Boolean,
    val isCompanion: Boolean,
    /**
     * Whether this property is declared as `external` in Kotlin or `native` in Java.
     */
    val isExternal: Boolean,

    val isMutable: Boolean,
    /** Whether this property is declared in the primary constructor; also covers a Java record's canonical constructor. */
    val isFromPrimaryConstructor: Boolean,

    val constExpression: KdConstExpression?,
    val getter: KdPropertyAccessor?,
    val setter: KdPropertyAccessor?,

    /** The ID of the equivalent JDK/Kotlin declaration this one is mapped to; only present for some stdlib declarations. */
    val mappedTo: KdElementId?,

    val type: KdType,
    val typeParameters: List<KdTypeParameter>,
    val extensionReceiver: KdExtensionReceiver?,
    val contextParameters: List<KdContextParameter>,

    /** Directly overridden declarations. */
    val overridens: List<KdElementId>,

    /** The visibility of the property; an accessor with a different visibility is a [KdPropertyAccessor.Custom]. */
    val visibility: KdVisibility,
    val modality: KdModality,

    val since: String?,
    val deprecated: KdDeprecated?,
    val annotations: List<KdAnnotation>,
    val documentation: KdDocumentation = KdDocumentation.EMPTY
) : KdElement()

/**
 * The accessor of a property: [KdProperty.getter] or [KdProperty.setter].
 *  `null`      — the default accessor, or one that differs only by its body
 *  [Custom]    — a Kotlin accessor with its own modifiers, visibility, deprecation, throws, or annotations
 *  [Synthetic] — the accessor of a Java synthetic property: a reference to the Java method, stored as a [KdFunction]
 */
@Serializable
sealed class KdPropertyAccessor {
    @Serializable
    @SerialName("custom")
    data class Custom(
        val isInline: Boolean,
        val isExternal: Boolean,

        val visibility: KdVisibility,

        val deprecated: KdDeprecated?,
        val throws: List<KdThrows>,
        val annotations: List<KdAnnotation>,
    ) : KdPropertyAccessor()

    @Serializable
    @SerialName("synthetic")
    data class Synthetic(val functionId: KdElementId) : KdPropertyAccessor()
}
