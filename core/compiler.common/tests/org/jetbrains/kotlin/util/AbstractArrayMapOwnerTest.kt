/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

/**
 * The base of the [ArrayMap] owner tests, with shared keys and helpers.
 */
abstract class AbstractArrayMapOwnerTest {
    protected interface Key
    protected class K0 : Key
    protected class K1 : Key
    protected class K2 : Key
    protected class K3 : Key
    protected class K4 : Key
    protected class K5 : Key
    protected class K6 : Key
    protected class K7 : Key

    protected object Registry : TypeRegistry<Key, Any>() {
        /**
         * The keys in ascending order of their indices.
         *
         * The keys are registered in this scrambled order when the registry is initialized, so that their index order differs from their
         * declaration order in [allKeys] and from the insertion orders used by the tests. Otherwise, the tests could miss a map which
         * iterates in insertion order instead of index order.
         */
        val keysByIndex: List<KClass<out Key>> =
            listOf(K5::class, K2::class, K7::class, K0::class, K3::class, K6::class, K1::class, K4::class)

        init {
            for ([expectedIndex, key] in keysByIndex.withIndex()) {
                check(getId(key) == expectedIndex) { "The keys must be registered before any other key." }
            }
        }

        override fun ConcurrentHashMap<String, Int>.customComputeIfAbsent(key: String, compute: (String) -> Int): Int =
            computeIfAbsent(key, compute)
    }

    /**
     * All keys in declaration order. Eight keys are enough to reach every [ImmutableArrayMap] representation.
     */
    protected val allKeys: List<KClass<out Key>> =
        listOf(K0::class, K1::class, K2::class, K3::class, K4::class, K5::class, K6::class, K7::class)

    protected val KClass<out Key>.index: Int
        get() = Registry.getId(this)

    /**
     * The [ImmutableArrayMap] representation for a map with [size] entries.
     */
    internal fun expectedRepresentation(size: Int): KClass<out ImmutableArrayMap<*>> = when (size) {
        0 -> EmptyImmutableArrayMap::class
        1 -> OneElementImmutableArrayMap::class
        2 -> TwoElementImmutableArrayMap::class
        3, 4 -> SmallImmutableArrayMap::class
        else -> LargeImmutableArrayMap::class
    }

    /**
     * Renders the [entries] in ascending index order, e.g. `{K5=a, K2=b}`, for assertion messages.
     */
    protected fun renderEntries(entries: Map<KClass<out Key>, Any>): String =
        Registry.keysByIndex.filter { it in entries }.joinToString(prefix = "{", postfix = "}") { "${it.simpleName}=${entries[it]}" }
}
