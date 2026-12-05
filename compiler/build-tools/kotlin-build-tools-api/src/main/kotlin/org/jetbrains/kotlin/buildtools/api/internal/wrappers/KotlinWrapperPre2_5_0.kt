/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(ExperimentalBuildToolsApi::class, DelicateBuildToolsApi::class) @file:Suppress("DEPRECATION")

package org.jetbrains.kotlin.buildtools.api.internal.wrappers

import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.buildtools.api.arguments.*
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.js.operations.JsDtsGenerationOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsLinkingOperation
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.jvm.KaptConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.metadata.KotlinMetadataKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.metadata.KotlinMetadataPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmLinkingOperation
import java.io.ByteArrayOutputStream
import java.net.URL
import java.net.URLClassLoader
import java.nio.file.Path
import java.security.CodeSource
import java.util.concurrent.ConcurrentHashMap

/**
 * A wrapper class for `KotlinToolchains` to accommodate functionality
 * changes and compatibility adjustments for versions pre Kotlin 2.5.0.
 *
 * Delegates the majority of functionality to the `base` implementation,
 * while selectively overriding methods to either introduce new behavior
 * or adapt existing operations.
 *
 * @param base The base implementation of `KotlinToolchains` to wrap.
 */
@Suppress("ClassName")
internal class KotlinWrapperPre2_5_0(
    override val base: KotlinToolchains,
) : KotlinToolchains by base, KotlinToolchainsWrapper {

    override val implClassloader: ClassLoader by lazy { getImplClassloader() }

    @Suppress("UNCHECKED_CAST")
    override fun <T : KotlinToolchains.Toolchain> getToolchain(type: Class<T>): T = when (type) {
        JvmPlatformToolchain::class.java -> JvmPlatformToolchainWrapper(base.getToolchain(type))
        JsPlatformToolchain::class.java -> JsPlatformToolchainWrapper(base.getToolchain(type))
        WasmPlatformToolchain::class.java -> WasmPlatformToolchainWrapper(base.getToolchain(type))
        KotlinMetadataPlatformToolchain::class.java -> KotlinMetadataPlatformToolchainWrapper(base.getToolchain(type))
        else -> base.getToolchain(type)
    } as T

    override fun createBuildSession(): KotlinToolchains.BuildSession {
        return BuildSessionWrapper(this, base.createBuildSession())
    }

    class BuildSessionWrapper(override val kotlinToolchains: KotlinWrapperPre2_5_0, private val base: KotlinToolchains.BuildSession) :
        KotlinToolchains.BuildSession by base {
        override fun <R> executeOperation(operation: BuildOperation<R>): R {
            return this.executeOperation(operation, logger = null)
        }

        override fun <R> executeOperation(operation: BuildOperation<R>, executionPolicy: ExecutionPolicy, logger: KotlinLogger?): R {
            // Unwrap so the pre-2.4.0 executeOperation can handle its own type check
            val realOperation = if (operation is BuildOperationWrapper) operation.baseOperation else operation
            if (operation is JvmCompilationOperationWrapper) {
                operation.unknownExtraFlags.forEach { logger?.warn("Flag is not supported by this version of the compiler: '$it'.") }
            }
            return base.executeOperation(realOperation, executionPolicy, logger)
        }
    }

    private abstract class BuildOperationWrapper<R>(val baseOperation: BuildOperation<R>) : BuildOperation<R>

    private inner class JvmPlatformToolchainWrapper(private val base: JvmPlatformToolchain) : JvmPlatformToolchain by base {
        override fun jvmCompilationOperationBuilder(
            sources: List<Path>,
            destinationDirectory: Path,
        ): JvmCompilationOperation.Builder = JvmCompilationOperationBuilderWrapper(
            base.jvmCompilationOperationBuilder(sources, destinationDirectory),
        )

        override fun kaptCompilerPluginBuilder(
            kaptClasspath: List<Path>,
            stubsOutputDir: Path,
            annotationProcessorsClasspath: List<Path>
        ): KaptConfiguration.Builder {
            TODO("Only available starting from Kotlin compiler 2.5.0")
        }
    }

    private inner class JvmCompilationOperationBuilderWrapper(
        private val base: JvmCompilationOperation.Builder,
        unknownExtraFlags: Set<String> = emptySet(),
    ) : JvmCompilationOperation.Builder by base {
        override val compilerArguments: JvmCompilerArgumentsBuilderWrapper =
            JvmCompilerArgumentsBuilderWrapper(base.compilerArguments, unknownExtraFlags.toMutableSet())

        override fun build(): JvmCompilationOperation {
            return JvmCompilationOperationWrapper(
                base.build(),
                compilerArguments.unknownExtraFlags.toSet(),
            )
        }
    }

    private inner class JvmCompilationOperationWrapper(
        private val base: JvmCompilationOperation,
        val unknownExtraFlags: Set<String>,
    ) : JvmCompilationOperation by base, BuildOperationWrapper<CompilationResult>(base) {

        override fun toBuilder(): JvmCompilationOperation.Builder = JvmCompilationOperationBuilderWrapper(base.toBuilder(), unknownExtraFlags)
    }

    internal inner class JvmCompilerArgumentsBuilderWrapper(
        private val base: JvmCompilerArguments.Builder,
        val unknownExtraFlags: MutableSet<String> = mutableSetOf(),
    ) : JvmCompilerArguments.Builder by base {
        override fun applyCommandLineArguments(arguments: List<String>) {
            applyCommandLineArgumentsImpl(base, arguments, unknownExtraFlags)
        }
    }

    private inner class JsPlatformToolchainWrapper(private val base: JsPlatformToolchain) : JsPlatformToolchain by base {
        override fun jsKlibCompilationOperationBuilder(sources: List<Path>, destination: Path): JsKlibCompilationOperation.Builder =
            JsKlibCompilationOperationBuilderWrapper(base.jsKlibCompilationOperationBuilder(sources, destination))

        override fun jsLinkingOperationBuilder(klib: Path, destination: Path): JsLinkingOperation.Builder =
            JsLinkingOperationBuilderWrapper(base.jsLinkingOperationBuilder(klib, destination))

        override fun jsDtsGenerationOperationBuilder(klibs: List<Path>, outputDirectory: Path): JsDtsGenerationOperation.Builder {
            throw UnsupportedOperationException("JsDtsGenerationOperation is available from Kotlin compiler version 2.5.0")
        }
    }

    private inner class JsKlibCompilationOperationBuilderWrapper(private val base: JsKlibCompilationOperation.Builder) :
        JsKlibCompilationOperation.Builder by base {
        override val compilerArguments: JsCompilerKlibArguments.Builder = JsKlibCompilerArgumentsBuilderWrapper(base.compilerArguments)
        override fun build() = JsKlibCompilationOperationWrapper(base.build())
    }

    private inner class JsKlibCompilationOperationWrapper(private val base: JsKlibCompilationOperation) :
        JsKlibCompilationOperation by base,
        BuildOperationWrapper<CompilationResult>(base) {
        override fun toBuilder() = JsKlibCompilationOperationBuilderWrapper(base.toBuilder())
    }

    private inner class JsKlibCompilerArgumentsBuilderWrapper(private val base: JsCompilerKlibArguments.Builder) :
        JsCompilerKlibArguments.Builder by base {
        override fun applyCommandLineArguments(arguments: List<String>) = applyCommandLineArgumentsImpl(base, arguments)
    }

    private inner class JsLinkingOperationBuilderWrapper(private val base: JsLinkingOperation.Builder) :
        JsLinkingOperation.Builder by base {
        override val compilerArguments: JsCompilerLinkingArguments.Builder =
            JsLinkingCompilerArgumentsBuilderWrapper(base.compilerArguments)

        override fun build() = JsLinkingOperationWrapper(base.build())
    }

    private inner class JsLinkingOperationWrapper(private val base: JsLinkingOperation) : JsLinkingOperation by base,
        BuildOperationWrapper<CompilationResult>(base) {
        override fun toBuilder() = JsLinkingOperationBuilderWrapper(base.toBuilder())
    }

    private inner class JsLinkingCompilerArgumentsBuilderWrapper(private val base: JsCompilerLinkingArguments.Builder) :
        JsCompilerLinkingArguments.Builder by base {
        override fun applyCommandLineArguments(arguments: List<String>) = applyCommandLineArgumentsImpl(base, arguments)
    }

    private inner class WasmPlatformToolchainWrapper(private val base: WasmPlatformToolchain) : WasmPlatformToolchain by base {
        override fun wasmKlibCompilationOperationBuilder(sources: List<Path>, destination: Path): WasmKlibCompilationOperation.Builder =
            WasmKlibCompilationOperationBuilderWrapper(base.wasmKlibCompilationOperationBuilder(sources, destination))

        override fun wasmLinkingOperationBuilder(klib: Path, destination: Path): WasmLinkingOperation.Builder =
            WasmLinkingOperationBuilderWrapper(base.wasmLinkingOperationBuilder(klib, destination))
    }

    private inner class WasmKlibCompilationOperationBuilderWrapper(private val base: WasmKlibCompilationOperation.Builder) :
        WasmKlibCompilationOperation.Builder by base {
        override val compilerArguments: WasmCompilerKlibArguments.Builder = WasmKlibCompilerArgumentsBuilderWrapper(base.compilerArguments)
        override fun build() = WasmKlibCompilationOperationWrapper(base.build())
    }

    private inner class WasmKlibCompilationOperationWrapper(private val base: WasmKlibCompilationOperation) :
        WasmKlibCompilationOperation by base, BuildOperationWrapper<CompilationResult>(base) {
        override fun toBuilder() = WasmKlibCompilationOperationBuilderWrapper(base.toBuilder())
    }

    private inner class WasmKlibCompilerArgumentsBuilderWrapper(private val base: WasmCompilerKlibArguments.Builder) :
        WasmCompilerKlibArguments.Builder by base {
        override fun applyCommandLineArguments(arguments: List<String>) = applyCommandLineArgumentsImpl(base, arguments)
    }

    private inner class WasmLinkingOperationBuilderWrapper(private val base: WasmLinkingOperation.Builder) :
        WasmLinkingOperation.Builder by base {
        override val compilerArguments: WasmCompilerLinkingArguments.Builder =
            WasmLinkingCompilerArgumentsBuilderWrapper(base.compilerArguments)

        override fun build() = WasmLinkingOperationWrapper(base.build())
    }

    private inner class WasmLinkingOperationWrapper(private val base: WasmLinkingOperation) : WasmLinkingOperation by base,
        BuildOperationWrapper<CompilationResult>(base) {
        override fun toBuilder() = WasmLinkingOperationBuilderWrapper(base.toBuilder())
    }

    private inner class WasmLinkingCompilerArgumentsBuilderWrapper(private val base: WasmCompilerLinkingArguments.Builder) :
        WasmCompilerLinkingArguments.Builder by base {
        override fun applyCommandLineArguments(arguments: List<String>) = applyCommandLineArgumentsImpl(base, arguments)
    }

    private inner class KotlinMetadataPlatformToolchainWrapper(private val base: KotlinMetadataPlatformToolchain) :
        KotlinMetadataPlatformToolchain by base {
        override fun metadataKlibCompilationOperationBuilder(
            sources: List<Path>,
            destination: Path,
        ): KotlinMetadataKlibCompilationOperation.Builder =
            KotlinMetadataCompilationOperationBuilderWrapper(base.metadataKlibCompilationOperationBuilder(sources, destination))
    }

    private inner class KotlinMetadataCompilationOperationBuilderWrapper(private val base: KotlinMetadataKlibCompilationOperation.Builder) :
        KotlinMetadataKlibCompilationOperation.Builder by base {
        override val compilerArguments: MetadataArguments.Builder = KotlinMetadataCompilerArgumentsBuilderWrapper(base.compilerArguments)
        override fun build() = KotlinMetadataCompilationOperationWrapper(base.build())
    }

    private inner class KotlinMetadataCompilationOperationWrapper(private val base: KotlinMetadataKlibCompilationOperation) :
        KotlinMetadataKlibCompilationOperation by base, BuildOperationWrapper<CompilationResult>(base) {
        override fun toBuilder() = KotlinMetadataCompilationOperationBuilderWrapper(base.toBuilder())
    }

    private inner class KotlinMetadataCompilerArgumentsBuilderWrapper(private val base: MetadataArguments.Builder) :
        MetadataArguments.Builder by base {
        override fun applyCommandLineArguments(arguments: List<String>) = applyCommandLineArgumentsImpl(base, arguments)
    }

    private fun applyCommandLineArgumentsImpl(
        base: CommonCompilerArguments.Builder,
        arguments: List<String>,
        unknownExtraFlags: MutableSet<String> = mutableSetOf(),
    ) {
        val compilerArgs = base.build().toCompilerArguments()
        val compilerArgsClass = compilerArgs.javaClass
        val parseCommandLineArgumentsClass =
            implClassloader.loadClass("org.jetbrains.kotlin.buildtools.api.internal.backports.ParseCommandLineArgumentsKt")

        fun parseCommandLineArguments(arguments: List<String>, compilerArgs: Any, overrideArguments: Boolean): Any? {
            return parseCommandLineArgumentsClass.getMethod(
                "parseCommandLineArguments",
                List::class.java,
                compilerArgsClass.classLoader.loadClass("org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments"),
                Boolean::class.java
            ).invoke(null, arguments, compilerArgs, overrideArguments)
        }

        fun toArgumentStrings(compilerArgs: Any, shortArgumentKeys: Boolean, compactArgumentValues: Boolean): List<String> {
            val clazz = compilerArgsClass.classLoader.loadClass("org.jetbrains.kotlin.compilerRunner.ArgumentsToStrings")
            val methodName = "toArgumentStrings"
            val parameterClass = compilerArgsClass.classLoader.loadClass("org.jetbrains.kotlin.cli.common.arguments.CommonToolArguments")
            @Suppress("UNCHECKED_CAST")
            return (
                    // >= 2.4.20
                    clazz.getMethodOrNull(methodName, parameterClass, Boolean::class.java, Boolean::class.java, Boolean::class.java)
                        ?.invoke(null, compilerArgs, shortArgumentKeys, compactArgumentValues, true)
                    // < 2.4.20
                        ?: clazz.getMethod(methodName, parameterClass, Boolean::class.java, Boolean::class.java)
                            .invoke(null, compilerArgs, shortArgumentKeys, compactArgumentValues)
                    ) as List<String>
        }

        // validateArgumentsAllErrors(errors: ArgumentParseErrors?): List<String>
        fun validateArgumentsAllErrors(errors: Any?): List<String> {
            @Suppress("UNCHECKED_CAST")
            return parseCommandLineArgumentsClass.getMethod(
                "validateArgumentsAllErrors",
                implClassloader.loadClass("org.jetbrains.kotlin.buildtools.api.internal.backports.ArgumentParseErrors"),
            ).invoke(null, errors) as List<String>
        }

        fun extractUnknownExtraFlags(errors: Any?): List<String> {
            @Suppress("UNCHECKED_CAST")
            return errors?.let { it.javaClass.getMethod("getUnknownExtraFlags").invoke(it) as List<String> }.orEmpty()
        }

        val containsAnyPluginsRelatedArguments = setOf(
            "-Xplugin", "-P", "-Xcompiler-plugin-order"
        ).any { prefix -> arguments.any { it == prefix || it.startsWith("$prefix=") } }

        if (!containsAnyPluginsRelatedArguments) {
            // The caller is not setting any plugin-related arguments, so we need to clear the existing ones to avoid duplication.
            // If we didn't clear them here, they'd be set in `applyArgumentStrings` below and later _again_ from `this[COMPILER_PLUGINS]`
            // when running the compilation.
            compilerArgsClass.getMethod("setPluginClasspaths", Array<String>::class.java).invoke(compilerArgs, emptyArray<String>())
            compilerArgsClass.getMethod("setPluginOptions", Array<String>::class.java).invoke(compilerArgs, emptyArray<String>())
            compilerArgsClass.getMethod("setPluginOrderConstraints", Array<String>::class.java).invoke(compilerArgs, emptyArray<String>())
        }

        val errors = parseCommandLineArguments(arguments, compilerArgs, false)

        //propagate errors
        findArgumentValidationErrorsSet(base)?.let { argumentValidationErrors ->
            validateArgumentsAllErrors(errors).forEach { error -> argumentValidationErrors.add(error) }
        } ?: validateArgumentsAllErrors(errors).firstOrNull()?.let { throw CompilerArgumentsParseException(it) }

        unknownExtraFlags += extractUnknownExtraFlags(errors)

        @Suppress("UNCHECKED_CAST") val argumentStrings = toArgumentStrings(
            compilerArgs,
            shortArgumentKeys = false,

            compactArgumentValues = true
        )
        if (containsAnyPluginsRelatedArguments) {
            // The caller is overriding at least some plugin-related arguments, so we need to clear the existing ones, as it's
            // impossible to guess the new COMPILER_PLUGINS value from the arguments (the transformation is not reversible).
            // Later, inside `applyArgumentStrings` (below), COMPILER_PLUGINS will be set to the "RAW_PLUGIN_ID" value, indicating
            // that the raw values of compiler related arguments must be considered.
            try {
                base[CommonCompilerArguments.COMPILER_PLUGINS] = emptyList()
            } catch (_: Exception) {
                // some older compiler versions don't support COMPILER_PLUGINS
            }
        }
        base.applyArgumentStrings(argumentStrings)
    }
}

