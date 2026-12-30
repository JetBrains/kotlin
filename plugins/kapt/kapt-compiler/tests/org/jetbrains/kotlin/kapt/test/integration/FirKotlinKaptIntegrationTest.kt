/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.test.integration

import org.jetbrains.kotlin.analyzer.CompilationErrorException
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.codegen.forTestCompile.ForTestCompileRuntime
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertEquals
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertFalse
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertNotNull
import org.jetbrains.kotlin.test.services.JUnit5Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInfo
import org.junit.jupiter.api.assertThrows
import java.io.File
import javax.annotation.processing.FilerException
import javax.annotation.processing.ProcessingEnvironment
import javax.annotation.processing.RoundEnvironment
import javax.lang.model.element.ElementKind
import javax.lang.model.element.ExecutableElement
import javax.lang.model.element.TypeElement
import javax.lang.model.element.VariableElement
import javax.lang.model.type.ExecutableType
import javax.lang.model.type.TypeKind
import javax.lang.model.util.ElementFilter
import javax.tools.Diagnostic
import javax.tools.StandardLocation

open class FirKotlinKaptIntegrationTest(private val testInfo: TestInfo) {
    private companion object {
        val TEST_DATA_DIR: File = ForTestCompileRuntime.transformTestDataPath("plugins/kapt/kapt-compiler/testData/kotlinRunner")
    }

    protected open val classfileApt: Boolean get() = false

    private fun test(
        name: String,
        vararg supportedAnnotations: String,
        options: Map<String, String> = emptyMap(),
        expectFailure: Boolean = false,
        process: (Set<TypeElement>, RoundEnvironment, ProcessingEnvironment, FirKaptExtensionForTests) -> Unit,
    ) {
        val file = File(TEST_DATA_DIR, "$name.kt")
        AbstractFirKotlinKaptIntegrationTestRunner(options, supportedAnnotations.toList(), classfileApt, process).apply {
            initTestInfo(testInfo)
            try {
                runTest(file.path)
                if (expectFailure) throw AssertionError("Expected compilation to fail, but it didn't.")
            } catch (ex: CompilationErrorException) {
                if (!expectFailure) throw ex
            }
        }
    }

    @Test
    fun testAnnotationProcessorIsIndeedRun() {
        var hit = false
        test("Simple", "test.MyAnnotation") { _, _, _, _ ->
            hit = true
        }
        assertTrue(hit)
    }

    @Test
    fun testSimple() = test("Simple", "test.MyAnnotation") { set, roundEnv, _, _ ->
        assertEquals(1, set.size)
        val annotatedElements = roundEnv.getElementsAnnotatedWith(set.single())
        assertEquals(1, annotatedElements.size)
        assertEquals("myMethod", annotatedElements.single().simpleName.toString())
    }

    @Test
    fun testComments() = test("Simple", "test.MyAnnotation") { _, _, env, _ ->
        fun commentOf(className: String) = env.elementUtils.getDocComment(env.elementUtils.getTypeElement(className))

        assertTrue(commentOf("test.Simple") == " KDoc comment.\n")
        assertTrue(commentOf("test.EnumClass") == null) // simple comment - not saved
        assertTrue(commentOf("test.MyAnnotation") == null) // multiline comment - not saved
    }

    @Test
    fun testParameterNames() {
        test("DefaultParameterValues", "test.Anno") { set, roundEnv, _, _ ->
            val user = roundEnv.getElementsAnnotatedWith(set.single()).single() as TypeElement
            val nameField = user.enclosedElements.filterIsInstance<VariableElement>().single()
            assertEquals("John", nameField.constantValue)
        }
    }

    @Test
    fun testSimpleStubsAndIncrementalData() = stubsTest("Simple") { stubsOutputDir, incrementalDataOutputDir ->
        assertTrue(File(stubsOutputDir, "error/NonExistentClass.java").exists())
        assertTrue(File(stubsOutputDir, "test/Simple.java").exists())
        assertTrue(File(stubsOutputDir, "test/EnumClass.java").exists())

        assertTrue(File(incrementalDataOutputDir, "test/Simple.class").exists())
        assertTrue(File(incrementalDataOutputDir, "test/EnumClass.class").exists())
    }

