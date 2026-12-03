/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.konan.NativeBackendContext
import org.jetbrains.kotlin.backend.konan.serialization.SerializedClassInfo.ClassInitFlags
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.utils.addToStdlib.getOrSetIfNull

private var IrClass.resolvedInitFlags: ClassInitFlags? by irAttribute(copyByDefault = false)

/**
 * Returns `null` if [irClass] is not from a cache.
 */
internal fun NativeBackendContext.getCachedClassInitFlags(irClass: IrClass): ClassInitFlags? {
    val deserializer = getClassInfoDeserializer(irClass) ?: return null
    // Function interfaces are not stored in caches.
    if (irClass.origin == IrBasedFunctionFactory.classOrigin) return ClassInitFlags(hasGlobalInit = false, hasThreadLocalInit = false)
    return deserializer.getInitFlags(irClass)
}

internal fun NativeBackendContext.getClassInitFlags(irClass: IrClass): ClassInitFlags = irClass::resolvedInitFlags.getOrSetIfNull {
    getCachedClassInitFlags(irClass)?.let { return@getOrSetIfNull it }
    val info = irClass.classInitInfo ?: error("No static initializers info for ${irClass.render()}")
    val superFlags = info.superClassesToInitialize.map { getClassInitFlags(it.owner) }
    ClassInitFlags(
            hasGlobalInit = info.hasOwnGlobalInitializers || superFlags.any { it.hasGlobalInit },
            hasThreadLocalInit = info.hasOwnThreadLocalInitializers || superFlags.any { it.hasThreadLocalInit },
    )
}
