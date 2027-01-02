/*
 * Copyright 2010-2021 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

import org.jetbrains.kotlin.PlatformInfo
import org.jetbrains.kotlin.dependencies.NativeDependenciesExtension
import org.jetbrains.kotlin.gradle.plugin.konan.tasks.KonanCacheTask
import org.jetbrains.kotlin.gradle.plugin.konan.tasks.KonanInteropTask
import org.jetbrains.kotlin.konan.target.*
import org.jetbrains.kotlin.konan.util.*
import org.jetbrains.kotlin.nativeDistribution.nativeDistribution
import org.jetbrains.kotlin.nativeDistribution.registerNativeBootstrapDistribution
import org.jetbrains.kotlin.platformLibs.*
import org.jetbrains.kotlin.platformManager
import org.jetbrains.kotlin.utils.capitalized
import org.jetbrains.kotlin.utils.reproducibilityCompilerFlags

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    id("base")
    id("platform-manager")
    id("native-dependencies")
}

// region: Util functions.
fun KonanTarget.defFiles() = familyDefFiles(family).map { DefFile(it, this) }

fun defFileToLibName(target: String, name: String) = "$target-$name"

private fun interopTaskName(libName: String, targetName: String) = "compileKonan${libName.capitalized}${targetName.capitalized}"
private fun cacheTaskName(target: String, name: String, withOptimizations: Boolean): String = buildString {
    append(defFileToLibName(target, name))
    append("Cache")
    if (withOptimizations) append("Opt")
}

private abstract class CompilePlatformLibsSemaphore : BuildService<BuildServiceParameters.None>
private abstract class CachePlatformLibsSemaphore : BuildService<BuildServiceParameters.None>

// Properties are read outside `registerIfAbsent` actions: those run under the build services registry lock,
// and reading a Gradle property there can deadlock with the configuration cache fingerprint writer.
// See https://github.com/gradle/gradle/issues/36578
private val limitPlatformLibsCompilationConcurrency = kotlinBuildProperties.limitPlatformLibsCompilationConcurrency
private val limitPlatformLibsCacheBuildingConcurrency = kotlinBuildProperties.limitPlatformLibsCacheBuildingConcurrency

private val compilePlatformLibsSemaphore = gradle.sharedServices.registerIfAbsent("compilePlatformLibsSemaphore", CompilePlatformLibsSemaphore::class.java) {
    if (limitPlatformLibsCompilationConcurrency) {
        maxParallelUsages.set(1)
    }
}

private val cachePlatformLibsSemaphore = gradle.sharedServices.registerIfAbsent("cachePlatformLibsSemaphore", CachePlatformLibsSemaphore::class.java) {
    if (limitPlatformLibsCacheBuildingConcurrency) {
        maxParallelUsages.set(1)
    }
}

val runtimeStdlibFiles = configurations.dependencyScope("runtimeStdlibFiles")
val runtimeStdlibFilesClasspath = configurations.resolvable("runtimeStdlibFilesClasspath") {
    extendsFrom(runtimeStdlibFiles)
}
dependencies {
    add(runtimeStdlibFiles.name, project(":kotlin-native:runtime", configuration = "nativeStdlib"))
}

// endregion

if (HostManager.host == KonanTarget.MACOS_ARM64) {
    project.jvmToolchains {
        jdkVersion = JdkMajorVersion.JDK_17_0
    }
}

val cacheableTargetNames = platformManager.hostPlatform.cacheableTargets
val nativeDependenciesExtension = project.extensions.getByType<NativeDependenciesExtension>()

val updateDefFileDependenciesTask = tasks.register("updateDefFileDependencies")
val updateDefFileTasksPerFamily = if (HostManager.hostIsMac) {
    registerUpdateDefFileDependenciesForAppleFamiliesTasks(updateDefFileDependenciesTask)
} else {
    emptyMap()
}

val nativeBootstrapDistribution = registerNativeBootstrapDistribution()

enabledTargets(platformManager).forEach { target ->
    val targetName = target.visibleName
    val installTasks = mutableListOf<TaskProvider<out Task>>()
    val cacheTasks = mutableListOf<TaskProvider<out Task>>()

    target.defFiles().forEach { df ->
        val libName = defFileToLibName(targetName, df.name)
        val fileNamePrefix = PlatformLibsInfo.namePrefix
        val artifactName = "${fileNamePrefix}${df.name}"

        val libTask = tasks.register(interopTaskName(libName, targetName), KonanInteropTask::class.java) {
            group = BasePlugin.BUILD_GROUP
            description = "Build the Kotlin/Native platform library '$libName' for '$target'"

            updateDefFileTasksPerFamily[target.family]?.let { dependsOn(it) }

            // The published bootstrap distribution does not yet know about the MSVC target.
            if (kotlinBuildProperties.buildPlatformLibsByBootstrapCompiler && targetName != "msvc_x64") {
                this.compilerDistributionRoot.set(nativeBootstrapDistribution.map { it.root })
            } else {
                // Requires Native distribution with compiler JARs and stdlib klib.
                this.compilerDistributionRoot.set(nativeDistribution.map { it.root })
                dependsOn(":kotlin-native:distCompiler")
                dependsOn(":kotlin-native:distStdlib")
            }

            this.target.set(targetName)
            this.outputDirectory.set(
                    layout.buildDirectory.dir("konan/libs/$targetName/${fileNamePrefix}${df.name}")
            )
            df.file?.let { this.defFile.set(it) }
            df.config.depends.forEach { defName ->
                // Set explicit dependencies on other platform libs that should be built prior to the current one.
                // `this.klibFiles` is transformed to a set of `-library ...` arguments later in `KonanInteropTask`.
                this.klibFiles.from(tasks.named(interopTaskName(defFileToLibName(targetName, defName), targetName)))
            }

            val reproducibilityCompilerFlags = reproducibilityCompilerFlags(project, nativeDependenciesExtension).flatMap {
                listOf("-compiler-option", it)
            }.toTypedArray()

            this.extraOpts.addAll(
                    "-Xshort-module-name", df.name,
                    "-Xdisable-experimental-annotation",
                    "-no-default-libs", // We shall not try to (implicitly) load platform libs while they are being built to avoid seeing some "middle" state.
                    "-Xccall-mode", "indirect", // Default is `-Xccall-mode both`, but platform libs use `indirect` for now. See KT-82062.
                    *reproducibilityCompilerFlags,
            )
            if (target.family.isAppleFamily) {
                // Platform Libraries for Apple targets use modules. Use shared cache for them.
                // Keep the path relative to hit the build cache.
                val fmodulesCache = project.layout.buildDirectory.dir("clangModulesCache").get().asFile.toRelativeString(project.layout.projectDirectory.asFile)
                this.extraOpts.addAll("-compiler-option", "-fmodules-cache-path=$fmodulesCache")
            }

            dependsOn(nativeDependenciesExtension.targetDependency(target))

            usesService(compilePlatformLibsSemaphore)
        }

        val klibInstallTask = tasks.register(libName, Sync::class.java) {
            // During the execution of the `:kotlin-native:publish` task, the `:kotlin-native:bundleRegular` subtask
            // traverses the `nativeDistribution` root directory (`kotlin-native/dist/`) to create the bundle.
            // At the same time, the `nativeDistribution` root directory might be populated with `platformLibs` by the
            // `bundlePrebuilt` subtask, which is also triggered by calling `:kotlin-native:publish`.
            //
            // This behavior can result in "Comparison method violates its general contract!" errors because Gradle
            // traverses a **sorted** file list that is being concurrently modified, violating the sorting contract.
            // To prevent this issue, we ensure that the installation of `platformLibs` does not occur while
            // `bundleRegular` is traversing the directory.
            mustRunAfter(":kotlin-native:bundleRegular")

            from(libTask)
            into(nativeDistribution.map { it.platformLib(name = artifactName, target = targetName) })
        }
        installTasks.add(klibInstallTask)

        if (target.name in cacheableTargetNames) {
            for (withOptimizations in listOf(false, true)) {
                val cacheTask = tasks.register(cacheTaskName(targetName, df.name, withOptimizations), KonanCacheTask::class.java) {
                    val dist = nativeDistribution

                    // Requires Native distribution with stdlib klib and its cache for `targetName`.
                    this.compilerDistributionRoot.set(dist.map { it.root })
                    dependsOn(":kotlin-native:${targetName}CrossDist")
                    // Make sure the cache clean-up has happened, so this task can safely write into the shared cache folder
                    mustRunAfter(":kotlin-native:distInvalidateStaleCaches")
                    inputs.dir(dist.map { it.stdlibCache(targetName, withOptimizations) }) // manually depend on the contents of stdlib cache

                    // Explicitly depend on stdlib Sync task to pass the stdlib as the explicit CLI dependency to the compiler.
                    klibFiles.from(runtimeStdlibFilesClasspath)

                    // Also, all the depended upon platform libs must have installed their klibs and caches into the native distribution above.
                    df.config.depends.forEach { dep ->
                        inputs.dir(tasks.named<KonanCacheTask>(cacheTaskName(targetName, dep, withOptimizations)).map { it.outputDirectory })

                        // Set explicit dependencies on other platform libs that should be built prior to the current one.
                        // `this.klibFiles` is transformed to a set of `-library ...` arguments later in `KonanCacheTask`.
                        klibFiles.from(tasks.named<Sync>(defFileToLibName(targetName, dep)).map { it.destinationDir })
                    }

                    this.klib.fileProvider(libTask.map { it.outputs.files.singleFile })
                    this.target.set(targetName)
                    this.withOptimizations.set(withOptimizations)
                    this.cacheDirectory.set(dist.map { it.cachesRoot(targetName, withOptimizations) })
                    this.cacheName.set(artifactName)
                    this.useLlvmLibtoolDarwin.set(true)
                    dependsOn(nativeDependenciesExtension.targetDependency(target))

                    usesService(cachePlatformLibsSemaphore)
                }
                cacheTasks.add(cacheTask)
            }
        }
    }

    tasks.register("${targetName}Install") {
        dependsOn(installTasks)
    }

    if (target.name in cacheableTargetNames) {
        tasks.register("${targetName}Cache") {
            dependsOn(cacheTasks)

            group = BasePlugin.BUILD_GROUP
            description = "Builds the compilation cache for platform: $targetName"
        }
    }
}

val hostInstall = tasks.register("hostInstall") {
    dependsOn("${PlatformInfo.hostName}Install")
}

val hostCache = tasks.register("hostCache") {
    dependsOn("${PlatformInfo.hostName}Cache")
}

val cache = tasks.register("cache") {
    dependsOn(tasks.withType(KonanCacheTask::class.java))

    group = BasePlugin.BUILD_GROUP
    description = "Builds all the compilation caches"
}
