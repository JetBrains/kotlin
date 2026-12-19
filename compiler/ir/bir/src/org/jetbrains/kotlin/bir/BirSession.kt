/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile

/**
 * A query registered by a lowering: the elements of [elementClass] that satisfy [predicate].
 * The predicate may read the element itself and the properties of the declarations it references that no lowering changes.
 */
class BirIndexKey<E : BirElement>(val name: String, val elementClasses: List<Class<*>>, val predicate: ((E) -> Boolean)?) {
    internal var id: Int = -1

    internal fun matchesClass(element: BirElementBase): Boolean = elementClasses.any { it.isInstance(element) }
}

inline fun <reified E : BirElement> birIndexKey(name: String, noinline predicate: ((E) -> Boolean)? = null): BirIndexKey<E> =
    BirIndexKey(name, listOf(E::class.java), predicate)

/**
 * The set of keys of one lowering pipeline with the precomputed mapping from element kinds to the keys that can match them.
 */
class BirIndexSchema(val keys: List<BirIndexKey<*>>) {
    internal val keysByKind: Array<Array<BirIndexKey<BirElement>>?>

    init {
        require(keys.size <= 64) { "At most 64 index keys are supported, got ${keys.size}" }
        for ([id, key] in keys.withIndex()) {
            key.id = id
        }
        keysByKind = Array(birKindClasses.size) { kind ->
            @Suppress("UNCHECKED_CAST")
            (keys.filter { key -> key.elementClasses.any { it.isAssignableFrom(birKindClasses[kind]) } } as List<BirIndexKey<BirElement>>)
                .takeIf { it.isNotEmpty() }?.toTypedArray()
        }
    }
}

/**
 * The state of the BIR tree of one file between its conversion from IR and back: the root, the element index,
 * and the links between IR and BIR elements.
 */
