/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.phaser

import org.jetbrains.kotlin.backend.common.CompilationException
import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.common.wrapWithCompilationException
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrElementBase
import org.jetbrains.kotlin.ir.IrElementKinds
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrMutableAnnotationContainer
import org.jetbrains.kotlin.ir.declarations.lazy.IrLazyDeclarationBase
import org.jetbrains.kotlin.ir.util.DumpIrTreeOptions
import org.jetbrains.kotlin.ir.util.dumpOrFail
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.utils.KotlinExceptionWithAttachments
import kotlin.reflect.KClass

/**
 * A property of elements that the file summary keeps track of. It is computed by an [IrElementClassifier].
 */
class IrElementFeature(
    val name: String,
    /**
     * False for a feature that depends on the children of an element. Lowerings replace children without reporting it, so such
     * a feature is only good for the first file lowerings, and the staleness check of the verification mode leaves it out.
     */
    val checkedForStaleness: Boolean = true,
) {
    val bit: Long = IrElementFeatures.register(this)
    internal var baseMask: Long = 0L
}

/**
 * Computes which of [features] an element of class [base] has: [classify] returns the union of their [IrElementFeature.bit]s.
 *
 * [classify] runs on the elements found by a file scan and, before the next skip decision, on every element of class [base]
 * constructed since. A lowering that changes the state [classify] reads on an existing element has to call
 * [IrElementKinds.recordChange] for it.
 */
class IrElementClassifier<E : IrElement>(
    val base: KClass<E>,
    val features: List<IrElementFeature>,
    /** Classifiers of a generation above `kotlin.ir.lowering.skip.triggers` are not run. */
    val generation: Int = 1,
    val classify: (E) -> Long,
) {
    val baseMask: Long = IrElementKinds.register(base.java)
    val featureBits: Long = features.fold(0L) { mask, feature -> mask or feature.bit }

    init {
        for (feature in features) feature.baseMask = feature.baseMask or baseMask
        IrElementFeatures.register(this)
    }
}

object IrElementFeatures {
    private val features = ArrayList<IrElementFeature>()
    private val classifiers = ArrayList<IrElementClassifier<*>>()

    @Volatile
    var baseUnion: Long = 0L
        private set

    @Volatile
    private var byClass = newByClass()

    @Volatile
    var activeGeneration: Int = Int.MAX_VALUE
        private set

    /** The features left out of the staleness check. */
    @Volatile
    var uncheckedForStaleness: Long = 0L
        private set

    @Synchronized
    fun activateGeneration(generation: Int) {
        if (generation == activeGeneration) return
        activeGeneration = generation
        baseUnion = classifiers.filter { it.generation <= generation }.fold(0L) { mask, it -> mask or it.baseMask }
        byClass = newByClass()
    }

    @Synchronized
    internal fun register(feature: IrElementFeature): Long {
        check(features.size < 64) { "Too many IR element features" }
        features.add(feature)
        val bit = 1L shl (features.size - 1)
        if (!feature.checkedForStaleness) uncheckedForStaleness = uncheckedForStaleness or bit
        return bit
    }

    @Synchronized
    internal fun register(classifier: IrElementClassifier<*>) {
        classifiers.add(classifier)
        if (classifier.generation <= activeGeneration) baseUnion = baseUnion or classifier.baseMask
        byClass = newByClass()
    }

    /** Returns [features] with the bits of the features of [element] added. */
    fun addFeaturesOf(element: IrElement, features: Long): Long {
        var result = features
        for (classifier in byClass.get(element.javaClass)) {
            if (result and classifier.featureBits != classifier.featureBits) {
                @Suppress("UNCHECKED_CAST")
                result = result or (classifier.classify as (IrElement) -> Long)(element)
            }
        }
        return result
    }

    @Synchronized
    fun describe(mask: Long): String = features.filter { it.bit and mask != 0L }.joinToString { it.name }

    private fun newByClass(): ClassValue<Array<IrElementClassifier<*>>> = object : ClassValue<Array<IrElementClassifier<*>>>() {
        override fun computeValue(type: Class<*>): Array<IrElementClassifier<*>> = classifiersOf(type)
    }

    @Synchronized
    private fun classifiersOf(type: Class<*>): Array<IrElementClassifier<*>> =
        classifiers.filter { it.generation <= activeGeneration && it.base.java.isAssignableFrom(type) }.toTypedArray()
}

