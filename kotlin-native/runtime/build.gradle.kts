/*
 * Copyright 2010-2020 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */
import org.jetbrains.kotlin.PlatformInfo
import org.jetbrains.kotlin.bitcode.CompileToBitcodeExtension
import org.jetbrains.kotlin.cacheFlavor
import org.jetbrains.kotlin.cpp.CppUsage
import org.jetbrains.kotlin.dependencies.NativeDependenciesExtension
import org.jetbrains.kotlin.gradle.plugin.konan.tasks.KonanCacheTask
import org.jetbrains.kotlin.gradle.plugin.konan.tasks.KonanCompileTask
import org.jetbrains.kotlin.konan.target.*
import org.jetbrains.kotlin.library.KOTLIN_NATIVE_STDLIB_NAME
import org.jetbrains.kotlin.nativeDistribution.nativeDistribution
import org.jetbrains.kotlin.nativeDistribution.registerNativeBootstrapDistribution
import org.jetbrains.kotlin.platformManager
import org.jetbrains.kotlin.konan.target.Architecture as TargetArchitecture

plugins {
    id("common-configuration")
    id("com.autonomousapps.dependency-analysis")
    id("base")
    id("compile-to-bitcode")
}

val breakpad = configurations.dependencyScope("breakpad")
val breakpadClasspath = configurations.resolvable("breakpadClasspath") {
    extendsFrom(breakpad.get())
}
val googletest = configurations.dependencyScope("googletest")
val googletestClasspath = configurations.resolvable("googletestClasspath") {
    extendsFrom(googletest.get())
}
dependencies {
    breakpad("google:breakpad:2024.02.16@zip")
    // GTest 1.10.0 doesn't properly register skipped tests in an XML-report.
    // Therefore we use a fixed commit form the master branch where this problem is already fixed.
    // https://github.com/google/googletest/commit/07f4869221012b16b7f9ee685d94856e1fc9f361
    googletest("google:googletest:07f4869221012b16b7f9ee685d94856e1fc9f361@zip")
}

if (HostManager.host == KonanTarget.MACOS_ARM64) {
    project.jvmToolchains {
        jdkVersion = JdkMajorVersion.JDK_17_0
    }
}

val breakpadLocationNoDependency = layout.buildDirectory.dir("breakpad")

val unpackBreakpad = tasks.register<Sync>("unpackBreakpad") {
    from(breakpadClasspath.map { zipTree(it.singleFile) })
    eachFile {
        relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray())
    }
    includeEmptyDirs = false
    into(breakpadLocationNoDependency)
}

val breakpadSources = configurations.create("breakpadSources") {
    isCanBeConsumed = true
    isCanBeResolved = false
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named("sources-directory"))
        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
    }
}

artifacts {
    add(breakpadSources.name, unpackBreakpad)
}

val googletestLocationNoDependency = layout.buildDirectory.dir("googletest")

val unpackGoogletest = tasks.register<Sync>("unpackGoogletest") {
    from(googletestClasspath.map { zipTree(it.singleFile) })
    eachFile {
        relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray())
    }
    includeEmptyDirs = false
    into(googletestLocationNoDependency)
}

val targetList = enabledTargets(extensions.getByType<PlatformManager>())

