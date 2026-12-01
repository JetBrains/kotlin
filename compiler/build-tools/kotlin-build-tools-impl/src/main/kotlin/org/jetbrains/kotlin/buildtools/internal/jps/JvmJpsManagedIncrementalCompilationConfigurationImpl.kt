/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(InternalBuildToolsApi::class)

package org.jetbrains.kotlin.buildtools.internal.jps

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.jetbrains.kotlin.buildtools.api.DelicateBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.jps.InternalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.jps.jvm.JvmJpsManagedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.CompilerIncrementalCache
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.CompilerIncrementalCompilationComponents
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.CompilerTargetId
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.trackers.*
import org.jetbrains.kotlin.buildtools.api.jvm.JvmIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.trackers.CompilerLookupTracker
import org.jetbrains.kotlin.buildtools.internal.*
import org.jetbrains.kotlin.buildtools.internal.cri.CompilerReferenceIndexCollector
import org.jetbrains.kotlin.buildtools.internal.daemon.EnumWhenVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.FileMappingVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.ImportVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.InlineConstVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.LookupMessageVisitor
import org.jetbrains.kotlin.buildtools.internal.daemon.cast
import org.jetbrains.kotlin.buildtools.internal.daemon.throwPropertyNotFound
import org.jetbrains.kotlin.buildtools.internal.jps.incremental.CompilerIncrementalCompilationComponentsAdapter
import org.jetbrains.kotlin.buildtools.internal.jps.incremental.IncrementalCompilationComponentsAdapter
import org.jetbrains.kotlin.buildtools.internal.jps.incremental.trackers.*
import org.jetbrains.kotlin.buildtools.internal.jvm.operations.JvmCompilationOperationImpl
import org.jetbrains.kotlin.buildtools.internal.trackers.LookupTrackerAdapter
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorWithDiagnosticId
import org.jetbrains.kotlin.config.Services
import org.jetbrains.kotlin.daemon.common.CompilationOptions
import org.jetbrains.kotlin.daemon.common.CompileService
import org.jetbrains.kotlin.daemon.common.CompilerCallbackServicesFacade
import org.jetbrains.kotlin.daemon.common.CompilerMode
import org.jetbrains.kotlin.daemon.common.CompilerServicesFacadeBase
import org.jetbrains.kotlin.daemon.common.RemoteIncrementalCompilationComponentsClient
import org.jetbrains.kotlin.daemon.common.serialization.DeduplicatingMessageReportingLookupTracker
import org.jetbrains.kotlin.daemon.common.serialization.HasSerializationHooks
import org.jetbrains.kotlin.daemon.common.serialization.Message
import org.jetbrains.kotlin.daemon.common.serialization.MessageVisitor
import org.jetbrains.kotlin.incremental.components.*
import org.jetbrains.kotlin.load.kotlin.incremental.components.IncrementalCompilationComponents
import org.jetbrains.kotlin.progress.CompilationCanceledStatus
import java.nio.file.Path

/**
 * Marks a client-managed incremental compilation configuration, so that it can be recognized without mentioning any
 * `kotlin-build-tools-api-jps` type.
 *
 * That module is an optional dependency of this one: it is on the classpath only for consumers that use the JPS part of the API. Loading any
 * of its types when it is absent fails with a [NoClassDefFoundError], and so does loading
 * [JvmJpsManagedIncrementalCompilationConfigurationImpl], which implements its interfaces. This marker is declared here instead, where it is
 * always available, and only that class implements it, so an instance can exist only if api-jps is on the classpath.
 *
 * Therefore this declaration must not reference anything from `kotlin-build-tools-api-jps`.
 */
internal interface JvmClientManagedIncrementalCompilationConfiguration : JvmIncrementalCompilationConfiguration

@OptIn(DelicateBuildToolsApi::class)
internal fun JvmClientManagedIncrementalCompilationConfiguration.getClientManagedIncrementalCompilationOptions(
    reportCategories: Array<Int>,
    reportSeverity: Int,
): CompilationOptions {
    check(this is JvmJpsManagedIncrementalCompilationConfigurationImpl) {
        "Unexpected JPS incremental compilation configuration: ${this::class}. It must be an instance of JvmJpsManagedIncrementalCompilationConfigurationImpl."
    }

    return CompilationOptions(
        CompilerMode.JPS_COMPILER,
        CompileService.TargetPlatform.JVM,
        reportCategories,
        reportSeverity,
        requestedCompilationResults = emptyArray()
    )
}

