import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinUsages
import org.jetbrains.kotlin.gradle.targets.js.KotlinJsCompilerAttribute
import org.jetbrains.kotlin.testFederation.Domain.AnalysisApi
import org.jetbrains.kotlin.testFederation.Domain.CommonBackend
import org.jetbrains.kotlin.testFederation.Domain.Js
import org.jetbrains.kotlin.testFederation.Domain.Jvm
import org.jetbrains.kotlin.testFederation.Domain.Native
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("d8-configuration")
    id("test-inputs-check")
    id("test-data-manager")
}

repositories {
    if (!kotlinBuildProperties.isTeamcityBuild.get()) {
        androidXMavenLocal(androidXMavenLocalPath)
    }
}

fun DependencyHandler.testImplementationArtifactOnly(dependency: String) {
    testImplementation(dependency) {
        isTransitive = false
    }
}

description = "Contains the Kotlin compiler plugin for Compose used in Android Studio and IDEA"

val testJsRuntime: Configuration = configurations.create("testJsRuntime") {
    attributes {
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_RUNTIME))
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.js)
        attribute(KotlinJsCompilerAttribute.jsCompilerAttribute, KotlinJsCompilerAttribute.ir)
    }
}

val testNativeRuntime: Configuration = configurations.create("testNativeRuntime") {
    attributes {
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.native)
        hostKonanTargetAttribute()
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_API))
    }
}

val composePluginForNativeTests: Configuration = configurations.create("composePluginForNativeTests")

