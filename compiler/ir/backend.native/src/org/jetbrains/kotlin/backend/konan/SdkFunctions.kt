/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.backend.konan.driver.NativePhaseContext
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.getConstArgument
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.konan.library.KLIB_PROPERTY_SDK_PROVIDERS
import org.jetbrains.kotlin.konan.library.KLIB_PROPERTY_SDK_REQUIREMENTS
import org.jetbrains.kotlin.konan.library.SdkFunctionSignature
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.jetbrains.kotlin.konan.target.isPredefined

/** Only simple Kotlin signatures can be expressed in a portable SDK contract for now. */
fun IrSimpleFunction.sdkFunctionSignature(): SdkFunctionSignature? {
    if (annotations.isEmpty()) return null
    val required = hasAnnotation(RuntimeNames.definedInSdk)
    val provider = getAnnotation(RuntimeNames.providesSdkFunction)
    if (!required && provider == null) return null

    require(parent is IrFile && !isSuspend && !isInline && typeParameters.isEmpty() &&
            parameters.all { it.kind == IrParameterKind.Regular && it.varargElementType == null }) {
        "SDK functions must be non-generic, non-suspending top-level functions without receivers, inline modifiers or varargs."
    }
    require(!required || isExternal) { "A function annotated with '@DefinedInSdk' must be external." }
    require(provider == null || !isExternal) { "A function annotated with '@ProvidesSdkFunction' must have a Kotlin implementation." }

    fun IrType.sdkType(): String {
        require(this is IrSimpleType && arguments.isEmpty()) { "SDK functions cannot use generic types." }
        val name = requireNotNull(classFqName) { "SDK functions must use named types." }
        return name.asString() + if (isNullable()) "?" else ""
    }

    val name = if (required) requireNotNull(fqNameWhenAvailable).asString()
    else requireNotNull(provider?.getConstArgument<String>("name")) { "Missing SDK function name." }
    return SdkFunctionSignature(name, parameters.map { it.type.sdkType() }, returnType.sdkType())
}

internal fun NativePhaseContext.checkSdkFunction(function: IrSimpleFunction, file: IrFile) {
    try {
        function.sdkFunctionSignature() ?: return
        require(!config.target.isPredefined) { "SDK functions require '-target custom_sdk' or '-Xcustom-sdk'." }
        require(config.target != NativeCustomSdk.portableTarget || function.isExternal) {
            "Compile SDK function implementations with '-Xcustom-sdk'."
        }
    } catch (e: IllegalArgumentException) {
        reportCompilationError(e.message ?: "Invalid SDK function.", file, function)
    }
}

fun IrModuleFragment.sdkFunctionManifest(): Map<String, String> {
    val signatures = mutableMapOf<String, MutableList<String>>()
    for (file in files) {
        for (function in file.declarations) {
            if (function !is IrSimpleFunction) continue
            val signature = function.sdkFunctionSignature() ?: continue
            val key = if (function.isExternal) KLIB_PROPERTY_SDK_REQUIREMENTS else KLIB_PROPERTY_SDK_PROVIDERS
            signatures.getOrPut(key) { mutableListOf() }.add(signature.toString())
        }
    }
    return signatures.mapValues { it.value.sorted().joinToString(" ") }
}
