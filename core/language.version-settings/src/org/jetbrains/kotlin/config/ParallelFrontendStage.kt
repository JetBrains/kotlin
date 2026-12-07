/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.config

/**
 * A stage of the K2 frontend which is able to process different files of a module in different threads.
 *
 * @see AnalysisFlags.parallelFrontendThreads
 */
enum class ParallelFrontendStage(val argumentValue: String) {
    /** Building of the raw FIR from the light tree. */
    RAW_FIR("raw-fir"),

    /** Resolution phases, which don't jump between the files. */
    RESOLVE("resolve"),

    /** The `IMPLICIT_TYPES_BODY_RESOLVE` phase, where a declaration with an implicit type is resolved once by the thread which claims it. */
    IMPLICIT_TYPES("implicit-types"),

    /** Checkers. */
    CHECKERS("checkers");

    companion object {
        fun fromString(value: String): ParallelFrontendStage? = entries.find { it.argumentValue == value }

        fun availableValues(): String = entries.joinToString(prefix = "{", postfix = "}") { it.argumentValue }
    }
}
