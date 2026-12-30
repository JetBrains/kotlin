/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readLines

/**
 * The property key of a single `gradle.properties` line, or `null` for blank lines and comments.
 * The test infrastructure and test templates use the conventional `key=value` form with optional
 * spaces around the `=`; the key is the text before the first `=`, as values may contain `=`.
 */
internal fun gradlePropertyKeyOfLine(line: String): String? {
    val trimmed = line.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("#")) return null
    return trimmed.substringBefore('=').trim().takeIf { it.isNotEmpty() }
}

/**
 * Property keys present in a `gradle.properties` file; empty if the file doesn't exist.
 */
internal fun Path.gradlePropertyKeys(): Set<String> =
    takeIf { it.exists() }?.readLines()?.mapNotNullTo(LinkedHashSet(), ::gradlePropertyKeyOfLine) ?: emptySet()

/**
 * Fails if [TestProject.mandatoryGradlePropertyKeys] are no longer present in `gradle.properties`.
 * Typical cause: a full-file overwrite such as `gradleProperties.writeText(...)`,
 * which drops the properties the test infrastructure set up (cache redirector, heap dump options, build JDK).
 */
internal fun TestProject.assertMandatoryGradlePropertiesPresent() {
    val missingKeys = mandatoryGradlePropertyKeys - gradleProperties.gradlePropertyKeys()
    if (missingKeys.isNotEmpty()) throw MandatoryGradlePropertiesRemoved(projectName, missingKeys)
}

private class MandatoryGradlePropertiesRemoved(
    val projectName: String,
    val missingKeys: Set<String>,
) : AssertionError(
    buildString {
        appendLine("gradle.properties of test project '$projectName' lost properties that the test infrastructure set up:")
        appendLine("  ${missingKeys.joinToString(", ")}")
        appendLine("Removing them makes builds download dependencies bypassing the cache redirector and fail offline, and lose OOM heap dumps.")
        appendLine("Likely cause: a full-file overwrite such as gradleProperties.writeText(...). Instead:")
        appendLine("  - add a property: gradleProperties.append(\"key=value\")")
        appendLine("  - replace a single property: setGradleProperty(\"key\", \"value\")")
        appendLine("If the test really must remove an infra-set property, subtract the key from TestProject.mandatoryGradlePropertyKeys and explain why in a comment.")
    }
)