// NOTE: the list of modules is duplicated in `RuntimeModule.kt`
bitcode {
    // Cannot use output of `unpackGoogletest` to support Gradle Configuration Cache working before `unpackGoogletest`
    // actually had a chance to run.
    googleTestHeadersNoDependency.from(
            googletestLocationNoDependency.map { it.dir("googletest/include") },
            googletestLocationNoDependency.map { it.dir("googlemock/include") }
    )
    googleTestHeadersDependency.set(unpackGoogletest.name)

    allTargets {
        val fixBrokenMacroExpansionInXcode15_3: List<String> = when (target) {
            KonanTarget.MACOS_ARM64, KonanTarget.MACOS_X64 -> hashMapOf(
                "TARGET_OS_OSX" to "1",
            )
            KonanTarget.IOS_ARM64 -> hashMapOf(
                "TARGET_OS_EMBEDDED" to "1",
                "TARGET_OS_IPHONE" to "1",
                "TARGET_OS_IOS" to "1",
            )
            KonanTarget.TVOS_ARM64 -> hashMapOf(
                "TARGET_OS_EMBEDDED" to "1",
                "TARGET_OS_IPHONE" to "1",
                "TARGET_OS_TV" to "1",
            )
            KonanTarget.WATCHOS_ARM64, KonanTarget.WATCHOS_DEVICE_ARM64 -> hashMapOf(
                "TARGET_OS_EMBEDDED" to "1",
                "TARGET_OS_IPHONE" to "1",
                "TARGET_OS_WATCH" to "1",
            )
            else -> emptyMap()
            }.map { "-D${it.key}=${it.value}" }

        // todo: remove me when KT-87902 is done
        val ignoreUnknownSdkAttributesInXcode27: List<String> =
                if (target.family.isAppleFamily) listOf("-Wno-unknown-attributes") else emptyList()

        val clangArgsSpecificForKonanSources: List<String> = run {
            val konanOptions = listOfNotNull(
                    target.architecture.name.takeIf { target != KonanTarget.WATCHOS_ARM64 },
                    "ARM32".takeIf { target == KonanTarget.WATCHOS_ARM64 },
                    target.family.name.takeIf { target.family != Family.MINGW },
                    "WINDOWS".takeIf { target.family == Family.MINGW },
                    "MACOSX".takeIf { target.family == Family.OSX },
                    "APPLE".takeIf { target.family.isAppleFamily },

                    "NO_64BIT_ATOMIC".takeUnless { target.supports64BitAtomics() },
                    "NO_UNALIGNED_ACCESS".takeUnless { target.supportsUnalignedAccess() },
                    "FORBID_BUILTIN_MUL_OVERFLOW".takeUnless { target.supports64BitMulOverflow() },

                    "OBJC_INTEROP".takeIf { target.supportsObjcInterop() },
                    "HAS_FOUNDATION_FRAMEWORK".takeIf { target.hasFoundationFramework() },
                    "HAS_UIKIT_FRAMEWORK".takeIf { target.hasUIKitFramework() },
                    "REPORT_BACKTRACE_TO_IOS_CRASH_LOG".takeIf { target.supportsIosCrashLog() },
                    "SUPPORTS_GRAND_CENTRAL_DISPATCH".takeIf { target.supportsGrandCentralDispatch },
                    "SUPPORTS_SIGNPOSTS".takeIf { target.supportsSignposts },
            ).map { "KONAN_$it=1" }
            val otherOptions = listOfNotNull(
                    "USE_ELF_SYMBOLS=1".takeIf { target.binaryFormat() == BinaryFormat.ELF },
                    "ELFSIZE=${target.pointerBits()}".takeIf { target.binaryFormat() == BinaryFormat.ELF },
                    "MACHSIZE=${target.pointerBits()}".takeIf { target.binaryFormat() == BinaryFormat.MACH_O },
                    "__ANDROID__".takeIf { target.family == Family.ANDROID },
                    "USE_PE_COFF_SYMBOLS=1".takeIf { target.binaryFormat() == BinaryFormat.PE_COFF },
                    "UNICODE".takeIf { target.family == Family.MINGW },
                    "USE_WINAPI_UNWIND=1".takeIf { target.supportsWinAPIUnwind() },
                    "USE_GCC_UNWIND=1".takeIf { target.supportsGccUnwind() }
            )
            (konanOptions + otherOptions).map { "-D$it" } + fixBrokenMacroExpansionInXcode15_3 + ignoreUnknownSdkAttributesInXcode27
        }

        defaultCompilerArgs.addAll(listOfNotNull(
                "-gdwarf-2".takeIf { kotlinBuildProperties.isNativeRuntimeDebugInfoEnabled },
                "-std=c++17",
                "-Werror",
                "-O2",
                "-fno-aligned-allocation", // TODO: Remove when all targets support aligned allocation in C++ runtime.
                "-Wall",
                "-Wextra",
                "-Wno-unused-parameter",  // False positives with polymorphic functions.
        ) + clangArgsSpecificForKonanSources)

        val supportsSmokeAndMirrors = Spec<KonanTarget> { it.family.isAppleFamily && it.pointerBits() == 64 }
        val smokeAndMirrorsModules = listOf("smokeAndMirrorsCommon", "smokeAndMirrorsManglingCore", "smokeAndMirrorsCore")
                .takeIf { supportsSmokeAndMirrors.isSatisfiedBy(target) }
                .orEmpty()

        module("runtime") {
            srcRoot.set(layout.projectDirectory.dir("src/main"))
            headersDirs.from("src/utfcpp/cpp")
            headersDirs.from("src/smokeAndMirrors/Sources/RDSMCore/include", "src/smokeAndMirrors/Sources/RDSMCommon/include")
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        testsGroup("runtime_test") {
            testedModules.addAll("runtime")
            testSupportModules.addAll("noop_externalCallsChecker", "custom_alloc", "noop_gc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        // Headers from here get reused by Swift Export, so this module should not depend on anything in the runtime
        module("objcExport") {
            // There must not be any implementation files, only headers.
            sourceSets {}
        }

        module("utfcpp") {
            // Header-only library
            sourceSets {}
        }

        module("breakpad") {
            srcRoot.fileProvider(unpackBreakpad.map { it.destinationDir })
            val sources = listOf(
                    "client/mac/crash_generation/crash_generation_client.cc",
                    "client/mac/handler/breakpad_nlist_64.cc",
                    "client/mac/handler/dynamic_images.cc",
                    "client/mac/handler/exception_handler.cc",
                    "client/mac/handler/minidump_generator.cc",
                    "client/mac/handler/protected_memory_allocator.cc",
                    "client/minidump_file_writer.cc",
                    "common/mac/MachIPC.mm",
                    "common/mac/arch_utilities.cc",
                    "common/mac/file_id.cc",
                    "common/mac/macho_id.cc",
                    "common/mac/macho_utilities.cc",
                    "common/mac/macho_walker.cc",
                    "common/mac/string_utilities.cc",
                    "common/mac/bootstrap_compat.cc",
                    "common/convert_UTF.cc",
                    "common/md5.cc",
                    "common/string_conversion.cc",
            )
            sourceSets {
                main {
                    inputFiles.from(srcRoot.dir("src"))
                    inputFiles.setIncludes(sources)
                    headersDirs.setFrom(project.layout.projectDirectory.dir("src/breakpad/cpp"))
                }
            }
            // Make sure breakpad sources are downloaded when building the corresponding compilation database entry
            dependencies.add(unpackBreakpad)
            compilerArgs.set(listOf(
                    "-std=c++17",
                    "-DHAVE_MACH_O_NLIST_H",
                    "-DHAVE_CONFIG_H",
            ))

            onlyIf { it.family == Family.OSX }
        }

        module("libbacktrace") {
            val elfSize = when (target.architecture) {
                TargetArchitecture.X64, TargetArchitecture.ARM64 -> 64
                TargetArchitecture.X86, TargetArchitecture.ARM32 -> 32
            }
            val useMachO = target.family.isAppleFamily
            val useElf = target.family in listOf(Family.LINUX, Family.ANDROID)

            sourceSets {
                main {
                    inputFiles.from(srcRoot.dir("c"))
                    inputFiles.include(listOfNotNull(
                            "atomic.c",
                            "backtrace.c",
                            "dwarf.c",
                            "elf.c".takeIf { useElf },
                            "fileline.c",
                            "macho.c".takeIf { useMachO },
                            "mmap.c",
                            "mmapio.c",
                            "posix.c",
                            "print.c",
                            "simple.c",
                            "sort.c",
                            "state.c"
                    ))
                    headersDirs.setFrom(srcRoot.dir("c/include"))
                }
            }

            compiler.set("clang")
            compilerArgs.set(listOfNotNull(
                    "-std=gnu11",
                    "-funwind-tables",
                    "-Werror",
                    "-W",
                    "-Wall",
                    "-Wwrite-strings",
                    "-Wstrict-prototypes",
                    "-Wmissing-prototypes",
                    "-Wold-style-definition",
                    "-Wmissing-format-attribute",
                    "-Wcast-qual",
                    "-O2",
                    "-DBACKTRACE_ELF_SIZE=$elfSize".takeIf { useElf },
                    "-Wno-atomic-alignment"
            ))

            onlyIf { it.supportsLibBacktrace() }
        }

        val smokeAndMirrorsSources = layout.projectDirectory.dir("src/smokeAndMirrors/Sources")
        val smokeAndMirrorsArgs = listOfNotNull(
                "-gdwarf-2".takeIf { kotlinBuildProperties.isNativeRuntimeDebugInfoEnabled },
                "-O2",
                "-DNDEBUG",
                // Only the runtime calls the library, from inside the same binary, so none of its symbols needs to be
                // exported, including those the vendored demangler marks `used`.
                "-fvisibility=hidden",
        ) + fixBrokenMacroExpansionInXcode15_3 + ignoreUnknownSdkAttributesInXcode27

        module("smokeAndMirrorsCommon") {
            srcRoot.set(smokeAndMirrorsSources.dir("RDSMCommon"))
            headersDirs.setFrom(srcRoot.dir("include"))
            sourceSets {
                main {
                    inputFiles.from(srcRoot)
                    inputFiles.setIncludes(listOf("*.c"))
                }
            }
            compiler.set("clang")
            compilerArgs.set(smokeAndMirrorsArgs)
            onlyIf(supportsSmokeAndMirrors)
        }

        module("smokeAndMirrorsManglingCore") {
            srcRoot.set(smokeAndMirrorsSources.dir("RDSMManglingCore"))
            headersDirs.setFrom(
                    srcRoot.dir("include"),
                    srcRoot.dir("vendored/include"),
                    srcRoot.dir("vendored/stdlib/include"),
                    srcRoot.dir("vendored/stdlib/public/SwiftShims"),
                    smokeAndMirrorsSources.dir("RDSMCommon/include"),
            )
            sourceSets {
                main {
                    inputFiles.from(srcRoot)
                    // Each file in compile/ includes one vendored source; the vendored tree is never compiled directly.
                    inputFiles.setIncludes(listOf("*.cpp", "compile/*.cpp"))
                }
            }
            compilerArgs.set(listOf(
                    "-std=gnu++17",
                    "-DSWIFT_INLINE_NAMESPACE=__rdsm_demangling",
                    "-DSWIFT_SUPPORT_OLD_MANGLING=1",
                    "-DSWIFT_STDLIB_HAS_TYPE_PRINTING=1",
            ) + smokeAndMirrorsArgs)
            onlyIf(supportsSmokeAndMirrors)
        }

        module("smokeAndMirrorsCore") {
            srcRoot.set(smokeAndMirrorsSources.dir("RDSMCore"))
            headersDirs.setFrom(
                    srcRoot.dir("include"),
                    smokeAndMirrorsSources.dir("ABI/include"),
                    smokeAndMirrorsSources.dir("RDSMCommon/include"),
                    smokeAndMirrorsSources.dir("RDSMManglingCore/include"),
            )
            sourceSets {
                main {
                    inputFiles.from(srcRoot)
                    inputFiles.setIncludes(listOf("**/*.cpp"))
                }
            }
            compilerArgs.set(listOf(
                    "-std=gnu++17",
                    // The <ptrauth.h> of our clang, unlike Apple clang's, leaves this undefined without pointer
                    // authentication, which no Kotlin/Native target uses.
                    "-D__ptrauth_objc_method_list_pointer=",
            ) + smokeAndMirrorsArgs)
            onlyIf(supportsSmokeAndMirrors)
        }

        module("compiler_interface") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("launcher") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("debug") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("custom_alloc") {
            srcRoot.set(layout.projectDirectory.dir("src/alloc/custom"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
                testFixtures {}
            }
        }

        testsGroup("custom_alloc_test") {
            testedModules.addAll("custom_alloc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "noop_gc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        module("legacy_alloc") {
            srcRoot.set(layout.projectDirectory.dir("src/alloc/legacy"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
                testFixtures {}
            }
        }

        testsGroup("legacy_alloc_test") {
            testedModules.addAll("legacy_alloc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "noop_gc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        module("exceptionsSupport") {
            srcRoot.set(layout.projectDirectory.dir("src/exceptions_support"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("source_info_core_symbolication") {
            srcRoot.set(layout.projectDirectory.dir("src/source_info/core_symbolication"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }

            onlyIf { it.supportsCoreSymbolication() }
        }

        module("source_info_libbacktrace") {
            srcRoot.set(layout.projectDirectory.dir("src/source_info/libbacktrace"))
            headersDirs.from(files("src/main/cpp", "src/libbacktrace/c/include"))
            sourceSets {
                main {}
            }

            onlyIf { it.supportsLibBacktrace() }
        }

        module("objc") {
            headersDirs.from(files("src/objcExport/cpp", "src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("googletest") {
            srcRoot.fileProvider(unpackGoogletest.map { it.destinationDir.resolve("googletest") })
            sourceSets {
                testFixtures {
                    inputFiles.from(srcRoot.dir("src"))
                    // That's how googletest/CMakeLists.txt builds gtest library.
                    inputFiles.include("gtest-all.cc")
                    // Cannot use output of `unpackGoogletest` to support Gradle Configuration Cache working before `unpackGoogletest`
                    // actually had a chance to run.
                    headersDirs.setFrom(
                            googletestLocationNoDependency.map { it.dir("googletest") },
                            googletestLocationNoDependency.map { it.dir("googletest/include") },
                    )
                    // `inputFiles` above is a `ConfigurableFileTree`. It gets resolved into a `FileCollection` during configuration phase
                    // in order to become an input for the `ClangFrontend` task. At configuration phase the result of `unpackGoogletest` is
                    // not yet available. Therefore, `inputFiles` expands into an empty list. To make it work correctly, we have to manually
                    // override the sources for the `ClangFrontend` task  here.
                    compileTask.configure {
                        inputFiles.setFrom(srcRoot.dir("src/gtest-all.cc"))
                    }
                }
            }
            compilerArgs.set(listOf("-std=c++17", "-O2"))
            // Make sure googletest sources are downloaded when building the corresponding compilation database entry
            dependencies.add(unpackGoogletest)
        }

        module("googlemock") {
            srcRoot.fileProvider(unpackGoogletest.map { it.destinationDir.resolve("googlemock") })
            sourceSets {
                testFixtures {
                    inputFiles.from(srcRoot.dir("src"))
                    // That's how googlemock/CMakeLists.txt builds gtest library.
                    inputFiles.include("gmock-all.cc")
                    // Cannot use output of `unpackGoogletest` to support Gradle Configuration Cache working before `unpackGoogletest`
                    // actually had a chance to run.
                    headersDirs.setFrom(
                            googletestLocationNoDependency.map { it.dir("googlemock") },
                            googletestLocationNoDependency.map { it.dir("googlemock/include") },
                            googletestLocationNoDependency.map { it.dir("googletest/include") },
                    )
                    // `inputFiles` above is a `ConfigurableFileTree`. It gets resolved into a `FileCollection` during configuration phase
                    // in order to become an input for the `ClangFrontend` task. At configuration phase the result of `unpackGoogletest` is
                    // not yet available. Therefore, `inputFiles` expands into an empty list. To make it work correctly, we have to manually
                    // override the sources for the `ClangFrontend` task  here.
                    compileTask.configure {
                        inputFiles.setFrom(srcRoot.dir("src/gmock-all.cc"))
                    }
                }
            }
            compilerArgs.set(listOf("-std=c++17", "-O2"))
            // Make sure googletest sources are downloaded when building the corresponding compilation database entry
            dependencies.add(unpackGoogletest)
        }

        module("test_support") {
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                testFixtures {
                    inputFiles.include("**/*.cpp", "**/*.mm")
                }
            }
        }

        module("noop_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/noop"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
            }
        }

        module("same_thread_ms_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/stms"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        testsGroup("stms_gc_test") {
            testedModules.addAll("same_thread_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "legacy_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        testsGroup("stms_gc_custom_test") {
            testedModules.addAll("same_thread_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        module("pmcs_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/pmcs"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        testsGroup("pmcs_gc_test") {
            testedModules.addAll("pmcs_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "legacy_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        testsGroup("pmcs_gc_custom_test") {
            testedModules.addAll("pmcs_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        module("concurrent_ms_gc") {
            srcRoot.set(layout.projectDirectory.dir("src/gc/cms"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                testFixtures {}
                test {}
            }
        }

        testsGroup("cms_gc_test") {
            testedModules.addAll("concurrent_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "legacy_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        testsGroup("cms_gc_custom_test") {
            testedModules.addAll("concurrent_ms_gc")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "manual_gcScheduler", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        module("manual_gcScheduler") {
            srcRoot.set(layout.projectDirectory.dir("src/gcScheduler/manual"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
            }
        }

        module("adaptive_gcScheduler") {
            srcRoot.set(layout.projectDirectory.dir("src/gcScheduler/adaptive"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
            }
        }

        testsGroup("adaptive_gcScheduler_test") {
            testedModules.addAll("adaptive_gcScheduler")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "noop_gc", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        module("aggressive_gcScheduler") {
            srcRoot.set(layout.projectDirectory.dir("src/gcScheduler/aggressive"))
            headersDirs.from(files("src/main/cpp"))
            sourceSets {
                main {}
                test {}
            }
        }

        testsGroup("aggressive_gcScheduler_test") {
            testedModules.addAll("aggressive_gcScheduler")
            testSupportModules.addAll("runtime", "noop_externalCallsChecker", "custom_alloc", "noop_gc", "objc", "noop_crashHandler")
            testSupportModules.addAll(smokeAndMirrorsModules)
        }

        module("impl_externalCallsChecker") {
            srcRoot.set(layout.projectDirectory.dir("src/externalCallsChecker/impl"))
            headersDirs.from("src/main/cpp")
            sourceSets {
                main {}
            }
        }

        module("noop_externalCallsChecker") {
            srcRoot.set(layout.projectDirectory.dir("src/externalCallsChecker/noop"))
            headersDirs.from("src/main/cpp")
            sourceSets {
                main {}
            }
        }

        module("impl_crashHandler") {
            srcRoot.set(layout.projectDirectory.dir("src/crashHandler/impl"))
            // Cannot use output of `unpackBreakpad` to support Gradle Configuration Cache working before `unpackBreakpad`
            // actually had a chance to run.
            headersDirs.from("src/main/cpp", "src/breakpad/cpp", breakpadLocationNoDependency.get().dir("src"))
            sourceSets {
                main {
                    // This task depends on breakpad headers being present.
                    compileTask.configure {
                        dependsOn(unpackBreakpad)
                    }
                }
            }
            onlyIf { it.family == Family.OSX }
        }

        module("noop_crashHandler") {
            srcRoot.set(layout.projectDirectory.dir("src/crashHandler/noop"))
            headersDirs.from("src/main/cpp")
            sourceSets {
                main {}
            }
        }

        module("xctest_launcher") {
            headersDirs.from(files("src/main/cpp"))

            sourceSets {
                main {}
            }
            onlyIf { it.family.isAppleFamily }
        }
    }
}

val objcExportApi = configurations.create("objcExportApi") {
    isCanBeConsumed = true
    isCanBeResolved = false
    attributes {
        attribute(CppUsage.USAGE_ATTRIBUTE, objects.named(CppUsage.API))
        attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, ArtifactTypeDefinition.DIRECTORY_TYPE)
    }
}

artifacts {
    // This should be a "public headers" directory and this configuration with artifacts should be defined by
    // CompileToBitcodePlugin itself.
    add(objcExportApi.name, layout.projectDirectory.dir("src/objcExport/cpp"))
}

val runtimeBitcode = configurations.create("runtimeBitcode") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(CppUsage.USAGE_ATTRIBUTE, objects.named(CppUsage.LLVM_BITCODE))
    }
}

dependencies {
    runtimeBitcode(project(":kotlin-native:runtime"))
}

targetList.forEach { target ->
    // TODO: replace with a more convenient user-facing task that can build for a specific target.
    //       like compileToBitcode with optional argument --target.
    tasks.register("${target}Runtime") {
        description = "Build all main runtime modules for $target"
        group = CompileToBitcodeExtension.BUILD_TASK_GROUP
        val dependencies = runtimeBitcode.incoming.artifactView {
            attributes {
                attribute(TargetWithSanitizer.TARGET_ATTRIBUTE, target.withSanitizer())
            }
        }.files
        dependsOn(dependencies)
    }
}

val hostRuntime = tasks.register("hostRuntime") {
    description = "Build all main runtime modules for host"
    group = CompileToBitcodeExtension.BUILD_TASK_GROUP
    dependsOn("${PlatformInfo.hostName}Runtime")
}

val hostRuntimeTests = tasks.register("hostRuntimeTests") {
    description = "Runs all runtime tests for host"
    group = CompileToBitcodeExtension.VERIFICATION_TASK_GROUP
    dependsOn("${PlatformInfo.hostName}RuntimeTests")
}

tasks.named("assemble") {
    dependsOn(targetList.map { "${it}Runtime" })
}

val hostAssemble = tasks.register("hostAssemble") {
    dependsOn("${PlatformInfo.hostName}Runtime")
}

tasks.named("clean", Delete::class) {
    this.delete(layout.buildDirectory)

    // Make sure `clean` always run, when requested.
    this.outputs.upToDateWhen { false }
}

// region: Stdlib

val nativeBootstrapDistribution = registerNativeBootstrapDistribution()

val stdlibBuildTask = tasks.register("stdlibBuildTask", KonanCompileTask::class) {
    group = BasePlugin.BUILD_GROUP
    description = "Build the Kotlin/Native standard library"

    this.compilerDistributionRoot.set(nativeBootstrapDistribution.map { it.root })

    this.outputDirectory.set(
            layout.buildDirectory.dir("stdlib/${HostManager.hostName}/stdlib")
    )

    this.extraOpts.addAll(listOfNotNull(
            "-no-default-libs",
            "-nostdlib",
            "-Werror".takeIf { !kotlinBuildProperties.disableWerror },
            "-Xallow-kotlin-package",
            "-Xexplicit-api=strict",
            "-Xexpect-actual-classes",
            *dogfoodedExperimentalFeatures.toTypedArray(),
            redundantCliArgWarningSuppression,
            "-module-name", KOTLIN_NATIVE_STDLIB_NAME,
            "-opt-in=kotlin.RequiresOptIn",
            "-opt-in=kotlin.contracts.ExperimentalContracts",
            "-opt-in=kotlin.ExperimentalMultiplatform",
            "-opt-in=kotlin.native.internal.InternalForKotlinNative",
            "-Xdont-warn-on-error-suppression",
            "-Xstdlib-compilation",
            "-Xklib-relative-path-base=${rootDir.canonicalPath}",

            // See libraries/stdlib/build.gradle.kts:
            "-Xreturn-value-checker=full",
            "-Xcompanion-blocks",

            "-Xfragment-refines=nativeMain:nativeWasm,nativeMain:nativeWasmWasi,nativeMain:common,nativeWasmWasi:nativeWasm,nativeWasm:common,nativeWasm:commonNonJvm,commonNonJvm:common",
            "-Xmanifest-native-targets=${platformManager.targetValues.filterNot { it.name in removedTargetNames }.joinToString(separator = ",") { it.visibleName }}",
    ))

    val common = sourceSets.create("common") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("common/src/kotlin"))
        srcDir(project(":kotlin-stdlib").projectDir.resolve("common/src/generated"))
        srcDir(project(":kotlin-stdlib").projectDir.resolve("unsigned/src"))
        srcDir(project.files(project(":kotlin-stdlib").projectDir.resolve("src")).builtBy(":prepare:build.version:writeStdlibVersion"))
        srcDir(project(":kotlin-test").projectDir.resolve("annotations-common/src/main/kotlin"))
        srcDir(project(":kotlin-test").projectDir.resolve("common/src/main/kotlin"))
    }

    val commonNonJvm = sourceSets.create("commonNonJvm") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("common-non-jvm/src"))
    }

    val nativeWasm = sourceSets.create("nativeWasm") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("native-wasm/src/"))
    }

    val nativeWasmWasi = sourceSets.create("nativeWasmWasi") {
        srcDir(project(":kotlin-stdlib").projectDir.resolve("native-wasm/wasi/"))
    }

    val nativeMain = sourceSets.create("nativeMain") {
        srcDir(project(":kotlin-native:Interop:Runtime").projectDir.resolve("src/main/kotlin"))
        srcDir(project(":kotlin-native:Interop:Runtime").projectDir.resolve("src/native/kotlin"))
        srcDir(project.file("src/main/kotlin"))
    }
}

val nativeStdlib = tasks.register("nativeStdlib", Sync::class) {
    from(stdlibBuildTask)
    into(project.layout.buildDirectory.dir("nativeStdlib"))
}
val nativeStdlibConf = configurations.consumable("nativeStdlib")
artifacts {
    add(nativeStdlibConf.name, nativeStdlib)
}

val cacheableTargetNames = platformManager.hostPlatform.cacheableTargets

cacheableTargetNames.forEach { targetName ->
    for (withOptimizations in listOf(false, true)) {
        val optSuffix = if (withOptimizations) "Opt" else ""
        tasks.register("${targetName}StdlibCache${optSuffix}", KonanCacheTask::class.java) {
            val dist = nativeDistribution

            // Requires Native distribution with stdlib klib and runtime modules for `targetName`.
            this.compilerDistributionRoot.set(dist.map { it.root })
            dependsOn(":kotlin-native:distCompiler")
            dependsOn(":kotlin-native:${targetName}CrossDistRuntime")
            inputs.dir(dist.map { it.runtime(targetName) }) // manually depend on runtime modules (stdlib cache links these modules in)

            this.klib.fileProvider(nativeStdlib.map { it.destinationDir })
            this.target.set(targetName)
            this.withOptimizations.set(withOptimizations)
            this.makePerFileCache.set(!withOptimizations)
            // This path is used in `:kotlin-native:${targetName}StdlibCache`
            val cacheFlavor = cacheFlavor(targetName, withOptimizations)
            this.cacheDirectory.set(layout.buildDirectory.dir("cache/$targetName/$cacheFlavor"))
            this.cacheName.set(KOTLIN_NATIVE_STDLIB_NAME)
            this.useLlvmLibtoolDarwin.set(true)
            dependsOn(
                    project.extensions.getByType<NativeDependenciesExtension>()
                            .targetDependency(platformManager.targetByName(targetName)))
        }
    }
}

// endregion
