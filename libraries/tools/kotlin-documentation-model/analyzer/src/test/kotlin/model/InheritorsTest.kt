/*
 * Copyright 2014-2024 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license.
 */

package model

import org.jetbrains.dokka.Platform
import org.jetbrains.dokka.model.*
import org.jetbrains.kotlin.documentation.KdElementId
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInAnalysisApi
import utils.AbstractModelTest
import kotlin.test.Test
import kotlin.test.assertEquals

@MustRunOnChangesInAnalysisApi
class InheritorsTest : AbstractModelTest("/src/main/kotlin/inheritors/Test.kt", "inheritors") {

    internal val configuration = dokkaConfiguration {
        suppressObviousFunctions = false
        sourceSets {
            sourceSet {
                sourceRoots = listOf("src/main/kotlin")
                classpath = listOfNotNull(jvmStdlibPath)
            }
        }
    }

//     TODO [beresnev] fix, needs access to analysis
//    class IgnoreCommonBuiltInsPlugin : DokkaPlugin() {
//        private val kotlinAnalysisPlugin by lazy { plugin<DescriptorKotlinAnalysisPlugin>() }
//        @Suppress("unused")
//        val stdLibKotlinAnalysis by extending {
//            kotlinAnalysisPlugin.kotlinAnalysis providing { ctx ->
//                ProjectKotlinAnalysis(
//                    sourceSets = ctx.configuration.sourceSets,
//                    logger = ctx.logger,
//                    analysisConfiguration = DokkaAnalysisConfiguration(ignoreCommonBuiltIns = true)
//                )
//            } override kotlinAnalysisPlugin.defaultKotlinAnalysis
//        }
//
//        @OptIn(DokkaPluginApiPreview::class)
//        override fun pluginApiPreviewAcknowledgement(): PluginApiPreviewAcknowledgement =
//            PluginApiPreviewAcknowledgement
//    }
//    @Test
//    fun `should inherit docs for stdLib #2638`() {
//        val testConfiguration = dokkaConfiguration {
//            suppressObviousFunctions = false
//            sourceSets {
//                sourceSet {
//                    sourceRoots = listOf("src/")
//                    analysisPlatform = "common"
//                    languageVersion = "1.4"
//                }
//            }
//        }
//
//        inlineModelTest(
//            """
//            package kotlin.collections
//
//            import kotlin.internal.PlatformDependent
//
//            /**
//             * Classes that inherit from this interface can be represented as a sequence of elements that can
//             * be iterated over.
//             * @param T the type of element being iterated over. The iterator is covariant in its element type.
//             */
//            public interface Iterable<out T> {
//                /**
//                 * Returns an iterator over the elements of this object.
//                 */
//                public operator fun iterator(): Iterator<T>
//            }
//
//            /**
//             * Classes that inherit from this interface can be represented as a sequence of elements that can
//             * be iterated over and that supports removing elements during iteration.
//             * @param T the type of element being iterated over. The mutable iterator is invariant in its element type.
//             */
//            public interface MutableIterable<out T> : Iterable<T> {
//                /**
//                 * Returns an iterator over the elements of this sequence that supports removing elements during iteration.
//                 */
//                override fun iterator(): MutableIterator<T>
//            }
//
//            /**
//             * A generic collection of elements. Methods in this interface support only read-only access to the collection;
//             * read/write access is supported through the [MutableCollection] interface.
//             * @param E the type of elements contained in the collection. The collection is covariant in its element type.
//             */
//            public interface Collection<out E> : Iterable<E> {
//                // Query Operations
//                /**
//                 * Returns the size of the collection.
//                 */
//                public val size: Int
//
//                /**
//                 * Returns `true` if the collection is empty (contains no elements), `false` otherwise.
//                 */
//                public fun isEmpty(): Boolean
//
//                /**
//                 * Checks if the specified element is contained in this collection.
//                 */
//                public operator fun contains(element: @UnsafeVariance E): Boolean
//
//                override fun iterator(): Iterator<E>
//
//                // Bulk Operations
//                /**
//                 * Checks if all elements in the specified collection are contained in this collection.
//                 */
//                public fun containsAll(elements: Collection<@UnsafeVariance E>): Boolean
//            }
//
//            /**
//             * A generic collection of elements that supports adding and removing elements.
//             *
//             * @param E the type of elements contained in the collection. The mutable collection is invariant in its element type.
//             */
//            public interface MutableCollection<E> : Collection<E>, MutableIterable<E> {
//                // Query Operations
//                override fun iterator(): MutableIterator<E>
//
//                // Modification Operations
//                /**
//                 * Adds the specified element to the collection.
//                 *
//                 * @return `true` if the element has been added, `false` if the collection does not support duplicates
//                 * and the element is already contained in the collection.
//                 */
//                public fun add(element: E): Boolean
//
//                /**
//                 * Removes a single instance of the specified element from this
//                 * collection, if it is present.
//                 *
//                 * @return `true` if the element has been successfully removed; `false` if it was not present in the collection.
//                 */
//                public fun remove(element: E): Boolean
//
//                // Bulk Modification Operations
//                /**
//                 * Adds all of the elements of the specified collection to this collection.
//                 *
//                 * @return `true` if any of the specified elements was added to the collection, `false` if the collection was not modified.
//                 */
//                public fun addAll(elements: Collection<E>): Boolean
//
//                /**
//                 * Removes all of this collection's elements that are also contained in the specified collection.
//                 *
//                 * @return `true` if any of the specified elements was removed from the collection, `false` if the collection was not modified.
//                 */
//                public fun removeAll(elements: Collection<E>): Boolean
//
//                /**
//                 * Retains only the elements in this collection that are contained in the specified collection.
//                 *
//                 * @return `true` if any element was removed from the collection, `false` if the collection was not modified.
//                 */
//                public fun retainAll(elements: Collection<E>): Boolean
//
//                /**
//                 * Removes all elements from this collection.
//                 */
//                public fun clear(): Unit
//            }
//
//            /**
//             * A generic ordered collection of elements. Methods in this interface support only read-only access to the list;
//             * read/write access is supported through the [MutableList] interface.
//             * @param E the type of elements contained in the list. The list is covariant in its element type.
//             */
//            public interface List<out E> : Collection<E> {
//                // Query Operations
//
//                override val size: Int
//                override fun isEmpty(): Boolean
//                override fun contains(element: @UnsafeVariance E): Boolean
//                override fun iterator(): Iterator<E>
//
//                // Bulk Operations
//                override fun containsAll(elements: Collection<@UnsafeVariance E>): Boolean
//
//                // Positional Access Operations
//                /**
//                 * Returns the element at the specified index in the list.
//                 */
//                public operator fun get(index: Int): E
//
//                // Search Operations
//                /**
//                 * Returns the index of the first occurrence of the specified element in the list, or -1 if the specified
//                 * element is not contained in the list.
//                 */
//                public fun indexOf(element: @UnsafeVariance E): Int
//
//                /**
//                 * Returns the index of the last occurrence of the specified element in the list, or -1 if the specified
//                 * element is not contained in the list.
//                 */
//                public fun lastIndexOf(element: @UnsafeVariance E): Int
//
//                // List Iterators
//                /**
//                 * Returns a list iterator over the elements in this list (in proper sequence).
//                 */
//                public fun listIterator(): ListIterator<E>
//
//                /**
//                 * Returns a list iterator over the elements in this list (in proper sequence), starting at the specified [index].
//                 */
//                public fun listIterator(index: Int): ListIterator<E>
//
//                // View
//                /**
//                 * Returns a view of the portion of this list between the specified [fromIndex] (inclusive) and [toIndex] (exclusive).
//                 * The returned list is backed by this list, so non-structural changes in the returned list are reflected in this list, and vice-versa.
//                 *
//                 * Structural changes in the base list make the behavior of the view undefined.
//                 */
//                public fun subList(fromIndex: Int, toIndex: Int): List<E>
//            }
//
//            // etc
//            """.trimMargin(),
//            platform = Platform.common.toString(),
//            configuration = testConfiguration,
//            prependPackage = false,
//            pluginsOverrides = listOf(IgnoreCommonBuiltInsPlugin())
//        ) {
//            with((this / "kotlin.collections" / "List" / "contains").cast<DFunction>()) {
//                documentation.size equals 1
//
//            }
//        }
//    }

