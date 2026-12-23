/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    ExperimentalCompilerArgument::class,
    DelicateBuildToolsApi::class,
    DeprecatedCompilerArgument::class,
    RemovedCompilerArgument::class,
)

package org.jetbrains.kotlin.gradle.unitTests.compilerRunner

import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.DeprecatedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.enums.ExplicitApiMode
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JvmDefaultMode
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JvmTarget
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.buildtools.api.arguments.enums.ReturnValueCheckerMode
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.BtaArgumentLevel
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJvmCompilerArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.btaArgumentId
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.setTypedValuesTo
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpJvmCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpNonBtaArguments
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.destinationAsFile
import org.jetbrains.kotlin.compilerRunner.toArgumentStrings
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.reflect.full.companionObject
import kotlin.reflect.full.declaredMemberProperties
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

internal class BtaToCompilerArgumentsConverterTest {
    companion object {
        // The opt-in marker class can't be referenced in expressions
        private const val REMOVED_COMPILER_ARGUMENT_ANNOTATION = "org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument"

        private const val LANGUAGE_FEATURE = "ProhibitOpenValDeferredInitialization"

        private val outputDirectory = File("out").absoluteFile

        @JvmStatic
        fun conversionCases(): List<Arguments> = buildList {
            add(
                Arguments.argumentSet(
                    "no arguments",
                    KgpJvmCompilationArguments(outputDirectory),
                    cliArguments {},
                )
            )

            add(
                Arguments.argumentSet(
                    "common options",
                    compilationArguments {
                        compilerArguments[CommonToolArguments.WERROR] = true
                        compilerArguments[CommonToolArguments.WEXTRA] = true
                        compilerArguments[CommonToolArguments.NOWARN] = true
                        compilerArguments[CommonToolArguments.VERBOSE] = true
                        compilerArguments[CommonCompilerArguments.API_VERSION] = KotlinVersion.V2_2
                        compilerArguments[CommonCompilerArguments.LANGUAGE_VERSION] = KotlinVersion.V2_3
                        compilerArguments[CommonCompilerArguments.OPT_IN] = listOf("a.B", "c.D")
                        compilerArguments[CommonCompilerArguments.PROGRESSIVE] = true
                    },
                    cliArguments {
                        allWarningsAsErrors = true
                        extraWarnings = true
                        suppressWarnings = true
                        verbose = true
                        apiVersion = "2.2"
                        languageVersion = "2.3"
                        optIn = arrayOf("a.B", "c.D")
                        progressiveMode = true
                    },
                )
            )

            add(
                Arguments.argumentSet(
                    "jvm options",
                    compilationArguments {
                        compilerArguments[JvmCompilerArguments.JAVA_PARAMETERS] = true
                        compilerArguments[JvmCompilerArguments.JVM_DEFAULT] = JvmDefaultMode.NO_COMPATIBILITY
                        compilerArguments[JvmCompilerArguments.JVM_TARGET] = JvmTarget.JVM_17
                        compilerArguments[JvmCompilerArguments.MODULE_NAME] = "my-module"
                        compilerArguments[JvmCompilerArguments.NO_JDK] = true
                        compilerArguments[JvmCompilerArguments.NO_STDLIB] = true
                        compilerArguments[JvmCompilerArguments.NO_REFLECT] = true
                    },
                    cliArguments {
                        javaParameters = true
                        jvmDefaultStable = "no-compatibility"
                        jvmTarget = "17"
                        moduleName = "my-module"
                        noJdk = true
                        noStdlib = true
                        noReflect = true
                    },
                )
            )

            val classpath = listOf(Paths.get("a.jar").toAbsolutePath(), Paths.get("b.jar").toAbsolutePath())
            val friendPath = Paths.get("friend").toAbsolutePath()
            val jdkHome = Paths.get("jdk").toAbsolutePath()
            add(
                Arguments.argumentSet(
                    "arguments set by the compile task",
                    compilationArguments {
                        compilerArguments[JvmCompilerArguments.CLASSPATH] = classpath
                        compilerArguments[JvmCompilerArguments.X_FRIEND_PATHS] = listOf(friendPath)
                        compilerArguments[JvmCompilerArguments.X_JAVA_PACKAGE_PREFIX] = "com.example"
                        compilerArguments[JvmCompilerArguments.JDK_HOME] = jdkHome
                        compilerArguments[CommonCompilerArguments.X_REPORT_PERF] = true
                        compilerArguments[CommonCompilerArguments.X_EXPLICIT_API] = ExplicitApiMode.STRICT
                        compilerArguments[CommonCompilerArguments.X_RETURN_VALUE_CHECKER] = ReturnValueCheckerMode.FULL
                        compilerArguments[CommonCompilerArguments.X_USE_FIR_IC] = true
                    },
                    cliArguments {
                        this.classpath = classpath.joinToString(File.pathSeparator)
                        friendPaths = arrayOf(friendPath.toString())
                        javaPackagePrefix = "com.example"
                        this.jdkHome = jdkHome.toString()
                        reportPerf = true
                        explicitApi = "strict"
                        returnValueChecker = "full"
                        @Suppress("DEPRECATION")
                        useFirIC = true
                    },
                )
            )

            add(
                Arguments.argumentSet(
                    "null values",
                    compilationArguments {
                        compilerArguments[JvmCompilerArguments.MODULE_NAME] = null
                        compilerArguments[JvmCompilerArguments.JVM_TARGET] = null
                    },
                    cliArguments {},
                )
            )

            add(
                Arguments.argumentSet(
                    "typed values merged with the free compiler arguments",
                    compilationArguments {
                        compilerArguments[CommonCompilerArguments.OPT_IN] = listOf("a.A")
                        compilerArguments[JvmCompilerArguments.MODULE_NAME] = "typed-module"
                        compilerArguments.applyCommandLineArguments(listOf("-opt-in=b.B", "-module-name", "free-module"))
                    },
                    cliArguments {
                        optIn = arrayOf("a.A", "b.B")
                        moduleName = "free-module"
                    },
                )
            )

            add(
                Arguments.argumentSet(
                    "language feature free compiler arguments",
                    compilationArguments {
                        compilerArguments.applyCommandLineArguments(listOf("-XXLanguage:+$LANGUAGE_FEATURE"))
                    },
                    cliArguments {
                        manuallyConfiguredFeatures = arrayOf("+$LANGUAGE_FEATURE")
                    },
                )
            )

            val source = File("src/A.kt").absoluteFile
            add(
                Arguments.argumentSet(
                    "arguments without BTA keys merged with the free compiler arguments",
                    compilationArguments {
                        compilerArguments[JvmCompilerArguments.MODULE_NAME] = "my-module"
                        compilerArguments.applyCommandLineArguments(listOf("-Xfoo", "-P", "plugin:user:option=1", "-Xplugin=user.jar"))
                        KgpNonBtaArguments().apply {
                            multiPlatform = true
                            pluginOptions = listOf("plugin:kgp:option=2")
                            pluginClasspaths = listOf("plugin.jar")
                            fragments = listOf("common", "jvm")
                            fragmentRefines = listOf("jvm:common")
                            fragmentSources = listOf("common:common.kt")
                            fragmentDependencies = listOf("common:common.klib")
                            fragmentFriendDependencies = listOf("common:friend.klib")
                            commonSources = listOf("common.kt")
                            separateKmpCompilationScheme = true
                            useMetadataOnIncrementalClasspath = true
                        }.recordTo(this)
                        sources = listOf(source)
                    },
                    // The unknown `-Xfoo` is reported in the diagnostics and is not kept
                    cliArguments {
                        moduleName = "my-module"
                        multiPlatform = true
                        pluginOptions = arrayOf("plugin:kgp:option=2", "plugin:user:option=1")
                        pluginClasspaths = arrayOf("plugin.jar", "user.jar")
                        fragments = arrayOf("common", "jvm")
                        fragmentRefines = arrayOf("jvm:common")
                        fragmentSources = arrayOf("common:common.kt")
                        fragmentDependencies = arrayOf("common:common.klib")
                        fragmentFriendDependencies = arrayOf("common:friend.klib")
                        commonSources = arrayOf("common.kt")
                        separateKmpCompilationScheme = true
                        useMetadataOnIncrementalClasspath = true
                        freeArgs = listOf(source.absolutePath)
                    },
                )
            )
        }

        private fun compilationArguments(configure: KgpJvmCompilationArguments.() -> Unit): KgpJvmCompilationArguments =
            KgpJvmCompilationArguments(outputDirectory).apply(configure)

        private fun cliArguments(configure: K2JVMCompilerArguments.() -> Unit): K2JVMCompilerArguments =
            K2JVMCompilerArguments().apply {
                destinationAsFile = outputDirectory
                configure()
            }
    }

