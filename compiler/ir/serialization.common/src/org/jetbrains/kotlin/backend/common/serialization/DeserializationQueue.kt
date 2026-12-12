/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.serialization

/**
 * The queue of everything that [KotlinIrLinker] has scheduled for deserialization but has not deserialized yet.
 * There is one such queue per linker, see [KotlinIrLinker.deserializationQueue].
 *
 * This is the top of a three-level hierarchy of queues that follows the structure of the IR being deserialized:
 * 1. [IrLinkerDeserializationQueue] holds the queues of the modules that have something to deserialize.
 * 2. [IrModuleDeserializationQueue] is the queue of a single module. For a module that consists of IR files
 *    ([IrModuleWithFilesDeserializationQueue]) it holds the queues of the files that have something to deserialize.
 *    A module without IR files ([IrModuleWithoutFilesDeserializationQueue]) can only be deserialized as a whole.
 * 3. [IrFileDeserializationQueue] is the queue of a single IR file. It holds the top-level declarations to deserialize.
 *
 * A queue that gets something to deserialize adds itself to its parent queue. So, to schedule a declaration it is enough
 * to add it to the queue of its file, and to deserialize everything that is scheduled it is enough to call [drain] here.
 *
 * At every level, the elements are processed in the order they were added, and an element that is already in a queue
 * is not added to it again.
 */
class IrLinkerDeserializationQueue {
    private val queue = LinkedHashSet<IrModuleDeserializationQueue>()

    /**
     * Adds [moduleQueue] to this queue. Does nothing if it is already there.
     *
     * Called by the module queue itself when it gets something to deserialize.
     */
    fun enqueue(moduleQueue: IrModuleDeserializationQueue) {
        queue += moduleQueue
    }

    /**
     * Drains the module queues one by one until this queue is empty.
     *
     * Deserializing a declaration can schedule more declarations, in the same module or in other modules.
     * They are deserialized by the same call.
     */
    fun drain() {
        while (true) {
            val child: IrModuleDeserializationQueue = queue.firstOrNull() ?: break
            child.drain()
            queue.remove(child)
        }
    }
}

/**
 * The queue of a single module, the second level of the hierarchy described in [IrLinkerDeserializationQueue].
 *
 * What can be scheduled in it depends on the kind of the module:
 * - [IrModuleWithFilesDeserializationQueue]: The module consists of IR files, and the declarations of each file
 *   are scheduled individually.
 * - [IrModuleWithoutFilesDeserializationQueue]: The module has no IR files, and it can only be scheduled as a whole.
 *
 * @property parent The queue of the linker. This queue adds itself there when it gets something to deserialize.
 */
sealed class IrModuleDeserializationQueue(protected val parent: IrLinkerDeserializationQueue) {
    /**
     * Deserializes everything that is scheduled in this module, including what gets scheduled during this call.
     * Must not leave anything pending: the queue of the linker removes this queue as soon as the call returns.
     *
     * Called by [IrLinkerDeserializationQueue.drain].
     */
    abstract fun drain()
}

/**
 * The queue of a module that consists of IR files, for example, a KLIB with IR that is read by [BasicIrModuleDeserializer].
 *
 * Holds the queues of the files that have something to deserialize. A file queue is removed from here after it is
 * drained. It can be added again later, when more declarations of that file are scheduled.
 */
class IrModuleWithFilesDeserializationQueue(parent: IrLinkerDeserializationQueue) : IrModuleDeserializationQueue(parent) {
    private val queue = LinkedHashSet<IrFileDeserializationQueue>()

    /**
     * Adds [fileQueue] to this queue, and this queue to the queue of the linker.
     * Does nothing if [fileQueue] is already there.
     *
     * Called by the file queue itself when the file is scheduled for deserialization.
     */
    fun enqueue(fileQueue: IrFileDeserializationQueue) {
        if (queue.add(fileQueue)) {
            parent.enqueue(this)
        }
    }

    /** Drains the file queues one by one until this queue is empty. */
    override fun drain() {
        while (true) {
            val child: IrFileDeserializationQueue = queue.firstOrNull() ?: break
            child.drain()
            queue.remove(child)
        }
    }
}

