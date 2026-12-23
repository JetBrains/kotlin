import TestCompilePaths.KOTLIN_COMPILER_EMBEDDABLE_CLASSPATH
import TestCompilePaths.KOTLIN_NATIVE_IMAGE_DIST_PATH
import TestCompilePaths.KOTLIN_NATIVE_IMAGE_PLUGINS_CLASSPATH
import TestCompilePaths.KOTLIN_NATIVE_IMAGE_PLUGINS_RUNTIME
import TestCompilePaths.KOTLIN_NATIVE_IMAGE_RESOURCES_PATH
import org.gradle.crypto.checksum.Checksum
import org.gradle.internal.os.OperatingSystem
import java.util.regex.Pattern.quote

description = "Kotlin Compiler (Native Image)"

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    kotlin("jvm")
    id("java-test-fixtures")
    id("test-inputs-check")
    alias(libs.plugins.gradle.crypto.checksum)
}

val nativeImageClasspath = configurations.create("nativeImageClasspath") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

val pluginsBuildClasspath = configurations.create("pluginsBuildClasspath") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

val pluginsRuntime = configurations.create("pluginsRuntime") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    nativeImageClasspath(project(":kotlin-compiler-embeddable", configuration = "runtimeElements"))
    nativeImageClasspath(project(":compiler:build-tools:kotlin-build-tools-cri-impl"))
    /**
     * Bundled plugins
     * When bundling new plugins make sure to:
     * - include them in the README
     * - include them in the list of supported plugins in BTAs executionPolicyImpls
     */
    nativeImageClasspath(project(":kotlin-scripting-compiler-embeddable"))
    nativeImageClasspath(project(":kotlinx-serialization-compiler-plugin.embeddable"))
    nativeImageClasspath(project(":kotlin-allopen-compiler-plugin.embeddable"))
    nativeImageClasspath(project(":kotlin-noarg-compiler-plugin.embeddable"))
    nativeImageClasspath(project(":kotlin-sam-with-receiver-compiler-plugin.embeddable"))
    nativeImageClasspath(project(":kotlin-assignment-compiler-plugin.embeddable"))
    nativeImageClasspath(project(":kotlin-lombok-compiler-plugin.embeddable"))
    nativeImageClasspath(project(":kotlin-power-assert-compiler-plugin.embeddable"))
    nativeImageClasspath(project(":plugins:compose-compiler-plugin:compiler"))

    // Tests
    pluginsBuildClasspath(project(":kotlin-dataframe-compiler-plugin.embeddable"))

    pluginsRuntime(libs.kotlinx.serialization.core)
    pluginsRuntime(composeRuntime())
    pluginsRuntime(composeRuntimeDesktop())
    pluginsRuntime(composeRuntimeAnnotations())
    pluginsRuntime(composeRuntimeAnnotationsJs())
    pluginsRuntime(composeRuntimeAnnotationsJvm())
    pluginsRuntime(libs.androidx.collections)
    pluginsRuntime(libs.dataframe.core.dev)

    testFixturesApi(libs.junit.jupiter.api)
    testImplementation(libs.junit.jupiter.params)
    testImplementation(project(":compiler:cli-base"))
    testImplementation(libs.kotlinx.serialization.json)
    testFixturesApi(testFixtures(project(":compiler:test-infrastructure")))
    testFixturesApi(testFixtures(project(":compiler:tests-common-new")))
    testFixturesApi(testFixtures(project(":compiler:jvm.tests")))
    testFixturesApi(testFixtures(project(":generators:test-generator")))
    testFixturesApi(project(":kotlin-daemon-client"))
    testFixturesApi(project(":daemon-common"))

    testRuntimeOnly(libs.junit.jupiter.engine)
}

sourceSets {
    "main" { projectDefault() }
    "test" { projectDefault() }
    "testFixtures" { projectDefault() }
}

