/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.internal.daemon

import org.jetbrains.kotlin.buildtools.api.KotlinLogger
import org.jetbrains.kotlin.buildtools.api.jps.InternalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.trackers.CompilerEnumWhenTracker
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.trackers.CompilerFileMappingTracker
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.trackers.CompilerImportTracker
import org.jetbrains.kotlin.buildtools.api.jps.jvm.incremental.trackers.CompilerInlineConstTracker
import org.jetbrains.kotlin.buildtools.api.trackers.BuildMetricsCollector
import org.jetbrains.kotlin.buildtools.api.trackers.CompilerLookupTracker
import org.jetbrains.kotlin.buildtools.api.trackers.IcEventCollector
import org.jetbrains.kotlin.buildtools.internal.KotlinLoggerMessageCollectorAdapter
import org.jetbrains.kotlin.buildtools.internal.LogLevel
import org.jetbrains.kotlin.daemon.common.serialization.Message
import org.jetbrains.kotlin.daemon.common.serialization.MessageVisitor
import java.io.ByteArrayInputStream
import java.io.ObjectInputStream

internal class LogLineVisitor(private val logger: KotlinLogger) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.Logger.LogLine -> {
            val throwable = if (message.throwable != null) {
                try {
                    val ois = ObjectInputStream(ByteArrayInputStream(message.throwable))
                    ois.readObject() as Throwable
                } catch (e: Exception) {
                    logger.error("Failed to deserialize throwable", e)
                    null
                }
            } else null

            when (message.level) {
                LogLevel.ERROR.name -> logger.error(message.logLine, throwable)
                LogLevel.WARN.name -> logger.warn(message.logLine, throwable)
                LogLevel.LIFECYCLE.name -> logger.lifecycle(message.logLine)
                LogLevel.INFO.name -> logger.info(message.logLine)
                LogLevel.DEBUG.name -> logger.debug(message.logLine)
            }
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.Logger.LogLine::class.java)
}

internal class MetricsCollectorVisitor(private val metricsCollector: BuildMetricsCollector) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.CollectMetricMessage -> {
            metricsCollector.collectMetric(message.name, message.type, message.value)
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.CollectMetricMessage::class.java)
}

internal class CompilerMessageVisitor(private val logger: KotlinLoggerMessageCollectorAdapter) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.CompilerMessage.Report -> {
            logger.report(message.severity, message.message, message.location, message.diagnosticId)
            true
        }
        is Message.CompilerMessage.Clear -> {
            logger.clear()
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.CompilerMessage.Report::class.java, Message.CompilerMessage.Clear::class.java)
}

internal class LookupMessageVisitor(private val lookupTracker: CompilerLookupTracker) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.LookupTracker.Record -> {
            lookupTracker.recordLookup(message.filePath, message.scopeFqName, message.scopeKind, message.name)
            true
        }
        is Message.LookupTracker.Clear -> {
            lookupTracker.clear()
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.LookupTracker.Record::class.java, Message.LookupTracker.Clear::class.java)
}

internal class IcEventVisitor(private val icEventCollector: IcEventCollector) : MessageVisitor {
    override fun accept(message: Message): Boolean = when (message) {
        is Message.IcEventCollector.CollectEvents -> {
            icEventCollector.collectEvents(message.events)
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.IcEventCollector.CollectEvents::class.java)
}

@OptIn(InternalBuildToolsApi::class)
internal class FileMappingVisitor(private val tracker: CompilerFileMappingTracker) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.FileMappingTracker.RecordOutputFileGeneratedForPlugin -> {
            tracker.recordOutputFileGeneratedForPlugin(message.outputFilePath)
            true
        }
        is Message.FileMappingTracker.RecordSourceFileGeneratedForPlugin -> {
            tracker.recordSourceFileGeneratedForPlugin(message.sourceFilePath)
            true
        }
        is Message.FileMappingTracker.RecordSourceFilesToOutputFileMapping -> {
            tracker.recordSourceFilesToOutputFileMapping(message.sourceFilePaths, message.outputFilePath)
            true
        }
        is Message.FileMappingTracker.RecordSourceReferencedByCompilerPlugin -> {
            tracker.recordSourceReferencedByCompilerPlugin(message.sourceFilePath)
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(
            Message.FileMappingTracker.RecordOutputFileGeneratedForPlugin::class.java,
            Message.FileMappingTracker.RecordSourceFileGeneratedForPlugin::class.java,
            Message.FileMappingTracker.RecordSourceFilesToOutputFileMapping::class.java,
            Message.FileMappingTracker.RecordSourceReferencedByCompilerPlugin::class.java
        )
}

@OptIn(InternalBuildToolsApi::class)
internal class EnumWhenVisitor(private val tracker: CompilerEnumWhenTracker) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.EnumWhenTracker.Report -> {
            tracker.report(message.whenExpressionFilePath, message.enumClassFqName)
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.EnumWhenTracker.Report::class.java)
}

@OptIn(InternalBuildToolsApi::class)
internal class ImportVisitor(private val tracker: CompilerImportTracker) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.ImportTracker.Report -> {
            tracker.report(message.filePath, message.importedFqName)
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.ImportTracker.Report::class.java)
}

@OptIn(InternalBuildToolsApi::class)
internal class InlineConstVisitor(private val tracker: CompilerInlineConstTracker) : MessageVisitor {

    override fun accept(message: Message): Boolean = when (message) {
        is Message.InlineConstTracker.Report -> {
            tracker.report(message.filePath, message.owner, message.name, message.constType)
            true
        }
        else -> false
    }

    override val supportedMessageTypes: Set<Class<out Message>>
        get() = setOf(Message.InlineConstTracker.Report::class.java)
}
