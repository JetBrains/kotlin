/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation.util

import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.SharedApiClassesClassLoader
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.codegen.forTestCompile.TestCompilePaths
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.toPath

const val COMPILER_CLASSPATH_PROPERTY = "kotlin.build-tools-api.test.compilerClasspath"

fun initializeBtaClassloader(customParent: ClassLoader? = null): URLClassLoader {
    val classpath = System.getProperty(COMPILER_CLASSPATH_PROPERTY)
        ?: error("$COMPILER_CLASSPATH_PROPERTY is not set")

    val urls =
        classpath.split(File.pathSeparator)
            .map { File(it).toURI().toURL() }

    return URLClassLoader(urls.toTypedArray(), customParent ?: SharedApiClassesClassLoader())
}

val btaClassloader = initializeBtaClassloader()

val currentKotlinStdlibLocation
    get() = btaClassloader.loadClass(KotlinVersion::class.qualifiedName).protectionDomain.codeSource.location.toURI().toPath()

val currentKotlinJsStdlibKlibLocation
    get() = Paths.get(System.getProperty("kotlin.build-tools-api.test.jsStdlibClasspath"))

val currentKotlinWasmStdlibKlibLocation
    get() = Paths.get(System.getProperty("kotlin.build-tools-api.test.wasmStdlibClasspath"))

val currentKotlinWasmWasiStdlibKlibLocation
    get() = Paths.get(System.getProperty("kotlin.build-tools-api.test.wasmWasiStdlibClasspath"))

val currentKotlinMetadataStdlibKlibLocation
    get() = Paths.get(System.getProperty("kotlin.build-tools-api.test.metadataStdlibClasspath"))

fun KotlinToolchains.unwrap(): KotlinToolchains {
    if (this::class.java.interfaces.any { (it.name == "org.jetbrains.kotlin.buildtools.api.internal.wrappers.KotlinToolchainsWrapper") }) {
        val baseProperty =
            this::class.java.interfaces.first { it.name == "org.jetbrains.kotlin.buildtools.api.internal.wrappers.KotlinToolchainsWrapper" }
                .getDeclaredMethod("getBase").invoke(this)
        return (baseProperty as KotlinToolchains).unwrap()
    }
    return this
}

// Keep the Kotlin/Native properties in sync with the values in kotlin-build-tools-api-tests/build.gradle.kts
const val NATIVE_STDLIB_CLASSPATH_PROPERTY = "kotlin.build-tools-api.test.nativeStdlibClasspath"
const val NATIVE_IMAGE_USES_G1_GC_PROPERTY = "kotlin.build-tools-api.test.nativeImageUsesG1Gc"
const val NATIVE_STDLIB_IS_BOOTSTRAP_PROPERTY = "kotlin.build-tools-api.test.nativeStdlibIsBootstrap"

/**
 * Whether the Kotlin/Native stdlib under test comes from the (older) bootstrap Kotlin/Native distribution
 * rather than being built from sources together with the compiler.
 */
val isKotlinNativeStdlibFromBootstrap: Boolean
    get() = System.getProperty(NATIVE_STDLIB_IS_BOOTSTRAP_PROPERTY).toBoolean()

/**
 * Whether the Kotlin/Native compiler is available to the Build Tools API implementation under test.
 *
 * Gradle sets [NATIVE_STDLIB_CLASSPATH_PROPERTY] only for test suites whose BTA classpath contains the Kotlin/Native compiler:
 * every regular suite when the repository is built with `kotlin.native.enabled=true`, and the `testNative` suite otherwise.
 */
val isKotlinNativeCompilerAvailable: Boolean
    get() = System.getProperty(NATIVE_STDLIB_CLASSPATH_PROPERTY) != null

val currentKotlinNativeStdlibKlibLocation
    get() = Paths.get(System.getProperty(NATIVE_STDLIB_CLASSPATH_PROPERTY))

/**
 * Whether the native image distribution with the native image daemon is available to the tests.
 *
 * Gradle sets [TestCompilePaths.KOTLIN_NATIVE_IMAGE_DIST_PATH] for the `testNativeImage` suite, and for every suite when the repository
 * is built with `kotlin.build-tools-api.test.native-image-daemon-policy=true`.
 */
val isNativeImageDistAvailable: Boolean
    get() = System.getProperty(TestCompilePaths.KOTLIN_NATIVE_IMAGE_DIST_PATH) != null

val nativeImageDistPath: Path
    get() = ForTestCompileRuntime.kotlinNativeImageDistForTests().toPath()

val isNativeImageG1GcEnabled: Boolean
    get() = System.getProperty(NATIVE_IMAGE_USES_G1_GC_PROPERTY).toBoolean()
