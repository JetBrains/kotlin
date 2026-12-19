/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.IrElement

/**
 * The part of the element API that is not generated from the tree model.
 */
interface BirNode {
    /**
     * The element this element is a child of. Maintained by the tree: assigning an element to a child property
     * or adding it to a child list sets it.
     */
    val treeParent: BirElementBase?

    /**
     * Puts [new] into the place this element takes in its [treeParent].
     */
    fun replaceWith(new: BirElement?)
}

abstract class BirVisitor {
    abstract fun visitElement(element: BirElementBase)
}

abstract class BirReferenceVisitor {
    abstract fun visitReference(from: BirElementBase, target: BirSymbol)
}

abstract class BirElementBase : BirElement {
    final override var treeParent: BirElementBase? = null
        internal set

    /**
     * The IR element this element was converted from, or the IR element created for it. It keeps its identity
     * when the tree is converted back, so everything keyed by IR elements stays valid.
     */
    @JvmField
    var sourceIr: IrElement? = null

    @JvmField
    internal var flags: Int = 0

    @JvmField
    internal var indexMask: Long = 0

    private var _startOffset: Int = -1
    private var _endOffset: Int = -1

    final override var startOffset: Int
        get() = _startOffset
        set(value) {
            _startOffset = value
            changed()
        }

    final override var endOffset: Int
        get() = _endOffset
        set(value) {
            _endOffset = value
            changed()
        }

    fun initOffsets(startOffset: Int, endOffset: Int) {
        _startOffset = startOffset
        _endOffset = endOffset
    }

    abstract val kindId: Int

    open fun acceptChildren(visitor: BirVisitor) {}

    /**
     * Replaces the child slot that holds [old] with [new]. Returns false if no slot holds [old].
     */
    open fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean = false

    open fun acceptReferences(visitor: BirReferenceVisitor) {}

    val isFilled: Boolean get() = flags and FILLED != 0
    val isExternalView: Boolean get() = flags and EXTERNAL != 0

    fun markFilled() {
        flags = flags or FILLED
    }

    /**
     * Called by every property setter.
     */
    fun changed() {
        val f = flags
        if (f and OBSERVED != 0) changedSlow(f)
    }

    private fun changedSlow(f: Int) {
        if (f and EXTERNAL == 0 && f and SELF_MODIFIED == 0) {
            flags = f or SELF_MODIFIED
            markSubtreeModified()
        }
        if (f and (REGISTERED or DIRTY) == REGISTERED) BirSession.current?.markDirty(this)
        if (this is BirDeclarationSupport) BirSession.current?.declarationChanged(this)
    }

    internal fun markSubtreeModified() {
        var element: BirElementBase? = this
        while (element != null && element.flags and SUBTREE_MODIFIED == 0) {
            element.flags = element.flags or SUBTREE_MODIFIED
            element = element.treeParent
        }
    }

    fun childReplaced(old: BirElement?, new: BirElement?) {
        if (old === new) return
        if (old != null) {
            old as BirElementBase
            if (old.treeParent === this) old.treeParent = null
        }
        if (new != null) attachChild(new as BirElementBase)
        changed()
    }

    internal fun attachChild(child: BirElementBase) {
        val oldParent = child.treeParent
        // The old parent keeps a stale slot until the caller overwrites it; it has to be written back in any case.
        if (oldParent != null && oldParent !== this) {
            // A property only refers to an accessor or a field that its class holds.
            if (this is BirProperty) return
            oldParent.changed()
        }
        child.treeParent = this
        child.flags = child.flags or MOVED
        if (flags and (REGISTERED or TRACKED) != 0) BirSession.current?.childAttached(child)
    }

    /**
     * Makes [child] a child of this element without the bookkeeping of a tree mutation; for the converters.
     */
    fun adopt(child: BirElementBase): BirElementBase {
        // An IR declaration can be held by two parents, such as an accessor by its class and by its lowered property.
        // The first one, which is the one in the tree, stays the parent.
        if (child.treeParent == null) child.treeParent = this
        return child
    }

    internal fun detachChild(child: BirElementBase) {
        if (child.treeParent === this) child.treeParent = null
    }

    fun referenceChanged(old: BirSymbol?, new: BirSymbol?) {
        val f = flags
        if (f and OBSERVED != 0) {
            changedSlow(f)
            if (f and REGISTERED != 0 && new != null && new !== old) BirSession.current?.recordBackReference(this, new)
        }
    }

