/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import javax.lang.model.element.*
import javax.lang.model.type.DeclaredType
import javax.lang.model.type.MirroredTypeException
import javax.lang.model.type.MirroredTypesException
import javax.lang.model.type.TypeMirror

/**
 * An annotation. [droppedValues] are the stub's arguments javac drops, for an element whose type it does not find
 * (`Annotate.attributeAnnotationValues`); KAPT's incremental cache still records their constants, from the stub's tree.
 */
internal class ClsAnnotationMirror(
    private val type: TypeMirror,
    private val values: Map<ClsExecutableElement, ClsAnnotationValue>,
    val droppedValues: List<ClsAnnotationValue>,
) : AnnotationMirror {
    override fun getAnnotationType(): DeclaredType = type as DeclaredType
    override fun getElementValues(): Map<out ExecutableElement, AnnotationValue> = values

    /** The values with the defaults of the annotation type, in the order of its methods. */
    fun valuesWithDefaults(): Map<ExecutableElement, AnnotationValue> {
        val result = LinkedHashMap<ExecutableElement, AnnotationValue>()
        val element = (type as? ClsDeclaredType)?.element ?: return LinkedHashMap(values)
        for (member in element.members) {
            if (member !is ClsExecutableElement || member.kind != ElementKind.METHOD) continue
            val value = values[member] ?: member.defaultValue ?: continue
            result[member] = value
        }
        return result
    }

    /** javac's `Attribute.Compound.toString`. */
    override fun toString(): String = buildString {
        append('@').append(type.toString())
        if (values.isNotEmpty()) values.entries.joinTo(this, ", ", "(", ")") { [method, value] ->
            if (values.size > 1 || !method.simpleName.contentEquals("value")) "${method.simpleName}=$value" else value.toString()
        }
    }
}

/**
 * javac's `Attribute.Error`, the value of an annotation argument it cannot attribute, such as `Attribute.UnresolvedClass` for a class
 * literal of a class it does not find: shown as the string `<error>`. [constants] are the names the argument selects as
 * `ConstantTreeVisitor` records them from the stub, by owner: `Imported.class` gives `Imported` and `class`.
 */
internal class ClsErrorValue(val constants: List<Pair<String, String>>) {
    override fun toString(): String = "<error>"
}

internal class ClsAnnotationValue(private val value: Any) : AnnotationValue {
    override fun getValue(): Any = when (value) {
        is ClsErrorValue -> value.toString()
        is List<*> -> ClsList(value)
        else -> value
    }

    val errorValue: ClsErrorValue? get() = value as? ClsErrorValue

    @Suppress("UNCHECKED_CAST")
    override fun <R, P> accept(v: AnnotationValueVisitor<R, P>, p: P): R = when (value) {
        is ClsErrorValue -> v.visitString(value.toString(), p)
        is Boolean -> v.visitBoolean(value, p)
        is Byte -> v.visitByte(value, p)
        is Char -> v.visitChar(value, p)
        is Short -> v.visitShort(value, p)
        is Int -> v.visitInt(value, p)
        is Long -> v.visitLong(value, p)
        is Float -> v.visitFloat(value, p)
        is Double -> v.visitDouble(value, p)
        is String -> v.visitString(value, p)
        is TypeMirror -> v.visitType(value, p)
        is VariableElement -> v.visitEnumConstant(value, p)
        is AnnotationMirror -> v.visitAnnotation(value, p)
        is List<*> -> v.visitArray(ClsList(value as List<AnnotationValue>), p)
        else -> v.visitUnknown(this, p)
    }

    /** javac's `Attribute.toString` and `Constants.format`. */
    override fun toString(): String = when (value) {
        is String -> quote(value, '"')
        is Char -> quote(value.toString(), '\'')
        is Long -> "${value}L"
        is Float -> when {
            value.isNaN() -> "0.0f/0.0f"
            value == Float.POSITIVE_INFINITY -> "1.0f/0.0f"
            value == Float.NEGATIVE_INFINITY -> "-1.0f/0.0f"
            else -> "${value}f"
        }
        is Double -> when {
            value.isNaN() -> "0.0/0.0"
            value == Double.POSITIVE_INFINITY -> "1.0/0.0"
            value == Double.NEGATIVE_INFINITY -> "-1.0/0.0"
            else -> value.toString()
        }
        is Byte -> "(byte)0x" + String.format("%02x", value)
        is Short -> "(short)$value"
        is TypeMirror -> "$value.class"
        // javac's `Attribute.Enum.toString`: the constant's simple name from 14 on, qualified by its enum before.
        is VariableElement ->
            if (ClsEnv.JAVAC_VERSION >= 14) value.simpleName.toString() else "${value.enclosingElement}.${value.simpleName}"
        is List<*> -> value.joinToString(", ", "{", "}")
        else -> value.toString()
    }

    private fun quote(s: String, quote: Char): String = buildString {
        append(quote)
        for (c in s) {
            when (c) {
                '\b' -> append("\\b")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\u000c' -> append("\\f")
                '\r' -> append("\\r")
                '\'' -> append("\\'")
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                else -> if (c.code < 0x20 || c.code in 0x7f..0xff || c.code > 0xff) append(String.format("\\u%04x", c.code)) else append(c)
            }
        }
        append(quote)
    }
}

/** An annotation instance over a mirror, as javac's `AnnotationProxyMaker` makes it. */
@Suppress("UNCHECKED_CAST")
internal fun <A : Annotation> createAnnotationProxy(mirror: ClsAnnotationMirror, annotationClass: Class<A>): A {
    val values = mirror.valuesWithDefaults().entries.associate { [method, value] -> method.simpleName.toString() to value }
    val handler = InvocationHandler { proxy, method, args ->
        when (method.name) {
            "annotationType" -> if (method.parameterCount == 0) return@InvocationHandler annotationClass
            "toString" -> if (method.parameterCount == 0) return@InvocationHandler mirror.toString()
            "hashCode" -> if (method.parameterCount == 0) return@InvocationHandler System.identityHashCode(proxy)
            "equals" -> if (method.parameterCount == 1) return@InvocationHandler proxy === args[0]
        }
        val value = values[method.name] ?: throw IncompleteAnnotationException(annotationClass, method.name)
        convert(value.value, method.returnType)
    }
    return Proxy.newProxyInstance(annotationClass.classLoader, arrayOf(annotationClass), handler) as A
}

private class IncompleteAnnotationException(type: Class<*>, name: String) :
    RuntimeException("${type.name} is missing a value for $name")

@Suppress("UNCHECKED_CAST")
private fun convert(value: Any, type: Class<*>): Any? {
    if (type.isArray) {
        val list = value as? List<*> ?: listOf(ClsAnnotationValue(value))
        val component = type.componentType
        if (component == Class::class.java) {
            throw MirroredTypesException(list.map { (it as AnnotationValue).value as TypeMirror })
        }
        val array = java.lang.reflect.Array.newInstance(component, list.size)
        list.forEachIndexed { index, element ->
            java.lang.reflect.Array.set(array, index, convert((element as AnnotationValue).value, component))
        }
        return array
    }
    return when {
        type == Class::class.java -> throw MirroredTypeException(value as TypeMirror)
        type.isEnum -> {
            val name = (value as VariableElement).simpleName.toString()
            java.lang.Enum.valueOf(type as Class<out Enum<*>>, name)
        }
        type.isAnnotation -> {
            createAnnotationProxy(value as ClsAnnotationMirror, type as Class<Annotation>)
        }
        else -> value
    }
}

