/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.copyAttributes

/**
 * A query registered by a lowering: the elements of [elementClasses] that satisfy [predicate].
 * The predicate may read the element itself and the properties of the declarations it references that no lowering changes.
 * With [readsReferencedDeclarations], it may also read the properties that lowerings change of the declarations
 * the element references directly: a change of such a declaration classifies the elements that reference it again.
 */
class BirIndexKey<E : BirElement>(
    val name: String,
    val elementClasses: List<Class<*>>,
    val readsReferencedDeclarations: Boolean = false,
    val predicate: ((E) -> Boolean)?,
) {
    internal var id: Int = -1

    internal fun matchesClass(element: BirElementBase): Boolean = elementClasses.any { it.isInstance(element) }
}

inline fun <reified E : BirElement> birIndexKey(
    name: String,
    readsReferencedDeclarations: Boolean = false,
    noinline predicate: ((E) -> Boolean)? = null,
): BirIndexKey<E> =
    BirIndexKey(name, listOf(E::class.java), readsReferencedDeclarations, predicate)

/**
 * The set of keys of one lowering pipeline with the precomputed mapping from element kinds to the keys that can match them.
 *
 * The mask of an element has a bit for every key of its kind, numbered by the position of the key in [keysByKind],
 * so the number of keys is limited to 64 for one element kind and not limited in total.
 */
class BirIndexSchema(val keys: List<BirIndexKey<*>>) {
    internal val keysByKind: Array<Array<BirIndexKey<BirElement>>?>

    /** The kinds that have a key with [BirIndexKey.readsReferencedDeclarations]. */
    internal val kindsReadingReferences: BooleanArray

