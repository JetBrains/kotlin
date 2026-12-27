/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.backend.common.lower.createIrBuilder
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.konan.util.reportCompilationErrorAndThrow
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.builders.irBlockBody
import org.jetbrains.kotlin.ir.builders.irCall
import org.jetbrains.kotlin.ir.builders.irGet
import org.jetbrains.kotlin.ir.builders.irReturn
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.konan.library.KLIB_PROPERTY_SDK_PROVIDERS
import org.jetbrains.kotlin.konan.library.KLIB_PROPERTY_SDK_REQUIREMENTS
import org.jetbrains.kotlin.konan.library.SdkFunctionSignature
import org.jetbrains.kotlin.library.KotlinLibrary

internal val KotlinLibrary.hasSdkFunctions: Boolean
    get() = manifestProperties.containsKey(KLIB_PROPERTY_SDK_PROVIDERS) || manifestProperties.containsKey(KLIB_PROPERTY_SDK_REQUIREMENTS)

/**
 * Resolve the declaration before lowering so ordinary Kotlin calls, function references, exceptions
 * and object returns all follow the Kotlin ABI. Never turn a Kotlin signature into a raw C symbol.
 */
internal fun LinkKlibsContext.bindSdkFunctions(modules: List<IrModuleFragment>, builtIns: IrBuiltIns) {
    val requirements = mutableListOf<Pair<SdkFunctionSignature, IrSimpleFunction>>()
    val providers = mutableMapOf<SdkFunctionSignature, IrSimpleFunction>()
    fun fail(message: String): Nothing = config.configuration.reportCompilationErrorAndThrow(message)

    for (module in modules) {
        if (module.kotlinLibrary?.hasSdkFunctions != true) continue
        for (file in module.files) {
            for (function in file.declarations) {
                if (function !is IrSimpleFunction) continue
                val signature = function.sdkFunctionSignature() ?: continue
                if (function.isExternal) {
                    requirements += signature to function
                } else {
                    val previous = providers.put(signature, function)
                    if (previous != null) {
                        fail("Multiple implementations of SDK function '$signature' were found in " +
                                "'${previous.fqNameWhenAvailable}' and '${function.fqNameWhenAvailable}'.")
                    }
                }
            }
        }
    }

    for ([signature, function] in requirements) {
        val provider = providers[signature]
        if (provider == null) {
            val candidates = providers.keys.filter { it.name == signature.name }
            val hint = if (candidates.isEmpty()) "Supply a function annotated with '@ProvidesSdkFunction(\"${signature.name}\")'."
            else "Available implementations have signatures ${candidates.joinToString { "'$it'" }}."
            fail("Missing implementation of SDK function '$signature'. $hint")
        }
        if (provider.returnType != function.returnType ||
                provider.parameters.indices.any { provider.parameters[it].type != function.parameters[it].type }) {
            fail("The implementation of SDK function '$signature' uses different Kotlin types.")
        }
        function.isExternal = false
        function.body = builtIns.createIrBuilder(function.symbol, function.startOffset, function.endOffset).irBlockBody {
            val call = irCall(provider.symbol)
            for ([index, parameter] in function.parameters.withIndex()) {
                call.arguments[index] = irGet(parameter)
            }
            +irReturn(call)
        }
    }
}
