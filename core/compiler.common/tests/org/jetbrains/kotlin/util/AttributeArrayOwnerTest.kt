/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.reflect.KClass

/**
 * Tests [AttributeArrayOwner] and, through the owner, the [ImmutableArrayMap] representations and the transitions between them. This is
 * the main functionality test of [ImmutableArrayMap], which therefore also exercises the owner's part of the codebase.
 * [ImmutableArrayMapIndexTest] covers the index contract of the map, which owners never violate.
 */
class AttributeArrayOwnerTest : AbstractArrayMapOwnerTest() {
    private class Owner : AttributeArrayOwner<Key, Any> {
        constructor() : super()
        constructor(other: Owner) : super(other)

        override val typeRegistry: TypeRegistry<Key, Any>
            get() = Registry

        val map: ArrayMap<Any> get() = arrayMap

        fun put(key: KClass<out Key>, value: Any) = registerComponent(key, value)

        fun remove(key: KClass<out Key>) = removeComponent(key)

        operator fun get(key: KClass<out Key>): Any? = this[Registry.getId(key)]
    }

    /**
     * Checks that [owner] contains exactly the [expected] entries, in the representation for their number, and that it iterates over
     * them in ascending index order. [context] describes the operations which led to the owner's state.
     */
    private fun assertContent(expected: Map<KClass<out Key>, Any>, owner: Owner, context: String) {
        val description = "$context, expected ${renderEntries(expected)}"
        assertEquals(expected.size, owner.map.size) { "Unexpected size $description" }
        assertEquals(expectedRepresentation(expected.size), owner.map::class) { "Unexpected representation $description" }
        for (key in allKeys) {
            assertEquals(expected[key], owner[key]) { "Unexpected value of ${key.simpleName} $description" }
        }
        val expectedValuesInIndexOrder = Registry.keysByIndex.mapNotNull { expected[it] }
        assertEquals(expectedValuesInIndexOrder, owner.toList()) { "Unexpected iteration order $description" }
    }

    private fun createOwner(keys: List<KClass<out Key>>, value: (KClass<out Key>) -> Any): Pair<Owner, MutableMap<KClass<out Key>, Any>> {
        val owner = Owner()
        val expected = LinkedHashMap<KClass<out Key>, Any>()
        for (key in keys) {
            owner.put(key, value(key))
            expected[key] = value(key)
        }
        return owner to expected
    }

    private fun valueOf(key: KClass<out Key>): String = "value of ${key.simpleName}"

    @Test
    fun growAndShrinkThroughAllRepresentations() {
        val owner = Owner()
        val expected = LinkedHashMap<KClass<out Key>, Any>()
        assertContent(expected, owner, "for a new owner")

        for (key in allKeys) {
            owner.put(key, valueOf(key))
            expected[key] = valueOf(key)
            assertContent(expected, owner, "after growing by putting ${key.simpleName}")
        }

        for (key in allKeys) {
            owner.remove(key)
            expected.remove(key)
            assertContent(expected, owner, "after shrinking by removing ${key.simpleName}")
        }
    }

    @Test
    fun iterationOrderDoesNotDependOnInsertionOrder() {
        for (size in 1..allKeys.size) {
            val keys = allKeys.take(size)
            val insertionOrders = listOf(keys, keys.reversed(), keys.shuffled(Random(size)), Registry.keysByIndex.filter { it in keys })
            for (insertionOrder in insertionOrders) {
                val [owner, expected] = createOwner(insertionOrder, ::valueOf)
                assertContent(expected, owner, "after putting ${insertionOrder.map { it.simpleName }} in this order")
            }
        }
    }

    @Test
    fun replaceKeepsSizeAndPosition() {
        for (size in 1..allKeys.size) {
            val keys = allKeys.take(size)
            for (replacedKey in keys) {
                val [owner, expected] = createOwner(keys) { "old" }
                owner.put(replacedKey, "new")
                expected[replacedKey] = "new"
                assertContent(expected, owner, "after replacing ${replacedKey.simpleName} in a map with $size entries")
            }
        }
    }

