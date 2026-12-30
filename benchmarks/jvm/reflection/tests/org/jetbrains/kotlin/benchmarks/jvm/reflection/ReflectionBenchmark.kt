/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.jvm.reflection

import kotlinx.benchmark.*
import org.jetbrains.kotlin.benchmarks.jvm.reflection.data.JavaFinalLayer
import org.jetbrains.kotlin.test.services.StandardLibrariesPathProviderForKotlinProject
import org.openjdk.jmh.annotations.Level
import org.openjdk.jmh.infra.BenchmarkParams
import java.lang.reflect.Method
import java.net.URLClassLoader
import java.util.function.Supplier

/**
 * Base class of the kotlin-reflect benchmarks.
 *
 * Every benchmark runs in two modes. The mode is chosen by the Gradle benchmark configuration (see `build.gradle.kts`):
 * - cold (the `coldBenchmark` task): a single shot in a fresh JVM. This is the mode declared on this class.
 * - warm (the `warmBenchmark` task): average time in a warmed-up JVM. The configuration overrides the declared mode, and kotlin-reflect
 *   caches are cleared before each invocation. Cache clearing happens in invocation setup and is not included in the measurement.
 *
 * Code that calls kotlin-reflect lives in a separate scenarios class, because a benchmark class is loaded by the application class loader
 * and cannot reference the measured kotlin-reflect directly. To add a benchmark:
 * - Declare `@Benchmark fun foo() = measure()` in a subclass of this class.
 * - Declare a function `foo` without parameters in the scenarios class of that subclass. It is called before each invocation and is not
 *   measured. It returns a [Supplier], and the call of that supplier is what is measured.
 *
 * A scenarios class needs a public constructor without parameters. [Supplier] is the only type that crosses the class loader boundary.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.SingleShotTime) // In the `warm` configuration, it's overridden with `AverageTime`.
abstract class ReflectionBenchmark(private val scenariosClass: Class<*>) {
    @Param("new", "k1")
    private var reflectImplementation: String = ""

    private lateinit var scenarios: Any
    private lateinit var scenario: Method
    private var clearCaches: Method? = null
    private lateinit var operation: Supplier<*>

    @Setup(Level.Trial)
    fun setUp(params: BenchmarkParams) {
        check(params.mode == Mode.SingleShotTime || reflectImplementation != "k1") {
            "Warm benchmarks only support the new kotlin-reflect implementation"
        }

        val reflectClassLoader = when (reflectImplementation) {
            "new" -> StandardLibrariesPathProviderForKotlinProject.getRuntimeAndReflectJarClassLoader()
            "k1" -> StandardLibrariesPathProviderForKotlinProject.getRuntimeAndK1ReflectJarClassLoader()
            else -> error("Unknown reflect implementation: $reflectImplementation")
        }

        val ownClasses = listOf(scenariosClass, JavaFinalLayer::class.java)
            .map { it.protectionDomain.codeSource.location }
            .toSet()
            .toTypedArray()
        val isolatedClassLoader = URLClassLoader(ownClasses, reflectClassLoader)

        val isolatedScenariosClass = isolatedClassLoader.loadClass(scenariosClass.name)
        scenarios = isolatedScenariosClass.getDeclaredConstructor().newInstance()
        scenario = isolatedScenariosClass.getMethod(params.benchmark.substringAfterLast('.'))

        if (params.mode != Mode.SingleShotTime) {
            clearCaches = Class.forName("kotlin.reflect.jvm.internal.ReflectionFactoryImpl", true, isolatedClassLoader)
                .getMethod("clearCaches")
        }
    }

    @Setup(Level.Invocation)
    fun prepare() {
        clearCaches?.invoke(null)
        operation = scenario.invoke(scenarios) as Supplier<*>
    }

    protected fun measure(): Any? = operation.get()
}
