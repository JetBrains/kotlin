/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.tree.AnnotationNode
import org.jetbrains.org.objectweb.asm.tree.FieldNode
import java.lang.annotation.IncompleteAnnotationException
import java.lang.annotation.Repeatable
import java.lang.reflect.Proxy
import javax.lang.model.element.*
import javax.lang.model.type.MirroredTypeException
import javax.lang.model.type.MirroredTypesException
import javax.lang.model.type.TypeMirror
import java.lang.reflect.Array as ReflectArray

internal class KaptAnnotationMirror(private val model: ClassfileModel, private val node: AnnotationNode) : AnnotationMirror {
    private val type: KaptDeclaredType by lazy { model.classType(Type.getType(node.desc).internalName) }

    /** Values whose element is not found, e.g. in a missing annotation class, are dropped. */
    private val values: Map<ExecutableElement, AnnotationValue> by lazy {
        val methods = type.asElement().methods
        buildMap {
            for ([name, value] in node.values.orEmpty().chunked(2)) {
                val method = methods.find { it.simpleName.contentEquals(name as String) && it.parameters.isEmpty() } ?: continue
                put(method, KaptAnnotationValue(model, value))
            }
        }
    }

    val binaryName: String get() = type.asElement().binaryName

    override fun getAnnotationType(): KaptDeclaredType = type
    override fun getElementValues(): Map<ExecutableElement, AnnotationValue> = values

    override fun toString() = buildString {
        append('@').append(type)
        if (values.isNotEmpty()) values.entries.joinTo(this, ", ", "(", ")") { "${it.key.simpleName}=${it.value}" }
    }
}

internal class KaptAnnotationValue(private val model: ClassfileModel, private val raw: Any) : AnnotationValue {
    // ASM keeps primitives (boxed) and strings as they are, a class as a Type, an enum constant as its descriptor and name in a
    // String[2], a nested annotation as an AnnotationNode and an array as a List.
    private val resolved: Any by lazy {
        when (raw) {
            is Type -> model.type(raw.descriptor, scope = null)
            is Array<*> -> enumConstant(raw[0] as String, raw[1] as String)
            is AnnotationNode -> KaptAnnotationMirror(model, raw)
            is List<*> -> raw.map { KaptAnnotationValue(model, it!!) }
            else -> raw
        }
    }

    /** A placeholder if the class or the constant is missing. */
    private fun enumConstant(descriptor: String, name: String): VariableElement {
        val element = model.classType(Type.getType(descriptor).internalName).asElement()
        return element.fields.find { it.simpleName.contentEquals(name) }
            ?: KaptFieldElement(
                model, element,
                FieldNode(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL or Opcodes.ACC_ENUM, name, descriptor, null, null),
            )
    }

    override fun getValue(): Any = resolved

    @Suppress("UNCHECKED_CAST")
    override fun <R, P> accept(v: AnnotationValueVisitor<R, P>, p: P): R = when (val x = resolved) {
        is Boolean -> v.visitBoolean(x, p)
        is Byte -> v.visitByte(x, p)
        is Char -> v.visitChar(x, p)
        is Short -> v.visitShort(x, p)
        is Int -> v.visitInt(x, p)
        is Long -> v.visitLong(x, p)
        is Float -> v.visitFloat(x, p)
        is Double -> v.visitDouble(x, p)
        is String -> v.visitString(x, p)
        is TypeMirror -> v.visitType(x, p)
        is VariableElement -> v.visitEnumConstant(x, p)
        is AnnotationMirror -> v.visitAnnotation(x, p)
        is List<*> -> v.visitArray(x as List<AnnotationValue>, p)
        else -> v.visitUnknown(this, p)
    }

    override fun toString(): String = when (val x = resolved) {
        is TypeMirror -> "$x.class"
        is VariableElement -> "${x.enclosingElement}.${x.simpleName}"
        is List<*> -> x.joinToString(", ", "{", "}")
        is AnnotationMirror -> x.toString()
        else -> constantExpression(x)
    }
}