    @Test
    fun `java nested classes should not be inherited`() {
        testInline(
            """
            |/src/main/kotlin/sample/ParentInKotlin.kt
            |package sample
            |class Child: JavaParent()
            |
            |/src/main/kotlin/sample/ChildInJava.java
            |package sample;
            |public class JavaParent {
            |    public class InnerJavaParent{}
            |    public static class NestedJavaParent{}
            |}
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { module ->
                val childClass = module.packages.flatMap { it.classlikes }
                    .find { it.name == "Child" } as DClass
                assertEquals(emptyList(), childClass.classlikes)

                val javaParent = module.packages.flatMap { it.classlikes }
                    .find { it.name == "JavaParent" } as DClass
                assertEquals(2, javaParent.classlikes.size)
            }
        }
    }
    @Test
    fun `kotlin nested classes should not be inherited`() {
        testInline(
            """
            |/src/main/kotlin/sample/ParentInKotlin.kt
            |package sample
            |class KotlinChild: KotlinParent() 
            |open class KotlinParent {
            | class NestedClass
            | inner class InnerClass
            |}
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { module ->
                val childKotlinClass = module.packages.flatMap { it.classlikes }
                    .find { it.name == "KotlinChild" } as DClass
                assertEquals(emptyList(), childKotlinClass.classlikes)
                val kotlinParent = module.packages.flatMap { it.classlikes }
                    .find { it.name == "KotlinParent" } as DClass
                assertEquals(2, kotlinParent.classlikes.size)
            }
        }
    }

