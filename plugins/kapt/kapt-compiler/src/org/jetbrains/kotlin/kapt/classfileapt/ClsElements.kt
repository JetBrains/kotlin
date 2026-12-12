/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.TypeReference
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import org.jetbrains.org.objectweb.asm.tree.FieldNode
import org.jetbrains.org.objectweb.asm.tree.InnerClassNode
import org.jetbrains.org.objectweb.asm.tree.MethodNode
import javax.lang.model.element.*
import javax.lang.model.type.DeclaredType
import javax.lang.model.type.TypeMirror

internal data class ClsName(private val value: String) : Name {
    override fun contentEquals(cs: CharSequence?): Boolean = value == cs?.toString()
    override val length: Int get() = value.length
    override fun get(index: Int): Char = value[index]
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = value.subSequence(startIndex, endIndex)
    override fun toString(): String = value
}

/**
 * A list as processors get it from javac, a `com.sun.tools.javac.util.List`: read-only, compared by elements, printed as the elements
 * joined by ",".
 */
internal class ClsList<E>(private val elements: List<E>) : AbstractList<E>() {
    override val size: Int get() = elements.size
    override fun get(index: Int): E = elements[index]
    override fun toString(): String = elements.joinToString(",")
}

internal abstract class ClsElement(val env: ClsEnv) : Element {
    abstract val annotations: List<ClsAnnotationMirror>

    /** The flags javac would have for this element, in JVM access flag bits plus [DEFAULT_FLAG]. */
    abstract val flags: Int

    override fun getAnnotationMirrors(): List<AnnotationMirror> = ClsList(annotations)

    override fun <A : Annotation> getAnnotation(annotationType: Class<A>): A? {
        val mirror = annotations.firstOrNull { it.annotationType.asElement().qualifiedNameString == annotationType.name.replace('$', '.') }
            ?: return null
        return createAnnotationProxy(mirror, annotationType)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <A : Annotation> getAnnotationsByType(annotationType: Class<A>): Array<A> {
        val direct = getAnnotation(annotationType)
        val result: List<A> = if (direct != null) listOf(direct) else {
            // A repeatable annotation written more than once is stored in its container.
            val container = annotationType.getAnnotation(java.lang.annotation.Repeatable::class.java)?.value?.java
            val containerValue = container?.let { getAnnotation(it as Class<Annotation>) }
            if (containerValue != null) {
                (container.getMethod("value").invoke(containerValue) as Array<A>).toList()
            } else emptyList()
        }
        val array = java.lang.reflect.Array.newInstance(annotationType, result.size) as Array<A>
        result.forEachIndexed { index, a -> array[index] = a }
        return array
    }

    override fun getModifiers(): Set<Modifier> {
        val result = java.util.EnumSet.noneOf(Modifier::class.java)
        if (flags and Opcodes.ACC_PUBLIC != 0) result += Modifier.PUBLIC
        if (flags and Opcodes.ACC_PROTECTED != 0) result += Modifier.PROTECTED
        if (flags and Opcodes.ACC_PRIVATE != 0) result += Modifier.PRIVATE
        if (flags and Opcodes.ACC_ABSTRACT != 0) result += Modifier.ABSTRACT
        if (flags and DEFAULT_FLAG != 0) result += Modifier.DEFAULT
        if (flags and Opcodes.ACC_STATIC != 0) result += Modifier.STATIC
        if (flags and Opcodes.ACC_FINAL != 0) result += Modifier.FINAL
        if (flags and Opcodes.ACC_TRANSIENT != 0) result += Modifier.TRANSIENT
        if (flags and Opcodes.ACC_VOLATILE != 0) result += Modifier.VOLATILE
        if (flags and Opcodes.ACC_SYNCHRONIZED != 0) result += Modifier.SYNCHRONIZED
        if (flags and Opcodes.ACC_NATIVE != 0) result += Modifier.NATIVE
        if (flags and Opcodes.ACC_STRICT != 0) result += Modifier.STRICTFP
        if (flags and SEALED_FLAG != 0) SEALED?.let { result += it }
        if (flags and NON_SEALED_FLAG != 0) NON_SEALED?.let { result += it }
        return result
    }

    companion object {
        /** javac's `DEFAULT` flag, kept above the JVM access flags. */
        const val DEFAULT_FLAG = 1 shl 20

        /** javac's `SEALED` and `NON_SEALED`, shown as modifiers by javac 17 and later, which the JDK 8 API lacks. */
        const val SEALED_FLAG = 1 shl 21
        const val NON_SEALED_FLAG = 1 shl 22

        private val SEALED: Modifier? = Modifier.values().firstOrNull { it.name == "SEALED" }
        private val NON_SEALED: Modifier? = Modifier.values().firstOrNull { it.name == "NON_SEALED" }
    }
}

internal val Element?.qualifiedNameString: String?
    get() = (this as? TypeElement)?.qualifiedName?.toString()

/** A package; [isRoot] for javac's root package, the owner of its error classes without a package ([ClsCorrectedTypeResolver]). */
internal class ClsPackageElement(env: ClsEnv, val name: String, private val isRoot: Boolean) : ClsElement(env), PackageElement {
    override val annotations: List<ClsAnnotationMirror> by lazy { if (isRoot) emptyList() else env.packageAnnotations(name) }
    override val flags: Int get() = 0
    private val type = ClsNoType.ofPackage(name)

