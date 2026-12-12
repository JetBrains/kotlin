/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import kotlin.reflect.KClass

/**
 * An [AbstractArrayMapOwner] for attributes which never change after construction, like the attributes of cone types. Operations which
 * "change" the attributes create a new owner instead.
 *
 * Such owners can have many instances (e.g., tens of thousands of `ConeAttributes`), so the owner keeps its memory footprint minimal: it
 * only holds the [ImmutableArrayMap] of its attributes, which is built in the constructor. For example, the type registry is only passed to
 * the constructor instead of being stored.
 *
 * The map is held in a final field, so an owner is thread safe, and it is fully visible to other threads even if the reference to it is
 * published via a data race.
 *
 * @param typeRegistry The registry which provides the index of each attribute key.
 * @param attributes The attributes of the owner. If two attributes have the same key, the later one wins.
 * @param keyOf Returns the key of an attribute.
 */
abstract class ImmutableAttributeArrayOwner<K : Any, T : Any> protected constructor(
    typeRegistry: TypeRegistry<K, T>,
    attributes: List<T>,
    keyOf: (T) -> KClass<out K>,
) : AbstractArrayMapOwner<K, T>() {
    final override val arrayMap: ArrayMap<T> = ImmutableArrayMap.of(attributes) { typeRegistry.getId(keyOf(it)) }
}
