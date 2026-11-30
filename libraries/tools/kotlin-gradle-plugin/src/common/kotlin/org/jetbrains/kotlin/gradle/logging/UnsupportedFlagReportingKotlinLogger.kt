/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.logging

import org.jetbrains.kotlin.buildtools.api.KotlinLogger

private val UNSUPPORTED_FLAG = "Flag is not supported by this version of the compiler: '(.+)'\\.".toRegex()

internal class UnsupportedFlagReportingKotlinLogger : KotlinLogger {
    private val unsupportedFlags = mutableSetOf<String>()

    override val isDebugEnabled: Boolean
        get() = false

    override fun error(msg: String, throwable: Throwable?) {}

    fun extractUnsupportedFlags(): Set<String> = unsupportedFlags.toSet()

    override fun warn(msg: String, throwable: Throwable?) {
        collectUnsupportedFlag(msg)
    }

    override fun info(msg: String) {
        collectUnsupportedFlag(msg)
    }

    override fun debug(msg: String) {}

    override fun lifecycle(msg: String) {}

    private fun collectUnsupportedFlag(msg: String) {
        UNSUPPORTED_FLAG.find(msg)?.groupValues?.get(1)?.let { unsupportedFlags.add(it) }
    }
}