    @ParameterizedTest
    @MethodSource("conversionCases")
    fun `compilation arguments are converted to the CLI arguments`(
        compilationArguments: KgpJvmCompilationArguments,
        expected: K2JVMCompilerArguments,
    ) {
        assertEquals(expected.toArgumentStrings(), compilationArguments.toCompilerArguments().toArgumentStrings())
    }

    @Test
    fun `argument without CLI property fails the conversion`() {
        val builder = KgpJvmCompilerArgumentsBuilder().apply { this[JvmCompilerArguments.X_SERIALIZE_IR] = "inline" }

        val exception = assertFailsWith<IllegalArgumentException> { builder.setTypedValuesTo(K2JVMCompilerArguments()) }
        assertEquals("Compiler argument 'X_SERIALIZE_IR' has no corresponding property in K2JVMCompilerArguments", exception.message)
    }

    /**
     * Guards against BTA arguments the converter does not support, e.g. when a new value type is added to the BTA arguments.
     *
     * Arguments removed from the compiler are skipped: BTA keeps them for older compilers, but the CLI arguments classes don't have them.
     */
    @Test
    fun `all not removed jvm arguments with simple values have a CLI property and are converted`() {
        val failedArguments = sortedMapOf<String, String>()
        for (level in BtaArgumentLevel.JVM.hierarchy) {
            for ((id, key) in level.argumentsKeysById) {
                if (isRemoved(key, id)) continue
                val sampleValue = sampleValueOf(level.keyValueType(id) ?: continue) ?: continue
                val builder = KgpJvmCompilerArgumentsBuilder().also { level.set(it, key, sampleValue) }
                try {
                    builder.setTypedValuesTo(K2JVMCompilerArguments())
                } catch (e: IllegalArgumentException) {
                    failedArguments[id] = e.message.orEmpty()
                }
            }
        }

        assertEquals(emptyMap(), failedArguments)
    }

