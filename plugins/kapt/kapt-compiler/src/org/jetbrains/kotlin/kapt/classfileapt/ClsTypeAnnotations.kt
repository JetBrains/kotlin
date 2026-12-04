/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.org.objectweb.asm.TypePath
import org.jetbrains.org.objectweb.asm.tree.TypeAnnotationNode
import javax.lang.model.element.ElementKind
import javax.lang.model.type.TypeKind
import javax.lang.model.type.TypeMirror

/**
 * Type annotations (`TYPE_USE`), javac's type metadata: those of a classfile (`RuntimeVisibleTypeAnnotations` and the invisible ones),
 * which the stub converter writes into the stub's types, and those written in a type's text ([ClsCorrectedTypeResolver]).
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
                    is ClsErrorType -> ClsErrorType(t.name, t.asElement() as? ClsTypeElement, arguments(t.typeArguments), t.written)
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

    /**
     * The type annotation [text] (`@a.B`, `@B(1)`, `@B(x = "s", y = {C.class})`) in a type of a declaration of [owner]; null where javac
     * shows none, for a class that is not an annotation class or, before javac 18, one it does not find.
     */
    fun parse(env: ClsEnv, text: String, owner: ClsTypeElement): ClsAnnotationMirror? {
        val name = text.removePrefix("@").substringBefore('(').trim()
        val type = env.correctedTypes.annotationType(name, owner, isClass = false)
        if (type is ClsErrorType) return if (ClsEnv.JAVAC_VERSION >= 18) ClsAnnotationMirror(type, emptyMap(), emptyList()) else null
        val element = (type as? ClsDeclaredType)?.element?.takeIf { it.kind == ElementKind.ANNOTATION_TYPE } ?: return null
        val arguments = if ('(' in text) text.substringAfter('(').substringBeforeLast(')').trim() else ""
        val values = LinkedHashMap<ClsExecutableElement, ClsAnnotationValue>()
        for (argument in split(arguments)) {
            val [elementName, value] = Regex("""^([A-Za-z_$][\w$]*)\s*=(?!=)\s*(.*)$""", RegexOption.DOT_MATCHES_ALL).find(argument)
                ?.destructured?.let { it.component1() to it.component2() } ?: ("value" to argument)
            val method = element.members.filterIsInstance<ClsExecutableElement>().firstOrNull { it.simpleName.contentEquals(elementName) }
                ?: continue
            value(env, value.trim(), method.returnType, owner)?.let { values[method] = it }
        }
        return ClsAnnotationMirror(type, values, emptyList())
    }

    /**
     * The annotation value [text] of type [expected]: a literal, a class literal, an enum constant, a constant, an annotation, an array.
     */
    private fun value(env: ClsEnv, text: String, expected: TypeMirror, owner: ClsTypeElement): ClsAnnotationValue? {
        if (expected is ClsArrayType) {
            val elements = if (text.startsWith("{")) split(text.removePrefix("{").removeSuffix("}")) else listOf(text)
            return ClsAnnotationValue(elements.mapNotNull { value(env, it.trim(), expected.componentType, owner) })
        }
        return when {
            text.startsWith("\"") -> ClsAnnotationValue(unescape(text.substring(1, text.length - 1)))
            text.startsWith("'") -> unescape(text.substring(1, text.length - 1)).singleOrNull()?.let { constant(it, expected) }
            text == "true" || text == "false" -> ClsAnnotationValue(text == "true")
            text.startsWith("@") -> parse(env, text, owner)?.let { ClsAnnotationValue(it) }
            text.endsWith(".class") -> env.correctedTypes.classLiteral(text.removeSuffix(".class").trim(), owner, isClass = false)
            text.firstOrNull()?.let { it.isDigit() || it == '-' || it == '.' } == true -> number(text)?.let { constant(it, expected) }
            else -> {
                // `E.NAME` or `NAME` of an enum, or a constant `C.NAME`.
                val name = text.substringAfterLast('.')
                val qualifier = text.substringBeforeLast('.', "")
                val enum = (expected as? ClsDeclaredType)?.element?.takeIf { it.kind == ElementKind.ENUM }
                if (enum != null) {
                    enum.members.firstOrNull { it.kind == ElementKind.ENUM_CONSTANT && it.simpleName.contentEquals(name) }
                        ?.let { ClsAnnotationValue(it) }
                } else {
                    val holder = (env.correctedTypes.annotationType(qualifier.ifEmpty { owner.qualifiedName.toString() }, owner, false)
                            as? ClsDeclaredType)?.element
                    val field = holder?.members?.filterIsInstance<ClsVariableElement>()?.firstOrNull { it.simpleName.contentEquals(name) }
                    field?.constantValue?.let { constant(it, expected) }
                }
            }
        }
    }

    private fun constant(value: Any, expected: TypeMirror): ClsAnnotationValue? {
        if (!expected.kind.isPrimitive) {
            return if (expected.kind == TypeKind.DECLARED && value is String) ClsAnnotationValue(value) else null
        }
        val descriptor = ClsPrimitive.valueOf(expected.kind.name).desc
        return ClsEnv.coerceConstant(value, descriptor)?.let { ClsAnnotationValue(it) }
    }

    private fun number(text: String): Any? {
        val body = text.replace("_", "")
        return when {
            body.endsWith("L", ignoreCase = true) -> java.lang.Long.decode(body.dropLast(1))
            body.endsWith("F", ignoreCase = true) -> body.dropLast(1).toFloatOrNull()
            body.endsWith("D", ignoreCase = true) -> body.dropLast(1).toDoubleOrNull()
            '.' in body || 'e' in body || 'E' in body -> body.toDoubleOrNull()
            else -> runCatching { Integer.decode(body) }.getOrNull()
        }
    }

    private fun unescape(text: String): String = buildString {
        var i = 0
        while (i < text.length) {
            val c = text[i++]
            if (c != '\\' || i >= text.length) {
                append(c)
                continue
            }
            when (val e = text[i++]) {
                'n' -> append('\n')
                't' -> append('\t')
                'r' -> append('\r')
                'b' -> append('\b')
                'f' -> append('\u000c')
                '0' -> append('\u0000')
                'u' -> {
                    append(text.substring(i, i + 4).toInt(16).toChar())
                    i += 4
                }
                else -> append(e)
            }
        }
    }

    /** [text] split at its top-level commas. */
    private fun split(text: String): List<String> {
        val result = ArrayList<String>()
        var depth = 0
        var start = 0
        var quote: Char? = null
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quote != null -> if (c == '\\') i++ else if (c == quote) quote = null
                c == '"' || c == '\'' -> quote = c
                c == '(' || c == '{' || c == '<' -> depth++
                c == ')' || c == '}' || c == '>' -> depth--
                c == ',' && depth == 0 -> {
                    result += text.substring(start, i).trim()
                    start = i + 1
                }
            }
            i++
        }
        if (text.isNotBlank()) result += text.substring(start).trim()
        return result
    }
}
