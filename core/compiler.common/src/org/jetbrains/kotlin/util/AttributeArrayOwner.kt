/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import kotlin.reflect.KClass

/**
 * A mutable attribute storage based on [ArrayMap]. It is optimized for the efficient storage and access of a small number of attributes,
 * and it is suitable for classes with many instances.
 *
 * Attributes which never change after construction should use [ImmutableAttributeArrayOwner] instead.
 *
 * The attributes are stored in an [ImmutableArrayMap], which is replaced on every write ([registerComponent]/[removeComponent]). Unlike
 * components in [ComponentArrayOwner], attributes can be removed.
 *
 * Read access is thread **safe**, also concurrently with writes: a reader always sees a consistent snapshot of the attributes, because
 * the map itself is never changed.
 *
 * Write access is thread **unsafe**: concurrent writes may lose each other's updates, even for different attributes, because each write
 * replaces the whole map. Also, there is no guarantee that other threads see a write without additional synchronization.
 */
abstract class AttributeArrayOwner<K : Any, T : Any> : AbstractMutableArrayMapOwner<K, T> {
    private var map: ImmutableArrayMap<T>

    final override val arrayMap: ArrayMap<T>
        get() = map

    constructor() {
        map = ImmutableArrayMap.empty()
    }

    /**
     * Creates an owner with the same attributes as [other]. The owners share the immutable map, so later writes to one owner don't
     * affect the other.
     */
    protected constructor(other: AttributeArrayOwner<K, T>) {
        map = other.map
    }

    final override fun registerComponent(keyQualifiedName: String, value: T) {
        val id = typeRegistry.getId(keyQualifiedName)
        map = map.plus(id, value)
    }

    protected fun removeComponent(tClass: KClass<out K>) {
        val id = typeRegistry.getId(tClass)
        map = map.minus(id)
    }
}
