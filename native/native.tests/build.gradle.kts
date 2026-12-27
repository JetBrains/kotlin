import org.jetbrains.kotlin.build.project.tests.registerCustomSdkTestGroups
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
    id("test-inputs-check")
}

dependencies {
    // Reexport these dependencies to every user of nativeTest()
    testFixturesApi(kotlinStdlib())
    testFixturesApi(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }
    testFixturesApi(intellijCore())
    testFixturesApi(commonDependency("org.apache.commons:commons-lang3"))
    testFixturesApi(commonDependency("org.jetbrains.teamcity:serviceMessages"))
    testFixturesApi(project(":kotlin-compiler-runner-unshaded"))
    testFixturesApi(testFixtures(project(":compiler:tests-common")))
    testFixturesApi(testFixtures(project(":compiler:tests-integration")))
    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))
    testFixturesApi(testFixtures(project(":compiler:jvm.tests")))
    testFixturesApi(testFixtures(project(":compiler:test-infrastructure")))
    testFixturesApi(project(":native:kotlin-native-utils"))
    testFixturesApi(project(":native:executors"))
    testFixturesApi(project(":native:binary-options"))

    testFixturesImplementation(testFixtures(project(":generators:test-generator")))
    testFixturesImplementation(project(":compiler:ir.serialization.native"))
    testFixturesImplementation(project(":compiler:fir:fir-native"))
    testFixturesImplementation(project(":core:compiler.common.native"))
    testFixturesImplementation(project(":kotlin-util-klib-abi"))
    testFixturesImplementation(project(":kotlin-util-klib-metadata"))
    testFixturesImplementation(project(":native:swift:swift-export-standalone"))
    testFixturesApi(platform(libs.junit.bom))
    testFixturesImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testImplementation(project(":kotlinx-metadata-klib"))
    testFixturesImplementation(libs.kotlinx.coroutines.core) { isTransitive = false }

    testFixturesApi(project(":compiler:cli:cli-native-klib"))
    testRuntimeOnly(libs.intellij.fastutil)
    testImplementation(testFixtures(project(":native:native.tests:klib-compatibility")))
    if (kotlinBuildProperties.isKotlinNativeEnabled.get()) {
        testImplementation(project(":native:cli-native"))
    }
}

sourceSets {
    "main" { none() }
    "test" { projectDefault() }
    "testFixtures" { projectDefault() }
}

projectTests {
    testData(isolated, "testData")
    testData(project(":compiler").isolated, "testData")
    testData(project(":kotlin-test").isolated, "common/src/test/kotlin")

    // From StdlibTest
    val stdlibPath = project(":kotlin-stdlib").isolated.projectDirectory
    tasks.withType<Test>().configureEach {
        jvmArgumentProviders.add(
            objects.newInstance<SystemPropertyClasspathProvider>().apply {
                property = "kotlin.test.stdlib.tests.path"
                classpath.from(stdlibPath.dir("test"))
            }
        )
        jvmArgumentProviders.add(
            objects.newInstance<SystemPropertyClasspathProvider>().apply {
                property = "kotlin.test.stdlib.common-tests.path"
                classpath.from(stdlibPath.dir("common/test"))
            }
        )
        jvmArgumentProviders.add(
            objects.newInstance<SystemPropertyClasspathProvider>().apply {
                property = "kotlin.test.stdlib.wasm-tests.path"
                classpath.from(stdlibPath.dir("native-wasm/test"))
            }
        )
        if (kotlinBuildProperties.isKotlinNativeEnabled.get()) {
            jvmArgumentProviders.add(
                objects.newInstance<SystemPropertyClasspathProvider>().apply {
                    property = "kotlin.test.native.runtime.tests.path"
                    classpath.from(project(":kotlin-native:runtime").isolated.projectDirectory.dir("test"))
                }
            )
        }
    }
    // Tasks that run different sorts of tests. Most frequent use case: running specific tests at TeamCity.
    val configureLibraryTest: Test.() -> Unit = {
        testFederation {
            smokeTests()
        }
    }
    registerCustomSdkTestGroups(configureLibraryTest)
    nativeTestTask("infrastructureTest", "infrastructure")
    nativeTestTask("stdlibTest", "stdlib", body = configureLibraryTest)
    nativeTestTask("kotlinTestLibraryTest", "kotlin-test", body = configureLibraryTest)
    nativeTestTask("partialLinkageTest", "partial-linkage")
    nativeTestTask("cinteropTest", "cinterop")
    nativeTestTask("debuggerTest", "debugger")
    nativeTestTask("cachesTest", "caches")
    nativeTestTask("klibTest", "klib")
    // Both groups include WITH_PLATFORM_LIBS tests, such as printf and memoryDump.
    nativeTestTask("standaloneTest", "standalone", requirePlatformLibs = true)
    nativeTestTask("gcTest", "gc", requirePlatformLibs = true)

    nativeTestTask(
        "test",
        requirePlatformLibs = true,
        defineJDKEnvVariables = listOf(
            JdkMajorVersion.JDK_1_8,  // required in CompilerOutputTest via AbstractCliTest.getNormalizedCompilerOutput
            JdkMajorVersion.JDK_11_0, // required in CompilerOutputTest via AbstractCliTest.getNormalizedCompilerOutput
            JdkMajorVersion.JDK_17_0, // required in CompilerOutputTest via AbstractCliTest.getNormalizedCompilerOutput
            JdkMajorVersion.JDK_21_0,
        )
    ) {
        options {
            // See [org.jetbrains.kotlin.konan.test.klib.AbstractFirKlibCrossCompilationIdentityTestBase.FULL_CROSS_DIST_ENABLED_PROPERTY]
            // and [org.jetbrains.kotlin.konan.test.blackbox.NativeStaticCacheSanityTest.appleStdlibCacheIsBuiltOnLinuxHost]
            // See also kotlin-native/build-tools/src/main/kotlin/org/jetbrains/kotlin/nativeFullCrossDist.kt
            systemProperty(
                "kotlin.native.internal.fullCrossDistEnabled",
                kotlinBuildProperties.stringProperty("kotlin.native.pathToDarwinDist").orNull != null
            )
        }

        testFederation {
            smokeTests()
        }
    }

    testGenerator("org.jetbrains.kotlin.generators.tests.GenerateNativeTestsKt", generateTestsInBuildDirectory = true) {
        javaLauncher.set(project.getToolchainLauncherFor(JdkMajorVersion.JDK_11_0))
    }
}