    @Test
    fun `nested classes should not be inherited in an enum entry`() {
        testInline(
            """
            |/src/main/kotlin/sample/ParentInKotlin.kt
            |package sample
            |enum class A {
            |   E;
            |   class NestedClass
            |   inner class InnerClass
            |}
            """.trimIndent(),
            configuration
        ) {
            documentablesMergingStage = { module ->
                val enumEntry = module
                    .dfs { it.name == "E" } as DEnumEntry
                assertEquals(emptyList(), enumEntry.classlikes)
                val enumClass = module
                    .dfs { it.name == "A" } as DEnum
                assertEquals(2, enumClass.classlikes.size)
            }
        }
    }

    @Test
    fun `declaration id of generic inherited members (fake override) should lead to super member`() {
        inlineModelTest(
            """
                |interface A<T> { fun x(): T }
                |interface B : A<Int> { }
                """
        ) {
            val superXId = (this / "inheritors" / "A" / "x").cast<DFunction>().declarationId
            with((this / "inheritors" / "A" / "x").cast<DFunction>()) {
                declarationId equals KdElementId("inheritors/A#x#KK4ERoLQuv0")
            }
            with((this / "inheritors" / "B" / "x").cast<DFunction>()) {
                declarationId equals KdElementId("inheritors/A#x#KK4ERoLQuv0")
                declarationId equals superXId
            }
        }
    }
    @Test
    fun `declaration id of inherited members should lead to super member`() {
        inlineModelTest(
            """
                |interface A { fun x() = 0 }
                |interface B : A { }
                """
        ) {
            val superXId = (this / "inheritors" / "A" / "x").cast<DFunction>().declarationId
            with((this / "inheritors" / "A" / "x").cast<DFunction>()) {
                declarationId equals KdElementId("inheritors/A#x#KK4ERoLQuv0")
            }
            with((this / "inheritors" / "B" / "x").cast<DFunction>()) {
                declarationId equals KdElementId("inheritors/A#x#KK4ERoLQuv0")
                declarationId equals superXId
            }
        }
    }
    @Test
    fun `declaration id of generic override members should lead to themself`() {
        inlineModelTest(
            """
                |open class A<T> { open fun x(p: T):T  { return p } }
                |class B : A<Int>() { override fun x(p: Int): Int = 0 }
                """
        ) {
            with((this / "inheritors" / "A" / "x").cast<DFunction>()) {
                declarationId equals KdElementId("inheritors/A#x#Yxai-43B-g4")
            }
            with((this / "inheritors" / "B" / "x").cast<DFunction>()) {
                declarationId equals KdElementId("inheritors/B#x#hDKzvCWNlUY")
            }
        }
    }

    @Test
    fun `substitution override fun and prop (fake override) for override declaration should have the override keyword`() {
        inlineModelTest(
            """
               class A<T>  : C<T>()

                open class C<T> : D<T> {
                    override fun f(a: T) = 1
                    override val p: T? = null
                }
                
                interface D<T> {
                    fun f(a: T) = 0
                    val p: T? = null
                }
            """.trimMargin()
        ) {
            with((this / "inheritors" / "A"/ "f").cast<DFunction>()) {
                name equals "f"
                extra[AdditionalModifiers]?.content?.values?.firstOrNull()
                    ?.firstOrNull() equals ExtraModifiers.KotlinOnlyModifiers.Override
            }
            with((this / "inheritors" / "C"/ "f").cast<DFunction>()) {
                name equals "f"
                extra[AdditionalModifiers]?.content?.values?.firstOrNull()
                    ?.firstOrNull() equals ExtraModifiers.KotlinOnlyModifiers.Override
            }

            with((this / "inheritors" / "A"/ "p").cast<DProperty>()) {
                name equals "p"
                extra[AdditionalModifiers]?.content?.values?.firstOrNull()
                    ?.firstOrNull() equals ExtraModifiers.KotlinOnlyModifiers.Override
            }
            with((this / "inheritors" / "C"/ "p").cast<DProperty>()) {
                name equals "p"
                extra[AdditionalModifiers]?.content?.values?.firstOrNull()
                    ?.firstOrNull() equals ExtraModifiers.KotlinOnlyModifiers.Override
            }
            with((this / "inheritors" / "D"/ "f").cast<DFunction>()) {
                name equals "f"
                extra[AdditionalModifiers]?.content?.values?.firstOrNull()?.firstOrNull() equals null
            }
        }
    }

