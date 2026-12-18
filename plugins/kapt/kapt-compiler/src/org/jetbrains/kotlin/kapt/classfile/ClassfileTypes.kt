/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import javax.lang.model.element.Element
import javax.lang.model.element.Modifier
import javax.lang.model.element.TypeElement
import javax.lang.model.type.*
import javax.lang.model.util.Types

/** The type relations processors ask about: subtyping, containment, capture, assignability, erasure. */
internal class ClassfileTypes(private val model: ClassfileModel) : Types {
    override fun asElement(t: TypeMirror): Element? = when (t) {
        is DeclaredType -> t.asElement()
        is TypeVariable -> t.asElement()
        else -> null
    }

    override fun isSameType(t1: TypeMirror, t2: TypeMirror): Boolean =
        t1.kind != TypeKind.WILDCARD && t2.kind != TypeKind.WILDCARD && equalTypes(t1, t2)

    override fun isSubtype(t1: TypeMirror, t2: TypeMirror): Boolean = isSubtypeOf(checkType(t1), checkType(t2))

    override fun isAssignable(t1: TypeMirror, t2: TypeMirror): Boolean {
        checkType(t1)
        checkType(t2)
        return when {
            isSubtypeOf(t1, t2) -> true
            t1 is PrimitiveType -> t2 !is PrimitiveType && isSubtypeOf(boxedClass(t1).asType(), t2)
            t2 is PrimitiveType -> unboxedTypeOrNull(t1)?.let { isSubtypeOf(it, t2) } == true
            // A raw type is assignable to a parameterized one (unchecked conversion).
            t1 is KaptDeclaredType && t2 is DeclaredType && t2.typeArguments.isNotEmpty() ->
                findCorrespondingSupertype(t1, t2.asElement())?.isRaw == true
            else -> false
        }
    }

    override fun contains(t1: TypeMirror, t2: TypeMirror): Boolean = containsArgument(checkType(t1), checkType(t2))

    override fun isSubsignature(m1: ExecutableType, m2: ExecutableType): Boolean {
        val map = adaptTypeParameters(m1, m2)
        if (map != null && equalTypes(m1.parameterTypes, m2.parameterTypes.map { substitute(it, map) })) return true
        return m1.typeVariables.isEmpty() && equalTypes(m1.parameterTypes, m2.parameterTypes.map(::erase))
    }

    override fun directSupertypes(t: TypeMirror): List<TypeMirror> = when (val type = checkType(t)) {
        is KaptDeclaredType -> declaredSupertypes(type)
        is TypeVariable -> (type.upperBound as? IntersectionType)?.bounds ?: listOf(type.upperBound)
        is IntersectionType -> type.bounds
        is ArrayType -> {
            val component = type.componentType
            if (component is PrimitiveType || equalTypes(component, model.objectType)) ARRAY_SUPERTYPES.map(model::classType)
            else directSupertypes(component).map(::KaptArrayType)
        }
        else -> emptyList()
    }

    override fun erasure(t: TypeMirror): TypeMirror {
        require(t.kind != TypeKind.PACKAGE) { "Package type has no erasure" }
        return erase(t)
    }

    override fun boxedClass(p: PrimitiveType): TypeElement =
        checkNotNull(model.typeElement(BOXES.getValue(p.kind))) { "No box class for ${p.kind}" }

    override fun unboxedType(t: TypeMirror): PrimitiveType = requireNotNull(unboxedTypeOrNull(t)) { "No unboxing for $t" }

    override fun capture(t: TypeMirror): TypeMirror {
        if (t !is KaptDeclaredType || t.typeArguments.none { it is WildcardType }) return t
        val element = t.asElement()
        val parameters = element.typeParameters
        if (parameters.size != t.typeArguments.size) return t
        val map = mutableMapOf<Element, TypeMirror>()
        (t.enclosingType as? KaptDeclaredType)?.let { map += substitution(it) }
        val arguments = parameters.zip(t.typeArguments) { parameter, argument ->
            if (argument !is WildcardType) argument
            else KaptTypeVariable(
                parameter,
                {
                    val bound = substitute(parameter.asType().upperBound, map)
                    argument.extendsBound?.let { intersectTypes(it, bound) } ?: bound
                },
                argument.superBound ?: KaptNullType,
                isCaptured = true,
            )
        }
        parameters.zip(arguments).toMap(map)
        return KaptDeclaredType(element, arguments, t.enclosingType)
    }

