/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.cli.common.messages

import java.util.*

enum class CompilerMessageSeverity {
    EXCEPTION,
    ERROR,

    /**
     * Combines the semantics of [STRONG_WARNING] and [FIXED_WARNING]:
     * it is not discarded when there are compilation errors,
     * and it does not cause the compilation to fail with `-Werror` flag.
     */
    FIXED_STRONG_WARNING,

    /**
     * Unlike a normal warning, a strong warning is not discarded when there are compilation errors.
     * Use it for problems related to configuration, not the diagnostics.
     */
    STRONG_WARNING,

    /**
     * Warning severity set by `-Xwarning-level=NAME:warning`.
     * Unlike a normal warning it isn't suppressed by `-nowarn` flag
     * and does not cause the compilation to fail with `-Werror` flag
     */
    FIXED_WARNING,
    WARNING,
    INFO,
    LOGGING,

    /**
     * Source to output files mapping messages (e.g A.kt->A.class).
     * It is needed for incremental compilation.
     */
    OUTPUT;

    val isError: Boolean
        get() = this == EXCEPTION || this == ERROR

    val isWarning: Boolean
        get() = this == FIXED_STRONG_WARNING || this == STRONG_WARNING || this == WARNING || this == FIXED_WARNING

    val isRegularWarning: Boolean
        get() = this == STRONG_WARNING || this == WARNING

    val presentableName: String
        get() = when (this) {
            EXCEPTION -> "exception"
            ERROR -> "error"
            FIXED_STRONG_WARNING, STRONG_WARNING, WARNING, FIXED_WARNING -> "warning"
            INFO -> "info"
            LOGGING -> "logging"
            OUTPUT -> "output"
        }

    companion object {
        @JvmField
        val VERBOSE: EnumSet<CompilerMessageSeverity> = EnumSet.of(LOGGING)
    }
}
