/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.llvm

import llvm.*
import org.jetbrains.kotlin.konan.target.BinaryFormat
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.binaryFormat

/**
 * The part of exception handling that depends on the C++ ABI of the runtime.
 *
 * The runtime throws every Kotlin exception as a C++ `ExceptionObjHolder`. Each method is called with the builder at the start
 * of an empty block used as an unwind destination. Kotlin code never runs inside a C++ catch: an implementation first takes the
 * Kotlin object out of the C++ exception and ends the catch.
 */
internal sealed class ExceptionModel(
        val personalityFunctionName: String,
        val terminateFunctionName: String,
        val kotlinExceptionTypeName: String,
) {
    companion object {
        fun forTarget(target: KonanTarget): ExceptionModel = ItaniumExceptionModel(target)
    }

    /** Returns the caught Kotlin exception. Ordinary code can follow at the resulting builder position. */
    abstract fun catchKotlinException(generator: FunctionGenerationContext): LLVMValueRef

    /** Forward Kotlin and optionally wrapped Objective-C exceptions. Terminate on other foreign exceptions. */
    abstract fun filterExceptions(
            generator: FunctionGenerationContext,
            outerHandler: ExceptionHandler,
            wrapObjCExceptions: Boolean,
            switchThreadState: Boolean,
    )

    /** Runs [action] and continues unwinding. The action can only call functions that never throw. */
    abstract fun cleanup(generator: FunctionGenerationContext, action: () -> Unit)
}

/** Landing pads and the Itanium C++ ABI, including the GNU personality for MinGW. */
private class ItaniumExceptionModel(target: KonanTarget) : ExceptionModel(
        personalityFunctionName = if (target.binaryFormat() == BinaryFormat.PE_COFF) "__gxx_personality_seh0" else "__gxx_personality_v0",
        terminateFunctionName = "_ZSt9terminatev",
        kotlinExceptionTypeName = "_ZTI18ExceptionObjHolder",
) {
    override fun catchKotlinException(generator: FunctionGenerationContext): LLVMValueRef = with(generator) {
        val landingpad = gxxLandingpad(numClauses = 1, name = "lp")
        LLVMAddClause(landingpad, llvm.kNull)

        // TODO: properly handle C++ exceptions: currently C++ exception can be thrown out from try-finally
        // bypassing the finally block.

        extractKotlinException(landingpad)
    }

    override fun filterExceptions(
            generator: FunctionGenerationContext,
            outerHandler: ExceptionHandler,
            wrapObjCExceptions: Boolean,
            switchThreadState: Boolean,
    ) = with(generator) {
        val landingpad = gxxLandingpad(2, switchThreadState = switchThreadState)
        LLVMAddClause(landingpad, kotlinExceptionRtti)
        if (wrapObjCExceptions) {
            LLVMAddClause(landingpad, objcNSExceptionRtti.llvm)
        }
        LLVMAddClause(landingpad, llvm.kNull)

        val fatalForeignExceptionBlock = basicBlock("fatalForeignException", position()?.start)
        val forwardKotlinExceptionBlock = basicBlock("forwardKotlinException", position()?.start)

        val typeId = extractValue(landingpad, 1)
        val isKotlinException = icmpEq(
                typeId,
                call(llvm.llvmEhTypeidFor, listOf(kotlinExceptionRtti))
        )

        if (wrapObjCExceptions) {
            val foreignExceptionBlock = basicBlock("foreignException", position()?.start)
            val forwardNativeExceptionBlock = basicBlock("forwardNativeException", position()?.start)

            condBr(isKotlinException, forwardKotlinExceptionBlock, foreignExceptionBlock)
            appendingTo(foreignExceptionBlock) {
                val isObjCException = icmpEq(
                        typeId,
                        call(llvm.llvmEhTypeidFor, listOf(objcNSExceptionRtti.llvm))
                )
                condBr(isObjCException, forwardNativeExceptionBlock, fatalForeignExceptionBlock)

                appendingTo(forwardNativeExceptionBlock) {
                    val exception = createForeignException(landingpad, outerHandler)
                    outerHandler.genThrow(this, exception)
                }
            }
        } else {
            condBr(isKotlinException, forwardKotlinExceptionBlock, fatalForeignExceptionBlock)
        }

        appendingTo(forwardKotlinExceptionBlock) {
            // Rethrow Kotlin exception to real handler.
            outerHandler.genThrow(this, extractKotlinException(landingpad))
        }

        appendingTo(fatalForeignExceptionBlock) {
            terminateWithCurrentException(landingpad)
        }
    }

    private fun FunctionGenerationContext.extractKotlinException(landingpadResult: LLVMValueRef): LLVMValueRef {
        val exceptionRecord = extractValue(landingpadResult, 0, "er")

        // __cxa_begin_catch returns pointer to C++ exception object.
        val beginCatch = llvm.cxaBeginCatchFunction
        val exceptionRawPtr = call(beginCatch, listOf(exceptionRecord))

        // Pointer to Kotlin exception object:
        val exceptionPtr = call(llvm.Kotlin_getExceptionObject, listOf(exceptionRawPtr), Lifetime.GLOBAL)

        // __cxa_end_catch performs some C++ cleanup, including calling `ExceptionObjHolder` class destructor.
        val endCatch = llvm.cxaEndCatchFunction
        call(endCatch, listOf())

        return exceptionPtr
    }

    private fun FunctionGenerationContext.createForeignException(landingpadResult: LLVMValueRef, exceptionHandler: ExceptionHandler): LLVMValueRef {
        val exceptionRecord = extractValue(landingpadResult, 0, "er")

        // __cxa_begin_catch returns pointer to C++ exception object.
        val exceptionRawPtr = call(llvm.cxaBeginCatchFunction, listOf(exceptionRecord))

        // This will take care of ARC - need to be done in the catching scope, i.e. before __cxa_end_catch
        val exception = call(context.symbols.createForeignException.owner.llvmFunction,
                listOf(exceptionRawPtr),
                Lifetime.GLOBAL, exceptionHandler)

        call(llvm.cxaEndCatchFunction, listOf())
        return exception
    }

    override fun cleanup(generator: FunctionGenerationContext, action: () -> Unit) = with(generator) {
        val landingpad = gxxLandingpad(numClauses = 0)
        LLVMSetCleanup(landingpad, 1)
        action()
        LLVMBuildResume(builder, landingpad)
        Unit
    }
}
