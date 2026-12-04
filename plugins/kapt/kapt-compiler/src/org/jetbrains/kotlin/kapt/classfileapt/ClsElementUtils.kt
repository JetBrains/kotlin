/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.org.objectweb.asm.Opcodes
import java.io.Writer
import javax.lang.model.element.*
import javax.lang.model.type.DeclaredType
import javax.lang.model.util.Elements

/** `javax.lang.model.util.Elements` over the model, following javac's `JavacElements`. */
internal class ClsElementUtils(private val env: ClsEnv, private val types: ClsTypes) : Elements {
    override fun getPackageElement(name: CharSequence): PackageElement? {
        val string = name.toString()
        if (string.isNotEmpty() && !env.packageExists(string)) return null
        return env.packageElement(string)
    }

    override fun getTypeElement(name: CharSequence): TypeElement? = env.typeElementByCanonicalName(name.toString())

    override fun getElementValuesWithDefaults(a: AnnotationMirror): Map<out ExecutableElement, AnnotationValue> =
        (a as ClsAnnotationMirror).valuesWithDefaults()

    override fun getDocComment(e: Element): String? = env.docComment(e)

    override fun isDeprecated(e: Element): Boolean {
        val access = when (e) {
            is ClsTypeElement -> e.node.access
            is ClsExecutableElement -> e.method.access
            is ClsVariableElement -> e.field?.access ?: 0
            else -> 0
        }
        if (access and Opcodes.ACC_DEPRECATED != 0) return true
        return e.annotationMirrors.any { it.annotationType.asElement().qualifiedNameString == "java.lang.Deprecated" }
    }

    override fun getBinaryName(type: TypeElement): Name = ClsName((type as ClsTypeElement).node.name.replace('/', '.'))

    override fun getPackageOf(e: Element): PackageElement {
        var current: Element? = e
        while (current != null && current !is PackageElement) current = current.enclosingElement
        return current as PackageElement
    }

    override fun getAllMembers(type: TypeElement): List<Element> {
        val origin = type as ClsTypeElement
        val result = ArrayList<Element>(origin.members)
        val seen = HashSet<TypeElement>()
        fun visit(t: DeclaredType) {
            val element = t.asElement() as? ClsTypeElement ?: return
            if (!seen.add(element)) return
            if (element !== origin) {
                for (member in element.members) {
                    val kind = member.kind
                    if (kind == ElementKind.CONSTRUCTOR || kind == ElementKind.STATIC_INIT || kind == ElementKind.INSTANCE_INIT) continue
                    if (!isInheritedIn(member, origin)) continue
                    val overridden = member is ExecutableElement && result.any { rider ->
                        rider is ExecutableElement && rider.simpleName == member.simpleName && overrides(rider, member, origin)
                    }
                    if (overridden) continue
                    val hidden = member !is ExecutableElement && result.any { it.kind == member.kind && it.simpleName == member.simpleName }
                    if (hidden) continue
                    result += member
                }
            }
            for (supertype in types.supertypesOf(t as? ClsDeclaredType ?: return)) {
                (supertype as? DeclaredType)?.let(::visit)
            }
        }
        visit(origin.asType())
        return result
    }

    private fun isInheritedIn(member: Element, origin: ClsTypeElement): Boolean {
        val modifiers = member.modifiers
        return when {
            Modifier.PRIVATE in modifiers -> false
            Modifier.PUBLIC in modifiers || Modifier.PROTECTED in modifiers -> true
            else -> getPackageOf(member) == getPackageOf(origin)
        }
    }

    override fun getAllAnnotationMirrors(e: Element): List<AnnotationMirror> {
        val result = ArrayList<AnnotationMirror>(e.annotationMirrors)
        if (e !is ClsTypeElement) return result
        var superclass = e.superclass as? ClsDeclaredType
        while (superclass != null) {
            for (mirror in superclass.element.annotationMirrors) {
                val annotationType = mirror.annotationType.asElement()
                val inherited = annotationType.annotationMirrors.any {
                    it.annotationType.asElement().qualifiedNameString == "java.lang.annotation.Inherited"
                }
                if (inherited && result.none { it.annotationType.asElement() === annotationType }) result += mirror
            }
            superclass = superclass.element.superclass as? ClsDeclaredType
        }
        return result
    }

    override fun hides(hider: Element, hidden: Element): Boolean {
        if (hider === hidden || hider.kind != hidden.kind || hider.simpleName != hidden.simpleName) return false
        if (hider is ExecutableElement && hidden is ExecutableElement) {
            val staticSubsignature = Modifier.STATIC in hider.modifiers &&
                    types.isSubsignature(hider.asType() as ClsExecutableType, hidden.asType() as ClsExecutableType)
            if (!staticSubsignature) return false
        }
        val hiderClass = hider.enclosingElement as? ClsTypeElement ?: return false
        val hiddenClass = hidden.enclosingElement as? ClsTypeElement ?: return false
        return hiderClass !== hiddenClass && types.asSuper(hiderClass.asType(), hiddenClass) != null && isInheritedIn(hidden, hiderClass)
    }

