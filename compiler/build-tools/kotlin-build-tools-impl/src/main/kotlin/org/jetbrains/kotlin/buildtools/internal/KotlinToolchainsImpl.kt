/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal

import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.buildtools.api.ProjectId.Companion.RandomProjectUUID
import org.jetbrains.kotlin.buildtools.api.abi.AbiValidationToolchain
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.konan.NativePlatformToolchain
import org.jetbrains.kotlin.buildtools.api.metadata.KotlinMetadataPlatformToolchain
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain
import org.jetbrains.kotlin.buildtools.internal.abi.AbiValidationToolchainImpl
import org.jetbrains.kotlin.buildtools.internal.classloading.LruClassLoadersCache
import org.jetbrains.kotlin.buildtools.internal.cri.CriToolchainImpl
import org.jetbrains.kotlin.buildtools.internal.js.JsPlatformToolchainImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.JvmPlatformToolchainImpl
import org.jetbrains.kotlin.buildtools.internal.konan.NativePlatformToolchainImpl
import org.jetbrains.kotlin.buildtools.internal.metadata.KotlinMetadataPlatformToolchainImpl
import org.jetbrains.kotlin.daemon.common.serialization.SerializationFormat
import org.jetbrains.kotlin.buildtools.internal.wasm.WasmPlatformToolchainImpl
import org.jetbrains.kotlin.config.KotlinCompilerVersion
import org.jetbrains.kotlin.daemon.common.serialization.SupportsNewDaemonMode
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import java.util.ServiceLoader
import java.util.concurrent.*

private const val DEFAULT_CLASSLOADERS_CACHE_SIZE = 10
private const val PROPERTY_CLASSLOADERS_CACHE_SIZE = "kotlin.buildtools.classloaders.cache.size"
private const val PROPERTY_DAEMON_LEGACY_MODE = "kotlin.buildtools.daemon.legacy.mode"
private const val PROPERTY_DAEMON_LEGACY_MODE_DEFAULT = false

internal class KotlinToolchainsImpl : KotlinToolchains {
    val toolchains: ConcurrentHashMap<Class<*>, KotlinToolchains.Toolchain> = ConcurrentHashMap()
    val classloadersCache = LruClassLoadersCache(
        System.getProperty(PROPERTY_CLASSLOADERS_CACHE_SIZE)?.toIntOrNull() ?: DEFAULT_CLASSLOADERS_CACHE_SIZE,
        this::class.java.classLoader
    )
    private val daemonLegacyMode = System.getProperty(PROPERTY_DAEMON_LEGACY_MODE)?.toBoolean() ?: PROPERTY_DAEMON_LEGACY_MODE_DEFAULT

    var executor: ExecutorService? = null

    override fun <T : KotlinToolchains.Toolchain> getToolchain(type: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return toolchains.computeIfAbsent(type) { type ->
            when (type) {
                JvmPlatformToolchain::class.java -> JvmPlatformToolchainImpl(getCompilerVersion())
                JsPlatformToolchain::class.java -> JsPlatformToolchainImpl(getCompilerVersion())
                WasmPlatformToolchain::class.java -> WasmPlatformToolchainImpl(getCompilerVersion())
                KotlinMetadataPlatformToolchain::class.java -> KotlinMetadataPlatformToolchainImpl(getCompilerVersion())
                NativePlatformToolchain::class.java -> NativePlatformToolchainImpl(getCompilerVersion())
                CriToolchain::class.java -> CriToolchainImpl()
                AbiValidationToolchain::class.java -> AbiValidationToolchainImpl()
                else -> throw unsupportedToolchainException(type)
            }
        } as T
    }

    private fun unsupportedToolchainException(type: Class<*>): IllegalStateException {
        val apiVersion = getBtaApiVersion()
        // Consumers on an older Build Tools API lack UnsupportedToolchainException, so they get the old exception
        if (apiVersion is BtaApiVersion.Exact && apiVersion.version >= KotlinToolingVersion(2, 5, 20, "snapshot")) {
            @Suppress("UNCHECKED_CAST")
            return UnsupportedToolchainException(type as Class<out KotlinToolchains.Toolchain>, getCompilerVersion())
        }
        return IllegalStateException("Unsupported platform toolchain type: $type.")
    }

    override fun createInProcessExecutionPolicy(): ExecutionPolicy.InProcess = InProcessExecutionPolicyImpl

    @Deprecated(
        "Use jvmCompilationOperationBuilder instead",
        replaceWith = ReplaceWith("jvmCompilationOperationBuilder(sources, destinationDirectory)"),
        level = DeprecationLevel.HIDDEN
    )
    fun createDaemonExecutionPolicy(): ExecutionPolicy.WithDaemon = DaemonExecutionPolicyImpl()

    override fun daemonExecutionPolicyBuilder(): ExecutionPolicy.WithDaemon.Builder = DaemonExecutionPolicyImpl()

