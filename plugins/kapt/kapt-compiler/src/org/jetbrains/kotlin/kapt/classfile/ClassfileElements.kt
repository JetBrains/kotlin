/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import org.jetbrains.kotlin.name.FqName
import java.io.Writer
import javax.lang.model.element.*
import javax.lang.model.type.DeclaredType
import javax.lang.model.type.ExecutableType
import javax.lang.model.util.ElementFilter
import javax.lang.model.util.Elements

internal class ClassfileElements(private val model: ClassfileModel) : Elements {
    private val types get() = model.types

    override fun getPackageElement(name: CharSequence): PackageElement? = model.packageElement(FqName(name.toString()))

    /** Tries each package prefix, longest first, with the rest as nested class names: `java.util.Map.Entry` is `java/util/Map$Entry`. */
    override fun getTypeElement(name: CharSequence): TypeElement? {
        val parts = name.split('.')
        if (parts.any { it.isEmpty() }) return null
        for (packageSize in parts.size - 1 downTo 0) {
            val packagePrefix = parts.take(packageSize).joinToString("") { "$it/" }
            val element = model.typeElement(packagePrefix + parts.drop(packageSize).joinToString("$")) ?: continue
            if (element.qualifiedName.contentEquals(name)) return element
        }
        return null
    }

    override fun getElementValuesWithDefaults(a: AnnotationMirror): Map<ExecutableElement, AnnotationValue> = buildMap {
        for (method in ElementFilter.methodsIn(a.annotationType.asElement().enclosedElements)) {
            (a.elementValues[method] ?: method.defaultValue)?.let { put(method, it) }
        }
    }

    /** Classfiles have no doc comments. */
    override fun getDocComment(e: Element): String? = null

    override fun isDeprecated(e: Element): Boolean = (e as KaptElement).isDeprecated

    override fun getBinaryName(type: TypeElement): Name = KaptName((type as KaptTypeElement).binaryName)

    override fun getPackageOf(e: Element): PackageElement {
        var element = e
        while (element !is PackageElement) element = element.enclosingElement
        return element
    }

    /**
     * The class's own members and constructors, then the members it inherits from superclasses, then from interfaces, skipping
     * those that another member overrides or hides.
     */
    override fun getAllMembers(type: TypeElement): List<Element> {
        val members = type.enclosedElements.toMutableList()
        val superclasses = generateSequence(superclassElement(type)) { superclassElement(it) }.toList()
        val interfaces = mutableSetOf<TypeElement>()
        var next = (listOf(type) + superclasses).flatMap(::interfaceElements)
        while (next.isNotEmpty()) {
            next = next.filter(interfaces::add).flatMap(::interfaceElements)
        }
        for (supertype in superclasses + interfaces) {
            supertype.enclosedElements.filterTo(members) { isInherited(it, supertype, type) }
        }
        val declaring = type.asType() as DeclaredType
        return members.filter { member -> members.none { isOverriddenOrHidden(member, it, declaring) } }
    }

    /** The element's own annotations, then the `@Inherited` annotations of its superclasses, except where one of that type is listed. */
    override fun getAllAnnotationMirrors(e: Element): List<KaptAnnotationMirror> {
        val result = (e as KaptElement).annotationMirrors.toMutableList()
        var superclass = superclassElement(e)
        while (superclass != null) {
            for (mirror in superclass.annotationMirrors) {
                val annotationType = mirror.annotationType.asElement()
                val inherited = annotationType.annotationMirrors.any { it.binaryName == "java.lang.annotation.Inherited" }
                if (inherited && result.none { it.annotationType.asElement() == annotationType }) {
                    result += mirror
                }
            }
            superclass = superclassElement(superclass)
        }
        return result
    }

    /** Whether a field, static method or member class of a subclass hides one with the same name, and for methods the same parameters. */
    override fun hides(hider: Element, hidden: Element): Boolean {
        if (!hider.simpleName.contentEquals(hidden.simpleName)) return false
        val category = category(hider) ?: return false
        if (category != category(hidden)) return false
        if (hider.kind == ElementKind.METHOD &&
            (Modifier.STATIC !in hider.modifiers ||
                    !types.isSubsignature(hider.asType() as ExecutableType, hidden.asType() as ExecutableType))
        ) return false
        val hiderClass = hider.enclosingElement as? TypeElement ?: return false
        val hiddenClass = hidden.enclosingElement as? TypeElement ?: return false
        return hiderClass != hiddenClass && isSubclass(hiderClass, hiddenClass) && isAccessible(hidden, hiderClass)
    }

