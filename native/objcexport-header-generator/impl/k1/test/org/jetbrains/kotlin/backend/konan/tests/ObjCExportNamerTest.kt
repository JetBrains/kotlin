/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.tests

import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.backend.konan.ObjCExportNameCollisionMode
import org.jetbrains.kotlin.backend.konan.descriptors.enumEntries
import org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportNamer
import org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportNamer.ClassOrProtocolName
import org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportNamer.PropertyName
import org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportProblemCollector
import org.jetbrains.kotlin.backend.konan.objcexport.getBaseMethods
import org.jetbrains.kotlin.backend.konan.testUtils.InlineSourceTestEnvironment
import org.jetbrains.kotlin.backend.konan.testUtils.compileAndDeserializeSources
import org.jetbrains.kotlin.backend.konan.testUtils.createObjCExportMapper
import org.jetbrains.kotlin.backend.konan.testUtils.createObjCExportNamer
import org.jetbrains.kotlin.backend.konan.testUtils.createObjCExportNamerConfiguration
import org.jetbrains.kotlin.backend.konan.testUtils.findSingleFunction
import org.jetbrains.kotlin.cli.common.disposeRootInWriteAction
import org.jetbrains.kotlin.descriptors.DeclarationDescriptor
import org.jetbrains.kotlin.descriptors.ModuleDescriptor
import org.jetbrains.kotlin.descriptors.findClassAcrossModuleDependencies
import org.jetbrains.kotlin.incremental.components.NoLookupLocation
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.resolve.scopes.findFirstVariable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * ## Test Scope
 * This test will cover basic cases of the [ObjCExportNamer]. <br>
 *
 * The __input__ to this test will be descriptors defined as 'inline source code'.
 * (e.g. a String like "class Foo").<br>
 *
 * The __output__ of this test will be result of the request to the [ObjCExportNamer].
 * (e.g. the [ClassOrProtocolName])
 */
class ObjCExportNamerTest : InlineSourceTestEnvironment {

    override val testDisposable = Disposer.newDisposable("${ObjCExportNamerTest::class.simpleName}.testDisposable")

    @TempDir
    override lateinit var testTempDir: File

    @AfterEach
    fun dispose() {
        disposeRootInWriteAction(testDisposable)
    }

    @Test
    fun `test - simple class`() {
        val module = compileAndDeserializeSources("class Foo")
        val clazz = module.findClassAcrossModuleDependencies(ClassId.fromString("Foo"))!!
        assertEquals(
            ClassOrProtocolName("Foo", "Foo"),
            createObjCExportNamer().getClassOrProtocolName(clazz)
        )
    }

    @Test
    fun `test - simple class - with prefix`() {
        val module = compileAndDeserializeSources("class Foo")
        val clazz = module.findClassAcrossModuleDependencies(ClassId.fromString("Foo"))!!
        assertEquals(
            ClassOrProtocolName("Foo", "XFoo"),
            createObjCExportNamer(createObjCExportNamerConfiguration(topLevelNamePrefix = "X")).getClassOrProtocolName(clazz)
        )
    }

    @Test
    fun `test - simple function`() {
        val module = compileAndDeserializeSources("fun foo() = 42")

        @OptIn(K1Deprecation::class)
        val foo = module.getPackage(FqName.ROOT).memberScope.findSingleFunction(Name.identifier("foo"))
        assertEquals("foo()", createObjCExportNamer().getSwiftName(foo))
        assertEquals("foo", createObjCExportNamer().getSelector(foo))
    }

    @Test
    fun `test - function with parameters`() {
        val module = compileAndDeserializeSources("fun foo(a: Int, b: Int) = a + b")

        @OptIn(K1Deprecation::class)
        val foo = module.getPackage(FqName.ROOT).memberScope.findSingleFunction(Name.identifier("foo"))
        assertEquals("foo(a:b:)", createObjCExportNamer().getSwiftName(foo))
        assertEquals("fooA:b:", createObjCExportNamer().getSelector(foo))
    }

    @Test
    fun `test - simple property`() {
        val module = compileAndDeserializeSources("val foo = 42")
        val foo = module.getPackage(FqName.ROOT).memberScope.findFirstVariable("foo") { true }!!
        assertEquals(PropertyName("foo", "foo"), createObjCExportNamer().getPropertyName(foo))
    }

    @Test
    fun `test - simple property - with prefix`() {
        val module = compileAndDeserializeSources("val foo = 42")
        val foo = module.getPackage(FqName.ROOT).memberScope.findFirstVariable("foo") { true }!!
        assertEquals(
            PropertyName("foo", "foo"),
            createObjCExportNamer(createObjCExportNamerConfiguration(topLevelNamePrefix = "X")).getPropertyName(foo)
        )
    }

