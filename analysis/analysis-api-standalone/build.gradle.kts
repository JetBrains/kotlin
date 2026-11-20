import org.jetbrains.kotlin.build.foreign.registerForeignClassUsageTasks
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("kotlin-git.gradle-build-conventions.foreign-class-usage-checker")
    id("java-test-fixtures")
    id("test-data-manager")
    id("test-inputs-check")
}

val jvmAbiGenPlugin = configurations.create("jvmAbiGenPlugin") {
    isTransitive = false
}

dependencies {
    api(project(":compiler:psi:psi-api"))
    api(project(":analysis:analysis-api"))
    api(project(":analysis:analysis-api-platform-interface"))
    api(project(":core:language.targets"))
    api(project(":core:language.version-settings"))
    testFixturesImplementation(testFixtures(project(":analysis:analysis-api-fir")))
    testImplementation(testFixtures(project(":analysis:analysis-api-fir")))
    testFixturesApi(testFixtures(project(":analysis:analysis-test-framework")))
    testFixturesApi(testFixtures(project(":analysis:low-level-api-fir")))
    testFixturesApi(testFixtures(project(":compiler:psi:psi-api")))
    testFixturesImplementation(project(":analysis:analysis-api-standalone:analysis-api-standalone-fir"))
    testImplementation(project(":core:language.targets.common"))

    testFixturesApi(kotlinTest("junit5"))
    testCompileOnly(toolsJarApi())
    testRuntimeOnly(toolsJar())
    testFixturesApi(platform(libs.junit.bom))
    testFixturesApi(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)

    jvmAbiGenPlugin(project(":plugins:jvm-abi-gen"))
}

private val unstableNonPublicMarkers = listOf(
    "org.jetbrains.kotlin.analysis.api.KaImplementationDetail",
)

kotlin {
    explicitApi()

    compilerOptions {
        optIn.addAll(
            "org.jetbrains.kotlin.analysis.api.KaPlatformInterface",
            "org.jetbrains.kotlin.analysis.api.KaImplementationDetail",
        )
    }

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation {
        referenceDumpDir = File("api-unstable")

        filters {
            exclude.annotatedWith.addAll(unstableNonPublicMarkers)
        }
    }
}

sourceSets {
    "main" { projectDefault() }
    "test" {
        projectDefault()
        generatedTestDir()
    }
    "testFixtures" { projectDefault() }
}

if (!kotlinBuildProperties.isTeamcityBuild.get()) {
    testDataManager {
        // Ensure golden tests run first: `analysis-api-fir` and `low-level-api-fir` write the `.txt` files that the Standalone tests
        // compare against
        mustRunAfterProjects.add(":analysis:analysis-api-fir")
        mustRunAfterProjects.add(":analysis:low-level-api-fir")
    }
}

projectTests {
    testTask(defineJDKEnvVariables = listOf(JdkMajorVersion.JDK_11_0, JdkMajorVersion.JDK_21_0)) {
        testFederation {
            smokeTests {
                includeAutoSamples(percentage = 1)
            }
        }

        addClasspathProperty(jvmAbiGenPlugin, "kotlin.jvm.abi.jar.path")
    }

    testCodebaseTask(dumpDirs = listOf("api", "api-unstable"))

    testGenerator("org.jetbrains.kotlin.analysis.api.standalone.fir.test.TestGeneratorKt")

    withJvmStdlibAndReflect()
    withStdlibCommon()
    withJsRuntime()
    withTestJar()
    withMockJdkRuntime()
    withMockJdkAnnotationsJar()
    withPluginSandboxAnnotations()
    withPluginSandboxJar()
    withWasmRuntime()

    @OptIn(KotlinCompilerDistUsage::class)
    withDist()

    testData(project.isolated, "testData")
    testData(project(":analysis:analysis-api").isolated, "testData")
    testData(project(":analysis:low-level-api-fir").isolated, "testData/resolveToFirSymbolPsiClass")
    testData(project(":analysis:low-level-api-fir").isolated, "testData/getOrBuildFirBinary")
}

registerForeignClassUsageTasks(nameSuffix = "Unstable") {
    outputFile = file("api-unstable/analysis-api-standalone.foreign")
    ignoredPackages.add("org.jetbrains.kotlin.analysis.api")
    nonPublicMarkers.addAll(unstableNonPublicMarkers)
}
