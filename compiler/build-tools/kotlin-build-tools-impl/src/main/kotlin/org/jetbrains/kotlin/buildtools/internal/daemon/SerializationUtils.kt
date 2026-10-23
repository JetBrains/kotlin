/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:UseSerializers(AbsolutePathAsStringSerializer::class)
@file:OptIn(ExperimentalSerializationApi::class)

package org.jetbrains.kotlin.buildtools.internal.daemon

import kotlinx.serialization.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.jetbrains.kotlin.buildtools.api.CompilationResult
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.SourcesChanges.*
import org.jetbrains.kotlin.buildtools.api.abi.KlibTargetId
import org.jetbrains.kotlin.buildtools.api.abi.KlibTargetType
import org.jetbrains.kotlin.buildtools.api.js.IncrementalModule
import org.jetbrains.kotlin.buildtools.api.jvm.AccessibleClassSnapshot
import org.jetbrains.kotlin.buildtools.api.jvm.InaccessibleClassSnapshot
import org.jetbrains.kotlin.buildtools.api.trackers.IcEvent
import org.jetbrains.kotlin.buildtools.internal.AccessibleClassSnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.ClasspathEntrySnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.CompilationStartedEvent
import org.jetbrains.kotlin.buildtools.internal.CompileIterationEvent
import org.jetbrains.kotlin.buildtools.internal.FileCompilationReasonBasic
import org.jetbrains.kotlin.buildtools.internal.InaccessibleClassSnapshotImpl
import org.jetbrains.kotlin.buildtools.internal.jvm.JvmSnapshotBasedIncrementalCompilationConfigurationImpl
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageLocation
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageLocationWithRange
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.daemon.common.serialization.AbsolutePathAsStringSerializer
import org.jetbrains.kotlin.incremental.classpathDiff.JavaClassSnapshot
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import java.nio.file.Path
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.reflect.typeOf
import org.jetbrains.kotlin.buildtools.api.jvm.AccessibleClassSnapshot as BtaAccessibleClassSnapshot
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshot as BtaClassSnapshot
import org.jetbrains.kotlin.buildtools.api.jvm.InaccessibleClassSnapshot as BtaInaccessibleClassSnapshot
import org.jetbrains.kotlin.buildtools.api.wasm.IncrementalModule as WasmIncrementalModule


@Suppress("UNCHECKED_CAST", "NOTHING_TO_INLINE")
internal inline fun <T> Any?.cast(): T = this as T

internal fun Any.throwPropertyNotFound(key: String): Nothing = error("Property with name $key not found in $this")

internal object CompilerMessageSourceLocationSerializer : KSerializer<CompilerMessageSourceLocation> {
    override val descriptor: SerialDescriptor = CompilerMessageSourceLocationSurrogate.serializer().descriptor

    override fun serialize(
        encoder: Encoder,
        value: CompilerMessageSourceLocation,
    ) {
        val surrogate = when (value) {
            is CompilerMessageLocation -> CompilerMessageSourceLocationSurrogate.CompilerMessageLocationSurrogate(
                path = value.path,
                line = value.line,
                column = value.column,
                lineContent = value.lineContent
            )
            is CompilerMessageLocationWithRange -> CompilerMessageSourceLocationSurrogate.CompilerMessageLocationWithRangeSurrogate(
                path = value.path,
                line = value.line,
                column = value.column,
                lineEnd = value.lineEnd,
                columnEnd = value.columnEnd,
                lineContent = value.lineContent
            )
            else -> error("Unexpected compiler message source location type: $value")
        }
        encoder.encodeSerializableValue(CompilerMessageSourceLocationSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): CompilerMessageSourceLocation {
        return when (val surrogate = decoder.decodeSerializableValue(CompilerMessageSourceLocationSurrogate.serializer())) {
            is CompilerMessageLocationSurrogate -> CompilerMessageLocation.create(
                path = surrogate.path,
                line = surrogate.line,
                column = surrogate.column,
                lineContent = surrogate.lineContent
            )!!
            is CompilerMessageLocationWithRangeSurrogate -> CompilerMessageLocationWithRange.create(
                path = surrogate.path,
                lineStart = surrogate.line,
                columnStart = surrogate.column,
                lineEnd = surrogate.lineEnd,
                columnEnd = surrogate.columnEnd,
                lineContent = surrogate.lineContent
            )!!
        }
    }
}

@Serializable
internal sealed interface CompilerMessageSourceLocationSurrogate {