val useG1Gc = kotlinBuildProperties
    .booleanProperty("kotlin.build.native-image.use-g1", false)
    .get()
val pgoProfile = kotlinBuildProperties
    .stringProperty("kotlin.build.native-image.pgo-profile")
    .orNull
val pgoInstrument = kotlinBuildProperties
    .booleanProperty("kotlin.build.native-image.pgo-instrument", false)
    .get()
val dynamicPluginsEnabled = kotlinBuildProperties
    .booleanProperty("kotlin.build.native-image.dynamic-plugins", false)
    .get()
val kotlinDaemonNativeImageEnabled = kotlinBuildProperties
    .booleanProperty("kotlin.build.native-image.kotlin-daemon", false)
    .get()

val graalLauncher = getNativeImageToolchainLauncherFor(
    JdkMajorVersion.JDK_25_0,
    requireOracleJdk = useG1Gc || (pgoProfile != null) || pgoInstrument || dynamicPluginsEnabled,
)

projectTests {
    testData(project(":compiler").isolated, "testData/codegen")
    testData(project.isolated, "testData/projects/box")
    testData(project.isolated, "testData/projects/dynamicPlugins")
    testData(project.isolated, "testData/projects/scripting")

    testGenerator(
        "org.jetbrains.kotlin.compiler.nativeimage.GenerateNativeImageTestsKt",
        generateTestsInBuildDirectory = true,
    )

    testTask(taskName = "reachabilityMetadataTest", skipInLocalBuild = false) {
        description = "Checks that the reachability metadata registers all methods invoked via reflection by the compiler."
        include("**/CompilerArgumentsReachabilityMetadataTest.class")
        addDirectoryProperty(
            layout.projectDirectory.dir("resources").asFile,
            KOTLIN_NATIVE_IMAGE_RESOURCES_PATH,
        )
    }

    nativeImageTestTask("nativeImageSmokeTest") {
        description = "Smoke test: compiles a hello-world with the native-image kotlinc " +
                "and verifies it succeeds."
        include("**/NativeImageSmokeTest.class")
        useNativeImageDist()
    }

    nativeImageTestTask("generateReachabilityMetadataSmoke") {
        description = "Quick reachability metadata regen: runs JVM kotlinc with the " +
                "reachability metadata collector agent on the smoke test."
        include("**/ReachabilityMetadataSmokeTest.class")
        useReachabilityMetadataResources()
        @OptIn(KotlinCompilerDistUsage::class)
        withDist()
    }

    nativeImageTestTask("generateReachabilityMetadataDaemonSmoke") {
        description = "Quick reachability metadata regen: runs the JVM kotlin daemon with the " +
                "reachability metadata collector agent on the smoke test."
        include("**/ReachabilityMetadataDaemonSmokeTest.class")
        useReachabilityMetadataResources()
        @OptIn(KotlinCompilerDistUsage::class)
        withDist()
    }

    nativeImageTestTask("nativeImageBoxTest") {
        description = "Runs native-image kotlinc against default kotlinc on box tests"
        include("**/NativeImageBoxTestGenerated.class")
        include("**/NativeImagePluginBoxTestGenerated.class")
        include("**/NativeImageLegacyPluginBoxTestGenerated.class")
        if (dynamicPluginsEnabled) {
            include("**/NativeImageDynamicPluginBoxTestGenerated.class")
            include("**/NativeImageDynamicLegacyPluginBoxTestGenerated.class")
            include("**/NativeImageScriptingTestGenerated.class")
        }
        useNativeImageDist()
        usePlugins()
        withJunit5ParallelExecution(4)
    }

    nativeImageTestTask("nativeImageDaemonBoxTest") {
        enabled = kotlinDaemonNativeImageEnabled
        description = "Runs box tests using the native-image compiler daemon"
        include("**/NativeImageDaemonBoxTestGenerated.class")
        include("**/NativeImageDaemonPluginBoxTestGenerated.class")
        include("**/NativeImageDaemonLegacyPluginBoxTestGenerated.class")
        if (dynamicPluginsEnabled) {
            include("**/NativeImageDaemonDynamicPluginBoxTestGenerated.class")
            include("**/NativeImageDaemonDynamicLegacyPluginBoxTestGenerated.class")
        }
        useNativeImageDist()
        usePlugins()
    }

    nativeImageTestTask("generateReachabilityMetadataBox") {
        description = "Runs JVM kotlinc with reachability metadata collector agent on box tests"
        include("**/ReachabilityMetadataBoxTestGenerated.class")
        include("**/ReachabilityMetadataPluginBoxTestGenerated.class")
        include("**/ReachabilityMetadataLegacyPluginBoxTestGenerated.class")
        useReachabilityMetadataResources()
        usePlugins()
    }

    nativeImageTestTask("generateReachabilityMetadataDaemonBox") {
        description = "Runs box tests on the JVM kotlin daemon with the reachability metadata collector agent"
        include("**/ReachabilityMetadataDaemonBoxTestGenerated.class")
        include("**/ReachabilityMetadataDaemonPluginBoxTestGenerated.class")
        include("**/ReachabilityMetadataDaemonLegacyPluginBoxTestGenerated.class")
        useReachabilityMetadataResources()
        usePlugins()
    }

    withJvmStdlibAndReflect()
    withTestJar()
    withMockJdkRuntime()
}