    final override fun replaceWith(new: BirElement?) {
        val parent = treeParent ?: error("Cannot replace an element without a parent")
        check(parent.replaceChild(this, new as BirElementBase?)) { "The parent does not hold the element in any child slot" }
    }

    /**
     * Whether this element is reachable from [root] by parent links.
     */
    fun isAttachedTo(root: BirElementBase): Boolean {
        var element: BirElementBase? = this
        while (element != null) {
            if (element === root) return true
            element = element.treeParent
        }
        return false
    }

    companion object {
        /** A declaration whose properties are converted, as opposed to an empty object created for a forward reference. */
        internal const val FILLED = 1

        /** Converted from IR and in sync with it unless [SELF_MODIFIED] or [SUBTREE_MODIFIED] is set. */
        internal const val TRACKED = 2
        internal const val SELF_MODIFIED = 4
        internal const val SUBTREE_MODIFIED = 8

        /** Known to the session: classified by the index and has its references recorded. */
        internal const val REGISTERED = 16
        internal const val DIRTY = 32

        /** A read-only view of a declaration outside the converted file. */
        internal const val EXTERNAL = 64
        internal const val MOVED = 128
        internal const val WRITTEN = 256

        /** An external declaration of a dependency, kept for the whole module. */
        internal const val PERSISTENT = 512

        /** Temporary marks of a tree order query. */
        internal const val QUERY_TARGET = 1024
        internal const val QUERY_ANCESTOR = 2048

        /** A declaration whose IR element does not show its current signature. */
        internal const val HEADER_STALE = 4096

        /** Created in this session and already has an IR element, which has to follow the changes of the element. */
        internal const val HAS_EARLY_IR = 8192

        /** A declaration outside the file that was changed in this session. */
        internal const val CHANGED_EXTERNAL = 16384

        /** The elements whose changes are recorded. */
        internal const val OBSERVED = TRACKED or REGISTERED or EXTERNAL or HAS_EARLY_IR
    }
}

/**
 * Replaces this element with the result of [transform], which may put this element into the new one.
 */
inline fun <T : BirElementBase> T.replaceBy(transform: (T) -> BirElement?) {
    val parent = treeParent ?: error("Cannot replace an element without a parent")
    val new = transform(this)
    if (new !== this) {
        check(parent.replaceChild(this, new as BirElementBase?)) { "The parent does not hold the element in any child slot" }
    }
}

inline fun <reified T> BirElement.findAncestor(): T? {
    var element = treeParent
    while (element != null) {
        if (element is T) return element
        element = element.treeParent
    }
    return null
}

/**
 * The superclass of [BirDeclarationBase].
 */
abstract class BirDeclarationSupport : BirElementBase() {
    private var parentHint: BirDeclarationParent? = null

    @JvmField
    internal var backReferences: ArrayList<BirElementBase>? = null

    /**
     * The nearest enclosing declaration parent, as in IR. For a declaration that is not in a tree, it is the value
     * that was assigned, or the parent of the IR declaration it was converted from.
     */
    var parent: BirDeclarationParent
        get() {
            var element = treeParent
            while (element != null) {
                if (element is BirDeclarationParent) return element
                element = element.treeParent
            }
            parentHint?.let { return it }
            val resolved = BirSession.current?.parentOfDetached(this)
                ?: error("Parent of a detached declaration is not set")
            parentHint = resolved
            return resolved
        }
        set(value) {
            parentHint = value
        }

    /**
     * The [parent], or null if this declaration is not in a tree and has no parent assigned.
     */
    val parentOrNull: BirDeclarationParent?
        get() {
            if (treeParent == null && parentHint == null && sourceIr == null) return null
            return try {
                parent
            } catch (_: IllegalStateException) {
                null
            }
        }
}

/**
 * A list of child elements. It sets the parent of the elements put into it.
 */
class BirChildList<E : BirElement?>(private val owner: BirElementBase) : AbstractMutableList<E>() {
    private var elements: Array<BirElementBase?> = EMPTY
    private var count = 0

    /** The IR declaration container whose declarations this list shows; they are converted at the first access. */
    @JvmField
    internal var lazySource: Any? = null

    private fun ensureLoaded() {
        val source = lazySource ?: return
        lazySource = null
        BirSession.current!!.loadLazyDeclarations(this, source, owner)
    }

    override val size: Int
        get() {
            ensureLoaded()
            return count
        }

    @Suppress("UNCHECKED_CAST")
    override fun get(index: Int): E {
        ensureLoaded()
        if (index >= count) throw IndexOutOfBoundsException("Index $index, size $count")
        return elements[index] as E
    }

