/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.java.direct

import org.jetbrains.kotlin.java.direct.model.JavaClassOverAst
import org.jetbrains.kotlin.java.direct.parse.parseJavaToLightTree
import org.jetbrains.kotlin.java.direct.resolution.JavaResolutionContext
import org.jetbrains.kotlin.java.direct.resolution.classifierAdapterFor
import org.jetbrains.kotlin.java.direct.resolution.resolveInheritedInnerClassToClassId
import org.jetbrains.kotlin.load.java.JavaClassFinder
import org.jetbrains.kotlin.load.java.structure.JavaClassifierType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertNotNull
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.net.URI
import java.nio.channels.SeekableByteChannel
import java.nio.file.AccessMode
import java.nio.file.CopyOption
import java.nio.file.DirectoryIteratorException
import java.nio.file.DirectoryStream
import java.nio.file.FileStore
import java.nio.file.FileSystem
import java.nio.file.FileSystems
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.PathMatcher
import java.nio.file.WatchService
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileAttribute
import java.nio.file.attribute.FileAttributeView
import java.nio.file.attribute.UserPrincipalLookupService
import java.nio.file.spi.FileSystemProvider
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

class JavaParsingClassFinderTest : JavaParsingTestBase() {

    /**
     * Drives the production inherited-nested-class path
     * ([resolveInheritedInnerClassToClassId]) for [containingClassId] as indexed by [finder].
     *
     * The containing class's *own* [JavaClassOverAst.resolutionContext] is used, so the walk runs
     * on the same `FirSession` the finder registered its cycle guards and direct-supertype cache
     * on, and each hierarchy level is resolved against its own file's import scope.
     *
     * Only [containingClass]'s *own* supertypes are reachable here: these unit tests run on a
     * session without a `FirSymbolProvider`, and deeper levels are expanded through
     * `directSupertypeClassIds`, whose source arm reads the materialised `classifier` and
     * therefore needs one. Transitive (grandparent) inheritance is covered end-to-end by
     * `compiler/testData/diagnostics/tests/jvm/javaDirect/qualifiedInheritedNestedClassInOwnImplementsClause.kt`.
     */
    private fun resolveInheritedNestedClass(
        finder: JavaClassFinderOverAstImpl,
        containingClassId: ClassId,
        simpleName: String,
    ): ClassId? {
        val containingClass = finder.findClass(JavaClassFinder.Request(containingClassId))
        assertTrue(containingClass is JavaClassOverAst, "Expected to find source class $containingClassId")
        containingClass as JavaClassOverAst
        return resolveInheritedInnerClassToClassId(simpleName, containingClass, c = containingClass.resolutionContext)
    }

    @Test
    fun testKnownClassNamesInPackage(@TempDir tempDir: Path) {
        // Create test Java files in different packages
        val comExampleDir = tempDir.resolve("com/example")
        comExampleDir.toFile().mkdirs()
        comExampleDir.resolve("ClassA.java").writeText(
            """
            package com.example;
            public class ClassA {}
        """.trimIndent()
        )
        comExampleDir.resolve("ClassB.java").writeText(
            """
            package com.example;
            public class ClassB {}
        """.trimIndent()
        )

        val testDir = tempDir.resolve("test")
        testDir.toFile().mkdirs()
        testDir.resolve("ClassC.java").writeText(
            """
            package test;
            public class ClassC {}
        """.trimIndent()
        )

        // Create JavaClassFinder with this source root
        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        // Test package with classes - should return class names
        val comExampleClasses = finder.knownClassNamesInPackage(FqName("com.example"))
        assertEquals(2, comExampleClasses.size)
        assertTrue("ClassA" in comExampleClasses, "Expected ClassA in com.example")
        assertTrue("ClassB" in comExampleClasses, "Expected ClassB in com.example")

        val testClasses = finder.knownClassNamesInPackage(FqName("test"))
        assertEquals(1, testClasses.size)
        assertTrue("ClassC" in testClasses, "Expected ClassC in test")

        // Test package NOT in our index - should return empty set (not null)
        val kotlinPackageClasses = finder.knownClassNamesInPackage(FqName("kotlin"))
        assertTrue(kotlinPackageClasses.isEmpty(), "Expected empty set for package kotlin, got $kotlinPackageClasses")

        val javaLangClasses = finder.knownClassNamesInPackage(FqName("java.lang"))
        assertTrue(javaLangClasses.isEmpty(), "Expected empty set for package java.lang, got $javaLangClasses")

        // Test non-existent package - should also return empty set
        val nonExistentClasses = finder.knownClassNamesInPackage(FqName("does.not.exist"))
        assertTrue(nonExistentClasses.isEmpty(), "Expected empty set for non-existent package")
    }