    @Test
    fun `substitution override (fake override) fun and prop should not have the override modifier`() {
        inlineModelTest(
            """
            |open class Job<T> {
            |    open fun do1(p: T) = p
            |    var p: T? = null
            |}
            |class GoodJob : Job<Int>()
        """
        ) {
            with((this / "inheritors" / "GoodJob" / "do1").cast<DFunction>()) {
                name equals "do1"
                extra[AdditionalModifiers]?.content?.values?.singleOrNull().orEmpty() equals emptySet<ExtraModifiers>()
            }
            with((this / "inheritors" / "GoodJob" / "p").cast<DProperty>()) {
                name equals "p"
                extra[AdditionalModifiers]?.content?.values?.singleOrNull().orEmpty() equals emptySet<ExtraModifiers>()
            }
        }
    }

    @Test
    fun `intersection override (fake override) fun and prop should not have the override modifier`() {
        inlineModelTest(
            """
            |interface A { fun x() val p: Int } 
            |interface B { fun x() val p: Int }  
            |interface C : A, B
        """
        ) {
            with((this / "inheritors" / "C" / "x").cast<DFunction>()) {
                name equals "x"
                extra[AdditionalModifiers]?.content?.values?.singleOrNull().orEmpty() equals emptySet<ExtraModifiers>()
            }
            with((this / "inheritors" / "C" / "p").cast<DProperty>()) {
                name equals "p"
                extra[AdditionalModifiers]?.content?.values?.singleOrNull().orEmpty() equals emptySet<ExtraModifiers>()
            }
        }
    }

    @Test
    fun `fake intersected and overridden fake fun should have correct DRI`() {
        inlineModelTest(
            """
            |class NamedDomainObjectContainerScope<T : Any> 
            | : NamedDomainObjectContainerDelegate<T>(), PolymorphicDomainObjectContainer<T> 
            | 
            |abstract class NamedDomainObjectContainerDelegate<T : Any> : NamedDomainObjectContainer<T> {
            |  override fun getNamer(): T? = null
            |}
            |
            |interface PolymorphicDomainObjectContainer<T>: NamedDomainObjectContainer<T>
            |
            |interface NamedDomainObjectContainer<T> {
            |  fun getNamer(): T?  = null
            |}
        """
        ) {
            val delegateGetNamerId =
                (this / "inheritors" / "NamedDomainObjectContainerDelegate" / "getNamer").cast<DFunction>().declarationId
            with((this / "inheritors" / "NamedDomainObjectContainerScope" / "getNamer").cast<DFunction>()) {
                declarationId equals KdElementId("inheritors/NamedDomainObjectContainerDelegate#getNamer#KK4ERoLQuv0")
                declarationId equals delegateGetNamerId
            }
        }
    }

    @Test
    fun `fake intersected and overridden fake property should have correct declaration id`() {
        inlineModelTest(
            """
            |class NamedDomainObjectContainerScope<T : Any> 
            | : NamedDomainObjectContainerDelegate<T>(), PolymorphicDomainObjectContainer<T> 
            | 
            |abstract class NamedDomainObjectContainerDelegate<T : Any> : NamedDomainObjectContainer<T> {
            |  override var namer: T? = null
            |}
            |
            |interface PolymorphicDomainObjectContainer<T>: NamedDomainObjectContainer<T>
            |
            |interface NamedDomainObjectContainer<T> {
            |  var namer: T?  = null
            |}
        """
        ) {
            val delegateNamerId =
                (this / "inheritors" / "NamedDomainObjectContainerDelegate" / "namer").cast<DProperty>().declarationId
            with((this / "inheritors" / "NamedDomainObjectContainerScope" / "namer").cast<DProperty>()) {
                declarationId equals KdElementId("inheritors/NamedDomainObjectContainerDelegate#namer#ctE8McQtNZQ")
                declarationId equals delegateNamerId
            }
        }
    }
}
