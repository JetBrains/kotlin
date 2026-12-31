import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
    id("test-data-manager")
    id("test-inputs-check")
    id("generated-sources")
}

val jvmAbiGenPlugin = configurations.create("jvmAbiGenPlugin") {
    isTransitive = false
}

dependencies {
    implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect")) { isTransitive = false }

    api(project(":compiler:psi:psi-api"))
    api(project(":compiler:fir:fir2ir"))
    api(project(":compiler:fir:fir2ir:jvm-backend"))
    implementation(project(":compiler:ir.serialization.common"))
    api(project(":compiler:fir:resolve"))
    api(project(":compiler:fir:semantics.api"))
    api(project(":compiler:fir:checkers:checkers.common"))
    api(project(":compiler:fir:checkers:checkers.jvm"))
    api(project(":compiler:fir:checkers:checkers.js"))
    api(project(":compiler:fir:checkers:checkers.native"))
    implementation(project(":compiler:fir:checkers:checkers.wasm"))
    api(project(":compiler:fir:fir-jvm"))
    implementation(project(":core:compiler.common.native"))
    implementation(project(":compiler:backend.common.jvm"))
    implementation(project(":compiler:backend"))
    implementation(project(":compiler:cli-base"))
    implementation(project(":compiler:frontend.common.jvm"))
    implementation(project(":compiler:frontend.common.jvm-psi"))
    implementation(project(":compiler:psi:psi-impl"))
    api(project(":core:error.handling-psi"))
    implementation(project(":js:js.config"))
    implementation(project(":kotlin-util-klib-metadata"))
    implementation(project(":native:native.config"))
    implementation(project(":wasm:wasm.config"))
    testFixturesApi(project(":analysis:analysis-api-fir"))
    testFixturesImplementation(project(":analysis:analysis-internal-utils"))
    testFixturesImplementation(project(":core:language.targets.common"))
    testFixturesImplementation(project(":native:native.config"))

    implementation(project(":compiler:frontend.common"))
    implementation(project(":compiler:frontend.common-psi"))
    implementation(project(":compiler:fir:entrypoint"))
    implementation(project(":compiler:fir:raw-fir:psi2fir"))
    implementation(project(":analysis:analysis-api-platform-interface"))
    implementation(project(":analysis:analysis-api"))
    implementation(project(":analysis:analysis-internal-utils"))
    implementation(project(":analysis:stubs"))
    implementation(libs.caffeine)

    implementation(libs.opentelemetry.api)

    api(intellijCore())

    testFixturesApi(testFixtures(project(":compiler:test-infrastructure-utils")))
    testFixturesApi(testFixtures(project(":compiler:test-infrastructure")))
    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))

    testFixturesApi(libs.opentest4j)
    testFixturesCompileOnly(toolsJarApi())
    testRuntimeOnly(toolsJar())
    testFixturesApi(testFixtures(project(":analysis:analysis-test-framework")))
    testFixturesApi(testFixtures(project(":analysis:test-data-manager")))
    testFixturesApi(testFixtures(project(":compiler:fir:raw-fir:psi2fir")))
    testFixturesApi(kotlinTest("junit5"))
    testFixturesApi(platform(libs.junit.bom))
    testFixturesApi(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testFixturesApi(project(":analysis:symbol-light-classes"))
    testFixturesApi(testFixtures(project(":plugins:scripting:scripting-tests")))
    testFixturesApi(project(":kotlin-scripting-common"))
    testFixturesApi(project(":kotlin-scripting-compiler-psi"))

    // We use 'api' instead of 'implementation' because other modules might be using these jars indirectly
    testFixturesApi(project(":plugins:plugin-sandbox"))
    testFixturesApi(testFixtures(project(":plugins:plugin-sandbox")))

    testImplementation(testFixtures(project(":compiler:psi:psi-api")))
    testImplementation(project(":core:language.targets.common"))
    testImplementation(libs.lincheck)
    testImplementation(libs.junit.jupiter.params)

    jvmAbiGenPlugin(project(":plugins:jvm-abi-gen"))
}

sourceSets {
    "main" { projectDefault() }
    "test" {
        projectDefault()
        generatedTestDir()
    }
    "testFixtures" { projectDefault() }
}