// Disable default test task to not interfere with compiler tests
tasks.test {
    enabled = false
}

val currentOs = OperatingSystem.current()

fun registerNativeImageTask(
    name: String,
    taskDescription: String,
    mainClass: String,
    outputFileName: String,
): TaskProvider<Exec> = tasks.register<Exec>(name) {
    description = taskDescription

    val launcher = graalLauncher
    val resources = layout.projectDirectory.dir("resources")
    val preservedPackagesFile = layout.projectDirectory.file("preserved-packages.txt")
    val classpathFiles = files(nativeImageClasspath, resources)

    val basicNativeArgs = listOf(
        "-Os",
        "-H:+AddAllCharsets",
        "-H:+UnlockExperimentalVMOptions",
        "-H:+AllowJRTFileSystem",
        "--enable-native-access=ALL-UNNAMED",
        "--sun-misc-unsafe-memory-access=allow",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "--add-opens", "java.base/java.io=ALL-UNNAMED",
        "--add-opens", "java.base/java.nio=ALL-UNNAMED",
        "--add-opens", "java.base/sun.nio.ch=ALL-UNNAMED",
        "--add-opens", "java.desktop/javax.swing=ALL-UNNAMED",
        // force GraalVM to apply java.logging fixes (shutdown hooks registration)
        "-J--add-reads=org.graalvm.nativeimage.builder=java.logging",
    )

    val nativeArgs = buildList {
        addAll(basicNativeArgs)
        if (useG1Gc) add("--gc=G1")
        if (pgoProfile != null) add("--pgo=$pgoProfile")
        if (pgoInstrument) add("--pgo-instrument")
        if (dynamicPluginsEnabled) {
            add("-H:+RuntimeClassLoading")
            addAll(
                providers.fileContents(preservedPackagesFile)
                    .asText.get()
                    .trim()
                    .lineSequence()
                    .filterNot { it.isBlank() || it.startsWith("#") }
                    .map { "-H:Preserve=package=$it" }
            )
        }
    }

    inputs.files(nativeImageClasspath, resources)
        .withNormalizer(ClasspathNormalizer::class)
        .withPropertyName("nativeImageClasspath")
    inputs.file(launcher.map { it.metadata.installationPath.file("release") })
        .withNormalizer(ClasspathNormalizer::class)
        .withPropertyName("graalVmRelease")
    inputs.files(preservedPackagesFile, pgoProfile)
        .withNormalizer(ClasspathNormalizer::class)
        .withPropertyName("nativeImageConfiguration")

    inputs.property("nativeArgs", nativeArgs)
    inputs.property("os", currentOs.name)

    val isWindows = currentOs.isWindows
    val outputFile = layout.buildDirectory.file("bin/$outputFileName")
    // Graal will automatically append .exe extension to the `outputFile`, but we need
    // to explicitly specify it as an output of the task
    val executableExtension = if (isWindows) ".exe" else ""
    val executableFile = layout.buildDirectory.file("bin/$outputFileName$executableExtension")
    outputs.file(executableFile)

    doFirst {
        val nativeImageExecutable = launcher.get().resolveNativeImageExecutable(isWindows)
        val fullClasspath = classpathFiles.joinToString(File.pathSeparator) { it.absolutePath }
        commandLine(
            nativeImageExecutable,
            *nativeArgs.toTypedArray(),
            "-cp", fullClasspath,
            "-o", outputFile.get().asFile.absolutePath,
            mainClass,
        )
    }
}

