/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.random

import kotlin.math.pow
import kotlin.random.*
import kotlin.test.*

class XorWowRandomImplTest {
    @Test
    fun predefinedSequence() {
        val seed = 1
        val addend = (seed shl 10) xor (seed ushr 4)

        val random: Random = XorWowRandom(seed, 0, 0, 0, 0, addend)

        // differs from reference 0.8178000247146859 because of different double mixing algorithm
        assertEquals(0.817799582443095, random.nextDouble())

        assertEquals(0.8407576507888734, random.nextBits(31) / (2.0.pow(31)))
        assertEquals(533150816, random.nextInt())
    }

    /** The test makes sure that the two-seed constructor cannot be changed unexpectedly */
    @Test
    fun predefinedSequenceFromTwoSeedConstructor() {
        val random = XorWowRandom(seed1 = 112909, seed2 = -479001599)

        assertEquals(0.3712820452655202, random.nextDouble())
        assertEquals(0.7788878940045834, random.nextBits(31) / (2.0.pow(31)))
        assertEquals(-576918071, random.nextInt())
    }

    @Test
    fun constructorInvariantCheck() {
        assertFailsWith<IllegalArgumentException> {
            XorWowRandom(0, 0, 0, 0, 0, 0)
        }
    }
}
