import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.jetbrains.kotlin.nativeDistribution.registerNativeBootstrapDistribution
import org.jetbrains.kotlin.testFederation.Domain.CompilerPlugins
import org.jetbrains.kotlin.testFederation.Domain.Js
import org.jetbrains.kotlin.testFederation.testFederation

plugins {
    id("common-configuration")
    kotlin("jvm")
    `jvm-test-suite`
    id("test-symlink-transformation")
    id("test-inputs-check")
    id("native-bootstrap-distribution-provisioner")
}

val noArgCompilerPlugin = configurations.detachedConfiguration(
    dependencies.project(":kotlin-noarg-compiler-plugin.embeddable")
)
val assignmentCompilerPlugin = configurations.detachedConfiguration(
    dependencies.project(":kotlin-assignment-compiler-plugin.embeddable")
)
val serializationCompilerPlugin = configurations.detachedConfiguration(
    dependencies.project(":kotlinx-serialization-compiler-plugin.embeddable")
)
val serializationCore = configurations.detachedConfiguration(
    libs.kotlinx.serialization.core.asProvider().get()
)
val pluginSandbox = configurations.detachedConfiguration(
    dependencies.project(":plugins:plugin-sandbox")
)
val scriptingCompilerPlugin = configurations.detachedConfiguration(
    dependencies.project(":kotlin-scripting-compiler-embeddable")
)
val kaptCompilerPlugin = configurations.detachedConfiguration(
    dependencies.project(":kotlin-annotation-processing-embeddable")
)
val exampleAnnotationProcessor = configurations.detachedConfiguration(
    dependencies.project(":examples:annotation-processor-example")
)
val unpackedResources = configurations.detachedConfiguration(
    dependencies.project(":compiler:build-tools:kotlin-build-tools-api-tests").apply {
        isTransitive = false
    }
).apply {
    attributes {
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.RESOURCES))
    }
}

// Kotlin/Native inputs. With K/N enabled, the stdlib klib is built from sources, and the K/N compiler is a runtime dependency of
// kotlin-build-tools-impl, so every regular suite can compile Native and the platform-agnostic test argument providers fan out over
// `[Native]`. Otherwise, only the `testNative` suite compiles Native for smoke testing:
// both the stdlib and the compiler are taken from the bootstrap K/N distribution; the compiler jar is appended after the regular
// Build Tools API classpath so that the current compiler classes win over the (older) copies in that fat jar.
val isKotlinNativeEnabled = kotlinBuildProperties.isKotlinNativeEnabled.get()
val (nativeStdlibKlib: FileCollection, nativeCompilerClasspath: FileCollection?) = if (isKotlinNativeEnabled) {
    configurations.detachedConfiguration(
        dependencies.project(":kotlin-native:runtime", configuration = "nativeStdlib")
    ) to null
} else {
    val bootstrapNativeDistribution = registerNativeBootstrapDistribution()
    files(bootstrapNativeDistribution.map { it.stdlib }) to files(bootstrapNativeDistribution.map { it.compilerClasspath })
}

val isNativeImageDaemonEnabled = kotlinBuildProperties.booleanProperty("kotlin.build.native-image.kotlin-daemon").get()
val includeNativeImageDaemonPolicy =
    kotlinBuildProperties.booleanProperty("kotlin.build-tools-api.test.native-image-daemon-policy").get()
val isNativeImageG1GcEnabled = kotlinBuildProperties.booleanProperty("kotlin.build.native-image.use-g1", false).get()
check(!includeNativeImageDaemonPolicy || isNativeImageDaemonEnabled) {
    "kotlin.build-tools-api.test.native-image-daemon-policy=true requires kotlin.build.native-image.kotlin-daemon=true"
}

class PlatformDefinition(
    val name: String,
    val attributesAction: AttributeContainer.() -> Unit,
    val classpathProperty: String,
) {
    val configurationsCache = mutableMapOf<String, Configuration>()

    fun getOrCreateConfiguration(version: String = ""): Configuration = configurationsCache.computeIfAbsent(version) {
        configurations.detachedConfiguration(
            if (version.isEmpty()) {
                dependencies.project(":kotlin-stdlib")
            } else {
                dependencies.create("org.jetbrains.kotlin:kotlin-stdlib:$version")
            }
        ).apply {
            attributes(attributesAction)
        }
    }

    fun addClasspathProperty(test: Test, configuration: Configuration) {
        test.addClasspathProperty(configuration, classpathProperty)
    }
}