    override fun getPrimitiveType(kind: TypeKind): PrimitiveType {
        require(kind.isPrimitive) { "Not a primitive kind: $kind" }
        return KaptPrimitiveType(kind)
    }

    override fun getNullType(): NullType = KaptNullType

    override fun getNoType(kind: TypeKind): NoType = when (kind) {
        TypeKind.VOID -> KaptNoType.VOID
        TypeKind.NONE -> KaptNoType.NONE
        else -> throw IllegalArgumentException("Not VOID or NONE: $kind")
    }

    override fun getArrayType(componentType: TypeMirror): ArrayType {
        require(componentType.kind.isPrimitive || componentType.kind in REFERENCE_KINDS) {
            "Not a valid array component: $componentType"
        }
        return KaptArrayType(componentType)
    }

    override fun getWildcardType(extendsBound: TypeMirror?, superBound: TypeMirror?): WildcardType {
        require(extendsBound == null || superBound == null) { "A wildcard has at most one bound" }
        return KaptWildcardType(extendsBound, superBound)
    }

    override fun getDeclaredType(typeElem: TypeElement, vararg typeArgs: TypeMirror): DeclaredType {
        val element = typeElem as KaptTypeElement
        if (typeArgs.isEmpty()) return element.erasedType
        checkArguments(element, typeArgs)
        return KaptDeclaredType(element, typeArgs.toList(), element.erasedType.enclosingType)
    }

    override fun getDeclaredType(containing: DeclaredType?, typeElem: TypeElement, vararg typeArgs: TypeMirror): DeclaredType {
        if (containing == null) return getDeclaredType(typeElem, *typeArgs)
        val element = typeElem as KaptTypeElement
        require(element.enclosingElement == containing.asElement()) { "$typeElem is not a member of $containing" }
        if (!element.isInner) return getDeclaredType(typeElem, *typeArgs)
        if (typeArgs.isNotEmpty()) checkArguments(element, typeArgs)
        return KaptDeclaredType(element, typeArgs.toList(), containing)
    }

    override fun asMemberOf(containing: DeclaredType, element: Element): TypeMirror {
        val owner = element.enclosingElement as? TypeElement
        val supertype = requireNotNull(owner?.let { findCorrespondingSupertype(containing as KaptDeclaredType, it) }) {
            "$element is not a member of $containing"
        }
        // Instance members of a raw type are erased.
        return if (supertype.isRaw) {
            if (Modifier.STATIC in element.modifiers) element.asType() else erase(element.asType())
        } else {
            substitute(element.asType(), substitution(supertype))
        }
    }

    private fun checkType(t: TypeMirror): TypeMirror {
        require(t.kind != TypeKind.EXECUTABLE && t.kind != TypeKind.PACKAGE) { "Not a value type: $t" }
        return t
    }

    private fun checkArguments(element: KaptTypeElement, arguments: Array<out TypeMirror>) {
        require(arguments.size == element.typeParameters.size) { "Wrong number of type arguments for $element" }
        require(arguments.all { it.kind in REFERENCE_KINDS || it.kind == TypeKind.WILDCARD }) {
            "Not a valid type argument in ${arguments.toList()}"
        }
    }

    private fun equalTypes(t1: TypeMirror, t2: TypeMirror): Boolean {
        if (t1 === t2) return true
        if (t1.kind != t2.kind) return false
        return when {
            t1 is TypeVariable && t2 is TypeVariable -> !isCaptured(t1) && !isCaptured(t2) && t1.asElement() == t2.asElement()
            t1 is DeclaredType && t2 is DeclaredType -> {
                t1.asElement() == t2.asElement() && equalTypes(t1.typeArguments, t2.typeArguments) &&
                        equalTypes(t1.enclosingType, t2.enclosingType)
            }
            t1 is ArrayType && t2 is ArrayType -> equalTypes(t1.componentType, t2.componentType)
            t1 is WildcardType && t2 is WildcardType -> {
                equalBounds(t1.extendsBound, t2.extendsBound) && equalBounds(t1.superBound, t2.superBound)
            }
            t1 is IntersectionType && t2 is IntersectionType -> equalTypes(t1.bounds, t2.bounds)
            t1 is ExecutableType && t2 is ExecutableType -> {
                val map = adaptTypeParameters(t1, t2) ?: return false
                equalTypes(t1.parameterTypes, t2.parameterTypes.map { substitute(it, map) }) &&
                        equalTypes(t1.returnType, substitute(t2.returnType, map))
            }
            // Primitive types, the null type, `void` and `none` are the same if their kinds are.
            else -> true
        }
    }

