/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import javax.lang.model.element.AnnotationMirror
import javax.lang.model.element.Element
import javax.lang.model.type.*

internal abstract class ClsTypeMirror : TypeMirror {
    /** The type annotations of this type, javac's type metadata (`TYPE_USE`); relations between types ignore them, as javac's do. */
    var typeAnnotations: List<ClsAnnotationMirror> = emptyList()
        private set

    /** This type without its annotations, for [annotated]. */
    protected abstract fun copy(): ClsTypeMirror

    /** This type with [annotations] too, javac's `Type.annotatedType`. */
    fun annotated(annotations: List<ClsAnnotationMirror>): ClsTypeMirror {
        if (annotations.isEmpty()) return this
        val copy = copy()
        if (copy === this) return this
        copy.typeAnnotations = typeAnnotations + annotations
        return copy
    }

    /** javac's `Type.appendAnnotationsString`: the annotations joined by ",", then a space; [prefix] for a space before them too. */
    protected fun StringBuilder.appendAnnotations(prefix: Boolean) {
        if (typeAnnotations.isEmpty()) return
        if (prefix) append(' ')
        append(ClsList(typeAnnotations)).append(' ')
    }

    override fun getAnnotationMirrors(): List<AnnotationMirror> = ClsList(typeAnnotations)

    override fun <A : Annotation?> getAnnotation(annotationType: Class<A>?): A? {
        val mirror = typeAnnotations.firstOrNull {
            it.annotationType.asElement().qualifiedNameString == annotationType?.name?.replace('$', '.')
        } ?: return null
        @Suppress("UNCHECKED_CAST")
        return createAnnotationProxy(mirror, annotationType as Class<Annotation>) as A
    }

    @Suppress("UNCHECKED_CAST")
    override fun <A : Annotation?> getAnnotationsByType(annotationType: Class<A>): Array<A> {
        val found = getAnnotation(annotationType)
        val array = java.lang.reflect.Array.newInstance(annotationType, if (found == null) 0 else 1) as Array<A>
        if (found != null) array[0] = found
        return array
    }
}

/** javac 19 and later print an annotated class type's annotations before its simple name, earlier ones before its qualified name. */
private val ANNOTATIONS_BEFORE_SIMPLE_NAME = ClsEnv.JAVAC_VERSION >= 19

internal class ClsDeclaredType(
    val element: ClsTypeElement,
    private val arguments: List<TypeMirror>,
    private val enclosing: TypeMirror,
) : ClsTypeMirror(), DeclaredType {
    override fun getKind(): TypeKind = TypeKind.DECLARED
    override fun asElement(): ClsTypeElement = element
    override fun getEnclosingType(): TypeMirror = enclosing
    override fun getTypeArguments(): List<TypeMirror> = ClsList(arguments)
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitDeclared(this, p)
    override fun copy(): ClsTypeMirror = ClsDeclaredType(element, arguments, enclosing)

    override fun toString(): String = buildString {
        val outer = enclosing
        if (outer is ClsDeclaredType && outer.typeArguments.isNotEmpty()) {
            append(outer).append('.')
            appendAnnotations(prefix = false)
            append(element.simpleName)
        } else {
            appendClassName(this, element.qualifiedName.toString().ifEmpty { element.simpleName.toString() }, element.simpleName.toString())
        }
        if (arguments.isNotEmpty()) arguments.joinTo(this, ",", "<", ">")
    }
}

/** javac's `ClassType.toString` of a class type with [qualified] name: its annotations before the simple name from javac 19 on. */
private fun ClsTypeMirror.appendClassName(builder: StringBuilder, qualified: String, simple: String) {
    if (typeAnnotations.isNotEmpty() && ANNOTATIONS_BEFORE_SIMPLE_NAME && qualified.endsWith(".$simple")) {
        builder.append(qualified, 0, qualified.length - simple.length)
        builder.append(ClsList(typeAnnotations)).append(' ').append(simple)
    } else {
        if (typeAnnotations.isNotEmpty()) builder.append(ClsList(typeAnnotations)).append(' ')
        builder.append(qualified)
    }
}