    @Test
    fun `test - function inside class`() {
        val module = compileAndDeserializeSources(
            """
            package bar
            class Foo {
                fun someFunction(a: Int, b: Int) = a + b
            }
            """.trimIndent()
        )

        val fooClass = module.findClassAcrossModuleDependencies(ClassId.fromString("bar/Foo"))!!

        @OptIn(K1Deprecation::class)
        val someFunction = fooClass.unsubstitutedMemberScope.findSingleFunction(Name.identifier("someFunction"))
        assertEquals("someFunction(a:b:)", createObjCExportNamer().getSwiftName(someFunction))
        assertEquals("someFunctionA:b:", createObjCExportNamer().getSelector(someFunction))
    }

    @Test
    fun `test - class with ObjCName annotation`() {
        val module = compileAndDeserializeSources(
            """
            @OptIn(kotlin.experimental.ExperimentalObjCName::class)
            @kotlin.native.ObjCName("ObjCFoo", "SwiftFoo")
            class Foo
        """.trimIndent()
        )

        val fooClass = module.findClassAcrossModuleDependencies(ClassId.fromString("Foo"))!!
        assertEquals(
            ClassOrProtocolName(swiftName = "SwiftFoo", objCName = "ObjCFoo"),
            createObjCExportNamer().getClassOrProtocolName(fooClass)
        )
    }

    @Test
    fun `test - simple parameter`() {
        val module = compileAndDeserializeSources("fun foo(a: Int) {}")

        @OptIn(K1Deprecation::class)
        val foo = module.getPackage(FqName.ROOT).memberScope.findSingleFunction(Name.identifier("foo"))
        val parameterA = foo.valueParameters.find { it.name == Name.identifier("a") }!!
        assertEquals("a", createObjCExportNamer().getParameterName(parameterA))
    }

    @Test
    fun `test - parameter with ObjCName annotation`() {
        val module = compileAndDeserializeSources(
            """
            import kotlin.experimental.ExperimentalObjCName
            import kotlin.native.ObjCName

            @OptIn(ExperimentalObjCName::class)
            fun foo(@ObjCName("aObjC", "aSwift") a: Int) {}
        """.trimIndent()
        )

        @OptIn(K1Deprecation::class)
        val foo = module.getPackage(FqName.ROOT).memberScope.findSingleFunction(Name.identifier("foo"))
        val parameterA = foo.valueParameters.find { it.name == Name.identifier("a") }!!
        assertEquals("aObjC", createObjCExportNamer().getParameterName(parameterA))
    }

    @Test
    fun `test - class mangling`() {
        val module = compileAndDeserializeSources {
            source(
                """
                package a 
                class Foo
            """.trimIndent()
            )
            source(
                """
                package b
                class Foo
            """.trimIndent()
            )
        }

        val aFoo = module.findClassAcrossModuleDependencies(ClassId.fromString("a/Foo"))!!
        val bFoo = module.findClassAcrossModuleDependencies(ClassId.fromString("b/Foo"))!!

        val namer = createObjCExportNamer()
        assertEquals(ClassOrProtocolName("Foo", "Foo"), namer.getClassOrProtocolName(aFoo))
        assertEquals(ClassOrProtocolName("Foo_", "Foo_"), namer.getClassOrProtocolName(bFoo))

        /* Check caching in namer: Should return same name again */
        assertEquals(ClassOrProtocolName("Foo", "Foo"), namer.getClassOrProtocolName(aFoo))
    }

    @Test
    fun `test - simple enum`() {
        val module = compileAndDeserializeSources(
            """
            enum class Foo {
                A, B, C
            }
        """.trimIndent()
        )

        val foo = module.findClassAcrossModuleDependencies(ClassId.fromString("Foo"))!!
        val fooA = foo.enumEntries.find { it.name == Name.identifier("A") }!!
        val namer = createObjCExportNamer()

        assertEquals(ClassOrProtocolName("Foo", "Foo"), namer.getClassOrProtocolName(foo))
        assertEquals("a", namer.getEnumEntrySelector(fooA))
        assertEquals("a", namer.getEnumEntrySwiftName(fooA))
    }

    private fun createCollisionNamerConfig(mode: ObjCExportNameCollisionMode) = object : ObjCExportNamer.Configuration {
        override val topLevelNamePrefix = ""
        override fun getAdditionalPrefix(module: ModuleDescriptor) = null
        override val objcGenerics = true
        override val nameCollisionMode = mode
    }

    @Test
    fun `test - Appendable name collision suppresses error`() {
        val problemCollector = TestObjCExportProblemCollector()
        val module = compileAndDeserializeSources("class Dummy")
        val appendable = module.findClassAcrossModuleDependencies(ClassId.fromString("kotlin/text/Appendable"))!!
        val appendMethods = appendable.unsubstitutedMemberScope
            .getContributedFunctions(Name.identifier("append"), NoLookupLocation.FROM_TEST)

        val namer = createObjCExportNamer(
            configuration = createCollisionNamerConfig(ObjCExportNameCollisionMode.ERROR),
            problemCollector = problemCollector,
        )

        val selectors = appendMethods.map { namer.getSelector(it) }

        assertTrue(selectors.any { it.endsWith("_:") }, "Expected a mangled selector among $selectors")
        assertEquals(0, problemCollector.errors.size)
    }

