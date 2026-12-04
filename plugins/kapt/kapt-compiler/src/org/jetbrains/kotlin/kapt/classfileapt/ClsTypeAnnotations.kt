/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.org.objectweb.asm.TypePath
import org.jetbrains.org.objectweb.asm.tree.TypeAnnotationNode
import javax.lang.model.type.TypeMirror

/**
 * Type annotations (`TYPE_USE`), javac's type metadata: those of a classfile (`RuntimeVisibleTypeAnnotations` and the invisible ones),
 * which the stub converter writes into the stub's types.
 */
internal object ClsTypeAnnotations {
    /**
     * [type] with the type annotations of [nodes] whose target is [typeRef] (`TypeReference.getValue`), each at its type path, on a
     * declaration of [owner]. javac shows a classfile's only from 22 on (`ClassReader.TypeAnnotationSymbolVisitor`); a stub's always.
     */
    fun apply(env: ClsEnv, type: TypeMirror, nodes: List<TypeAnnotationNode>, typeRef: Int, owner: ClsTypeElement): TypeMirror {
        if (!owner.isSource && ClsEnv.JAVAC_VERSION < 22) return type
        var result = type
        for (node in nodes) {
            if (node.typeRef != typeRef) continue
            val mirror = env.typeAnnotationMirror(node, owner) ?: continue
            result = at(result, node.typePath, 0, mirror)
        }
        return result
    }

    /** [type] with [annotation] on its part at [path] from [step] on (JVMS 4.7.20.2). */
    private fun at(type: TypeMirror, path: TypePath?, step: Int, annotation: ClsAnnotationMirror): TypeMirror {
        val t = type as? ClsTypeMirror ?: return type
        if (path == null || step >= path.length) return t.annotated(listOf(annotation))
        return when (path.getStep(step)) {
            TypePath.ARRAY_ELEMENT -> if (t !is ClsArrayType) t else {
                ClsArrayType(at(t.componentType, path, step + 1, annotation)).annotated(t.typeAnnotations)
            }
            TypePath.WILDCARD_BOUND -> if (t !is ClsWildcardType) t else ClsWildcardType(
                t.extendsBound?.let { at(it, path, step + 1, annotation) }, t.superBound?.let { at(it, path, step + 1, annotation) },
            ).annotated(t.typeAnnotations)
            TypePath.TYPE_ARGUMENT -> {
                val index = path.getStepArgument(step)
                fun arguments(arguments: List<TypeMirror>) =
                    arguments.mapIndexed { i, argument -> if (i == index) at(argument, path, step + 1, annotation) else argument }
                when (t) {
                    is ClsDeclaredType -> ClsDeclaredType(t.element, arguments(t.typeArguments), t.enclosingType)
                        .annotated(t.typeAnnotations)
                    else -> t
                }
            }
            else -> {
                // Each step deeper in a nested type goes from an enclosing type to the one nested in it.
                var inner = step
                while (inner < path.length && path.getStep(inner) == TypePath.INNER_TYPE) inner++
                val chain = generateSequence(t as? ClsDeclaredType) { it.enclosingType as? ClsDeclaredType }.toList().asReversed()
                if (chain.isEmpty()) return t
                val target = minOf(inner - step, chain.lastIndex)
                var result = at(chain[target], path, inner, annotation)
                for (level in chain.subList(target + 1, chain.size)) {
                    result = ClsDeclaredType(level.element, level.typeArguments, result).annotated(level.typeAnnotations)
                }
                result
            }
        }
    }
}