generatedSourcesTask(
    taskName = "generateDiagnostics",
    generatorProject = ":analysis:analysis-api-fir-diagnostics:analysis-api-fir-diagnostics-generator",
    generatorMainClass = "org.jetbrains.kotlin.analysis.api.fir.generator.MainKt",
    argsProvider = { generationRoot ->
        listOf(
            "org.jetbrains.kotlin.analysis.low.level.api.fir.diagnostics",
            generationRoot.toString(),
            "low-level-api-fir",
        )
    }
)

kotlin {
    compilerOptions {
        optIn.addAll(
            "org.jetbrains.kotlin.analysis.api.KaExperimentalApi",
            "org.jetbrains.kotlin.analysis.api.KaPlatformInterface",
            "org.jetbrains.kotlin.analysis.api.KaSpiExtensionPoint",
        )
    }
}

if (!kotlinBuildProperties.isTeamcityBuild.get()) {
    testDataManager {
        // Ensure golden tests run first since some LL tests are complementary for the surface tests
        mustRunAfterProjects.add(":analysis:analysis-api-fir")
    }
}

projectTests {
    testTask(
        defineJDKEnvVariables = listOf(
            JdkMajorVersion.JDK_11_0, // TestsWithJava11 and others
            JdkMajorVersion.JDK_17_0, // TestsWithJava17 and others
            JdkMajorVersion.JDK_21_0  // TestsWithJava21 and others
        )
    ) {
        addClasspathProperty(jvmAbiGenPlugin, "kotlin.jvm.abi.jar.path")

        testFederation {
            smokeTests()
        }

        // This is required by lincheck model checking to be able to use `jdk.internal.misc.Unsafe` and similar classes under the hood.
        jvmArgs(
            "--add-opens",
            "java.base/jdk.internal.misc=ALL-UNNAMED",
            "--add-exports",
            "java.base/jdk.internal.util=ALL-UNNAMED",
            "--add-exports",
            "java.base/sun.security.action=ALL-UNNAMED"
        )
    }

    testGenerator("org.jetbrains.kotlin.analysis.low.level.api.fir.TestGeneratorKt")

    testData(project.isolated, "testData")

    val analysisApiProject = project(":analysis:analysis-api").isolated
    testData(analysisApiProject, "testData/components/compilerFacility/compilation/codeFragments/capturing")
    testData(analysisApiProject, "testData/sessions/sessionInvalidation")

    withJvmStdlibAndReflect()
    withJvmStdlibSources()
    withStdlibCommon()
    withJsRuntime()
    withWasmRuntime()
    withTestJar()
    withAnnotations()
    withMockJdkRuntime()
    withMockJdkAnnotationsJar()
    withScriptingPlugin()
    withTestScriptDefinition()
    withPluginSandboxAnnotations()
    withPluginSandboxJar()

    @OptIn(KotlinCompilerDistUsage::class)
    withDist()

    testCodebaseTask(dumpDirs = emptyList()) {
        // Forward the source-code-update flag (used by the `analysis-api-mark-internal-apis` skill) from a Gradle property to the test JVM.
        val updateSourceCode = "kotlin.analysis.codebaseTest.internalApi.updateSourceCode"
        systemProperty(updateSourceCode, project.providers.gradleProperty(updateSourceCode).orElse("false").get())
    }
}

kotlin {
    compilerOptions.optIn.addAll(
        listOf(
            "org.jetbrains.kotlin.fir.symbols.SymbolInternals",
            "org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess",
            "org.jetbrains.kotlin.analysis.low.level.api.fir.LLFirInternals",
            "org.jetbrains.kotlin.analysis.api.KaImplementationDetail",
            "org.jetbrains.kotlin.analysis.api.KaExperimentalApi",
            "org.jetbrains.kotlin.analysis.api.KaContextParameterApi",
        )
    )
}


tasks.register("analysisLowLevelApiFirAllTests") {
    dependsOn(
        ":analysis:low-level-api-fir:check",
        ":analysis:low-level-api-fir:low-level-api-fir-compiler-tests:check",
    )

    if (kotlinBuildProperties.isKotlinNativeEnabled.get()) {
        dependsOn(
            ":analysis:low-level-api-fir:low-level-api-fir-native-compiler-tests:check",
        )
    }
}