/** Java source text of a primitive or string constant. */
internal fun constantExpression(value: Any): String = when (value) {
    is String -> quote(value, '"')
    is Char -> quote(value.toString(), '\'')
    is Boolean, is Int -> value.toString()
    is Long -> "${value}L"
    is Byte -> "(byte)$value"
    is Short -> "(short)$value"
    is Float -> when {
        value.isNaN() -> "0.0f/0.0f"
        value.isInfinite() -> if (value > 0) "1.0f/0.0f" else "-1.0f/0.0f"
        else -> "${value}f"
    }
    is Double -> when {
        value.isNaN() -> "0.0/0.0"
        value.isInfinite() -> if (value > 0) "1.0/0.0" else "-1.0/0.0"
        else -> value.toString()
    }
    else -> throw IllegalArgumentException("Not a primitive or string constant: $value")
}

private fun quote(s: String, quote: Char) = buildString {
    append(quote)
    for (c in s) {
        when (c) {
            '\b' -> append("\\b")
            '\t' -> append("\\t")
            '\n' -> append("\\n")
            '\u000c' -> append("\\f")
            '\r' -> append("\\r")
            '\\' -> append("\\\\")
            quote -> append('\\').append(c)
            else -> if (c !in ' '..'~') append("\\u%04x".format(c.code)) else append(c)
        }
    }
    append(quote)
}

/** Annotations of [annotationClass] on [element] itself: applied individually or inside its repeatable container. */
@Suppress("UNCHECKED_CAST")
internal fun <A : Annotation> ClassfileModel.findAnnotations(element: KaptElement, annotationClass: Class<A>): List<A> {
    val container = annotationClass.getAnnotation(Repeatable::class.java)?.value?.java as Class<Annotation>?
    return element.annotationMirrors.flatMap { mirror ->
        when {
            mirror.binaryName == annotationClass.name -> listOf(proxy(mirror, annotationClass))
            container != null && mirror.binaryName == container.name ->
                (container.getMethod("value").invoke(proxy(mirror, container)) as Array<A>).asList()
            else -> emptyList()
        }
    }
}

/**
 * An instance of [annotationClass] backed by [mirror], for `getAnnotation`. Members of type `Class` throw
 * [MirroredTypeException] or [MirroredTypesException], as the class may not be loadable.
 */
@Suppress("UNCHECKED_CAST")
internal fun <A : Annotation> ClassfileModel.proxy(mirror: KaptAnnotationMirror, annotationClass: Class<A>): A {
    val values = elements.getElementValuesWithDefaults(mirror).entries.associate { it.key.simpleName.toString() to it.value }
    return Proxy.newProxyInstance(annotationClass.classLoader, arrayOf(annotationClass)) { proxy, method, args ->
        when (method.name) {
            "annotationType" -> annotationClass
            "toString" -> mirror.toString()
            "hashCode" -> System.identityHashCode(proxy)
            "equals" -> proxy === args!![0]
            else -> values[method.name]?.let { javaValue(it.value, method.returnType) }
                ?: method.defaultValue
                ?: throw IncompleteAnnotationException(annotationClass, method.name)
        }
    } as A
}

@Suppress("UNCHECKED_CAST")
private fun ClassfileModel.javaValue(value: Any, type: Class<*>): Any = when (value) {
    is TypeMirror -> throw MirroredTypeException(value)
    is VariableElement -> type.enumConstants.first { (it as Enum<*>).name.contentEquals(value.simpleName) }
    is KaptAnnotationMirror -> proxy(value, type as Class<Annotation>)
    is List<*> -> {
        val values = value.map { (it as AnnotationValue).value }
        if (type.componentType == Class::class.java) throw MirroredTypesException(values as List<TypeMirror>)
        val array = ReflectArray.newInstance(type.componentType, values.size)
        for ([i, v] in values.withIndex()) {
            ReflectArray.set(array, i, javaValue(v, type.componentType))
        }
        array
    }
    else -> value
}