    /** Whether an instance method overrides one of a supertype, comparing their signatures as members of [type]. */
    override fun overrides(subMember: ExecutableElement, superMember: ExecutableElement, type: TypeElement): Boolean {
        if (subMember.kind != ElementKind.METHOD || superMember.kind != ElementKind.METHOD) return false
        if (!subMember.simpleName.contentEquals(superMember.simpleName)) return false
        if (Modifier.STATIC in subMember.modifiers || Modifier.STATIC in superMember.modifiers ||
            Modifier.PRIVATE in superMember.modifiers
        ) return false
        val subClass = subMember.enclosingElement as TypeElement
        val superClass = superMember.enclosingElement as TypeElement
        if (subClass == superClass || isSubclass(superClass, subClass)) return false
        if (!isSubclass(type, subClass) || !isSubclass(type, superClass) ||
            !isAccessible(superMember, subClass)
        ) return false
        val declaring = type.asType() as DeclaredType
        return types.isSubsignature(
            types.asMemberOf(declaring, subMember) as ExecutableType,
            types.asMemberOf(declaring, superMember) as ExecutableType,
        )
    }

    override fun getConstantExpression(value: Any): String = constantExpression(value)

    override fun printElements(w: Writer, vararg elements: Element) {
        for (element in elements) w.write("$element\n")
        w.flush()
    }

    override fun getName(cs: CharSequence): Name = KaptName(cs.toString())

    /** An interface with one abstract method besides the public methods of Object; inherited ones with the same signature count as one. */
    override fun isFunctionalInterface(type: TypeElement): Boolean {
        if (type.kind != ElementKind.INTERFACE) return false
        val objectMethods =
            ElementFilter.methodsIn(model.objectType.asElement().enclosedElements).filter { Modifier.PUBLIC in it.modifiers }
        val abstractMethods = ElementFilter.methodsIn(getAllMembers(type)).filter { method ->
            Modifier.ABSTRACT in method.modifiers && objectMethods.none {
                it.simpleName == method.simpleName && types.isSubsignature(method.asType() as ExecutableType, it.asType() as ExecutableType)
            }
        }
        val declaring = type.asType() as DeclaredType
        return abstractMethods.any { method ->
            val signature = types.asMemberOf(declaring, method) as ExecutableType
            abstractMethods.all {
                it.simpleName == method.simpleName && types.isSubsignature(signature, types.asMemberOf(declaring, it) as ExecutableType)
            }
        }
    }

    private fun interfaceElements(type: TypeElement): List<KaptTypeElement> = (type as KaptTypeElement).interfaces.map { it.asElement() }

    private fun isInherited(member: Element, supertype: TypeElement, type: TypeElement): Boolean = when {
        member.kind == ElementKind.CONSTRUCTOR || Modifier.PRIVATE in member.modifiers -> false
        // Static interface methods are not inherited.
        supertype.kind.isInterface && member.kind == ElementKind.METHOD && Modifier.STATIC in member.modifiers -> false
        else -> isAccessible(member, type)
    }

    private fun isOverriddenOrHidden(member: Element, by: Element, declaring: DeclaredType): Boolean {
        if (!by.simpleName.contentEquals(member.simpleName) || category(by) != category(member)) return false
        val memberClass = member.enclosingElement as TypeElement
        val byClass = by.enclosingElement as TypeElement
        // A concrete method inherited from a superclass also overrides one of an unrelated interface.
        val concreteOverInterface =
            member.kind == ElementKind.METHOD && byClass.kind.isClass && memberClass.kind.isInterface && Modifier.ABSTRACT !in by.modifiers
        if (byClass == memberClass || !isSubclass(byClass, memberClass) && !concreteOverInterface) return false
        if (member.kind != ElementKind.METHOD) return true
        return types.isSubsignature(
            types.asMemberOf(declaring, by) as ExecutableType,
            types.asMemberOf(declaring, member) as ExecutableType,
        )
    }

    // An interface is a subtype of Object, but inherits nothing from it.
    private fun isSubclass(sub: TypeElement, sup: TypeElement) =
        !(sub.kind.isInterface && sup.kind.isClass) && types.isSubtype(types.erasure(sub.asType()), types.erasure(sup.asType()))

    private fun isAccessible(member: Element, from: TypeElement): Boolean {
        val modifiers = member.modifiers
        return when {
            Modifier.PRIVATE in modifiers -> false
            Modifier.PUBLIC in modifiers || Modifier.PROTECTED in modifiers -> true
            else -> getPackageOf(member) == getPackageOf(from)
        }
    }

    private fun category(e: Element): ElementKind? = when {
        e.kind == ElementKind.FIELD || e.kind == ElementKind.ENUM_CONSTANT -> ElementKind.FIELD
        e.kind == ElementKind.METHOD -> ElementKind.METHOD
        e.kind.isClass || e.kind.isInterface -> ElementKind.CLASS
        else -> null
    }
}
