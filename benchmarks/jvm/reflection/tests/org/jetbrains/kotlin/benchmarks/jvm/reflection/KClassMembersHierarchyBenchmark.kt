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

    @Benchmark
    fun jdk() = measure()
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

    fun jdk() = Supplier {
        val classes = listOf(
            java.util.HashMap::class.java, java.util.ArrayList::class.java, java.util.HashSet::class.java,
            java.util.LinkedList::class.java, java.util.TreeMap::class.java, java.util.LinkedHashMap::class.java,
            java.util.Optional::class.java, java.util.UUID::class.java, java.util.BitSet::class.java,
            java.util.Scanner::class.java, java.util.Random::class.java, java.util.StringTokenizer::class.java,
            java.lang.StringBuilder::class.java, StringBuffer::class.java,
            java.math.BigDecimal::class.java, java.math.BigInteger::class.java,
            java.time.LocalDate::class.java, java.time.LocalDateTime::class.java, java.time.ZonedDateTime::class.java,
            java.time.Duration::class.java, java.time.Instant::class.java,
            java.io.File::class.java, java.io.FileInputStream::class.java, java.io.FileOutputStream::class.java,
            java.io.DataInputStream::class.java, java.io.DataOutputStream::class.java,
            java.io.ObjectInputStream::class.java, java.io.ObjectOutputStream::class.java,
            java.net.URL::class.java, java.net.URI::class.java, java.net.InetAddress::class.java,
            java.nio.file.Path::class.java, java.nio.file.Files::class.java,
            java.util.concurrent.atomic.AtomicInteger::class.java, java.util.concurrent.atomic.AtomicLong::class.java,
            java.util.concurrent.atomic.AtomicReference::class.java, java.util.concurrent.CompletableFuture::class.java,

            Int::class.javaObjectType, Long::class.javaObjectType, Double::class.javaObjectType,
        )
        classes.joinToString { it.kotlin.members.joinToString() }
    }

    private inline fun <reified T : Any> members() = Supplier { T::class.members.joinToString() }
}
