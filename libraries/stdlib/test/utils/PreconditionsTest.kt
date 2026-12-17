/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package test.utils

import kotlin.test.*

class PreconditionsTest() {

    @Test fun passingRequire() {
        require(true)

        var called = false
        require(true) { called = true; "some message" }
        assertFalse(called)
    }

    @Test fun failingRequire() {
        val error = assertFailsWith<IllegalArgumentException> {
            require(false)
        }
        assertNotNull(error.message)
    }

    @Test fun failingRequireWithLazyMessage() {
        val error = assertFailsWith<IllegalArgumentException> {
            require(false) { "Hello" }
        }
        assertEquals("Hello", error.message)
    }

    @Test fun passingCheck() {
        check(true)

        var called = false
        check(true) { called = true; "some message" }
        assertFalse(called)
    }

    @Test fun failingCheck() {
        val error = assertFailsWith<IllegalStateException> {
            check(false)
        }
        assertNotNull(error.message)
    }

    @Test fun failingCheckWithLazyMessage() {
        val error = assertFailsWith<IllegalStateException> {
            check(false) { "Hello" }
        }
        assertEquals("Hello", error.message)
    }

    @Test fun requireNotNull() {
        val s1: String? = "S1"
        val r1: String = requireNotNull(s1)
        assertEquals("S1", r1)
    }

    @Test fun requireNotNullFails() {
        assertFailsWith<IllegalArgumentException> {
            val s2: String? = null
            requireNotNull(s2)
        }
    }

    @Test fun requireNotNullWithLazyMessage() {
        val error = assertFailsWith<IllegalArgumentException> {
            val obj: Any? = null
            requireNotNull(obj) { "Message" }
        }
        assertEquals("Message", error.message)

        var lazyCalled: Boolean = false
        requireNotNull("not null") {
            lazyCalled = true
            "Message"
        }
        assertFalse(lazyCalled, "Message is not evaluated if the condition is met")
    }

    @Test fun requireNotError() {
        val s1: String | RichError = "S1"
        val r1: String = requireNotError(s1)
        assertEquals("S1", r1)
        assertSame(r1, s1)
    }

    @Test fun requireNotErrorContract() {
        val s1: String | RichError = "S1"
        requireNotError(s1)
        assertEquals(2, s1.length) // will not compile without the `implies (value is NonError?)` contract
    }

    @Test fun requireNotErrorFails() {
        val error = MyRichError()
        assertFailsWith<IllegalArgumentException> {
            val s2: String | RichError = error
            requireNotError(s2)
        }.apply {
            assertIs<RichErrorException>(cause).let {
                assertSame(error, it.error)
            }
        }
    }

    @Test fun requireNotErrorWithLazyMessage() {
        var lazyCalled: Boolean = false
        val s1: String | RichError = "S1"
        val r1: String = requireNotError(s1) {
            lazyCalled = true
            "Message"
        }
        assertEquals("S1", r1)
        assertSame(r1, s1)
        assertFalse(lazyCalled)
    }

    @Test fun requireNotErrorWithLazyMessageContract() {
        var lazyCalled: Boolean = false
        val s1: String | RichError = "S1"
        requireNotError(s1) {
            lazyCalled = true
            "Message"
        }
        assertEquals(2, s1.length)
        assertFalse(lazyCalled)
    }

    @Test fun requireNotErrorWithLazyMessageFails() {
        val error = MyRichError()
        assertFailsWith<IllegalArgumentException> {
            val s2: String | MyRichError = error
            requireNotError(s2) {
                assertEquals(3, it.foo())
                "Message <$it>"
            }
        }.apply {
            assertIs<RichErrorException>(cause).let {
                assertSame(error, it.error)
            }
            assertEquals("Message <MyRichErrorString>", message)
        }
    }

    @Test fun checkNotNull() {
        val s1: String? = "S1"
        val r1: String = checkNotNull(s1)
        assertEquals("S1", r1)
    }

    @Test fun checkNotNullFails() {
        assertFailsWith<IllegalStateException> {
            val s2: String? = null
            checkNotNull(s2)
        }
    }

    @Test fun checkNotError() {
        val s1: String | RichError = "S1"
        val r1: String = checkNotError(s1)
        assertEquals("S1", r1)
        assertSame(r1, s1)
    }

    @Test fun checkNotErrorContract() {
        val s1: String | RichError = "S1"
        checkNotError(s1)
        assertEquals(2, s1.length) // will not compile without the `implies (value is NonError?)` contract
    }

    @Test fun checkNotErrorFails() {
        val error = MyRichError()
        assertFailsWith<IllegalStateException> {
            val s2: String | RichError = error
            checkNotError(s2)
        }.apply {
            assertIs<RichErrorException>(cause).let {
                assertSame(error, it.error)
            }
        }
    }

    @Test fun checkNotErrorWithLazyMessage() {
        var lazyCalled: Boolean = false
        val s1: String | RichError = "S1"
        val r1: String = checkNotError(s1) {
            lazyCalled = true
            "Message"
        }
        assertEquals("S1", r1)
        assertSame(r1, s1)
        assertFalse(lazyCalled)
    }

    @Test fun checkNotErrorWithLazyMessageContract() {
        var lazyCalled: Boolean = false
        val s1: String | RichError = "S1"
        checkNotError(s1) {
            lazyCalled = true
            "Message"
        }
        assertEquals(2, s1.length)
        assertFalse(lazyCalled)
    }

    @Test fun checkNotErrorWithLazyMessageFails() {
        val error = MyRichError()
        assertFailsWith<IllegalStateException> {
            val s2: String | MyRichError = error
            checkNotError(s2) {
                assertEquals(3, it.foo())
                "Message <$it>"
            }
        }.apply {
            assertIs<RichErrorException>(cause).let {
                assertSame(error, it.error)
            }
            assertEquals("Message <MyRichErrorString>", message)
        }
    }

    @Test fun error() {
        val error = assertFailsWith<IllegalStateException> {
            error("There was a problem")
        }
        assertEquals("There was a problem", error.message)
    }

    private error class MyRichError {
        override fun toString() = "MyRichErrorString"
        fun foo(): Int = 3
    }
}