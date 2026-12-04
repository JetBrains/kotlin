/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

/** A JVM type signature or descriptor (JVMS 4.7.9.1), parsed. */
internal sealed class Sig {
    class Primitive(val descriptor: Char) : Sig()
    class Array(val component: Sig) : Sig()
    class TypeVar(val name: String) : Sig()

    /** `Lpkg/Outer<TT;>.Inner<TU;>;`: one segment per class, each with the internal name of that class. */
    class ClassRef(val segments: List<Segment>) : Sig()

    class Segment(val internalName: String, val arguments: List<Argument>)
}

internal sealed class Argument {
    object Star : Argument()
    class Wildcard(val isExtends: Boolean, val bound: Sig) : Argument()
    class Exact(val type: Sig) : Argument()
}

internal class SigTypeParameter(val name: String, val bounds: List<Sig>)

internal class ClassSignature(val typeParameters: List<SigTypeParameter>, val superclass: Sig?, val interfaces: List<Sig>)

internal class MethodSignature(
    val typeParameters: List<SigTypeParameter>,
    val parameters: List<Sig>,
    val returnType: Sig,
    val exceptions: List<Sig>,
)

internal class SignatureReader(private val text: String) {
    private var pos = 0

    private fun peek(): Char = text[pos]
    private fun next(): Char = text[pos++]
    private fun expect(c: Char) {
        check(next() == c) { "Expected '$c' at ${pos - 1} in $text" }
    }

    fun classSignature(): ClassSignature {
        val typeParameters = typeParameters()
        val superclass = type()
        val interfaces = ArrayList<Sig>()
        while (pos < text.length) interfaces += type()
        return ClassSignature(typeParameters, superclass, interfaces)
    }

    fun methodSignature(): MethodSignature {
        val typeParameters = typeParameters()
        expect('(')
        val parameters = ArrayList<Sig>()
        while (peek() != ')') parameters += type()
        expect(')')
        val returnType = type()
        val exceptions = ArrayList<Sig>()
        while (pos < text.length) {
            expect('^')
            exceptions += type()
        }
        return MethodSignature(typeParameters, parameters, returnType, exceptions)
    }

    private fun typeParameters(): List<SigTypeParameter> {
        if (pos >= text.length || peek() != '<') return emptyList()
        next()
        val result = ArrayList<SigTypeParameter>()
        while (peek() != '>') {
            val name = text.substring(pos, text.indexOf(':', pos))
            pos += name.length
            val bounds = ArrayList<Sig>()
            expect(':')
            // The class bound may be empty: `T::Ljava/lang/Comparable;`.
            if (peek() != ':') bounds += type()
            while (peek() == ':') {
                next()
                bounds += type()
            }
            result += SigTypeParameter(name, bounds)
        }
        next()
        return result
    }

    fun type(): Sig = when (val c = next()) {
        'L' -> classRef()
        'T' -> {
            val end = text.indexOf(';', pos)
            Sig.TypeVar(text.substring(pos, end)).also { pos = end + 1 }
        }
        '[' -> Sig.Array(type())
        else -> Sig.Primitive(c)
    }

    private fun classRef(): Sig.ClassRef {
        val segments = ArrayList<Sig.Segment>()
        var internalName = ""
        while (true) {
            val start = pos
            while (peek() != '<' && peek() != ';' && peek() != '.') pos++
            val name = text.substring(start, pos)
            internalName = if (segments.isEmpty()) name else internalName + "$" + name
            val arguments = if (peek() == '<') typeArguments() else emptyList()
            segments += Sig.Segment(internalName, arguments)
            if (next() == ';') break
        }
        return Sig.ClassRef(segments)
    }

    private fun typeArguments(): List<Argument> {
        expect('<')
        val result = ArrayList<Argument>()
        while (peek() != '>') {
            result += when (peek()) {
                '*' -> Argument.Star.also { next() }
                '+' -> { next(); Argument.Wildcard(true, type()) }
                '-' -> { next(); Argument.Wildcard(false, type()) }
                else -> Argument.Exact(type())
            }
        }
        next()
        return result
    }

    companion object {
        fun descriptorType(descriptor: String): Sig = SignatureReader(descriptor).type()
    }
}