/**
 * A type whose class is not found; javac's error type. [name] is the qualified name of its class; [arguments] are the type arguments javac
 * keeps ([ClsCorrectedTypeResolver]). For `<any>`, [written] is the type as the stub writes it, which KAPT's incremental cache records.
 */
internal class ClsErrorType(
    val name: String,
    private val errorElement: ClsTypeElement?,
    private val arguments: List<TypeMirror>,
    val written: TypeMirror?,
) : ClsTypeMirror(), ErrorType {
    override fun getKind(): TypeKind = TypeKind.ERROR
    override fun asElement(): Element? = errorElement
    override fun getEnclosingType(): TypeMirror = ClsNoType.NONE
    override fun getTypeArguments(): List<TypeMirror> = ClsList(arguments)
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitError(this, p)
    override fun copy(): ClsTypeMirror = ClsErrorType(name, errorElement, arguments, written)
    override fun toString(): String = buildString {
        appendClassName(this, name, errorElement?.simpleName?.toString() ?: name)
        if (arguments.isNotEmpty()) arguments.joinTo(this, ",", "<", ">")
    }
}

internal class ClsArrayType(private val component: TypeMirror) : ClsTypeMirror(), ArrayType {
    override fun getKind(): TypeKind = TypeKind.ARRAY
    override fun getComponentType(): TypeMirror = component
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitArray(this, p)
    override fun copy(): ClsTypeMirror = ClsArrayType(component)

    /** javac's `ArrayType.toString`: the innermost component, then each dimension's annotations and `[]`. */
    override fun toString(): String = buildString {
        var innermost: TypeMirror = component
        while (innermost is ClsArrayType) innermost = innermost.componentType
        append(innermost)
        var dimension: TypeMirror = this@ClsArrayType
        while (dimension is ClsArrayType) {
            with(dimension) { appendAnnotations(prefix = true) }
            append("[]")
            dimension = dimension.componentType
        }
    }
}

internal class ClsPrimitiveType private constructor(private val kind: TypeKind) : ClsTypeMirror(), PrimitiveType {
    override fun getKind(): TypeKind = kind
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitPrimitive(this, p)
    override fun copy(): ClsTypeMirror = ClsPrimitiveType(kind)
    override fun toString(): String = buildString {
        appendAnnotations(prefix = false)
        append(kind.name.lowercase())
    }

    companion object {
        private val byKind = TypeKind.values().filter { it.isPrimitive }.associateWith { ClsPrimitiveType(it) }
        fun of(kind: TypeKind): ClsPrimitiveType = byKind.getValue(kind)

        fun ofDescriptor(c: Char): TypeMirror = if (c == 'V') ClsNoType.VOID else {
            val type = ClsPrimitive.entries.firstOrNull { it.desc == c.toString() } ?: error("Not a primitive descriptor: $c")
            of(TypeKind.valueOf(type.name))
        }
    }
}

/** The compiler's `JvmPrimitiveType`, which the kapt worker lacks. */
internal enum class ClsPrimitive(val desc: String, val wrapper: String) {
    BOOLEAN("Z", "java.lang.Boolean"),
    CHAR("C", "java.lang.Character"),
    BYTE("B", "java.lang.Byte"),
    SHORT("S", "java.lang.Short"),
    INT("I", "java.lang.Integer"),
    FLOAT("F", "java.lang.Float"),
    LONG("J", "java.lang.Long"),
    DOUBLE("D", "java.lang.Double"),
}

/** `none`, `void`, or the type of the package [packageName] (javac's `PackageType`, printed as the package's name). */
internal class ClsNoType private constructor(private val kind: TypeKind, private val packageName: String?) : ClsTypeMirror(), NoType {
    override fun getKind(): TypeKind = kind
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitNoType(this, p)
    override fun copy(): ClsTypeMirror = this
    override fun toString(): String = when (kind) {
        TypeKind.VOID -> "void"
        TypeKind.PACKAGE -> packageName.orEmpty()
        else -> "none"
    }