    val path: String
    val line: Int
    val column: Int
    val lineEnd: Int get() = -1
    val columnEnd: Int get() = -1
    val lineContent: String?

    @Serializable
    data class CompilerMessageLocationSurrogate(
        override val path: String,
        override val line: Int,
        override val column: Int,
        override val lineContent: String?,
    ) : CompilerMessageSourceLocationSurrogate {
        constructor(from: CompilerMessageLocation) : this(
            from.path,
            from.line,
            from.column,
            from.lineContent
        )
    }

    @Serializable
    data class CompilerMessageLocationWithRangeSurrogate(
        override val path: String,
        override val line: Int,
        override val column: Int,
        override val lineEnd: Int,
        override val columnEnd: Int,
        override val lineContent: String?,
    ) : CompilerMessageSourceLocationSurrogate {
        constructor(from: CompilerMessageLocationWithRange) : this(
            from.path,
            from.line,
            from.column,
            from.lineEnd,
            from.columnEnd,
            from.lineContent
        )
    }
}

// region Jvm IC
internal object ClasspathEntrySnapshotSerializer : KSerializer<ClasspathEntrySnapshotImpl> {
    override val descriptor: SerialDescriptor = buildClassSerialDescriptor(ClasspathEntrySnapshotImpl::class.java.name)

    override fun serialize(encoder: Encoder, value: ClasspathEntrySnapshotImpl) {
        val surrogateMap =
            value.classSnapshots.mapValues { entry ->
                when (val snapshot = entry.value) {
                    is AccessibleClassSnapshot -> AccessibleClassSnapshotImpl(snapshot.classAbiHash)
                    is InaccessibleClassSnapshot -> InaccessibleClassSnapshotImpl
                }
            }

        encoder.encodeSerializableValue(serializer(typeOf<Map<String, BtaClassSnapshot>>()), surrogateMap)
    }

    override fun deserialize(decoder: Decoder): ClasspathEntrySnapshotImpl {
        val surrogateMap: Map<String, BtaClassSnapshot> = decoder.decodeSerializableValue(serializer())
        val originMap = LinkedHashMap<String, org.jetbrains.kotlin.incremental.classpathDiff.ClassSnapshot>(surrogateMap.size)
        for (entry in surrogateMap) {
            val path = entry.key
            val snapshotSurrogate = entry.value
            originMap[path] = when (snapshotSurrogate) {
                is AccessibleClassSnapshot -> {
                    val classId = ClassId(
                        FqName(path.substringBeforeLast("/", "").replace("/", ".")),
                        FqName(path.substringAfterLast("/").removeSuffix(".class")),
                        false
                    )
                    JavaClassSnapshot(classId, snapshotSurrogate.classAbiHash, null, emptyList())
                }
                is BtaInaccessibleClassSnapshot -> org.jetbrains.kotlin.incremental.classpathDiff.InaccessibleClassSnapshot
            }
        }
        return ClasspathEntrySnapshotImpl(org.jetbrains.kotlin.incremental.classpathDiff.ClasspathEntrySnapshot(originMap))
    }
}

@Serializer(forClass = BtaAccessibleClassSnapshot::class)
public object BtaAccessibleClassSnapshotSerializer

@Serializer(forClass = BtaInaccessibleClassSnapshot::class)
public object BtaInaccessibleClassSnapshotSerializer

@Serializer(forClass = BtaClassSnapshot::class)
public object BtaClassSnapshotSerializer

@Serializable
private sealed interface SourcesChangesSurrogate {
    @Serializable
    @SerialName("Unknown")
    object Unknown : SourcesChangesSurrogate

    @Serializable
    @SerialName("ToBeCalculated")
    object ToBeCalculated : SourcesChangesSurrogate

    @Serializable
    @SerialName("Known")
    class Known(
        val modifiedFiles: List<Path>,
        val removedFiles: List<Path>,
    ) : SourcesChangesSurrogate
}

internal object SourcesChangesSerializer : KSerializer<SourcesChanges> {
    override val descriptor: SerialDescriptor = SourcesChangesSurrogate.serializer().descriptor

