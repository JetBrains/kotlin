import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi

plugins {
    `kotlin-dsl`
    `java-gradle-plugin`
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    @OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalBuildToolsApi::class)
    compilerVersion = embeddedKotlinVersion
    @Suppress("DEPRECATION")
    coreLibrariesVersion = embeddedKotlinVersion
    jvmToolchain(17)

    compilerOptions {
        allWarningsAsErrors.set(true)
        optIn.add("kotlin.ExperimentalStdlibApi")
        freeCompilerArgs.add("-Xsuppress-version-warnings")
    }
}

dependencies {
    implementation(project(":java-flight-recorder"))
    implementation(project(":project-tests-convention"))
    implementation(project(":test-federation-convention")) {
        isTransitive = false
    }

    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(kotlin("test-junit5"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

testing {
    suites {
        register<JvmTestSuite>("functionalTest") {
            useJUnitJupiter(libs.versions.junit5)
            dependencies {
                implementation(gradleApi())
                implementation(gradleTestKit())
                implementation("org.jetbrains.kotlin:kotlin-test-junit5")
            }

            targets.all {
                testTask.configure {
                    description = "Runs the test data manager on a module of the repository's own build, through its tasks and its wrapper."
                    doNotTrackState("The whole repository is an input of the functional test")
                    workingDir = isolated.rootProject.projectDirectory.dir("../..").asFile.normalize()
                    environment("GRADLE_USER_HOME", gradle.gradleUserHomeDir.absolutePath)
                    // The builds of the test get the remote build cache and the version of this build; without them, they
                    // compile everything they need on CI from scratch
                    for (name in listOf("kotlin.build.scan.url", "kotlin.build.cache.url", "build.number", "deployVersion")) {
                        providers.gradleProperty(name).orNull?.let { environment("ORG_GRADLE_PROJECT_$name", it) }
                    }
                }
            }
        }
    }
}

tasks.register("checkBuild") {
    description = "Runs the tests of the test data manager convention."
    dependsOn("test", "functionalTest")
}

listOf(
    org.jetbrains.kotlin.gradle.plugin.PLUGIN_CLASSPATH_CONFIGURATION_NAME + "Main",
    "compilePluginsBlocksPluginClasspathElements",
).forEach { confName ->
    project.configurations.named(confName) {
        resolutionStrategy {
            eachDependency {
                if (this.requested.group == "org.jetbrains.kotlin") useVersion(embeddedKotlinVersion)
            }
        }
    }
}