    companion object {
        val NONE = ClsNoType(TypeKind.NONE, null)
        val VOID = ClsNoType(TypeKind.VOID, null)

        /** The type of the package [name]; each package has its own, as javac's. */
        fun ofPackage(name: String): ClsNoType = ClsNoType(TypeKind.PACKAGE, name)
    }
}

internal object ClsNullType : ClsTypeMirror(), NullType {
    override fun getKind(): TypeKind = TypeKind.NULL
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitNull(this, p)
    override fun copy(): ClsTypeMirror = this
    override fun toString(): String = "<nulltype>"
}

internal class ClsTypeVariable(val element: ClsTypeParameterElement) : ClsTypeMirror(), TypeVariable {
    override fun getKind(): TypeKind = TypeKind.TYPEVAR
    override fun asElement(): ClsTypeParameterElement = element
    override fun getUpperBound(): TypeMirror {
        val bounds = element.declaredBounds
        return when (bounds.size) {
            0 -> element.env.objectType()
            1 -> bounds.single()
            else -> ClsIntersectionType(bounds)
        }
    }

    override fun getLowerBound(): TypeMirror = ClsNullType
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitTypeVariable(this, p)
    override fun copy(): ClsTypeMirror = ClsTypeVariable(element)
    override fun toString(): String = buildString {
        appendAnnotations(prefix = false)
        append(element.simpleName)
    }
}

internal class ClsWildcardType(private val extendsBound: TypeMirror?, private val superBound: TypeMirror?) : ClsTypeMirror(), WildcardType {
    override fun getKind(): TypeKind = TypeKind.WILDCARD
    override fun getExtendsBound(): TypeMirror? = extendsBound
    override fun getSuperBound(): TypeMirror? = superBound
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitWildcard(this, p)
    override fun copy(): ClsTypeMirror = ClsWildcardType(extendsBound, superBound)
    override fun toString(): String = buildString {
        appendAnnotations(prefix = false)
        append(
            when {
                extendsBound != null -> "? extends $extendsBound"
                superBound != null -> "? super $superBound"
                else -> "?"
            }
        )
    }
}

internal class ClsIntersectionType(private val bounds: List<TypeMirror>) : ClsTypeMirror(), IntersectionType {
    override fun getKind(): TypeKind = TypeKind.INTERSECTION
    override fun getBounds(): List<TypeMirror> = ClsList(bounds)
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitIntersection(this, p)
    override fun copy(): ClsTypeMirror = this
    override fun toString(): String = bounds.joinToString("&")
}

internal class ClsExecutableType(
    private val typeVariables: List<TypeVariable>,
    private val parameterTypes: List<TypeMirror>,
    private val returnType: TypeMirror,
    private val thrownTypes: List<TypeMirror>,
) : ClsTypeMirror(), ExecutableType {
    override fun getKind(): TypeKind = TypeKind.EXECUTABLE
    override fun getTypeVariables(): List<TypeVariable> = ClsList(typeVariables)
    override fun getReturnType(): TypeMirror = returnType
    override fun getParameterTypes(): List<TypeMirror> = ClsList(parameterTypes)
    override fun getReceiverType(): TypeMirror = ClsNoType.NONE
    override fun getThrownTypes(): List<TypeMirror> = ClsList(thrownTypes)
    override fun <R, P> accept(v: TypeVisitor<R, P>, p: P): R = v.visitExecutable(this, p)
    override fun copy(): ClsTypeMirror = this
    override fun toString(): String = buildString {
        if (typeVariables.isNotEmpty()) typeVariables.joinTo(this, ",", "<", ">")
        parameterTypes.joinTo(this, ",", "(", ")")
        append(returnType)
    }
}