    @Test
    fun replaceWithSameValueKeepsMap() {
        for (size in 1..allKeys.size) {
            val keys = allKeys.take(size)
            for (replacedKey in keys) {
                val value = "value"
                val [owner, _] = createOwner(keys) { value }
                val oldMap = owner.map
                owner.put(replacedKey, value)
                assertSame(oldMap, owner.map) {
                    "Replacing ${replacedKey.simpleName} with the same value created a new map with $size entries"
                }
            }
        }
    }

    @Test
    fun removeEachEntry() {
        for (size in 1..allKeys.size) {
            val keys = allKeys.take(size)
            for (removedKey in keys) {
                val [owner, expected] = createOwner(keys, ::valueOf)
                owner.remove(removedKey)
                expected.remove(removedKey)
                assertContent(expected, owner, "after removing ${removedKey.simpleName} from a map with $size entries")
            }
        }
    }

    @Test
    fun removeAbsentKeyIsNoOp() {
        for (size in allKeys.indices) {
            val [owner, expected] = createOwner(allKeys.take(size), ::valueOf)
            owner.remove(allKeys.last())
            assertContent(expected, owner, "after removing the absent ${allKeys.last().simpleName} from a map with $size entries")
        }
    }

    @Test
    fun copiesAreIndependent() {
        for (size in 0..allKeys.size - 2) {
            val [original, expectedOriginal] = createOwner(allKeys.take(size), ::valueOf)

            val copy = Owner(original)
            val expectedCopy = LinkedHashMap(expectedOriginal)
            assertContent(expectedCopy, copy, "for a copy of a map with $size entries")

            // Change both owners in different ways and check after each change that it isn't visible in the other owner.
            val copyOnlyKey = allKeys[size]
            copy.put(copyOnlyKey, "copy only")
            expectedCopy[copyOnlyKey] = "copy only"
            assertContent(expectedCopy, copy, "for the copy after putting ${copyOnlyKey.simpleName} into the copy")
            assertContent(expectedOriginal, original, "for the original after putting ${copyOnlyKey.simpleName} into the copy")

            val originalOnlyKey = allKeys[size + 1]
            original.put(originalOnlyKey, "original only")
            expectedOriginal[originalOnlyKey] = "original only"
            assertContent(expectedOriginal, original, "for the original after putting ${originalOnlyKey.simpleName} into the original")
            assertContent(expectedCopy, copy, "for the copy after putting ${originalOnlyKey.simpleName} into the original")

            if (size > 0) {
                val removedKey = allKeys[0]
                copy.remove(removedKey)
                expectedCopy.remove(removedKey)
                assertContent(expectedCopy, copy, "for the copy after removing ${removedKey.simpleName} from the copy")
                assertContent(expectedOriginal, original, "for the original after removing ${removedKey.simpleName} from the copy")
            }
        }
    }

    @Test
    fun randomOperationsMatchModel() {
        // The operations are random, but the fixed seed makes them the same in every run, so the test is deterministic.
        val random = Random(87817)
        val owner = Owner()
        val model = LinkedHashMap<KClass<out Key>, Any>()

        repeat(20_000) { step ->
            val key = allKeys[random.nextInt(allKeys.size)]
            val operation = if (random.nextBoolean()) {
                owner.put(key, "value $step")
                model[key] = "value $step"
                "putting ${key.simpleName}"
            } else {
                owner.remove(key)
                model.remove(key)
                "removing ${key.simpleName}"
            }
            assertContent(model, owner, "at step $step after $operation")
        }
    }

    @Test
    fun absentIndexReturnsNull() {
        val owner = Owner()
        for (key in allKeys) {
            owner.put(key, valueOf(key))
            // An index which is larger than all registered indices, and one which is negative.
            assertNull(owner[Int.MAX_VALUE])
            assertNull(owner[-1])
        }
    }
}