    override fun asType(): TypeMirror = type
    override fun getKind(): ElementKind = ElementKind.PACKAGE
    override fun getQualifiedName(): Name = ClsName(name)
    override fun getSimpleName(): Name = ClsName(name.substringAfterLast('.'))
    override fun getEnclosedElements(): List<Element> = ClsList(env.packageMembers(name))
    override fun isUnnamed(): Boolean = name.isEmpty() && !isRoot
    override fun getEnclosingElement(): Element? = null
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitPackage(this, p)
    override fun toString(): String = if (isRoot) "" else name.ifEmpty { "unnamed package" }
}

/**
 * A class of the model. [isSource] classes are module classes, shown as javac shows their stubs; the others are library and JDK
 * classes, shown as javac's `ClassReader` shows classfiles. [origin] is what the stub task kept of a module class's origins. [error] is
 * set for javac's class of an error type, which has no classfile: [node] then holds only its flags and flat name.
 */
internal class ClsTypeElement(
    env: ClsEnv,
    node: ClassNode,
    val isSource: Boolean,
    origin: ClsClassOrigin?,
    val bytes: ByteArray?,
    val error: ClsErrorClass?,
) : ClsElement(env), TypeElement {
    var node: ClassNode = node
        private set

    var origin: ClsClassOrigin? = origin
        private set

    /** This class's own entry in its InnerClasses attribute, if it is not top-level. */
    var innerEntry: InnerClassNode? = innerEntryOf(node)
        private set

    private fun innerEntryOf(node: ClassNode): InnerClassNode? = node.innerClasses.firstOrNull { it.name == node.name }

    /**
     * Replaces the class of a generated source entered again in a later round: javac's `Enter` keeps the class symbol and makes the rest
     * anew from the new tree.
     */
    fun reenter(node: ClassNode, origin: ClsClassOrigin) {
        this.node = node
        this.origin = origin
        innerEntry = innerEntryOf(node)
        reset()
    }

    val enclosingClass: ClsTypeElement? get() = resolved.enclosingClass

    /** A non-static nested class. */
    val isInner: Boolean get() = resolved.isInner

    private val simple: String
        get() {
            val entry = innerEntry
            return when {
                error != null -> error.simpleName
                entry == null -> node.name.substringAfterLast('/')
                else -> entry.innerName ?: ""
            }
        }

    private val qualified: String get() = resolved.qualified

    override val flags: Int get() = resolved.flags

    /** A record, as javac 16 and later shows it ([ClsRecords]). */
    val isRecord: Boolean get() = resolved.isRecord

    /** What the class resolves, lazily; [reset] drops it. */
    private inner class Resolved {
        private val element: ClsTypeElement get() = this@ClsTypeElement

        val enclosingClass: ClsTypeElement? by lazy {
            if (error != null) error.owner as? ClsTypeElement else innerEntry?.outerName?.let { env.typeElement(it) }
        }

        val isInner: Boolean by lazy {
            val entry = innerEntry
            if (entry?.outerName == null) return@lazy false
            origin?.let { return@lazy it.isInner }
            val outer = enclosingClass
            entry.access and Opcodes.ACC_STATIC == 0 && outer != null && outer.node.access and Opcodes.ACC_INTERFACE == 0
        }

        val qualified: String by lazy {
            val entry = innerEntry
            when {
                error != null -> error.qualifiedName
                entry == null -> node.name.replace('/', '.')
                entry.outerName == null || entry.innerName == null -> ""
                else -> (enclosingClass?.qualified ?: entry.outerName.replace('/', '.')) + "." + simple
            }
        }

        val flags: Int by lazy { env.classFlags(element) }

        val isRecord: Boolean by lazy { ClsRecords.isRecord(element) }

        val annotations: List<ClsAnnotationMirror> by lazy {
            if (isSource) {
                env.sourceAnnotations(
                    element, node.access, node.visibleAnnotations, node.invisibleAnnotations, override = false,
                    origin?.annotationTypes.orEmpty(), origin?.annotationClassLiterals.orEmpty(),
                    origin?.annotationErrorArguments.orEmpty(), isClass = true,
                )
            }
            else env.rawAnnotations(node.visibleAnnotations, node.invisibleAnnotations)
        }

        val signature: ClassSignature? by lazy { node.signature?.let { SignatureReader(it).classSignature() } }

        val typeParams: List<ClsTypeParameterElement> by lazy {
            val parameters = error?.typeParameterNames?.map { SigTypeParameter(it, emptyList()) } ?: signature?.typeParameters.orEmpty()
            parameters.map { ClsTypeParameterElement(env, element, it) }
        }

        val superclassType: TypeMirror by lazy {
            val origin = origin
            // With correctErrorTypes, the stub's supertypes if the converter corrected them.
            if (origin?.interfaces != null) {
                origin.superclass?.let { return@lazy env.correctedTypes.supertype(it, element, isInterface = false) }
            }
            val fromClassfile = when {
                node.access and Opcodes.ACC_INTERFACE != 0 -> ClsNoType.NONE
                node.superName == null -> ClsNoType.NONE
                else -> env.classTypeAnnotations(
                    signature?.superclass?.let { env.typeOf(it, element) } ?: env.typeOfInternalName(node.superName), element,
                    TypeReference.newSuperTypeReference(-1).value,
                )
            }
            // A stub without `extends` has Object where the classfile has a superclass javac does not find.
            val isNonExistent = fromClassfile is ClsDeclaredType && fromClassfile.element.node.name == ClsEnv.NON_EXISTENT_CLASS
            if (origin?.interfaces != null && isNonExistent) env.objectType() else fromClassfile
        }

        val interfaceTypes: List<TypeMirror> by lazy {
            origin?.interfaces?.let { interfaces ->
                return@lazy interfaces.map { env.correctedTypes.supertype(it, element, isInterface = true) }
            }
            val fromSignature = signature?.interfaces
            val types = if (fromSignature != null) fromSignature.map { env.typeOf(it, element) }
            else node.interfaces.map { env.typeOfInternalName(it) }
            types.mapIndexed { index, type -> env.classTypeAnnotations(type, element, TypeReference.newSuperTypeReference(index).value) }
        }

        val typesSuperclass: TypeMirror by lazy {
            val origin = origin
            val text = origin?.superclass?.takeIf { origin.interfaces != null } ?: return@lazy superclassType
            env.correctedTypes.attributedSupertype(text, element)
        }

        val typesInterfaces: List<TypeMirror> by lazy {
            if (origin?.interfaces == null) interfaceTypes else interfaceTypes.filter { it !is ClsErrorType }
        }

        val members: List<ClsElement> by lazy { env.members(element) }

        val recordComponents: List<Element> by lazy { if (isRecord) ClsRecords.components(element, members) else emptyList() }

        val type: DeclaredType by lazy {
            if (error != null) return@lazy ClsErrorType(qualified, element, typeParams.map { it.asType() }, null)
            val outer = if (isInner) enclosingClass?.asType() ?: ClsNoType.NONE else ClsNoType.NONE
            ClsDeclaredType(element, typeParams.map { it.asType() }, outer)
        }
    }

    private var resolved = Resolved()

    /**
     * Drops what the class resolved: its annotations, type parameters, supertypes and members, as javac's re-entry of a source class
     * in a new round makes them anew (`JavacProcessingEnvironment.Round`). The class keeps its identity, names and flags.
     */
    fun reset() {
        resolved = Resolved()
    }

    override val annotations: List<ClsAnnotationMirror> get() = resolved.annotations

    private val typeParams: List<ClsTypeParameterElement> get() = resolved.typeParams

    /**
     * The superclass javac's `Types` sees: [getSuperclass], but where the converter corrected the supertypes, javac keeps a superclass it
     * does not find as `Attr` makes it, not as `TypeEnter.modelMissingTypes` shows it.
     */
    val typesSuperclass: TypeMirror get() = resolved.typesSuperclass

    /** The interfaces javac's `Types` sees: [getInterfaces], without those javac does not find where the converter corrected them. */
    val typesInterfaces: List<TypeMirror> get() = resolved.typesInterfaces

    val members: List<ClsElement> get() = resolved.members

    override fun asType(): DeclaredType = resolved.type

    override fun getKind(): ElementKind = when {
        isRecord -> ClsRecords.RECORD!!
        node.access and Opcodes.ACC_ANNOTATION != 0 -> ElementKind.ANNOTATION_TYPE
        node.access and Opcodes.ACC_INTERFACE != 0 -> ElementKind.INTERFACE
        node.access and Opcodes.ACC_ENUM != 0 && node.superName == "java/lang/Enum" -> ElementKind.ENUM
        else -> ElementKind.CLASS
    }

    // javac puts the record components first (`ClassSymbol.getEnclosedElements`).
    override fun getEnclosedElements(): List<Element> = ClsList(resolved.recordComponents + members)

    /** `TypeElement.getRecordComponents` of JDK 16, which the JDK 8 API the model is compiled against lacks. */
    @Suppress("unused")
    fun getRecordComponents(): List<Element> = ClsList(resolved.recordComponents)
    override fun getNestingKind(): NestingKind {
        val entry = innerEntry
        return when {
            error != null -> if (error.owner is PackageElement) NestingKind.TOP_LEVEL else NestingKind.MEMBER
            entry == null -> NestingKind.TOP_LEVEL
            entry.outerName != null -> NestingKind.MEMBER
            entry.innerName == null -> NestingKind.ANONYMOUS
            else -> NestingKind.LOCAL
        }
    }

    override fun getQualifiedName(): Name = ClsName(qualified)
    override fun getSimpleName(): Name = ClsName(simple)
    override fun getSuperclass(): TypeMirror = resolved.superclassType
    override fun getInterfaces(): List<TypeMirror> = ClsList(resolved.interfaceTypes)
    override fun getTypeParameters(): List<ClsTypeParameterElement> = ClsList(typeParams)
    override fun getEnclosingElement(): Element = error?.owner ?: enclosingClass ?: env.packageElement(packageName)
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitType(this, p)
    override fun toString(): String = qualified.ifEmpty { simple }

    val packageName: String get() = node.name.substringBeforeLast('/', "").replace('/', '.')

    fun typeVariable(name: String): ClsTypeParameterElement? =
        typeParams.firstOrNull { it.name == name } ?: enclosingClass?.typeVariable(name)
}

internal class ClsTypeParameterElement(
    env: ClsEnv,
    private val generic: ClsElement,
    private val parameter: SigTypeParameter,
) : ClsElement(env), TypeParameterElement {
    val name: String get() = parameter.name
    override val annotations: List<ClsAnnotationMirror> by lazy { env.typeParameterAnnotations(this) }
    override val flags: Int get() = 0

    private val variable = ClsTypeVariable(this)

    val declaredBounds: List<TypeMirror> by lazy {
        val bounds = parameter.bounds.map { env.typeOf(it, generic) }
        // A bound's index counts the class bound, which an interface-only list lacks (JVMS 4.7.20.1).
        val first = if ((bounds.firstOrNull() as? ClsDeclaredType)?.element?.kind == ElementKind.INTERFACE) 1 else 0
        val index = (generic as? ClsTypeElement)?.typeParameters?.indexOf(this)
            ?: (generic as ClsExecutableElement).typeParameters.indexOf(this)
        bounds.mapIndexed { i, bound ->
            when (generic) {
                is ClsTypeElement -> env.classTypeAnnotations(
                    bound, generic,
                    TypeReference.newTypeParameterBoundReference(TypeReference.CLASS_TYPE_PARAMETER_BOUND, index, i + first).value,
                )
                is ClsExecutableElement -> env.methodTypeAnnotations(
                    bound, generic.method,
                    TypeReference.newTypeParameterBoundReference(TypeReference.METHOD_TYPE_PARAMETER_BOUND, index, i + first).value,
                    generic.owner,
                )
                else -> bound
            }
        }
    }

    override fun asType(): ClsTypeVariable = variable
    override fun getKind(): ElementKind = ElementKind.TYPE_PARAMETER
    override fun getGenericElement(): Element = generic
    override fun getBounds(): List<TypeMirror> = ClsList(declaredBounds.ifEmpty { listOf(env.objectType()) })
    override fun getEnclosingElement(): Element = generic
    override fun getEnclosedElements(): List<Element> = ClsList(emptyList())
    override fun getSimpleName(): Name = ClsName(parameter.name)
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitTypeParameter(this, p)
    override fun toString(): String = parameter.name
}

internal class ClsExecutableElement(
    env: ClsEnv,
    val owner: ClsTypeElement,
    val method: MethodNode,
    override val flags: Int,
    override val annotations: List<ClsAnnotationMirror>,
    private val signature: MethodSignature?,
    private val parametersProvider: (ClsExecutableElement) -> List<ClsVariableElement>,
    private val isVarargs: Boolean,
    val origin: ClsMethodOrigin?,
) : ClsElement(env), ExecutableElement {
    private val typeParams: List<ClsTypeParameterElement> by lazy {
        signature?.typeParameters.orEmpty().map { ClsTypeParameterElement(env, this, it) }
    }

    private val params: List<ClsVariableElement> by lazy { parametersProvider(this) }

    private val returnTypeMirror: TypeMirror by lazy {
        when {
            method.name == "<init>" -> ClsNoType.VOID
            // With correctErrorTypes, the stub's return type if the converter corrected a type of the method.
            origin?.returnType != null -> env.correctedTypes.memberType(origin.returnType, this, flags and Opcodes.ACC_STATIC != 0)
            else -> env.methodTypeAnnotations(
                signature?.returnType?.let { env.typeOf(it, this) } ?: env.typeOfDescriptor(method.desc.substringAfter(')'), this),
                method, TypeReference.newTypeReference(TypeReference.METHOD_RETURN).value, owner,
            )
        }
    }

    private val thrown: List<TypeMirror> by lazy {
        val fromSignature = signature?.exceptions?.takeIf { it.isNotEmpty() }
        val types = fromSignature?.map { env.typeOf(it, this) } ?: method.exceptions.orEmpty().map { env.typeOfInternalName(it) }
        types.mapIndexed { index, type -> env.methodTypeAnnotations(type, method, TypeReference.newExceptionReference(index).value, owner) }
    }

    private val type: ClsExecutableType by lazy {
        ClsExecutableType(typeParams.map { it.asType() }, params.map { it.asType() }, returnTypeMirror, thrown)
    }

    fun typeVariable(name: String): ClsTypeParameterElement? = typeParams.firstOrNull { it.name == name } ?: owner.typeVariable(name)

    override fun asType(): ClsExecutableType = type
    override fun getKind(): ElementKind = when (method.name) {
        "<init>" -> ElementKind.CONSTRUCTOR
        "<clinit>" -> ElementKind.STATIC_INIT
        else -> ElementKind.METHOD
    }

    override fun getTypeParameters(): List<TypeParameterElement> = ClsList(typeParams)
    override fun getReturnType(): TypeMirror = returnTypeMirror
    override fun getParameters(): List<VariableElement> = ClsList(params)
    override fun getReceiverType(): TypeMirror = ClsNoType.NONE
    override fun isVarArgs(): Boolean = isVarargs
    override fun isDefault(): Boolean = flags and DEFAULT_FLAG != 0
    override fun getThrownTypes(): List<TypeMirror> = ClsList(thrown)
    override fun getDefaultValue(): AnnotationValue? = method.annotationDefault?.let { value ->
        env.annotationValue(value, returnTypeMirror)
    }

    override fun getSimpleName(): Name = ClsName(method.name)
    override fun getEnclosingElement(): Element = owner
    override fun getEnclosedElements(): List<Element> = ClsList(emptyList())
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitExecutable(this, p)

    override fun toString(): String = buildString {
        if (typeParams.isNotEmpty()) typeParams.joinTo(this, ",", "<", ">")
        append(if (method.name == "<init>") owner.simpleName else method.name)
        params.joinTo(this, ",", "(", ")") { param ->
            val t = param.asType()
            if (isVarargs && param === params.last() && t is ClsArrayType) "${t.componentType}..." else t.toString()
        }
    }
}

internal class ClsVariableElement(
    env: ClsEnv,
    private val enclosing: Element,
    private val name: String,
    private val kind: ElementKind,
    override val flags: Int,
    override val annotations: List<ClsAnnotationMirror>,
    typeProvider: () -> TypeMirror,
    private val constant: Any?,
    val field: FieldNode?,
) : ClsElement(env), VariableElement {
    private val type: TypeMirror by lazy(typeProvider)

    override fun asType(): TypeMirror = type
    override fun getKind(): ElementKind = kind
    override fun getConstantValue(): Any? = constant
    override fun getSimpleName(): Name = ClsName(name)
    override fun getEnclosingElement(): Element = enclosing
    override fun getEnclosedElements(): List<Element> = ClsList(emptyList())
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitVariable(this, p)
    override fun toString(): String = name
}