    @Test
    fun testStubsAndIncrementalDataForNestedClasses() {
        stubsTest("NestedClasses") { stubsOutputDir, incrementalDataOutputDir ->
            assertTrue(File(incrementalDataOutputDir, "test/Simple.class").exists())
            assertTrue(File(incrementalDataOutputDir, $$"test/Simple$Companion.class").exists())
            assertTrue(File(incrementalDataOutputDir, $$"test/Simple$InnerClass.class").exists())
            assertTrue(File(incrementalDataOutputDir, $$"test/Simple$NestedClass.class").exists())
            assertTrue(File(incrementalDataOutputDir, $$"test/Simple$NestedClass$NestedNestedClass.class").exists())

            // One stub per top-level class: nested, inner and companion classes are folded into the
            // stub of their outermost class rather than getting stubs of their own.
            assertEquals(
                sortedSetOf("error/NonExistentClass.java", "test/MyAnnotation.java", "test/Simple.java"),
                generatedStubs(stubsOutputDir),
            )
        }
    }

    @Test
    fun testErrorLocationMapping() {
        val diagnostics = diagnosticsTest("ErrorLocationMapping", "MyAnnotation") { _, _, processingEnv ->
            val subject = processingEnv.elementUtils.getTypeElement("Subject")
            assertNotNull(subject)
            processingEnv.messager.printMessage(
                Diagnostic.Kind.NOTE,
                "note on class",
                subject
            )
            // report error on the field as well
            val field = ElementFilter.fieldsIn(
                subject.enclosedElements
            ).firstOrNull {
                it.simpleName.toString() == "field"
            }
            processingEnv.messager.printMessage(
                Diagnostic.Kind.NOTE,
                "note on field",
                field
            )

            val method = ElementFilter.methodsIn(subject.enclosedElements).single {
                it.simpleName.toString() == "annotatedMethod"
            }
            processingEnv.messager.printMessage(Diagnostic.Kind.NOTE, "note on annotated method", method)
        }
        diagnostics.assertContainsDiagnostic("ErrorLocationMapping.kt:4: Note: note on class")
        diagnostics.assertContainsDiagnostic("ErrorLocationMapping.kt:8: Note: note on field")
        diagnostics.assertContainsDiagnostic("ErrorLocationMapping.kt:13: Note: note on annotated method")
    }

    private fun List<MessageCollectorImpl.Message>.assertContainsDiagnostic(
        message: String,
        severity: CompilerMessageSeverity? = null
    ) {
        assertTrue(
            any { msg ->
                (severity?.let { it == msg.severity } ?: true) && msg.message.contains(message)
            }
        ) {
            """
            |Didn't find expected diagnostic message.
            |Expected: $message
            |Severity: ${severity ?: "ANY"}
            |Diagnostics:
            |${this.joinToString("\n") { "${it.severity}: ${it.message}" }}
            """.trimMargin()
        }
    }

    @Suppress("SameParameterValue")
    private fun diagnosticsTest(
        name: String,
        vararg supportedAnnotations: String,
        expectFailure: Boolean = false,
        process: (Set<TypeElement>, RoundEnvironment, ProcessingEnvironment) -> Unit
    ): List<MessageCollectorImpl.Message> {
        lateinit var messageCollector: MessageCollectorImpl
        test(
            name = name,
            supportedAnnotations = supportedAnnotations,
            expectFailure = expectFailure,
        ) { typeElements, roundEnv, processingEnv, kaptExtension ->
            messageCollector = kaptExtension.messageCollector
            process(typeElements, roundEnv, processingEnv)
        }
        return messageCollector.messages
    }


    private fun stubsTest(name: String, test: (File, File) -> Unit) {
        test(name, "test.MyAnnotation") { _, _, _, kaptExtension ->
            val stubsOutputDir = kaptExtension.options.stubsOutputDir
            val incrementalDataOutputDir = kaptExtension.options.incrementalDataOutputDir

            test(stubsOutputDir, incrementalDataOutputDir!!)
        }
    }

    private fun generatedStubs(stubsOutputDir: File): Set<String> =
        stubsOutputDir.walkTopDown()
            .filter { it.extension == "java" }
            .map { it.relativeTo(stubsOutputDir).invariantSeparatorsPath }
            .toSortedSet()

    @Test
    fun testOptions() = test(
        "Simple", "test.MyAnnotation",
        options = mapOf("firstKey" to "firstValue", "secondKey" to "")
    ) { _, _, env, _ ->
        val options = env.options
        assertEquals("firstValue", options["firstKey"])
        assertTrue("secondKey" in options)
    }

    @Test
    fun testPackageElementWithModulePrefix() = test("Simple", "test.MyAnnotation") { _, _, env, _ ->
        assertNotNull(env.elementUtils.getPackageElement("test"))
        assertNull(env.elementUtils.getPackageElement("m/test"))
    }

    @Test
    fun testSupportedAnnotationWithModulePrefix() =
        test("Simple", "m/test.MyAnnotation", "java.lang.annotation.Retention") { set, _, _, _ ->
            assertEquals(listOf("java.lang.annotation.Retention"), set.map { it.qualifiedName.toString() })
        }

