/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalCompilerArgument::class)

package org.jetbrains.kotlin.gradle.unitTests.compilerRunner

import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonJsAndWasmCompilerLinkingArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.JsCompilerLinkingArguments
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JsEcmaVersion
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JsMainCallMode
import org.jetbrains.kotlin.buildtools.api.arguments.enums.SourceMapEmbedSources
import org.jetbrains.kotlin.buildtools.api.arguments.enums.SourceMapNamesPolicy
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.BtaArgumentId
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.BtaArgumentLevel
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.BtaArgumentValue
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpCommonCompilerArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpCommonToolArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJsLinkingArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJvmCompilerArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpMetadataArgumentsBuilder
import org.jetbrains.kotlin.gradle.dsl.JsMainFunctionExecutionMode
import org.jetbrains.kotlin.gradle.dsl.JsModuleKind
import org.jetbrains.kotlin.gradle.dsl.JsSourceMapEmbedMode
import org.jetbrains.kotlin.gradle.dsl.JsSourceMapNamesPolicy
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptionsDefault
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptionsHelper
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerToolOptionsDefault
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerToolOptionsHelper
import org.jetbrains.kotlin.gradle.dsl.KotlinJsCompilerOptionsDefault
import org.jetbrains.kotlin.gradle.dsl.KotlinJsCompilerOptionsHelper
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptionsDefault
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptionsHelper
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformCommonCompilerOptionsDefault
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformCommonCompilerOptionsHelper
import org.jetbrains.kotlin.gradle.util.buildProject
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JsModuleKind as BtaJsModuleKind
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JvmDefaultMode as BtaJvmDefaultMode
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JvmTarget as BtaJvmTarget
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion as BtaKotlinVersion

/**
 * Tests for the generated 'fillBtaCompilerArguments' functions of `Kotlin*CompilerOptionsHelper`.
 */
class GradleOptionsToBtaArgumentsTest {
    private val objects = buildProject().objects

    private fun typedValuesOf(vararg values: Pair<Any, Any?>): Map<BtaArgumentId, BtaArgumentValue> =
        values.associate { BtaArgumentLevel.of(it.first).idOfArgumentKey(it.first) to BtaArgumentValue.encode(it.second) }

    private val defaultToolValues = arrayOf<Pair<Any, Any?>>(
        CommonToolArguments.WERROR to false,
        CommonToolArguments.WEXTRA to false,
        CommonToolArguments.NOWARN to false,
        CommonToolArguments.VERBOSE to false,
    )

    private val defaultCommonValues = arrayOf<Pair<Any, Any?>>(
        CommonCompilerArguments.API_VERSION to null,
        CommonCompilerArguments.LANGUAGE_VERSION to null,
        CommonCompilerArguments.OPT_IN to emptyList<String>(),
        CommonCompilerArguments.PROGRESSIVE to false,
    )

    @Test
    fun `tool options`() {
        val options = objects.newInstance(KotlinCommonCompilerToolOptionsDefault::class.java)
        options.allWarningsAsErrors.set(true)
        options.verbose.set(true)
        options.freeCompilerArgs.addAll("-Xfoo", "-Xbar=1")

        val builder = KgpJvmCompilerArgumentsBuilder().also { KotlinCommonCompilerToolOptionsHelper.fillBtaCompilerArguments(options, it) }

        assertEquals(
            typedValuesOf(
                CommonToolArguments.WERROR to true,
                CommonToolArguments.WEXTRA to false,
                CommonToolArguments.NOWARN to false,
                CommonToolArguments.VERBOSE to true,
            ),
            builder.typedValues,
        )
        assertEquals(listOf(listOf("-Xfoo", "-Xbar=1")), builder.commandLineArguments)
    }

    @Test
    fun `free compiler args are recorded as command-line arguments by the tool helper only`() {
        val options = objects.newInstance(KotlinJvmCompilerOptionsDefault::class.java)

        val withoutFreeArgs = KgpJvmCompilerArgumentsBuilder().also { KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }
        assertEquals(emptyList(), withoutFreeArgs.commandLineArguments)

        options.freeCompilerArgs.addAll("-Xfoo", "-opt-in=a.B")
        val withFreeArgs = KgpJvmCompilerArgumentsBuilder().also { KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }
        assertEquals(listOf(listOf("-Xfoo", "-opt-in=a.B")), withFreeArgs.commandLineArguments)
        assertEquals(withoutFreeArgs.typedValues, withFreeArgs.typedValues)
    }

