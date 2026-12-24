/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.test

import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer

object KaptTestDirectives : SimpleDirectivesContainer() {
    val SHOW_PROCESSOR_STATS by directive("Enables SHOW_PROCESSOR_STATS flag")
    val VERBOSE by directive("Enables VERBOSE flag")
    val INFO_AS_WARNINGS by directive("Enables INFO_AS_WARNINGS flag")
    val USE_LIGHT_ANALYSIS by directive("Enables USE_LIGHT_ANALYSIS flag")
    val CORRECT_ERROR_TYPES by directive("Enables CORRECT_ERROR_TYPES flag")
    val DUMP_DEFAULT_PARAMETER_VALUES by directive("Enables DUMP_DEFAULT_PARAMETER_VALUES flag")
    val MAP_DIAGNOSTIC_LOCATIONS by directive("Enables MAP_DIAGNOSTIC_LOCATIONS flag")
    val STRICT by directive("Enables STRICT flag")
    val INCLUDE_COMPILE_CLASSPATH by directive("Enables INCLUDE_COMPILE_CLASSPATH flag")
    val INCREMENTAL_APT by directive("Enables INCREMENTAL_APT flag")
    val STRIP_METADATA by directive("Enables STRIP_METADATA flag")
    val HEADER_MODE by directive("Enables HEADER_MODE flag")
    val CLASSFILE_APT by directive("Enables CLASSFILE_APT flag")

    val NON_EXISTENT_CLASS by directive("Generate stub for class error.NonExistentClass")
    val EXPECTED_ERROR by stringDirective("The following error is expected in this test", multiLine = true)
    val INJECT_FIELD_TYPE_ANNOTATION by stringDirective(
        "Inject a field type annotation to a compiled class: class internal name | field name | type path | annotation descriptor | visibility"
    )
    val INJECT_PARAMETER_TYPE_ANNOTATION by stringDirective(
        "Inject a method parameter type annotation for vararg stub-conversion tests. KT-77762 duplicates backend-emitted type annotations, " +
                "so injection is needed to test distinct vararg array levels: " +
                "class internal name | method name | parameter index | type path | annotation descriptor | visibility"
    )
    val INJECT_EXCEPTION_TYPE_ANNOTATION by stringDirective(
        "Inject a method exception type annotation: class internal name | method name | exception index | " +
                "type path | annotation descriptor | visibility"
    )
    val STUB_GENERATION_SCHEME by stringDirective("Sets stub generation scheme: direct or jtree")
    val SKIP_CLASSFILE_APT by stringDirective(
        "Skips a test method in the CLASSFILE_APT integration runner: '<test method>: <reason>'",
        multiLine = true,
    )
    val MIN_JAVA_VERSION by valueDirective("Skips the test on an older JVM, e.g. one whose javac cannot parse the stubs", parser = String::toIntOrNull)

    val IGNORE_COLLECTION_LITERALS_RESOLUTION by directive(
        "Suppresses failures in the runner which enables '${LanguageFeature.CollectionLiteralsBasedAnnotationResolution.name}'"
    )

    val flagDirectives = listOf(
        SHOW_PROCESSOR_STATS, VERBOSE, INFO_AS_WARNINGS, USE_LIGHT_ANALYSIS, CORRECT_ERROR_TYPES,
        DUMP_DEFAULT_PARAMETER_VALUES, MAP_DIAGNOSTIC_LOCATIONS, STRICT, INCLUDE_COMPILE_CLASSPATH,
        INCREMENTAL_APT, STRIP_METADATA, HEADER_MODE, CLASSFILE_APT,
    )
}