    @Test
    fun testTypeElementWithEmptyNamePart() = test("Simple", "test.MyAnnotation") { _, _, env, _ ->
        assertNotNull(env.elementUtils.getTypeElement("test.Simple"))
        assertNull(env.elementUtils.getTypeElement("test.Simple."))
    }

    @Test
    fun testEnumConstantWithClassBody() = test("Simple", "test.MyAnnotation") { _, _, env, _ ->
        val enumClass = env.elementUtils.getTypeElement("test.EnumClass")
        assertEquals(emptyList<TypeElement>(), ElementFilter.typesIn(enumClass.enclosedElements))
    }

    @Test
    fun testSubsignatureWithDifferentBounds() = test("Overloads", "test.MyAnnotation") { _, _, env, _ ->
        val base = ElementFilter.methodsIn(env.elementUtils.getTypeElement("test.Base").enclosedElements).single()
        val derived = env.elementUtils.getTypeElement("test.Derived")
        val derivedF = ElementFilter.methodsIn(derived.enclosedElements).single()
        assertFalse(env.typeUtils.isSubsignature(derivedF.asType() as ExecutableType, base.asType() as ExecutableType))
        assertFalse(env.elementUtils.overrides(derivedF, base, derived))
    }

    @Test
    fun testAllMembersKeepsSubinterfaceOverride() = test("Overloads", "test.MyAnnotation") { _, _, env, _ ->
        val members = env.elementUtils.getAllMembers(env.elementUtils.getTypeElement("test.C"))
        val m = ElementFilter.methodsIn(members).single { it.simpleName.contentEquals("m") }
        assertEquals("test.I2", (m.enclosingElement as TypeElement).qualifiedName.toString())
    }

    @Test
    fun testFunctionalInterfaceWithInheritedDuplicates() = test("Overloads", "test.MyAnnotation") { _, _, env, _ ->
        assertTrue(env.elementUtils.isFunctionalInterface(env.elementUtils.getTypeElement("test.F")))
    }

    @Test
    fun testAllMembersKeepsRedeclaredObjectMethod() = test("Overloads", "test.MyAnnotation") { _, _, env, _ ->
        val members = env.elementUtils.getAllMembers(env.elementUtils.getTypeElement("test.Comparing"))
        assertEquals(1, ElementFilter.methodsIn(members).count { it.simpleName.contentEquals("equals") })
    }

    @Test
    fun testDeclaredTypeWithoutContainingType() = test("Simple", "test.MyAnnotation") { _, _, env, _ ->
        val simple = env.elementUtils.getTypeElement("test.Simple")
        assertTrue(env.typeUtils.isSameType(simple.asType(), env.typeUtils.getDeclaredType(null, simple)))
    }

    @Test
    fun testFilerWithModulePrefix() = test("Simple", "test.MyAnnotation") { _, _, env, _ ->
        assertThrows<FilerException> { env.filer.createSourceFile("m/test.Generated") }
        assertThrows<FilerException> { env.filer.createResource(StandardLocation.CLASS_OUTPUT, "m/test", "generated.txt") }
    }

    @Test
    fun testFilerWithDotDotInRelativeName() = test("Simple", "test.MyAnnotation") { _, _, env, _ ->
        assertThrows<IllegalArgumentException> { env.filer.createResource(StandardLocation.CLASS_OUTPUT, "test", "../generated.txt") }
    }

    @Test
    fun testOverloads() = test("Overloads", "test.MyAnnotation") { set, roundEnv, _, _ ->
        assertEquals(1, set.size)
        val annotatedElements = roundEnv.getElementsAnnotatedWith(set.single())
        assertEquals(1, annotatedElements.size)
        val constructors = annotatedElements
            .first()
            .enclosedElements
            .filter { it.kind == ElementKind.CONSTRUCTOR }
            .map { it as ExecutableElement }
            .sortedBy { it.parameters.size }
        assertEquals(2, constructors.size)
        assertEquals(2, constructors[0].parameters.size)
        assertEquals(3, constructors[1].parameters.size)
        assertEquals("int", constructors[0].parameters[0].asType().toString())
        assertEquals("long", constructors[0].parameters[1].asType().toString())
        assertEquals("int", constructors[1].parameters[0].asType().toString())
        assertEquals("long", constructors[1].parameters[1].asType().toString())
        assertEquals("java.lang.String", constructors[1].parameters[2].asType().toString())
        assertEquals("someInt", constructors[0].parameters[0].simpleName.toString())
        assertEquals("someLong", constructors[0].parameters[1].simpleName.toString())
        assertEquals("someInt", constructors[1].parameters[0].simpleName.toString())
        assertEquals("someLong", constructors[1].parameters[1].simpleName.toString())
        assertEquals("someString", constructors[1].parameters[2].simpleName.toString())
    }