    private fun equalTypes(l1: List<TypeMirror>, l2: List<TypeMirror>) =
        l1.size == l2.size && l1.zip(l2).all { [t1, t2] -> equalTypes(t1, t2) }

    private fun adaptTypeParameters(m: ExecutableType, n: ExecutableType): Map<Element, TypeMirror>? {
        if (m.typeVariables.size != n.typeVariables.size) return null
        val map = n.typeVariables.map { it.asElement() }.zip(m.typeVariables).toMap()
        return map.takeIf { m.typeVariables.zip(n.typeVariables).all { [a, b] -> equalTypes(a.upperBound, substitute(b.upperBound, map)) } }
    }

    private fun equalBounds(t1: TypeMirror?, t2: TypeMirror?) = if (t1 == null || t2 == null) t1 == t2 else equalTypes(t1, t2)

    private fun isCaptured(t: TypeMirror) = (t as? KaptTypeVariable)?.isCaptured == true

    private fun isSubtypeOf(s: TypeMirror, t: TypeMirror): Boolean {
        if (equalTypes(s, t)) return true
        if (t is IntersectionType) return t.bounds.all { isSubtypeOf(s, it) }
        if (t is TypeVariable && isSubtypeOf(s, t.lowerBound)) return true
        return when {
            s is NullType -> t.kind in REFERENCE_KINDS
            s is TypeVariable -> isSubtypeOf(s.upperBound, t)
            s is IntersectionType -> s.bounds.any { isSubtypeOf(it, t) }
            s is ArrayType && t is ArrayType -> !s.componentType.kind.isPrimitive && isSubtypeOf(s.componentType, t.componentType)
            s is ArrayType -> ARRAY_SUPERTYPES.any { equalTypes(t, model.classType(it)) }
            // Error types are unrelated to other types.
            t is ErrorType -> false
            s is DeclaredType && t is DeclaredType -> {
                val supertype = findCorrespondingSupertype(capture(s) as KaptDeclaredType, t.asElement())
                supertype != null && isSubtypeForSameConstructor(supertype, t)
            }
            else -> t.kind in PRIMITIVE_WIDENING[s.kind].orEmpty()
        }
    }

    private fun isSubtypeForSameConstructor(s: DeclaredType, t: DeclaredType): Boolean {
        if (t.typeArguments.isNotEmpty()) {
            if (s.typeArguments.size != t.typeArguments.size) return false
            if (!t.typeArguments.zip(s.typeArguments).all { [tArg, sArg] -> containsArgument(tArg, sArg) }) return false
        }
        val te = t.enclosingType
        val se = s.enclosingType
        return te !is DeclaredType || se !is DeclaredType || isSubtypeForSameConstructor(se, te)
    }

    private fun containsArgument(t: TypeMirror, s: TypeMirror): Boolean {
        if (t !is WildcardType) return equalTypes(t, s)
        val superBound = t.superBound
        if (superBound != null) {
            val lower = if (s is WildcardType) s.superBound else s
            return lower != null && isSubtypeOf(superBound, lower)
        }
        val upper = if (s is WildcardType) (s.extendsBound ?: model.objectType) else s
        return isSubtypeOf(upper, t.extendsBound ?: model.objectType)
    }

    private fun intersectTypes(t1: TypeMirror, t2: TypeMirror): TypeMirror = when {
        isSubtypeOf(t1, t2) -> t1
        isSubtypeOf(t2, t1) -> t2
        else -> KaptIntersectionType(listOf(t1, t2))
    }

    private fun findCorrespondingSupertype(t: KaptDeclaredType, target: Element): KaptDeclaredType? =
        findCorrespondingSupertype(t, target, mutableSetOf())

    private fun findCorrespondingSupertype(t: KaptDeclaredType, target: Element, visited: MutableSet<Element>): KaptDeclaredType? {
        if (t.asElement() == target) return t
        if (!visited.add(t.asElement())) return null
        for (supertype in declaredSupertypes(t)) {
            findCorrespondingSupertype(supertype, target, visited)?.let { return it }
        }
        return null
    }

    private fun declaredSupertypes(t: KaptDeclaredType): List<KaptDeclaredType> {
        val element = t.asElement()
        if (element.kind.isInterface && element.interfaces.isEmpty()) return listOf(model.objectType)
        val declared = listOfNotNull(element.superclassType) + element.interfaces
        if (t.isRaw) return declared.map { erase(it) }
        val map = substitution(t)
        return declared.map { substitute(it, map) }
    }