    @Test
    fun testClassFinderWithPackage(@TempDir tempDir: Path) {
        val helloFile = tempDir.resolve("Hello.java")
        helloFile.toFile().writeText(
            """
            package example;
            
            public class Hello {
                public void greet() {}
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(helloFile))

        // Try to find example.Hello
        val classId = ClassId(
            FqName("example"),
            Name.identifier("Hello")
        )
        val request = JavaClassFinder.Request(classId)
        val javaClass = finder.findClass(request)

        assertNotNull(javaClass, "Expected to find example.Hello class")
        assertEquals("Hello", javaClass.name.asString())
        assertEquals("example.Hello", javaClass.fqName?.asString())
    }

    @Test
    fun testValueRecordInnerClass(@TempDir tempDir: Path) {
        val pkgDir = tempDir.resolve("test")
        pkgDir.toFile().mkdirs()
        pkgDir.resolve("Outer.java").writeText(
            """
            package test;
            public class Outer {
                public static value record V(int x) {}
                public static record NV(int x) {}
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))
        val outerClassId = ClassId(FqName("test"), Name.identifier("Outer"))
        val outerClass = finder.findClass(JavaClassFinder.Request(outerClassId))
        assertNotNull(outerClass, "Expected to find test.Outer class")

        val innerNames = outerClass.innerClassNames.map { it.asString() }
        assertTrue("NV" in innerNames, "Expected NV in inner class names, found: $innerNames")
        assertTrue("V" in innerNames, "Expected V in inner class names, found: $innerNames")

        assertNotNull(outerClass.findInnerClass(Name.identifier("NV")), "Expected to find inner class NV")
        assertNotNull(outerClass.findInnerClass(Name.identifier("V")), "Expected to find inner class V")

        val vClass = outerClass.findInnerClass(Name.identifier("V")) as? JavaClassOverAst
        val nvClass = outerClass.findInnerClass(Name.identifier("NV")) as? JavaClassOverAst
        assertNotNull(vClass, "Expected V to be a JavaClassOverAst")
        assertNotNull(nvClass, "Expected NV to be a JavaClassOverAst")

        // V is a value record: isValue=true, isRecord=true, isFinal=true (value classes are implicitly final)
        assertTrue(vClass.isValue, "V should be a value class")
        assertTrue(vClass.isRecord, "V should be a record")
        assertTrue(vClass.isFinal, "V should be implicitly final (value class)")

        // NV is a regular record: isValue=false, isRecord=true, isFinal=true (records are implicitly final)
        assertFalse(nvClass.isValue, "NV should not be a value class")
        assertTrue(nvClass.isRecord, "NV should be a record")
        assertTrue(nvClass.isFinal, "NV should be implicitly final (record)")
    }

    @Test
    fun testMultiFileClassFinder(@TempDir tempDir: Path) {
        // Simulate the test scenario: J.java uses star import for org.jetbrains.annotations.*
        // NotNull.java defines the annotation in that package

        // Create NotNull.java in org/jetbrains/annotations/
        val annotationsDir = tempDir.resolve("org/jetbrains/annotations")
        annotationsDir.toFile().mkdirs()
        annotationsDir.resolve("NotNull.java").writeText(
            """
            package org.jetbrains.annotations;
            
            import java.lang.annotation.*;
            
            @Documented
            @Retention(RetentionPolicy.CLASS)
            @Target({ElementType.METHOD, ElementType.FIELD, ElementType.PARAMETER, ElementType.LOCAL_VARIABLE, ElementType.TYPE_USE})
            public @interface NotNull {
            }
        """.trimIndent()
        )

        // Create J.java in root (default package)
        tempDir.resolve("J.java").writeText(
            """
            import java.util.*;
            import org.jetbrains.annotations.*;
            
            public class J {
                public static Iterator<@NotNull Integer> iteratorOfNotNull() {
                    return Collections.<Integer>singletonList(null).iterator();
                }
            }
        """.trimIndent()
        )

        // Create class finder with tempDir as source root
        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        // Verify NotNull.java is indexed
        val annotationPackageClasses = finder.knownClassNamesInPackage(FqName("org.jetbrains.annotations"))
        assertTrue(
            "NotNull" in annotationPackageClasses,
            "NotNull should be in org.jetbrains.annotations, found: $annotationPackageClasses"
        )

        // Verify we can find the annotation class
        val notNullClassId = ClassId(FqName("org.jetbrains.annotations"), Name.identifier("NotNull"))
        val notNullClass = finder.findClass(JavaClassFinder.Request(notNullClassId))
        assertNotNull(notNullClass, "Should find NotNull class")
        assertTrue(notNullClass.isAnnotationType, "NotNull should be an annotation type")

        // Check that NotNull has @Target annotation with TYPE_USE
        val allAnnotations = notNullClass.annotations.toList()
        assertTrue(allAnnotations.isNotEmpty(), "NotNull should have annotations, but found none")

        val targetAnnotation = allAnnotations.find {
            val classId = it.classId
            classId?.shortClassName?.asString() == "Target" ||
                    classId?.asSingleFqName()?.asString() == "java.lang.annotation.Target"
        }
        assertNotNull(targetAnnotation, "NotNull should have @Target annotation, found: ${allAnnotations.map { it.classId }}")
    }