val platforms = listOf(
    PlatformDefinition(
        "js",
        {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, "kotlin-runtime"))
            attribute(Attribute.of("org.jetbrains.kotlin.platform.type", String::class.java), "js")
        },
        "kotlin.build-tools-api.test.jsStdlibClasspath",
    ),
    PlatformDefinition(
        "wasm",
        {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, "kotlin-runtime"))
            attribute(Attribute.of("org.jetbrains.kotlin.platform.type", String::class.java), "wasm")
            attribute(Attribute.of("org.jetbrains.kotlin.wasm.target", String::class.java), "js")
        },
        "kotlin.build-tools-api.test.wasmStdlibClasspath",
    ),
    PlatformDefinition(
        "wasmWasi",
        {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, "kotlin-runtime"))
            attribute(Attribute.of("org.jetbrains.kotlin.platform.type", String::class.java), "wasm")
            attribute(Attribute.of("org.jetbrains.kotlin.wasm.target", String::class.java), "wasi")
            attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "klib")
        },
        "kotlin.build-tools-api.test.wasmWasiStdlibClasspath",
    ),
    PlatformDefinition(
        "metadata",
        {
            attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class, "kotlin-runtime"))
            attribute(Attribute.of("org.jetbrains.kotlin.platform.type", String::class.java), "common")
        },
        "kotlin.build-tools-api.test.metadataStdlibClasspath"
    )
)

dependencies {
    api(kotlinStdlib())
    compileOnly(project(":kotlin-tooling-core")) // to reuse `KotlinToolingVersion`
    compileOnly(project(":compiler:build-tools:kotlin-build-tools-api"))
    compileOnly(project(":compiler:build-tools:kotlin-build-tools-compat"))
    api(testFixtures(project(":compiler:test-infrastructure-utils"))) // for `@TestDataPath`/`@TestMetadata`
    api(project(":repo:test-runtime"))

    api(platform(libs.junit.bom))
    compileOnly(libs.junit.jupiter.engine)
    compileOnly(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.platform.launcher)
}

