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
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import kotlin.reflect.KClass

/**
 * A property of an element of class [base] that the file summary keeps track of.
 *
 * [predicate] is evaluated on the elements found by a file scan and, before the next skip decision, on every element of class [base]
 * constructed since. A phase that changes the state [predicate] reads on an existing element has to be listed as invalidating
 * features, see [PerformByIrFilePhase].
 */
class IrElementFeature<E : IrElement>(val name: String, val base: KClass<E>, val predicate: (E) -> Boolean) {
    val baseMask: Long = IrElementKinds.register(base.java)
    val bit: Long = IrElementFeatures.register(this)
}

object IrElementFeatures {
    private val registered = ArrayList<IrElementFeature<*>>()

    @Volatile
    var baseUnion: Long = 0L
        private set

    @Volatile
    private var byClass = newByClass()

    @Synchronized
    internal fun register(feature: IrElementFeature<*>): Long {
        check(registered.size < 64) { "Too many IR element features" }
        registered.add(feature)
        baseUnion = baseUnion or feature.baseMask
        byClass = newByClass()
        return 1L shl (registered.size - 1)
    }

    /** Returns [features] with the bits of the features of [element] added. Features already in [features] are not evaluated. */
    fun addFeaturesOf(element: IrElement, features: Long): Long {
        var result = features
        for (feature in byClass.get(element.javaClass)) {
            @Suppress("UNCHECKED_CAST")
            if (result and feature.bit == 0L && (feature.predicate as (IrElement) -> Boolean)(element)) {
                result = result or feature.bit
            }
        }
        return result
    }

    @Synchronized
    fun describe(mask: Long): String = registered.filter { it.bit and mask != 0L }.joinToString { it.name }

    private fun newByClass(): ClassValue<Array<IrElementFeature<*>>> = object : ClassValue<Array<IrElementFeature<*>>>() {
        override fun computeValue(type: Class<*>): Array<IrElementFeature<*>> = featuresOf(type)
    }

    @Synchronized
    private fun featuresOf(type: Class<*>): Array<IrElementFeature<*>> =
        registered.filter { it.base.java.isAssignableFrom(type) }.toTypedArray()
}

/**
 * A necessary condition for a file lowering to change anything in a file: the file contains an element of one of [kinds]
 * or an element with one of [features].
 */
class FilePhaseTrigger(kinds: List<KClass<out IrElement>>, features: List<IrElementFeature<*>> = emptyList()) {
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
    var kinds: Long = 0L
        private set
    var features: Long = 0L
        private set

    override fun visitElement(element: IrElement) {
        val mask = IrElementKinds.maskOf(element)
        kinds = kinds or mask
        if (withFeatures && mask and IrElementFeatures.baseUnion != 0L) {
            features = IrElementFeatures.addFeaturesOf(element, features)
        }
        // Annotations are not children, but lowerings read them and move their arguments into bodies.
        if (element is IrMutableAnnotationContainer) {
            for (annotation in element.annotations) annotation.acceptVoid(this)
        }
        element.acceptChildrenVoid(this)
    }
}

enum class FilePhaseSkipMode {
    /** No scan, no tracking, every phase runs. */
    OFF,

    /** Scan and track creations, but run every phase. Measures the upkeep alone. */
    TRACK_ONLY,

    /** Kinds and features of created elements are forgotten when the next file is scanned. */
    SESSION,

    /** Kinds and features of created elements accumulate over all files of the module. */
    MONOTONE;

    companion object {
        fun current(): FilePhaseSkipMode = when (val value = System.getProperty("kotlin.ir.lowering.skip")) {
            null, "off" -> OFF
            "trackonly" -> TRACK_ONLY
            "session" -> SESSION
            "monotone" -> MONOTONE
            else -> error("Unknown kotlin.ir.lowering.skip value: $value")
        }
    }
}

object FilePhaseSkipping {
    /** Descriptions of skipped phases that changed the file when run by the verification mode. */
    val violations: MutableList<String> = mutableListOf()

    fun useFeatures(): Boolean = System.getProperty("kotlin.ir.lowering.skip.features") != "false"
    fun verify(): Boolean = System.getProperty("kotlin.ir.lowering.skip.verify") == "true"
    fun oracle(): Boolean = System.getProperty("kotlin.ir.lowering.profile.oracle") == "true"

    /**
     * A text that differs whenever the dump with source offsets, the attributes or the declaration parents of [irFile] differ.
     */
    fun fingerprint(irFile: IrFile): String {
        val result = StringBuilder()
        try {
            result.append(irFile.dumpOrFail(DumpIrTreeOptions(printSourceOffsets = true)))
        } catch (e: Exception) {
            // An undumpable tree never compares equal to anything.
            return "undumpable ${System.nanoTime()} ${e.message}"
        }
        irFile.acceptVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                if (element is IrDeclaration) {
                    val parent = try {
                        element.parent
                    } catch (_: Exception) {
                        null
                    }
                    result.append('p').append(System.identityHashCode(parent)).append('\n')
                }
                for ([key, value] in (element as IrElementBase).attributes) {
                    result.append(key).append('=').append(System.identityHashCode(value)).append(' ')
                    if (value !is IrElement) result.append(value)
                    result.append('\n')
                }
                element.acceptChildrenVoid(this)
            }
        })
        return result.toString()
    }
}