    override fun getCompilerVersion(): String = KotlinCompilerVersion.VERSION

    override fun createBuildSession(): KotlinToolchains.BuildSession {
        return BuildSessionImpl(this, RandomProjectUUID(), classloadersCache, executor)
    }

    override fun setExecutorService(executor: ExecutorService) {
        this.executor = executor
    }

    private class BuildSessionImpl(
        override val kotlinToolchains: KotlinToolchainsImpl,
        override val projectId: ProjectId,
        val classloadersCache: LruClassLoadersCache,
        executor: ExecutorService? = null
    ) : KotlinToolchains.BuildSession {
        private val closeableGuard = CloseableGuard(this)
        private val sessionIsAliveFlagFile = lazy { createSessionIsAliveFlagFile() }
        private val defaultExecutorDelegate = lazy {
            Executors.newCachedThreadPool()
        }
        private val executor by lazy {
            executor ?: defaultExecutorDelegate.value
        }
        private val daemonConnectionRegistry = DaemonConnectionRegistry(sessionIsAliveFlagFile)

        /**
         * Pins the shared application environment to this session so it is reused across build operations and
         * disposed when the session ends (see [close]).
         *
         * Initialized lazily on the first in-process operation that uses the environment (see
         * [BuildOperationImpl.usesApplicationEnvironment]).
         */
        private val applicationEnvironmentPin: Lazy<AutoCloseable> = lazy {
            ApplicationEnvironmentPinProvider.create()
        }

        override fun <R> executeOperation(operation: BuildOperation<R>): R {
            closeableGuard.requireNotClosed()
            return executeOperation(operation, logger = null)
        }

        override fun <R> executeOperation(
            operation: BuildOperation<R>,
            executionPolicy: ExecutionPolicy,
            logger: KotlinLogger?,
        ): R {
            val logger = logger ?: DefaultKotlinLogger
            closeableGuard.requireNotClosed()
            check(operation is BuildOperationImpl<R>) { "Unknown operation type: ${operation::class.qualifiedName}" }
            val classloadersCacheWithLogger =
                classloadersCache.takeIf { operation.enableClassloaderCache }?.withLogger(logger)
            val executionContext = ExecutionContext(classloadersCacheWithLogger, daemonConnectionRegistry)

            val operationBody: Callable<R> = {
                operation.execute(
                    projectId,
                    executionPolicy,
                    logger,
                    executionContext
                )
            }
            return if (executionPolicy is ExecutionPolicy.InProcess) {
                // For an operation that uses the shared application environment, pin it just before, so that it is kept
                // alive for reuse by subsequent operations and only disposed when the session ends.
                if (operation.usesApplicationEnvironment) {
                    val _ = applicationEnvironmentPin.value
                }
                unwrapExecutionException(executor.submit(operationBody))
            } else {
                require(executionPolicy is DaemonExecutionPolicyImpl)
                if (operation is SupportsNewDaemonMode<*> && !kotlinToolchains.daemonLegacyMode) {
                    operation.executeInDaemon(projectId, executionPolicy, logger, executionContext)
                } else {
                    operationBody.call()
                }
            }
        }

        /**
         * Attempts to retrieve the result of the computation from the given `Future` instance.
         * If the computation threw an exception, unwraps and rethrows the underlying cause of the exception.
         */
        private fun <R> unwrapExecutionException(result: Future<R>): R {
            return try {
                result.get()
            } catch (e: ExecutionException) {
                throw e.cause ?: e
            }
        }

        override fun close() {
            closeableGuard.close {
                if (applicationEnvironmentPin.isInitialized()) {
                    applicationEnvironmentPin.value.close()
                }
                if (defaultExecutorDelegate.isInitialized()) {
                    defaultExecutorDelegate.value.shutdown()
                }
                if (sessionIsAliveFlagFile.isInitialized()) {
                    sessionIsAliveFlagFile.value.delete()
                }
                daemonConnectionRegistry.close()
            }
        }
    }

    companion object {
        internal fun getBtaApiVersion(): BtaApiVersion = try {
            BtaApiVersion.Exact(KotlinToolingVersion(KotlinToolchains.getVersion()))
        } catch (_: NoSuchMethodError) {
            BtaApiVersion.Before2_4_20
        }

        val serializer: SerializationFormat by lazy {
            ServiceLoader.load(SerializationFormat::class.java, KotlinToolchainsImpl::class.java.classLoader).singleOrNull()
                ?: error("The classpath contains zero or more than one implementation of SerializationFormat.")
        }
    }
}

internal sealed interface BtaApiVersion {
    object Before2_4_20 : BtaApiVersion
    class Exact(val version: KotlinToolingVersion) : BtaApiVersion
}

internal class ExecutionContext(
    val classloadersCache: LruClassLoadersCache?,
    val daemonConnectionRegistry: DaemonConnectionRegistry,
)