    @Test
    fun `btaArgumentId follows the BTA naming of arguments`() {
        assertEquals("CLASSPATH", btaArgumentId("-classpath"))
        assertEquals("JVM_DEFAULT", btaArgumentId("-jvm-default"))
        assertEquals("X_JVM_DEFAULT", btaArgumentId("-Xjvm-default"))
        assertEquals("XX_LANGUAGE", btaArgumentId("-XXLanguage"))
    }

    @Test
    fun `compilation arguments are serializable`() {
        val compilationArguments = KgpJvmCompilationArguments(outputDirectory).apply {
            compilerArguments[JvmCompilerArguments.MODULE_NAME] = "my-module"
            compilerArguments.applyCommandLineArguments(listOf("-Xfoo"))
            KgpNonBtaArguments().apply {
                multiPlatform = true
                pluginOptions = listOf("plugin:kgp:option=1")
            }.recordTo(this)
            sources = listOf(File("A.kt"))
        }

        val bytes = ByteArrayOutputStream().also { stream ->
            ObjectOutputStream(stream).use { it.writeObject(compilationArguments) }
        }.toByteArray()
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() } as KgpJvmCompilationArguments

        assertEquals(compilationArguments.compilerArguments, restored.compilerArguments)
        assertEquals(compilationArguments.sources, restored.sources)
        assertEquals(compilationArguments.destination, restored.destination)
    }

    @Test
    fun `converted CLI arguments are serializable`() {
        val compilationArguments = compilationArguments {
            compilerArguments[JvmCompilerArguments.MODULE_NAME] = "my-module"
            compilerArguments.applyCommandLineArguments(listOf("-XXLanguage:+$LANGUAGE_FEATURE", "-opt-in=a.A"))
            KgpNonBtaArguments().apply { pluginOptions = listOf("plugin:kgp:option=1") }.recordTo(this)
        }
        val arguments = compilationArguments.toCompilerArguments()

        val bytes = ByteArrayOutputStream().also { stream ->
            ObjectOutputStream(stream).use { it.writeObject(arguments) }
        }.toByteArray()
        val restored = ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() } as K2JVMCompilerArguments

        assertEquals(arguments.toArgumentStrings(), restored.toArgumentStrings())
    }

    @Test
    fun `arguments without BTA keys are recorded before the free compiler arguments`() {
        val compilationArguments = compilationArguments {
            compilerArguments.applyCommandLineArguments(listOf("-P", "plugin:user:b=2"))
            KgpNonBtaArguments().apply { pluginOptions = listOf("plugin:kgp:a=1") }.recordTo(this)
        }

        assertEquals(listOf("-P", "plugin:kgp:a=1", "-P", "plugin:user:b=2"), compilationArguments.compilerArguments.commandLineArguments)
    }

    @Test
    fun `arguments without BTA keys are recorded in the form parsed by the compiler`() {
        val compilationArguments = compilationArguments {
            KgpNonBtaArguments().apply {
                multiPlatform = true
                pluginOptions = listOf("plugin:a:b=1", "plugin:c:d=2")
                pluginClasspaths = listOf("a.jar", "c.jar")
                fragments = listOf("common", "jvm")
                fragmentRefines = listOf("jvm:common")
                fragmentSources = listOf("common:common.kt", "jvm:jvm.kt")
                fragmentDependencies = listOf("common:common.klib", "jvm:jvm.klib")
                fragmentFriendDependencies = listOf("common:friend.klib", "jvm:friend.klib")
                commonSources = listOf("common.kt", "other.kt")
                separateKmpCompilationScheme = true
                useMetadataOnIncrementalClasspath = true
            }.recordTo(this)
        }

        val parsed = parseCommandLineArguments<K2JVMCompilerArguments>(compilationArguments.compilerArguments.commandLineArguments)
        assertEquals(emptyList(), parsed.diagnostics.map { it.javaClass.simpleName })
        assertEquals(true, parsed.multiPlatform)
        assertEquals(listOf("plugin:a:b=1", "plugin:c:d=2"), parsed.pluginOptions.toList())
        assertEquals(listOf("a.jar", "c.jar"), parsed.pluginClasspaths.toList())
        assertEquals(listOf("common", "jvm"), parsed.fragments.toList())
        assertEquals(listOf("jvm:common"), parsed.fragmentRefines.toList())
        assertEquals(listOf("common:common.kt", "jvm:jvm.kt"), parsed.fragmentSources.toList())
        assertEquals(listOf("common:common.klib", "jvm:jvm.klib"), parsed.fragmentDependencies.toList())
        assertEquals(listOf("common:friend.klib", "jvm:friend.klib"), parsed.fragmentFriendDependencies.toList())
        assertEquals(listOf("common.kt", "other.kt"), parsed.commonSources.toList())
        assertEquals(true, parsed.separateKmpCompilationScheme)
        assertEquals(true, parsed.useMetadataOnIncrementalClasspath)
    }

    /** BTA arguments are declared in companion objects, so the property annotations are read via Kotlin reflection. */
    private fun isRemoved(key: Any, id: String): Boolean {
        val property = key.javaClass.enclosingClass?.kotlin?.companionObject?.declaredMemberProperties?.singleOrNull { it.name == id }
            ?: error("BTA argument $id is not declared in a companion object")
        return property.annotations.any { it.annotationClass.java.name == REMOVED_COMPILER_ARGUMENT_ANNOTATION }
    }

    private fun BtaArgumentLevel.keyValueType(id: String): java.lang.reflect.Type? {
        val ownerClass = argumentKeyById(id).javaClass.enclosingClass ?: return null
        val field = ownerClass.fields.singleOrNull { Modifier.isStatic(it.modifiers) && it.name == id } ?: return null
        return (field.genericType as? ParameterizedType)?.actualTypeArguments?.single()
    }

    /** Returns a value of the simple type [type], or `null` for complex types not supported by the converter by design. */
    private fun sampleValueOf(type: java.lang.reflect.Type): Any? {
        fun element(elementType: java.lang.reflect.Type): Any? = when (elementType) {
            String::class.java -> "value"
            Path::class.java -> Paths.get("value").toAbsolutePath()
            else -> null
        }
        return when (type) {
            Boolean::class.javaObjectType -> true
            Int::class.javaObjectType -> 1
            String::class.java -> "value"
            Path::class.java -> Paths.get("value").toAbsolutePath()
            Array<String>::class.java -> arrayOf("value")
            is Class<*> -> if (type.isEnum) type.enumConstants.first() else null
            is ParameterizedType -> if (type.rawType == List::class.java) {
                element(type.actualTypeArguments.single())?.let { listOf(it) }
            } else {
                null
            }
            else -> null
        }
    }
}