kotlin {
    compilerOptions {
        optIn.add("org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi")
        optIn.add("org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi")
        optIn.add("kotlin.ExperimentalStdlibApi")
        optIn.add("kotlin.io.path.ExperimentalPathApi")
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

val compatibilityTestsVersions = listOf(
    BuildToolsVersion(KotlinToolingVersion(project.version.toString()), isCurrent = true),
    BuildToolsVersion(KotlinToolingVersion(2, 2, 21, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 3, 0, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 3, 10, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 3, 21, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 4, 0, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 4, 10, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 4, 21, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 5, 0, null)),
)

val compatibilityTestsExcludedVersions = listOf(
    BuildToolsVersion(KotlinToolingVersion(2, 4, 20, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 3, 20, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 2, 20, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 2, 10, null)),
    BuildToolsVersion(KotlinToolingVersion(2, 2, 0, null)),
)

class BuildToolsVersion(val version: KotlinToolingVersion, val isCurrent: Boolean = false) {
    override fun toString() = if (isCurrent) "Snapshot" else version.toString()
}

val COMPILER_CLASSPATH_PROPERTY = "kotlin.build-tools-api.test.compilerClasspath"
// Keep the Kotlin/Native properties in sync with the constants in src/main/kotlin/compilation/util/DependencyUtils.kt
val NATIVE_STDLIB_CLASSPATH_PROPERTY = "kotlin.build-tools-api.test.nativeStdlibClasspath"
val NATIVE_IMAGE_USES_G1_GC_PROPERTY = "kotlin.build-tools-api.test.nativeImageUsesG1Gc"
val NATIVE_STDLIB_IS_BOOTSTRAP_PROPERTY = "kotlin.build-tools-api.test.nativeStdlibIsBootstrap"

fun Test.ensureExecutedAgainstExpectedBuildToolsImplVersion(version: BuildToolsVersion) {
    if (version.isCurrent) return
    val compilerClasspathProperty =
        COMPILER_CLASSPATH_PROPERTY // to make the task action configuration cache-friendly, we have to copy it to a local var
    // the check is required for the case when Gradle substitutes external dependencies with project ones
    doFirst {
        // we cannot check systemProperties because the classpath is configured in addClasspathProperty via jvmArgumentProviders
        val compilerClasspath = jvmArgumentProviders
            .map { it.asArguments().joinToString("|||") }
            .find { compilerClasspathProperty in it }
            ?.substring("-D$compilerClasspathProperty=".length)
            ?.substringBefore("|||")
            ?.split(File.pathSeparator)
            ?: error("Failed to parse compiler classpath system property $compilerClasspathProperty")
        check(
            compilerClasspath.any { "kotlin-build-tools-impl-${version}" in it }) {
            "runtime classpath must contain kotlin-build-tools-impl:$version"
        }
    }
}

fun SourceSet.configureCompatibilitySourceDirectories(testSuiteName: String) {
    java.setSrcDirs(
        listOf(
            layout.projectDirectory.dir("src/$testSuiteName/java"),
        )
    )
    kotlin.setSrcDirs(
        listOf(
            layout.projectDirectory.dir("src/$testSuiteName/java"),
            layout.projectDirectory.dir("src/$testSuiteName/kotlin"),
        )
    )
    resources.setSrcDirs(
        listOf(
            layout.projectDirectory.dir("src/$testSuiteName/resources"),
        )
    )
}

// just add a new test suit name here and that's it
val businessLogicTestSuits = setOf(
    "testExample",
    "testEscapableCharacters",
    "testInputChangesTracking",
    "testCrossModuleIncrementalChanges",
    "testFirRunner",
    "testCriToolchain",
    "testCompilerPlugins",
    "testBuildMetrics",
    "testKotlinLogger",
    "testDefaultOptions",
    "testDaemonOptions",
    "testJps",
    "testAbiValidation",
    "testRestrictedArguments",
    "testArgumentParsingWarnings",
    "testClasspathMetadata",
    "testBuildSession",
    "testLint",
    "testIcEvents",
    "testNative", // smoke tests for Native running even when kotlin.native.enabled == false
    "testNativeImage",
)

val buildToolsImplConfigurationsCache = mutableMapOf<String, Configuration>()
fun JvmTestSuite.addSpecificBuildToolsImpl(version: String = "", extraCompilerClasspath: FileCollection? = null) {
    val compilerClasspath = buildToolsImplConfigurationsCache.computeIfAbsent(version) {
        configurations.detachedConfiguration(
            project.dependencies.project(":compiler:build-tools:kotlin-build-tools-compat"),
            if (version.isEmpty()) {
                dependencies.project(":compiler:build-tools:kotlin-build-tools-impl")
            } else {
                project.dependencies.create("org.jetbrains.kotlin:kotlin-build-tools-impl:${version}")
            }
        )
    }

    targets.all {
        val platformConfigurations = platforms.associateWith { platform -> platform.getOrCreateConfiguration(version) }
        testTask.configure {
            addClasspathProperty(
                if (extraCompilerClasspath != null) compilerClasspath + extraCompilerClasspath else compilerClasspath,
                COMPILER_CLASSPATH_PROPERTY
            )
            platformConfigurations.forEach { (platform, configuration) ->
                platform.addClasspathProperty(this, configuration)
            }
        }
    }
}

testing {
    suites {
        for (suit in businessLogicTestSuits) {
            register<JvmTestSuite>(suit)
        }

        for (implVersion in compatibilityTestsVersions) {
            register<JvmTestSuite>("testCompatibility${implVersion}") {
                sources.configureCompatibilitySourceDirectories("testCompatibility")
                dependencies {
                    implementation(project(":compiler:build-tools:kotlin-build-tools-api-jps"))
                }
                if (implVersion.isCurrent) {
                    addSpecificBuildToolsImpl()
                    if (isKotlinNativeEnabled) {
                        targets.all {
                            testTask.configure {
                                addClasspathProperty(nativeStdlibKlib, NATIVE_STDLIB_CLASSPATH_PROPERTY)
                            }
                        }
                    }
                } else {
                    addSpecificBuildToolsImpl(implVersion.toString())
                }
                targets.all {
                    projectTests {
                        testTask(
                            taskName = testTask.name,
                            skipInLocalBuild = false,
                        ) {
                            ensureExecutedAgainstExpectedBuildToolsImplVersion(implVersion)
                            systemProperty("kotlin.build-tools-api.log.level", "DEBUG")

                            testFederation {
                                smokeTests()
                                contractTestsFor(Js)
                            }
                        }
                    }
                }
            }
        }

        withType<JvmTestSuite>().configureEach configureSuite@{
            val isRegular = this@configureSuite.name in businessLogicTestSuits
            dependencies {
                useJUnitJupiter(libs.versions.junit5.get())

                implementation(project())
                implementation(project(":kotlin-tooling-core"))
                implementation(project(":compiler:build-tools:kotlin-build-tools-api"))
                implementation(project(":compiler:arguments"))
                if (isRegular) {
                    if (this@configureSuite.name == "testNative") {
                        addSpecificBuildToolsImpl(extraCompilerClasspath = nativeCompilerClasspath)
                    } else {
                        addSpecificBuildToolsImpl()
                    }
                }
            }

            targets.all {
                if (businessLogicTestSuits.any { testTask.name.startsWith(it) }) {
                    projectTests {
                        testTask(
                            taskName = testTask.name,
                            skipInLocalBuild = false,
                            garbageCollector = GarbageCollector.Parallel,
                            defineJDKEnvVariables = listOf(
                                // for tests with JPMS
                                JdkMajorVersion.JDK_11_0,
                                // for tests with an explicit JDK home
                                JdkMajorVersion.JDK_1_8,
                                JdkMajorVersion.JDK_17_0,
                                JdkMajorVersion.JDK_21_0,
                            )
                        ) {
                            systemProperty("kotlin.build-tools-api.log.level", "DEBUG")

                            if (testTask.name == "testExample" || testTask.name == "testNative") {
                                testFederation {
                                    smokeTests()
                                }
                            }
                        }
                    }
                }
                testTask.configure {
                    systemProperty(
                        "kotlin.daemon.custom.run.files.path.for.tests",
                        "build/daemon"
                    )
                    addClasspathProperty(unpackedResources, "kotlin.test.templates.classpath")
                    if (isRegular && isKotlinNativeEnabled) {
                        addClasspathProperty(nativeStdlibKlib, NATIVE_STDLIB_CLASSPATH_PROPERTY)
                    }
                    if (includeNativeImageDaemonPolicy || this@configureSuite.name == "testNativeImage") {
                        @OptIn(KotlinCompilerDistUsage::class)
                        withNativeImageDist()
                        systemProperty(NATIVE_IMAGE_USES_G1_GC_PROPERTY, isNativeImageG1GcEnabled)
                    }
                }
            }
        }

        named<JvmTestSuite>("testDaemonOptions") {
            dependencies {
                implementation(project(":daemon-common"))
            }
        }

        named<JvmTestSuite>("testEscapableCharacters") {
            targets.all {
                testTask.configure {
                    val runtimeClasspath = configurations.getByName(sources.runtimeClasspathConfigurationName)
                    classpath = sources.output + testSymlinkTransformation.symlinkedClasspath(runtimeClasspath)
                }
            }
        }

        named<JvmTestSuite>("testNativeImage") {
            dependencies {
                implementation(project(":daemon-common"))
            }
            targets.all {
                testTask.configure {
                    enabled = isNativeImageDaemonEnabled
                    addClasspathProperty(noArgCompilerPlugin, "NOARG_COMPILER_PLUGIN")
                    addClasspathProperty(assignmentCompilerPlugin, "ASSIGNMENT_COMPILER_PLUGIN")
                    addClasspathProperty(pluginSandbox, "PLUGIN_SANDBOX")
                }
            }
        }

        named<JvmTestSuite>("testDefaultOptions") testSuite@{
            dependencies {
                implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect"))
                implementation(project(":daemon-common"))
                implementation(project(":compiler:build-tools:kotlin-build-tools-impl"))
            }
            targets.all {
                testTask.configure {
                    testFederation {
                        contractTestsFor(Js)
                    }
                }
            }
        }

        named<JvmTestSuite>("testExample") {
            targets.all {
                testTask.configure {
                    testFederation {
                        smokeTests()
                    }
                }
            }
        }

        named<JvmTestSuite>("testInputChangesTracking") {
            dependencies {
                implementation(project(":compiler:build-tools:kotlin-build-statistics"))
            }
        }

        named<JvmTestSuite>("testJps") {
            dependencies {
                implementation(project(":compiler:build-tools:kotlin-build-tools-api-jps"))
            }
            targets.all {
                testTask.configure {
                    addClasspathProperty(pluginSandbox, "PLUGIN_SANDBOX")
                }
            }
        }

        named<JvmTestSuite>("testRestrictedArguments") {
            dependencies {
                implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect"))
            }
        }

        named<JvmTestSuite>("testCompilerPlugins") {
            dependencies {
                compileOnly(project(":kotlin-scripting-common"))
                implementation(project(":compiler:build-tools:kotlin-build-statistics"))
            }
            targets.all {
                testTask.configure {
                    testFederation {
                        smokeTests()
                        contractTestsFor(CompilerPlugins)
                    }

                    addClasspathProperty(noArgCompilerPlugin, "NOARG_COMPILER_PLUGIN")
                    addClasspathProperty(assignmentCompilerPlugin, "ASSIGNMENT_COMPILER_PLUGIN")
                    addClasspathProperty(scriptingCompilerPlugin, "SCRIPTING_COMPILER_PLUGIN")
                    addClasspathProperty(serializationCompilerPlugin, "SERIALIZATION_COMPILER_PLUGIN")
                    addClasspathProperty(serializationCore, "SERIALIZATION_CORE")
                    addClasspathProperty(pluginSandbox, "PLUGIN_SANDBOX")
                    addClasspathProperty(kaptCompilerPlugin, "KAPT_COMPILER_PLUGIN")
                    addClasspathProperty(exampleAnnotationProcessor, "EXAMPLE_ANNOTATION_PROCESSOR")

                    // those classes use compileOnly dependency on scripting and should not be considered as containing test classes to avoid runtime failures
                    exclude(
                        "org/jetbrains/kotlin/buildtools/tests/compilation/GreetScriptTemplate.class",
                        "org/jetbrains/kotlin/buildtools/tests/compilation/GreetScriptCustomExtensionTemplate.class",
                        "org/jetbrains/kotlin/buildtools/tests/compilation/GreetScriptMyExtensionTemplate.class",
                        "org/jetbrains/kotlin/buildtools/tests/compilation/GreetScriptDefinition.class",
                    )
                }
            }
        }

        named<JvmTestSuite>("testLint") {
            dependencies {
                implementation(project(":analysis:analysis-api"))
                implementation(project(":analysis:analysis-api-standalone"))
                implementation(libs.intellij.asm)
                runtimeOnly(project(":analysis:analysis-api-standalone:analysis-api-standalone-fir"))
                runtimeOnly(project(":analysis:analysis-api-fir"))
                runtimeOnly(intellijCore())
                runtimeOnly(libs.intellij.fastutil)
                runtimeOnly(commonDependency("org.jetbrains.intellij.deps:jdom:2.0.6"))
                runtimeOnly(commonDependency("com.fasterxml:aalto-xml"))
                runtimeOnly(commonDependency("org.codehaus.woodstox:stax2-api"))
                runtimeOnly(commonDependency("one.util:streamex"))
                implementation(project(":core:language.targets.jvm"))
                implementation(commonDependency("org.jetbrains.kotlin:kotlin-reflect"))
            }
        }

        named<JvmTestSuite>("testNative") {
            if (!isKotlinNativeEnabled) {
                targets.all {
                    testTask.configure {
                        addClasspathProperty(nativeStdlibKlib, NATIVE_STDLIB_CLASSPATH_PROPERTY)
                        // the bootstrap stdlib is older than the compiler under test, see NativeModule
                        systemProperty(NATIVE_STDLIB_IS_BOOTSTRAP_PROPERTY, "true")
                    }
                }
            }
        }
    }
}

tasks.named("check") {
    // do not run example tests and the native image suite by default:
    // the native image suite builds a GraalVM native image distribution, which is too expensive for regular runs
    dependsOn(testing.suites.matching { it.name != "testExample" && it.name != "testNativeImage" })
}

val checkCompatibilityCoverageTask = checkCompatibilityCoverage(
    btaVersion = project.version.toString(),
    compatibilityTestsVersions = compatibilityTestsVersions.map { it.version },
    compatibilityTestsExcludedVersions = compatibilityTestsExcludedVersions.map { it.version },
)

fun Project.checkCompatibilityCoverage(
    btaVersion: String,
    compatibilityTestsVersions: List<KotlinToolingVersion>,
    compatibilityTestsExcludedVersions: List<KotlinToolingVersion>,
): TaskProvider<JavaExec> {
    val checkerClasspath = configurations.register("checkerClasspath") {
        isCanBeConsumed = false
        isCanBeResolved = true
    }

    dependencies {
        checkerClasspath(project(":compiler:build-tools:kotlin-build-tools-version-coverage-check"))
    }

    return tasks.register<JavaExec>("checkCompatibilityCoverage") {
        group = "verification"
        description = "Verify that tests cover all versions required by backward compatibility guarantees"
        classpath = checkerClasspath.get()
        mainClass.set("org.jetbrains.kotlin.buildtools.versioncoverage.MainKt")
        args(
            btaVersion,
            "backward",
            compatibilityTestsVersions.joinToString(",") { it.toString() },
            compatibilityTestsExcludedVersions.joinToString(",") { it.toString() },
        )
    }
}

tasks.register("resolveDependencies") {
    description = "Resolves dependencies (for dependency verification or populating caches) in detached configurations."
    doNotTrackState("The task must always re-run to ensure that all dependencies are downloaded.")
    doLast {
        platforms.flatMap { platform -> platform.configurationsCache.values }.forEach { it.resolve() }
        buildToolsImplConfigurationsCache.values.forEach { it.resolve() }
    }
}
