import org.gradle.api.publish.internal.PublicationInternal
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinUsages
import org.jetbrains.kotlin.gradle.targets.js.KotlinJsCompilerAttribute
import org.jetbrains.kotlin.testFederation.Domain.AnalysisApi
import org.jetbrains.kotlin.testFederation.Domain.CommonBackend
import org.jetbrains.kotlin.testFederation.Domain.Frontend
import org.jetbrains.kotlin.testFederation.Domain.Js
import org.jetbrains.kotlin.testFederation.Domain.Jvm
import org.jetbrains.kotlin.testFederation.Domain.Native
import org.jetbrains.kotlin.testFederation.testFederation
import plugins.KotlinBuildPublishingPlugin.Companion.ADHOC_COMPONENT_NAME
import plugins.configureKotlinPomAttributes

description = "Kotlin Serialization Compiler Plugin"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("d8-configuration")
    id("java-test-fixtures")
    id("test-inputs-check")
    id("test-data-manager")
}

val jsonJsIrRuntimeForTests = configurations.create("jsonJsIrRuntimeForTests") {
    attributes {
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.js)
        attribute(KotlinJsCompilerAttribute.jsCompilerAttribute, KotlinJsCompilerAttribute.ir)
    }
}

val coreJsIrRuntimeForTests = configurations.create("coreJsIrRuntimeForTests") {
    attributes {
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.js)
        attribute(KotlinJsCompilerAttribute.jsCompilerAttribute, KotlinJsCompilerAttribute.ir)
    }
}

val coreNativeRuntimeForTests = configurations.create("coreNativeRuntimeForTests") {
    attributes {
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.native)
        hostKonanTargetAttribute()
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_API))
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.native)
    }
}

val jsonNativeRuntimeForTests = configurations.create("jsonNativeRuntimeForTests") {
    attributes {
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.native)
        hostKonanTargetAttribute()
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_API))
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.native)
    }
}

val serializationPluginForTests = configurations.create("serializationPluginForTests")

fun DependencyHandlerScope.implicitKotlinApiDependency(notation: String) {
    implicitDependencies(notation) {
        attributes {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(KotlinUsages.KOTLIN_API))
        }
    }
}

dependencies {
    embedded(project(":kotlinx-serialization-compiler-plugin.common")) { isTransitive = false }
    embedded(project(":kotlinx-serialization-compiler-plugin.k2")) { isTransitive = false }
    embedded(project(":kotlinx-serialization-compiler-plugin.backend")) { isTransitive = false }
    embedded(project(":kotlinx-serialization-compiler-plugin.cli")) { isTransitive = false }

    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))
    testFixturesApi(testFixtures(project(":compiler:jvm.tests")))
    testFixturesImplementation(testFixtures(project(":generators:test-generator")))
    testFixturesApi(testFixtures(project(":analysis:analysis-api-fir")))
    testFixturesApi(testFixtures(project(":analysis:low-level-api-fir:low-level-api-fir-compiler-tests")))

    testFixturesApi(platform(libs.junit.bom))
    testFixturesApi(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)

    testFixturesApi(project(":kotlinx-serialization-compiler-plugin.common"))
    testFixturesApi(project(":kotlinx-serialization-compiler-plugin.k2"))
    testFixturesApi(project(":kotlinx-serialization-compiler-plugin.backend"))
    testFixturesApi(project(":kotlinx-serialization-compiler-plugin.cli"))

    testFixturesApi(libs.kotlinx.serialization.core)
    testFixturesApi(libs.kotlinx.serialization.json)

    coreJsIrRuntimeForTests(libs.kotlinx.serialization.core) { isTransitive = false }
    jsonJsIrRuntimeForTests(libs.kotlinx.serialization.json) { isTransitive = false }
    coreNativeRuntimeForTests(libs.kotlinx.serialization.core) { isTransitive = false }
    jsonNativeRuntimeForTests(libs.kotlinx.serialization.json) { isTransitive = false }
    serializationPluginForTests(project(":kotlinx-serialization-compiler-plugin"))

    testRuntimeOnly(intellijCore())

    // Dependencies for Kotlin/Native test infra:
    testFixturesApi(testFixtures(project(":native:native.tests")))
    testFixturesApi(testFixtures(project(":native:native.tests:klib-ir-inliner")))

    // Implicit dependencies on CORE and JSON native artifacts to run native tests on CI
    val serializationVersion = libs.versions.kotlinx.serialization.get()
    listOf(
        "linuxx64",
        "macosarm64",
        "macosx64",
        "iossimulatorarm64",
        "mingwx64"
    ).forEach {
        implicitKotlinApiDependency("org.jetbrains.kotlinx:kotlinx-serialization-core-$it:$serializationVersion")
        implicitKotlinApiDependency("org.jetbrains.kotlinx:kotlinx-serialization-json-$it:$serializationVersion")
    }
}

