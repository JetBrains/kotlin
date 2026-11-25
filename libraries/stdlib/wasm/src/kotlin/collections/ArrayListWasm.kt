/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.collections

import kotlin.internal.InlineOnly

@InlineOnly
internal actual inline fun arrayListInitialCapacityFor(collection: Collection<*>): Int = collection.size

@InlineOnly
internal actual inline fun <E> arrayListBackingArrayOrNull(collection: Collection<E>): Array<E>? = null
