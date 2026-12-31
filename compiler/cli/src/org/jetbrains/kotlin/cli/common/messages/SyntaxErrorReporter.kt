/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.common.messages

import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity.ERROR

object SyntaxErrorReporter {
    fun reportSpecialErrors(
        hasIncompatibleClasses: Boolean,
        hasPrereleaseClasses: Boolean,
        hasUnstableClasses: Boolean,
        messageCollector: MessageCollector,
    ) {
        if (hasIncompatibleClasses) {
            messageCollector.report(
                ERROR,
                "Incompatible classes were found in dependencies that could not be read by this version of the compiler. " +
                        "Consider updating the compiler version, removing the classes from the classpath, or using '-Xskip-metadata-version-check' to suppress this error."
            )
        }

        if (hasPrereleaseClasses) {
            messageCollector.report(
                ERROR,
                "Pre-release declarations were found in dependencies. Please exclude the dependencies with such declarations " +
                        "and recompile with a release compiler, or use '-Xskip-prerelease-check' to suppress errors. " +
                        "Note that in the latter case the compiled declarations will also be marked as pre-release."
            )
        }

        if (hasUnstableClasses) {
            messageCollector.report(
                ERROR,
                "Classes compiled by an unstable version of the Kotlin compiler were found in dependencies. " +
                        "Remove them from the classpath or use '-Xallow-unstable-dependencies' to suppress errors"
            )
        }
    }
}