dependencies {
    implementation(project(":kotlin-stdlib"))
    compileOnly(project(":compiler:backend.common.jvm"))
    compileOnly(project(":core:descriptors"))
    compileOnly(project(":core:descriptors.jvm"))
    compileOnly(project(":core:language.targets.jvm"))
    compileOnly(project(":kotlin-util-klib-metadata"))
    compileOnly(project(":compiler:frontend.common-psi"))
    compileOnly(project(":compiler:backend.jvm"))
    compileOnly(project(":compiler:cli-base"))
    compileOnly(project(":compiler:ir.serialization.js"))
    compileOnly(project(":compiler:backend.jvm.codegen"))
    compileOnly(project(":compiler:fir:diagnostic-renderers"))
    compileOnly(project(":compiler:fir:entrypoint"))
    compileOnly(project(":native:native.config"))

    compileOnly(intellijCore())

    testCompileOnly(project(":compiler:ir.tree"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(testFixtures(project(":analysis:analysis-api-fir")))
    testImplementation(testFixtures(project(":analysis:analysis-api-standalone")))
    testImplementation(testFixtures(project(":analysis:analysis-test-framework")))
    testImplementation(testFixtures(project(":analysis:low-level-api-fir")))
    testImplementation(testFixtures(project(":compiler:test-infrastructure")))
    testImplementation(project(":compiler:plugin-api"))
    testImplementation(testFixtures(project(":compiler:tests-common-new")))
    testImplementation(testFixtures(project(":js:js.tests")))


    testImplementation(testFixtures(project(":kotlinx-serialization-compiler-plugin")))

    // compose runtime for tests
    testImplementation(composeRuntime()) { isTransitive = false }
    testImplementation(composeRuntimeDesktop()) { isTransitive = false }
    testImplementation(composeRuntimeAnnotations()) { isTransitive = false }
    testImplementation(composeRuntimeAnnotationsJvm()) { isTransitive = false }
    testImplementation(libs.androidx.collections)

    // js runtimes for tests
    testJsRuntime(composeRuntime()) { isTransitive = false }
    testJsRuntime(composeRuntimeAnnotations()) { isTransitive = false }
    testJsRuntime(composeRuntimeAnnotationsJs()) { isTransitive = false }
    testJsRuntime(composeRuntimeJs()) { isTransitive = false }
    testJsRuntime(libs.androidx.collections) {
        // Avoid kotlin stdlib dependency since we are compiling against the newest one
        exclude(group = "org.jetbrains.kotlin")
    }
    testJsRuntime(libs.kotlinx.coroutines.core) { isTransitive = false }
    testJsRuntime("org.jetbrains.kotlinx:atomicfu-js:0.25.0") { isTransitive = false }

    // native runtimes for tests
    testNativeRuntime(composeRuntime()) {
        // Kotlin/Native stdlib is provided by the compiler distribution
        exclude(group = "org.jetbrains.kotlin")
    }
    // Older versions are compiled against an outdated stdlib ABI (e.g. `SubclassOptInRequired` constructor),
    // which fails partial linkage.
    testNativeRuntime(libs.kotlinx.coroutines.core.compose.native.tests) {
        exclude(group = "org.jetbrains.kotlin")
    }
    // Kotlin/Native compiler is embeddable, so it requires the plugin with relocated IntelliJ classes
    composePluginForNativeTests(project(":plugins:compose-compiler-plugin:compiler"))

    // Implicit dependencies on native artifacts to run native tests on CI
    composeNativeImplicitDependency(composeRuntime())
    composeNativeImplicitDependency(composeRuntimeAnnotations())
    composeNativeImplicitDependency("androidx.collection:collection:${libs.versions.androidx.collections.get()}")
    composeNativeImplicitDependency(libs.kotlinx.coroutines.core.compose.native.tests.get().let { "${it.module}:${it.version}" })
    // Transitive dependencies of Compose runtime and coroutines
    composeNativeImplicitDependency("androidx.annotation:annotation:1.9.1")
    composeNativeImplicitDependency("org.jetbrains.kotlinx:atomicfu:0.32.1")

    // Kotlin/Native test infra
    testImplementation(testFixtures(project(":native:native.tests")))

    // other compose
    testImplementationArtifactOnly(compose("foundation", "foundation"))
    testImplementationArtifactOnly(compose("foundation", "foundation-layout"))
    testImplementationArtifactOnly(compose("animation", "animation"))
    testImplementationArtifactOnly(compose("ui", "ui"))
    testImplementationArtifactOnly(compose("ui", "ui-graphics"))
    testImplementationArtifactOnly(compose("ui", "ui-text"))
    testImplementationArtifactOnly(compose("ui", "ui-unit"))

    testCompileOnly(toolsJarApi())
    testRuntimeOnly(toolsJar())

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
}

optInToUnsafeDuringIrConstructionAPI()

kotlin {
    jvmToolchain(8)
}

sourceSets {
    "test" {
        generatedTestDir()
    }
}

optInToK1Deprecation()

base {
    archivesName = "kotlin-compose-compiler-plugin"
}

publish {
    artifactId = "kotlin-compose-compiler-plugin"
    pom {
        name.set("AndroidX Compose Hosted Compiler Plugin")
        developers {
            developer {
                name.set("The Android Open Source Project")
            }
        }
    }
}

val runtimeJar = runtimeJar()
sourcesJar()
javadocJar()

projectTests {
    // The two-stage JS box tests are a separate task to run in a JVM of their own. The tests of a JVM share one application environment,
    // and an Analysis API test fails with "Called from a write action" if a compiler test has created it. The grouping engine makes
    // this more likely.
    val jsBoxTests = "androidx.compose.compiler.plugins.kotlin.JsLightTreePluginBlackBoxCodegenForComposeTestGenerated*"
    testTask(
        taskName = "jsBoxTest",
        maxHeapSize = testMaxHeapSizeLarge,
        enableGroupingTestEngine = true,
        skipInLocalBuild = false,
    ) {
        groupingEngineSettings(batchSize = 1, simultaneousBatches = 8) // Every test is isolated.
        filter.includeTestsMatching(jsBoxTests)
        setUpJsIrBoxTests()

        testFederation {
            contractTestsFor(Js)
        }
    }

    testTask(
        defineJDKEnvVariables = listOf(JdkMajorVersion.JDK_11_0),
        maxHeapSize = testMaxHeapSizeLarge,
    ) {
        filter.excludeTestsMatching(jsBoxTests)
        setUpJsIrBoxTests()

        useJUnitPlatform {
            // Kotlin/Native tests are launched by the `nativeTest` task.
            excludeTags("compose-native")
        }

        testFederation {
            contractTestsFor(CommonBackend, Jvm, Js, AnalysisApi)
        }
    }

    nativeTestTask(
        taskName = "nativeTest",
        tag = "compose-native",
        // atomicfu (a dependency of Compose runtime) uses platform.posix
        requirePlatformLibs = true,
        customTestDependencies = listOf(testNativeRuntime),
        compilerPluginDependencies = listOf(composePluginForNativeTests),
    ) {
        testFederation {
            contractTestsFor(Native)
        }
    }

    testGenerator("androidx.compose.compiler.plugins.kotlin.TestGeneratorKt", doNotSetFixturesSourceSetDependency = true)

    testData(isolated, "testData")
    testData(project(":js:js.translator").isolated, "testData/_commonFiles")

    withJvmStdlibAndReflect()
    withJsRuntime()
    withTestJar()
    withMockJdkAnnotationsJar()
    withMockJdkRuntime()

    @OptIn(KotlinCompilerDistUsage::class)
    withDist()
}

fun Test.setUpJsIrBoxTests() {
    addClasspathProperty(runtimeJar.get().outputs.files, "compose.compiler.hosted.jar.path")
    addClasspathProperty(testJsRuntime, "compose.compiler.test.js.classpath")
    useJsIrBoxTests(buildDir = layout.buildDirectory)
}