    @Test
    fun testInheritedInnerClassResolutionCrossFile(@TempDir tempDir: Path) {
        // Cross-file version: all classes in the same package, separate files.
        // The class finder indexes all files, so the real inherited-nested-class walk resolves
        // `CopyBuilder` through SimpleFunctionDescriptor -> FunctionDescriptor across files.
        val pkgDir = tempDir.resolve("test")
        pkgDir.toFile().mkdirs()

        pkgDir.resolve("FunctionDescriptor.java").writeText(
            """
            package test;
            public interface FunctionDescriptor {
                interface CopyBuilder<D> {}
            }
        """.trimIndent()
        )

        pkgDir.resolve("SimpleFunctionDescriptor.java").writeText(
            """
            package test;
            public interface SimpleFunctionDescriptor extends FunctionDescriptor {
                // CopyBuilder inherited from FunctionDescriptor
            }
        """.trimIndent()
        )

        pkgDir.resolve("FunctionDescriptorImpl.java").writeText(
            """
            package test;
            public abstract class FunctionDescriptorImpl implements FunctionDescriptor {
                public class CopyConfiguration implements SimpleFunctionDescriptor.CopyBuilder<FunctionDescriptor> {
                }
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        val simpleDescId = ClassId(FqName("test"), Name.identifier("SimpleFunctionDescriptor"))
        val copyBuilderId = resolveInheritedNestedClass(finder, simpleDescId, "CopyBuilder")
        assertEquals("test/FunctionDescriptor.CopyBuilder", copyBuilderId?.asString())
    }

    @Test
    fun testInheritedInnerClassCrossPackage(@TempDir tempDir: Path) {
        // Reproduces the UserDataKey issue: FunctionDescriptor (in package "base") declares inner
        // interface UserDataKey. FunctionDescriptorImpl (in "base.impl") implements
        // FunctionDescriptor via a star import, so the supertype reference has to be resolved
        // against FunctionDescriptorImpl's *own* file imports rather than the caller's.
        val basePkgDir = tempDir.resolve("base")
        basePkgDir.toFile().mkdirs()
        val implPkgDir = tempDir.resolve("base/impl")
        implPkgDir.toFile().mkdirs()

        basePkgDir.resolve("FunctionDescriptor.java").writeText(
            """
            package base;
            public interface FunctionDescriptor {
                interface UserDataKey<V> {}
            }
        """.trimIndent()
        )

        implPkgDir.resolve("FunctionDescriptorImpl.java").writeText(
            """
            package base.impl;
            import base.*;
            public abstract class FunctionDescriptorImpl implements FunctionDescriptor {
                // UserDataKey should be accessible through the star-imported FunctionDescriptor
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        // Verify inherited inner class resolution works cross-package (star import in impl)
        val funcDescImplId = ClassId(FqName("base.impl"), Name.identifier("FunctionDescriptorImpl"))
        val userDataKeyId = resolveInheritedNestedClass(finder, funcDescImplId, "UserDataKey")
        assertEquals("base/FunctionDescriptor.UserDataKey", userDataKeyId?.asString())
    }

    @Test
    fun testInheritedNestedClassesFromCrossFileSuperclass(@TempDir tempDir: Path) {
        val pkgDir = tempDir.resolve("test")
        pkgDir.toFile().mkdirs()
        pkgDir.resolve("Parent.java").writeText(
            """
            package test;
            public class Parent {
                public class InnerA {}
                public class InnerB {}
            }
        """.trimIndent()
        )
        pkgDir.resolve("Child.java").writeText(
            """
            package test;
            public class Child extends Parent {}
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        val childId = ClassId(FqName("test"), Name.identifier("Child"))
        for (innerName in listOf("InnerA", "InnerB")) {
            val resolved = resolveInheritedNestedClass(finder, childId, innerName)
            assertEquals(ClassId(FqName("test"), FqName("Parent.$innerName"), isLocal = false), resolved)
        }
    }

    @Test
    fun testTypeParameterIdentityPreservedAcrossLookups(@TempDir tempDir: Path) {
        val pkgDir = tempDir.resolve("pkg")
        pkgDir.toFile().mkdirs()
        pkgDir.resolve("Outer.java").writeText(
            """
            package pkg;
            public class Outer<T> {
                public class Inner {
                    public T get() { return null; }
                }
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        // First lookup: Outer
        val outerId = ClassId(FqName("pkg"), Name.identifier("Outer"))
        val outer1 = finder.findClass(JavaClassFinder.Request(outerId))
        assertNotNull(outer1, "Expected to find pkg.Outer")

        // Second lookup: same ClassId — must be the exact same instance
        val outer2 = finder.findClass(JavaClassFinder.Request(outerId))
        assertSame(outer1, outer2, "Repeated findClass must return the same JavaClassOverAst instance")

        // Lookup via inner class: navigating Outer.Inner should reference the same Outer
        val innerId = ClassId(FqName("pkg"), FqName("Outer.Inner"), isLocal = false)
        val inner = finder.findClass(JavaClassFinder.Request(innerId))
        assertNotNull(inner, "Expected to find pkg.Outer.Inner")
        assertSame(outer1, inner.outerClass, "Inner class's outerClass must be the same Outer instance")

        // Type parameters on both references must be object-identical
        val tp1 = (outer1 as JavaClassOverAst).typeParameters.single()
        val tp2 = (outer2 as JavaClassOverAst).typeParameters.single()
        assertSame(tp1, tp2, "Type parameter instances must be identical (===) across lookups")
    }

    @Test
    fun testNestedClassTakesPriorityOverPackageClass(@TempDir tempDir: Path) {
        val pkgDir = tempDir.resolve("pkg")
        pkgDir.toFile().mkdirs()

        pkgDir.resolve("Base.java").writeText(
            """
            package pkg;
            public class Base {
                public static class Conflict {
                    public int fromBase;
                }
            }
        """.trimIndent()
        )

        pkgDir.resolve("Conflict.java").writeText(
            """
            package pkg;
            public class Conflict {
                public int fromTopLevel;
            }
        """.trimIndent()
        )

        pkgDir.resolve("Sub.java").writeText(
            """
            package pkg;
            public class Sub extends Base {
                public Conflict field;
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        val subId = ClassId(FqName("pkg"), Name.identifier("Sub"))
        val sub = finder.findClass(JavaClassFinder.Request(subId)) as JavaClassOverAst

        val field = sub.fields.single()
        val fieldType = field.type as JavaClassifierType

        // The simple name "Conflict" should resolve to Base.Conflict (inherited inner),
        // not to the top-level pkg.Conflict.
        val classifier = fieldType.classifier
        assertNotNull(classifier, "Conflict should resolve locally")
        // Inner class's outer class must be Base
        val outerClass = (classifier as? JavaClassOverAst)?.outerClass
        assertNotNull(outerClass, "Expected Conflict to resolve to Base.Conflict (inner class), but it has no outer class")
        assertEquals("Base", outerClass.name.asString(), "Expected Conflict to resolve to Base.Conflict (inner class)")
    }

    @Test
    fun testInheritedNestedClassAcrossMultipleDirectSupertypes(@TempDir tempDir: Path) {
        // Several direct supertypes at the same level: the walk must pick the single ancestor that
        // declares the nested class, and decline (null) when two unrelated ancestors declare it —
        // neither shadows the other, so the simple name is ambiguous (JLS 8.5).
        val pkgDir = tempDir.resolve("pkg")
        pkgDir.toFile().mkdirs()

        pkgDir.resolve("Left.java").writeText(
            """
            package pkg;
            public interface Left {
                class Inner {}
            }
        """.trimIndent()
        )

        pkgDir.resolve("Right.java").writeText(
            """
            package pkg;
            public interface Right {}
        """.trimIndent()
        )

        pkgDir.resolve("AlsoInner.java").writeText(
            """
            package pkg;
            public interface AlsoInner {
                class Inner {}
            }
        """.trimIndent()
        )

        pkgDir.resolve("Single.java").writeText(
            """
            package pkg;
            public class Single implements Left, Right {}
        """.trimIndent()
        )

        pkgDir.resolve("Ambiguous.java").writeText(
            """
            package pkg;
            public class Ambiguous implements Left, AlsoInner {}
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        val singleId = ClassId(FqName("pkg"), Name.identifier("Single"))
        val resolved = resolveInheritedNestedClass(finder, singleId, "Inner")
        assertEquals(ClassId(FqName("pkg"), FqName("Left.Inner"), isLocal = false), resolved)

        val ambiguousId = ClassId(FqName("pkg"), Name.identifier("Ambiguous"))
        val ambiguous = resolveInheritedNestedClass(finder, ambiguousId, "Inner")
        assertNull(ambiguous, "Inner is declared by two unrelated ancestors, so it must stay unresolved (JLS 8.5)")
    }

    @Test
    fun testQualifiedGenericSupertypeIsNotTruncatedWhenResolvingInheritedNestedClass(@TempDir tempDir: Path) {
        // Regression test for a `substringBefore('<')` truncation bug: `extends B<String>.C` was
        // mis-parsed as if it extended plain `B` (silently dropping `.C`), because the raw-text
        // resolver cut the reference at the first '<' *before* checking whether it was dotted, and
        // "B" alone (post-truncation) has no dot, so it was wrongly treated as a same-package,
        // non-qualified simple name.
        //
        // Asserted positively through the nested class `N` that `Derived` inherits: it is only
        // reachable if the supertype resolved to `a.B.C`. Under the truncation bug the ancestor
        // would be `a.B`, which has no `N`, and the resolution would silently yield null.
        val pkgDir = tempDir.resolve("a")
        pkgDir.toFile().mkdirs()
        pkgDir.resolve("B.java").writeText(
            """
            package a;
            public class B<T> {
                public static class C {
                    public static class N {}
                }
            }
        """.trimIndent()
        )
        pkgDir.resolve("Derived.java").writeText(
            """
            package a;
            public class Derived extends B<String>.C {}
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))
        val derivedId = ClassId(FqName("a"), Name.identifier("Derived"))

        val resolved = resolveInheritedNestedClass(finder, derivedId, "N")
        assertEquals(
            ClassId(FqName("a"), FqName("B.C.N"), isLocal = false),
            resolved,
            "Expected 'extends B<String>.C' to keep the qualified nested supertype, so that N resolves to a.B.C.N"
        )
    }

    @Test
    fun testClassifierAdapterForRoutesSourceBackedClassIdToCanonicalInstance(@TempDir tempDir: Path) {
        // Regression test for the classifierAdapterFor identity-routing fix: a source-backed
        // ClassId reached through the generic ClassId ladder must materialize to the SAME
        // JavaClassOverAst instance already used for direct same-file/cross-file navigation, not a
        // second, non-navigable FirBackedJavaClassAdapter wrapper (FIR matches JavaTypeParameter by
        // object identity, so a second instance would break outer-type-argument substitution).
        val pkgDir = tempDir.resolve("pkg")
        pkgDir.toFile().mkdirs()
        pkgDir.resolve("Target.java").writeText(
            """
            package pkg;
            public class Target {}
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))
        val targetId = ClassId(FqName("pkg"), Name.identifier("Target"))
        val direct = finder.findClass(JavaClassFinder.Request(targetId))
        assertNotNull(direct, "Expected to find pkg.Target")

        val tree = parseJavaToLightTree("package pkg;\nclass Dummy {}", 0)
        val context = JavaResolutionContext.create(tree, createDummyFirSessionForTests(), classFinder = finder)
        val viaAdapter = classifierAdapterFor(targetId, c = context)

        assertSame(
            direct,
            viaAdapter,
            "Expected classifierAdapterFor to route the source-backed ClassId to the canonical JavaClassOverAst instance"
        )
    }

    @Test
    fun testNonCanonicalTopLevelClassVisibility(@TempDir tempDir: Path) {
        val pkgDir = tempDir.resolve("pkg")
        pkgDir.toFile().mkdirs()

        pkgDir.resolve("Main.java").writeText(
            """
            package pkg;
            public class Main {}
            class Helper {}
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        // knownClassNamesInPackage should expose only "Main", not "Helper"
        val knownNames = finder.knownClassNamesInPackage(FqName("pkg"))
        assertTrue("Main" in knownNames, "Expected Main in known names, got $knownNames")
        assertFalse(
            "Helper" in knownNames,
            "Helper is a non-canonical class (in Main.java) and must NOT appear in knownClassNamesInPackage, got $knownNames"
        )

        // But Helper should still be findable by direct ClassId lookup
        val helperId = ClassId(FqName("pkg"), Name.identifier("Helper"))
        val helper = finder.findClass(JavaClassFinder.Request(helperId))
        assertNotNull(helper, "Expected to find pkg.Helper by direct ClassId lookup")
        assertEquals("Helper", helper.name.asString())
    }

    @Test
    fun testKnownClassNamesInPackage_singleFileRootIncludesNonBasenameClasses(@TempDir tempDir: Path) {
        // Mirrors the CLI `singleJavaFileRoots` fixture: SeveralClasses.java declares PackageLocal1
        // and PackageLocal2, but no type named "SeveralClasses". When passed as a single-file
        // source root, both names must be advertised in knownClassNamesInPackage and findable.
        val severalClassesFile = tempDir.resolve("SeveralClasses.java")
        severalClassesFile.writeText(
            """
            package lib.ext;
            class PackageLocal1 {}
            class PackageLocal2 {}
        """.trimIndent()
        )

        // Pass the .java file itself as the source root (not a directory)
        val finder = JavaClassFinderOverAstImpl(listOf(severalClassesFile))

        // Both non-basename classes should be advertised
        val knownNames = finder.knownClassNamesInPackage(FqName("lib.ext"))
        assertTrue(
            "PackageLocal1" in knownNames,
            "Expected PackageLocal1 in known names for single-file root, got $knownNames"
        )
        assertTrue(
            "PackageLocal2" in knownNames,
            "Expected PackageLocal2 in known names for single-file root, got $knownNames"
        )

        // Both should be findable by ClassId
        val pl1 = finder.findClass(JavaClassFinder.Request(ClassId(FqName("lib.ext"), Name.identifier("PackageLocal1"))))
        assertNotNull(pl1, "Expected to find lib.ext.PackageLocal1")
        assertEquals("PackageLocal1", pl1.name.asString())

        val pl2 = finder.findClass(JavaClassFinder.Request(ClassId(FqName("lib.ext"), Name.identifier("PackageLocal2"))))
        assertNotNull(pl2, "Expected to find lib.ext.PackageLocal2")
        assertEquals("PackageLocal2", pl2.name.asString())
    }

    @Test
    fun testKnownClassNamesInPackage_directoryRootExcludesNonCanonicalNames(@TempDir tempDir: Path) {
        // Same file as above, but under a directory root: non-canonical names must NOT be
        // advertised in knownClassNamesInPackage (KT-4455 / PSI parity).
        val libExtDir = tempDir.resolve("lib/ext")
        libExtDir.toFile().mkdirs()
        libExtDir.resolve("SeveralClasses.java").writeText(
            """
            package lib.ext;
            class PackageLocal1 {}
            class PackageLocal2 {}
        """.trimIndent()
        )

        // Directory root — KT-4455 basename gate applies
        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        val knownNames = finder.knownClassNamesInPackage(FqName("lib.ext"))
        // Neither PackageLocal1 nor PackageLocal2 should be advertised because the file
        // basename "SeveralClasses" doesn't match either class name
        assertFalse(
            "PackageLocal1" in knownNames,
            "PackageLocal1 must NOT appear in knownClassNamesInPackage for directory root, got $knownNames"
        )
        assertFalse(
            "PackageLocal2" in knownNames,
            "PackageLocal2 must NOT appear in knownClassNamesInPackage for directory root, got $knownNames"
        )
    }

    @Test
    fun testWrongPackageFileAtDirectoryRootIsNotFound(@TempDir tempDir: Path) {
        // A.java declares `package foo;` but lives directly under the directory root (not in a
        // `foo/` subdirectory). Under a directory root the package is derived from the path, so
        // neither ClassId resolves — javac and PSI (the CLI `javaSrcWrongPackage` fixture, KT-11474)
        // report the same.
        val aFile = tempDir.resolve("A.java")
        aFile.writeText(
            """
            package foo;
            public class A {
                public static class Nested {}
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(tempDir))

        val fooAId = ClassId(FqName("foo"), Name.identifier("A"))
        assertFalse(finder.isClassInIndex(fooAId), "foo.A must NOT be in index for a directory root")
        assertNull(finder.findClass(JavaClassFinder.Request(fooAId)), "foo.A must NOT be findable for a directory root")

        val rootAId = ClassId(FqName.ROOT, Name.identifier("A"))
        assertFalse(finder.isClassInIndex(rootAId), "Root-package A must NOT be in index")
        assertNull(finder.findClass(JavaClassFinder.Request(rootAId)), "Root-package A must NOT be findable")

        val nestedId = ClassId(FqName("foo"), FqName("A.Nested"), isLocal = false)
        assertNull(finder.findClass(JavaClassFinder.Request(nestedId)), "foo.A.Nested must NOT be findable")
    }

    @Test
    fun testWrongPackageFileAsSingleFileRootIsFoundByDeclaredPackage(@TempDir tempDir: Path) {
        // Same file as above, passed as a single-file source root: there is no path to derive the
        // package from, so the declared package wins, as in PSI's `SingleJavaFileRootsIndex`.
        val aFile = tempDir.resolve("A.java")
        aFile.writeText(
            """
            package foo;
            public class A {
                public static class Nested {}
            }
        """.trimIndent()
        )

        val finder = JavaClassFinderOverAstImpl(listOf(aFile))

        val fooAId = ClassId(FqName("foo"), Name.identifier("A"))
        assertTrue(finder.isClassInIndex(fooAId), "Expected foo.A to be in index")
        val fooA = finder.findClass(JavaClassFinder.Request(fooAId))
        assertNotNull(fooA, "Expected to find foo.A by declared package")
        assertEquals("A", fooA.name.asString())

        val rootAId = ClassId(FqName.ROOT, Name.identifier("A"))
        assertFalse(finder.isClassInIndex(rootAId), "Root-package A must NOT be in index")
        assertNull(finder.findClass(JavaClassFinder.Request(rootAId)), "Root-package A must NOT be findable")

        val nestedId = ClassId(FqName("foo"), FqName("A.Nested"), isLocal = false)
        val nested = finder.findClass(JavaClassFinder.Request(nestedId))
        assertNotNull(nested, "Expected to find foo.A.Nested")
        assertEquals("Nested", nested.name.asString())
    }

    @Test
    fun testSourceRootsOnZipFileSystem(@TempDir tempDir: Path) {
        val zipUri = URI.create("jar:" + tempDir.resolve("sources.zip").toUri())
        FileSystems.newFileSystem(zipUri, mapOf("create" to "true")).use { fs ->
            val fooFile = fs.getPath("/src/com/example/Foo.java")
            fooFile.parent.createDirectories()
            fooFile.writeBytes(
                "package com.example;\n// Latin-1 byte: ".toByteArray() + 0xE9.toByte() + "\npublic class Foo {}\n".toByteArray()
            )
            val barFile = fs.getPath("/single/Bar.java")
            barFile.parent.createDirectories()
            barFile.writeText("package lib;\nclass Bar {}\n")

            val finder = JavaClassFinderOverAstImpl(listOf(fs.getPath("/src"), barFile))

            assertEquals(listOf(FqName("com.example")), finder.subPackagesOf(FqName("com")).toList())
            assertEquals(setOf("Foo"), finder.knownClassNamesInPackage(FqName("com.example")))
            val foo = finder.findClass(JavaClassFinder.Request(ClassId(FqName("com.example"), Name.identifier("Foo"))))
            assertNotNull(foo, "Expected to find com.example.Foo in a zip source root")
            assertEquals("Foo", foo.name.asString())

            val bar = finder.findClass(JavaClassFinder.Request(ClassId(FqName("lib"), Name.identifier("Bar"))))
            assertNotNull(bar, "Expected to find lib.Bar from a single-file root in a zip")
        }
    }

    @Test
    fun testByteOrderMarkDoesNotHideThePackage(@TempDir tempDir: Path) {
        val content = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
                "package bom.pkg;\npublic class Foo {}\n".toByteArray()
        val dirRoot = tempDir.resolve("dir")
        dirRoot.resolve("bom/pkg").createDirectories()
        dirRoot.resolve("bom/pkg/Foo.java").writeBytes(content)
        val singleFileRoot = tempDir.resolve("single/Foo.java")
        singleFileRoot.parent.createDirectories()
        singleFileRoot.writeBytes(content)

        for (root in listOf(dirRoot, singleFileRoot)) {
            val finder = JavaClassFinderOverAstImpl(listOf(root))
            val foo = finder.findClass(JavaClassFinder.Request(ClassId(FqName("bom.pkg"), Name.identifier("Foo"))))
            assertNotNull(foo, "Expected to find bom.pkg.Foo from $root")
            assertEquals("bom.pkg.Foo", foo.fqName?.asString(), "The package of $root must not be lost to the byte order mark")
        }
    }

    @Test
    fun testSourceRootWithFailingDirectoryIteration(@TempDir tempDir: Path) {
        // Indexing must treat the failed listing of the first root as a miss instead of aborting:
        // the broken root's class is not found, and the other roots are still searched.
        val brokenRoot = tempDir.resolve("broken")
        val boomedFile = brokenRoot.resolve("com/example/Boomed.java")
        boomedFile.parent.createDirectories()
        boomedFile.writeText("package com.example;\npublic class Boomed {}\n")
        val goodRoot = tempDir.resolve("good")
        val fineFile = goodRoot.resolve("com/example/Fine.java")
        fineFile.parent.createDirectories()
        fineFile.writeText("package com.example;\npublic class Fine {}\n")

        val finder = JavaClassFinderOverAstImpl(listOf(FailingDirectoryIterationFileSystem.wrap(brokenRoot), goodRoot))

        val boomedId = ClassId(FqName("com.example"), Name.identifier("Boomed"))
        assertNull(finder.findClass(JavaClassFinder.Request(boomedId)), "com.example.Boomed must be a miss, not an error")
        val fineId = ClassId(FqName("com.example"), Name.identifier("Fine"))
        val fine = finder.findClass(JavaClassFinder.Request(fineId))
        assertNotNull(fine, "Other roots must still be searched when one root's listing fails")
        assertEquals("Fine", fine.name.asString())

        // The broken root contributes no sub-packages and no classes; the good root still does.
        assertEquals(listOf(FqName("com.example")), finder.subPackagesOf(FqName("com")).toList())
        assertEquals(setOf("Fine"), finder.knownClassNamesInPackage(FqName("com.example")))
    }
}

// A file system whose directory streams fail during iteration. Everything else delegates to
// the default file system. Exists for testing purposes only.
private object FailingDirectoryIterationFileSystem : FileSystem() {
    private val delegate: FileSystem = FileSystems.getDefault()

    override fun provider(): FileSystemProvider = FailingDirectoryIterationProvider

    override fun close() = Unit

    override fun isOpen(): Boolean = delegate.isOpen

    override fun isReadOnly(): Boolean = delegate.isReadOnly

    override fun getSeparator(): String = delegate.separator

    override fun getRootDirectories(): MutableIterable<Path> = delegate.rootDirectories

    override fun getFileStores(): MutableIterable<FileStore> = delegate.fileStores

    override fun supportedFileAttributeViews(): MutableSet<String> = delegate.supportedFileAttributeViews()

    override fun getPath(first: String, vararg more: String): Path = wrap(delegate.getPath(first, *more))

    override fun getPathMatcher(syntaxAndPattern: String): PathMatcher = delegate.getPathMatcher(syntaxAndPattern)

    override fun getUserPrincipalLookupService(): UserPrincipalLookupService = delegate.userPrincipalLookupService

    override fun newWatchService(): WatchService = delegate.newWatchService()

    fun wrap(delegatePath: Path): Path =
        if (delegatePath is FailingDirectoryIterationPath) delegatePath else FailingDirectoryIterationPath(delegatePath)
}

private object FailingDirectoryIterationProvider : FileSystemProvider() {
    private val delegate: FileSystemProvider = FileSystems.getDefault().provider()

    private fun Path.toDelegatePath(): Path = (this as? FailingDirectoryIterationPath)?.delegate ?: this

    override fun getScheme(): String = delegate.scheme

    override fun newFileSystem(uri: URI, env: MutableMap<String, *>): FileSystem = throw UnsupportedOperationException()

    override fun getFileSystem(uri: URI): FileSystem = throw UnsupportedOperationException()

    override fun getPath(uri: URI): Path = throw UnsupportedOperationException()

    override fun newByteChannel(
        path: Path,
        options: MutableSet<out OpenOption>,
        vararg attrs: FileAttribute<*>,
    ): SeekableByteChannel = delegate.newByteChannel(path.toDelegatePath(), options, *attrs)

    override fun newDirectoryStream(dir: Path, filter: DirectoryStream.Filter<in Path>): DirectoryStream<Path> {
        val stream = delegate.newDirectoryStream(dir.toDelegatePath(), filter)
        return object : DirectoryStream<Path> {
            override fun iterator(): MutableIterator<Path> = object : MutableIterator<Path> {
                // The stream opens fine; iteration fails like an I/O error during listing on a
                // real file system does, wrapped into the unchecked DirectoryIteratorException.
                override fun hasNext(): Boolean =
                    throw DirectoryIteratorException(IOException("simulated I/O error while listing"))

                override fun next(): Path =
                    throw DirectoryIteratorException(IOException("simulated I/O error while listing"))

                override fun remove() = throw UnsupportedOperationException()
            }

            override fun close() = stream.close()
        }
    }

    override fun createDirectory(dir: Path, vararg attrs: FileAttribute<*>) {
        delegate.createDirectory(dir.toDelegatePath(), *attrs)
    }

    override fun delete(path: Path) {
        delegate.delete(path.toDelegatePath())
    }

    override fun copy(source: Path, target: Path, vararg options: CopyOption) {
        delegate.copy(source.toDelegatePath(), target.toDelegatePath(), *options)
    }

    override fun move(source: Path, target: Path, vararg options: CopyOption) {
        delegate.move(source.toDelegatePath(), target.toDelegatePath(), *options)
    }

    override fun isSameFile(path: Path, path2: Path): Boolean =
        delegate.isSameFile(path.toDelegatePath(), path2.toDelegatePath())

    override fun isHidden(path: Path): Boolean = delegate.isHidden(path.toDelegatePath())

    override fun getFileStore(path: Path): FileStore = delegate.getFileStore(path.toDelegatePath())

    override fun checkAccess(path: Path, vararg modes: AccessMode) {
        delegate.checkAccess(path.toDelegatePath(), *modes)
    }

    override fun <V : FileAttributeView> getFileAttributeView(path: Path, type: Class<V>, vararg options: LinkOption): V? =
        delegate.getFileAttributeView(path.toDelegatePath(), type, *options)

    override fun <A : BasicFileAttributes> readAttributes(path: Path, type: Class<A>, vararg options: LinkOption): A =
        delegate.readAttributes(path.toDelegatePath(), type, *options)

    override fun readAttributes(path: Path, attributes: String, vararg options: LinkOption): MutableMap<String, Any> =
        delegate.readAttributes(path.toDelegatePath(), attributes, *options)

    override fun setAttribute(path: Path, attribute: String, value: Any, vararg options: LinkOption) {
        delegate.setAttribute(path.toDelegatePath(), attribute, value, *options)
    }
}

private class FailingDirectoryIterationPath(
    val delegate: Path,
) : Path by delegate {
    override fun getFileSystem(): FileSystem = FailingDirectoryIterationFileSystem
}