/**
 * A necessary condition for a file lowering to change anything in a file: the file contains an element of one of [kinds]
 * or an element with one of [features].
 */
class FilePhaseTrigger(
    kinds: List<KClass<out IrElement>>,
    features: List<IrElementFeature> = emptyList(),
    /** Triggers of a generation above `kotlin.ir.lowering.skip.triggers` are ignored, so their lowerings always run. */
    val generation: Int = 1,
    /** If it returns false for the backend context, the lowering always runs. */
    val applicable: (Any) -> Boolean = { true },
) {
    constructor(vararg kinds: KClass<out IrElement>) : this(kinds.toList())

    private val kinds: Long = kinds.fold(0L) { mask, kind -> mask or IrElementKinds.register(kind.java) }
    private val features: Long = features.fold(0L) { mask, feature -> mask or feature.bit }
    private val featureBases: Long = features.fold(0L) { mask, feature -> mask or feature.baseMask }

    val hasFeatures: Boolean get() = features != 0L

    /**
     * @param presentKinds kinds that may be present in the file
     * @param presentFeatures features that may be present in the file
     * @param useFeatures if false, a feature counts as present whenever an element of its base class is
     */
    fun isTriggered(presentKinds: Long, presentFeatures: Long, useFeatures: Boolean): Boolean {
        if (presentKinds and kinds != 0L) return true
        return if (useFeatures) presentFeatures and features != 0L else presentKinds and featureBases != 0L
    }
}

class IrFileSummaryScanner(private val withFeatures: Boolean) : IrVisitorVoid() {
    private val featureBases = if (withFeatures) IrElementFeatures.baseUnion else 0L

    var kinds: Long = 0L
        private set
    var features: Long = 0L
        private set

    override fun visitElement(element: IrElement) {
        val mask = IrElementKinds.maskOf(element)
        kinds = kinds or mask
        if (mask and featureBases != 0L) {
            features = IrElementFeatures.addFeaturesOf(element, features)
        }
        // Annotations are not children, but lowerings read them and move their arguments into bodies.
        if (mask and annotationContainer != 0L) {
            for (annotation in (element as IrMutableAnnotationContainer).annotations) annotation.acceptVoid(this)
        }
        element.acceptChildrenVoid(this)
    }

    private companion object {
        val annotationContainer = IrElementKinds.register(IrMutableAnnotationContainer::class.java)
    }
}

enum class FilePhaseSkipMode {
    /** No scan, no tracking, every phase runs. */
    OFF,

    /** Scan and track creations, but run every phase. Measures the upkeep alone. */
    TRACK_ONLY,

    /**
     * Kinds and features of the elements created while another file was lowered are forgotten.
     * Misses elements that are created for one file and become part of another one later.
     */
    SESSION,

    /**
     * As [SESSION], but the kinds and features of the declarations that were created while another file was lowered
     * and did not become part of that file are kept.
     */
    CARRY,

    /** Kinds and features of all elements created by lowerings so far are kept. */
    MONOTONE;

    companion object {
        fun current(): FilePhaseSkipMode = when (val value = FilePhaseSkipping.setting("kotlin.ir.lowering.skip")) {
            "off" -> OFF
            "trackonly" -> TRACK_ONLY
            "session" -> SESSION
            null, "carry" -> CARRY
            "monotone" -> MONOTONE
            else -> error("Unknown kotlin.ir.lowering.skip value: $value")
        }
    }
}