val kotlincNativeImageTask = registerNativeImageTask(
    name = "kotlincNativeImage",
    taskDescription = "Build a native image of the kotlin-compiler-embeddable",
    mainClass = "org.jetbrains.kotlin.cli.jvm.K2JVMCompiler",
    outputFileName = "kotlinc-native-image",
)

val kotlinDaemonNativeImageTask = registerNativeImageTask(
    name = "kotlinDaemonNativeImage",
    taskDescription = "Build a native image of the kotlin-compiler-daemon",
    mainClass = "org.jetbrains.kotlin.daemon.KotlinCompileDaemon",
    outputFileName = "kotlin-daemon-native-image",
).also {
    it.configure {
        enabled = kotlinDaemonNativeImageEnabled
        // force sequential build
        mustRunAfter(kotlincNativeImageTask)
    }
}

val nativeImageDistSbomTask = configureSbom(
    target = "NativeImageDist",
    documentName = "Kotlin Compiler Native Image Distribution",
    gradleConfigurations = setOf(nativeImageClasspath.name),
)

val writeNativeImageDistVersion = tasks.register("writeNativeImageDistVersion") {
    description = "Writes the compiler version file for the native image distribution"
    val versionFile = layout.buildDirectory.file("nativeImageVersion/compiler.version")
    val compilerVersion = kotlinBuildProperties.kotlinVersion
    inputs.property("compilerVersion", compilerVersion)
    outputs.file(versionFile)
    doLast {
        versionFile.get().asFile.writeText(compilerVersion.get())
    }
}

val kotlincNativeImageDist = tasks.register<Sync>("kotlincNativeImageDist") {
    description = "Build the kotlin-compiler-embeddable native distribution"
    duplicatesStrategy = DuplicatesStrategy.FAIL
    rename(quote("-${version}"), "")
    rename(quote("-${bootstrapKotlinVersion}"), "")
    destinationDir = layout.buildDirectory.dir("dist").get().asFile
    from(writeNativeImageDistVersion)
    val wrapperScriptFiles = files("bin/kotlinc-native-image.sh", "bin/kotlinc-native-image.bat")
    into("bin") {
        from(kotlincNativeImageTask)
        if (kotlinDaemonNativeImageEnabled) {
            from(kotlinDaemonNativeImageTask)
        }
        from(wrapperScriptFiles) {
            filePermissions {
                unix("rwxr-xr-x")
            }
        }
    }
    val licenseFiles = files("$rootDir/license")
    into("license") {
        from(licenseFiles)
    }
    val librariesStripVersionFiles = files(nativeImageClasspath)
    into("lib") {
        from(librariesStripVersionFiles) {
            exclude("kotlin-compiler-embeddable*.jar")
            rename {
                it.replace(Regex("-\\d.*\\.jar\$"), ".jar")
            }
        }
        filePermissions {
            unix("rw-r--r--")
        }
    }
}