optInToExperimentalCompilerApi()

sourceSets {
    "main" { none() }
    "test" {
        projectDefault()
        generatedTestDir()
    }
    "testFixtures" {
        projectDefault()
    }
}

optInToExperimentalCompilerApi()

publish {
    artifactId = artifactId.replace("kotlinx-", "kotlin-")
}

val archiveName = "kotlin-serialization-compiler-plugin"
val archiveCompatName = "kotlinx-serialization-compiler-plugin"

val runtimeJar = runtimeJar {
    archiveBaseName.set(archiveName)
}

sourcesJar()
javadocJar()

val distCompat = configurations.create("distCompat") {
    isCanBeResolved = false
    isCanBeConsumed = true
}

val compatJar = tasks.register<Copy>("compatJar") {
    from(runtimeJar)
    into(layout.buildDirectory.dir("libsCompat"))
    rename {
        it.replace("kotlin-", "kotlinx-")
    }
}

artifacts {
    add(distCompat.name, layout.buildDirectory.dir("libsCompat").map { it.file("$archiveCompatName-$version.jar") }) {
        builtBy(runtimeJar, compatJar)
    }
}

projectTests {
    // The two-stage JS box tests are a separate task to run in a JVM of their own. The tests of a JVM share one application environment,
    // and an Analysis API test fails with "Called from a write action" if a compiler test has created it. The grouping engine makes
    // this more likely.
    val jsBoxTests = "org.jetbrains.kotlinx.serialization.runners.SerializationJsBoxTestGenerated*"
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
        maxHeapSize = testMaxHeapSizeLarge,
        defineJDKEnvVariables = listOf(JdkMajorVersion.JDK_11_0),
    ) {
        useJUnitPlatform {
            // Exclude all tests with the "serialization-native" tag. They should be launched by another test task.
            excludeTags("serialization-native")
        }
        filter.excludeTestsMatching(jsBoxTests)

        setUpJsIrBoxTests()

        testFederation {
            contractTestsFor(Frontend, CommonBackend, Jvm, Js, AnalysisApi)
        }
    }

    nativeTestTask(
        taskName = "nativeTest",
        tag = "serialization-native", // Include all tests with the "serialization-native" tag
        requirePlatformLibs = false,
        customTestDependencies = listOf(coreNativeRuntimeForTests, jsonNativeRuntimeForTests),
        compilerPluginDependencies = listOf(serializationPluginForTests)
    ) {
        testFederation {
            contractTestsFor(Native)
        }
    }

    testGenerator("org.jetbrains.kotlinx.serialization.GenerateSerializationTestsKt")

    testData(isolated, "testData")
    withJvmStdlibAndReflect()
    withTestJar()
    withMockJdkAnnotationsJar()
    withJsRuntime()

    // For test task only
    testData(project(":js:js.translator").isolated, "testData/_commonFiles")
    withMockJdkRuntime()
    withStdlibCommon()
    // Only for CompilerFacilityTestForSerializationGenerated.testSerializationPlugin
    @OptIn(KotlinCompilerDistUsage::class)
    withDist()
}

fun Test.setUpJsIrBoxTests() {
    useJsIrBoxTests(buildDir = layout.buildDirectory)
    addClasspathProperty(coreJsIrRuntimeForTests, "serialization.core.path")
    addClasspathProperty(jsonJsIrRuntimeForTests, "serialization.json.path")
}

//region Workaround for KT-76495 and KTIJ-33877
val publications: PublicationContainer = extensions.getByType<PublishingExtension>().publications
val jpsCompatArtifactId = "kotlin-maven-serialization-for-jps-avoid-using-this"
val jpsCompatPublication = publications.register<MavenPublication>("jpsCompat") {
    artifactId = jpsCompatArtifactId
    from(components[ADHOC_COMPONENT_NAME])

    // Workaround for https://github.com/gradle/gradle/issues/12324
    (this as PublicationInternal<*>).isAlias = true
    configureKotlinPomAttributes(
        project,
        explicitDescription = "A workaround for KT-76495 and KTIJ-33877. Avoid depending on this artifact as it can be removed without prior notice."
    )
}
configureSbom(
    target = "${jpsCompatPublication.name.capitalize()}Publication",
    documentName = jpsCompatArtifactId,
    publication = jpsCompatPublication
)
//endregion
