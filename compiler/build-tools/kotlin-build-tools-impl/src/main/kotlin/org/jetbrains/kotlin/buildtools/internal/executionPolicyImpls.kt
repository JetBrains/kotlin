/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:UseSerializers(PathAsStringSerializer::class)
@file:OptIn(ExperimentalSerializationApi::class)

package org.jetbrains.kotlin.buildtools.internal

import kotlinx.serialization.*
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.internal.serializability.PathAsStringSerializer
import org.jetbrains.kotlin.buildtools.internal.arguments.absolutePathStringOrThrow
import org.jetbrains.kotlin.buildtools.internal.serializability.cast
import org.jetbrains.kotlin.buildtools.internal.serializability.throwPropertyNotFound
import org.jetbrains.kotlin.cli.common.CompilerSystemProperties
import org.jetbrains.kotlin.cli.common.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.isWindows
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.cli.plugins.extractPluginClasspathAndOptions
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.compilerRunner.KotlinCompilerRunnerUtils
import org.jetbrains.kotlin.config.KotlinCompilerVersion
import org.jetbrains.kotlin.daemon.client.CompileServiceSession
import org.jetbrains.kotlin.daemon.common.*
import org.jetbrains.kotlin.util.ServiceLoaderLite
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readText

@Serializable
internal object InProcessExecutionPolicyImpl : ExecutionPolicy.InProcess

internal sealed interface DaemonBasedExecutionPolicy {
    var shutdownDelayMillis: Long?
    var daemonRunDirPath: Path
    var logsPath: Path
    var logsFileSizeLimit: Long?
    var logsFileCountLimit: Int?

    fun getCommonDaemonOption(id: String): Any? = when (id) {
        "SHUTDOWN_DELAY_MILLIS" -> shutdownDelayMillis
        "DAEMON_RUN_DIR_PATH" -> daemonRunDirPath
        "LOGS_PATH" -> logsPath
        "LOGS_FILE_SIZE_LIMIT" -> logsFileSizeLimit
        "LOGS_FILE_COUNT_LIMIT" -> logsFileCountLimit
        else -> throwPropertyNotFound(id)
    }

    fun setCommonDaemonOption(id: String, value: Any?) {
        when (id) {
            "SHUTDOWN_DELAY_MILLIS" -> shutdownDelayMillis = value.cast()
            "DAEMON_RUN_DIR_PATH" -> daemonRunDirPath = value.cast()
            "LOGS_PATH" -> logsPath = value.cast()
            "LOGS_FILE_SIZE_LIMIT" -> logsFileSizeLimit = value.cast()
            "LOGS_FILE_COUNT_LIMIT" -> logsFileCountLimit = value.cast()
            else -> throwPropertyNotFound(id)
        }
    }
}

@Serializable
@ConsistentCopyVisibility
internal data class DaemonExecutionPolicyImpl private constructor(
    var jvmArguments: List<String>? = null,
    override var shutdownDelayMillis: Long? = null,
    @EncodeDefault
    override var daemonRunDirPath: Path = Path(DaemonOptions().runFilesPath),
    @EncodeDefault
    override var logsPath: Path = Path(DEFAULT_LOG_FILE_DIRECTORY),
    override var logsFileSizeLimit: Long? = DEFAULT_LOG_FILE_SIZE_LIMIT,
    override var logsFileCountLimit: Int? = DEFAULT_LOG_FILE_COUNT_LIMIT,
) : ExecutionPolicy.WithDaemon, ExecutionPolicy.WithDaemon.Builder,
    DeepCopyable<DaemonExecutionPolicyImpl>, DaemonBasedExecutionPolicy {

    internal constructor() : this(null)

    @Suppress("UNCHECKED_CAST")
    @UseFromImplModuleRestricted
    override fun <V> get(key: ExecutionPolicy.WithDaemon.Option<V>): V =
        (if (key.id == "JVM_ARGUMENTS") jvmArguments else getCommonDaemonOption(key.id)) as V

    @UseFromImplModuleRestricted
    override fun <V> set(key: ExecutionPolicy.WithDaemon.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        if (key.id == "JVM_ARGUMENTS") {
            jvmArguments = value.cast()
        } else {
            setCommonDaemonOption(key.id, value)
        }
    }

    override fun build(): ExecutionPolicy.WithDaemon = deepCopy()

    override fun toBuilder(): ExecutionPolicy.WithDaemon.Builder = deepCopy()

    override fun deepCopy(): DaemonExecutionPolicyImpl {
        return DaemonExecutionPolicyImpl(
            jvmArguments?.toList(),
            shutdownDelayMillis,
            daemonRunDirPath,
            logsPath,
            logsFileSizeLimit,
            logsFileCountLimit
        )
    }
}

