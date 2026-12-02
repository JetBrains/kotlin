/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.utils

class Ref<T : Any>(private var value: T?) {
    companion object {
        @JvmStatic
        fun <T : Any> create(): Ref<T> = Ref()
    }

    constructor() : this(value = null)

    fun get(): T {
        return requireNotNull(value)
    }

    fun set(value: T) {
        this.value = value
    }

    fun isInitialized(): Boolean {
        return value != null
    }
}
