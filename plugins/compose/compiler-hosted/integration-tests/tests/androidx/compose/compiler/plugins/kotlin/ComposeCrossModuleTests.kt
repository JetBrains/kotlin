/*
 * Copyright 2024 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package androidx.compose.compiler.plugins.kotlin

import org.jetbrains.kotlin.backend.common.output.OutputFile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertFalse

class ComposeCrossModuleTests : AbstractCodegenTest() {
    @Test
    fun testInlineFunctionDefaultArgument() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/library.kt" to """
                    package x

                    import androidx.compose.runtime.Composable

                    @Composable
                    inline fun f(x: () -> Unit = { println("default") }) {
                      x()
                    }
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/User.kt" to """
                    package y

                    import x.f
                    import androidx.compose.runtime.Composable

                    @Composable
                    fun g() {
                      f {
                        println("non-default")
                      }
                    }
                    """.trimIndent()
                )
            )
        )
    }

    @Test
    fun testInlineFunctionDefaultArgument2() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/library.kt" to """
                    package x

                    import androidx.compose.runtime.Composable

                    @Composable
                    inline fun f(x: () -> Unit = { println("default") }) {
                      x()
                    }
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/User.kt" to """
                    package y

                    import x.f
                    import androidx.compose.runtime.Composable

                    @Composable
                    fun g() {
                      f()
                    }
                    """.trimIndent()
                )
            )
        )
    }

    @Test
    fun testAccessibilityBridgeGeneration() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/I.kt" to """
                      package x

                      import androidx.compose.runtime.Composable

                      @Composable fun bar(arg: @Composable () -> Unit) {
                          arg()
                      }
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/User.kt" to """
                      package y

                      import x.bar
                      import androidx.compose.runtime.Composable

                      @Composable fun baz() {
                          bar {
                            foo()
                          }
                      }
                      @Composable private fun foo() { }
                    """.trimIndent()
                )
            )
        ) {
            // Check that there is only one method declaration for access$foo.
            // We used to introduce more symbols for the same function leading
            // to multiple identical methods in the output.
            // In the dump, $ is mapped to %.
            val declaration = "synthetic access%foo"
            val occurrences = it.windowed(declaration.length) { candidate ->
                if (candidate == declaration)
                    1
                else
                    0
            }.sum()
            assert(occurrences == 1)
        }
    }

    @Test
    fun testInlineClassCrossModule() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/I.kt" to """
                      package x
                      inline value class I(val i: Int) {
                        val prop
                          get() = i + 1
                      }
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/User.kt" to """
                      package y
                      import x.I
                      inline value class J(val j: Int)
                      fun foo(): Int = I(42).i + J(23).j + I(1).prop
                    """.trimIndent()
                )
            )
        ) {
            // If the output contains getI-impl, the cross-module inline class
            // was incorrectly compiled and the getter was not removed. This
            // happens if the relationship between the getter and the corresponding
            // property is broken by the compiler.
            assert(!it.contains("getI-impl"))
            // Check that inline classes where optimized to integers.
            assert(it.contains("INVOKESTATIC x/I.constructor-impl (I)I"))
            assert(it.contains("INVOKESTATIC y/J.constructor-impl (I)I"))
            // Check that the inline class prop getter is correctly mangled.
            assert(it.contains("INVOKESTATIC x/I.getProp-impl (I)I"))
        }
    }

    @Test // see: b/255983530
    fun testNonComposableWithComposableReturnTypeCrossModule() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/MakeComposable.kt" to """
                      package x
                      import androidx.compose.runtime.Composable

                      fun makeComposable(): @Composable () -> Unit = @Composable {}
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/User.kt" to """
                      package y
                      import x.makeComposable
                      import androidx.compose.runtime.Composable

                      fun acceptComposable(composable: @Composable () -> Unit) {

                      }

                      fun test() {
                        acceptComposable(makeComposable())
                      }
                    """.trimIndent()
                )
            ),
        ) {
            assert(
                it.contains("public final static makeComposable()Lkotlin/jvm/functions/Function2;")
            )
            assert(
                !it.contains(
                    "INVOKESTATIC x/MakeComposableKt.makeComposable ()Lkotlin/jvm/functions/Function0;"
                )
            )
            assert(
                it.contains(
                    "INVOKESTATIC x/MakeComposableKt.makeComposable ()Lkotlin/jvm/functions/Function2;"
                )
            )
        }
    }

    @Test // see: b/255983530
    fun testNonComposableWithNestedComposableReturnTypeCrossModule() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/MakeComposable.kt" to """
                      package x
                      import androidx.compose.runtime.Composable

                      fun makeComposable(): List<@Composable () -> Unit> = listOf(@Composable {})
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/User.kt" to """
                      package y
                      import x.makeComposable
                      import androidx.compose.runtime.Composable

                      fun acceptComposable(composable: @Composable () -> Unit) {

                      }

                      fun test() {
                        acceptComposable(makeComposable().single())
                      }
                    """.trimIndent()
                )
            ),
        ) {
            assert(
                it.contains("INVOKESTATIC x/MakeComposableKt.makeComposable ()Ljava/util/List;")
            )
            assert(!it.contains("CHECKCAST kotlin/jvm/functions/Function0"))
            assert(it.contains("CHECKCAST kotlin/jvm/functions/Function2"))
        }
    }

    @Test
    fun testInlineClassOverloading() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/A.kt" to """
                        package x

                        import androidx.compose.runtime.Composable

                        inline value class I(val i: Int)
                        inline value class J(val j: Int)

                        @Composable fun foo(i: I) { }
                        @Composable fun foo(j: J) { }
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/B.kt" to """
                        package y

                        import androidx.compose.runtime.Composable
                        import x.*

                        @Composable fun bar(k: Int) {
                            foo(I(k))
                            foo(J(k))
                        }
                    """
                )
            )
        ) {
            // Check that the composable functions were properly mangled
            assert(
                it.contains(
                    "public final static foo-4e73Vzs(ILandroidx/compose/runtime/Composer;I)V"
                )
            )
            assert(
                it.contains(
                    "public final static foo-YK1ovzU(ILandroidx/compose/runtime/Composer;I)V"
                )
            )
            // Check that we didn't leave any references to the original name, which probably
            // leads to a compile error.
            assert(!it.contains("foo("))
        }
    }

    @Test
    fun testFunInterfaceWithInlineClass() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/A.kt" to """
                        package x

                        inline value class A(val value: Int)
                        fun interface B {
                          fun method(a: A)
                        }
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/B.kt" to """
                        package y

                        import x.*

                        val b = B { }
                    """
                )
            )
        ) {
            assert(it.contains("public abstract method-C8LvVsQ(I)V"))
            assert(it.contains("public final method-C8LvVsQ(I)V"))
            assert(!it.contains("public final method(I)V"))
        }
    }

    @Test
    fun testParentNotInitializedBug() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/Base.kt" to """
                    package x

                    import androidx.compose.runtime.Composable

                    class Foo

                    abstract class Base {
                        @Composable abstract fun content(a: Foo)
                    }
                 """
                ),
                "Main" to mapOf(
                    "b/Extends.kt" to """
                    package b

                    import androidx.compose.runtime.Composable
                    import x.Base
                    import x.Foo

                    abstract class Extends : Base() {
                        @Composable
                        override fun content(a: Foo) {
                        }
                    }
                """
                )
            )
        )
    }

    @Test
    fun testConstCrossModule() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/A.kt" to """
                    package x

                    const val MyConstant: String = ""
                 """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                    package b

                    import x.MyConstant

                    fun Test(foo: String = MyConstant) {
                        print(foo)
                    }
                """
                )
            )
        ) {
            assert(it.contains("LDC \"\""))
            assert(!it.contains("INVOKESTATIC x/AKt.getMyConstant"))
        }
    }

    @Test
    fun testNonCrossinlineComposable() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/A.kt" to """
                    package x

                    import androidx.compose.runtime.Composable

                    @Composable
                    inline fun <T> key(
                        block: @Composable () -> T
                    ): T = block()
                 """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                    package b

                    import androidx.compose.runtime.Composable
                    import x.key

                    @Composable fun Test() {
                        key { }
                    }
                """
                )
            )
        )
    }

    @Test
    fun testNonCrossinlineComposableNoGenerics() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/A.kt" to """
                    package x

                    import androidx.compose.runtime.Composable

                    @Composable
                    inline fun key(
                        @Suppress("UNUSED_PARAMETER")
                        v1: Int,
                        block: @Composable () -> Int
                    ): Int = block()
                 """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                    package b

                    import androidx.compose.runtime.Composable
                    import x.key

                    @Composable fun Test() {
                        key(123) { 456 }
                    }
                """
                )
            )
        )
    }

    @Test
    fun testRemappedTypes() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/A.kt" to """
                    package x

                    class A {
                        fun makeA(): A { return A() }
                        fun makeB(): B { return B() }
                        class B() {
                        }
                    }
                 """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                    package b

                    import x.A

                    class C {
                        fun useAB() {
                            val a = A()
                            a.makeA()
                            a.makeB()
                            val b = A.B()
                        }
                    }
                """
                )
            )
        )
    }

    @Test
    fun testInlineIssue() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/C.kt" to """
                    fun ghi() {
                        abc {}
                    }
                    """,
                    "x/A.kt" to """
                    inline fun abc(fn: () -> Unit) {
                        fn()
                    }
                    """,
                    "x/B.kt" to """
                    fun def() {
                        abc {}
                    }
                    """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                """
                )
            )
        )
    }

    @Test
    fun testInlineComposableProperty() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/A.kt" to """
                    package x

                    import androidx.compose.runtime.Composable

                    class Foo {
                      val value: Int @Composable get() = 123
                    }
                 """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                    package b

                    import androidx.compose.runtime.Composable
                    import x.Foo

                    val foo = Foo()

                    @Composable fun Test() {
                        print(foo.value)
                    }
                """
                )
            )
        )
    }

    @Test
    fun testNestedInlineIssue() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/C.kt" to """
                    fun ghi() {
                        abc {
                            abc {

                            }
                        }
                    }
                    """,
                    "x/A.kt" to """
                    inline fun abc(fn: () -> Unit) {
                        fn()
                    }
                    """,
                    "x/B.kt" to """
                    fun def() {
                        abc {
                            abc {

                            }
                        }
                    }
                    """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                """
                )
            )
        )
    }

    @Test
    fun testComposerIntrinsicInline() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/C.kt" to """
                    import androidx.compose.runtime.Composable

                    @Composable
                    fun ghi() {
                        val x = abc()
                        print(x)
                    }
                    """,
                    "x/A.kt" to """
                    import androidx.compose.runtime.Composable
                    import androidx.compose.runtime.currentComposer

                    @Composable
                    inline fun abc(): Any {
                        return currentComposer
                    }
                    """,
                    "x/B.kt" to """
                    import androidx.compose.runtime.Composable

                    @Composable
                    fun def() {
                        val x = abc()
                        print(x)
                    }
                    """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                """
                )
            )
        )
    }

    @Test
    fun testComposableOrderIssue() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "C.kt" to """
                    import androidx.compose.runtime.*

                    @Composable
                    fun b() {
                        a()
                    }
                    """,
                    "A.kt" to """
                    import androidx.compose.runtime.*

                    @Composable
                    fun a() {

                    }
                    """,
                    "B.kt" to """
                    import androidx.compose.runtime.*

                    @Composable
                    fun c() {
                        a()
                    }

                    """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                """
                )
            )
        )
    }

    @Test
    fun testSimpleXModuleCall() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "a/A.kt" to """
                    package a

                    import androidx.compose.runtime.*

                    @Composable
                    fun FromA() {}
                 """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                    package b

                    import a.FromA
                    import androidx.compose.runtime.*

                    @Composable
                    fun FromB() {
                        FromA()
                    }
                """
                )
            )
        )
    }

    @Test
    fun testJvmFieldIssue() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/C.kt" to """
                    fun Test2() {
                      bar = 10
                      print(bar)
                    }
                    """,
                    "x/A.kt" to """
                      @JvmField var bar: Int = 0
                    """,
                    "x/B.kt" to """
                    fun Test() {
                      bar = 10
                      print(bar)
                    }
                    """
                ),
                "Main" to mapOf(
                    "b/B.kt" to """
                """
                )
            )
        )
    }

    @Test
    fun testInstanceXModuleCall() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "a/Foo.kt" to """
                    package a

                    import androidx.compose.runtime.*

                    class Foo {
                        @Composable
                        fun FromA() {}
                    }
                 """
                ),
                "Main" to mapOf(
                    "B.kt" to """
                    import a.Foo
                    import androidx.compose.runtime.*

                    @Composable
                    fun FromB() {
                        Foo().FromA()
                    }
                """
                )
            )
        )
    }

    @Test
    fun testXModuleProperty() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "a/Foo.kt" to """
                    package a

                    import androidx.compose.runtime.*

                    val foo: Int @Composable get() { return 123 }
                 """
                ),
                "Main" to mapOf(
                    "B.kt" to """
                    import a.foo
                    import androidx.compose.runtime.*

                    @Composable
                    fun FromB() {
                        foo
                    }
                """
                )
            )
        )
    }

    @Test
    fun testXModuleInterface() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "a/Foo.kt" to """
                    package a

                    import androidx.compose.runtime.*

                    interface Foo {
                        @Composable fun foo()
                    }
                 """
                ),
                "Main" to mapOf(
                    "B.kt" to """
                    import a.Foo
                    import androidx.compose.runtime.*

                    class B : Foo {
                        @Composable override fun foo() {}
                    }

                    @Composable fun Example(inst: Foo) {
                        B().foo()
                        inst.foo()
                    }
                """
                )
            )
        )
    }

    @Test
    fun testXModuleComposableProperty() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "a/Foo.kt" to """
                    package a

                    import androidx.compose.runtime.*

                    val foo: () -> Unit
                        @Composable get() = {}
                 """
                ),
                "Main" to mapOf(
                    "B.kt" to """
                    import a.foo
                    import androidx.compose.runtime.*

                    @Composable fun Example() {
                        val bar = foo
                        bar()
                    }
                """
                )
            )
        )
    }

    @Test
    fun testXModuleCtorComposableParam() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "a/Foo.kt" to """
                    package a

                    import androidx.compose.runtime.*

                    class Foo(val bar: @Composable () -> Unit)
                 """
                ),
                "Main" to mapOf(
                    "B.kt" to """
                    import a.Foo
                    import androidx.compose.runtime.*

                    @Composable fun Example(bar: @Composable () -> Unit) {
                        val foo = Foo(bar)
                    }
                """
                )
            )
        )
    }

    /**
     * Test for b/169071070
     */
    @Test
    fun testCrossModule_ComposableInterfaceFunctionWithInlineClasses() {
        compile(
            mapOf(
                "library module" to mapOf(
                    "x/Library.kt" to """
                    package x

                    import androidx.compose.runtime.Composable

                    inline value class InlineClass(val value: Float)

                    interface Foo {
                        @Composable
                        fun apply(value: InlineClass)
                    }
                    """.trimIndent()
                ),
                "Main" to mapOf(
                    "y/Impl.kt" to """
                    package y

                    import androidx.compose.runtime.Composable
                    import x.Foo
                    import x.InlineClass

                    object Bar : Foo {
                        @Composable
                        override fun apply(value: InlineClass) {}
                    }
                    """.trimIndent()
                )
            )
        )
    }

    @Test
    fun testAnnotationInferenceAcrossModules() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Library.kt" to """
                    package base

                    import androidx.compose.runtime.*

                    @Composable
                    @ComposableTarget("UI")
                    fun Text(text: String) { }

                    @Composable
                    @ComposableTarget("UI")
                    fun Row(content: @Composable @ComposableTarget("UI") () -> Unit) {
                      content()
                    }
                    """
                ),
                "Client" to mapOf(
                    "client/Library.kt" to """
                    package client

                    import androidx.compose.runtime.*
                    import base.*

                    @Composable
                    fun Labeled(text: String, content: @Composable () -> Unit) {
                      Text(text)
                      Row { content() }
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.*
                    import client.*

                    @Composable
                    fun Main() {
                      Labeled("test") { }
                    }
                    """
                )
            )
        ) {
            assert(it.contains("[UI[UI]]", false)) {
                "Layered composable didn't store the inferred composable target"
            }
        }
    }

    /**
     * Test for b/221280935
     */
    @Test
    fun testOverriddenSymbolParentsInDefaultParameters() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    open class Base {
                      fun f(block: (@Composable () -> Unit)? = null) {}
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.Composable
                    import base.Base

                    class Child : Base() {
                      init { f {} }
                    }
                    """
                )
            )
        )
    }

    @Test
    fun testComposableFunctionProperty() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    open class OpenClassWithComposableVal(
                        val content: @Composable () -> Unit
                    )
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.Composable
                    import base.OpenClassWithComposableVal

                    class OpenClassWithComposableValImpl(
                        kontent: @Composable () -> Unit
                    ): OpenClassWithComposableVal(kontent)

                    @Composable
                    fun test() {
                        val a = OpenClassWithComposableValImpl {}
                        a.content()
                    }
                    """
                )
            ),
            validate = {
                assertFalse(
                    it.contains("setContent"),
                    message = "Property getter was resolved to a setter name"
                )
                assertFalse(
                    it.contains("Lkotlin/jvm/functions/Function0"),
                    message = "Composable function types were not remapped"
                )
            },
        )
    }

    @Test
    fun testFunctionInterfaceReturningComposable() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    fun interface Base {
                        fun getContent(b: @Composable () -> Unit): @Composable () -> Unit
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import base.Base

                    val funInterfaceReturnComposable = Base {
                        it
                    }

                    fun main() {
                       funInterfaceReturnComposable.getContent {}
                    }
                    """
                )
            ),
            validate = {
                val indyExpr = Regex("INVOKEDYNAMIC getContent.*?\\[([\\w\\W]*?)]").find(it)
                val indyParams = indyExpr?.groupValues?.first()

                assertTrue(
                    indyParams != null,
                    "Could not find INVOKEDYNAMIC call",
                )
                assertEquals(
                    """
                        INVOKEDYNAMIC getContent()Lbase/Base; [
                              // handle kind 0x6 : INVOKESTATIC
                              java/lang/invoke/LambdaMetafactory.metafactory(Ljava/lang/invoke/MethodHandles%Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;
                              // arguments:
                              (Lkotlin/jvm/functions/Function2;)Lkotlin/jvm/functions/Function2;,
                              // handle kind 0x6 : INVOKESTATIC
                              main/MainKt.funInterfaceReturnComposable%lambda%0(Lkotlin/jvm/functions/Function2;)Lkotlin/jvm/functions/Function2;,
                              (Lkotlin/jvm/functions/Function2;)Lkotlin/jvm/functions/Function2;
                            ]
                    """.trimIndent(),
                    indyParams!!.lines().joinToString("\n") { it.trimEnd() },
                )
            },
        )
    }

    // Ensure that compose code compiled with K1 can be read by K2 and the other way around.
    // We do that by forcing the useFir flag to be to opposite of the global flag for the
    // library module.
    //
    // Regression test case for b/312268756.
    @Test
    fun testCompatibilityK1andK2() {
        compile(
            flipLibraryFirSetting = true,
            modules = mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    @Composable
                    fun foo(body: @Composable () -> Unit) {
                      body()
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.Composable
                    import base.foo

                    @Composable
                    fun bar() {
                      foo() {
                      }
                    }
                    """
                )
            )
        )
    }

    // regression test for b/316196500
    @Test
    fun callingFakeOverriddenFunctionFromAnotherModule() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    open class Test {
                        fun runTest(content: @Composable () -> Unit) {}
                    }
                    """
                ),
                "Intermediate" to mapOf(
                    "intermediate/Intermediate.kt" to """
                    package intermediate

                    import androidx.compose.runtime.Composable
                    import base.Test

                    open class DeviceTest : Test()
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import intermediate.DeviceTest

                    class MainTest : DeviceTest() {
                        fun test() {
                            runTest { }
                        }
                    }
                    """
                )
            ),
            validate = {
                assertFalse(
                    it.contains("Lkotlin/jvm/functions/Function0"),
                    message = "Composable function types were not remapped"
                )
            },
        )
    }

    @Test
    fun defaultParametersInFakeOverrideOpenComposableFunctions() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    open class Test {
                        @Composable open fun Test(content: @Composable () -> Unit = {}) = content()
                        open fun runTest(content: @Composable () -> Unit = {}) {}
                    }
                    """
                ),
                "Intermediate" to mapOf(
                    "intermediate/Intermediate.kt" to """
                    package intermediate

                    import androidx.compose.runtime.Composable
                    import base.Test

                    open class DeviceTest : Test() {
                        @Composable open fun DeviceTest(content: @Composable () -> Unit = {}) = content()
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import base.Test
                    import intermediate.DeviceTest
                    import androidx.compose.runtime.Composable

                    class MainTest : DeviceTest()

                    @Composable fun CallWithDefaults(test: Test, deviceTest: DeviceTest, mainTest: MainTest) {
                        test.runTest {
                            test.Test()
                            test.Test { }
                            deviceTest.Test()
                            deviceTest.DeviceTest()
                            mainTest.Test()
                            mainTest.DeviceTest()
                        }
                    }
                    """
                )
            )
        )
    }

    // regression test for https://issuetracker.google.com/issues/461766771
    @Test
    fun testLegacyOpenFunctionWithDefaultFalsePositives() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    interface Modifier {
                        companion object : Modifier
                    }

                    interface I {
                        @Composable fun Content(modifier: Modifier = Modifier)
                    }

                    class C1() : I {
                        @Composable
                        override fun Content(modifier: Modifier) {}
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.Composable
                    import base.C1
                    import base.Modifier

                    class C2() : C1() {
                        @Composable
                        override fun Content(modifier: Modifier) {}
                    }
                    """
                )
            )
        )
    }

    // regression test for https://issuetracker.google.com/issues/345261077
    @Test
    fun composableInferredReturnType() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable
                    
                    @Composable
                    fun brokenMangling() = @Composable {
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.Composable
                    import base.brokenMangling

                    @Composable
                    fun AppManglingPreview() {
                        brokenMangling()()
                    }
                    """
                )
            ),
            validate = {
                assertTrue(
                    it.contains("INVOKESTATIC base/BaseKt.brokenMangling (Landroidx/compose/runtime/Composer;I)Lkotlin/jvm/functions/Function2;"),
                    "Composable lambda type should be implicitly resolved.",
                )
            }
        )
    }

    @Test
    fun inlineClassWithComposableLambda() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "Base.kt" to """
                        import androidx.compose.runtime.*
                        import kotlin.jvm.JvmInline
                        
                        @JvmInline
                        value class ComposableContent(val content: @Composable () -> Unit)
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                        import androidx.compose.runtime.*

                        @Composable fun Test(content: ComposableContent) {
                            content.content.invoke()
                        }
                    """
                )
            ),
            validate = {}
        )
    }

    @Test
    fun defaultParamTypeConversionImplicitCast() {
        compile(
            mapOf(
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.Composable
                    
                    @Composable fun Display(text: String) { }
                    
                    @Composable
                    fun TestDefaultParamAccess(text: String = "hello") {
                        Display(text)
                    }
                    """
                )
            ),
            validate = {
                assertTrue(
                    it.contains(
                        """
                            INVOKESTATIC main/MainKt.Display (Ljava/lang/String;Landroidx/compose/runtime/Composer;I)V
                        """.trimIndent(),
                    ),
                    "Default parameters conversion should not affect generated bytecode.",
                )
            }
        )
    }

    @Test
    fun defaultVarargArguments() {
        compile(
            mapOf(
                "Bar" to mapOf(
                    "Bar.kt" to """
                    package bar

                    import androidx.compose.runtime.Composable

                    @Composable
                    inline fun Bar(
                        vararg keys: Any? = emptyArray()
                    ) {}
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import androidx.compose.runtime.Composable
                    import bar.Bar
                    
                    @Composable
                    fun Foo() {
                        Bar()
                    }
                    """
                )
            )
        )
    }

    // Regression test for b/397855145
    @Test
    fun testB397855145() {
        compile(
            mapOf(
                "lib" to mapOf(
                    "lib.kt" to """
                        import androidx.compose.runtime.Composable
    
                        interface AssetScope {
                            @Composable
                            fun GraphicAsset(asset: Int, modifier: Int = 0): Int
                        }
            
            
                        class DefaultAssetScope : AssetScope {
                            @Composable
                            override fun GraphicAsset(asset: Int, modifier: Int) = asset
                        }
            
                        @Composable
                        fun SomeView(visualAsset: @Composable AssetScope.() -> Unit = {}) {
                            DefaultAssetScope().visualAsset()
                        }
                    """
                ),
                "Main" to mapOf(
                    "main.kt" to """
                        import androidx.compose.runtime.Composable
                        
                        // in code
                        data class Graphic(val res: Int)
            
                        @Composable
                        fun Test() {
                            val asset = Graphic(0)
                            SomeView(
                                visualAsset = {
                                    GraphicAsset(asset = asset.res)
                                }
                            )
                        }
                    """
                )
            )
        )
    }

    @Test
    fun testOpenProtected() {
        compile(
            mapOf(
                "lib" to mapOf(
                    "lib/lib.kt" to """
                        package lib
                        
                        import androidx.compose.runtime.Composable
    
                        open class PortfolioListView {
                            @Composable
                            protected open fun List(footer: Int = 0) = Unit
                        }
                    """
                ),
                "Main" to mapOf(
                    "main.kt" to """
                        import lib.PortfolioListView
                        import androidx.compose.runtime.Composable
                        
                        class SpecificPortfolioListView : PortfolioListView() {
                            @Composable
                            fun Content() {
                                List()
                            }
                        }
                    """
                )
            )
        )
    }

    @Test
    fun testStablePropertyCodegen() {
        compile(
            mapOf(
                "Main" to mapOf(
                    "extra.kt" to """
                        package main
                        
                        class A
                    """,
                    "main.kt" to """
                        package main
                        
                        class B(val a: A)
                    """
                )
            ),
            validate = {
                assertFalse(
                    it.contains("main_A%stableprop_getter()"),
                    message = "Getters should not be generated for %stable fields",
                )
                assertFalse(
                    it.contains("main_B%stableprop_getter()"),
                    message = "Getters should not be generated for %stable fields",
                )
                assertTrue(
                    it.contains("GETSTATIC main/A.%stable : I"),
                    "The B.%stable field initializer should directly access A.%stable",
                )
            }
        )
    }

    @Test
    fun openFunctionDefaultParameterCrossModule() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    open class Test {
                        @Composable open fun Test(int: Int = 0) = int
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import base.Test
                    import androidx.compose.runtime.Composable
                    
                    class TestImpl : Test() {
                        @Composable override fun Test(int: Int) = -1
                    }
                    """
                )
            ),
            validate = { bytecode ->
                val matcher = Regex("public Test\\(ILandroidx/compose/runtime/Composer;I\\)I")
                val methodCount = matcher.findAll(bytecode).count()
                assertEquals(
                    2,
                    methodCount,
                    "Expected exactly 2 methods with that signature, one for definition, one for override",
                )
            }
        )
    }

    // Regression test for KT-87326
    @Test
    fun testComposableDefaultParamCrossModule() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                    package base

                    import androidx.compose.runtime.Composable

                    interface TestArg {
                        @Composable
                        fun test(
                            arg0: @Composable (() -> Unit)? = null
                        ) {
                            arg0?.invoke()
                        }
                    }

                    class TestArgImpl : TestArg {
                        @Composable
                        override fun test(
                            arg0: @Composable (() -> Unit)?
                        ) {
                            arg0?.invoke()
                        }
                    }
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                    package main

                    import base.TestArg
                    import base.TestArgImpl
                    import androidx.compose.runtime.Composable

                    @Composable
                    fun App() {
                        Test(TestArgImpl())
                    }

                    @Composable
                    fun Test(arg: TestArg) {
                        arg.test { }
                    }
                    """
                )
            ),
            validate = { bytecode ->
                assertFalse(
                    bytecode.contains("ComposableFunction"),
                    "KT-87326: the synthetic ComposableFunction type leaked into the generated bytecode"
                )
            }
        )
    }

    /**
     * This is a regression test against a bug that caused miscompilation of cross-module calls to
     * getters and setters. For more details, see https://issuetracker.google.com/issues/537617330.
     */
    @Test
    fun testComposableTypeRemappingOfExternalSetter() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Base.kt" to """
                        import androidx.compose.runtime.Composable

                        var fakePrompt: (@Composable (
                            onSuccess: () -> Unit,
                            onError: () -> Unit,
                            onCancel: () -> Unit,
                            onUsePin: () -> Unit,
                        ) -> Unit)? = null
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                        fun main() {
                            fakePrompt = { _, _, _, _ -> }
                        }
                    """
                )
            ),
            validate = { bytecode ->
                val matcher = Regex("setFakePrompt ?\\(Lkotlin\\/jvm\\/functions\\/Function\\d*;\\)V", RegexOption.MULTILINE)
                val matches = matcher.findAll(bytecode)
                matches.forEach {
                    assertTrue(it.value.contains("Function6"))
                }
            }
        )
    }

    // KT-91591: every read of an external @JvmField keeps the declared Function2
    @Test
    fun testComposableTypeRemappingOfExternalJvmField() {
        compile(
            mapOf(
                "Base" to mapOf(
                    "base/Icons.kt" to """
                        package base

                        import androidx.compose.runtime.Composable

                        class Icons(@JvmField val back: @Composable () -> String)
                    """
                ),
                "Main" to mapOf(
                    "Main.kt" to """
                        package main

                        import base.Icons

                        fun first(i: Icons): Any = i.back
                        fun second(i: Icons): Any = i.back
                    """
                )
            ),
            validate = { bytecode ->
                val fieldReads = Regex("GETFIELD base/Icons.back : (\\S+)")
                    .findAll(bytecode)
                    .map { it.groupValues[1] }
                    .toList()
                assertEquals(List(2) { "Lkotlin/jvm/functions/Function2;" }, fieldReads)
            }
        )
    }

    private fun compile(
        modules: Map<String, Map<String, String>>,
        dumpClasses: Boolean = false,
        flipLibraryFirSetting: Boolean = false, // compiles deps with k2 for k1 test and vice versa
        validate: ((String) -> Unit)? = null,
    ): List<OutputFile> {
        val libraryClasses = modules.filter { it.key != "Main" }.flatMap {
            classLoader(
                it.value,
                listOf(classesDirectory),
                dumpClasses,
                !flipLibraryFirSetting
            ).allGeneratedFiles.also { outputFiles ->
                // Write the files to the class directory so they can be used by the next module
                // and the application
                outputFiles.writeToDir(classesDirectory)
            }
        }

        // compile the next one
        val appClasses = classLoader(
            modules["Main"]
                ?: error("No Main module specified"),
            listOf(classesDirectory),
            dumpClasses
        ).allGeneratedFiles

        // Load the files looking for mainClassName
        val outputFiles = (libraryClasses + appClasses).filter {
            it.relativePath.endsWith(".class")
        }

        if (validate != null) {
            validate(outputFiles.joinToString("\n") { it.asText().replace('$', '%') })
        }

        return outputFiles
    }

    @field:TempDir
    lateinit var classesDirectory: File
}
