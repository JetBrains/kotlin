/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.org.objectweb.asm.Opcodes
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import javax.lang.model.element.*
import javax.lang.model.type.TypeMirror

/**
 * Records as javac 16 and later shows them: the record class of a classfile, and the `record` the direct stub converter writes for a
 * `@JvmRecord` class (`convertRecord`). The model is compiled against the JDK 8 API, which has neither `ElementKind.RECORD` nor
 * `RecordComponentElement`; they are looked up at run time, and a record component is a proxy of that interface over [ClsRecordComponent].
 */
internal object ClsRecords {
    private val recordComponentInterface: Class<*>? =
        if (ClsEnv.JAVAC_VERSION >= 16) Class.forName("javax.lang.model.element.RecordComponentElement") else null

    val RECORD: ElementKind? = recordComponentInterface?.let { ElementKind.valueOf("RECORD") }
    val RECORD_COMPONENT: ElementKind? = recordComponentInterface?.let { ElementKind.valueOf("RECORD_COMPONENT") }

    private val visitRecordComponent: Method? =
        recordComponentInterface?.let { ElementVisitor::class.java.getMethod("visitRecordComponent", it, Any::class.java) }

    /** Whether javac shows [element] as a record. */
    fun isRecord(element: ClsTypeElement): Boolean {
        if (recordComponentInterface == null || element.error != null) return false
        val node = element.node
        val components = node.recordComponents ?: return false
        if (node.access and Opcodes.ACC_RECORD == 0) return false
        if (!element.isSource) return true
        // The converter writes a record only if Java would accept it (`convertRecord`): a canonical constructor at least as accessible as
        // the class, a public accessor and an instance field per component.
        val canonical = node.methods.find { it.name == "<init>" && it.desc == canonicalDescriptor(element) } ?: return false
        if (accessRank(canonical.access) < accessRank(element.flags)) return false
        return components.all { component ->
            node.methods.any {
                it.name == component.name && it.desc == "()" + component.descriptor &&
                        it.access and Opcodes.ACC_PUBLIC != 0 && it.access and Opcodes.ACC_STATIC == 0
            } && node.fields.any { it.name == component.name && it.access and Opcodes.ACC_STATIC == 0 }
        }
    }

    fun canonicalDescriptor(element: ClsTypeElement): String? =
        element.node.recordComponents?.joinToString("", "(", ")V") { it.descriptor }

    private fun accessRank(access: Int): Int = when {
        access and Opcodes.ACC_PUBLIC != 0 -> 3
        access and Opcodes.ACC_PROTECTED != 0 -> 2
        access and Opcodes.ACC_PRIVATE != 0 -> 0
        else -> 1
    }

    /**
     * The record components of [record] (`ClassSymbol.getRecordComponents`), [members] being its members: the type and the annotations
     * of each component's field, the accessor of its name.
     */
    fun components(record: ClsTypeElement, members: List<ClsElement>): List<Element> {
        val anInterface = recordComponentInterface ?: return emptyList()
        return record.node.recordComponents.orEmpty().mapNotNull { component ->
            val field = members.firstOrNull {
                it is ClsVariableElement && it.kind == ElementKind.FIELD && it.simpleName.contentEquals(component.name)
            } ?: return@mapNotNull null
            val accessor = members.firstOrNull {
                it is ClsExecutableElement && it.simpleName.contentEquals(component.name) && it.method.desc == "()" + component.descriptor
            }
            // A generated record has its header's annotations that apply to a record component on the component (javac's `TypeEnter`).
            val annotations = if (record.env.isGenerated(record)) {
                record.env.sourceAnnotations(
                    record, 0, component.visibleAnnotations, component.invisibleAnnotations, override = false, emptyList(), emptyList(),
                    emptyList(), isClass = false,
                )
            } else componentAnnotations(field)
            val delegate = ClsRecordComponent(record.env, record, component.name, field.asType(), annotations, accessor)
            // javac's record component is a `VarSymbol`, so a `VariableElement` too.
            Proxy.newProxyInstance(anInterface.classLoader, arrayOf(anInterface, VariableElement::class.java), delegate.handler) as Element
        }
    }

    /**
     * The annotations javac puts on a record component (`TypeEnter`): those of the record's header, the field's, that apply to a record
     * component, which an annotation class without `@Target` does.
     */
    private fun componentAnnotations(field: ClsElement): List<ClsAnnotationMirror> = field.annotations.filter { mirror ->
        val target = mirror.annotationType.asElement().annotationMirrors.firstOrNull {
            it.annotationType.asElement().qualifiedNameString == "java.lang.annotation.Target"
        } ?: return@filter true
        val targets = target.elementValues.values.firstOrNull()?.value as? List<*> ?: return@filter false
        targets.any { (((it as AnnotationValue).value) as? VariableElement)?.simpleName?.contentEquals("RECORD_COMPONENT") == true }
    }

    /** javac's `RecordComponent`: a public variable of the record; processors get it through a `RecordComponentElement` proxy. */
    private class ClsRecordComponent(
        env: ClsEnv,
        private val record: ClsTypeElement,
        private val name: String,
        private val type: TypeMirror,
        override val annotations: List<ClsAnnotationMirror>,
        private val accessor: ClsElement?,
    ) : ClsElement(env), VariableElement {
        override fun getConstantValue(): Any? = null
        override val flags: Int get() = Opcodes.ACC_PUBLIC
        override fun asType(): TypeMirror = type
        override fun getKind(): ElementKind = RECORD_COMPONENT!!
        override fun getSimpleName(): Name = ClsName(name)
        override fun getEnclosingElement(): Element = record
        override fun getEnclosedElements(): List<Element> = ClsList(emptyList())
        override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = error("Visited through its proxy")
        override fun toString(): String = name

        val handler = InvocationHandler { proxy, method, args ->
            when (method.name) {
                "accept" -> visitRecordComponent!!.invoke(args[0], proxy, args[1])
                "getAccessor" -> accessor
                "equals" -> proxy === args[0]
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> toString()
                // RecordComponentElement redeclares some of Element's methods, which this class implements as Element's.
                else -> (
                    if (method.declaringClass.isInstance(this)) method
                    else Element::class.java.getMethod(method.name, *method.parameterTypes)
                ).invoke(this, *args.orEmpty())
            }
        }
    }
}
