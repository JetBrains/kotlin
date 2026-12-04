/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.cli.common.messages.OutputMessageUtil
import org.jetbrains.kotlin.cli.reportOutput
import org.jetbrains.kotlin.config.fileMappingTracker
import org.jetbrains.kotlin.config.reportOutputFiles
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.isInterface
import org.jetbrains.kotlin.kapt.KaptContextForStubGeneration
import org.jetbrains.kotlin.kapt.base.KaptFlag
import org.jetbrains.kotlin.kapt.stubs.KaptLineMappingCollector
import org.jetbrains.kotlin.kapt.stubs.getParametersInfo
import org.jetbrains.kotlin.kapt.util.CompilerConfigurationBackedKaptLogger
import org.jetbrains.org.objectweb.asm.tree.ClassNode

/**
 * Writes, in the stub task, the origin file ([ClsClassOrigin]) of every compiled class with an `IrClass` origin into the stubs
 * directory, and reports it to the incremental compilation with the class's source files, as the stubs and their `.kapt_metadata` are.
 * The facts are computed by the rules the model applied to the origins in memory before the split.
 */
internal class ClsOriginWriter(
    private val kaptContext: KaptContextForStubGeneration,
    private val logger: CompilerConfigurationBackedKaptLogger,
) {
    private val lineMappings = KaptLineMappingCollector(kaptContext)
    private val firInitializers = ClsFirInitializers(kaptContext)

    /** Returns the number of files written. */
    fun write(): Int {
        val dir = kaptContext.options.stubsOutputDir
        val configuration = kaptContext.configuration
        val outputs = kaptContext.classFileFactory.asList().associateBy { it.relativePath.removeSuffix(".class") }
        var count = 0
        for (node in kaptContext.compiledClasses) {
            val irClass = kaptContext.origins[node]?.declaration as? IrClass ?: continue
            // Without an output there is no classfile, so the processing would never read the origin.
            val output = outputs[node.name] ?: continue
            val file = ClsClassOrigin.fileOf(dir, node.name)
            // Reported before it is written, as the IC transaction stashes away a file that exists when it is registered.
            configuration.fileMappingTracker?.let { tracker ->
                if (output.generatedForCompilerPlugin) tracker.recordOutputFileGeneratedForPlugin(file)
                else tracker.recordSourceFilesToOutputFileMapping(output.sourceFiles, file)
            }
            if (configuration.reportOutputFiles) {
                logger.configuration.reportOutput(OutputMessageUtil.formatOutputMessage(output.sourceFiles, file))
            }
            originOf(node, irClass).write(file)
            count++
        }
        return count
    }

    private fun originOf(node: ClassNode, irClass: IrClass): ClsClassOrigin {
        registerPositions(node)
        val classPosition = lineMappings.getPosition(node)
        fun offsetOf(position: org.jetbrains.kotlin.kapt.base.stubs.KotlinPosition?): Int =
            if (classPosition != null && position != null && position.path == classPosition.path) position.pos else ClsClassOrigin.NO_OFFSET

        val nestedNodes = node.innerClasses.filter { it.outerName == node.name && it.name != node.name }
            .mapNotNull { inner -> kaptContext.compiledClassByName[inner.name] }
        nestedNodes.forEach { registerPositions(it) }
        val nestedOffsets = nestedNodes.associate { it.name to offsetOf(lineMappings.getPosition(it)) }
        val fieldOffsets = node.fields.associate { it.name to offsetOf(lineMappings.getPosition(node, it)) }
        val methodOffsets = node.methods.associate { (it.name + it.desc) to offsetOf(lineMappings.getPosition(node, it)) }
        // Members are only ordered against each other, so the file keeps the rank of each offset among the class's members: an edit that
        // only shifts declarations leaves the file unchanged, as it leaves the stub unchanged.
        val ranks = (nestedOffsets.values + fieldOffsets.values + methodOffsets.values).filter { it != ClsClassOrigin.NO_OFFSET }
            .distinct().sorted().withIndex().associate { it.value to it.index }
        fun rankOf(offset: Int?): Int = offset?.let { ranks[it] } ?: ClsClassOrigin.NO_OFFSET

        val fields = node.fields.associate { field ->
            val origin = kaptContext.origins[field]?.declaration
            field.name to ClsFieldOrigin(
                rankOf(fieldOffsets[field.name]),
                origin?.let { firInitializers.docComment(it) },
                firInitializers.stubConstant(field, origin),
            )
        }

        val methods = LinkedHashMap<String, ClsMethodOrigin>()
        for (method in node.methods) {
            val declaration = kaptContext.origins[method]?.declaration as? IrFunction ?: continue
            methods[method.name + method.desc] = ClsMethodOrigin(
                declaration is IrSimpleFunction && isJvmOverride(declaration),
                rankOf(methodOffsets[method.name + method.desc]),
                firInitializers.docComment(declaration),
                method.getParametersInfo(node, irClass.isInner, declaration).map { it.name },
            )
        }

        val parent = irClass.parent as? IrClass
        return ClsClassOrigin(
            isInner = irClass.isInner,
            parentKind = when {
                parent == null -> ClsClassOrigin.PARENT_NOT_A_CLASS
                parent.isInterface -> ClsClassOrigin.PARENT_INTERFACE
                else -> ClsClassOrigin.PARENT_CLASS
            },
            stripMetadata = kaptContext.options[KaptFlag.STRIP_METADATA],
            hasPosition = classPosition != null,
            kdoc = firInitializers.docComment(irClass),
            nestedOffsets = nestedOffsets.mapValues { rankOf(it.value) },
            fields = fields,
            methods = methods,
        )
    }

    private fun registerPositions(node: ClassNode) {
        lineMappings.registerClass(node)
        node.fields.forEach { lineMappings.registerField(node, it) }
        node.methods.forEach { lineMappings.registerMethod(node, it) }
    }

    private fun isJvmOverride(function: IrSimpleFunction): Boolean = when {
        function.overriddenSymbols.isEmpty() -> false
        function.annotations.none { it.type.classFqName?.asString() == "kotlin.jvm.JvmExposeBoxed" } -> true
        else -> function.overriddenSymbols.any { it.owner.name == function.name }
    }
}
