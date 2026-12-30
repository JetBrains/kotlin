/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.arguments.description

import org.jetbrains.kotlin.arguments.dsl.base.ExperimentalArgumentApi
import org.jetbrains.kotlin.arguments.dsl.base.KotlinCompilerPhase
import org.jetbrains.kotlin.arguments.dsl.base.KotlinReleaseVersion
import org.jetbrains.kotlin.arguments.dsl.base.ReleaseDependent
import org.jetbrains.kotlin.arguments.dsl.base.asReleaseDependent
import org.jetbrains.kotlin.arguments.dsl.base.compilerArgumentsLevel
import org.jetbrains.kotlin.arguments.dsl.defaultEmpty
import org.jetbrains.kotlin.arguments.dsl.defaultFalse
import org.jetbrains.kotlin.arguments.dsl.defaultNull
import org.jetbrains.kotlin.arguments.dsl.defaultTrue
import org.jetbrains.kotlin.arguments.dsl.types.*

val actualCommonKlibBasedArguments by compilerArgumentsLevel(CompilerArgumentsLevelNames.commonKlibBasedArguments) {

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xklib-relative-path-base"
        compilerName = "relativePathBases"
        description = ReleaseDependent(
            current = """Relativize all the paths stored in a klib using the given path prefixes.
The supplied prefixes should be absolute paths to the directories containing the source code files.
Note: The prefixes are applied in the same order as they are passed in this CLI argument.""",
            KotlinReleaseVersion.v2_0_20..KotlinReleaseVersion.v2_3_20 to
                    "Provide a base path to compute the source's relative paths in klib (default is empty)."
        )
        valueType = StringArrayType.defaultNull
        argumentType = PathListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_0_20,
        )
        restrictedToCompilerPhase = KotlinCompilerPhase.KLIB_COMPILATION
    }

    compilerArgument {
        name = "Xklib-enable-signature-clash-checks"
        compilerName = "enableSignatureClashChecks"
        description = "Enable signature uniqueness checks.".asReleaseDependent()
        valueType = BooleanType.defaultTrue

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_0_20,
        )
        restrictedToCompilerPhase = KotlinCompilerPhase.KLIB_COMPILATION
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xpartial-linkage"
        compilerName = "partialLinkageMode"
        description = ReleaseDependent(
            current = "Enables partial linkage mode.",
            valueInVersions = mapOf(
                KotlinReleaseVersion.v2_0_20..KotlinReleaseVersion.v2_3_20 to "Use partial linkage mode.",
                KotlinReleaseVersion.v2_4_0..KotlinReleaseVersion.v2_4_0 to """
                    This option is deprecated and will be deleted in future versions.
                    The partial linkage engine is always turned on.
                    If you would like to adjust the compile-time log level for partial linkage, use -Xpartial-linkage-loglevel.
                """.trimIndent(),
            )
        )

        valueType = StringType.defaultNull

        valueDescription = "{enable|disable}".asReleaseDependent()
        argumentType = PartialLinkageModeType()

        deprecatedMessage = "The partial linkage engine is always turned on. " +
                "If you want to adjust the compile-time log level for partial linkage, use -Xpartial-linkage-loglevel."

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_0_20,
            deprecatedVersion = KotlinReleaseVersion.v2_4_0,
        )
        restrictedToCompilerPhase = KotlinCompilerPhase.BACKEND_COMPILATION
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xpartial-linkage-loglevel"
        compilerName = "partialLinkageLogLevel"
        description = "Define the compile-time log level for partial linkage.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = ReleaseDependent(
            current = "{silent|info|warning|error}",
            KotlinReleaseVersion.v2_0_20..KotlinReleaseVersion.v2_3_20 to "{info|warning|error}"
        )
        argumentType = PartialLinkageLogLevelType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_0_20,
        )
        restrictedToCompilerPhase = KotlinCompilerPhase.BACKEND_COMPILATION
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xklib-duplicated-unique-name-strategy"
        compilerName = "duplicatedUniqueNameStrategy"
        description = "Klib dependencies usage strategy when multiple KLIBs has same `unique_name` property value.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{deny|allow-all-with-warning|allow-first-with-warning}".asReleaseDependent()
        argumentType = DuplicatedUniqueNameStrategyType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_1_0,
        )
    }

    compilerArgument {
        name = "Xklib-ir-inliner"
        compilerName = "irInlinerBeforeKlibSerialization"
        description = """Set the mode of the experimental IR inliner on the first compilation stage.
- `intra-module` mode enforces inlining of the functions only from the compiled module
- `full` mode enforces inlining of all functions (from the compiled module and from all dependencies)
   Warning: This mode will trigger setting the `pre-release` flag for the compiled library.
- `disabled` mode completely disables the IR inliner
- `default` mode lets the IR inliner run in `intra-module`, `full` or `disabled` mode based on the current language version
        """.asReleaseDependent()
        valueType = KlibIrInlinerModeType()
        valueDescription = ReleaseDependent(
            current = KlibIrInlinerMode.entries.joinToString(prefix = "{", separator = "|", postfix = "}") { it.modeState }
        )

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_1_20,
        )
        restrictedToCompilerPhase = KotlinCompilerPhase.KLIB_COMPILATION
    }

    compilerArgument {
        name = "Xklib-abi-version"
        compilerName = "customKlibAbiVersion"
        description = """Specify the custom ABI version to be written in KLIB. This option is intended only for tests.
Warning: This option does not affect KLIB ABI. Neither allows it making a KLIB backward-compatible with older ABI versions.
The only observable effect is that a custom ABI version is written to KLIB manifest file.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<version>".asReleaseDependent()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_2_0,
        )
        restrictedToCompilerPhase = KotlinCompilerPhase.KLIB_COMPILATION
    }

    compilerArgument {
        name = "Xklib-zip-file-accessor-cache-limit"
        description = ReleaseDependent(
            current = "Maximum number of klibs that can be cached during compilation. Default is unbounded.",
            KotlinReleaseVersion.v2_3_0..KotlinReleaseVersion.v2_5_0 to
                "Maximum number of klibs that can be cached during compilation. Default is 64."
        )
        valueType = IntType(
            defaultValue = ReleaseDependent(
                current = Int.MAX_VALUE,
                KotlinReleaseVersion.v2_3_0..KotlinReleaseVersion.v2_5_0 to 64,
            )
        )

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_3_0
        )
    }

    compilerArgument {
        name = "Xuse-fast-klib-file-system"
        compilerName = "useFastKlibFileSystem"
        description = "Use fast memory-mapped KLIB file system accessor for reading KLIB archives. Enabled by default.".asReleaseDependent()
        valueType = BooleanType.defaultTrue

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_20,
        )
    }

    compilerArgument {
        name = "Xskip-library-special-compatibility-checks"
        compilerName = "skipLibrarySpecialCompatibilityChecks"
        description = "Skip library compatibility checks for stdlib and kotlin.test library.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_4_0,
        )
        restrictedToCompilerPhase = KotlinCompilerPhase.KLIB_COMPILATION
    }
}