    override fun set(index: Int, element: E): E {
        ensureLoaded()
        if (index >= count) throw IndexOutOfBoundsException("Index $index, size $count")
        @Suppress("UNCHECKED_CAST")
        val old = elements[index] as E
        elements[index] = element as BirElementBase?
        owner.childReplaced(old, element)
        return old
    }

    override fun add(index: Int, element: E) {
        ensureLoaded()
        if (index > count) throw IndexOutOfBoundsException("Index $index, size $count")
        grow()
        System.arraycopy(elements, index, elements, index + 1, count - index)
        elements[index] = element as BirElementBase?
        count++
        modCount++
        owner.childReplaced(null, element)
        if (element == null) owner.changed()
    }

    override fun removeAt(index: Int): E {
        ensureLoaded()
        if (index >= count) throw IndexOutOfBoundsException("Index $index, size $count")
        @Suppress("UNCHECKED_CAST")
        val old = elements[index] as E
        System.arraycopy(elements, index + 1, elements, index, count - index - 1)
        elements[--count] = null
        modCount++
        owner.childReplaced(old, null)
        if (old == null) owner.changed()
        return old
    }

    override fun clear() {
        ensureLoaded()
        for (i in 0 until count) {
            elements[i]?.let(owner::detachChild)
            elements[i] = null
        }
        count = 0
        modCount++
        owner.changed()
    }

    private fun grow() {
        if (count == elements.size) elements = elements.copyOf(if (count == 0) 4 else count * 2)
    }

    fun reserve(capacity: Int) {
        if (elements.size < capacity) elements = elements.copyOf(capacity)
    }

    /**
     * Adds a converted element without the bookkeeping of a tree mutation.
     */
    fun addRaw(element: BirElementBase?) {
        grow()
        elements[count++] = element
        if (element != null && element.treeParent == null) element.treeParent = owner
    }

    fun assign(newElements: List<E>) {
        ensureLoaded()
        if (newElements === this) return
        val copy = newElements.toTypedArray<Any?>()
        for (i in 0 until count) {
            elements[i]?.let(owner::detachChild)
            elements[i] = null
        }
        count = 0
        if (elements.size < copy.size) elements = arrayOfNulls(copy.size)
        for (element in copy) {
            elements[count++] = element as BirElementBase?
            if (element != null) owner.attachChild(element)
        }
        modCount++
        owner.changed()
    }

    fun acceptEach(visitor: BirVisitor) {
        if (lazySource != null) return
        var i = 0
        while (i < count) {
            elements[i]?.let(visitor::visitElement)
            i++
        }
    }

    fun replace(old: BirElementBase, new: BirElementBase?): Boolean {
        if (lazySource != null) return false
        for (i in 0 until count) {
            if (elements[i] === old) {
                elements[i] = new
                owner.childReplaced(old, new)
                return true
            }
        }
        return false
    }

    /** The element at [index] without the checks of [get]; for the converters. */
    fun rawAt(index: Int): BirElementBase? = elements[index]

    val rawSize: Int get() = count

    companion object {
        private val EMPTY = arrayOfNulls<BirElementBase>(0)
    }
}

/**
 * A list of values that are not elements, such as type arguments. It tells its owner about every change.
 */
class BirDataList<T>(private val owner: BirElementBase) : AbstractMutableList<T>() {
    private var values: Array<Any?> = EMPTY
    private var count = 0

    override val size: Int get() = count

    @Suppress("UNCHECKED_CAST")
    override fun get(index: Int): T {
        if (index >= count) throw IndexOutOfBoundsException("Index $index, size $count")
        return values[index] as T
    }

    override fun set(index: Int, element: T): T {
        val old = get(index)
        values[index] = element
        owner.changed()
        return old
    }

    override fun add(index: Int, element: T) {
        if (index > count) throw IndexOutOfBoundsException("Index $index, size $count")
        if (count == values.size) values = values.copyOf(if (count == 0) 2 else count * 2)
        System.arraycopy(values, index, values, index + 1, count - index)
        values[index] = element
        count++
        modCount++
        owner.changed()
    }

    override fun removeAt(index: Int): T {
        val old = get(index)
        System.arraycopy(values, index + 1, values, index, count - index - 1)
        values[--count] = null
        modCount++
        owner.changed()
        return old
    }

    companion object {
        private val EMPTY = arrayOfNulls<Any>(0)
    }
}