private fun getCurrentClasspath() =
    (DaemonExecutionPolicyImpl::class.java.classLoader as URLClassLoader).urLs.map { transformUrlToFile(it) }

internal fun DaemonBasedExecutionPolicy.createCompilerId(): CompilerId = when (this) {
    is DaemonExecutionPolicyImpl -> CompilerId.makeCompilerId(getCurrentClasspath())
    is NativeImageDaemonExecutionPolicyImpl -> CompilerId.makeNativeImageCompilerId(
        dist.daemonExecutable.toFile(),
        KotlinCompilerVersion.VERSION,
        effectiveJdkHome,
    )
}

internal fun DaemonBasedExecutionPolicy.createDaemonConnection(
    logger: KotlinLogger,
    messageCollector: MessageCollectorWithDiagnosticId,
    sessionIsAliveFlagFile: Lazy<File>,
): CompileServiceSession? {
    val daemonLogOptions = DaemonLogOptions(
        logsPath = logsPath.absolutePathStringOrThrow(),
        logsFileSizeLimit = logsFileSizeLimit ?: 0,
        logsFileCountLimit = logsFileCountLimit ?: Int.MAX_VALUE,
    )
    Files.createDirectories(logsPath)

    val daemonRunFilesPath = daemonRunDirPath.absolutePathStringOrThrow()
    val daemonOptions = configureDaemonOptions(
        DaemonOptions().apply {
            shutdownDelayMillis?.let { shutdownDelay ->
                shutdownDelayMilliseconds = shutdownDelay
            }
            runFilesPath = daemonRunFilesPath
        }
    )

    val daemonJVMOptions = when (this) {
        is DaemonExecutionPolicyImpl -> {
            val customRunFilesPathProperty = "D${CompilerSystemProperties.COMPILE_DAEMON_CUSTOM_RUN_FILES_PATH_FOR_TESTS.property}="
            val additionalJvmArguments = listOf(customRunFilesPathProperty + daemonRunFilesPath) + jvmArguments.orEmpty()
            configureDaemonJVMOptions(
                inheritMemoryLimits = true, inheritOtherJvmOptions = false, inheritAdditionalProperties = true
            ).apply {
                jvmParams.addAll(additionalJvmArguments.filterExtractProps(mappers, "", restMapper))
            }
        }
        // Native image is not a JVM process, so it does not support JVM options. We can only configure max heap size.
        is NativeImageDaemonExecutionPolicyImpl -> configureDaemonJVMOptions(
            inheritMemoryLimits = true, inheritOtherJvmOptions = false, inheritAdditionalProperties = false
        ).apply {
            val userProvidedHeapValue = maxHeapSize
            maxMemory = when {
                userProvidedHeapValue != null -> userProvidedHeapValue
                NativeImageDaemonExecutionPolicyImpl.isHeapSizeWithinLimit(maxMemory) -> maxMemory
                else -> NativeImageDaemonExecutionPolicyImpl.DEFAULT_MAX_HEAP_SIZE
            }
            maxMetaspaceSize = ""
            reservedCodeCacheSize = ""
        }
    }

    return KotlinCompilerRunnerUtils.newDaemonConnection(
        createCompilerId(),
        clientIsAliveFile,
        sessionIsAliveFlagFile.value,
        messageCollector,
        logger.isDebugEnabled || System.getProperty("kotlin.daemon.debug.log")?.toBooleanStrictOrNull() ?: true,
        daemonJVMOptions = daemonJVMOptions,
        daemonOptions = daemonOptions,
        daemonLogOptions = daemonLogOptions,
    )?.also { compileServiceSession ->
        if (logger.isDebugEnabled) {
            compileServiceSession.compileService.getDaemonJVMOptions().takeIf { it.isGood }?.let { jvmOpts ->
                logger.debug("Kotlin compile daemon JVM options: ${jvmOpts.get().mappers.flatMap { it.toArgs("-") }}")
            }
        }
    }
}

@Serializable
internal data class NativeImageDistribution(val home: Path) {
    /**
     * The path of the native image daemon executable in the distribution.
     */
    val daemonExecutable: Path
        get() = home.resolve("bin").resolve(if (isWindows) "kotlin-daemon-native-image.exe" else "kotlin-daemon-native-image").absolute()

    /**
     * Path to the `compiler.version` file which is expected at the root of the native image distribution.
     */
    val versionFile: Path
        get() = home.resolve("compiler.version").absolute()

