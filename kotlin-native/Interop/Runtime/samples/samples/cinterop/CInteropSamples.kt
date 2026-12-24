/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package samples.cinterop

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.alloc
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.cstr
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value

class CInteropSamples {
    fun memScoped() {
        val answer = memScoped {
            val slot = alloc<IntVar>()
            slot.value = 42
            slot.value
        }
        println(answer)
    }

    fun alloc() {
        memScoped {
            val slot = alloc<IntVar>()
            slot.value = 7
            println(slot.value)
        }
    }

    fun cstr() {
        memScoped {
            val cString = "Kotlin".cstr.ptr
            println(cString.toKString())
        }
    }

    fun toKString() {
        memScoped {
            val cString = "Native".cstr.ptr
            println(cString.toKString())
        }
    }

    fun stableRef() {
        val greeting = "hello"
        val handle = StableRef.create(greeting)
        try {
            val pointer = handle.asCPointer()
            val restored = pointer.asStableRef<String>().get()
            println(restored)
        } finally {
            handle.dispose()
        }
    }

    fun staticCFunction() {
        val callback = staticCFunction(::answer)
        println(callback.invoke())
    }

    fun autoreleasepool() {
        val length = autoreleasepool {
            "pool".length
        }
        println(length)
    }
}

private fun answer(): Int = 42
