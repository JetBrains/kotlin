/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.ModuleLoweringPass
import org.jetbrains.kotlin.backend.konan.NativeBackendContext
import org.jetbrains.kotlin.backend.konan.NativeGenerationState
import org.jetbrains.kotlin.backend.konan.serialization.SerializedClassInfo.ClassInitFlags
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.simpleFunctions
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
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

/**
 * Removes the static initializers that only trigger superclasses with nothing to initialize.
 *
 * [StaticInitializersLowering] cannot avoid generating them, because the files of the superclasses might not be lowered at that point.
 */
internal class StaticInitializersCleanup(generationState: NativeGenerationState) : ModuleLoweringPass {
    private val context = generationState.context

    override fun lower(irModule: IrModuleFragment) {
        irModule.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                element.acceptChildrenVoid(this)
            }

            override fun visitClass(declaration: IrClass) {
                cleanup(declaration)
                declaration.acceptChildrenVoid(this)
            }
        })
    }

    private fun cleanup(irClass: IrClass) {
        val info = irClass.classInitInfo ?: return
        val flags = context.getClassInitFlags(irClass)

        info.globalInitFunction?.owner?.removeTriggerCalls { it.hasGlobalInit }
        info.threadLocalInitFunction?.owner?.removeTriggerCalls { it.hasThreadLocalInit }

        val redundantFunctions = setOfNotNull(
                info.globalInitFunction?.takeUnless { flags.hasGlobalInit },
                info.threadLocalInitFunction?.takeUnless { flags.hasThreadLocalInit },
                irClass.clinitTriggerFunction?.takeUnless { flags.hasGlobalInit || flags.hasThreadLocalInit },
        )
        if (redundantFunctions.isEmpty()) return

        irClass.declarations.removeAll { it is IrSimpleFunction && it.symbol in redundantFunctions }
        for (function in irClass.simpleFunctions()) {
            function.removeCalls { it.symbol in redundantFunctions }
        }
        if (!flags.hasGlobalInit && info.globalInitFunction != null) {
            // A non-standalone thread local initializer waits for the global one, which no longer exists.
            info.threadLocalInitFunction?.owner?.origin = StaticInitializersOrigins.STATIC_STANDALONE_THREAD_LOCAL_INITIALIZER
        }
    }

    private fun IrSimpleFunction.removeTriggerCalls(isNeeded: (ClassInitFlags) -> Boolean) = removeCalls { call ->
        val callee = call.symbol.owner
        val calleeParentClass = callee.parent as? IrClass ?: return@removeCalls false
        calleeParentClass.clinitTriggerFunction == callee.symbol && !isNeeded(context.getClassInitFlags(calleeParentClass))
    }

    private fun IrSimpleFunction.removeCalls(predicate: (IrCall) -> Boolean) {
        // clinit-related calls are always first statements of function, so it's fine to not use visitor
        (body as? IrBlockBody)?.statements?.removeAll { it is IrCall && predicate(it) }
    }
}
