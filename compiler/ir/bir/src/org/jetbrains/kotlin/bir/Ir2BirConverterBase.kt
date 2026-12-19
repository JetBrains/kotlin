/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.bir

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.get
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.set
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.visitors.IrVisitor

/**
 * The BIR element of an IR element that is referenced but is not a declaration, such as a loop or a returnable block.
 * Declarations keep theirs in [IrDeclarationBase.birTwin].
 */
private val birTwinAttribute = irAttribute<IrElement, BirElementBase>(copyByDefault = false).create(null, "birTwin")

class BirUnsupportedElementException(element: IrElement) : RuntimeException("No BIR element for ${element::class.java.simpleName}")

/**
 * The hand-written part of the generated [Ir2BirConverter].
 *
 * A declaration of the converted file referenced before the walk reaches it gets an empty object first, which is filled later.
 * A declaration outside the file gets a view: its children are converted except bodies, and member lists are converted
 * at the first access.
 */
abstract class Ir2BirConverterBase(val session: BirSession) : IrVisitor<BirElementBase, Nothing?>() {
    @JvmField
    protected var stubMode = false

    @JvmField
    protected var shellOnly = false

    /** Whether the body of a function and the default values of its parameters are left out, see [convertSignature]. */
    @JvmField
    protected var signatureOnly = false

    private var persistentStub = false
    private var currentFile: IrFile? = null
    private val pendingShells = ArrayList<IrElement>()
    private var walking = false

    override fun visitElement(element: IrElement, data: Nothing?): BirElementBase = throw BirUnsupportedElementException(element)

    fun twinOf(ir: IrElement): BirElementBase? =
        if (ir is IrDeclarationBase) ir.birTwin as BirElementBase? else ir[birTwinAttribute]

    private fun setTwin(ir: IrElement, bir: BirElementBase?) {
        if (ir is IrDeclarationBase) ir.birTwin = bir else ir[birTwinAttribute] = bir
    }

    protected fun link(ir: IrElement, bir: BirElementBase) {
        setTwin(ir, bir)
        bir.sourceIr = ir
        if (!(stubMode && persistentStub)) session.linkedIr.add(ir)
    }

    /**
     * Links an IR element created for [bir] during the conversion back or before it.
     */
    internal fun linkCreated(ir: IrElement, bir: BirElementBase) {
        setTwin(ir, bir)
        session.linkedIr.add(ir)
    }

    internal fun unlink(elements: List<IrElement>) {
        for (element in elements) {
            setTwin(element, null)
        }
    }

    protected fun finish(bir: BirElementBase) {
        bir.flags = bir.flags or when {
            !stubMode -> BirElementBase.TRACKED
            persistentStub -> BirElementBase.EXTERNAL or BirElementBase.PERSISTENT
            else -> BirElementBase.EXTERNAL
        }
    }

    fun convertFile(irFile: IrFile): BirFile {
        currentFile = irFile
        walking = true
        try {
            val file = irFile.accept(this, null)
            fillPendingShells()
            return file as BirFile
        } finally {
            walking = false
            pendingShells.clear()
        }
    }

    private fun fillPendingShells() {
        var i = 0
        while (i < pendingShells.size) {
            val ir = pendingShells[i++]
            if (!twinOf(ir)!!.isFilled) ir.accept(this, null)
        }
        pendingShells.clear()
    }

    /**
     * Converts an IR subtree that a lowering got from code that builds IR, to put it into the tree. The elements keep
     * their IR elements. Declarations inside the subtree are not supported.
     */
    fun convertFragment(ir: IrElement): BirElementBase {
        val savedStubMode = stubMode
        val savedShellOnly = shellOnly
        stubMode = false
        shellOnly = false
        try {
            return ir.accept(this, null)
        } finally {
            stubMode = savedStubMode
            shellOnly = savedShellOnly
        }
    }

