/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.test.assertTrue

@JvmGradlePluginTests
@DisplayName("KGP shaded dependencies")
@MustRunOnChangesInGradle
class ShadedDepsIT : KGPBaseTest() {

    // KT-92601
    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.MAX_SUPPORTED)
    @DisplayName("Shaded org.tukaani.xz is loaded from its Java 9 multi-release variant")
    fun shadedXzUsesJava9MultiReleaseClasses(gradleVersion: GradleVersion) {
        project("empty", gradleVersion) {
            plugins { kotlin("jvm") }
            val usesJava9Variant = buildScriptReturn {
                KotlinProjectExtension::class.java.classLoader
                    .loadClass("org.jetbrains.kotlin.org.tukaani.xz.common.ByteArrayView")
                    .declaredFields.any { it.type.name == "java.lang.invoke.VarHandle" }
            }.buildAndReturn()
            assertTrue(
                usesJava9Variant,
                "KGP loaded the Java 8 variant of shaded org.tukaani.xz ByteArrayView; META-INF/versions/9 is ignored " +
                        "because the KGP jar manifest lacks 'Multi-Release: true'"
            )
        }
    }
}
