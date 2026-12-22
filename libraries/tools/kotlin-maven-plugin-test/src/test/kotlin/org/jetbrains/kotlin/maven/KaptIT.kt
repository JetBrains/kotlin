/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.maven

import org.jetbrains.kotlin.maven.test.*
import org.junit.jupiter.api.DisplayName

@DisplayName("KAPT annotation processing")
class KaptIT : KotlinMavenTestBase() {

    @MavenTest
    @DisplayName("KAPT annotationProcessorPaths is applied without explicit version in pom.xml")
    fun testKaptAnnotationProcessorPathsWithoutVersion(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-annotationProcessorPaths-without-version", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertJarExistsAndNotEmpty("app-with-kapt/target/app-with-kapt-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app-with-kapt/target/generated-sources/kaptKotlin/compile/MyClass.kt"
                ) { "KAPT-generated Kotlin extension file was not found" }
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT generates Kotlin code from annotation processor")
    fun testKaptGenerateKotlinCode(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-generateKotlinCode", mavenVersion) {
            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertBuildLogContains(
                    "[INFO] [kapt] Kapt is enabled.",
                    "[INFO] [kapt] Annotation processors: example.ExampleAnnotationProcessor"
                )
                assertJarExistsAndNotEmpty("app/target/app-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/MyClass.kt"
                ) { "KAPT-generated Kotlin extension file was not found" }
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT generates Kotlin code from annotation processor using jtree stub generation mode")
    fun testKaptGenerateKotlinCodeUsingJTreeStubMode(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-generateKotlinCode", mavenVersion) {
            modifyPomXml("app/pom.xml") {
                val kaptConfiguration = findKotlinPlugin().findExecution("kapt").getOrCreateChild("configuration")
                kaptConfiguration.getOrCreateChild("stubGenerationScheme").textContent = "jtree"
            }

            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertBuildLogContains(
                    "[INFO] [kapt] Kapt is enabled.",
                    // the scheme reached the compiler rather than being dropped silently, which would leave
                    // this test running the default 'direct' scheme and testing nothing
                    "plugin:org.jetbrains.kotlin.kapt3:stubGenerationScheme=jtree",
                    "[INFO] [kapt] Annotation processors: example.ExampleAnnotationProcessor"
                )
                assertJarExistsAndNotEmpty("app/target/app-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/MyClass.kt"
                ) { "KAPT-generated Kotlin extension file was not found" }
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT writes stubs in parallel in direct stub generation mode")
    fun testKaptParallelStubWritesInDirectStubMode(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-generateKotlinCode", mavenVersion) {
            modifyPomXml("app/pom.xml") {
                val kaptConfiguration = findKotlinPlugin().findExecution("kapt").getOrCreateChild("configuration")
                kaptConfiguration.getOrCreateChild("stubGenerationScheme").textContent = "direct"
                kaptConfiguration.getOrCreateChild("stubWriterThreads").textContent = "4"
            }

            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertBuildLogContains(
                    "[INFO] [kapt] Kapt is enabled.",
                    // the option reached the compiler rather than being dropped silently; only the first line of
                    // kapt's options dump carries the "[INFO] [kapt]" prefix, the rest are printed raw
                    "Stub writer threads: 4",
                    "[INFO] [kapt] Annotation processors: example.ExampleAnnotationProcessor"
                )
                assertJarExistsAndNotEmpty("app/target/app-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/MyClass.kt"
                ) { "KAPT-generated Kotlin extension file was not found" }
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT generates stubs in header mode")
    fun testKaptHeaderMode(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-generateKotlinCode", mavenVersion) {
            modifyPomXml("app/pom.xml") {
                val kaptConfiguration = findKotlinPlugin().findExecution("kapt").getOrCreateChild("configuration")
                kaptConfiguration.getOrCreateChild("headerMode").textContent = "true"
            }

            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertBuildLogContains(
                    "[INFO] [kapt] Kapt is enabled.",
                    "Skip function body resolution during stub generation: true",
                    "[INFO] [kapt] Annotation processors: example.ExampleAnnotationProcessor"
                )
                assertJarExistsAndNotEmpty("app/target/app-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/MyClass.kt"
                ) { "KAPT-generated Kotlin extension file was not found" }
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT processes Dagger annotations on JDK 17")
    fun testDaggerAnnotationProcessing(mavenVersion: TestVersions.Maven) {
        testProject("java8/test-dagger-maven-example", mavenVersion) {
            build(
                "package",
                expectedToFail = false,
                buildOptions = buildOptions.copy(
                    javaVersion = TestVersions.Java.JDK_17,
                    extraMavenProperties = mapOf("kotlinCompilerJdk" to context.getJavaHomeString(TestVersions.Java.JDK_17))
                )
            ) {
                assertJarExistsAndNotEmpty("target/dagger-maven-example-1.0-SNAPSHOT.jar")
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT respects includeCompileClasspath=false in kapt mojo configuration")
    fun testKaptIncludeCompileClasspathDisabledInKaptMojo(mavenVersion: TestVersions.Maven) {
        // first run with no options set
        testProject("test-kapt-include-compile-classpath-disabled", mavenVersion) {
            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertBuildLogContains(
                    "[INFO] [kapt] Kapt is enabled.",
                    "[INFO] [kapt] Need to discovery annotation processors in the AP classpath",
                    "[INFO] [kapt] Annotation processors: example.ExampleAnnotationProcessor, example.AnotherAnnotationProcessor",
                    "[WARNING] Annotation processors discovery from compile classpath is deprecated.",
                    "Set 'kapt.include.compile.classpath=false' to disable discovery.",
                    "The following files, containing annotation processors, are not present in KAPT classpath:",
                    "another-annotation-processor-1.0-SNAPSHOT.jar'",
                    "Add corresponding dependencies to the <annotationProcessorPaths> section of the kapt configuration."
                )
                // The warning must be emitted once per goal: the check runs in execute() before the skip
                // decision and must not run a second time in configureSpecificCompilerArguments.
                assertBuildLogLineCount(
                    "[WARNING] Annotation processors discovery from compile classpath is deprecated.",
                    1
                )
                assertJarExistsAndNotEmpty("app/target/app-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/MyClass.kt"
                )
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/anotherMyClass.kt"
                )
            }

            // then run with the includeCompileClasspath disabled
            build(
                "package", "-X", "-Dkapt.include.compile.classpath=false",
                expectedToFail = false
            ) {
                assertBuildLogContains(
                    "plugin:org.jetbrains.kotlin.kapt3:includeCompileClasspath=false",
                    "[INFO] [kapt] Kapt is enabled.",
                    "[INFO] [kapt] Need to discovery annotation processors in the AP classpath",
                    "[INFO] [kapt] Annotation processors: example.ExampleAnnotationProcessor",
                )
                assertBuildLogDoesNotContain(
                    "[INFO] [kapt] Annotation processors: example.ExampleAnnotationProcessor, example.AnotherAnnotationProcessor",
                    "[WARNING] Annotation processors discovery from compile classpath is deprecated.",
                )
                assertJarExistsAndNotEmpty("app/target/app-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/MyClass.kt"
                )
                assertFileDoesNotExist(
                    "app/target/generated-sources/kaptKotlin/compile/anotherMyClass.kt"
                )
            }
        }
    }
    
    @MavenTest
    @DisplayName("KAPT with allopen generates Dagger sources on JDK 8")
    fun testKaptWithAllopenOnJdk8(mavenVersion: TestVersions.Maven) {
        testProject("java8/test-kapt-allopen", mavenVersion) {
            build(
                "package",
                expectedToFail = false,
                buildOptions = buildOptions.copy(
                    javaVersion = TestVersions.Java.JDK_17,
                    extraMavenProperties = mapOf("kotlinCompilerJdk" to context.getJavaHomeString(TestVersions.Java.JDK_17))
                )
            ) {
                assertJarExistsAndNotEmpty("target/dagger-maven-example-1.0-SNAPSHOT.jar")
                assertFileExists("target/generated-sources/kapt/compile/coffee/CoffeeMaker_Factory.java")
            }
        }
    }

    @MavenTest
    @DisplayName("Lombok with KAPT produces generated Java helpers, Kotlin extensions, and stubs")
    fun testLombokWithKapt(mavenVersion: TestVersions.Maven) {
        testProject("test-lombok-with-kapt", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertPluginApplied("lombok")
                assertJarExistsAndNotEmpty("annotation-processor/target/lombok-kapt-annotation-processor-1.0-SNAPSHOT.jar")
                assertJarExistsAndNotEmpty("app/target/lombok-kapt-app-1.0-SNAPSHOT.jar")
                assertFileExists(
                    "app/target/generated-sources/kapt/compile/cats/CatHouseHelper.java"
                ) { "KAPT-generated Java helper class was not found" }
                assertFileExists(
                    "app/target/generated-sources/kaptKotlin/compile/cats/CatHouseExtensions.kt"
                ) { "KAPT-generated Kotlin extension file was not found" }
                assertFileExists(
                    "app/target/kaptStubs/compile/cats/CatHouse.java"
                ) { "KAPT stub for CatHouse was not found" }
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT with allopen and extensions enabled generates Dagger sources on JDK 8")
    fun testKaptWithAllopenAndSmartDefaultsOnJdk8(mavenVersion: TestVersions.Maven) {
        testProject("java8/test-enable-extensions-kapt-allopen", mavenVersion) {
            build(
                "package",
                expectedToFail = false,
                buildOptions = buildOptions.copy(
                    javaVersion = TestVersions.Java.JDK_17,
                    extraMavenProperties = mapOf("kotlinCompilerJdk" to context.getJavaHomeString(TestVersions.Java.JDK_17))
                )
            ) {
                assertJarExistsAndNotEmpty("target/test-enable-extensions-kapt-allopen-1.0-SNAPSHOT.jar")
                assertFileExists("target/generated-sources/kapt/compile/coffee/CoffeeMaker_Factory.java")
            }
        }
    }

    @MavenTest
    @DisplayName("KAPT runs after standard resources are copied and can access them")
    fun testKaptHasAccessToResources(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-hasAccessToResources", mavenVersion) {
            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertFileContains(
                    "app/target/generated-sources/kaptKotlin/compile/MyClass.kt",
                    "fun MyClass.customToString() = \"OK\""
                )
            }
        }
    }

    @MavenTest
    @DisplayName("KT-91878: kapt goals bound by smart defaults are a no-op when no annotation processors are configured")
    fun testKaptSkippedWhenNoAnnotationProcessorsConfigured(mavenVersion: TestVersions.Maven) {
        testProject("test-smart-defaults-kapt-without-processors", mavenVersion) {
            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertSmartDefaultsEnabled()

                // the project itself still compiles and its tests pass
                assertFileExists("target/classes/hello/HelloKt.class")
                assertFileExists("target/test-classes/hello/HelloTest.class")
                assertTestsPassed(1)

                assertGoalLogContains("kapt", "Skipping kapt: no annotation processors to run")
                assertGoalLogContains("test-kapt", "Skipping kapt: no annotation processors to run")

                // the lifecycle-bound kapt goals must not reach the compiler at all
                assertBuildLogDoesNotContain("[kapt] No annotation processors provided. Skip KAPT processing.")

                // exactly one Kotlin compiler invocation per source set: 'compile' and 'test-compile',
                // no kapt-related ones
                assertBuildLogLineCount("Options for KOTLIN DAEMON", 2)

                // no kapt stubs or generated-sources directories are created
                assertFileDoesNotExist("target/kaptStubs") {
                    "Kapt stubs directory was created even though no annotation processors are configured"
                }
                assertFileDoesNotExist("target/generated-sources/kapt") {
                    "Kapt generated-sources directory was created even though no annotation processors are configured"
                }
                assertFileDoesNotExist("target/generated-sources/kaptKotlin") {
                    "Kapt Kotlin generated-sources directory was created even though no annotation processors are configured"
                }
            }
        }
    }

    @MavenTest
    @DisplayName("KT-91878: kapt drops stale generated sources when the last processor is removed (rebuild without clean)")
    fun testKaptDropsStaleGeneratedSourcesWhenProcessorsRemoved(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-generateKotlinCode", mavenVersion) {
            build(
                "package",
                expectedToFail = false
            ) {
                assertFileExists("app/target/generated-sources/kaptKotlin/compile/MyClass.kt")
            }

            modifyPomXml("app/pom.xml") {
                val kaptConfiguration = findKotlinPlugin().findExecution("kapt").getOrCreateChild("configuration")
                kaptConfiguration.removeChildren("annotationProcessors")
                kaptConfiguration.removeChildren("annotationProcessorPaths")
            }

            build(
                "package", "-Dkapt.include.compile.classpath=false",
                expectedToFail = false
            ) {
                assertBuildLogContains("[INFO] Skipping kapt: no annotation processors to run")
                assertFileDoesNotExist("app/target/generated-sources/kaptKotlin/compile/MyClass.kt") {
                    "Stale KAPT-generated source survived a rebuild without processors"
                }
                assertFileDoesNotExist("app/target/generated-sources/kaptKotlin/compile")
                assertFileDoesNotExist("app/target/kaptStubs/compile")
            }
        }
    }

    @MavenTest
    @DisplayName("KT-91878: compile-classpath deprecation warning is emitted even when the kapt goals are skipped")
    fun testKaptWarnsAboutCompileClasspathProcessorsWhenSkipping(mavenVersion: TestVersions.Maven) {
        testProject("test-kapt-compile-classpath-processor-without-paths", mavenVersion) {
            build(
                "package", "-X",
                expectedToFail = false
            ) {
                assertSmartDefaultsEnabled()

                // No <annotationProcessorPaths> is configured: both goals skip ...
                assertGoalLogContains("kapt", "Skipping kapt: no annotation processors to run")
                assertGoalLogContains("test-kapt", "Skipping kapt: no annotation processors to run")

                // ... but the build author is still warned that the processor on the compile classpath is
                // only reachable via the deprecated compile-classpath discovery.
                assertGoalLogContains(
                    "kapt",
                    "[WARNING] Annotation processors discovery from compile classpath is deprecated.",
                    "Set 'kapt.include.compile.classpath=false' to disable discovery.",
                    "annotation-processor-1.0-SNAPSHOT.jar'",
                    "Add corresponding dependencies to the <annotationProcessorPaths> section of the kapt configuration."
                )
                assertGoalLogContains(
                    "test-kapt",
                    "[WARNING] Annotation processors discovery from compile classpath is deprecated."
                )

                // Classpath-discovered processors don't run on an empty annotation processor path (KT-92572),
                // so nothing is generated and the goals never reach the compiler.
                assertBuildLogDoesNotContain("[kapt] No annotation processors provided. Skip KAPT processing.")
                assertFileDoesNotExist("app/target/generated-sources/kaptKotlin/compile") {
                    "Kapt generated-sources directory was created even though annotation processing was skipped"
                }
                assertFileDoesNotExist("app/target/kaptStubs") {
                    "Kapt stubs directory was created even though annotation processing was skipped"
                }

                assertFileExists("app/target/classes/app/MainKt.class")
                assertTestsPassed(1)
            }
        }
    }
}