@OptIn(DelicateBuildToolsApi::class, InternalBuildToolsApi::class)
context(operation: JvmCompilationOperationImpl)
internal fun JvmClientManagedIncrementalCompilationConfiguration.createCompilerServicesFacadeBase(
    logger: KotlinLogger,
    messageCollector: MessageCollectorWithDiagnosticId,
    compilationCanceledStatus: CompilationCanceledStatus,
): CompilerServicesFacadeBase {
    check(this is JvmJpsManagedIncrementalCompilationConfigurationImpl) {
        "Unexpected JPS incremental compilation configuration: ${this::class}. It must be an instance of JvmJpsManagedIncrementalCompilationConfigurationImpl."
    }

    val lookupTracker = lookupTracker?.let { tracker ->
        if (operation.lookupTracker != null) {
            logger.warn(
                "A lookup tracker is set both as BaseCompilationOperation.LOOKUP_TRACKER and as " +
                        "JvmJpsManagedIncrementalCompilationConfiguration.LOOKUP_TRACKER. " +
                        "The latter takes precedence."
            )
        }

        LookupTrackerAdapter(tracker)
    } ?: operation.lookupTracker?.let(::LookupTrackerAdapter)

    return JpsManagedCompilerServicesWithResultsFacade(
        messageCollector,
        incrementalCompilationComponents = IncrementalCompilationComponentsAdapter(incrementalCompilationComponents),
        lookupTracker = lookupTracker,
        inlineConstTracker = inlineConstTracker?.let(::InlineConstTrackerAdapter),
        enumWhenTracker = enumWhenTracker?.let(::EnumWhenTrackerAdapter),
        importTracker = importTracker?.let(::ImportTrackerAdapter),
        icFileMappingTracker = fileMappingTracker?.let(::FileMappingTrackerAdapter),
        compilationCanceledStatus = compilationCanceledStatus
    )
}

@OptIn(DelicateBuildToolsApi::class, InternalBuildToolsApi::class)
context(serviceBuilder: Services.Builder, operation: JvmCompilationOperationImpl)
internal fun JvmClientManagedIncrementalCompilationConfiguration.registerPlatformServices(logger: KotlinLogger) {
    check(this is JvmJpsManagedIncrementalCompilationConfigurationImpl) {
        "Unexpected JPS incremental compilation configuration: ${this::class}. It must be an instance of JvmJpsManagedIncrementalCompilationConfigurationImpl."
    }

    serviceBuilder.register(
        IncrementalCompilationComponents::class.java,
        IncrementalCompilationComponentsAdapter(this.incrementalCompilationComponents),
    )

    val lookupTracker = lookupTracker?.let { tracker ->
        if (operation.lookupTracker != null) {
            logger.warn(
                "A lookup tracker is set both as BaseCompilationOperation.LOOKUP_TRACKER and as " +
                        "JvmJpsManagedIncrementalCompilationConfiguration.LOOKUP_TRACKER. The latter takes precedence."
            )
        }

        LookupTrackerAdapter(tracker)
    }
    val fileMappingTracker = fileMappingTracker?.let(::FileMappingTrackerAdapter)
    val compilerReferenceIndexCollector = createCompilerReferenceIndexCollector(
        lookupTracker ?: operation.lookupTracker?.let(::LookupTrackerAdapter),
        fileMappingTracker,
    )

    (compilerReferenceIndexCollector?.lookupTracker ?: lookupTracker)?.let { tracker ->
        serviceBuilder.register(LookupTracker::class.java, tracker)
    }
    (compilerReferenceIndexCollector?.fileMappingTracker ?: fileMappingTracker)?.let { tracker ->
        serviceBuilder.register(ICFileMappingTracker::class.java, tracker)
    }
    // Lets [org.jetbrains.kotlin.buildtools.internal.BaseCompilationOperationImpl] write the index after a successful
    // compilation; the compiler never reads it
    compilerReferenceIndexCollector?.let { collector ->
        serviceBuilder.register(CompilerReferenceIndexCollector::class.java, collector)
    }

    importTracker?.let { tracker ->
        serviceBuilder.register(ImportTracker::class.java, ImportTrackerAdapter(tracker))
    }
    enumWhenTracker?.let { tracker ->
        serviceBuilder.register(EnumWhenTracker::class.java, EnumWhenTrackerAdapter(tracker))
    }
    inlineConstTracker?.let { tracker ->
        serviceBuilder.register(InlineConstTracker::class.java, InlineConstTrackerAdapter(tracker))
    }
}

