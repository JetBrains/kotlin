/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.phaser

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrElementBase
import org.jetbrains.kotlin.ir.IrElementKinds
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrMutableAnnotationContainer
import org.jetbrains.kotlin.ir.util.DumpIrTreeOptions
import org.jetbrains.kotlin.ir.util.dumpOrFail
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import kotlin.reflect.KClass

/**
 * A property of elements that the file summary keeps track of. It is computed by an [IrElementClassifier].
 */
class IrElementFeature(val name: String) {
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
class IrElementClassifier<E : IrElement>(val base: KClass<E>, val features: List<IrElementFeature>, val classify: (E) -> Long) {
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

    @Synchronized
    internal fun register(feature: IrElementFeature): Long {
        check(features.size < 64) { "Too many IR element features" }
        features.add(feature)
        return 1L shl (features.size - 1)
    }

    @Synchronized
    internal fun register(classifier: IrElementClassifier<*>) {
        classifiers.add(classifier)
        baseUnion = baseUnion or classifier.baseMask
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
        classifiers.filter { it.base.java.isAssignableFrom(type) }.toTypedArray()
}

/**
 * A necessary condition for a file lowering to change anything in a file: the file contains an element of one of [kinds]
 * or an element with one of [features].
 */
class FilePhaseTrigger(kinds: List<KClass<out IrElement>>, features: List<IrElementFeature> = emptyList()) {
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
            null, "off" -> OFF
            "trackonly" -> TRACK_ONLY
            "session" -> SESSION
            "carry" -> CARRY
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

    /** `true` records violations in [violations], `throw` also fails the compilation at the first one. */
    fun verify(): Boolean = setting("kotlin.ir.lowering.skip.verify").let { it == "true" || it == "throw" }
    fun throwOnViolation(): Boolean = setting("kotlin.ir.lowering.skip.verify") == "throw"
    fun oracle(): Boolean = setting("kotlin.ir.lowering.profile.oracle") == "true"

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
                val attributes = (element as IrElementBase).attributes
                if (comparableAcrossRuns) {
                    // The order of the attributes of an element depends on identity hash codes after `copyAttributes`.
                    for (name in attributes.keys.map { it.toString().replace(identityHashRegex, "") }.sorted()) {
                        result.append(name).append('\n')
                    }
                } else {
                    for ([key, value] in attributes) {
                        result.append(key.toString())
                        result.append('=').append(System.identityHashCode(value)).append(' ')
                        if (value !is IrElement) result.append(value)
                        result.append('\n')
                    }
                }
                element.acceptChildrenVoid(this)
            }
        })
        return result.toString()
    }
}
