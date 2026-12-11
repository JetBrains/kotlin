/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package samples.result

import samples.*

class ResultSamples {

    @Sample
    fun runCatching() {
        val parsed = runCatching { "42".toInt() }
        assertPrints(parsed.getOrThrow(), "42")

        val invalid = runCatching { "not a number".toInt() }
        assertPrints(invalid.isFailure, "true")
    }

    @Sample
    fun mapCatching() {
        val parsed = runCatching { "42".toInt() }
            .mapCatching { it * 2 }
        assertPrints(parsed.getOrThrow(), "84")

        val overflow = runCatching { "not a number".toInt() }
            .mapCatching { it * 2 }
        assertPrints(overflow.isFailure, "true")
    }

    @Sample
    fun fold() {
        val successful = runCatching { "42".toInt() }
        val successMessage = successful.fold(
            onSuccess = { "Parsed $it" },
            onFailure = { "Could not parse: ${it.message}" }
        )
        assertPrints(successMessage, "Parsed 42")

        val failed = runCatching { "not a number".toInt() }
        val failureMessage = failed.fold(
            onSuccess = { "Parsed $it" },
            onFailure = { "Could not parse" }
        )
        assertPrints(failureMessage, "Could not parse")
    }

    @Sample
    fun exceptionOrNull() {
        val successful = runCatching { "42".toInt() }
        assertPrints(successful.exceptionOrNull(), "null")

        val failed = runCatching { "not a number".toInt() }
        assertPrints(failed.exceptionOrNull() is NumberFormatException, "true")
    }

    @Sample
    fun recover() {
        val parsed = runCatching { "42".toInt() }
            .recover { 0 }
        assertPrints(parsed.getOrThrow(), "42")

        val invalid = runCatching { "not a number".toInt() }
            .recover { 0 }
        assertPrints(invalid.getOrThrow(), "0")
    }
}
