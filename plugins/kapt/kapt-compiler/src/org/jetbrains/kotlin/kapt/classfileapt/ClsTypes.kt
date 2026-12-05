/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import javax.lang.model.element.Element
import javax.lang.model.element.ElementKind
import javax.lang.model.element.ExecutableElement
import javax.lang.model.element.Modifier
import javax.lang.model.element.TypeElement
import javax.lang.model.element.VariableElement
import javax.lang.model.type.*
import javax.lang.model.util.Types

/** `javax.lang.model.util.Types` over the model, following javac's `Types` where processors can tell. */
internal class ClsTypes(private val env: ClsEnv) : Types {
    override fun asElement(t: TypeMirror): Element? = when (t) {
        is ClsDeclaredType -> t.element
        is ClsTypeVariable -> t.element
        is ClsErrorType -> t.asElement()
        else -> null
    }

    override fun isSameType(t1: TypeMirror, t2: TypeMirror): Boolean {
        if (t1.kind == TypeKind.WILDCARD || t2.kind == TypeKind.WILDCARD) return false
        return same(t1, t2)
    }

    fun same(t1: TypeMirror, t2: TypeMirror): Boolean {
        if (t1 === t2) return true
        // javac's `isSameTypeVisitor` takes an error type for any type, but a wildcard or a method type does not take it.
        if (t1 is ClsErrorType) return true
        if (t2 is ClsErrorType) return t1 !is ClsWildcardType && t1 !is ClsExecutableType
        return when (t1) {
            is ClsDeclaredType -> t2 is ClsDeclaredType && t1.element === t2.element &&
                    sameArguments(t1.typeArguments, t2.typeArguments) && sameEnclosing(t1.enclosingType, t2.enclosingType)
            is ClsArrayType -> t2 is ClsArrayType && same(t1.componentType, t2.componentType)
            is ClsPrimitiveType -> t2.kind == t1.kind
            // Two package types are the same only if they are one (javac's `visitPackageType`).
            is ClsNoType -> t2.kind == t1.kind && t1.kind != TypeKind.PACKAGE
            is ClsTypeVariable -> t2 is ClsTypeVariable && t1.element === t2.element
            is ClsWildcardType -> t2 is ClsWildcardType && sameNullable(t1.extendsBound, t2.extendsBound) &&
                    sameNullable(t1.superBound, t2.superBound)
            is ClsIntersectionType -> t2 is ClsIntersectionType && t1.bounds.size == t2.bounds.size &&
                    t1.bounds.zip(t2.bounds).all { [a, b] -> same(a, b) }
            is ClsExecutableType -> t2 is ClsExecutableType && t1.parameterTypes.size == t2.parameterTypes.size &&
                    t1.parameterTypes.zip(t2.parameterTypes).all { [a, b] -> same(a, b) } && same(t1.returnType, t2.returnType)
            else -> t1.kind == TypeKind.NULL && t2.kind == TypeKind.NULL
        }
    }

    private fun sameNullable(a: TypeMirror?, b: TypeMirror?): Boolean = if (a == null || b == null) a == b else same(a, b)

    private fun sameArguments(a: List<TypeMirror>, b: List<TypeMirror>): Boolean =
        a.size == b.size && a.zip(b).all { [x, y] -> same(x, y) }

    private fun sameEnclosing(a: TypeMirror, b: TypeMirror): Boolean =
        if (a is ClsDeclaredType && b is ClsDeclaredType) same(a, b) else true

    override fun isSubtype(t1: TypeMirror, t2: TypeMirror): Boolean {
        if (t1.kind == TypeKind.EXECUTABLE || t2.kind == TypeKind.EXECUTABLE || t1.kind == TypeKind.PACKAGE || t2.kind == TypeKind.PACKAGE)
            throw IllegalArgumentException("Not a type: $t1, $t2")
        return subtype(t1, t2)
    }