    private fun substitution(t: KaptDeclaredType): Map<Element, TypeMirror> = buildMap {
        var type: KaptDeclaredType? = t
        while (type != null) {
            val parameters = type.asElement().typeParameters
            if (parameters.size == type.typeArguments.size) parameters.zip(type.typeArguments).toMap(this)
            type = type.enclosingType as? KaptDeclaredType
        }
    }

    private fun substitute(t: TypeMirror, map: Map<Element, TypeMirror>): TypeMirror = if (map.isEmpty()) t else when (t) {
        is TypeVariable -> if (isCaptured(t)) t else map[t.asElement()] ?: t
        is KaptDeclaredType -> substitute(t, map)
        is ArrayType -> KaptArrayType(substitute(t.componentType, map))
        is WildcardType -> KaptWildcardType(t.extendsBound?.let { substitute(it, map) }, t.superBound?.let { substitute(it, map) })
        is IntersectionType -> KaptIntersectionType(t.bounds.map { substitute(it, map) })
        is ExecutableType -> KaptExecutableType(
            t.typeVariables, substitute(t.returnType, map), t.parameterTypes.map { substitute(it, map) },
            substitute(t.receiverType, map), t.thrownTypes.map { substitute(it, map) },
        )
        else -> t
    }

    private fun substitute(t: KaptDeclaredType, map: Map<Element, TypeMirror>): KaptDeclaredType {
        if (map.isEmpty() || t.typeArguments.isEmpty() && t.enclosingType.kind == TypeKind.NONE) return t
        val arguments = t.typeArguments.map { substitute(it, map) }
        return KaptDeclaredType(t.asElement(), arguments, substitute(t.enclosingType, map))
    }

    private fun erase(t: TypeMirror): TypeMirror = when (t) {
        is KaptDeclaredType -> erase(t)
        is TypeVariable -> erase(t.upperBound)
        is IntersectionType -> erase(t.bounds.first())
        is WildcardType -> erase(t.extendsBound ?: model.objectType)
        is ArrayType -> KaptArrayType(erase(t.componentType))
        is ExecutableType -> KaptExecutableType(
            emptyList(), erase(t.returnType), t.parameterTypes.map(::erase), erase(t.receiverType), t.thrownTypes.map(::erase),
        )
        else -> t
    }

    private fun erase(t: KaptDeclaredType): KaptDeclaredType = t.asElement().erasedType

    private fun unboxedTypeOrNull(t: TypeMirror): PrimitiveType? {
        val name = (t as? KaptDeclaredType)?.asElement()?.node?.name ?: return null
        return BOXES.entries.find { it.value == name }?.let { KaptPrimitiveType(it.key) }
    }
}

private val REFERENCE_KINDS = setOf(TypeKind.DECLARED, TypeKind.ARRAY, TypeKind.TYPEVAR, TypeKind.INTERSECTION, TypeKind.ERROR)

private val ARRAY_SUPERTYPES = listOf("java/lang/Object", "java/lang/Cloneable", "java/io/Serializable")

private val BOXES = mapOf(
    TypeKind.BOOLEAN to "java/lang/Boolean", TypeKind.BYTE to "java/lang/Byte", TypeKind.SHORT to "java/lang/Short",
    TypeKind.CHAR to "java/lang/Character", TypeKind.INT to "java/lang/Integer", TypeKind.LONG to "java/lang/Long",
    TypeKind.FLOAT to "java/lang/Float", TypeKind.DOUBLE to "java/lang/Double",
)

private val PRIMITIVE_WIDENING = mapOf(
    TypeKind.BYTE to setOf(TypeKind.SHORT, TypeKind.INT, TypeKind.LONG, TypeKind.FLOAT, TypeKind.DOUBLE),
    TypeKind.SHORT to setOf(TypeKind.INT, TypeKind.LONG, TypeKind.FLOAT, TypeKind.DOUBLE),
    TypeKind.CHAR to setOf(TypeKind.INT, TypeKind.LONG, TypeKind.FLOAT, TypeKind.DOUBLE),
    TypeKind.INT to setOf(TypeKind.LONG, TypeKind.FLOAT, TypeKind.DOUBLE),
    TypeKind.LONG to setOf(TypeKind.FLOAT, TypeKind.DOUBLE),
    TypeKind.FLOAT to setOf(TypeKind.DOUBLE),
)