    init {
        for ([id, key] in keys.withIndex()) {
            key.id = id
        }
        keysByKind = Array(birKindClasses.size) { kind ->
            @Suppress("UNCHECKED_CAST")
            (keys.filter { key -> key.elementClasses.any { it.isAssignableFrom(birKindClasses[kind]) } } as List<BirIndexKey<BirElement>>)
                .takeIf { it.isNotEmpty() }?.toTypedArray()
        }
        for ([kind, keysOfKind] in keysByKind.withIndex()) {
            require(keysOfKind == null || keysOfKind.size <= 64) {
                "At most 64 index keys are supported for one element kind, got ${keysOfKind!!.size} for ${birKindClasses[kind].simpleName}"
            }
        }
        kindsReadingReferences = BooleanArray(birKindClasses.size) { kind ->
            keysByKind[kind]?.any { it.readsReferencedDeclarations } == true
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

    /** Declarations that have an IR element and were changed after their signature was written to it. */
    private val staleHeaders = ArrayList<BirDeclarationSupport>()

    /** Declarations outside the file that were changed in this session. */
    private val changedExternals = ArrayList<BirDeclarationSupport>()

    /** For elements created in this session, the IR elements whose attributes their IR elements get when they are created. */
    internal var attributeSources: java.util.IdentityHashMap<BirElementBase, IrElement>? = null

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
        bir2Ir.writeRoot(root as BirElementBase, changedExternals)
        dispose()
    }

    /**
     * Records that a declaration that has an IR element was changed.
     *
     * The IR element of a class or a type parameter gets the new signature at once: types refer to the IR elements,
     * and the code that works with types reads them at any moment.
     */
    internal fun declarationChanged(declaration: BirDeclarationSupport) {
        val flags = declaration.flags
        if (declaration.sourceIr != null) {
            if (flags and BirElementBase.EXTERNAL != 0 && flags and BirElementBase.CHANGED_EXTERNAL == 0) {
                declaration.flags = flags or BirElementBase.CHANGED_EXTERNAL
                changedExternals.add(declaration)
            }
            if (declaration is BirClass || declaration is BirTypeParameter) {
                bir2Ir.writeHeader(declaration)
            } else if (flags and BirElementBase.HEADER_STALE == 0) {
                declaration.flags = declaration.flags or BirElementBase.HEADER_STALE
                staleHeaders.add(declaration)
            }
        }
        if (flags and BirElementBase.REGISTERED != 0 && indexEnabled) {
            // The keys that read this declaration may match the elements that reference it now.
            val references = declaration.backReferences ?: return
            for (i in references.indices) {
                val element = references[i]
                if (schema.kindsReadingReferences[element.kindId] && element.flags and BirElementBase.DIRTY == 0) markDirty(element)
            }
        }
    }

    /**
     * Writes the signatures of the declarations changed since the last call to their IR elements, so that the code
     * that reads IR declarations sees the current state: the own properties of a declaration, its parameters,
     * and for a class the list of its members. Bodies and initializers are not written.
     */
    fun syncHeaders() {
        if (staleHeaders.isEmpty()) return
        var i = 0
        while (i < staleHeaders.size) {
            val declaration = staleHeaders[i++]
            if (declaration.flags and BirElementBase.HEADER_STALE != 0) bir2Ir.writeHeader(declaration)
        }
        staleHeaders.clear()
    }

    /**
     * Makes the IR element of [target] get the attributes of the IR element of [source], as `copyAttributes` does.
     */
    fun copyAttributes(target: BirElement, source: BirElement) {
        target as BirElementBase
        source as BirElementBase
        val sourceIr = source.sourceIr ?: attributeSources?.get(source) ?: return
        val targetIr = target.sourceIr
        if (targetIr != null) {
            targetIr.copyAttributes(sourceIr)
        } else {
            val sources = attributeSources ?: java.util.IdentityHashMap<BirElementBase, IrElement>().also { attributeSources = it }
            sources[target] = sourceIr
        }
    }

    fun dispose() {
        ir2Bir.unlink(linkedIr)
        linkedIr.clear()
        for (declaration in referencedExternals) {
            declaration.backReferences = null
        }
        referencedExternals.clear()
        earlyInstantiated.clear()
        for (declaration in staleHeaders) {
            declaration.flags = declaration.flags and BirElementBase.HEADER_STALE.inv()
        }
        staleHeaders.clear()
        for (declaration in changedExternals) {
            declaration.flags = declaration.flags and BirElementBase.CHANGED_EXTERNAL.inv()
        }
        changedExternals.clear()
        attributeSources = null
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
        traverseInTreeOrder(snapshotInTreeOrder(key), root as BirElementBase, enter, exit)
    }

    /**
     * Visits the elements of the subtree of [subtreeRoot] that match [key] the way [traverseInTreeOrder] visits those of the tree.
     * The subtree need not be in the tree, and it may be inside an element that another such visit is in or has skipped.
     */
    fun <E : BirElement> traverseSubtreeInTreeOrder(key: BirIndexKey<E>, subtreeRoot: BirElement, enter: (E) -> Boolean, exit: (E) -> Unit) {
        @Suppress("UNCHECKED_CAST")
        val predicate = key.predicate as ((BirElementBase) -> Boolean)?
        val all = ArrayList<E>()
        val collector = object : BirVisitor() {
            override fun visitElement(element: BirElementBase) {
                @Suppress("UNCHECKED_CAST")
                if (key.matchesClass(element) && (predicate == null || predicate(element))) all.add(element as E)
                element.acceptChildren(this)
            }
        }
        collector.visitElement(subtreeRoot as BirElementBase)
        traverseInTreeOrder(all, subtreeRoot, enter, exit)
    }

    private fun <E : BirElement> traverseInTreeOrder(all: List<E>, root: BirElementBase, enter: (E) -> Boolean, exit: (E) -> Unit) {
        val stack = ArrayList<BirElementBase>()
        val skipped = ArrayList<BirElementBase>()
        val marks = BirElementBase.QUERY_TARGET or BirElementBase.QUERY_ANCESTOR
        for (element in all) {
            element as BirElementBase
            // The nearest element inside the root that is being visited or was skipped, if any.
            var ancestor: BirElementBase? = null
            var top: BirElementBase = element
            while (top !== root) {
                val parent = top.treeParent ?: break
                if (parent.flags and marks != 0) {
                    ancestor = parent
                    break
                }
                top = parent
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
        for (i in keys.indices) {
            val bit = 1L shl i
            if (mask and bit == 0L) {
                val key = keys[i]
                val predicate = key.predicate
                // Without back references a change of a referenced declaration is not seen, so such a key takes every element.
                if (predicate == null || key.readsReferencedDeclarations && !backReferencesEnabled || predicate(element)) {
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
     * The IR element of [element]. The IR declarations show the current signatures of all declarations at this moment,
     * see [syncHeaders].
     */
    fun irOf(element: BirElement): IrElement {
        val ir = bir2Ir.irFor(element as BirElementBase)
        if (element is BirDeclarationSupport && element.flags and BirElementBase.OBSERVED == BirElementBase.HAS_EARLY_IR) {
            // Not in the tree yet, so the changes of its children are not recorded.
            bir2Ir.writeHeader(element)
        }
        syncHeaders()
        return ir
    }

    /**
     * The IR element of [element] as the owner of IR attributes and the key of caches; its properties may be out of date.
     */
    fun irIdentityOf(element: BirElement): IrElement = bir2Ir.irFor(element as BirElementBase)

    /**
     * The BIR subtree for an IR subtree that is not in the IR tree, see [Ir2BirConverterBase.convertFragment].
     */
    fun importIr(ir: IrElement): BirElementBase = ir2Bir.convertFragment(ir)

    /**
     * The BIR function for an IR function created for this file by code that builds IR, see [Ir2BirConverterBase.convertSignature].
     */
    fun importSignature(ir: org.jetbrains.kotlin.ir.declarations.IrFunction): BirElementBase = ir2Bir.convertSignature(ir)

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
