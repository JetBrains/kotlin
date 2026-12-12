/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.reflect.KClass

/**
 * Tests that [ImmutableAttributeArrayOwner] builds its map from the attributes passed to its constructor.
 */
class ImmutableAttributeArrayOwnerTest : AbstractArrayMapOwnerTest() {
    private class Attribute(val key: KClass<out Key>, val value: String) {
        override fun toString(): String = "${key.simpleName}=$value"
    }

    private class Owner(attributes: List<Attribute>) :
        ImmutableAttributeArrayOwner<Key, Any>(Registry, attributes, { (it as Attribute).key }) {
        val map: ArrayMap<Any> get() = arrayMap

        operator fun get(key: KClass<out Key>): Any? = this[Registry.getId(key)]
    }

    /**
     * Checks that [owner] contains exactly the [expected] attributes, which must be given in ascending index order, in the representation
     * for their number.
     */
    private fun assertContent(expected: List<Attribute>, owner: Owner, context: String) {
        val description = "$context, expected $expected"
        assertEquals(expectedRepresentation(expected.size), owner.map::class) { "Unexpected representation $description" }
        assertEquals(expected, owner.toList()) { "Unexpected attributes $description" }
        for (key in allKeys) {
            assertEquals(expected.find { it.key == key }, owner[key]) { "Unexpected attribute for ${key.simpleName} $description" }
        }
    }

    @Test
    fun containsConstructorAttributes() {
        for (size in 0..allKeys.size) {
            val keys = allKeys.take(size)
            val expected = Registry.keysByIndex.filter { it in keys }.map { Attribute(it, "value of ${it.simpleName}") }

            for (inputOrder in listOf(expected, expected.reversed(), expected.shuffled(Random(size)))) {
                assertContent(expected, Owner(inputOrder), "for an owner created from $inputOrder")
            }
        }
    }

    @Test
    fun laterAttributeWithSameKeyWins() {
        val first = Attribute(K0::class, "first")
        val other = Attribute(K1::class, "other")
        val second = Attribute(K0::class, "second")
        val owner = Owner(listOf(first, other, second))

        val expected = listOf(second, other).sortedBy { it.key.index }
        assertContent(expected, owner, "for an owner created from ${listOf(first, other, second)}")
    }
}
