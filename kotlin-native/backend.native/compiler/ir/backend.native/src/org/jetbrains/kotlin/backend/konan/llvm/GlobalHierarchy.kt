/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.llvm

import org.jetbrains.kotlin.backend.konan.NativeBackendContext
import org.jetbrains.kotlin.backend.konan.ir.getSuperClassNotAny
import org.jetbrains.kotlin.backend.konan.ir.isAbstract
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.objcinterop.isObjCClass
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.isInterface
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.backend.konan.serialization.SerializedClassHierarchyRecord
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.objcinterop.isExternalObjCClass

internal val IrClass.needsInterfaceLookupTable: Boolean
    get() = !isInterface && !isAbstract() && !isObjCClass()


internal fun IrClass.buildClassHierarchyRecord(context: NativeBackendContext) = SerializedClassHierarchyRecord(
        className = crossModuleName(),
        isInterface = isInterface,
        superClassName = getSuperClassNotAny()
                ?.takeUnless { it.isExternalObjCClass() }
                ?.crossModuleName(),
        interfaceNames = superTypes.mapNotNull { it.classOrNull?.owner }
                .filter { it.isInterface && !it.isExternalObjCClass() }
                .map { it.crossModuleName() },
        interfaceVTableSize = if (isInterface) context.getLayoutBuilder(this).interfaceVTableEntries.size else 0,
        hasInterfaceLookupTable = needsInterfaceLookupTable,
)

/** The hierarchy piece contributed by [this] element, including the classes declared inside function bodies. */
internal fun IrModuleFragment.buildClassHierarchyRecords(context: NativeBackendContext): List<SerializedClassHierarchyRecord> {
    val records = mutableListOf<SerializedClassHierarchyRecord>()

    acceptVoid(object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        override fun visitClass(declaration: IrClass) {
            if (declaration.isExternalObjCClass()) return

            records += declaration.buildClassHierarchyRecord(context)
            super.visitClass(declaration)
        }
    })
    return records
}