/**
 * The queue of a module that has no IR files, for example, a C-interop KLIB in Kotlin/Native: it has only metadata,
 * which is converted to IR.
 *
 * There is nothing to hold in such a queue. The only thing that can be scheduled is the deserialization of the whole
 * module, see [enqueueFullDeserializationOfModule]. It is the subclass that implements this deserialization in [drain].
 */
abstract class IrModuleWithoutFilesDeserializationQueue(parent: IrLinkerDeserializationQueue) : IrModuleDeserializationQueue(parent) {
    /**
     * Schedules the deserialization of the whole module: adds this queue to the queue of the linker,
     * so that [drain] is called when the latter is drained.
     *
     * This function can be called more than once, so [drain] must not deserialize the same declaration twice.
     */
    fun enqueueFullDeserializationOfModule() {
        parent.enqueue(this)
    }
}

/**
 * The queue of a single IR file, the third level of the hierarchy described in [IrLinkerDeserializationQueue].
 *
 * Holds [SignatureAndKind]s of the top-level declarations of the file that are scheduled for deserialization.
 * To deserialize a nested declaration, its top-level declaration is scheduled.
 *
 * The deserialization itself is implemented by the subclass, see [processFileOnce] and [deserializeDeclaration].
 *
 * @property parent The queue of the module that the file belongs to. This queue adds itself there when the file
 *   is scheduled for deserialization.
 */
abstract class IrFileDeserializationQueue(private val parent: IrModuleWithFilesDeserializationQueue) {
    private val queue = LinkedHashSet<SignatureAndKind>()
    private var delayedDeclarations: (() -> List<SignatureAndKind>)? = null
    private var fileIsProcessed = false

    /**
     * Registers [computeDelayedDeclarations] to be scheduled right before the first declaration added by [enqueue].
     * If [enqueue] is never called, they are not scheduled at all.
     */
    fun enqueueDelayed(computeDelayedDeclarations: () -> List<SignatureAndKind>) {
        require(this.delayedDeclarations == null) { "Delayed declarations are already added" }
        this.delayedDeclarations = computeDelayedDeclarations
    }

    /** Schedules the top-level declaration with the given [signatureAndKind] for deserialization. */
    fun enqueue(signatureAndKind: SignatureAndKind) {
        // Flush all delayed (aka "explicitly exported" in certain deserialization strategies) signature+kind
        // before enqueuing the first item in this file queue.
        flushDelayedDeclarations()

        queue += signatureAndKind
        enqueueFile()
    }

    /** Schedules the file itself, so that [processFileOnce] is called even if the file has no declarations to deserialize. */
    fun enqueueFile() {
        parent.enqueue(this)
    }

    /**
     * Deserializes the scheduled declarations one by one until this queue is empty.
     * Before that, on the first call only, calls [processFileOnce].
     *
     * Called by [IrModuleWithFilesDeserializationQueue.drain].
     */
    fun drain() {
        if (!fileIsProcessed) {
            fileIsProcessed = true
            processFileOnce()
        }

        while (true) {
            val signatureAndKind: SignatureAndKind = queue.firstOrNull() ?: break
            deserializeDeclaration(signatureAndKind)
            queue.remove(signatureAndKind)
        }
    }

    private fun flushDelayedDeclarations() {
        val computeDelayedDeclarations: () -> List<SignatureAndKind> = delayedDeclarations ?: return
        this.delayedDeclarations = null

        for (symbol in computeDelayedDeclarations()) {
            enqueue(symbol)
        }
    }

    /**
     * Does what has to be done once per file before any of its declarations is deserialized,
     * for example, deserializes file-level annotations.
     *
     * Called on the first [drain] only.
     */
    protected abstract fun processFileOnce()

    /**
     * Deserializes the top-level declaration with the given [signatureAndKind].
     *
     * A declaration is removed from the queue after it is deserialized, so it can be scheduled again
     * and get here more than once. An implementation must skip a declaration that is already deserialized.
     */
    protected abstract fun deserializeDeclaration(signatureAndKind: SignatureAndKind)
}