context(operation: JvmCompilationOperationImpl)
private fun createCompilerReferenceIndexCollector(
    lookupTracker: LookupTracker?,
    fileMappingTracker: ICFileMappingTracker?,
): CompilerReferenceIndexCollector? {
    val directory = operation.compilerRefIndexConfiguration?.outputDirectory ?: return null
    return CompilerReferenceIndexCollector(
        directory,
        lookupTrackerDelegate = lookupTracker ?: LookupTracker.DO_NOTHING,
        fileMappingTrackerDelegate = fileMappingTracker ?: ICFileMappingTracker.DoNothing,
    )
}

private object CompilerIncrementalCompilationComponentsPlaceholder : CompilerIncrementalCompilationComponents {
    override fun getIncrementalCache(target: CompilerTargetId): CompilerIncrementalCache {
        error("Placeholder only for serialization")
    }
}

@DelicateBuildToolsApi
@OptIn(InternalBuildToolsApi::class)
@Serializable
internal class JvmJpsManagedIncrementalCompilationConfigurationImpl private constructor() :
    JvmJpsManagedIncrementalCompilationConfiguration,
    JvmJpsManagedIncrementalCompilationConfiguration.Builder,
    JvmClientManagedIncrementalCompilationConfiguration,
    DeepCopyable<JvmJpsManagedIncrementalCompilationConfigurationImpl>,
    HasSerializationHooks {

    @Transient
    override var incrementalCompilationComponents: CompilerIncrementalCompilationComponents =
        CompilerIncrementalCompilationComponentsPlaceholder

    constructor(incrementalCompilationComponents: CompilerIncrementalCompilationComponents) : this() {
        this.incrementalCompilationComponents = incrementalCompilationComponents
    }

    private constructor(other: JvmJpsManagedIncrementalCompilationConfigurationImpl) : this(other.incrementalCompilationComponents) {
        lookupTracker = other.lookupTracker
        fileMappingTracker = other.fileMappingTracker
        enumWhenTracker = other.enumWhenTracker
        importTracker = other.importTracker
        inlineConstTracker = other.inlineConstTracker
    }

    override fun beforeSerialization(logger: KotlinLogger): List<MessageVisitor> = buildList {
        lookupTracker?.let { add(LookupMessageVisitor(it)) }
        fileMappingTracker?.let { add(FileMappingVisitor(it)) }
        enumWhenTracker?.let { add(EnumWhenVisitor(it)) }
        importTracker?.let { add(ImportVisitor(it)) }
        inlineConstTracker?.let { add(InlineConstVisitor(it)) }
    }

    override fun afterDeserialization(
        messageReporter: (Message) -> Unit,
        compilerFacade: CompilerServicesFacadeBase?,
        onCompilationFinished: (action: () -> Unit) -> Unit
    ) {
        if (hasLookupTracker) {
            lookupTracker =
                DeduplicatingMessageReportingLookupTracker(MessageReportingCompilerLookupTracker(messageReporter)).also { deduplicatingTracker ->
                    onCompilationFinished {
                        deduplicatingTracker.flush()
                    }
                }
        }
        if (hasFileMappingTracker) {
            fileMappingTracker = MessageReportingCompilerFileMappingTracker(messageReporter)
        }
        if (hasEnumWhenTracker) {
            enumWhenTracker = MessageReportingCompilerEnumWhenTracker(messageReporter)
        }
        if (hasImportTracker) {
            importTracker = MessageReportingCompilerImportTracker(messageReporter)
        }
        if (hasInlineConstTracker) {
            inlineConstTracker = MessageReportingCompilerInlineConstTracker(messageReporter)
        }
        @Suppress("DEPRECATION")
        if (compilerFacade is CompilerCallbackServicesFacade) {
            incrementalCompilationComponents =
                CompilerIncrementalCompilationComponentsAdapter(RemoteIncrementalCompilationComponentsClient(compilerFacade))
        }
    }

    override fun build(): JvmJpsManagedIncrementalCompilationConfiguration = deepCopy()

    override fun toBuilder(): JvmJpsManagedIncrementalCompilationConfiguration.Builder = deepCopy()

    override fun deepCopy(): JvmJpsManagedIncrementalCompilationConfigurationImpl =
        JvmJpsManagedIncrementalCompilationConfigurationImpl(this)

    @Suppress("UNCHECKED_CAST")
    @UseFromImplModuleRestricted
    override fun <V> get(key: JvmJpsManagedIncrementalCompilationConfiguration.Option<V>): V = when (key.id) {
        "LOOKUP_TRACKER" -> lookupTracker
        "FILE_MAPPING_TRACKER" -> fileMappingTracker
        "ENUM_WHEN_TRACKER" -> enumWhenTracker
        "IMPORT_TRACKER" -> importTracker
        "INLINE_CONST_TRACKER" -> inlineConstTracker
        else -> throwPropertyNotFound(key.id)
    } as V

    @UseFromImplModuleRestricted
    override fun <V> set(key: JvmJpsManagedIncrementalCompilationConfiguration.Option<V>, value: V) {
        checkOptionIsAvailableForVersion(key)
        when (key.id) {
            "LOOKUP_TRACKER" -> lookupTracker = value.cast()
            "FILE_MAPPING_TRACKER" -> fileMappingTracker = value.cast()
            "ENUM_WHEN_TRACKER" -> enumWhenTracker = value.cast()
            "IMPORT_TRACKER" -> importTracker = value.cast()
            "INLINE_CONST_TRACKER" -> inlineConstTracker = value.cast()
            else -> throwPropertyNotFound(key.id)
        }
    }

    @SerialName("LOOKUP_TRACKER")
    @Transient
    var lookupTracker: CompilerLookupTracker? = null
        set(value) {
            hasLookupTracker = value != null
            field = value
        }

    @SerialName("HAS_LOOKUP_TRACKER")
    private var hasLookupTracker: Boolean = false

    @SerialName("FILE_MAPPING_TRACKER")
    @Transient
    var fileMappingTracker: CompilerFileMappingTracker? = null
        set(value) {
            hasFileMappingTracker = value != null
            field = value
        }

    @SerialName("HAS_FILE_MAPPING_TRACKER")
    private var hasFileMappingTracker: Boolean = false

    @SerialName("ENUM_WHEN_TRACKER")
    @Transient
    var enumWhenTracker: CompilerEnumWhenTracker? = null
        set(value) {
            hasEnumWhenTracker = value != null
            field = value
        }

    @SerialName("HAS_ENUM_WHEN_TRACKER")
    private var hasEnumWhenTracker: Boolean = false

    @SerialName("IMPORT_TRACKER")
    @Transient
    var importTracker: CompilerImportTracker? = null
        set(value) {
            hasImportTracker = value != null
            field = value
        }

    @SerialName("HAS_IMPORT_TRACKER")
    private var hasImportTracker: Boolean = false

    @SerialName("INLINE_CONST_TRACKER")
    @Transient
    var inlineConstTracker: CompilerInlineConstTracker? = null
        set(value) {
            hasInlineConstTracker = value != null
            field = value
        }

    @SerialName("HAS_INLINE_CONST_TRACKER")
    private var hasInlineConstTracker: Boolean = false
}

