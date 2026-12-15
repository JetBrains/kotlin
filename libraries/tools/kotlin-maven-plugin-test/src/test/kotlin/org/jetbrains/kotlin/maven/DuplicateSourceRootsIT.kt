/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.jetbrains.kotlin.maven.test.*
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import org.w3c.dom.Element
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.readText
import kotlin.io.path.writeText

@DisplayName("Duplicate source roots")
class DuplicateSourceRootsIT : KotlinMavenTestBase() {

    @MavenTest
    @DisplayName("KT-88152: Relative source roots in Java 9 module compile correctly")
    fun testJava9RelativeSourceRoots(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            relativizeSourceDirs()

            build("package") {
                assertJarExistsAndNotEmpty("target/test-sourceRootsRegisteredSeveralTimes-1.0-SNAPSHOT.jar")
                assertFileExists("target/classes/foo/bar/Foo.class")
                assertFileExists("target/classes/koo/bar/Koo.class")
                assertFileExists("target/classes/module-info.class")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-88152: Relative source roots with a leading .. in Java 9 module compile correctly")
    fun testJava9RelativeSourceRootsWithLeadingParent(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            relativizeSourceDirs("../${workDir.fileName}/")

            build("package") {
                assertJarExistsAndNotEmpty("target/test-sourceRootsRegisteredSeveralTimes-1.0-SNAPSHOT.jar")
                assertFileExists("target/classes/foo/bar/Foo.class")
                assertFileExists("target/classes/koo/bar/Koo.class")
                assertFileExists("target/classes/module-info.class")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-88152: Kotlin file in a relative Java source root isn't reported as a duplicate")
    fun testJava9RelativeSourceRootsWithKotlinInJavaRoot(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            relativizeSourceDirs()
            workDir.resolve("src/main/java/foo/bar/InJavaRoot.kt").writeText("package foo.bar\n\nclass InJavaRoot\n")

            // Incremental compilation is on in this project, and the warning is only printed when it's off
            build(
                "package",
                buildOptions = buildOptions.copy(extraMavenProperties = mapOf("kotlin.compiler.incremental" to "false"))
            ) {
                assertBuildLogDoesNotContain("Duplicate source root")
                assertJarExistsAndNotEmpty("target/test-sourceRootsRegisteredSeveralTimes-1.0-SNAPSHOT.jar")
                assertFileExists("target/classes/foo/bar/InJavaRoot.class")
                assertFileExists("target/classes/module-info.class")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-88152: Nested source roots in Java 9 module compile correctly")
    fun testJava9NestedSourceRoots(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            // src/main contains src/main/java, which is also the compile source root
            modifySourceDirs("compile") { listOf("src/main") }

            build("package") {
                assertJarExistsAndNotEmpty("target/test-sourceRootsRegisteredSeveralTimes-1.0-SNAPSHOT.jar")
                assertFileExists("target/classes/foo/bar/Foo.class")
                assertFileExists("target/classes/koo/bar/Koo.class")
                assertFileExists("target/classes/module-info.class")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-88152: Test source root listed twice in Java 9 module compiles correctly")
    fun testJava9TestSourceRootListedTwice(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            // Skip javac, which would need the test module to require the main one
            modifySourceDirs("test-compile") { listOf("src/test/kotlin", "src/test/java", "${BASEDIR}src/test/java") }
            modifyPomXml {
                findOrCreateMavenCompilerPlugin().findExecution("java-test-compile").setChildText("phase", "none")
            }
            workDir.resolve("src/test/java/module-info.java").also { it.parent.createDirectories() }
                .writeText("module foo.bar.test {\n  requires kotlin.stdlib;\n}\n")
            workDir.resolve("src/test/kotlin/koo/bar/KooTest.kt").also { it.parent.createDirectories() }
                .writeText("package koo.bar\n\nclass KooTest\n")

            build("test-compile") {
                assertFileExists("target/test-classes/koo/bar/KooTest.class")
            }
        }
    }

    @MavenTest
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("KT-88152: A class is still generated for a symlinked Kotlin file")
    fun testJava9SymlinkedKotlinFile(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            val kotlinDir = workDir.resolve("src/main/kotlin/koo/bar")
            kotlinDir.resolve("A.kt").writeText("package koo.bar\n\nprivate fun helper() = 1\n")
            Files.createSymbolicLink(kotlinDir.resolve("B.kt"), Path("A.kt"))

            build("package") {
                assertFileExists("target/classes/koo/bar/AKt.class")
                assertFileExists("target/classes/koo/bar/BKt.class")
                assertFileExists("target/classes/module-info.class")
            }
        }
    }

    @MavenTest
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("KT-88152: module-info.java symlinked to a file with another name is passed to the Kotlin compiler")
    fun testJava9SymlinkedModuleInfoWithOtherName(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            val moduleInfo = workDir.resolve("src/main/java/module-info.java")
            val descriptors = workDir.resolve("descriptors").createDirectories()
            descriptors.resolve("Descriptor.java").writeText(moduleInfo.readText())
            moduleInfo.deleteExisting()
            Files.createSymbolicLink(moduleInfo, Path("../../../descriptors/Descriptor.java"))
            // List the symlink's target directory first
            modifySourceDirs("compile") { listOf("${BASEDIR}descriptors") + it }

            // javac rejects a module-info.java symlinked to a file with another name, so run only the Kotlin step
            build(
                "compile",
                buildOptions = buildOptions.copy(extraMavenProperties = mapOf("maven.main.skip" to "true"))
            ) {
                assertFileExists("target/classes/koo/bar/Koo.class")
            }
        }
    }

    @MavenTest
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("KT-88152: module-info.java symlinked into another source root is passed to the Kotlin compiler only once")
    fun testJava9SymlinkedModuleInfoInAnotherRoot(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-sourceRootsRegisteredSeveralTimes", mavenVersion) {
            val alias = workDir.resolve("src/alias").createDirectories()
            Files.createSymbolicLink(alias.resolve("module-info.java"), Path("../main/java/module-info.java"))
            modifySourceDirs("compile") { it + "${BASEDIR}src/alias" }

            build("package") {
                assertFileExists("target/classes/koo/bar/Koo.class")
                assertFileExists("target/classes/module-info.class")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-88152: Java 9 module with relative source roots and extensions enabled compiles correctly")
    fun testJava9RelativeSourceRootsWithExtensions(mavenVersion: TestVersions.Maven) {
        testProject("java9/test-relativeSourceRootsWithExtensions", mavenVersion) {
            build("package") {
                assertJarExistsAndNotEmpty("target/test-relativeSourceRootsWithExtensions-1.0-SNAPSHOT.jar")
                assertFileExists("target/classes/org/example/app/Main.class")
                assertFileExists("target/classes/org/example/k/Greeter.class")
                assertFileExists("target/classes/module-info.class")
            }
        }
    }

    private fun MavenTestProject.relativizeSourceDirs(prefix: String = "") {
        for (executionId in listOf("compile", "test-compile")) {
            modifySourceDirs(executionId) { dirs -> dirs.map { prefix + it.removePrefix(BASEDIR) } }
        }
    }

    /** Fails if the execution has no `<sourceDirs>` or if [transform] doesn't change them. */
    private fun MavenTestProject.modifySourceDirs(executionId: String, transform: (List<String>) -> List<String>) {
        modifyPomXml {
            val sourceDirs = findKotlinPlugin().findExecution(executionId).getElementsByTagName("sourceDirs").item(0) as? Element
                ?: error("Execution '$executionId' has no <sourceDirs>")
            val before = (0 until sourceDirs.childNodes.length).map { sourceDirs.childNodes.item(it) }
                .filterIsInstance<Element>().map { it.textContent }
            val after = transform(before)
            check(after != before) { "<sourceDirs> of execution '$executionId' is unchanged: $before" }
            while (sourceDirs.hasChildNodes()) sourceDirs.removeChild(sourceDirs.firstChild)
            after.forEach { sourceDirs.appendXmlFragment("<sourceDir>$it</sourceDir>") }
        }
    }

    private fun Element.setChildText(tagName: String, text: String) {
        val child = getElementsByTagName(tagName).item(0) ?: error("No <$tagName> in <$nodeName>")
        child.textContent = text
    }

    private companion object {
        const val BASEDIR = $$"${project.basedir}/"
    }
}