    fun subtype(t1: TypeMirror, t2: TypeMirror): Boolean {
        if (same(t1, t2)) return true
        if (t1.kind == TypeKind.ERROR || t2.kind == TypeKind.ERROR) return true
        if (t2 is ClsIntersectionType) return t2.bounds.all { subtype(t1, it) }
        if (t1.kind.isPrimitive) return t2.kind.isPrimitive && primitiveWidening(t1.kind, t2.kind)
        if (t2.kind.isPrimitive) return false
        if (t1 is ClsNullType) return t2.kind == TypeKind.DECLARED || t2.kind == TypeKind.ARRAY || t2.kind == TypeKind.TYPEVAR ||
                t2.kind == TypeKind.NULL
        if (t2 is ClsTypeVariable) return t1 is ClsTypeVariable && t1.element === t2.element
        return when (t1) {
            is ClsTypeVariable -> subtype(t1.upperBound, t2)
            is ClsIntersectionType -> t1.bounds.any { subtype(it, t2) }
            is ClsArrayType -> when (t2) {
                is ClsArrayType -> {
                    val c1 = t1.componentType
                    val c2 = t2.componentType
                    if (c1.kind.isPrimitive || c2.kind.isPrimitive) c1.kind == c2.kind else subtype(c1, c2)
                }
                is ClsDeclaredType -> t2.element.qualifiedName.toString().let {
                    it == "java.lang.Object" || it == "java.lang.Cloneable" || it == "java.io.Serializable"
                }
                else -> false
            }
            is ClsDeclaredType -> {
                if (t2 !is ClsDeclaredType) return false
                val sup = asSuper(t1, t2.element) ?: return false
                if (t2.typeArguments.isEmpty()) return true
                if (sup.typeArguments.size != t2.typeArguments.size) return false
                sup.typeArguments.zip(t2.typeArguments).all { [a, b] -> containsType(b, a) }
            }
            else -> false
        }
    }

    private fun primitiveWidening(from: TypeKind, to: TypeKind): Boolean {
        if (from == to) return true
        val order = listOf(TypeKind.BYTE, TypeKind.SHORT, TypeKind.INT, TypeKind.LONG, TypeKind.FLOAT, TypeKind.DOUBLE)
        if (from == TypeKind.CHAR) return to == TypeKind.INT || to == TypeKind.LONG || to == TypeKind.FLOAT || to == TypeKind.DOUBLE
        val i = order.indexOf(from)
        return i >= 0 && i < order.indexOf(to)
    }

    /** Whether type argument [t] contains [s] (JLS 4.5.1); javac's `containsType` holds for an error type either side. */
    private fun containsType(t: TypeMirror, s: TypeMirror): Boolean {
        if (t is ClsErrorType || s is ClsErrorType) return true
        if (t is ClsWildcardType) {
            val ext = t.extendsBound
            val sup = t.superBound
            return when {
                ext != null -> subtype(upperOf(s), ext)
                sup != null -> subtype(sup, lowerOf(s))
                else -> true
            }
        }
        return s !is ClsWildcardType && same(t, s)
    }

    private fun upperOf(t: TypeMirror): TypeMirror =
        if (t is ClsWildcardType) t.extendsBound ?: env.objectType() else t

    private fun lowerOf(t: TypeMirror): TypeMirror =
        if (t is ClsWildcardType) t.superBound ?: ClsNullType else t

    override fun isAssignable(t1: TypeMirror, t2: TypeMirror): Boolean {
        if (t1.kind == TypeKind.EXECUTABLE || t2.kind == TypeKind.EXECUTABLE || t1.kind == TypeKind.PACKAGE || t2.kind == TypeKind.PACKAGE)
            throw IllegalArgumentException("Not a type: $t1, $t2")
        if (subtype(t1, t2)) return true
        if (t1.kind.isPrimitive && !t2.kind.isPrimitive) return subtype(boxedClass(t1 as PrimitiveType).asType(), t2)
        if (!t1.kind.isPrimitive && t2.kind.isPrimitive) {
            val unboxed = unboxedOrNull(t1) ?: return false
            return primitiveWidening(unboxed.kind, t2.kind)
        }
        // Unchecked conversion: a raw type to a parameterization of it.
        if (t1 is ClsDeclaredType && t2 is ClsDeclaredType) {
            val sup = asSuper(t1, t2.element) ?: return false
            return sup.typeArguments.isEmpty() && sup.element.typeParameters.isNotEmpty()
        }
        return false
    }

    override fun contains(t1: TypeMirror, t2: TypeMirror): Boolean {
        if (t1.kind == TypeKind.EXECUTABLE || t2.kind == TypeKind.EXECUTABLE) throw IllegalArgumentException("Not a type: $t1, $t2")
        return containsType(t1, t2)
    }