    @Test
    fun `common options fill the parent tool options too`() {
        val options = objects.newInstance(KotlinCommonCompilerOptionsDefault::class.java)
        options.languageVersion.set(KotlinVersion.KOTLIN_2_3)
        options.apiVersion.set(KotlinVersion.KOTLIN_2_3)
        options.optIn.addAll("a.B", "c.D")
        options.progressiveMode.set(true)
        options.suppressWarnings.set(true)

        val builder = KgpJvmCompilerArgumentsBuilder().also { KotlinCommonCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }

        assertEquals(
            typedValuesOf(
                CommonToolArguments.WERROR to false,
                CommonToolArguments.WEXTRA to false,
                CommonToolArguments.NOWARN to true,
                CommonToolArguments.VERBOSE to false,
                CommonCompilerArguments.API_VERSION to BtaKotlinVersion.V2_3,
                CommonCompilerArguments.LANGUAGE_VERSION to BtaKotlinVersion.V2_3,
                CommonCompilerArguments.OPT_IN to listOf("a.B", "c.D"),
                CommonCompilerArguments.PROGRESSIVE to true,
            ),
            builder.typedValues,
        )
    }

    @Test
    fun `jvm options have the default values`() {
        val options = objects.newInstance(KotlinJvmCompilerOptionsDefault::class.java)

        val builder = KgpJvmCompilerArgumentsBuilder().also { KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }

        assertEquals(
            typedValuesOf(
                *defaultToolValues,
                *defaultCommonValues,
                JvmCompilerArguments.JAVA_PARAMETERS to false,
                JvmCompilerArguments.JVM_DEFAULT to null,
                JvmCompilerArguments.JVM_TARGET to BtaJvmTarget.JVM1_8,
                JvmCompilerArguments.MODULE_NAME to null,
                JvmCompilerArguments.NO_JDK to false,
                JvmCompilerArguments.NO_STDLIB to true,
                JvmCompilerArguments.NO_REFLECT to true,
                JvmCompilerArguments.X_ALLOW_NO_SOURCE_FILES to true,
            ),
            builder.typedValues,
        )
    }

    @Test
    fun `jvm options with configured values`() {
        val options = objects.newInstance(KotlinJvmCompilerOptionsDefault::class.java)
        options.jvmTarget.set(JvmTarget.JVM_17)
        options.jvmDefault.set(JvmDefaultMode.NO_COMPATIBILITY)
        options.javaParameters.set(true)
        options.moduleName.set("my-module")
        options.noJdk.set(true)
        options.languageVersion.set(KotlinVersion.KOTLIN_2_3)

        val builder = KgpJvmCompilerArgumentsBuilder().also { KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }

        assertEquals(BtaJvmTarget.JVM_17, builder[JvmCompilerArguments.JVM_TARGET])
        assertEquals(BtaJvmDefaultMode.NO_COMPATIBILITY, builder[JvmCompilerArguments.JVM_DEFAULT])
        assertEquals(true, builder[JvmCompilerArguments.JAVA_PARAMETERS])
        assertEquals("my-module", builder[JvmCompilerArguments.MODULE_NAME])
        assertEquals(true, builder[JvmCompilerArguments.NO_JDK])
        assertEquals(BtaKotlinVersion.V2_3, builder[CommonCompilerArguments.LANGUAGE_VERSION])
    }

    @Test
    fun `all Gradle enum values are converted to BTA enum values with the same string value`() {
        val options = objects.newInstance(KotlinJvmCompilerOptionsDefault::class.java)

        for (target in JvmTarget.entries) {
            options.jvmTarget.set(target)
            val builder = KgpJvmCompilerArgumentsBuilder().also { KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }
            assertEquals(target.target, builder[JvmCompilerArguments.JVM_TARGET]?.stringValue)
        }

        for (version in KotlinVersion.entries) {
            options.languageVersion.set(version)
            options.apiVersion.set(version)
            val builder = KgpJvmCompilerArgumentsBuilder().also { KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }
            assertEquals(version.version, builder[CommonCompilerArguments.LANGUAGE_VERSION]?.stringValue)
            assertEquals(version.version, builder[CommonCompilerArguments.API_VERSION]?.stringValue)
        }

        for (mode in JvmDefaultMode.entries) {
            options.jvmDefault.set(mode)
            val builder = KgpJvmCompilerArgumentsBuilder().also { KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }
            assertEquals(mode.compilerArgument, builder[JvmCompilerArguments.JVM_DEFAULT]?.stringValue)
        }
    }