private class MessageReportingCompilerFileMappingTracker(private val messageReporter: (Message) -> Unit) : CompilerFileMappingTracker {
    override fun recordSourceFilesToOutputFileMapping(
        sourceFilePaths: Collection<Path>,
        outputFilePath: Path,
    ) {
        messageReporter(
            Message.FileMappingTracker.RecordSourceFilesToOutputFileMapping(sourceFilePaths.toList(), outputFilePath)
        )
    }

    override fun recordSourceReferencedByCompilerPlugin(sourceFilePath: Path) {
        messageReporter(
            Message.FileMappingTracker.RecordSourceReferencedByCompilerPlugin(sourceFilePath)
        )
    }

    override fun recordOutputFileGeneratedForPlugin(outputFilePath: Path) {
        messageReporter(
            Message.FileMappingTracker.RecordOutputFileGeneratedForPlugin(outputFilePath)
        )
    }

    override fun recordSourceFileGeneratedForPlugin(sourceFilePath: Path) {
        messageReporter(
            Message.FileMappingTracker.RecordSourceFileGeneratedForPlugin(sourceFilePath)
        )
    }
}

private class MessageReportingCompilerEnumWhenTracker(private val messageReporter: (Message) -> Unit) : CompilerEnumWhenTracker {
    override fun report(whenExpressionFilePath: Path, enumClassFqName: String) {
        messageReporter(
            Message.EnumWhenTracker.Report(whenExpressionFilePath, enumClassFqName)
        )
    }
}

private class MessageReportingCompilerImportTracker(private val messageReporter: (Message) -> Unit) : CompilerImportTracker {
    override fun report(filePath: Path, importedFqName: String) {
        messageReporter(
            Message.ImportTracker.Report(filePath, importedFqName)
        )
    }
}

private class MessageReportingCompilerInlineConstTracker(private val messageReporter: (Message) -> Unit) : CompilerInlineConstTracker {
    override fun report(
        filePath: Path,
        owner: String,
        name: String,
        constType: String,
    ) {
        messageReporter(
            Message.InlineConstTracker.Report(filePath, owner, name, constType)
        )
    }
}