    /**
     * Ensure that the native image distribution corresponds to the expected layout.
     *
     * @return null if the distribution layout is valid, otherwise an error message describing the issue
     */
    fun verifyDistLayout(): String? = when {
        !daemonExecutable.exists() -> "Native image daemon executable not found at $daemonExecutable"
        !versionFile.exists() -> "Native image distribution version file not found at $versionFile"
        else -> versionFile.readText().trim().takeIf { it != KotlinCompilerVersion.VERSION }?.let { distVersion ->
            "Native image distribution at ${home.absolute()} has version $distVersion, " +
                    "but the expected version is ${KotlinCompilerVersion.VERSION}"
        }
    }

    companion object {
        /**
         * Compiler plugins supported by the native image mapped to their registrar classes,
         * keep in sync with `prepare/compiler-native-image/README.md#plugins`.
         */
        private val SUPPORTED_COMPILER_PLUGINS: Map<String, String> = mapOf(
            "allopen" to "org.jetbrains.kotlin.allopen.AllOpenComponentRegistrar",
            "assignment" to "org.jetbrains.kotlin.assignment.plugin.AssignmentComponentRegistrar",
            "Compose" to "androidx.compose.compiler.plugins.kotlin.ComposePluginRegistrar",
            "lombok" to "org.jetbrains.kotlin.lombok.LombokComponentRegistrar",
            "noarg" to "org.jetbrains.kotlin.noarg.NoArgComponentRegistrar",
            "power-assert" to "org.jetbrains.kotlin.powerassert.PowerAssertCompilerPluginRegistrar",
            "sam-with-receiver" to "org.jetbrains.kotlin.samWithReceiver.SamWithReceiverComponentRegistrar",
            "scripting" to "org.jetbrains.kotlin.scripting.compiler.plugin.ScriptingK2CompilerPluginRegistrar",
            "kotlinx-serialization" to "org.jetbrains.kotlinx.serialization.compiler.extensions.SerializationComponentRegistrar",
        )

        private val SUPPORTED_REGISTRARS: Set<String> = SUPPORTED_COMPILER_PLUGINS.values.toSet()

        /**
         * Returns a warning message if [arguments] contain compiler plugins that are not supported by the native image, otherwise null.
         *
         * Plugins are recognized by their [CompilerPluginRegistrar] implementations declared in the plugin classpath,
         * as the native image daemon loads them by these class names.
         */
        @OptIn(ExperimentalCompilerApi::class)
        fun unsupportedCompilerPluginsWarning(arguments: CommonCompilerArguments): String? {
            val pluginClasspath = arguments.pluginClasspaths.toList() +
                    extractPluginClasspathAndOptions(arguments.pluginConfigurations.asIterable()).flatMap { it.classpath }
            val unsupportedByClasspathEntry = pluginClasspath.distinct().associateWith { classpathEntry ->
                runCatching {
                    ServiceLoaderLite.findImplementations(CompilerPluginRegistrar::class.java, listOf(File(classpathEntry)))
                }.getOrDefault(emptySet()) - SUPPORTED_REGISTRARS
            }.filterValues { it.isNotEmpty() }
            if (unsupportedByClasspathEntry.isEmpty()) return null
            return buildString {
                appendLine("The following compiler plugins are not supported by the native image daemon, the compilation will likely fail:")
                unsupportedByClasspathEntry.forEach { [classpathEntry, registrars] ->
                    appendLine("  ${registrars.joinToString()} from $classpathEntry")
                }
                append("The native image daemon supports only a limited list of compiler plugins: ")
                append(SUPPORTED_COMPILER_PLUGINS.keys.joinToString())
                append(". Use the daemon or the in-process execution policy to compile with other compiler plugins.")
            }
        }
    }
}


internal sealed interface NativeImageBasedExecutionPolicy {
    val distPath: Path

    val dist: NativeImageDistribution
        get() = NativeImageDistribution(distPath)
}