    @Test
    fun `js options have the default values`() {
        val options = objects.newInstance(KotlinJsCompilerOptionsDefault::class.java)

        val builder = KgpJsLinkingArgumentsBuilder().also { KotlinJsCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }

        assertEquals(
            typedValuesOf(
                *defaultToolValues,
                *defaultCommonValues,
                CommonJsAndWasmArguments.X_FRIEND_MODULES_DISABLED to false,
                CommonJsAndWasmCompilerLinkingArguments.MAIN to JsMainCallMode.CALL,
                JsCompilerLinkingArguments.MODULE_KIND to null,
                CommonJsAndWasmArguments.IR_OUTPUT_NAME to null,
                CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP to false,
                CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP_EMBED_SOURCES to null,
                CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP_NAMES_POLICY to null,
                CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP_PREFIX to null,
                JsCompilerLinkingArguments.TARGET to JsEcmaVersion.ES5,
                JsCompilerLinkingArguments.X_ES_CLASSES to null,
            ),
            builder.typedValues,
        )
    }

    @Test
    fun `js options with configured values`() {
        val options = objects.newInstance(KotlinJsCompilerOptionsDefault::class.java)
        options.main.set(JsMainFunctionExecutionMode.NO_CALL)
        options.moduleKind.set(JsModuleKind.MODULE_ES)
        options.moduleName.set("my-js-module")
        options.sourceMap.set(true)
        options.sourceMapEmbedSources.set(JsSourceMapEmbedMode.SOURCE_MAP_SOURCE_CONTENT_INLINING)
        options.sourceMapNamesPolicy.set(JsSourceMapNamesPolicy.SOURCE_MAP_NAMES_POLICY_FQ_NAMES)
        options.sourceMapPrefix.set("prefix/")
        options.target.set("es2015")
        options.useEsClasses.set(true)
        options.friendModulesDisabled.set(true)

        val builder = KgpJsLinkingArgumentsBuilder().also { KotlinJsCompilerOptionsHelper.fillBtaCompilerArguments(options, it) }

        assertEquals(JsMainCallMode.NO_CALL, builder[CommonJsAndWasmCompilerLinkingArguments.MAIN])
        assertEquals(BtaJsModuleKind.ES, builder[JsCompilerLinkingArguments.MODULE_KIND])
        assertEquals("my-js-module", builder[CommonJsAndWasmArguments.IR_OUTPUT_NAME])
        assertEquals(true, builder[CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP])
        assertEquals(SourceMapEmbedSources.INLINING, builder[CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP_EMBED_SOURCES])
        assertEquals(SourceMapNamesPolicy.FULLY_QUALIFIED_NAMES, builder[CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP_NAMES_POLICY])
        assertEquals("prefix/", builder[CommonJsAndWasmCompilerLinkingArguments.SOURCE_MAP_PREFIX])
        assertEquals(JsEcmaVersion.ES2015, builder[JsCompilerLinkingArguments.TARGET])
        assertEquals(true, builder[JsCompilerLinkingArguments.X_ES_CLASSES])
        assertEquals(true, builder[CommonJsAndWasmArguments.X_FRIEND_MODULES_DISABLED])
    }

    @Test
    fun `parent helpers accept builders of the more specific levels`() {
        val options = objects.newInstance(KotlinCommonCompilerOptionsDefault::class.java)
        val commonBuilder: KgpCommonCompilerArgumentsBuilder = KgpJvmCompilerArgumentsBuilder()
        val toolBuilder: KgpCommonToolArgumentsBuilder = KgpJsLinkingArgumentsBuilder()

        KotlinCommonCompilerOptionsHelper.fillBtaCompilerArguments(options, commonBuilder)
        KotlinCommonCompilerToolOptionsHelper.fillBtaCompilerArguments(options, toolBuilder)

        assertEquals(typedValuesOf(*defaultToolValues, *defaultCommonValues), commonBuilder.typedValues)
        assertEquals(typedValuesOf(*defaultToolValues), toolBuilder.typedValues)
    }

    @Test
    fun `multiplatform common options fill the parent options`() {
        val options = objects.newInstance(KotlinMultiplatformCommonCompilerOptionsDefault::class.java)
        options.languageVersion.set(KotlinVersion.KOTLIN_2_3)
        options.verbose.set(true)

        val builder = KgpMetadataArgumentsBuilder().also {
            KotlinMultiplatformCommonCompilerOptionsHelper.fillBtaCompilerArguments(options, it)
        }

        assertEquals(
            typedValuesOf(
                CommonToolArguments.WERROR to false,
                CommonToolArguments.WEXTRA to false,
                CommonToolArguments.NOWARN to false,
                CommonToolArguments.VERBOSE to true,
                CommonCompilerArguments.API_VERSION to null,
                CommonCompilerArguments.LANGUAGE_VERSION to BtaKotlinVersion.V2_3,
                CommonCompilerArguments.OPT_IN to emptyList<String>(),
                CommonCompilerArguments.PROGRESSIVE to false,
            ),
            builder.typedValues,
        )
    }
}
