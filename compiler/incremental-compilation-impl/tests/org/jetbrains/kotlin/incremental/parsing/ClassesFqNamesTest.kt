/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.parsing

import org.jetbrains.kotlin.utils.FileUtilKt
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File

class ClassesFqNamesTest {
    private lateinit var workingDir: File

    @BeforeEach
    fun setUp() {
        workingDir = FileUtilKt.createTempDirectory("ClassesFqNamesTest", suffix = null)
    }

    @AfterEach
    fun tearDown() {
        workingDir.deleteRecursively()
    }

    @Test
    fun testSingleClass() {
        doTest(
            setOf("test.Foo"),
            """
                package test

                class Foo""".trimIndent()
        )
    }

    @Test
    fun testComplexPackage() {
        doTest(
            setOf("foo.bar.юникод.Foo"),
            """
                // package simpleComment
                package foo . bar . `юникод`
                /*
                    package multiLineComment
                */

                class Foo""".trimIndent()
        )
    }

    @Test
    fun testDifferentTypeOfClasses() {
        doTest(
            setOf("test.C", "test.I", "test.O", "test.E", "test.A"),
            """
                package test

                class C
                interface I
                object O
                enum class E
                annotation class A
                typealias T""".trimIndent()
        )
    }

    @Test
    fun testLocalClass() {
        doTest(
            setOf("test.Foo"),
            """
                package test

                fun f() {
                    class Fizz
                }

                class Foo {
                    fun m() {
                        class Buzz
                    }
                }""".trimIndent()
        )
    }

    @Test
    fun testMultipleClasses() {
        doTest(
            setOf("test.Fizz", "test.Buzz"),
            """
                package test

                class Fizz
                class Buzz""".trimIndent()
        )
    }

    @Test
    fun testInnerClasses() {
        doTest(
            setOf("test.Foo", "test.Foo.Fizz", "test.Foo.Buzz"),
            """
                package test

                class Foo {
                    class Fizz
                    class Buzz
                }""".trimIndent()
        )
    }

    @Test
    fun testObject() {
        doTest(
            setOf("test.Foo", "test.Foo.Fizz", "test.Bar", "test.Bar.Buzz"),
            """
                package test

                object Foo {
                    class Fizz
                }
                
                class Bar {
                    object Buzz
                }""".trimIndent()
        )
    }

    private fun doTest(expectedClasses: Set<String>, code: String) {
        val testKt = File(workingDir, "test.kt")
        testKt.writeText(code)

        val expected = expectedClasses.sorted().joinToString("\n")
        val actual = classesFqNames(setOf(testKt)).sorted().joinToString("\n")
        assertEquals(expected, actual)
    }
}
