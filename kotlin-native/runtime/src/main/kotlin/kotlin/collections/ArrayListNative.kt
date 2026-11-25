/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.collections

import kotlin.internal.InlineOnly

@InlineOnly
internal actual inline fun arrayListInitialCapacityFor(collection: Collection<*>): Int = 0

@InlineOnly
internal actual inline fun <E> arrayListBackingArrayOrNull(collection: Collection<E>): Array<E>? {
    @Suppress("UNCHECKED_CAST")
    val array = if (collection is AbstractCollection) {
        @Suppress("INVISIBLE_REFERENCE")
        collection.toArray()
    } else {
        collectionToArray(collection)
    } as Array<E>
    return array
}
