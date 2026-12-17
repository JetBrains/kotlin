/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.utils

import kotlin.test.*

@OptIn(ExperimentalRichErrorApi::class) // TODO: remove once `-Xrich-errors` starts implying this OptIn in the bootstrap compiler
class RichErrorsTest() {

    /* // TODO: uncomment once `ifError` can be invoked
    @Test fun ifErrorOnNonError() {
        val s1: String | MyRichError = "OK"
        var called = false
        val r1 = s1.ifError { called = true }
        assertSame(r1, s1)
        assertFalse(called)
    }

    @Test fun ifErrorReplaceErrorWithNothing() {
        val s1: String | MyRichError = "OK"
        val r1: String = s1.ifError { error("unreached") }
        assertSame(r1, s1)
    }

    @Test fun ifErrorReplaceErrorWithDefaultValue() {
        val s1: String | MyRichError = MyRichError()
        val default: String = "Was an error"
        val r1: String = s1.ifError {
            it.foo()
            assertSame(s1, it)
            default
        }
        assertSame(r1, default)
    }

    @Test fun ifErrorReplaceErrorWithAnotherError() {
        val s1: String | MyRichError = MyRichError()
        val r1: String | MyRichError2 = s1.ifError { MyRichError2() }
        assertIs<MyRichError2>(r1)
    }

    @Test fun ifErrorContracts() {
        val s1: Nothing | MyRichError = MyRichError()
        val uninitialized: Int
        s1.ifError {
            assertEquals(3, s1.foo()) // the receiver is a rich error in `transform`
            uninitialized = 3 // the lambda is invoked AT_MOST_ONCE
            return@ifErrorContracts // ensure `ifError` is `inline`
        }
    }
    */

    @Test fun richErrorExceptionStrings() {
        assertEquals(
            "MyRichErrorMessage",
            RichErrorException(MyRichError()).message
        )
        assertEquals(
            "failure: MyRichErrorMessage",
            RichErrorException(MyRichError(), "failure").message
        )
        /* TODO: add after KT-92899
        assertEquals(
            "kotlin.RichErrorException: MyRichErrorMessage",
            RichErrorException(MyRichError()).toString()
        )
        assertEquals(
            "kotlin.RichErrorException: failure: MyRichErrorMessage",
            RichErrorException(MyRichError(), "failure").toString()
        )
        */
    }

    private error class MyRichError {
        override fun toString() = "MyRichErrorMessage"
        fun foo(): Int = 3
    }

    private error class MyRichError2 {
        fun bar(): Int = 4
    }
}