artifacts {
    val nativeImageDistElements = configurations.create("nativeImageDistElements")
    add(nativeImageDistElements.name, kotlincNativeImageDist)
}

val nativeImageArchiveBaseName = run {
    val osName = when {
        currentOs.isWindows -> "windows"
        currentOs.isMacOsX -> "macos"
        else -> "linux"
    }
    val arch = when (val osArch = providers.systemProperty("os.arch").get()) {
        "aarch64", "arm64" -> "aarch64"
        "x86_64", "amd64" -> "x86_64"
        else -> error("Unsupported native-image host architecture: $osArch")
    }
    "kotlin-compiler-graalvm-native-image-$osName-$arch-${project.version}"
}
val nativeImageArchiveExtension = if (currentOs.isWindows) "zip" else "tar.gz"

fun AbstractArchiveTask.configureNativeImageArchive() {
    description = "Packs the native image distribution into the publishable release archive"
    from(kotlincNativeImageDist) {
        into(nativeImageArchiveBaseName)
    }
    archiveFileName.set("$nativeImageArchiveBaseName.$nativeImageArchiveExtension")
    destinationDirectory.set(layout.buildDirectory.map { it.dir("archives") })
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

val kotlincNativeImageArchive = when {
    currentOs.isWindows -> tasks.register<Zip>("kotlincNativeImageArchive") {
        configureNativeImageArchive()
    }
    else -> tasks.register<Tar>("kotlincNativeImageArchive") {
        compression = Compression.GZIP
        configureNativeImageArchive()
    }
}

val kotlincNativeImageChecksum = tasks.register<Checksum>("kotlincNativeImageChecksum") {
    description = "Writes the SHA-256 checksum of the native image archive"
    inputFiles.setFrom(kotlincNativeImageArchive.map { it.archiveFile })
    outputDirectory.set(layout.buildDirectory.map { it.dir("checksum") })
    checksumAlgorithm.set(Checksum.Algorithm.SHA256)
}

tasks.register<Sync>("kotlincNativeImageArtifacts") {
    description = "Assembles artifacts for the native image distribution"
    duplicatesStrategy = DuplicatesStrategy.FAIL
    val archiveBaseName = nativeImageArchiveBaseName
    from(kotlincNativeImageArchive)
    from(kotlincNativeImageChecksum)
    from(nativeImageDistSbomTask) {
        rename { "$archiveBaseName.spdx.json" }
    }
    into(layout.buildDirectory.dir("artifacts"))
}

fun ProjectTestsExtension.nativeImageTestTask(name: String, body: Test.() -> Unit): TaskProvider<out Task> =
    testTask(taskName = name, skipInLocalBuild = false) {
        javaLauncher.set(graalLauncher)
        body()
    }

fun Test.useNativeImageDist() {
    addClasspathProperty(
        kotlincNativeImageDist.map { layout.files(it.destinationDir) },
        KOTLIN_NATIVE_IMAGE_DIST_PATH,
    )
}

@OptIn(KotlinCompilerDistUsage::class)
fun Test.usePlugins() {
    withDist()
    addClasspathProperty(
        pluginsRuntime,
        KOTLIN_NATIVE_IMAGE_PLUGINS_RUNTIME,
    )
    addClasspathProperty(
        pluginsBuildClasspath,
        KOTLIN_NATIVE_IMAGE_PLUGINS_CLASSPATH,
    )
}

fun Test.useReachabilityMetadataResources() {
    // The tracing agent requires sequential execution.
    systemProperty("junit.jupiter.execution.parallel.enabled", "false")
    addClasspathProperty(
        nativeImageClasspath,
        KOTLIN_COMPILER_EMBEDDABLE_CLASSPATH,
    )
    addDirectoryProperty(
        layout.projectDirectory.dir("resources").asFile,
        KOTLIN_NATIVE_IMAGE_RESOURCES_PATH,
    )
}