    @Test
    fun `test - StringBuilder name collisions suppress error for constructors and methods`() {
        val problemCollector = TestObjCExportProblemCollector()
        val module = compileAndDeserializeSources("class Dummy")
        val stringBuilder = module.findClassAcrossModuleDependencies(ClassId.fromString("kotlin/text/StringBuilder"))!!

        val mapper = createObjCExportMapper()
        val namer = createObjCExportNamer(
            configuration = createCollisionNamerConfig(ObjCExportNameCollisionMode.ERROR),
            problemCollector = problemCollector,
            mapper = mapper,
        )

        val ctorSelectors = stringBuilder.constructors.map { namer.getSelector(it) }
        val methodSelectors = listOf("append", "insert", "appendRange", "insertRange").flatMap { name ->
            stringBuilder.unsubstitutedMemberScope
                .getContributedFunctions(Name.identifier(name), NoLookupLocation.FROM_TEST)
                .flatMap { mapper.getBaseMethods(it) }
        }.distinct().map { namer.getSelector(it) }

        assertTrue(ctorSelectors.any { it.endsWith("_:") }, "Expected a mangled constructor selector among $ctorSelectors")
        assertTrue(methodSelectors.any { it.endsWith("_:") }, "Expected a mangled method selector among $methodSelectors")
        assertEquals(0, problemCollector.errors.size)
    }

    @Test
    fun `test - Instant Companion name collision suppresses error`() {
        val problemCollector = TestObjCExportProblemCollector()
        val module = compileAndDeserializeSources("class Dummy")
        val instantCompanion = module.findClassAcrossModuleDependencies(ClassId.fromString("kotlin/time/Instant"))!!
            .companionObjectDescriptor!!
        val fromEpochSecondsMethods = instantCompanion.unsubstitutedMemberScope
            .getContributedFunctions(Name.identifier("fromEpochSeconds"), NoLookupLocation.FROM_TEST)

        val namer = createObjCExportNamer(
            configuration = createCollisionNamerConfig(ObjCExportNameCollisionMode.ERROR),
            problemCollector = problemCollector,
        )

        val selectors = fromEpochSecondsMethods.map { namer.getSelector(it) }

        assertTrue(selectors.any { it.endsWith("_:") }, "Expected a mangled selector among $selectors")
        assertEquals(0, problemCollector.errors.size)
    }

    @Test
    fun `test - Appendable name collision suppresses warning`() {
        val problemCollector = TestObjCExportProblemCollector()
        val module = compileAndDeserializeSources("class Dummy")
        val appendable = module.findClassAcrossModuleDependencies(ClassId.fromString("kotlin/text/Appendable"))!!
        val appendMethods = appendable.unsubstitutedMemberScope
            .getContributedFunctions(Name.identifier("append"), NoLookupLocation.FROM_TEST)

        val namer = createObjCExportNamer(
            configuration = createCollisionNamerConfig(ObjCExportNameCollisionMode.WARNING),
            problemCollector = problemCollector,
        )

        appendMethods.forEach { namer.getSelector(it) }

        assertEquals(0, problemCollector.warnings.size)
    }

    @Test
    fun `test - unannotated method name collision reports error`() {
        val problemCollector = TestObjCExportProblemCollector()
        val module = compileAndDeserializeSources(
            """
            package test
            class Foo {
                fun bar(x: Int) {}
                fun bar(x: String) {}
            }
            """.trimIndent()
        )

        val foo = module.findClassAcrossModuleDependencies(ClassId.fromString("test/Foo"))!!
        val barMethods = foo.unsubstitutedMemberScope
            .getContributedFunctions(Name.identifier("bar"), NoLookupLocation.FROM_TEST)

        val namer = createObjCExportNamer(
            configuration = createCollisionNamerConfig(ObjCExportNameCollisionMode.ERROR),
            problemCollector = problemCollector,
        )

        barMethods.forEach { namer.getSelector(it) }

        assertEquals(1, problemCollector.errors.size)
    }
}

private class TestObjCExportProblemCollector : ObjCExportProblemCollector {
    val warnings = mutableListOf<String>()
    val errors = mutableListOf<String>()
    val exceptions = mutableListOf<Throwable>()

    override fun reportWarning(text: String) {
        warnings.add(text)
    }

    override fun reportWarning(declaration: DeclarationDescriptor, text: String) {
        warnings.add("$declaration: $text")
    }

    override fun reportError(text: String) {
        errors.add(text)
    }

    override fun reportError(declaration: DeclarationDescriptor, text: String) {
        errors.add("$declaration: $text")
    }

    override fun reportException(throwable: Throwable) {
        exceptions.add(throwable)
    }
}
