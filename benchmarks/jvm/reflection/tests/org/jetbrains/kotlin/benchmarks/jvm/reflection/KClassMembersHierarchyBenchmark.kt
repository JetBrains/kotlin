/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.benchmarks.jvm.reflection

import kotlinx.benchmark.Benchmark
import org.jetbrains.kotlin.benchmarks.jvm.reflection.data.*
import java.util.function.Supplier

@Suppress("unused")
open class KClassMembersHierarchyBenchmark : ReflectionBenchmark(KClassMembersScenarios::class.java) {
    @Benchmark
    fun javaHierarchy() = measure()

    @Benchmark
    fun javaHierarchyNoDeclaredMembersLeaf() = measure()

    @Benchmark
    fun javaLeafWithoutActualParents() = measure()

    @Benchmark
    fun kotlinHierarchy() = measure()

    @Benchmark
    fun kotlinHierarchyNoDeclaredMembersLeaf() = measure()

    @Benchmark
    fun kotlinLeafWithoutActualParents() = measure()

    @Benchmark
    fun mixedHierarchyJavaLeaf() = measure()

    @Benchmark
    fun mixedHierarchyKotlinLeaf() = measure()
}

@Suppress("unused")
class KClassMembersScenarios {
    fun javaHierarchy() = members<JavaFinalLayer>()

    fun javaHierarchyNoDeclaredMembersLeaf() = members<JavaFinalLayerNoDeclaredMembers>()

    fun javaLeafWithoutActualParents() = members<JavaFinalLayerNoParents>()

    fun kotlinHierarchy() = members<KotlinFinalLayer>()

    fun kotlinHierarchyNoDeclaredMembersLeaf() = members<KotlinFinalLayerNoDeclaredMembers>()

    fun kotlinLeafWithoutActualParents() = members<KotlinFinalLayerNoParents>()

    fun mixedHierarchyJavaLeaf() = members<MixedFinalLayerJava>()

    fun mixedHierarchyKotlinLeaf() = members<MixedFinalLayerKotlin>()

    private inline fun <reified T : Any> members() = Supplier { T::class.members.joinToString() }
}
