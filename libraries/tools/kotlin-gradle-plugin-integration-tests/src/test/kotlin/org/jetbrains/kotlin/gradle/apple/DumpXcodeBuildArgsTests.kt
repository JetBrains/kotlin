/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(ExperimentalKotlinGradlePluginApi::class)

package org.jetbrains.kotlin.gradle.apple

import org.gradle.api.logging.LogLevel
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftimport.PackageResolvedSynchronization
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftimport.SwiftImportTestExecutionKind
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.GradleTestVersions
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.OsCondition
import org.jetbrains.kotlin.gradle.testbase.SwiftPMImportGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.TestVersions
import org.jetbrains.kotlin.gradle.testbase.assertFileExists
import org.jetbrains.kotlin.gradle.testbase.assertOutputContains
import org.jetbrains.kotlin.gradle.testbase.assertOutputContainsExactlyTimes
import org.jetbrains.kotlin.gradle.testbase.assertOutputDoesNotContain
import org.jetbrains.kotlin.gradle.testbase.assertTasksExecuted
import org.jetbrains.kotlin.gradle.testbase.build
import org.jetbrains.kotlin.gradle.testbase.buildAndFail
import org.jetbrains.kotlin.gradle.testbase.findTasksByPattern
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.util.runProcess
import org.jetbrains.kotlin.gradle.testbase.include
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

@OsCondition(
    supportedOn = [OS.MAC],
    enabledOnCI = [OS.MAC],
)
@SwiftPMImportGradlePluginTests
@MustRunOnChangesInGradle
class DumpXcodeBuildArgsTests : KGPBaseTest() {

    @GradleTest
    fun `dump task - await worker can start before owner worker`(version: GradleVersion) {
        val testBuildOptions = defaultBuildOptions.copy(
            maxWorkers = 2,
        )

        project("empty", version, buildOptions = testBuildOptions) {
            withLockFileFixture {
                val sharedRepo = repoRef("SharedPackage").also { createRepo(it.name, listOf("1.0.0")) }
                val ownerProjectName = "owner"
                val joinerProjectName = "joiner"
                val serviceName = "xcodebuild-worker-start-gate"

                initSwiftPmProject(cacheDirFile) {}

                val ownerProject = project("empty", version, buildOptions = testBuildOptions) {
                    initSwiftPmProject(cacheDirFile) {
                        configureSwiftImportTestExecution(
                            serviceName,
                            SwiftImportTestExecutionKind.XCODEBUILD,
                            SwiftImportTestExecutionRole.OWNER,
                        )
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("sharedLock")
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(sharedRepo.name)),
                            )
                        }
                    }
                }