    /** javac's `JavacElements.overrides` and `MethodSymbol.overrides`, without checking return types. */
    override fun overrides(overrider: ExecutableElement, overridden: ExecutableElement, type: TypeElement): Boolean {
        if (overrider === overridden || overrider.simpleName != overridden.simpleName) return false
        if (overrider.kind != ElementKind.METHOD || overridden.kind != ElementKind.METHOD) return false
        if (Modifier.STATIC in overrider.modifiers) return false
        val origin = type as ClsTypeElement
        val riderOwner = overrider.enclosingElement as ClsTypeElement
        val rideeOwner = overridden.enclosingElement as ClsTypeElement
        if (!isMemberOf(overridden, rideeOwner, origin)) return false

        if (isOverridableIn(overridden, riderOwner) && types.asSuper(riderOwner.asType(), rideeOwner) != null) {
            val mt = types.asMemberOf(riderOwner.asType(), overrider) as ClsExecutableType
            val ot = types.asMemberOf(riderOwner.asType(), overridden) as ClsExecutableType
            if (types.isSubsignature(mt, ot)) return true
        }
        val riderAbstract = Modifier.ABSTRACT in overrider.modifiers
        val rideeConcrete = Modifier.ABSTRACT !in overridden.modifiers && Modifier.DEFAULT !in overridden.modifiers
        if (riderAbstract || rideeConcrete || !isOverridableIn(overridden, origin)) return false
        if (!isMemberOf(overrider, riderOwner, origin)) return false
        val mt = types.asMemberOf(origin.asType(), overrider) as ClsExecutableType
        val ot = types.asMemberOf(origin.asType(), overridden) as ClsExecutableType
        return types.isSubsignature(mt, ot)
    }

    private fun isMemberOf(member: Element, owner: ClsTypeElement, origin: ClsTypeElement): Boolean =
        owner === origin || types.asSuper(origin.asType(), owner) != null && isInheritedIn(member, origin)

    private fun isOverridableIn(method: Element, origin: ClsTypeElement): Boolean {
        val modifiers = method.modifiers
        return when {
            Modifier.PRIVATE in modifiers -> false
            Modifier.PUBLIC in modifiers -> Modifier.STATIC !in modifiers || origin.kind != ElementKind.INTERFACE
            Modifier.PROTECTED in modifiers -> origin.kind != ElementKind.INTERFACE
            else -> getPackageOf(method) == getPackageOf(origin) && origin.kind != ElementKind.INTERFACE
        }
    }

    override fun getConstantExpression(value: Any): String = ClsAnnotationValue(value).toString()

    override fun printElements(w: Writer, vararg elements: Element) {
        for (element in elements) w.write(element.toString() + "\n")
        w.flush()
    }

    override fun getName(cs: CharSequence): Name = ClsName(cs.toString())

    /**
     * `Elements.isCanonicalConstructor` of JDK 20, which the JDK 8 API the model is compiled against lacks: javac's `RECORD` flag of a
     * method. A stub of a record declares its canonical constructor, which javac flags; javac's `ClassReader` flags no method. A generated
     * record carries the flags of its methods, its implicit `toString`, `hashCode` and `equals` included ([ClsGeneratedSources]).
     */
    @Suppress("unused")
    fun isCanonicalConstructor(e: ExecutableElement): Boolean {
        val method = e as? ClsExecutableElement ?: return false
        val owner = method.owner
        return when {
            env.isGenerated(owner) -> method.method.access and Opcodes.ACC_RECORD != 0
            owner.isSource ->
                owner.isRecord && method.kind == ElementKind.CONSTRUCTOR && method.method.desc == ClsRecords.canonicalDescriptor(owner)
            else -> false
        }
    }

    /** `Elements.isCompactConstructor` of JDK 20: javac's `COMPACT_RECORD_CONSTRUCTOR` flag, which only a generated record carries here. */
    @Suppress("unused")
    fun isCompactConstructor(e: ExecutableElement): Boolean {
        val method = e as? ClsExecutableElement ?: return false
        return env.isGenerated(method.owner) && method.method.access and Opcodes.ACC_MANDATED != 0
    }

    override fun isFunctionalInterface(type: TypeElement): Boolean {
        if (type.kind != ElementKind.INTERFACE) return false
        val abstractMethods = getAllMembers(type).filter {
            it.kind == ElementKind.METHOD && Modifier.ABSTRACT in it.modifiers &&
                    (it.enclosingElement as TypeElement).qualifiedName.toString() != "java.lang.Object"
        }
        return abstractMethods.size == 1
    }
}