@Serializable
internal data class NativeImageDaemonExecutionPolicyImpl(
    override val distPath: Path,
    var maxHeapSize: String? = null,
    var jdkHome: Path? = null,
    override var shutdownDelayMillis: Long? = null,
    @EncodeDefault
    override var daemonRunDirPath: Path = Path(DaemonOptions().runFilesPath),
    @EncodeDefault
    override var logsPath: Path = Path(DEFAULT_LOG_FILE_DIRECTORY),
    override var logsFileSizeLimit: Long? = DEFAULT_LOG_FILE_SIZE_LIMIT,
    override var logsFileCountLimit: Int? = DEFAULT_LOG_FILE_COUNT_LIMIT,
) : ExecutionPolicy.NativeImageDaemon, ExecutionPolicy.NativeImageDaemon.Builder,
    DeepCopyable<NativeImageDaemonExecutionPolicyImpl>, DaemonBasedExecutionPolicy, NativeImageBasedExecutionPolicy {

    @Suppress("UNCHECKED_CAST")
    @UseFromImplModuleRestricted
    override fun <V> get(key: ExecutionPolicy.NativeImageDaemon.Option<V>): V = when (key.id) {
        "MAX_HEAP_SIZE" -> maxHeapSize
        "JDK_HOME" -> jdkHome
        else -> getCommonDaemonOption(key.id)
    } as V

    @UseFromImplModuleRestricted
    override fun <V> set(key: ExecutionPolicy.NativeImageDaemon.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        when (key.id) {
            "MAX_HEAP_SIZE" -> {
                val heapSize: String? = value.cast()
                require(heapSize == null || heapSize.matches(heapSizeRegex)) {
                    "Invalid value for MAX_HEAP_SIZE: '$heapSize'. Expected a number optionally followed by 'k', 'm' or 'g', for example, '512m' or '4g'."
                }
                require(isHeapSizeWithinLimit(heapSize)) {
                    "Invalid value for MAX_HEAP_SIZE: '$heapSize'. Native images can't have max heap size greater than 32GB," +
                            " including the base image heap. Try setting a value up to 31g."
                }
                maxHeapSize = heapSize
            }
            "JDK_HOME" -> jdkHome = value.cast()
            else -> setCommonDaemonOption(key.id, value)
        }
    }

    override fun build(): ExecutionPolicy.NativeImageDaemon = deepCopy()

    override fun toBuilder(): ExecutionPolicy.NativeImageDaemon.Builder = deepCopy()

    override fun deepCopy(): NativeImageDaemonExecutionPolicyImpl = NativeImageDaemonExecutionPolicyImpl(
        distPath,
        maxHeapSize,
        jdkHome,
        shutdownDelayMillis,
        daemonRunDirPath,
        logsPath,
        logsFileSizeLimit,
        logsFileCountLimit,
    )

    val effectiveJdkHome: String
        get() = jdkHome?.absolutePathString() ?: CompilerSystemProperties.JAVA_HOME.safeValue

    fun jdkHomeMismatchWarning(arguments: CommonCompilerArguments): String? {
        val jvmArguments = arguments as? K2JVMCompilerArguments ?: return null
        if (jvmArguments.noJdk) return null
        val compilerJdkHome = jvmArguments.jdkHome ?: return null
        // -jdk-home that does not exist is reported by the compiler itself
        if (!Path(compilerJdkHome).exists()) return null
        if (Path(compilerJdkHome).normalized() == Path(effectiveJdkHome).normalized()) return null
        return "The '-jdk-home' compiler argument '$compilerJdkHome' is ignored because the native image daemon runs with the JDK '$effectiveJdkHome'. " +
                "Set the ${ExecutionPolicy.NativeImageDaemon::class.simpleName}.JDK_HOME option to compile against a different JDK."
    }

    private fun Path.normalized(): Path = absolute().normalize().toRealPath()

    fun verifyJdkHome(): String? {
        val home = jdkHome?.absolute() ?: return null
        val javaExecutable = home.resolve("bin").resolve(if (isWindows) "java.exe" else "java")
        return when {
            !home.isDirectory() -> "JDK home directory not found at $home"
            !javaExecutable.exists() -> "Invalid JDK home at $home: Java executable not found at $javaExecutable"
            !home.resolve("lib").resolve("modules").exists() && !home.resolve("jre").resolve("lib").resolve("rt.jar").exists() ->
                "Invalid JDK home at $home: neither 'lib/modules' (JDK 9+) nor 'jre/lib/rt.jar' (JDK 8) found"
            else -> null
        }
    }

    companion object {
        /**
         * Native images only have 32GB addressable memory, including the image itself. Therefore, the max heap size must be
         * less than (32g - base image). 31g is a safe value.
         */
        const val DEFAULT_MAX_HEAP_SIZE = "31g"
        private const val MAX_HEAP_SIZE_BYTES = 31L * 1024L * 1024L * 1024L

        private val heapSizeRegex = Regex("""(\d+)([kmgKMG]?)""")

        internal fun isHeapSizeWithinLimit(heapSize: String?): Boolean {
            if (heapSize == null) return true
            val match = heapSizeRegex.matchEntire(heapSize) ?: return false
            val amount = match.groupValues[1].toLongOrNull() ?: return false
            val multiplier = when (match.groupValues[2]) {
                "k", "K" -> 1024L
                "m", "M" -> 1024L * 1024L
                "g", "G" -> 1024L * 1024L * 1024L
                else -> 1L
            }
            return amount <= MAX_HEAP_SIZE_BYTES / multiplier
        }
    }
}
