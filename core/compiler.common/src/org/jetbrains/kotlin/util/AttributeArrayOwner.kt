/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import java.util.concurrent.atomic.AtomicReferenceFieldUpdater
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
 * ### Thread safety
 *
 * Reads and writes are thread safe and linearizable:
 *
 * - A reader always sees a consistent snapshot of the attributes, because the map itself is never changed, and the map field is
 *   volatile, so a reader sees every write that has completed before.
 * - Concurrent writes never lose each other's updates: each write replaces the map with a compare-and-set and retries if another write
 *   came first. If two concurrent writes change the same attribute, the write which is applied last wins.
 *
 * This only guarantees the consistency of the attribute map. Whether an attribute which is written after the owner has been published has
 * the expected value for a reader (e.g., whether it has been computed yet) remains up to the protocol of the attribute, such as resolve
 * phases or locks.
 */
abstract class AttributeArrayOwner<K : Any, T : Any> : AbstractMutableArrayMapOwner<K, T> {
    @Volatile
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
        update { it.plus(id, value) }
    }

    protected fun removeComponent(tClass: KClass<out K>) {
        val id = typeRegistry.getId(tClass)
        update { it.minus(id) }
    }

    /**
     * Atomically replaces the map with the result of [transform]. [transform] may be called multiple times if other writes interfere.
     */
    private inline fun update(transform: (ImmutableArrayMap<T>) -> ImmutableArrayMap<T>) {
        while (true) {
            val oldMap = map
            val newMap = transform(oldMap)
            if (newMap === oldMap || mapUpdater.compareAndSet(this, oldMap, newMap)) return
        }
    }

    private companion object {
        private val mapUpdater = AtomicReferenceFieldUpdater.newUpdater(
            AttributeArrayOwner::class.java,
            ImmutableArrayMap::class.java,
            "map",
        )
    }
}