internal fun KotlinToolchainsWrapper.getImplClassloader(): ClassLoader =
    if (base is KotlinToolchainsWrapper) {
        (base as KotlinToolchainsWrapper).implClassloader
    } else {
        BackportsClassLoader(emptyArray(), base.javaClass.classLoader)
    }

private fun CommonCompilerArguments.toCompilerArguments(): Any {
    var current: Any = this
    while (true) {
        val arguments =
            // > 2.4.20
            current::class.java.declaredMethods.singleOrNull { it.name == "toCompilerArguments" && it.parameterCount == 0 }?.invoke(current)
            // < 2.4.20
                ?: current::class.java.declaredMethods.singleOrNull { it.name == "toCompilerArguments" && it.parameterCount == 1 }
                    ?.let { method ->
                        val arguments = method.parameterTypes[0].getDeclaredConstructor().newInstance()
                        unwrapInvocationTargetException { method.invoke(current, arguments) }
                        arguments
                    }
        if (arguments != null) return arguments
        current = current::class.java.getDeclaredField("base").also { it.isAccessible = true }.get(current)
    }
}

private fun findArgumentValidationErrorsSet(current: Any, currentClass: Class<*> = current::class.java): MutableSet<String>? {
    return try {
        @Suppress("UNCHECKED_CAST")
        currentClass.getDeclaredField("_argumentValidationErrors").also { it.isAccessible = true }.get(current) as MutableSet<String>
    } catch (_: Exception) {
        null
    } ?: try {
        findArgumentValidationErrorsSet(current::class.java.getDeclaredField("base").also { it.isAccessible = true }.get(current))
    } catch (_: Exception) {
        null
    } ?: currentClass.superclass?.let { superClass ->
        findArgumentValidationErrorsSet(current, superClass)
    }
}