    override fun isSubsignature(m1: ExecutableType, m2: ExecutableType): Boolean {
        val p1 = m1.parameterTypes
        val p2 = m2.parameterTypes
        if (p1.size != p2.size) return false
        if (p1.zip(p2).all { [a, b] -> same(a, b) }) return true
        return p1.zip(p2).all { [a, b] -> same(a, erasure(b)) }
    }

    override fun directSupertypes(t: TypeMirror): List<TypeMirror> = when (t) {
        is ClsDeclaredType -> supertypesOf(t)
        is ClsTypeVariable -> (t.upperBound as? ClsIntersectionType)?.bounds ?: listOf(t.upperBound)
        is ClsArrayType -> {
            val component = t.componentType
            if (component.kind.isPrimitive ||
                component is ClsDeclaredType && component.element.qualifiedName.contentEquals("java.lang.Object")
            ) {
                listOfNotNull(env.objectType(), env.declaredTypeOf("java/lang/Cloneable"), env.declaredTypeOf("java/io/Serializable"))
            } else {
                directSupertypes(component).map { ClsArrayType(it) }
            }
        }
        is ClsExecutableType, is ClsNoType -> throw IllegalArgumentException("Not a class or interface type: $t")
        else -> emptyList()
    }

    /** The direct supertypes of [t]: the superclass (`Object` for an interface), then the interfaces, with [t]'s type arguments. */
    fun supertypesOf(t: ClsDeclaredType): List<TypeMirror> {
        val element = t.element
        val result = ArrayList<TypeMirror>()
        val superclass = element.typesSuperclass
        if (superclass is ClsDeclaredType || superclass is ClsErrorType) {
            result += superclass
        } else if (element.kind == ElementKind.INTERFACE || element.kind == ElementKind.ANNOTATION_TYPE) {
            result += env.objectType()
        }
        result += element.typesInterfaces
        if (element.typeParameters.isEmpty()) return result
        if (t.typeArguments.isEmpty()) return result.map { erasure(it) }
        val substitution = element.typeParameters.zip(t.typeArguments).toMap()
        return result.map { substitute(it, substitution) }
    }

    /** The supertype of [t] whose class is [target], seen with [t]'s type arguments. */
    fun asSuper(t: TypeMirror, target: TypeElement): ClsDeclaredType? = when (t) {
        is ClsDeclaredType -> if (t.element === target) t else supertypesOf(t).firstNotNullOfOrNull { asSuper(it, target) }
        is ClsTypeVariable -> asSuper(t.upperBound, target)
        is ClsIntersectionType -> t.bounds.firstNotNullOfOrNull { asSuper(it, target) }
        else -> null
    }

    fun substitute(t: TypeMirror, substitution: Map<out Element, TypeMirror>): TypeMirror {
        if (substitution.isEmpty()) return t
        return when (t) {
            is ClsTypeVariable -> substitution[t.element] ?: t
            is ClsDeclaredType -> {
                if (t.typeArguments.isEmpty() && t.enclosingType !is ClsDeclaredType) t
                else ClsDeclaredType(
                    t.element, t.typeArguments.map { substitute(it, substitution) },
                    (t.enclosingType as? ClsDeclaredType)?.let { substitute(it, substitution) } ?: t.enclosingType,
                )
            }
            is ClsArrayType -> ClsArrayType(substitute(t.componentType, substitution))
            is ClsWildcardType -> ClsWildcardType(
                t.extendsBound?.let { substitute(it, substitution) }, t.superBound?.let { substitute(it, substitution) }
            )
            is ClsIntersectionType -> ClsIntersectionType(t.bounds.map { substitute(it, substitution) })
            is ClsExecutableType -> ClsExecutableType(
                t.typeVariables, t.parameterTypes.map { substitute(it, substitution) }, substitute(t.returnType, substitution),
                t.thrownTypes.map { substitute(it, substitution) },
            )
            else -> t
        }
    }

    override fun erasure(t: TypeMirror): TypeMirror = when (t) {
        is ClsDeclaredType -> if (t.typeArguments.isEmpty() && t.enclosingType !is ClsDeclaredType) t else env.rawType(t.element)
        is ClsArrayType -> ClsArrayType(erasure(t.componentType))
        is ClsTypeVariable -> erasure(t.element.declaredBounds.firstOrNull() ?: env.objectType())
        is ClsIntersectionType -> erasure(t.bounds.first())
        is ClsWildcardType -> erasure(t.extendsBound ?: env.objectType())
        is ClsExecutableType -> ClsExecutableType(
            emptyList(), t.parameterTypes.map { erasure(it) }, erasure(t.returnType), t.thrownTypes.map { erasure(it) }
        )
        is ClsNoType -> if (t.kind == TypeKind.PACKAGE) throw IllegalArgumentException("Not a type: $t") else t
        else -> t
    }

