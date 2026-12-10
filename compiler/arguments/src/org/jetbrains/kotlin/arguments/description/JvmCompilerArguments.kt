/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.arguments.description

import org.jetbrains.kotlin.arguments.dsl.base.*
import org.jetbrains.kotlin.arguments.dsl.defaultEmpty
import org.jetbrains.kotlin.arguments.dsl.defaultFalse
import org.jetbrains.kotlin.arguments.dsl.defaultNull
import org.jetbrains.kotlin.arguments.dsl.defaultOne
import org.jetbrains.kotlin.arguments.dsl.defaultTrue
import org.jetbrains.kotlin.arguments.dsl.types.*
import org.jetbrains.kotlin.cli.common.arguments.Enables
import org.jetbrains.kotlin.config.LanguageFeature

val actualJvmCompilerArguments by compilerArgumentsLevel(CompilerArgumentsLevelNames.jvmCompilerArguments) {
    compilerArgument {
        name = "d"
        compilerName = "destination"
        description = "Destination for generated class files.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<directory|jar>".asReleaseDependent()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
            stabilizedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "classpath"
        shortName = "cp"
        description = "List of directories and JAR/ZIP archives to search for user class files.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<path>".asReleaseDependent()
        argumentType = SearchPathType.defaultNull
        delimiter = KotlinCompilerArgument.Delimiter.PathSeparator

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
            stabilizedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    compilerArgument {
        name = "include-runtime"
        description = "Include the Kotlin runtime in the resulting JAR.".asReleaseDependent()
        valueType = BooleanType.defaultFalse


        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
            stabilizedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "jdk-home"
        description =
            "Include a custom JDK from the specified location in the classpath instead of the default 'JAVA_HOME'.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<path>".asReleaseDependent()
        argumentType = PathType.defaultNull

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_3,
            stabilizedVersion = KotlinReleaseVersion.v1_0_3,
        )
    }

    compilerArgument {
        name = "no-jdk"
        description = "Don't automatically include the Java runtime in the classpath.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
            stabilizedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    compilerArgument {
        name = "no-stdlib"
        description =
            "Don't automatically include the Kotlin/JVM stdlib and Kotlin reflection dependencies in the classpath.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
            stabilizedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    compilerArgument {
        name = "no-reflect"
        description = "Don't automatically include the Kotlin reflection dependency in the classpath.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_4,
            stabilizedVersion = KotlinReleaseVersion.v1_0_4,
        )
    }

    compilerArgument {
        name = "expression"
        shortName = "e"
        description = "Evaluate the given string as a Kotlin script.".asReleaseDependent()
        valueType = StringType.defaultNull

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_0,
            stabilizedVersion = KotlinReleaseVersion.v1_4_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "script-templates"
        description = "Script definition template classes.".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<fully qualified class name[,]>".asReleaseDependent()
        argumentType = StringListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_0,
            stabilizedVersion = KotlinReleaseVersion.v1_1_0,
        )
    }

    compilerArgument {
        name = "module-name"
        description = "Name of the generated '.kotlin_module' file.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<name>".asReleaseDependent()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
            stabilizedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    compilerArgument {
        name = "jvm-target"
        description = ReleaseDependent(
            current = "The target version of the generated JVM bytecode (${JvmTarget.CURRENT_SUPPORTED_VERSIONS_DESCRIPTION}), " +
                    "with ${JvmTarget.CURRENT_DEFAULT_VERSION} as the default.",
            valueInVersions = mapOf(
                KotlinReleaseVersion.v1_0_0..KotlinReleaseVersion.v2_2_20 to
                        "The target version of the generated JVM bytecode (1.8 and 9-24), with 1.8 as the default.",
                KotlinReleaseVersion.v2_3_0..KotlinReleaseVersion.v2_3_20 to
                        "The target version of the generated JVM bytecode (1.8 and 9–25), with 1.8 as the default.",
                KotlinReleaseVersion.v2_4_0..KotlinReleaseVersion.v2_4_20 to
                        "The target version of the generated JVM bytecode (1.8 and 9–26), with 1.8 as the default.",
            )
        )

        valueType = KotlinJvmTargetType(
            defaultValue = null.asReleaseDependent(),
        )
        valueDescription = "<version>".asReleaseDependent()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_3,
            stabilizedVersion = KotlinReleaseVersion.v1_0_3,
        )
    }

    compilerArgument {
        name = "java-parameters"
        description = "Generate metadata for Java 1.8 reflection on method parameters.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_0,
            stabilizedVersion = KotlinReleaseVersion.v1_1_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "jvm-default"
        compilerName = "jvmDefaultStable"
        description = """Emit JVM default methods for interface declarations with bodies. The default is 'enable'.
-jvm-default=enable              Generate default methods for non-abstract interface declarations, as well as 'DefaultImpls' classes with
                                 static methods for compatibility with code compiled in the 'disable' mode.
                                 This is the default behavior since language version 2.2.
-jvm-default=no-compatibility    Generate default methods for non-abstract interface declarations. Do not generate 'DefaultImpls' classes.
-jvm-default=disable             Do not generate JVM default methods. This is the default behavior up to language version 2.1.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{enable|no-compatibility|disable}".asReleaseDependent()
        argumentType = JvmDefaultModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_2_0,
            stabilizedVersion = KotlinReleaseVersion.v2_2_0,
        )
    }

    // Advanced options

    compilerArgument {
        name = "Xallow-unstable-dependencies"
        description =
            "Do not report errors on classes in dependencies that were compiled by an unstable version of the Kotlin compiler.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_30,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xabi-stability"
        description = """When using unstable compiler features such as FIR, use 'stable' to mark generated class files as stable
to prevent diagnostics from being reported when using stable compilers at the call site.
When using the JVM IR backend, conversely, use 'unstable' to mark generated class files as unstable
to force diagnostics to be reported.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{stable|unstable}".asReleaseDependent()
        argumentType = AbiStabilityModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_30,
        )
    }

    compilerArgument {
        name = "Xvalhalla-value-classes"
        description = ("Compile value classes to behave as experimental Project Valhalla value classes. Requires JVM target 28 or " +
                "later and the '-Xjvm-enable-preview' flag.").asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_0,
        )
    }

    compilerArgument {
        name = "Xbackend-threads"
        description = """Run codegen phase in N parallel threads.
0 means use one thread per processor core.
The default value is 1.""".asReleaseDependent()
        valueType = IntType.defaultOne
        valueDescription = "<N>".asReleaseDependent()
        affectsCompilationOutcome = false

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_6_20,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xmodule-path"
        compilerName = "javaModulePath"
        description = "Paths to Java 9+ modules.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<path>".asReleaseDependent()
        argumentType = SearchPathType.defaultNull
        delimiter = KotlinCompilerArgument.Delimiter.PathSeparator

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_4,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xadd-modules"
        compilerName = "additionalJavaModules"
        description =
            "Root modules to resolve in addition to the initial modules, or all modules on the module path if <module> is ALL-MODULE-PATH.".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<module[,]>".asReleaseDependent()
        argumentType = StringListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_4,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xadd-reads"
        compilerName = "additionalJavaModuleReads"
        description =
            "Additional modules to be read by <module>, or the unnamed module if <other-module> is ALL-UNNAMED. Can be specified more than once.".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<module>=<other-module>(,<other-module>)*".asReleaseDependent()
        argumentType = StringListType.defaultEmpty
        delimiter = KotlinCompilerArgument.Delimiter.None

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_20,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xadd-exports"
        compilerName = "additionalJavaModuleExports"
        description =
            "Export <package> of <module> to additional modules, or to the unnamed module if <other-module> is ALL-UNNAMED. Can be specified more than once.".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<module>/<package>=<other-module>(,<other-module>)*".asReleaseDependent()
        argumentType = StringListType.defaultEmpty
        delimiter = KotlinCompilerArgument.Delimiter.None

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_20,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xpatch-module"
        compilerName = "javaModulePatches"
        description =
            "Override or augment <module> with the classes and sources in .jar files or directories. Can be specified once for each module.".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<module>=<path>(<path-separator><path>)*".asReleaseDependent()
        argumentType = StringListType.defaultEmpty
        delimiter = KotlinCompilerArgument.Delimiter.None

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_20,
        )
    }

    compilerArgument {
        name = "Xno-call-assertions"
        description = "Don't generate not-null assertions for arguments of platform types.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    compilerArgument {
        name = "Xno-receiver-assertions"
        description = "Don't generate not-null assertions for extension receiver arguments of platform types.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_50,
        )
    }

    compilerArgument {
        name = "Xno-param-assertions"
        description = "Don't generate not-null assertions on parameters of methods accessible from Java.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    compilerArgument {
        name = "Xno-optimize"
        description = "Disable optimizations.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xassertions"
        compilerName = "assertionsMode"
        description = """'kotlin.assert' call behavior:
-Xassertions=always-enable:  enable, ignore JVM assertion settings;
-Xassertions=always-disable: disable, ignore JVM assertion settings;
-Xassertions=jvm:            enable, depend on JVM assertion settings;
-Xassertions=legacy:         calculate the condition on each call, the behavior depends on JVM assertion settings in the kotlin package;
default: legacy""".asReleaseDependent()
        // TODO: change to JVMAssertionsMode type
        valueType = StringType(defaultValue = "legacy".asReleaseDependent())
        valueDescription = "{always-enable|always-disable|jvm|legacy}".asReleaseDependent()
        argumentType = AssertionsModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_2_60,
        )
    }

    compilerArgument {
        name = "Xbuild-file"
        deprecatedName = "module"
        description = "Path to the .xml build file to compile.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<path>".asReleaseDependent()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_4,
        )
    }

    compilerArgument {
        name = "Xmultifile-parts-inherit"
        compilerName = "inheritMultifileParts"
        description = "Compile multifile classes as a hierarchy of parts and a facade.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_0_2,
        )
    }

    compilerArgument {
        name = "Xuse-type-table"
        description = "Use a type table in metadata serialization.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_2_40,
        )
    }

    compilerArgument {
        name = "Xuse-old-class-files-reading"
        description =
            """Use the old implementation for reading class files. This may slow down the compilation and cause problems with Groovy interop.
This can be used in the event of problems with the new implementation.""".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_3,
        )
    }

    compilerArgument {
        name = "Xuse-fast-jar-file-system"
        description =
            "Use the fast implementation of Jar FS. This may speed up compilation time, but it is experimental.".asReleaseDependent()
        valueType = BooleanType.defaultNull

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_6_0,
        )
    }

    compilerArgument {
        name = "Xsuppress-missing-builtins-error"
        description = """Suppress the "cannot access built-in declaration" error (useful with '-no-stdlib').""".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_3_40,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xscript-resolver-environment"
        description = "Set the script resolver environment in key-value pairs (the value can be quoted and escaped).".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<key=value[,]>".asReleaseDependent()
        argumentType = StringListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_2,
        )
    }

    // Javac options

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xjava-source-roots"
        description = "Paths to directories with Java source files.".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<path>".asReleaseDependent()
        argumentType = PathListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_3_40,
        )
    }

    compilerArgument {
        name = "Xjava-package-prefix"
        description = "Package prefix for Java files.".asReleaseDependent()
        valueType = StringType.defaultNull

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_3_40,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xjsr305"
        deprecatedName = "Xjsr305-annotations"
        description = """Specify the behavior of 'JSR-305' nullability annotations:
-Xjsr305={ignore/strict/warn}                   global (all non-@UnderMigration annotations)
-Xjsr305=under-migration:{ignore/strict/warn}   all @UnderMigration annotations
-Xjsr305=@<fq.name>:{ignore/strict/warn}        annotation with the given fully qualified class name
Modes:
* ignore
* strict (experimental; treat like other supported nullability annotations)
* warn (report a warning)""".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription =
            "{ignore/strict/warn}|under-migration:{ignore/strict/warn}|@<fq.name>:{ignore/strict/warn}".asReleaseDependent()
        argumentType = StringListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_1_50,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xnullability-annotations"
        description = """Specify the behavior for specific Java nullability annotations (provided with fully qualified package name).
Modes:
* ignore
* strict
* warn (report a warning)""".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "@<fq.name>:{ignore/strict/warn}".asReleaseDependent()
        argumentType = StringListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_5_30,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xsupport-compatqual-checker-framework-annotations"
        description = """Specify the behavior for Checker Framework 'compatqual' annotations ('NullableDecl'/'NonNullDecl').
The default value is 'enable'.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "enable|disable".asReleaseDependent()
        argumentType = CompatqualAnnotationsModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_2_20,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xjspecify-annotations"
        description = ReleaseDependent(
            """
                Specify the behavior of 'jspecify' annotations.
                The default value is 'strict'.""".trimIndent(),
            KotlinReleaseVersion.v1_4_30..KotlinReleaseVersion.v2_0_21 to
                    """
                       Specify the behavior of 'jspecify' annotations.
                       The default value is 'warn'.""".trimIndent()
        )
        valueType = StringType.defaultNull
        valueDescription = "ignore|strict|warn".asReleaseDependent()
        argumentType = JspecifyAnnotationsModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_30,
        )
    }

    compilerArgument {
        name = "Xjvm-default"
        description = """This option is deprecated. Migrate to -jvm-default as follows:
-Xjvm-default=disable            -> -jvm-default=disable
-Xjvm-default=all-compatibility  -> -jvm-default=enable
-Xjvm-default=all                -> -jvm-default=no-compatibility""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{all|all-compatibility|disable}".asReleaseDependent()

        deprecatedMessage = "Use `-jvm-default` instead."

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_2_50,
            deprecatedVersion = KotlinReleaseVersion.v2_2_0,
        )
    }

    compilerArgument {
        name = "Xdefault-script-extension"
        description =
            "Compile expressions and unrecognized scripts passed with the -script argument as scripts with the given filename extension.".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "<script filename extension>".asReleaseDependent()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_30,
        )
    }

    compilerArgument {
        name = "Xdisable-standard-script"
        description = "Disable standard Kotlin scripting support.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_2_50,
        )
    }

    compilerArgument {
        name = "Xgenerate-strict-metadata-version"
        compilerName = "strictMetadataVersionSemantics"
        description = "Generate metadata with strict version semantics (see the KDoc entry on 'Metadata.extraInt').".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_3_0,
        )
    }

    compilerArgument {
        name = "Xsanitize-parentheses"
        description = """Transform '(' and ')' in method names to some other character sequence.
This mode can BREAK BINARY COMPATIBILITY and should only be used as a workaround for
problems with parentheses in identifiers on certain platforms.""".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_3_30,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xfriend-paths"
        description = "Paths to output directories for friend modules (modules whose internals should be visible).".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<path>".asReleaseDependent()
        argumentType = PathListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_2_70,
        )
    }

    compilerArgument {
        name = "Xallow-no-source-files"
        description = "Allow the set of source files to be empty.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_3_40,
        )
    }

    compilerArgument {
        name = "Xemit-jvm-type-annotations"
        description = "Emit JVM type annotations in bytecode.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_3_70,
        )
    }

    compilerArgument {
        name = "Xjvm-expose-boxed"
        description = "Expose inline classes and functions, accepting and returning them, to Java.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_2_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xstring-concat"
        description = """Select the code generation scheme for string concatenation:
-Xstring-concat=indy-with-constants  Concatenate strings using 'invokedynamic' and 'makeConcatWithConstants'. This requires '-jvm-target 9' or greater.
-Xstring-concat=indy                 Concatenate strings using 'invokedynamic' and 'makeConcat'. This requires '-jvm-target 9' or greater.
-Xstring-concat=inline               Concatenate strings using 'StringBuilder'
default: 'indy-with-constants' for JVM targets 9 or greater, 'inline' otherwise.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{indy-with-constants|indy|inline}".asReleaseDependent()
        argumentType = StringConcatModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_20,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xjdk-release"
        description = ReleaseDependent(
            current = """Compile against the specified JDK API version, similarly to javac's '-release'. This requires JDK 9 or newer.
The supported versions depend on the JDK used; for JDK 17+, the supported versions are ${JvmTarget.CURRENT_SUPPORTED_VERSIONS_DESCRIPTION}.
This also sets the value of '-jvm-target' to be equal to the selected JDK version.""",
            valueInVersions = mapOf(
                KotlinReleaseVersion.v1_0_0..KotlinReleaseVersion.v2_2_20 to
                        """Compile against the specified JDK API version, similarly to javac's '-release'. This requires JDK 9 or newer.
The supported versions depend on the JDK used; for JDK 17+, the supported versions are 1.8 and 9-24.
This also sets the value of '-jvm-target' to be equal to the selected JDK version.""",
                KotlinReleaseVersion.v2_3_0..KotlinReleaseVersion.v2_3_20 to
                        """Compile against the specified JDK API version, similarly to javac's '-release'. This requires JDK 9 or newer.
The supported versions depend on the JDK used; for JDK 17+, the supported versions are 1.8 and 9–25.
This also sets the value of '-jvm-target' to be equal to the selected JDK version.""",
                KotlinReleaseVersion.v2_4_0..KotlinReleaseVersion.v2_4_20 to
                        """Compile against the specified JDK API version, similarly to javac's '-release'. This requires JDK 9 or newer.
The supported versions depend on the JDK used; for JDK 17+, the supported versions are 1.8 and 9–26.
This also sets the value of '-jvm-target' to be equal to the selected JDK version.""",
            )
        )
        valueType = StringType.defaultNull
        valueDescription = "<version>".asReleaseDependent()
        argumentType = JdkReleaseType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_7_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xsam-conversions"
        description = """Select the code generation scheme for SAM conversions.
-Xsam-conversions=indy          Generate SAM conversions using 'invokedynamic' with 'LambdaMetafactory.metafactory'.
-Xsam-conversions=class         Generate SAM conversions as explicit classes.
The default value is 'indy'.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{class|indy}".asReleaseDependent()
        argumentType = SamConversionsModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_5_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xlambdas"
        description = """Select the code generation scheme for lambdas.
-Xlambdas=indy                  Generate lambdas using 'invokedynamic' with 'LambdaMetafactory.metafactory'.
                                A lambda object created using 'LambdaMetafactory.metafactory' will have a different 'toString()'.
-Xlambdas=class                 Generate lambdas as explicit classes.
The default value is 'indy' if language version is 2.0+, and 'class' otherwise.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{class|indy}".asReleaseDependent()
        argumentType = LambdasModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_5_0,
        )
    }

    compilerArgument {
        name = "Xindy-allow-annotated-lambdas"
        description = "Allow using 'invokedynamic' for lambda expressions with annotations".asReleaseDependent()
        valueType = BooleanType.defaultNull

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_2_0,
        )
    }

    compilerArgument {
        name = "Xno-reset-jar-timestamps"
        description = "Don't reset jar entry timestamps to a fixed date.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_30,
        )
    }

    compilerArgument {
        name = "Xno-unified-null-checks"
        description =
            "Use pre-1.4 exception types instead of 'java.lang.NPE' in null checks. See KT-22275 for more details.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_10,
        )
    }

    compilerArgument {
        name = "Xno-source-debug-extension"
        description =
            "Don't generate the '@kotlin.jvm.internal.SourceDebugExtension' annotation with an SMAP copy on classes.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_8_0,
        )
    }

    compilerArgument {
        name = "Xprofile"
        compilerName = "profileCompilerCommand"
        description =
            ReleaseDependent(
                """
            Debug option: Run the compiler with the async profiler and save snapshots to `outputDir`; `command` is passed to the async profiler on start.
            `profilerPath` is the path to libasyncProfiler.so; async-profiler.jar should be on the compiler classpath.
            If it's not on the classpath, the compiler will attempt to load async-profiler.jar from the containing directory of profilerPath. 
            Individual parameter values are separated by the system path separator.
            Example (Unix/Linux): -Xprofile=<PATH_TO_ASYNC_PROFILER>/async-profiler/build/libasyncProfiler.so:event=cpu,interval=1ms,threads,start:<SNAPSHOT_DIR_PATH>
            Example (Windows): -Xprofile=<PATH_TO_ASYNC_PROFILER>\async-profiler\build\libasyncProfiler.so;event=cpu,interval=1ms,threads,start;<SNAPSHOT_DIR_PATH>
            """.trimIndent(),
                valueInVersions = mapOf(
                    KotlinReleaseVersion.v1_0_0..KotlinReleaseVersion.v2_3_20 to
                            """
                    Debug option: Run the compiler with the async profiler and save snapshots to `outputDir`; `command` is passed to the async profiler on start.
                    `profilerPath` is the path to libasyncProfiler.so; async-profiler.jar should be on the compiler classpath.
                    If it's not on the classpath, the compiler will attempt to load async-profiler.jar from the containing directory of profilerPath.
                    Example: -Xprofile=<PATH_TO_ASYNC_PROFILER>/async-profiler/build/libasyncProfiler.so:event=cpu,interval=1ms,threads,start:<SNAPSHOT_DIR_PATH>
                    """.trimIndent()
                )
            )
        valueType = StringType.defaultNull
        valueDescription = "<profilerPath:command:outputDir>".asReleaseDependent()
        affectsCompilationOutcome = false

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_20,
        )
    }

    compilerArgument {
        name = "Xuse-14-inline-classes-mangling-scheme"
        compilerName = "useOldInlineClassesManglingScheme"
        description = "Use the scheme for inline class mangling from version 1.4 instead of the one from 1.4.30.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_30,
        )
    }

    compilerArgument {
        name = "Xjvm-enable-preview"
        compilerName = "enableJvmPreview"
        description = """Allow using Java features that are in the preview phase.
This works like '--enable-preview' in Java. All class files are marked as compiled with preview features, meaning it won't be possible to use them in release environments.""".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_4_30,
        )
    }


    compilerArgument {
        name = "Xvalidate-bytecode"
        description = "Validate generated JVM bytecode before and after optimizations.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_6_0,
        )
    }


    compilerArgument {
        name = "Xdebug"
        compilerName = "enableDebugMode"
        description = ReleaseDependent(
            current = """Enable debug mode for compilation.
Currently, this option has no effect.""",
            valueInVersions = mapOf(
                KotlinReleaseVersion.v1_8_0..KotlinReleaseVersion.v2_1_0 to
                        """Enable debug mode for compilation.
Currently this includes spilling all variables in a suspending context regardless of whether they are alive.""",
                KotlinReleaseVersion.v2_1_20..KotlinReleaseVersion.v2_5_0 to
                        """Enable debug mode for compilation.
Currently this includes spilling all variables in a suspending context regardless of whether they are alive.
If API Level >= 2.2 -- no-op.""",
            )
        )
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_8_0,
        )
    }

    compilerArgument {
        name = "Xenhanced-coroutines-debugging"
        description = """Generate additional linenumber instruction for compiler-generated code
inside suspend functions and lambdas to distinguish them from user code by debugger.""".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_2_0,
        )
    }

    compilerArgument {
        name = "Xno-new-java-annotation-targets"
        description = "Don't generate Java 1.8+ targets for Kotlin annotation classes.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v1_8_0,
        )
    }

    compilerArgument {
        name = "Xuse-inline-scopes-numbers"
        description = "Use inline scopes numbers for inline marker variables.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        additionalAnnotations(Enables(LanguageFeature.JvmInlineScopesNumbers))

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_0_0,
        )
    }

    compilerArgument {
        name = "Xoutput-builtins-metadata"
        description = "Output builtins metadata as .kotlin_builtins files".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_1_20,
        )
    }

    compilerArgument {
        name = "Xannotations-in-metadata"
        description =
            "Write annotations on declarations into the metadata (in addition to the JVM bytecode), and read annotations from the metadata if they are present.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        additionalAnnotations(Enables(LanguageFeature.AnnotationsInMetadata))

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_2_0,
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xwhen-expressions"
        compilerName = "whenExpressionsGeneration"
        description = ReleaseDependent(
            current = """Select the code generation scheme for type-checking 'when' expressions:
-Xwhen-expressions=indy         Generate type-checking 'when' expressions using 'invokedynamic' with 'SwitchBootstraps.typeSwitch(..)' and 
                                following 'tableswitch' or 'lookupswitch'. This requires '-jvm-target 21' or greater.
-Xwhen-expressions=inline       Generate type-checking 'when' expressions as a chain of type checks.
The default value is 'indy' if the JVM target version is 21 or greater, and 'inline' otherwise.""",
            valueInVersions = mapOf(
                KotlinReleaseVersion.v2_2_20..KotlinReleaseVersion.v2_4_0 to
                        """Select the code generation scheme for type-checking 'when' expressions:
-Xwhen-expressions=indy         Generate type-checking 'when' expressions using 'invokedynamic' with 'SwitchBootstraps.typeSwitch(..)' and 
                                following 'tableswitch' or 'lookupswitch'. This requires '-jvm-target 21' or greater.
-Xwhen-expressions=inline       Generate type-checking 'when' expressions as a chain of type checks.
The default value is 'inline'.""",
            )
        )
        valueType = StringType.defaultNull
        valueDescription = "{indy|inline}".asReleaseDependent()
        argumentType = WhenExpressionsModeType()

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_2_20
        )
    }

    @OptIn(ExperimentalArgumentApi::class)
    compilerArgument {
        name = "Xignored-annotations-for-bridges"
        description = "Do not copy these annotations to the bridge methods from their targets.".asReleaseDependent()
        valueType = StringArrayType.defaultNull
        valueDescription = "<fq.name>|*".asReleaseDependent()
        argumentType = StringListType.defaultEmpty

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_3_20,
        )
    }

    compilerArgument {
        name = "Xuse-metadata-on-incremental-classpath"
        description = """
            Use fragment metadata found on the compilation classpath to perform incremental compilation.
            This flag is intended for incremental compilation only and should not be used directly.
        """.trimIndent().asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_0,
        )
    }

    compilerArgument {
        name = "Xjava-direct"
        description = "Build the Java model of Java sources directly from their syntax tree.".asReleaseDependent()
        valueType = BooleanType.defaultTrue

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_0,
        )
    }

    compilerArgument {
        name = "Xuse-nio-jvm-dependencies-index"
        description = "Use NIO-based entries for classpath roots in java-direct class lookups.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_20,
        )
    }

    compilerArgument {
        name = "Xdirect-java-actualization"
        description = "Enable experimental direct Java actualization support.".asReleaseDependent()
        valueType = BooleanType.defaultFalse

        additionalAnnotations(Enables(LanguageFeature.DirectJavaActualization))

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_0,
        )
    }

    compilerArgument {
        name = "Xanalysis-api-frontend"
        description = """Experimental. Run the frontend through the Analysis API: the declarations are resolved by the lazy resolution
in the threads of '-Xparallel-frontend-threads'.
With 'phases', all the files are resolved to a phase before the next phase starts. With 'direct', each file is resolved to the last phase at once.""".asReleaseDependent()
        valueType = StringType.defaultNull
        valueDescription = "{phases|direct}".asReleaseDependent()
        affectsCompilationOutcome = false

        lifecycle(
            introducedVersion = KotlinReleaseVersion.v2_5_20,
        )
    }
}