private fun findErrors(current: Any, currentClass: Class<*> = current::class.java): Any? {
    return try {
        @Suppress("UNCHECKED_CAST")
        currentClass.getDeclaredField("errors").also { it.isAccessible = true }.get(current)
    } catch (_: Exception) {
        null
    } ?: try {
        currentClass.superclass?.let { superClass ->
            findErrors(current, superClass)
        }
    } catch (_: Exception) {
        null
    }
}

private fun Class<*>.getMethodOrNull(name: String, vararg parameterTypes: Class<*>) = try {
    getMethod(name, *parameterTypes)
} catch (_: NoSuchMethodException) {
    null
}

private class BackportsClassLoader(urls: Array<URL>, parent: ClassLoader) : URLClassLoader(urls, parent) {
    private val definedClasses = ConcurrentHashMap<String, Class<*>>()

    override fun loadClass(name: String): Class<*> {
        return if (name.startsWith("org.jetbrains.kotlin.buildtools.api.internal.backports.")) {
            definedClasses.computeIfAbsent(name) {
                val resourceName = name.replace(".", "/") + ".class"
                val resource = getResourceAsStream(resourceName) ?: error("Can't find resource file $resourceName")
                val byteArray = ByteArrayOutputStream().apply {
                    resource.copyTo(this)
                }.toByteArray()
                defineClass(
                    name,
                    byteArray,
                    0,
                    byteArray.size,
                    null as CodeSource?
                )
            }
        } else {
            super.loadClass(name)
        }
    }
}
