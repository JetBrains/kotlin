/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.plugin.sandbox.ir

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.fir.java.BinaryClassSourceElement
import org.jetbrains.kotlin.fir.java.VirtualFileBasedSourceElement
import org.jetbrains.kotlin.fir.lazy.Fir2IrLazyClass
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.UNDEFINED_OFFSET
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.util.fqNameForIrSerialization
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.load.kotlin.ClassFileHandleKotlinClass
import org.jetbrains.kotlin.load.kotlin.KotlinJvmBinarySourceElement
import org.jetbrains.kotlin.load.kotlin.VirtualFileKotlinClass
import org.jetbrains.kotlin.serialization.deserialization.descriptors.DeserializedContainerSource

@OptIn(UnsafeDuringIrConstructionAPI::class)
class SourceElementChecker(val context: IrPluginContext) : IrVisitorVoid() {
    override fun visitElement(element: IrElement) {
        element.acceptChildrenVoid(this)
    }

    override fun visitFunction(declaration: IrFunction) {
        val type = declaration.returnType as? IrSimpleType ?: return
        val klass = type.classifier.owner as? IrClass ?: return
        if (klass.startOffset != UNDEFINED_OFFSET) {
            return
        }
        if (klass.origin is IrDeclarationOrigin.GeneratedByPlugin || klass.origin is IrDeclarationOrigin.SharedByPlugins) {
            return
        }
        // kotlinx.serialization generates elements with its own SERIALIZATION_PLUGIN_ORIGIN
        // which is marked as synthetic, so we ignore synthetic elements here.
        if (klass.origin.isSynthetic) {
            return
        }
        if (klass is Fir2IrLazyClass && klass.fir.origin.isBuiltIns) {
            return
        }
        when (val sourceElement = klass.source) {
            is KotlinJvmBinarySourceElement -> {
                val binaryClass = sourceElement.binaryClass
                if (binaryClass !is VirtualFileKotlinClass && binaryClass !is ClassFileHandleKotlinClass) {
                    throw AssertionError("No class file found: ${binaryClass.classId}")
                }
            }
            is VirtualFileBasedSourceElement -> {
                if (!sourceElement.virtualFile.exists()) {
                    throw AssertionError("Source file does not exist: ${sourceElement.virtualFile}")
                }
            }
            is BinaryClassSourceElement -> {
                if (sourceElement.classFile.extension != "class" && sourceElement.classFile.extension != "sig") {
                    throw AssertionError("Not a class file: ${sourceElement.classFile.pathForDiagnostics}")
                }
            }
            is DeserializedContainerSource -> {
                // Klib element is possible here in JS test
                return
            }
            SourceElement.NO_SOURCE -> {
                throw AssertionError("No source found: ${klass.fqNameForIrSerialization}")
            }
            else -> {
                throw AssertionError("Unknown source element: ${sourceElement.javaClass}")
            }
        }
    }
}