                val joinerProject = project("empty", version, buildOptions = testBuildOptions) {
                    initSwiftPmProject(cacheDirFile) {
                        configureSwiftImportTestExecution(
                            serviceName,
                            SwiftImportTestExecutionKind.XCODEBUILD,
                            SwiftImportTestExecutionRole.JOINER,
                        )
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("sharedLock")
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(sharedRepo.name)),
                            )
                        }
                    }
                }

                include(ownerProject, ownerProjectName)
                include(joinerProject, joinerProjectName)

                build(
                    ":$ownerProjectName:dumpXcodebuildArgsIphoneos",
                    ":$joinerProjectName:dumpXcodebuildArgsIphoneos",
                    buildOptions = testBuildOptions,
                ) {
                    assertOutputDoesNotContain(
                        "Await worker started before the owner worker start hook timed out."
                    )
                }
            }
        }
    }

    @GradleTest
    fun `smoke test - xcodebuild args are dumped into task output directory`(version: GradleVersion) {
        project("empty", version) {
            withLockFileFixture {
                val packageOne = projectPath.resolve("packageOne").also { it.createDirectories() }.toFile()
                runProcess(listOf("swift", "package", "init", "--type", "library"), packageOne)
                initSwiftPmProject(cacheDirFile) {
                    swiftPMDependencies {
                        localSwiftPackage(
                            directory = project.layout.projectDirectory.dir("packageOne"),
                            products = listOf("packageOne"),
                        )
                    }
                }
                build("dumpXcodebuildArgsIphoneos")

                val dumpDir = localDumpDir(sdk = "iphoneos")
                assertDumpDirectoryContainsXcodebuildArgsDump(dumpDir)
            }
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @GradleTest
    fun `same fingerprint across projects reuses one shared dump execution`(version: GradleVersion) {
        val fuzzProjectName = "fuzz"
        val buzzProjectName = "buzz"
        val repoName = "SharedPackage"

        project("empty", version) {
            withLockFileFixture {
                val sharedRepo = repoRef(repoName).also { createRepo(it.name, listOf("1.0.0")) }

                initSwiftPmProject(cacheDirFile) {}

                val fuzzProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(sharedRepo.name)),
                            )
                        }
                    }
                }
                val buzzProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(sharedRepo.name)),
                            )
                        }
                    }
                }

                include(fuzzProject, fuzzProjectName)
                include(buzzProject, buzzProjectName)

                build(
                    ":$fuzzProjectName:convertSyntheticImportProjectIntoDefFileIphoneos",
                    ":$buzzProjectName:convertSyntheticImportProjectIntoDefFileIphoneos",
                ) {
                    val dumpTasks = findTasksByPattern(Regex(":(${fuzzProjectName}|${buzzProjectName}):dumpXcodebuildArgsIphoneos"))

                    assertEquals(2, dumpTasks.size)
                    assertTasksExecuted(dumpTasks)
                    assertOutputContainsExactlyTimes("Starting process 'command 'xcodebuild''", 1)
                    assertSharedDumpDirsHaveSameFiles(
                        localIphoneosDumpDir(fuzzProjectName),
                        localIphoneosDumpDir(buzzProjectName),
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @GradleTest
    fun `same fingerprint across SDKs uses one root bucket with separate xcodebuild executions`(version: GradleVersion) {
        val appProjectName = "app"
        val repoName = "SharedPackage"

        project("empty", version) {
            withLockFileFixture {
                val sharedRepo = repoRef(repoName).also { createRepo(it.name, listOf("1.0.0")) }

                initSwiftPmProject(cacheDirFile) {}

                val appProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(sharedRepo.name)),
                            )
                        }
                    }
                }

                include(appProject, appProjectName)

                build(
                    ":$appProjectName:convertSyntheticImportProjectIntoDefFileIphoneos",
                    ":$appProjectName:convertSyntheticImportProjectIntoDefFileIphonesimulator",
                ) {
                    val dumpTasks = findTasksByPattern(
                        Regex(":$appProjectName:dumpXcodebuildArgs(Iphoneos|Iphonesimulator)")
                    )

                    assertEquals(2, dumpTasks.size)
                    assertTasksExecuted(dumpTasks)
                    assertOutputContainsExactlyTimes("Starting process 'command 'xcodebuild''", 2)

                    val iphoneosDumpLocation = localIphoneosDumpDir(appProjectName)
                    val iphonesimulatorDumpLocation = localIphonesimulatorDumpDir(appProjectName)
                    assertNotEquals(
                        iphoneosDumpLocation,
                        iphonesimulatorDumpLocation,
                        "Different SDKs should write separate clang/linker dump directories"
                    )
                    assertEquals(
                        sharedRootBucketDir(iphoneosDumpLocation),
                        sharedRootBucketDir(iphonesimulatorDumpLocation),
                        "Different SDKs for the same SwiftPM graph should share the same root-build bucket"
                    )
                    assertEquals(
                        parseSwiftPMIncrementalFingerprint(localXcodebuildFingerprintFile(appProjectName, "iphoneos")),
                        parseSwiftPMIncrementalFingerprint(localXcodebuildFingerprintFile(appProjectName, "iphonesimulator")),
                        "The xcodebuild execution fingerprint should be SDK-independent"
                    )
                    assertDumpDirectoryContainsXcodebuildArgsDump(iphoneosDumpLocation)
                    assertDumpDirectoryContainsXcodebuildArgsDump(iphonesimulatorDumpLocation)
                    assertLocalDerivedDataDirsExist(
                        localIphoneosDerivedDataDir(appProjectName),
                        localIphonesimulatorDerivedDataDir(appProjectName),
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @GradleTest
    fun `different identifiers with same declared dependencies execute separate xcodebuild dumps`(version: GradleVersion) {
        val fuzzProjectName = "fuzz"
        val buzzProjectName = "buzz"
        val repoName = "SharedPackage"

        project("empty", version) {
            withLockFileFixture {
                val sharedRepo = repoRef(repoName).also { createRepo(it.name, listOf("1.0.0")) }

                initSwiftPmProject(cacheDirFile) {}

                val fuzzProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("fuzzLock")
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(sharedRepo.name)),
                            )
                        }
                    }
                }
                val buzzProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("buzzLock")
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(sharedRepo.name)),
                            )
                        }
                    }
                }

                include(fuzzProject, fuzzProjectName)
                include(buzzProject, buzzProjectName)

                build(
                    ":$fuzzProjectName:dumpXcodebuildArgsIphoneos",
                    ":$buzzProjectName:dumpXcodebuildArgsIphoneos",
                ) {
                    val dumpTasks = findTasksByPattern(Regex(":(${fuzzProjectName}|${buzzProjectName}):dumpXcodebuildArgsIphoneos"))

                    assertEquals(2, dumpTasks.size, "Different identifiers should still keep one local dump task per project")
                    assertTasksExecuted(dumpTasks)
                    assertOutputContainsExactlyTimes("Starting process 'command 'xcodebuild''", 2)
                    assertDumpDirectoryContainsXcodebuildArgsDump(localIphoneosDumpDir(fuzzProjectName))
                    assertDumpDirectoryContainsXcodebuildArgsDump(localIphoneosDumpDir(buzzProjectName))

                    val fuzzFingerprintFile = localIphoneosDumpFingerprintFile(fuzzProjectName)
                    val buzzFingerprintFile = localIphoneosDumpFingerprintFile(buzzProjectName)
                    assertFileExists(fuzzFingerprintFile)
                    assertFileExists(buzzFingerprintFile)
                    assertNotEquals(
                        parseSwiftPMIncrementalFingerprint(fuzzFingerprintFile),
                        parseSwiftPMIncrementalFingerprint(buzzFingerprintFile),
                        "The xcodebuild execution hash should include lock identifiers"
                    )
                    assertNotEquals(
                        sharedRootBucketDir(localIphoneosDumpDir(fuzzProjectName)),
                        sharedRootBucketDir(localIphoneosDumpDir(buzzProjectName)),
                        "Different lock identifiers should use separate root-build buckets"
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @GradleTest
    fun `different selected products execute separate xcodebuild dumps`(version: GradleVersion) {
        val coreProjectName = "core"
        val logsProjectName = "logs"
        val repoName = "SharedPackage"
        val productA = "ProductA"
        val productB = "ProductB"

        project("empty", version) {
            withLockFileFixture {
                val sharedRepo = repoRef(repoName).also {
                    createSwiftPmGitRepoWithTags(
                        reposRoot = reposRoot,
                        packageName = it.name,
                        tags = listOf("1.0.0"),
                        fileByTag = mapOf(
                            "1.0.0" to mapOf(
                                "Package.swift" to """
                                    // swift-tools-version: 6.1
                                    import PackageDescription

                                    let package = Package(
                                        name: "$repoName",
                                        platforms: [.iOS(.v15)],
                                        products: [
                                            .library(name: "$productA", targets: ["$productA"]),
                                            .library(name: "$productB", targets: ["$productB"]),
                                        ],
                                        targets: [
                                            .target(name: "$productA"),
                                            .target(name: "$productB"),
                                        ]
                                    )
                                """.trimIndent(),
                                "Sources/$productA/$productA.swift" to
                                        "public struct $productA { public static let value = \"$productA\" }\n",
                                "Sources/$productB/$productB.swift" to
                                        "public struct $productB { public static let value = \"$productB\" }\n",
                            )
                        )
                    )
                }

                initSwiftPmProject(cacheDirFile) {}

                val coreProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("coreLock")
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(productA)),
                            )
                        }
                    }
                }
                val logsProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("logsLock")
                            swiftPackage(
                                url = url(sharedRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(productB)),
                            )
                        }
                    }
                }

                include(coreProject, coreProjectName)
                include(logsProject, logsProjectName)

                build(
                    ":$coreProjectName:dumpXcodebuildArgsIphoneos",
                    ":$logsProjectName:dumpXcodebuildArgsIphoneos",
                ) {
                    val dumpTasks = findTasksByPattern(Regex(":(${coreProjectName}|${logsProjectName}):dumpXcodebuildArgsIphoneos"))

                    assertEquals(2, dumpTasks.size)
                    assertTasksExecuted(dumpTasks)
                    assertOutputContainsExactlyTimes("Starting process 'command 'xcodebuild''", 2)

                    val coreFingerprintFile = localIphoneosDumpFingerprintFile(coreProjectName)
                    val logsFingerprintFile = localIphoneosDumpFingerprintFile(logsProjectName)
                    assertNotEquals(
                        parseSwiftPMIncrementalFingerprint(coreFingerprintFile),
                        parseSwiftPMIncrementalFingerprint(logsFingerprintFile),
                        "Different selected products should not share one xcodebuild dump"
                    )
                    assertNotEquals(
                        sharedRootBucketDir(localIphoneosDumpDir(coreProjectName)),
                        sharedRootBucketDir(localIphoneosDumpDir(logsProjectName)),
                        "Different xcodebuild execution hashes should use separate root-build buckets"
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    @GradleTest
    fun `different dependencies execute separate xcodebuild dumps`(version: GradleVersion) {
        val fuzzProjectName = "fuzz"
        val buzzProjectName = "buzz"
        val fuzzRepoName = "FuzzPackage"
        val buzzRepoName = "BuzzPackage"

        project("empty", version) {
            withLockFileFixture {
                val fuzzRepo = repoRef(fuzzRepoName).also { createRepo(it.name, listOf("1.0.0")) }
                val buzzRepo = repoRef(buzzRepoName).also { createRepo(it.name, listOf("1.0.0")) }

                initSwiftPmProject(cacheDirFile) {}

                val fuzzProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("fuzzLock")
                            swiftPackage(
                                url = url(fuzzRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(fuzzRepo.name)),
                            )
                        }
                    }
                }
                val buzzProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            packageResolvedSynchronization = PackageResolvedSynchronization.Identifier("buzzLock")
                            swiftPackage(
                                url = url(buzzRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(buzzRepo.name)),
                            )
                        }
                    }
                }

                include(fuzzProject, fuzzProjectName)
                include(buzzProject, buzzProjectName)

                build(
                    ":$fuzzProjectName:dumpXcodebuildArgsIphoneos",
                    ":$buzzProjectName:dumpXcodebuildArgsIphoneos",
                ) {
                    val dumpTasks = findTasksByPattern(Regex(":(${fuzzProjectName}|${buzzProjectName}):dumpXcodebuildArgsIphoneos"))

                    assertEquals(2, dumpTasks.size, "Different dependency graphs should still keep one local dump task per project")
                    assertTasksExecuted(dumpTasks)
                    assertOutputContainsExactlyTimes("Starting process 'command 'xcodebuild''", 2)
                    assertDumpDirectoryContainsXcodebuildArgsDump(localIphoneosDumpDir(fuzzProjectName))
                    assertDumpDirectoryContainsXcodebuildArgsDump(localIphoneosDumpDir(buzzProjectName))
                }
            }
        }
    }

    @GradleTestVersions(
        // KT-90453: This regression was caused primarily by a Swift Build bug - https://github.com/swiftlang/swift-package-manager/issues/10429
        minVersion = TestVersions.Gradle.MAX_SUPPORTED
    )
    @GradleTest
    fun `KT-88106 - Firebase dump task does not fail when version key changes from exact to from`(version: GradleVersion) {
        val useNewerFirebaseVersion = "useNewerFirebaseVersion"

        project("empty", version) {
            withLockFileFixture {
                initSwiftPmProject(
                    cacheDirFile,
                    nativeTargets = {
                        listOf(
                            macosArm64()
                        )
                    }) {
                    swiftPMDependencies {
                        swiftPackage(
                            url = url("https://github.com/firebase/firebase-ios-sdk.git"),
                            version = exact(if (project.hasProperty(useNewerFirebaseVersion)) "12.17.0" else "12.9.0"),
                            products = listOf(product("FirebaseFirestore")),
                        )
                    }
                }

                build("dumpXcodebuildArgsMacosx")

                build("dumpXcodebuildArgsMacosx", "-P$useNewerFirebaseVersion=true")
            }
        }
    }

    @GradleTest
    fun `KT-88104 - dump task does not fail after root build directory is removed`(version: GradleVersion) {
        val libraryProjectName = "lib1"

        project("empty", version) {
            withLockFileFixture {
                val packageRepo = repoRef("TestPackage").also { createRepo(it.name, listOf("1.0.0")) }

                initSwiftPmProject(cacheDirFile) {}

                val libraryProject = project("empty", version) {
                    initSwiftPmProject(cacheDirFile) {
                        swiftPMDependencies {
                            swiftPackage(
                                url = url(packageRepo.url),
                                version = exact("1.0.0"),
                                products = listOf(product(packageRepo.name)),
                            )
                        }
                    }
                }
                include(libraryProject, libraryProjectName)

                val dumpTask = ":$libraryProjectName:dumpXcodebuildArgsIphoneos"
                build(dumpTask)

                projectPath.resolve("build").deleteRecursively()

                build(dumpTask)
            }
        }
    }

    @DisplayName("KT-89285 - a successful xcodebuild run is quiet by default and verbose with --info")
    @GradleTest
    fun `KT-89285 - successful xcodebuild output is hidden by default and shown with --info`(version: GradleVersion) {
        project("empty", version) {
            withLockFileFixture {
                val packageOne = projectPath.resolve("packageOne").also { it.createDirectories() }.toFile()
                runProcess(listOf("swift", "package", "init", "--type", "library"), packageOne)
                initSwiftPmProject(cacheDirFile) {
                    swiftPMDependencies {
                        localSwiftPackage(
                            directory = project.layout.projectDirectory.dir("packageOne"),
                            products = listOf("packageOne"),
                        )
                    }
                }

                // The default log level is INFO (see DEFAULT_LOG_LEVEL in BuildOptions.kt), so disable it.
                build(
                    "dumpXcodebuildArgsIphoneos",
                    buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.LIFECYCLE),
                ) {
                    // This is successful xcodebuild print, not Gradle
                    assertOutputDoesNotContain("BUILD SUCCEEDED")
                }

                projectPath.resolve("build").deleteRecursively()

                // The default log level is INFO (see DEFAULT_LOG_LEVEL in BuildOptions.kt), so keep it.
                build(
                    "dumpXcodebuildArgsIphoneos",
                ) {
                    // This is successful xcodebuild print, not Gradle
                    assertOutputContains("BUILD SUCCEEDED")
                }
            }
        }
    }

    @DisplayName("KT-89285 - a failing xcodebuild run stays diagnosable even at the default log level")
    @GradleTest
    fun `KT-89285 - failing xcodebuild output surfaces without --info`(version: GradleVersion) {
        project("empty", version) {
            val cacheDirFile = projectPath.resolve("customXcodePackageCache").toFile()
            val localPackageDir = projectPath.resolve("localBrokenPackage")
            val packageName = "BrokenPackage"

            createLocalSwiftPackage(localPackageDir, packageName)
            localPackageDir.resolve("Sources/$packageName/$packageName.swift").writeText(
                """
                    import Foundation

                    @objc public class BrokenClass: NSObject {
                        @objc public func broken() -> String {
                            return thisDoesNotExist()
                        }
                    }
                """.trimIndent()
            )

            initSwiftPmProject(
                cacheDirFile,
                nativeTargets = { listOf(iosArm64()) },
            ) {
                swiftPMDependencies {
                    localSwiftPackage(
                        directory = project.layout.projectDirectory.dir("localBrokenPackage"),
                        products = listOf(packageName),
                    )
                }
            }

            // The default log level is INFO (see DEFAULT_LOG_LEVEL in BuildOptions.kt), so disable it.
            buildAndFail(
                "dumpXcodebuildArgsIphoneos",
                buildOptions = defaultBuildOptions.copy(logLevel = LogLevel.LIFECYCLE),
            ) {
                assertOutputContains("thisDoesNotExist")
            }
        }
    }
}
