/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import javax.lang.model.element.AnnotationMirror
import javax.lang.model.element.Element
import javax.lang.model.element.TypeParameterElement
import javax.lang.model.type.*

internal abstract class KaptType : TypeMirror {
    override fun getAnnotationMirrors(): List<AnnotationMirror> = emptyList()
    override fun <A : Annotation> getAnnotation(annotationType: Class<A>): A? = null

    @Suppress("UNCHECKED_CAST")
    override fun <A : Annotation> getAnnotationsByType(annotationType: Class<A>): Array<A> =
        java.lang.reflect.Array.newInstance(annotationType, 0) as Array<A>
}

internal class KaptPrimitiveType(private val kind: TypeKind) : KaptType(), PrimitiveType {
    override fun getKind() = kind
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitPrimitive(this, p)
    override fun toString() = kind.name.lowercase()
}

internal class KaptNoType private constructor(private val kind: TypeKind) : KaptType(), NoType {
    override fun getKind() = kind
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitNoType(this, p)
    override fun toString() = kind.name.lowercase()

    companion object {
        val NONE = KaptNoType(TypeKind.NONE)
        val VOID = KaptNoType(TypeKind.VOID)
        val PACKAGE = KaptNoType(TypeKind.PACKAGE)
    }
}

internal object KaptNullType : KaptType(), NullType {
    override fun getKind() = TypeKind.NULL
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitNull(this, p)
    override fun toString() = "null"
}

internal class KaptArrayType(private val component: TypeMirror) : KaptType(), ArrayType {
    override fun getKind() = TypeKind.ARRAY
    override fun getComponentType() = component
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitArray(this, p)
    override fun toString() = "$component[]"
}

internal open class KaptDeclaredType(
    private val element: KaptTypeElement,
    private val arguments: List<TypeMirror>,
    private val enclosing: TypeMirror,
) : KaptType(), DeclaredType {
    override fun getKind() = TypeKind.DECLARED
    override fun asElement(): KaptTypeElement = element
    override fun getTypeArguments(): List<TypeMirror> = arguments
    override fun getEnclosingType() = enclosing
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitDeclared(this, p)

    val isRaw: Boolean
        get() = arguments.isEmpty() && element.typeParameters.isNotEmpty() || (enclosing as? KaptDeclaredType)?.isRaw == true

    override fun toString() = buildString {
        if (enclosing is DeclaredType) append(enclosing).append('.').append(element.simpleName)
        else append(element)
        if (arguments.isNotEmpty()) arguments.joinTo(this, ",", "<", ">")
    }
}

/** A class that is not found; its element is a placeholder with no members. */
internal class KaptErrorType(element: KaptTypeElement) : KaptDeclaredType(element, emptyList(), KaptNoType.NONE), ErrorType {
    override fun getKind() = TypeKind.ERROR
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitError(this, p)
}

/**
 * A type variable declared in code, or one made for a wildcard by capture conversion ([isCaptured]).
 * Its upper bound is computed lazily, since it may refer to the variable itself, as in `T extends Comparable<T>`.
 */
internal class KaptTypeVariable(
    private val element: TypeParameterElement,
    upperBound: () -> TypeMirror,
    private val lowerBound: TypeMirror,
    val isCaptured: Boolean,
) : KaptType(), TypeVariable {
    private val upper by lazy(upperBound)

    override fun getKind() = TypeKind.TYPEVAR
    override fun asElement(): Element = element
    override fun getUpperBound(): TypeMirror = upper
    override fun getLowerBound(): TypeMirror = lowerBound
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitTypeVariable(this, p)
    override fun toString() = if (isCaptured) "capture of ?" else element.simpleName.toString()
}

internal class KaptWildcardType(private val extendsBound: TypeMirror?, private val superBound: TypeMirror?) : KaptType(), WildcardType {
    override fun getKind() = TypeKind.WILDCARD
    override fun getExtendsBound() = extendsBound
    override fun getSuperBound() = superBound
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitWildcard(this, p)

    override fun toString() = when {
        extendsBound != null -> "? extends $extendsBound"
        superBound != null -> "? super $superBound"
        else -> "?"
    }
}

internal class KaptIntersectionType(private val bounds: List<TypeMirror>) : KaptType(), IntersectionType {
    override fun getKind() = TypeKind.INTERSECTION
    override fun getBounds() = bounds
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitIntersection(this, p)
    override fun toString() = bounds.joinToString("&")
}

internal class KaptExecutableType(
    private val typeVariables: List<TypeVariable>,
    private val returnType: TypeMirror,
    private val parameterTypes: List<TypeMirror>,
    private val receiverType: TypeMirror,
    private val thrownTypes: List<TypeMirror>,
) : KaptType(), ExecutableType {
    override fun getKind() = TypeKind.EXECUTABLE
    override fun getTypeVariables() = typeVariables
    override fun getReturnType() = returnType
    override fun getParameterTypes() = parameterTypes
    override fun getReceiverType() = receiverType
    override fun getThrownTypes() = thrownTypes
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitExecutable(this, p)

    override fun toString() = buildString {
        if (typeVariables.isNotEmpty()) typeVariables.joinTo(this, ",", "<", ">")
        parameterTypes.joinTo(this, ",", "(", ")")
        append(returnType)
        if (thrownTypes.isNotEmpty()) thrownTypes.joinTo(this, ",", " throws ")
    }
}
