/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.types

import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol

/**
 * A [KaClassLikeSymbol] for this [KaType] if the type represents a uniquely resolvable class/object/type alias.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
public val KaType.symbol: KaClassLikeSymbol?
    get() = (this as? KaClassType)?.symbol

/**
 * The [KaType]'s [abbreviated type][KaType.abbreviation], or the type itself if it doesn't have an abbreviated type.
 *
 * A common pattern is to prefer the abbreviated type if it exists, and otherwise take the original type, for example to find the best
 * target for navigation.
 *
 * @since Kotlin 2.1 and IntelliJ IDEA 2024.3
 */
public val KaType.abbreviationOrSelf: KaType
    get() = abbreviation ?: this
