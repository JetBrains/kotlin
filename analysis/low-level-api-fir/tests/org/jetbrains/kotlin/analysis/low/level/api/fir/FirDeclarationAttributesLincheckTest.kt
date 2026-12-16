/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.low.level.api.fir

import org.jetbrains.kotlin.fir.declarations.FirDeclarationAttributes
import org.jetbrains.kotlin.fir.declarations.FirDeclarationDataKey
import org.jetbrains.kotlin.fir.declarations.FirDeclarationDataRegistry
import org.jetbrains.kotlinx.lincheck.annotations.Operation
import org.jetbrains.kotlinx.lincheck.annotations.Param
import org.jetbrains.kotlinx.lincheck.check
import org.jetbrains.kotlinx.lincheck.paramgen.IntGen
import org.jetbrains.kotlinx.lincheck.strategy.managed.modelchecking.ModelCheckingOptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock

private object TestKey0 : FirDeclarationDataKey()
private object TestKey1 : FirDeclarationDataKey()
private object TestKey2 : FirDeclarationDataKey()
private object TestKey3 : FirDeclarationDataKey()
private object TestKey4 : FirDeclarationDataKey()

private var FirDeclarationAttributes.attribute0: Int? by FirDeclarationDataRegistry.attributesAccessor(TestKey0)
private var FirDeclarationAttributes.attribute1: Int? by FirDeclarationDataRegistry.attributesAccessor(TestKey1)
private var FirDeclarationAttributes.attribute2: Int? by FirDeclarationDataRegistry.attributesAccessor(TestKey2)
private var FirDeclarationAttributes.attribute3: Int? by FirDeclarationDataRegistry.attributesAccessor(TestKey3)
private var FirDeclarationAttributes.attribute4: Int? by FirDeclarationDataRegistry.attributesAccessor(TestKey4)

/**
 * Verifies the linearizability of [FirDeclarationAttributes] with concurrent reads and writes, including concurrent writes of different
 * attributes, which must not lose each other's updates. Five attributes allow the map to switch between all of its representations.
 */
@Param(name = "attribute", gen = IntGen::class, conf = "0:4")
@Param(name = "value", gen = IntGen::class, conf = "0:9")
@ResourceLock(LINCHECK_RESOURCE_LOCK)
class FirDeclarationAttributesLincheckTest {
    private val attributes = FirDeclarationAttributes()

    @Operation
    fun get(@Param(name = "attribute") attribute: Int): Int? = when (attribute) {
        0 -> attributes.attribute0
        1 -> attributes.attribute1
        2 -> attributes.attribute2
        3 -> attributes.attribute3
        else -> attributes.attribute4
    }

    @Operation
    fun set(@Param(name = "attribute") attribute: Int, @Param(name = "value") value: Int) {
        setOrRemove(attribute, value)
    }

    @Operation
    fun remove(@Param(name = "attribute") attribute: Int) {
        setOrRemove(attribute, null)
    }

    /**
     * Reads all attributes at once, which must observe a consistent snapshot.
     */
    @Operation
    fun getAll(): List<Any> = attributes.toList()

    /**
     * Copies the attributes and reads all attributes from the copy, which must observe the attributes at the time of the copy.
     */
    @Operation
    fun copyAndGetAll(): List<Any> = attributes.copy().toList()

    private fun setOrRemove(attribute: Int, value: Int?) {
        when (attribute) {
            0 -> attributes.attribute0 = value
            1 -> attributes.attribute1 = value
            2 -> attributes.attribute2 = value
            3 -> attributes.attribute3 = value
            else -> attributes.attribute4 = value
        }
    }

    @Test
    fun modelCheckingTest() {
        // We run the test with a reduced iteration count. It is still comfortably sized to find issues, but allows the test to finish in
        // seconds rather than minutes.
        ModelCheckingOptions()
            .iterations(20)
            .invocationsPerIteration(1000)
            .check(this::class)
    }
}