class BirSession(
    val schema: BirIndexSchema,
    val indexEnabled: Boolean,
    val backReferencesEnabled: Boolean,
) {
    val ir2Bir: Ir2BirConverter = Ir2BirConverter(this)
    val bir2Ir: Bir2IrFiller = Bir2IrFiller(this)

    var root: BirFile? = null
        private set

    private val lists: Array<ArrayList<BirElementBase>> = Array(schema.keys.size) { ArrayList() }
    private val dirty = ArrayList<BirElementBase>()

    /** IR elements that have a link to a BIR element of this session. */
    internal val linkedIr = ArrayList<IrElement>()

    /** Declarations outside the file that got back references in this session. */
    private val referencedExternals = ArrayList<BirDeclarationSupport>()

    /** Elements created in this session that got an IR element before the conversion back. */
    internal val earlyInstantiated = ArrayList<BirElementBase>()

    private val registrar = object : BirVisitor() {
        override fun visitElement(element: BirElementBase) {
            if (element.flags and BirElementBase.REGISTERED != 0) return
            registerOne(element)
            element.acceptChildren(this)
        }
    }

    private val backReferenceRecorder = object : BirReferenceVisitor() {
        override fun visitReference(from: BirElementBase, target: BirSymbol) {
            recordBackReference(from, target)
        }
    }

    /**
     * Converts [irFile] and makes its tree the root of this session.
     */
    fun convert(irFile: IrFile): BirFile {
        val file = ir2Bir.convertFile(irFile)
        root = file
        return file
    }

    /**
     * Classifies all elements of the root and records their references.
     */
    fun buildIndex() {
        if (indexEnabled || backReferencesEnabled) registrar.visitElement(root as BirElementBase)
        orderIntact = true
    }

    /** Whether the index lists are still in the order of the tree, which holds until the tree is changed. */
    private var orderIntact = false

    internal fun childAttached(child: BirElementBase) {
        orderIntact = false
        if (child.flags and BirElementBase.REGISTERED == 0) register(child)
    }

    /**
     * The elements of the tree that match [key] at the moment of the call, parents before children and siblings in their order.
     */
    fun <E : BirElement> snapshotInTreeOrder(key: BirIndexKey<E>): List<E> {
        val elements = toList(key)
        if (!indexEnabled || orderIntact || elements.size < 2) return elements
        for (element in elements) {
            element as BirElementBase
            element.flags = element.flags or BirElementBase.QUERY_TARGET
            var parent = element.treeParent
            while (parent != null && parent.flags and BirElementBase.QUERY_ANCESTOR == 0) {
                parent.flags = parent.flags or BirElementBase.QUERY_ANCESTOR
                parent = parent.treeParent
            }
        }
        val result = ArrayList<E>(elements.size)
        val visitor = object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                val flags = element.flags
                if (flags and (BirElementBase.QUERY_TARGET or BirElementBase.QUERY_ANCESTOR) == 0) return
                element.flags = flags and (BirElementBase.QUERY_TARGET or BirElementBase.QUERY_ANCESTOR).inv()
                @Suppress("UNCHECKED_CAST")
                if (flags and BirElementBase.QUERY_TARGET != 0) result.add(element as E)
                if (flags and BirElementBase.QUERY_ANCESTOR != 0) element.acceptChildren(this)
            }
        }
        visitor.visitElement(root as BirElementBase)
        return result
    }

    /**
     * Writes the tree back to the IR elements it was converted from and forgets it.
     */
    fun convertBack() {
        bir2Ir.writeRoot(root as BirElementBase)
        dispose()
    }

    fun dispose() {
        ir2Bir.unlink(linkedIr)
        linkedIr.clear()
        for (declaration in referencedExternals) {
            declaration.backReferences = null
        }
        referencedExternals.clear()
        earlyInstantiated.clear()
        for (list in lists) list.clear()
        dirty.clear()
        root = null
    }

    /**
     * Visits the elements that match [key] at the moment of the call in the order of the tree: [enter] is called for an element
     * before the matching elements inside it, [exit] after them. If [enter] returns false, the elements inside are not visited
     * and [exit] is not called. Elements that are no longer in the tree when their turn comes are not visited.
     * The callbacks may change the tree as long as the visited elements stay inside the elements entered before them.
     */
    fun <E : BirElement> traverseInTreeOrder(key: BirIndexKey<E>, enter: (E) -> Boolean, exit: (E) -> Unit) {
        val all = snapshotInTreeOrder(key)
        val root = root as BirElementBase
        val stack = ArrayList<BirElementBase>()
        val skipped = ArrayList<BirElementBase>()
        val marks = BirElementBase.QUERY_TARGET or BirElementBase.QUERY_ANCESTOR
        for (element in all) {
            element as BirElementBase
            // The nearest element that is being visited or was skipped, if any.
            var ancestor = element.treeParent
            var top: BirElementBase = element
            while (ancestor != null && ancestor.flags and marks == 0) {
                top = ancestor
                ancestor = ancestor.treeParent
            }
            if (ancestor == null && top !== root) continue
            if (ancestor != null && ancestor.flags and BirElementBase.QUERY_ANCESTOR != 0) continue
            while (stack.isNotEmpty() && stack.last() !== ancestor) {
                val finished = stack.removeLast()
                finished.flags = finished.flags and BirElementBase.QUERY_TARGET.inv()
                @Suppress("UNCHECKED_CAST")
                exit(finished as E)
            }
            if (enter(element)) {
                element.flags = element.flags or BirElementBase.QUERY_TARGET
                stack.add(element)
            } else {
                element.flags = element.flags or BirElementBase.QUERY_ANCESTOR
                skipped.add(element)
            }
        }
        while (stack.isNotEmpty()) {
            val finished = stack.removeLast()
            finished.flags = finished.flags and BirElementBase.QUERY_TARGET.inv()
            @Suppress("UNCHECKED_CAST")
            exit(finished as E)
        }
        for (element in skipped) {
            element.flags = element.flags and BirElementBase.QUERY_ANCESTOR.inv()
        }
    }

    internal fun register(element: BirElementBase) {
        registrar.visitElement(element)
    }

    private fun registerOne(element: BirElementBase) {
        element.flags = element.flags or BirElementBase.REGISTERED
        if (indexEnabled) {
            val keys = schema.keysByKind[element.kindId]
            if (keys != null) classify(element, keys)
        }
        if (backReferencesEnabled) element.acceptReferences(backReferenceRecorder)
    }

    private fun classify(element: BirElementBase, keys: Array<BirIndexKey<BirElement>>) {
        var mask = element.indexMask
        for (key in keys) {
            val bit = 1L shl key.id
            if (mask and bit == 0L) {
                val predicate = key.predicate
                if (predicate == null || predicate(element)) {
                    lists[key.id].add(element)
                    mask = mask or bit
                }
            }
        }
        element.indexMask = mask
    }

    internal fun markDirty(element: BirElementBase) {
        if (!indexEnabled || schema.keysByKind[element.kindId] == null) return
        element.flags = element.flags or BirElementBase.DIRTY
        dirty.add(element)
    }

    private fun flushDirty() {
        if (dirty.isEmpty()) return
        var i = 0
        while (i < dirty.size) {
            val element = dirty[i++]
            element.flags = element.flags and BirElementBase.DIRTY.inv()
            classify(element, schema.keysByKind[element.kindId]!!)
        }
        dirty.clear()
    }

    internal fun recordBackReference(from: BirElementBase, target: BirSymbol) {
        if (!backReferencesEnabled || target !is BirDeclarationSupport) return
        var references = target.backReferences
        if (references == null) {
            references = ArrayList(2)
            target.backReferences = references
            if (target.flags and BirElementBase.EXTERNAL != 0) referencedExternals.add(target)
        }
        references.add(from)
    }

    private fun isLive(element: BirElementBase): Boolean = element.isAttachedTo(root as BirElementBase)

    /**
     * Calls [action] for every element of the tree that matches [key]. Elements that start to match during the iteration
     * are visited too; elements that are removed from the tree or stop matching before their turn are not.
     */
    fun <E : BirElement> forEach(key: BirIndexKey<E>, action: (E) -> Unit) {
        @Suppress("UNCHECKED_CAST")
        val predicate = key.predicate as ((BirElementBase) -> Boolean)?
        if (!indexEnabled) {
            for (element in collectByWalk { key.matchesClass(it) && (predicate == null || predicate(it)) }) {
                @Suppress("UNCHECKED_CAST")
                if (isLive(element) && (predicate == null || predicate(element))) action(element as E)
            }
            return
        }
        val list = lists[key.id]
        var i = 0
        while (true) {
            flushDirty()
            if (i >= list.size) break
            val element = list[i++]
            @Suppress("UNCHECKED_CAST")
            if (isLive(element) && (predicate == null || predicate(element))) action(element as E)
        }
    }

    /**
     * Whether any element was ever classified under [key] in this session; a cheap check that can give false positives.
     */
    fun <E : BirElement> mayHaveAny(key: BirIndexKey<E>): Boolean {
        if (!indexEnabled) return true
        flushDirty()
        return lists[key.id].isNotEmpty()
    }

    fun <E : BirElement> toList(key: BirIndexKey<E>): List<E> {
        val result = ArrayList<E>()
        forEach(key) { result.add(it) }
        return result
    }

    private fun collectByWalk(filter: (BirElementBase) -> Boolean): List<BirElementBase> {
        val result = ArrayList<BirElementBase>()
        val visitor = object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                if (filter(element)) result.add(element)
                element.acceptChildren(this)
            }
        }
        visitor.visitElement(root as BirElementBase)
        return result
    }

    /**
     * The elements of the tree that reference [target].
     */
    fun referencesTo(target: BirSymbol): List<BirElementBase> {
        val checker = ReferenceChecker(target)
        if (!backReferencesEnabled) {
            return collectByWalk { checker.references(it) }
        }
        val references = (target as? BirDeclarationSupport)?.backReferences ?: return emptyList()
        val result = ArrayList<BirElementBase>(references.size)
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<BirElementBase, Boolean>())
        for (element in references) {
            if (seen.add(element) && isLive(element) && checker.references(element)) result.add(element)
        }
        return result
    }

    private class ReferenceChecker(private val target: BirSymbol) : BirReferenceVisitor() {
        private var found = false

        override fun visitReference(from: BirElementBase, target: BirSymbol) {
            if (target === this.target) found = true
        }

        fun references(element: BirElementBase): Boolean {
            found = false
            element.acceptReferences(this)
            return found
        }
    }

    internal fun parentOfDetached(declaration: BirDeclarationSupport): BirDeclarationParent? = ir2Bir.parentOfDetached(declaration)

    internal fun loadLazyDeclarations(list: BirChildList<*>, source: Any, owner: BirElementBase) {
        ir2Bir.loadLazyDeclarations(list, source, owner)
    }

    /**
     * The BIR declaration for an IR declaration: the converted one for a declaration of the file,
     * a read-only view for any other one.
     */
    fun birOf(ir: IrElement): BirElementBase = ir2Bir.elementRef(ir)

    /**
     * The IR element of [element]. For a declaration it shows the current signature of [element]; bodies are not updated.
     */
    fun irOf(element: BirElement): IrElement = bir2Ir.irView(element as BirElementBase)

    companion object {
        private val currentSession = ThreadLocal<BirSession?>()

        /**
         * The session of the file being lowered by the current thread.
         */
        var current: BirSession?
            get() = currentSession.get()
            set(value) = currentSession.set(value)
    }
}
