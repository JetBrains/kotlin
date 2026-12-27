/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.blackbox.support.group

import org.jetbrains.kotlin.config.nativeBinaryOptions.GC
import org.jetbrains.kotlin.config.nativeBinaryOptions.GCSchedulerType
import org.jetbrains.kotlin.konan.target.Architecture
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.supportsCoreSymbolication
import org.jetbrains.kotlin.konan.test.blackbox.support.ClassLevelProperty
import org.jetbrains.kotlin.konan.test.blackbox.support.TestDirectives
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.*
import org.jetbrains.kotlin.test.TargetBackend
import org.jetbrains.kotlin.test.directives.CodegenTestDirectives
import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.directives.model.StringDirective
import org.jetbrains.kotlin.test.services.IrCheckersDisabledByTestDirectives
import org.jetbrains.kotlin.test.services.IrCheckersEnabledByTestDirectives

private val TARGET_FAMILY = "targetFamily"
private val TARGET_ARCHITECTURE = "targetArchitecture"
private val IS_APPLE_TARGET = "isAppleTarget"
private val SUPPORTS_CORE_SYMBOLICATION = "targetSupportsCoreSymbolication"
private val CACHE_MODE_NAMES = CacheMode.Alias.entries.map { it.name }
private val TEST_MODE_NAMES = TestMode.entries.map { it.name }
private val OPTIMIZATION_MODE_NAMES = OptimizationMode.entries.map { it.name }
private val GC_TYPE_NAMES = GC.entries.map { it.shortcut.uppercase() }
private val GC_SCHEDULER_NAMES = GCSchedulerType.entries.map { it.name }
private val ALLOCATOR_NAMES = Allocator.entries.map { it.name }
private val THREAD_STATE_CHECKER_NAMES = ThreadStateChecker.entries.map { it.name }
private val FAMILY_NAMES = Family.entries.map { it.name }
private val ARCHITECTURE_NAMES = Architecture.entries.map { it.name }
private val BOOLEAN_NAMES = listOf(true.toString(), false.toString())

internal val List<TargetBackend>.containsNativeOrAny: Boolean
    get() = TargetBackend.NATIVE in this || TargetBackend.ANY in this

internal fun Settings.skipSdkFileCheck(registeredDirectives: RegisteredDirectives): Boolean =
    TestDirectives.FILECHECK_STAGE in registeredDirectives && get<KotlinNativeTargets>().customSdk != null

fun Settings.isIgnoredTarget(registeredDirectives: RegisteredDirectives): Boolean {
    // The expected failures in FileCheck cases apply to the IR comparison. When an SDK only
    // runs the program, both compilation and execution must succeed unless listed by the port.
    if (skipSdkFileCheck(registeredDirectives)) return false
    return isIgnoredWithIGNORE_NATIVE(registeredDirectives) || isIgnoredWithIGNORE_BACKEND(registeredDirectives)
}

// Mimics `InTextDirectivesUtils.isIgnoredTarget(NATIVE, file)` but does not require file contents, but only already parsed directives.
private fun Settings.isIgnoredWithIGNORE_BACKEND(registeredDirectives: RegisteredDirectives): Boolean {
    if (registeredDirectives[CodegenTestDirectives.IGNORE_BACKEND].containsNativeOrAny)
        return true
    if (registeredDirectives[CodegenTestDirectives.IGNORE_BACKEND_K2].containsNativeOrAny)
        return true
    return false
}

internal fun Settings.isIgnoredWithIGNORE_NATIVE(registeredDirectives: RegisteredDirectives) =
    evaluate(registeredDirectives, TestDirectives.IGNORE_NATIVE)

fun Settings.isDisabledNative(registeredDirectives: RegisteredDirectives) =
    evaluate(registeredDirectives, TestDirectives.DISABLE_NATIVE)

// Evaluation of conjunction of boolean expressions like `property1=value1 && property2=value2`.
// Any null element makes whole result as `true`.
internal fun Settings.evaluate(registeredDirectives: RegisteredDirectives, directive: StringDirective): Boolean {
    val directiveValues = registeredDirectives[directive]
    if ((directiveValues.isEmpty() || directiveValues == listOf("")) && directive in registeredDirectives) {
        return true  // Directive without value is treated as unconditional
    }

    directiveValues.forEach {
        val split = it.split("&&")
        val booleanList = split.map {
            val matchResult = "(.+)=(.+)".toRegex().find(it.trim())
                ?: throw AssertionError("Invalid format for IGNORE_NATIVE* directive ($it). Must be <property>=<value>")
            val propName = matchResult.groups[1]?.value
            val [actualValue, supportedValues] = when (propName) {
                ClassLevelProperty.CACHE_MODE.shortName -> get<CacheMode>().alias.name to CACHE_MODE_NAMES
                ClassLevelProperty.TEST_MODE.shortName -> get<TestMode>().name to TEST_MODE_NAMES
                ClassLevelProperty.OPTIMIZATION_MODE.shortName -> get<OptimizationMode>().name to OPTIMIZATION_MODE_NAMES
                ClassLevelProperty.TEST_TARGET.shortName -> get<KotlinNativeTargets>().testTarget.name to null
                ClassLevelProperty.GC_TYPE.shortName -> get<GCType>().gc?.let { it.shortcut.uppercase() to GC_TYPE_NAMES }
                ClassLevelProperty.GC_SCHEDULER.shortName -> get<GCScheduler>().scheduler?.let { it.name to GC_SCHEDULER_NAMES }
                ClassLevelProperty.ALLOCATOR.shortName -> get<Allocator>().name to ALLOCATOR_NAMES
                ClassLevelProperty.USE_THREAD_STATE_CHECKER.shortName -> get<ThreadStateChecker>().name to THREAD_STATE_CHECKER_NAMES
                TARGET_FAMILY -> get<KotlinNativeTargets>().testTarget.family.name to FAMILY_NAMES
                TARGET_ARCHITECTURE -> get<KotlinNativeTargets>().testTarget.architecture.name to ARCHITECTURE_NAMES
                IS_APPLE_TARGET -> get<KotlinNativeTargets>().testTarget.family.isAppleFamily.toString() to BOOLEAN_NAMES
                SUPPORTS_CORE_SYMBOLICATION -> get<KotlinNativeTargets>().testTarget.supportsCoreSymbolication().toString() to BOOLEAN_NAMES
                else -> throw AssertionError("ClassLevelProperty name: $propName is not yet supported in IGNORE_NATIVE* test directives.")
            } ?: (null to null)
            val valueFromTestDirective = matchResult.groups[2]?.value!!
            supportedValues?.let {
                // An SDK can have a target with any family and architecture. Its known failures are listed by the SDK.
                if (actualValue !in it && get<KotlinNativeTargets>().customSdk == null)
                    throw AssertionError("Internal error: Test run value $propName=$actualValue is not in expected supported values: $it")
                if (valueFromTestDirective !in it)
                    throw AssertionError("Test directive `IGNORE_NATIVE*: $propName=$valueFromTestDirective` has unsupported value. Supported are: $it")
            }
            actualValue == valueFromTestDirective
        }
        val matches = booleanList.reduce { a, b -> a && b }
        if (matches)
            return true
    }
    return false
}

fun RegisteredDirectives.collectToggledCheckers(): Pair<Set<String>, Set<String>> {
    val additionalCheckers = IrCheckersEnabledByTestDirectives.filter { it.key in this }.values.toSet()
    val disabledIrCheckers = IrCheckersDisabledByTestDirectives.filter { this[it.key].containsNativeOrAny }.values.toSet()

    return additionalCheckers to disabledIrCheckers
}

