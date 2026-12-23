/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(DelicateBuildToolsApi::class)

package org.jetbrains.kotlin.gradle.unitTests.compilerRunner

import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJvmCompilerArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.removeVersionArgument
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.test.assertEquals

class RemoveVersionArgumentTest {

    @ParameterizedTest(name = "typed: {0}, command line: {1}")
    @MethodSource("cases")
    fun `version argument is removed and reported if requested`(
        typedVersion: Boolean?,
        commandLineArguments: List<String>,
        expectedVersionRequested: Boolean,
        expectedCommandLineArguments: List<String>,
    ) {
        val arguments = KgpJvmCompilerArgumentsBuilder().apply {
            if (typedVersion != null) this[CommonToolArguments.VERSION] = typedVersion
            applyCommandLineArguments(commandLineArguments)
        }

        assertEquals(expectedVersionRequested, arguments.removeVersionArgument())
        assertEquals(expectedCommandLineArguments, arguments.commandLineArguments)
        assertEquals(false, arguments.getOrDefault(CommonToolArguments.VERSION, false))
    }

    companion object {
        @JvmStatic
        fun cases(): List<Arguments> = listOf(
            Arguments.of(null, listOf("-Xfoo"), false, listOf("-Xfoo")),
            Arguments.of(true, listOf("-Xfoo"), true, listOf("-Xfoo")),
            Arguments.of(false, emptyList<String>(), false, emptyList<String>()),
            Arguments.of(null, listOf("-Xfoo", "-version", "-Xbar"), true, listOf("-Xfoo", "-Xbar")),
            Arguments.of(null, listOf("-version=true"), true, emptyList<String>()),
            Arguments.of(null, listOf("-version=false"), false, emptyList<String>()),
            Arguments.of(null, listOf("-version", "-version=false"), false, emptyList<String>()),
            Arguments.of(null, listOf("-version=false", "-version"), true, emptyList<String>()),
            Arguments.of(true, listOf("-version=false"), false, emptyList<String>()),
            Arguments.of(null, listOf("-versionx", "-Xversion"), false, listOf("-versionx", "-Xversion")),
        )
    }
}