    /**
     * The BIR function for an IR function that code which builds IR created for this file, without its body and without the default
     * values of its parameters: they may be the IR elements of another function, which the caller moves on BIR.
     * A function that has a BIR element already, or that is not in this file, is treated as by [elementRef].
     *
     * The property of such a function is not a part of the tree and is kept up to date in IR by the code that created it.
     * So its BIR element is not the parent of its accessors: a change of an accessor does not make it written back.
     */
    fun convertSignature(ir: IrFunction): BirElementBase {
        twinOf(ir)?.let { return it }
        if (ownership(ir) != Ownership.OWNED) return elementRef(ir)
        val savedStubMode = stubMode
        val savedShellOnly = shellOnly
        stubMode = false
        shellOnly = false
        signatureOnly = true
        try {
            val result = ir.accept(this, null)
            val property = (ir as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.let(::twinOf) as? BirProperty
            if (property != null) {
                for (accessor in listOf(property.getter, property.setter)) {
                    if (accessor != null && accessor.treeParent === property) (accessor as BirElementBase).treeParent = null
                }
            }
            return result
        } finally {
            stubMode = savedStubMode
            shellOnly = savedShellOnly
            signatureOnly = false
        }
    }

    fun ref(symbol: IrSymbol): BirElementBase {
        val owner = symbol.owner as IrElement
        return twinOf(owner) ?: resolveMissing(owner)
    }

    fun elementRef(ir: IrElement): BirElementBase = twinOf(ir) ?: resolveMissing(ir)

    protected fun refList(symbols: List<IrSymbol>): List<BirElementBase> =
        if (symbols.isEmpty()) emptyList() else symbols.map(::ref)

    private enum class Ownership { OWNED, SESSION_VIEW, PERSISTENT_VIEW }

    private fun ownership(element: IrElement): Ownership {
        var current: Any = element
        while (true) {
            when (current) {
                is IrFile -> return if (current === currentFile) Ownership.OWNED else Ownership.SESSION_VIEW
                is IrExternalPackageFragment -> return Ownership.PERSISTENT_VIEW
                is IrDeclaration -> current = try {
                    current.parent
                } catch (_: IllegalStateException) {
                    return Ownership.OWNED
                }
                // A returnable block or a loop is referenced only from inside itself.
                else -> return if (current === element) Ownership.OWNED else Ownership.SESSION_VIEW
            }
        }
    }

    private fun resolveMissing(ir: IrElement): BirElementBase = when (ownership(ir)) {
        Ownership.OWNED -> shell(ir)
        Ownership.SESSION_VIEW -> view(ir, persistent = false)
        Ownership.PERSISTENT_VIEW -> view(ir, persistent = true)
    }

    private fun shell(ir: IrElement): BirElementBase {
        val savedStubMode = stubMode
        val savedShellOnly = shellOnly
        stubMode = false
        shellOnly = true
        try {
            val result = ir.accept(this, null)
            pendingShells.add(ir)
            if (!walking) {
                // A reference made by a lowering: nothing fills the object later, so it is filled now.
                shellOnly = false
                walking = true
                try {
                    fillPendingShells()
                } finally {
                    walking = false
                }
            }
            return result
        } finally {
            stubMode = savedStubMode
            shellOnly = savedShellOnly
        }
    }

    private fun view(ir: IrElement, persistent: Boolean): BirElementBase {
        // A declaration that is a child of another declaration is converted as a part of that one.
        val container: IrElement? = when (ir) {
            is IrSimpleFunction -> ir.correspondingPropertySymbol?.owner?.takeIf { it.getter === ir || it.setter === ir }
            is IrField -> ir.correspondingPropertySymbol?.owner?.takeIf { it.backingField === ir }
            is IrValueParameter, is IrTypeParameter -> (ir as IrDeclaration).parent as? IrDeclaration
            else -> null
        }
        if (container != null) {
            if (twinOf(container) == null) view(container, persistent)
            twinOf(ir)?.let { return it }
        }
        return convertView(ir, persistent)
    }

    private fun convertView(ir: IrElement, persistent: Boolean): BirElementBase {
        val savedStubMode = stubMode
        val savedShellOnly = shellOnly
        val savedPersistent = persistentStub
        val savedSignatureOnly = signatureOnly
        stubMode = true
        shellOnly = false
        persistentStub = persistent
        signatureOnly = false
        try {
            return ir.accept(this, null)
        } finally {
            stubMode = savedStubMode
            shellOnly = savedShellOnly
            persistentStub = savedPersistent
            signatureOnly = savedSignatureOnly
        }
    }

    protected fun lazyDeclarations(list: BirChildList<*>, container: IrDeclarationContainer) {
        list.lazySource = container
    }

    internal fun loadLazyDeclarations(list: BirChildList<*>, source: Any, owner: BirElementBase) {
        val savedStubMode = stubMode
        val savedShellOnly = shellOnly
        val savedPersistent = persistentStub
        stubMode = true
        shellOnly = false
        val savedSignatureOnly = signatureOnly
        persistentStub = owner.flags and BirElementBase.PERSISTENT != 0
        signatureOnly = false
        try {
            for (declaration in (source as IrDeclarationContainer).declarations) {
                list.addRaw(declaration.accept(this, null))
            }
        } finally {
            stubMode = savedStubMode
            shellOnly = savedShellOnly
            persistentStub = savedPersistent
            signatureOnly = savedSignatureOnly
        }
    }

    internal fun parentOfDetached(declaration: BirDeclarationSupport): BirDeclarationParent? {
        val ir = declaration.sourceIr as? IrDeclaration ?: return null
        return elementRef(ir.parent as IrElement) as BirDeclarationParent
    }
}