    override fun boxedClass(p: PrimitiveType): TypeElement {
        val name = ClsPrimitive.entries.firstOrNull { it.name == p.kind.name }?.wrapper?.replace('.', '/')
            ?: throw IllegalArgumentException("Not a primitive type: $p")
        return env.typeElement(name) ?: error("No $name")
    }

    private fun unboxedOrNull(t: TypeMirror): PrimitiveType? {
        val name = (t as? ClsDeclaredType)?.element?.qualifiedName?.toString() ?: return null
        val type = ClsPrimitive.entries.firstOrNull { it.wrapper == name } ?: return null
        return ClsPrimitiveType.of(TypeKind.valueOf(type.name))
    }

    override fun unboxedType(t: TypeMirror): PrimitiveType =
        unboxedOrNull(t) ?: throw IllegalArgumentException("This type cannot be unboxed: $t")

    override fun capture(t: TypeMirror): TypeMirror = t

    override fun getPrimitiveType(kind: TypeKind): PrimitiveType {
        if (!kind.isPrimitive) throw IllegalArgumentException("Not a primitive type kind: $kind")
        return ClsPrimitiveType.of(kind)
    }

    override fun getNullType(): NullType = ClsNullType

    override fun getNoType(kind: TypeKind): NoType = when (kind) {
        TypeKind.VOID -> ClsNoType.VOID
        TypeKind.NONE -> ClsNoType.NONE
        else -> throw IllegalArgumentException("Not a NoType kind: $kind")
    }

    override fun getArrayType(componentType: TypeMirror): ArrayType {
        when (componentType.kind) {
            TypeKind.VOID, TypeKind.EXECUTABLE, TypeKind.WILDCARD, TypeKind.PACKAGE ->
                throw IllegalArgumentException("Illegal component type: $componentType")
            else -> {}
        }
        return ClsArrayType(componentType)
    }

    override fun getWildcardType(extendsBound: TypeMirror?, superBound: TypeMirror?): WildcardType {
        if (extendsBound != null && superBound != null) throw IllegalArgumentException("Extends and super bounds cannot both be provided")
        return ClsWildcardType(extendsBound, superBound)
    }

    override fun getDeclaredType(typeElem: TypeElement, vararg typeArgs: TypeMirror): DeclaredType {
        val element = typeElem as ClsTypeElement
        if (typeArgs.isEmpty()) return env.rawType(element)
        if (typeArgs.size != element.typeParameters.size) throw IllegalArgumentException("Incorrect number of type arguments")
        val outer = element.enclosingClass?.takeIf { element.isInner }?.let { env.rawType(it) } ?: ClsNoType.NONE
        return ClsDeclaredType(element, typeArgs.toList(), outer)
    }

    override fun getDeclaredType(containing: DeclaredType?, typeElem: TypeElement, vararg typeArgs: TypeMirror): DeclaredType {
        if (containing == null) return getDeclaredType(typeElem, *typeArgs)
        val element = typeElem as ClsTypeElement
        if (typeArgs.isNotEmpty() && typeArgs.size != element.typeParameters.size)
            throw IllegalArgumentException("Incorrect number of type arguments")
        return ClsDeclaredType(element, typeArgs.toList(), containing)
    }

    override fun asMemberOf(containing: DeclaredType, element: Element): TypeMirror {
        // javac's `memberType` of an error type is that type.
        if (containing is ClsErrorType) return containing
        val owner = element.enclosingElement as? ClsTypeElement ?: return element.asType()
        val type = when (element) {
            is ExecutableElement, is VariableElement -> element.asType()
            else -> return element.asType()
        }
        if (element.modifiers.contains(Modifier.STATIC)) return type
        val sup = asSuper(containing, owner) ?: throw IllegalArgumentException("$element is not a member of $containing")
        if (owner.typeParameters.isEmpty()) return type
        if (sup.typeArguments.isEmpty()) return erasure(type)
        return substitute(type, owner.typeParameters.zip(sup.typeArguments).toMap())
    }
}