    @Test
    fun testLog() {
        val diagnostics = diagnosticsTest(
            name = "Log",
            supportedAnnotations = arrayOf("*"),
            expectFailure = true
        ) { _, _, env ->
            env.messager.printMessage(Diagnostic.Kind.ERROR, "a error from processor")
            env.messager.printMessage(Diagnostic.Kind.WARNING, "a warning from processor")
            env.messager.printMessage(Diagnostic.Kind.NOTE, "a note from processor")
        }
        diagnostics.assertContainsDiagnostic("error: a error from processor", CompilerMessageSeverity.ERROR)
        diagnostics.assertContainsDiagnostic("warning: a warning from processor", CompilerMessageSeverity.STRONG_WARNING)
        diagnostics.assertContainsDiagnostic("Note: a note from processor", CompilerMessageSeverity.INFO)
    }

    @Test
    fun testPackageNameShadowedByNestedObject() = test(
        "PackageNameShadowedByNestedObject",
        "test.generation.Marker",
    ) { _, _, processingEnv, _ ->
        processingEnv.assertResolvedMemberTypes("test.generation.Names", "INSTANCE")
        processingEnv.assertResolvedMemberTypes("test.generation.Names.test", "INSTANCE")
        processingEnv.assertResolvedMemberTypes("test.generation.Names.test.TestClass", "INSTANCE")
    }

    @Test
    fun testPackageNameShadowedByInheritedNestedClass() = test(
        "PackageNameShadowedByInheritedNestedClass",
        "test.generation.Marker",
    ) { _, _, processingEnv, _ ->
        for (typeName in listOf("test.generation.InheritingFromClass", "test.generation.InheritingFromInterface")) {
            processingEnv.assertResolvedMemberTypes(typeName, "samePackageType")
            processingEnv.assertResolvedMemberTypes(typeName, "inheritedNestedType")
        }
    }

    @Test
    fun testPackageNameShadowedByTypeParameter() = test(
        "PackageNameShadowedByTypeParameter",
        "test.generation.Marker",
    ) { _, _, processingEnv, _ ->
        processingEnv.assertResolvedMemberTypes("test.generation.GenericClass", "samePackageType")
        processingEnv.assertResolvedMemberTypes("test.generation.GenericClass.Inner", "innerSamePackageType")
        // The type parameter of a method shadows the package name even when its class has no type parameters
        processingEnv.assertResolvedMemberTypes("test.generation.ClassWithoutClassTypeParameters", "method")
    }

    @Test
    fun testPackageNameShadowedByOwnClassName() = test(
        "PackageNameShadowedByOwnClassName",
        "test.generation.Marker",
    ) { _, _, processingEnv, _ ->
        processingEnv.assertResolvedMemberTypes("test.generation.test", "samePackageType")
        processingEnv.assertResolvedMemberTypes("test.generation.test", "returnsOwnType")
        processingEnv.assertResolvedMemberTypes("test.generation.test.Inner", "innerSamePackageType")
        processingEnv.assertResolvedMemberTypes("test.generation.test.Inner", "returnsEnclosingType")
    }

    @Test
    fun testPackageNameShadowedCrossPackage() = test(
        "PackageNameShadowedCrossPackage",
        "test.generation.Marker",
    ) { _, _, processingEnv, _ ->
        for (memberName in listOf("list", "map", "nestedSelfReference", "returnsString")) {
            processingEnv.assertResolvedMemberTypes("test.generation.WithNestedJava", memberName)
        }
    }

    private fun ProcessingEnvironment.assertResolvedMemberTypes(typeName: String, memberName: String) {
        val type = elementUtils.getTypeElement(typeName) ?: error("Missing type: $typeName")
        val memberTypes = type.enclosedElements.filter { it.simpleName.contentEquals(memberName) }.mapNotNull { member ->
            when (member) {
                is VariableElement -> member.asType()
                is ExecutableElement -> member.returnType
                else -> null
            }
        }

        assertTrue(memberTypes.isNotEmpty()) {
            "$typeName has no member $memberName: members are ${type.enclosedElements.map { "${it.kind} ${it.simpleName}" }}"
        }

        for (memberType in memberTypes) {
            assertTrue(memberType.kind != TypeKind.ERROR) { "$typeName.$memberName has unresolved type: $memberType" }
            // Forces javac's type utilities to inspect the type
            typeUtils.erasure(memberType)
        }
    }
}

class FirKotlinKaptClassfileAptIntegrationTest(testInfo: TestInfo) : FirKotlinKaptIntegrationTest(testInfo) {
    override val classfileApt: Boolean get() = true
}
