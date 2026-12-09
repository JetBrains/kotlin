/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.FileLoweringPass
import org.jetbrains.kotlin.backend.konan.NativeLoweringContext
import org.jetbrains.kotlin.backend.konan.ir.allOverriddenFunctions
import org.jetbrains.kotlin.backend.konan.ir.implementedInterfaces
import org.jetbrains.kotlin.backend.konan.isImplementationOfExportedFakeOverride
import org.jetbrains.kotlin.backend.konan.isImplementedByExportedInheritableClass
import org.jetbrains.kotlin.backend.konan.llvm.isExported
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.isOriginallyLocal
import org.jetbrains.kotlin.ir.util.simpleFunctions
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

private val IrSimpleFunction.isPrivateOrBelongsToPrivateClass: Boolean
    get() {
        if (DescriptorVisibilities.isPrivate(this.visibility)) return true
        val owner = this.correspondingPropertySymbol?.owner?.parent ?: this.parent
        return owner is IrClass && (DescriptorVisibilities.isPrivate(owner.visibility) || owner.isOriginallyLocal)
    }

private val IrSimpleFunction.isImplementationFromPrivateClass: Boolean
    get() = !this.isFakeOverride && this.modality != Modality.ABSTRACT && this.isPrivateOrBelongsToPrivateClass

/**
 * An exported class might implement a private interface, and then the interface gets referenced from wherever the class is used,
 * which, with the compiler caches, might be another LLVM module. This pass finds what has to be visible to the linker in that case:
 *
 * - The functions the class inherits from the interface: a non-virtual call to the corresponding fake override is bound directly
 *   to such a function. The same goes for the default arguments stub of the function: a call with omitted arguments is bound
 *   to the stub of the function the default values are declared in.
 *   These functions are marked with [isImplementationOfExportedFakeOverride].
 *
 * - The interface itself if the class can be inherited from: the type info of an inheritor references the type infos
 *   of all the interfaces it implements.
 *   Such interfaces are marked with [isImplementedByExportedInheritableClass].
 */
internal class InheritedPrivateInterfacesMarker(val context: NativeLoweringContext) : FileLoweringPass {
    override fun lower(irFile: IrFile) {
        irFile.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                element.acceptChildrenVoid(this)
            }

            override fun visitClass(declaration: IrClass) {
                declaration.acceptChildrenVoid(this)

                if (declaration.isOriginallyLocal || DescriptorVisibilities.isPrivate(declaration.visibility)) return
                for (irFunction in declaration.simpleFunctions()) {
                    if (!irFunction.isFakeOverride || irFunction.isPrivateOrBelongsToPrivateClass) continue
                    for (overriddenFunction in irFunction.allOverriddenFunctions) {
                        if (overriddenFunction.isImplementationFromPrivateClass)
                            overriddenFunction.isImplementationOfExportedFakeOverride = true
                    }
                }

                if (declaration.modality != Modality.FINAL) {
                    for (implementedInterface in declaration.implementedInterfaces) {
                        if (!implementedInterface.isExported)
                            implementedInterface.isImplementedByExportedInheritableClass = true
                    }
                }
            }
        })
    }
}
