import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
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

jvmToolchains {
    jdkVersion = JdkMajorVersion.JDK_11_0
    targetBytecodeVersion = JdkMajorVersion.JDK_11_0
}

sourceSets {
    "main" { none() }
    "test" { projectDefault() }
}

optInToK1Deprecation()

dependencies {
    // junit
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.intellij.fastutil)
    testRuntimeOnly(jpsModelImpl())

    // kotlin deps
    testImplementation(project(":kotlin-stdlib"))
    testImplementation(project(":kotlin-stdlib-common"))
    testImplementation(project(":kotlin-reflect"))
    testImplementation(project(":kotlin-metadata-jvm"))
    testImplementation(project(":plugins:jvm-abi-gen"))
    testImplementation(kotlinTest("junit5"))
    testImplementation(project(":compiler:ir.backend.common"))
    testImplementation(project(":compiler:cli"))
    testImplementation(project(":compiler:cli:cli-psi"))
    testImplementation(project(":compiler:cli-base"))
    testImplementation(project(":compiler:cli-jvm"))
    testImplementation(project(":compiler:frontend.common-psi"))
    testImplementation(project(":compiler:backend.jvm"))
    testImplementation(project(":compiler:fir:fir2ir:jvm-backend"))
    testImplementation(project(":compiler:backend.jvm.entrypoint"))
    testImplementation(project(":compiler:config.jvm"))
    testImplementation(project(":core:descriptors"))
    testImplementation(project(":core:descriptors.jvm"))
    testImplementation(project(":core:deserialization.common.jvm"))
    testImplementation(project(":core:language.targets.common"))
    testImplementation(project(":core:language.targets.jvm"))
    testImplementation(testFixtures(project(":compiler:test-infrastructure-utils")))
    testImplementation(intellijCore())
    testImplementation(libs.opentelemetry.api)
    testImplementation(libs.guava)

    // Compose compiler deps
    testImplementation(project(":plugins:compose-compiler-plugin:compiler-hosted"))
    testImplementation(project(":plugins:compose-compiler-plugin:group-mapping"))
    testImplementation(project(":plugins:compose-compiler-plugin:compiler-hosted:runtime-test-utils"))

    // protobuf dependencies for tests
    testImplementation(libs.protobuf.java.lite)
    testImplementation(project(":plugins:compose-compiler-plugin:compiler-hosted:integration-tests:protobuf-test-classes"))

    // coroutines for runtime tests
    testImplementation(commonDependency("org.jetbrains.kotlinx", "kotlinx-coroutines-test-jvm"))

    // runtime tests
    testImplementationArtifactOnly(composeRuntime())
    testImplementationArtifactOnly(composeRuntimeDesktop())
    testImplementationArtifactOnly(composeRuntimeAnnotations())
    testImplementationArtifactOnly(composeRuntimeAnnotationsJvm())
    testImplementation(libs.androidx.collections)
    testRuntimeOnly(project(":kotlin-script-runtime"))

    // other compose
    testImplementationArtifactOnly(compose("foundation", "foundation"))
    testImplementationArtifactOnly(compose("foundation", "foundation-layout"))
    testImplementationArtifactOnly(compose("animation", "animation"))
    testImplementationArtifactOnly(compose("ui", "ui"))
    testImplementationArtifactOnly(compose("ui", "ui-graphics"))
    testImplementationArtifactOnly(compose("ui", "ui-text"))
    testImplementationArtifactOnly(compose("ui", "ui-unit"))

    // external
    testImplementationArtifactOnly(commonDependency("org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm"))
    testImplementationArtifactOnly("com.google.dagger:dagger:2.40.1")
    testImplementation(libs.intellij.asm)
}

projectTests {
    testTask(maxHeapSize = testMaxHeapSizeSmall) {
        workingDir = rootDir

        testFederation {
            smokeTests()
        }

        jvmArgs("--add-opens=jdk.jdi/com.sun.tools.jdi=ALL-UNNAMED")
        environment("CI", kotlinBuildProperties.isTeamcityBuild.get())
        if (project.providers.gradleProperty("generate.golden").orElse("false").get().toBooleanStrict()) {
            environment("GENERATE_GOLDEN", "true")
        }
        // runtime tests are executed in this module with compiler built from source (see androidx.compose.compiler.plugins.kotlin.RuntimeTests)
        inputs.dir(File(rootDir, "plugins/compose/compiler-hosted/runtime-tests/src")).withPathSensitivity(PathSensitivity.RELATIVE)
    }

    withJvmStdlibAndReflect()
    withTestJar()
    withMockJdkAnnotationsJar()
}

// This task exists only for compatibility with TeamCity config
// For the period when the build was migrated from KMP setup but not merged to master yet
tasks.register("jvmTest")
