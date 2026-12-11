/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.parcelize.test.services

import org.jetbrains.kotlin.parcelize.test.services.ParcelizeDirectives.ENABLE_PARCELIZE
import org.jetbrains.kotlin.parcelize.test.services.ParcelizeRuntimeClasspathProvider.Companion.JUNIT_GENERATED_TEST_CLASS_FQNAME
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.jvm.JvmBoxMainClassProvider
import org.junit.runner.JUnitCore

class ParcelizeMainClassProvider(testServices: TestServices) : JvmBoxMainClassProvider(testServices) {
    companion object {
        private val properties = listOf(
            "robolectric.classpath",
            "robolectric.offline",
            "robolectric.dependency.dir"
        )

        /**
         * Every box test runs in its own short-lived JVM, and many of them run concurrently. Such a JVM spends most of
         * its life loading and running Robolectric bootstrap code once, so the C2 compiler, the parallel GC and their
         * per-JVM thread pools are pure overhead which only competes for CPU with the other test JVMs.
         */
        private val jvmOptions = listOf(
            "-XX:TieredStopAtLevel=1",
            "-XX:CICompilerCount=1",
            "-XX:+UseSerialGC",
        )
    }

    override fun getMainClassNameAndAdditionalArguments(module: TestModule): List<String> {
        if (ENABLE_PARCELIZE !in module.directives) return emptyList()
        val robolectricProperties = properties
            .map { "-D$it=${System.getProperty(it)}" }
            .toList()
            .toTypedArray()

        return listOfNotNull(
            *jvmOptions.toTypedArray(),
            *robolectricProperties,
            JUnitCore::class.java.name,
            JUNIT_GENERATED_TEST_CLASS_FQNAME
        )
    }
}