object FilePhaseSkipping {
    val undumpableFiles: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())

    private val identityHashRegex = Regex("@[0-9a-f]+")

    /** Descriptions of skipped phases that changed the file when run by the verification mode. */
    val violations: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    /** The system property [name], or else the environment variable with the name in upper case and `_` for `.`. */
    fun setting(name: String): String? = System.getProperty(name) ?: System.getenv(name.uppercase().replace('.', '_'))

    fun useFeatures(): Boolean = setting("kotlin.ir.lowering.skip.features") != "false"

    /** Conditions of a higher generation exist only to measure them: they cost more than they save. */
    fun triggerGeneration(): Int = setting("kotlin.ir.lowering.skip.triggers")?.toInt() ?: 2

    /** Scans every file of [module] and stores its summary in [tracker]. */
    fun scanModule(tracker: IrElementKinds.Tracker, module: IrModuleFragment) {
        val useFeatures = useFeatures()
        IrElementFeatures.activateGeneration(triggerGeneration())
        tracker.bufferedKinds = if (useFeatures) IrElementFeatures.baseUnion else 0L
        LoweringProfiler.measure("<summary scan>") {
            tracker.suspended {
                for (file in module.files) {
                    val scanner = IrFileSummaryScanner(useFeatures)
                    file.acceptVoid(scanner)
                    tracker.fileSummaries[file] = longArrayOf(scanner.kinds, scanner.features)
                }
            }
        }
    }

    fun flushPending(tracker: IrElementKinds.Tracker) {
        val pending = tracker.pending
        if (pending.isEmpty()) return
        LoweringProfiler.measure("<feature flush>") {
            tracker.suspended {
                var features = tracker.createdFeatures
                for (i in pending.indices) features = IrElementFeatures.addFeaturesOf(pending[i], features)
                tracker.createdFeatures = features
                pending.clear()
            }
        }
    }

    /**
     * Runs the file lowering [pass] of a module phase on the files of [module] whose stored summary has the [trigger].
     * Returns false and does nothing if skipping is off or the files have no stored summaries.
     */
    fun lowerTriggeredFiles(name: String, pass: FileLoweringPass, trigger: FilePhaseTrigger, context: Any, module: IrModuleFragment): Boolean {
        val mode = FilePhaseSkipMode.current()
        if (mode == FilePhaseSkipMode.OFF || mode == FilePhaseSkipMode.TRACK_ONLY) return false
        val tracker = IrElementKinds.currentTracker() ?: return false
        if (trigger.generation > triggerGeneration() || !trigger.applicable(context)) return false
        if (module.files.any { it !in tracker.fileSummaries }) return false
        val useFeatures = useFeatures()
        val verify = verify()
        // What the earlier module lowerings created may be anywhere. What this lowering creates for a file becomes part of
        // that file, except the declarations that are carried.
        flushPending(tracker)
        var otherKinds = tracker.created
        var otherFeatures = tracker.createdFeatures
        for (file in module.files) {
            tracker.created = 0L
            tracker.createdFeatures = 0L
            tracker.createdDeclarations.clear()
            val summary = tracker.fileSummaries.getValue(file)
            val kinds = summary[0] or tracker.carriedKinds or otherKinds
            val features = summary[1] or tracker.carriedFeatures or otherFeatures
            if (trigger.isTriggered(kinds, features, useFeatures)) {
                lowerFile(pass, file)
                flushPending(tracker)
                summary[0] = summary[0] or tracker.created
                summary[1] = summary[1] or tracker.createdFeatures
                when (mode) {
                    FilePhaseSkipMode.CARRY -> tracker.suspended { carryDeclarationsOfOtherFiles(tracker, file, useFeatures) }
                    FilePhaseSkipMode.MONOTONE -> {
                        otherKinds = otherKinds or tracker.created
                        otherFeatures = otherFeatures or tracker.createdFeatures
                    }
                    else -> {}
                }
                continue
            }
            LoweringProfiler.count("skipped|$name", 1)
            if (verify) {
                val before = tracker.suspended { fingerprint(file) }
                val created = elementsCreatedBy(tracker) { lowerFile(pass, file) }
                if (created.isNotEmpty() || before != tracker.suspended { fingerprint(file) }) {
                    val message = "SKIP VIOLATION: module phase $name was skipped for ${file.fileEntry.name} but changes it " +
                            "or creates elements (created: ${created.take(3).joinToString { it.render() }}); kinds: " +
                            "${IrElementKinds.describe(kinds)}; features: ${IrElementFeatures.describe(features)}"
                    violations += message
                    System.err.println(message)
                    if (throwOnViolation()) error(message)
                }
                flushPending(tracker)
            }
        }
        tracker.created = otherKinds
        tracker.createdFeatures = otherFeatures
        tracker.createdDeclarations.clear()
        return true
    }

    /**
     * Adds to the carried kinds and features those of the declarations created while [irFile] was lowered
     * whose parent chain does not end in [irFile].
     */
    fun carryDeclarationsOfOtherFiles(tracker: IrElementKinds.Tracker, irFile: IrFile, useFeatures: Boolean) {
        val scanner = IrFileSummaryScanner(useFeatures)
        for (declaration in tracker.createdDeclarations) {
            var parent: Any? = declaration
            while (parent is IrDeclaration) {
                parent = try {
                    parent.parent
                } catch (_: IllegalStateException) {
                    null
                }
            }
            if (parent !== irFile && parent !is IrExternalPackageFragment) declaration.acceptVoid(scanner)
        }
        tracker.carriedKinds = tracker.carriedKinds or scanner.kinds
        tracker.carriedFeatures = tracker.carriedFeatures or scanner.features
    }

    private fun lowerFile(pass: FileLoweringPass, file: IrFile) {
        try {
            pass.lower(file)
        } catch (e: CompilationException) {
            e.initializeFileDetails(file)
            throw e
        } catch (e: KotlinExceptionWithAttachments) {
            throw e
        } catch (e: Throwable) {
            throw e.wrapWithCompilationException("Internal error in file lowering", file, null)
        }
    }

    /** `true` records violations in [violations], `throw` also fails the compilation at the first one. */
    fun verify(): Boolean = setting("kotlin.ir.lowering.skip.verify").let { it == "true" || it == "throw" }
    fun throwOnViolation(): Boolean = setting("kotlin.ir.lowering.skip.verify") == "throw"
    fun oracle(): Boolean = setting("kotlin.ir.lowering.profile.oracle") == "true"

    /**
     * Runs [block] and returns the declarations it constructed, except the declarations of dependencies and the declarations inside them.
     * Expressions are left out as well: reading a declaration of a dependency makes it load its parts and annotations,
     * and an expression that a lowering creates outside of a new declaration shows up in the fingerprint of the file.
     */
    inline fun elementsCreatedBy(tracker: IrElementKinds.Tracker, block: () -> Unit): List<IrElement> {
        val log = ArrayList<IrElement>()
        tracker.createdLog = log
        try {
            block()
        } finally {
            tracker.createdLog = null
        }
        return log.filter { it is IrDeclaration && !isPartOfExternalDeclaration(it) }
    }

    /** Whether [element] is a lazy declaration or a stub of a declaration of a dependency, or a declaration inside one. */
    fun isPartOfExternalDeclaration(element: IrElement): Boolean {
        var current: Any? = element
        while (current is IrDeclaration) {
            if (current is IrLazyDeclarationBase || current.origin == IrDeclarationOrigin.IR_EXTERNAL_DECLARATION_STUB ||
                current.origin == IrDeclarationOrigin.IR_EXTERNAL_JAVA_DECLARATION_STUB
            ) return true
            current = try {
                current.parent
            } catch (_: IllegalStateException) {
                return false
            }
        }
        return current is IrExternalPackageFragment
    }

    /** Renders the first element of [irFile] that has one of [features], for violation messages. */
    fun describeFirstElementWith(irFile: IrFile, features: Long): String {
        if (features == 0L) return ""
        var found: IrElement? = null
        irFile.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (found != null) return
                if (IrElementFeatures.addFeaturesOf(element, 0L) and features != 0L) found = element else element.acceptChildrenVoid(this)
            }
        })
        return found?.let { " at ${it.render()}" } ?: ""
    }

    /**
     * A text that differs whenever the dump with source offsets, the attributes or the declaration parents of [irFile] differ.
     *
     * With [comparableAcrossRuns] it has attribute names only and no parents, so that two compilations of the same sources
     * can be compared.
     */
    fun fingerprint(irFile: IrFile, comparableAcrossRuns: Boolean = false): String {
        val result = StringBuilder()
        try {
            result.append(irFile.dumpOrFail(DumpIrTreeOptions(printSourceOffsets = true)))
        } catch (e: Exception) {
            if (undumpableFiles.add(irFile.fileEntry.name)) {
                System.err.println("UNDUMPABLE ${irFile.fileEntry.name}: $e at ${e.stackTrace.take(6).joinToString()}")
            }
            // An undumpable tree never compares equal to anything.
            return "undumpable ${System.nanoTime()} ${e.message}"
        }
        irFile.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element is IrDeclaration && !comparableAcrossRuns) {
                    val parent = try {
                        element.parent
                    } catch (_: Exception) {
                        null
                    }
                    result.append('p').append(System.identityHashCode(parent)).append('\n')
                }
                for ([key, value] in (element as IrElementBase).attributes) {
                    result.append(if (comparableAcrossRuns) key.toString().replace(identityHashRegex, "") else key.toString())
                    if (!comparableAcrossRuns) {
                        result.append('=').append(System.identityHashCode(value)).append(' ')
                        if (value !is IrElement) result.append(value)
                    }
                    result.append('\n')
                }
                element.acceptChildrenVoid(this)
            }
        })
        return result.toString()
    }
}
