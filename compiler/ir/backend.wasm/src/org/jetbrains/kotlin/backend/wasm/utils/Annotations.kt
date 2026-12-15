/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.wasm.utils

import org.jetbrains.kotlin.backend.wasm.jsBuiltinsModulePrefix
import org.jetbrains.kotlin.ir.declarations.IrAnnotationContainer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.getConstArgument
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.reflectionPackageName
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.parentOrNull
import org.jetbrains.kotlin.name.tail
import org.jetbrains.kotlin.wasm.ir.JsBuiltinDescriptor
import org.jetbrains.kotlin.wasm.ir.WasmImportDescriptor
import org.jetbrains.kotlin.wasm.ir.WasmSymbol

private val excludedFromCodegenFqName = FqName("kotlin.wasm.internal.ExcludedFromCodegen")
private val wasmCoroutineModeFqName = FqName("kotlin.wasm.internal.WasmCoroutineMode")
private val wasmImportFqName: FqName = FqName("kotlin.wasm.WasmImport")
private val wasmOpFqName = FqName("kotlin.wasm.internal.WasmOp")
private val wasmNoOpCastFqName = FqName("kotlin.wasm.internal.WasmNoOpCast")
private val wasmAutoboxedFqName = FqName("kotlin.wasm.internal.WasmAutoboxed")
private val wasmPrimitiveConstructorFqName = FqName("kotlin.wasm.internal.WasmPrimitiveConstructor")
private val wasmArrayOfFqName = FqName("kotlin.wasm.internal.WasmArrayOf")
private val jsFunFqName = FqName("kotlin.JsFun")
private val jsPrimitiveFqName = FqName("kotlin.wasm.internal.JsPrimitive")
private val wasmExportFqName = FqName("kotlin.wasm.WasmExport")
private val jsBuiltinFqName = FqName("kotlin.wasm.internal.JsBuiltin")

fun IrAnnotationContainer.hasExcludedFromCodegenAnnotation(): Boolean =
    hasAnnotation(excludedFromCodegenFqName)

/**
 * Everything that precedes the simple name of this class in its fully qualified name: the package name,
 * followed by the names of the outer classes, if any.
 *
 * Respects `@ReflectionPackageName` on the containing file, so that test infrastructure renaming packages
 * for the sake of grouping several tests into one compilation does not affect the reflective information.
 */
fun IrClass.getReflectionQualifier(fqName: FqName): String {
    val qualifier = fqName.parentOrNull() ?: FqName.ROOT
    val reflectionPackageName = (getPackageFragment() as? IrFile)?.reflectionPackageName ?: return qualifier.asString()
    // Keep the outer class names, replace only the package part.
    return qualifier.tail(getPackageFragment().packageFqName)
        .pathSegments()
        .fold(FqName(reflectionPackageName), FqName::child)
        .asString()
}

fun IrAnnotationContainer.getWasmCoroutineMode(): Boolean? =
    getAnnotation(wasmCoroutineModeFqName)?.getConstArgument("isStackSwitchingMode")

fun IrFunction.getWasmImportDescriptor(): WasmImportDescriptor? {
    val annotation = getAnnotation(wasmImportFqName)
        ?: return null

    val moduleName = annotation.getConstArgument<String>("module")!!
    val declarationName = annotation.getConstArgument<String>("name")
    return WasmImportDescriptor(
        moduleName,
        WasmSymbol(declarationName ?: this.name.asString())
    )
}

fun IrFunction.getJsBuiltinDescriptor(): JsBuiltinDescriptor? {
    val annotation = getAnnotation(jsBuiltinFqName)
        ?: return null

    val moduleName = annotation.getConstArgument<String>("module")!!
    val declarationName = annotation.getConstArgument<String>("name")
    val polyfillImpl = annotation.getConstArgument<String>("polyfill")!!
    return JsBuiltinDescriptor(
        "$jsBuiltinsModulePrefix$moduleName",
        declarationName ?: this.name.asString(),
        polyfillImpl
    )
}

fun IrAnnotationContainer.getWasmOpAnnotation(): String? =
    getAnnotation(wasmOpFqName)?.getConstArgument("name")

fun IrAnnotationContainer.hasWasmNoOpCastAnnotation(): Boolean =
    hasAnnotation(wasmNoOpCastFqName)

fun IrAnnotationContainer.hasWasmAutoboxedAnnotation(): Boolean =
    hasAnnotation(wasmAutoboxedFqName)

fun IrAnnotationContainer.hasWasmPrimitiveConstructorAnnotation(): Boolean =
    hasAnnotation(wasmPrimitiveConstructorFqName)

class WasmArrayInfo(val klass: IrClass, val isNullable: Boolean, val isMutable: Boolean) {
    val type = klass.defaultType.let { if (isNullable) it.makeNullable() else it }
}

fun IrAnnotationContainer.getWasmArrayAnnotation(): WasmArrayInfo? =
    getAnnotation(wasmArrayOfFqName)?.let {
        WasmArrayInfo(
            (it.argumentMapping[Name.identifier("type")] as IrClassReference).symbol.owner as IrClass,
            it.getConstArgument<Boolean>("isNullable")!!,
            it.getConstArgument<Boolean>("isMutable") ?: true,
        )
    }

fun IrAnnotationContainer.getJsFunAnnotation(): String? =
    getAnnotation(jsFunFqName)?.getConstArgument("code")

/**
 * The type of WasmFunctionImport we have. These are not emitted with any body.
 */
sealed interface WasmFunctionImport {
    /** `@WasmImport` */
    class WasmImport(val descriptor: WasmImportDescriptor) : WasmFunctionImport

    /** `@JsBuiltin` */
    class JsBuiltin(val descriptor: JsBuiltinDescriptor) : WasmFunctionImport

    /** `@JsFun` */
    class JsFun(val code: String) : WasmFunctionImport
}

fun IrFunction.getWasmFunctionImport(): WasmFunctionImport? =
    getWasmImportDescriptor()?.let(WasmFunctionImport::WasmImport)
        ?: getJsBuiltinDescriptor()?.let(WasmFunctionImport::JsBuiltin)
        ?: getJsFunAnnotation()?.let(WasmFunctionImport::JsFun)

fun IrFunction.isImportedIntoWasm(): Boolean =
    getWasmFunctionImport() != null

fun IrAnnotationContainer.getJsPrimitiveType(): String? =
    getAnnotation(jsPrimitiveFqName)?.getConstArgument("type")