    override fun serialize(encoder: Encoder, value: SourcesChanges) {
        val surrogate = when (value) {
            is Unknown -> SourcesChangesSurrogate.Unknown
            is ToBeCalculated -> SourcesChangesSurrogate.ToBeCalculated
            is Known -> SourcesChangesSurrogate.Known(
                value.modifiedFiles.map { it.toPath() },
                value.removedFiles.map { it.toPath() }
            )
        }
        encoder.encodeSerializableValue(SourcesChangesSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): SourcesChanges {
        return when (val surrogate = decoder.decodeSerializableValue(SourcesChangesSurrogate.serializer())) {
            is SourcesChangesSurrogate.Unknown -> Unknown
            is SourcesChangesSurrogate.ToBeCalculated -> ToBeCalculated
            is SourcesChangesSurrogate.Known -> Known(
                surrogate.modifiedFiles.map(Path::toFile),
                surrogate.removedFiles.map(Path::toFile)
            )
        }
    }
}

@Serializable
private class JvmSnapshotBasedIncrementalCompilationConfigurationImplSurrogate(
    val workingDirectory: Path,
    @Serializable(with = SourcesChangesSerializer::class)
    val sourcesChanges: SourcesChanges,
    val dependenciesSnapshotFiles: List<Path>,
    val shrunkClasspathSnapshot: Path,
    val preciseJavaTracking: Boolean = false,
    val assuredNoClasspathSnapshotChanges: Boolean = false,
    val useFirRunner: Boolean = false,
    val enableErrorRecoveryRound: Boolean = true,
    val rootProjectDir: Path? = null,
    val moduleBuildDir: Path? = null,
    val backupClasses: Boolean = false,
    val keepIcCachesInMemory: Boolean = false,
    val forceRecompilation: Boolean = false,
    val outputDirs: Set<Path>? = null,
    val unsafeIncrementalCompilationForMultiplatform: Boolean = false,
    val monotonousIncrementalCompileSetExpansion: Boolean = true,
    val trackConfigurationInputs: Boolean = false,
)

@Suppress("DEPRECATION_ERROR")
internal object JvmSnapshotBasedIncrementalCompilationConfigurationImplSerializer :
    KSerializer<JvmSnapshotBasedIncrementalCompilationConfigurationImpl> {
    override val descriptor: SerialDescriptor =
        JvmSnapshotBasedIncrementalCompilationConfigurationImplSurrogate.serializer().descriptor

    override fun serialize(encoder: Encoder, value: JvmSnapshotBasedIncrementalCompilationConfigurationImpl) {
        val surrogate = JvmSnapshotBasedIncrementalCompilationConfigurationImplSurrogate(
            workingDirectory = value.workingDirectory,
            sourcesChanges = value.sourcesChanges,
            dependenciesSnapshotFiles = value.dependenciesSnapshotFiles,
            shrunkClasspathSnapshot = value.shrunkClasspathSnapshot,
            preciseJavaTracking = value.preciseJavaTracking,
            assuredNoClasspathSnapshotChanges = value.assuredNoClasspathSnapshotChanges,
            useFirRunner = value.useFirRunner,
            enableErrorRecoveryRound = value.enableErrorRecoveryRound,
            rootProjectDir = value.rootProjectDir,
            moduleBuildDir = value.moduleBuildDir,
            backupClasses = value.backupClasses,
            keepIcCachesInMemory = value.keepIcCachesInMemory,
            forceRecompilation = value.forceRecompilation,
            outputDirs = value.outputDirs,
            unsafeIncrementalCompilationForMultiplatform = value.unsafeIncrementalCompilationForMultiplatform,
            monotonousIncrementalCompileSetExpansion = value.monotonousIncrementalCompileSetExpansion,
            trackConfigurationInputs = value.trackConfigurationInputs,
        )
        encoder.encodeSerializableValue(JvmSnapshotBasedIncrementalCompilationConfigurationImplSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): JvmSnapshotBasedIncrementalCompilationConfigurationImpl {
        val surrogate = decoder.decodeSerializableValue(JvmSnapshotBasedIncrementalCompilationConfigurationImplSurrogate.serializer())
        return JvmSnapshotBasedIncrementalCompilationConfigurationImpl(
            workingDirectory = surrogate.workingDirectory,
            sourcesChanges = surrogate.sourcesChanges,
            dependenciesSnapshotFiles = surrogate.dependenciesSnapshotFiles,
            shrunkClasspathSnapshot = surrogate.shrunkClasspathSnapshot,
        ).apply {
            preciseJavaTracking = surrogate.preciseJavaTracking
            assuredNoClasspathSnapshotChanges = surrogate.assuredNoClasspathSnapshotChanges
            useFirRunner = surrogate.useFirRunner
            enableErrorRecoveryRound = surrogate.enableErrorRecoveryRound
            rootProjectDir = surrogate.rootProjectDir
            moduleBuildDir = surrogate.moduleBuildDir
            backupClasses = surrogate.backupClasses
            keepIcCachesInMemory = surrogate.keepIcCachesInMemory
            forceRecompilation = surrogate.forceRecompilation
            outputDirs = surrogate.outputDirs
            unsafeIncrementalCompilationForMultiplatform = surrogate.unsafeIncrementalCompilationForMultiplatform
            monotonousIncrementalCompileSetExpansion = surrogate.monotonousIncrementalCompileSetExpansion
            trackConfigurationInputs = surrogate.trackConfigurationInputs
        }
    }
}
// endregion

// region IC events
internal object IcEventSerializer : KSerializer<IcEvent> {
    override val descriptor: SerialDescriptor = IcEventSurrogate.serializer().descriptor

    override fun serialize(
        encoder: Encoder,
        value: IcEvent,
    ) {
        val surrogate = when (value) {
            is IcEvent.CompilationStarted -> IcEventSurrogate.CompilationStartedSurrogate(
                iteration = value.iteration,
                timestamp = value.timestamp,
                type = value.type,
                isIncremental = value.isIncremental,
                reason = value.reason,
            )
            is IcEvent.CompileIteration -> IcEventSurrogate.CompileIterationSurrogate(
                iteration = value.iteration,
                timestamp = value.timestamp,
                type = value.type,
                reasons = value.reasons.mapValues { entry -> entry.value.map { it.readableString } },
                exitCode = value.exitCode,
            )
            else -> error("Unexpected IC event type: $value")
        }
        encoder.encodeSerializableValue(IcEventSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): IcEvent {
        return when (val surrogate = decoder.decodeSerializableValue(IcEventSurrogate.serializer())) {
            is CompilationStartedSurrogate -> CompilationStartedEvent(
                isIncremental = surrogate.isIncremental,
                reason = surrogate.reason,
                type = surrogate.type,
                timestamp = surrogate.timestamp,
                iteration = surrogate.iteration,
            )
            is CompileIterationSurrogate -> CompileIterationEvent(
                reasons = surrogate.reasons.mapValues { entry ->
                    entry.value.map { FileCompilationReasonBasic(it) }
                },
                exitCode = surrogate.exitCode,
                type = surrogate.type,
                timestamp = surrogate.timestamp,
                iteration = surrogate.iteration,
            )
        }
    }
}

@Serializable
internal sealed interface IcEventSurrogate {

    val iteration: Int
    val timestamp: Long
    val type: String

    @Serializable
    data class CompilationStartedSurrogate(
        override val iteration: Int,
        override val timestamp: Long,
        override val type: String = "CompilationStarted",
        val isIncremental: Boolean,
        val reason: String?,
    ) : IcEventSurrogate {
        constructor(from: IcEvent.CompilationStarted) : this(
            from.iteration,
            from.timestamp,
            from.type,
            from.isIncremental,
            from.reason,
        )
    }

    @Serializable
    data class CompileIterationSurrogate(
        override val iteration: Int,
        override val timestamp: Long,
        override val type: String = "CompileIteration",
        val reasons: Map<String, List<String>>,
        val exitCode: String,
    ) : IcEventSurrogate {
        constructor(from: IcEvent.CompileIteration) : this(
            from.iteration,
            from.timestamp,
            from.type,
            from.reasons.mapValues { entry -> entry.value.map { it.readableString } },
            from.exitCode,
        )
    }
}
// endregion

// region JS IC
@Serializable
private class JsIncrementalModuleSurrogate(
    val name: String,
    val output: Path,
    val buildDir: Path,
    val buildHistoryDir: Path? = null,
)

internal object JsIncrementalModuleSerializer :
    KSerializer<IncrementalModule> {
    override val descriptor: SerialDescriptor =
        JsIncrementalModuleSurrogate.serializer().descriptor

    override fun serialize(encoder: Encoder, value: IncrementalModule) {
        val surrogate = JsIncrementalModuleSurrogate(
            name = value.name,
            output = value.output,
            buildDir = value.buildDir,
            buildHistoryDir = value.buildHistoryDir,
        )
        encoder.encodeSerializableValue(JsIncrementalModuleSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): IncrementalModule {
        val surrogate = decoder.decodeSerializableValue(JsIncrementalModuleSurrogate.serializer())
        return IncrementalModule(
            name = surrogate.name,
            output = surrogate.output,
            buildDir = surrogate.buildDir,
            buildHistoryDir = surrogate.buildHistoryDir,
        )
    }
}
// endregion

// region Wasm IC
@Serializable
private class WasmIncrementalModuleSurrogate(
    val name: String,
    val output: Path,
    val buildDir: Path,
    val buildHistoryDir: Path? = null,
)

internal object WasmIncrementalModuleSerializer :
    KSerializer<WasmIncrementalModule> {
    override val descriptor: SerialDescriptor =
        WasmIncrementalModuleSurrogate.serializer().descriptor

    override fun serialize(encoder: Encoder, value: WasmIncrementalModule) {
        val surrogate = WasmIncrementalModuleSurrogate(
            name = value.name,
            output = value.output,
            buildDir = value.buildDir,
            buildHistoryDir = value.buildHistoryDir,
        )
        encoder.encodeSerializableValue(WasmIncrementalModuleSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): WasmIncrementalModule {
        val surrogate = decoder.decodeSerializableValue(WasmIncrementalModuleSurrogate.serializer())
        return WasmIncrementalModule(
            name = surrogate.name,
            output = surrogate.output,
            buildDir = surrogate.buildDir,
            buildHistoryDir = surrogate.buildHistoryDir,
        )
    }
}
// endregion

// region BaseCompilationOperation
internal object CompilationResultSerializer : KSerializer<CompilationResult> {
    override val descriptor = PrimitiveSerialDescriptor("CompilationResult", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: CompilationResult) = encoder.encodeString(value.name)

    override fun deserialize(decoder: Decoder): CompilationResult = CompilationResult.valueOf(decoder.decodeString())
}
// endregion

@OptIn(ExperimentalAtomicApi::class)
internal object AtomicBooleanSerializer : KSerializer<AtomicBoolean> {
    override val descriptor = PrimitiveSerialDescriptor("AtomicBoolean", PrimitiveKind.BOOLEAN)

    override fun serialize(encoder: Encoder, value: AtomicBoolean) = encoder.encodeBoolean(value.load())

    override fun deserialize(decoder: Decoder): AtomicBoolean = AtomicBoolean(decoder.decodeBoolean())
}

// region ABI / BCV
@Serializable
private class KlibTargetIdSurrogate(
    val targetType: KlibTargetType,
    val customizedName: String,
)

internal object KlibTargetIdSerializer : KSerializer<KlibTargetId> {
    override val descriptor: SerialDescriptor =
        KlibTargetIdSurrogate.serializer().descriptor

    override fun serialize(encoder: Encoder, value: KlibTargetId) {
        val surrogate = KlibTargetIdSurrogate(
            targetType = value.targetType,
            customizedName = value.customizedName,
        )
        encoder.encodeSerializableValue(KlibTargetIdSurrogate.serializer(), surrogate)
    }

    override fun deserialize(decoder: Decoder): KlibTargetId {
        val surrogate = decoder.decodeSerializableValue(KlibTargetIdSurrogate.serializer())
        return KlibTargetId(
            targetType = surrogate.targetType,
            customizedName = surrogate.customizedName,
        )
    }
}

internal object PathIterableAsListSerializer : KSerializer<Iterable<Path>> {
    private val listSerializer = ListSerializer(AbsolutePathAsStringSerializer)
    override val descriptor: SerialDescriptor = SerialDescriptor("Iterable<Path>", listSerializer.descriptor)

    override fun serialize(encoder: Encoder, value: Iterable<Path>) {
        encoder.encodeSerializableValue(ListSerializer(AbsolutePathAsStringSerializer), value.toList())
    }

    override fun deserialize(decoder: Decoder): Iterable<Path> {
        return decoder.decodeSerializableValue(listSerializer)
    }

}
// endregion
