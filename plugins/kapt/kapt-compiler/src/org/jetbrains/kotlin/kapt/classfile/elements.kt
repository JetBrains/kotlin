/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import org.jetbrains.kotlin.kapt.util.isSynthetic
import org.jetbrains.kotlin.kapt.util.isTopLevel
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name as KotlinName
import org.jetbrains.kotlin.resolve.jvm.JvmClassName
import org.jetbrains.org.objectweb.asm.Opcodes.*
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.signature.SignatureReader
import org.jetbrains.org.objectweb.asm.signature.SignatureVisitor
import org.jetbrains.org.objectweb.asm.tree.AnnotationNode
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import org.jetbrains.org.objectweb.asm.tree.FieldNode
import org.jetbrains.org.objectweb.asm.tree.InnerClassNode
import org.jetbrains.org.objectweb.asm.tree.MethodNode
import java.lang.annotation.Inherited
import java.lang.reflect.Array as ReflectArray
import java.util.EnumSet
import javax.lang.model.SourceVersion
import javax.lang.model.element.*
import javax.lang.model.type.ExecutableType
import javax.lang.model.type.TypeMirror

internal data class KaptName(private val name: String) : Name, CharSequence by name {
    override fun contentEquals(cs: CharSequence) = name.contentEquals(cs)
    override fun toString() = name
}

/** Elements are canonical: the model creates one instance per declaration, so they compare by identity. */
internal abstract class KaptElement(protected val model: ClassfileModel) : Element {
    protected abstract val annotationNodes: List<AnnotationNode>

    private val annotations: List<KaptAnnotationMirror> by lazy { annotationNodes.map { KaptAnnotationMirror(model, it) } }

    override fun getAnnotationMirrors(): List<KaptAnnotationMirror> = annotations
    override fun <A : Annotation> getAnnotation(annotationType: Class<A>): A? =
        model.elements.getAllAnnotationMirrors(this).find { it.binaryName == annotationType.name }?.let { model.proxy(it, annotationType) }
    @Suppress("UNCHECKED_CAST")
    override fun <A : Annotation> getAnnotationsByType(annotationType: Class<A>): Array<A> {
        var found = model.findAnnotations(this, annotationType)
        if (annotationType.isAnnotationPresent(Inherited::class.java)) {
            var current = this
            while (found.isEmpty()) {
                current = superclassElement(current) ?: break
                found = model.findAnnotations(current, annotationType)
            }
        }
        val result = ReflectArray.newInstance(annotationType, found.size) as Array<A>
        for ([i, annotation] in found.withIndex()) {
            result[i] = annotation
        }
        return result
    }
    override fun getEnclosedElements(): List<Element> = emptyList()
    override fun toString() = simpleName.toString()

    open val isDeprecated: Boolean
        get() = annotationNodes.any { it.desc == "Ljava/lang/Deprecated;" }
}

/** A class from a classfile. A missing class gets a placeholder ([isMissing]) whose type is an error type. */
internal class KaptTypeElement(model: ClassfileModel, val node: ClassNode, private val isMissing: Boolean) :
    KaptElement(model), TypeElement {

    private val ownEntry: InnerClassNode? = node.innerClasses.find { it.name == node.name }

    /** A nested class's declared modifiers, such as private and static, are in its InnerClasses entry, not in the class flags. */
    val access: Int = ownEntry?.access ?: node.access

    val binaryName: String get() = node.name.replace('/', '.')

    private val typeParameterElements: List<KaptTypeParameterElement> by lazy { typeParameters(model, this, node.signature) }

    /** The superclass and interfaces from the generic signature, if there is one. */
    private val signature by lazy {
        node.signature?.let { signature ->
            object : SignatureVisitor(API_VERSION) {
                lateinit var superclass: KaptDeclaredType
                val interfaces = mutableListOf<KaptDeclaredType>()
                // A generic signature never uses a type variable or an array as a superclass or interface.
                override fun visitSuperclass() = TypeReader(model, this@KaptTypeElement) { superclass = it as KaptDeclaredType }
                override fun visitInterface() = TypeReader(model, this@KaptTypeElement) { interfaces += it as KaptDeclaredType }
            }.also { SignatureReader(signature).accept(it) }
        }
    }

    private val outerClass: KaptTypeElement? by lazy { ownEntry?.outerName?.let(model::typeElement) }

    val isInner: Boolean
        get() = access and ACC_STATIC == 0 && outerClass != null

    val fields: List<KaptFieldElement> by lazy {
        node.fields.filter { !isSynthetic(it.access) }.map { KaptFieldElement(model, this, it) }
    }

    // kotlinc puts property annotations on the synthetic `getX$annotations()`.
    val methods: List<KaptExecutableElement> by lazy {
        node.methods.filter { (!isSynthetic(it.access) || it.name.endsWith("\$annotations")) && it.name != "<clinit>" }
            .map { KaptExecutableElement(model, this, it) }
    }

    private val enclosed: List<Element> by lazy {
        fields + methods + node.innerClasses
            .filter { it.outerName == node.name && !isSynthetic(it.access) }
            // kotlinc compiles an enum constant's class body to a named member class.
            .filter { kind != ElementKind.ENUM || model.findClass(it.name)?.superName != node.name }
            .mapNotNull { model.typeElement(it.name) }
    }

    /** Null for `java.lang.Object` and interfaces. */
    val superclassType: KaptDeclaredType? by lazy {
        if (kind.isInterface) null else (signature?.superclass ?: node.superName?.let(model::classType))
    }

    private val interfaceTypes: List<KaptDeclaredType> by lazy { signature?.interfaces ?: node.interfaces.map(model::classType) }

    private val type: KaptDeclaredType by lazy {
        if (isMissing) KaptErrorType(this)
        else KaptDeclaredType(this, typeParameterElements.map { it.asType() }, outerClass?.takeIf { isInner }?.asType() ?: KaptNoType.NONE)
    }

    val erasedType: KaptDeclaredType by lazy {
        val enclosing = outerClass?.takeIf { isInner }?.erasedType ?: KaptNoType.NONE
        if (typeParameterElements.isEmpty() && enclosing === type.enclosingType) type else KaptDeclaredType(this, emptyList(), enclosing)
    }

    override val annotationNodes: List<AnnotationNode>
        get() = node.visibleAnnotations.orEmpty() + node.invisibleAnnotations.orEmpty()

    override val isDeprecated: Boolean
        get() = node.access and ACC_DEPRECATED != 0 || super.isDeprecated

    override fun getKind(): ElementKind = when {
        access and ACC_ANNOTATION != 0 -> ElementKind.ANNOTATION_TYPE
        access and ACC_INTERFACE != 0 -> ElementKind.INTERFACE
        // The class body of an enum constant is an anonymous subclass, not an enum.
        access and ACC_ENUM != 0 && node.superName == "java/lang/Enum" -> ElementKind.ENUM
        else -> ElementKind.CLASS
    }

    override fun getModifiers(): Set<Modifier> = modifiers(access, TYPE_MODIFIERS)

    override fun getNestingKind(): NestingKind = when {
        ownEntry == null -> NestingKind.TOP_LEVEL
        ownEntry.innerName == null -> NestingKind.ANONYMOUS
        ownEntry.outerName == null -> NestingKind.LOCAL
        else -> NestingKind.MEMBER
    }

    override fun getSimpleName(): Name = KaptName(ownEntry?.let { it.innerName.orEmpty() } ?: node.name.substringAfterLast('/'))

    override fun getQualifiedName(): Name = KaptName(
        when (nestingKind) {
            NestingKind.TOP_LEVEL -> binaryName
            NestingKind.MEMBER -> outerClass?.qualifiedName?.let { if (it.isEmpty()) "" else "$it.$simpleName" } ?: binaryName
            else -> ""
        }
    )

    override fun getEnclosingElement(): Element {
        val enclosing = when (nestingKind) {
            NestingKind.TOP_LEVEL -> null
            NestingKind.MEMBER -> outerClass
            else -> node.outerClass?.let(model::typeElement)?.let { outer ->
                outer.methods.find { it.node.name == node.outerMethod && it.node.desc == node.outerMethodDesc } ?: outer
            }
        }
        return enclosing ?: model.getOrCreateKaptPackageElement(JvmClassName.byInternalName(node.name).packageFqName)
    }

    override fun getEnclosedElements(): List<Element> = enclosed
    override fun getSuperclass(): TypeMirror = superclassType ?: KaptNoType.NONE
    override fun getInterfaces(): List<KaptDeclaredType> = interfaceTypes
    override fun getTypeParameters(): List<KaptTypeParameterElement> = typeParameterElements
    override fun asType(): KaptDeclaredType = type
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitType(this, p)
    override fun toString() = qualifiedName.toString().ifEmpty { binaryName }
}

internal fun superclassElement(element: Element): KaptTypeElement? = (element as? KaptTypeElement)?.superclassType?.asElement()

internal class KaptExecutableElement(model: ClassfileModel, private val owner: KaptTypeElement, val node: MethodNode) :
    KaptElement(model), ExecutableElement {

    private val typeParameterElements: List<KaptTypeParameterElement> by lazy { typeParameters(model, this, node.signature) }

    private val signature by lazy {
        object : SignatureVisitor(API_VERSION) {
            val parameters = mutableListOf<TypeMirror>()
            lateinit var returnType: TypeMirror
            val exceptions = mutableListOf<TypeMirror>()
            override fun visitParameterType() = TypeReader(model, this@KaptExecutableElement) { parameters += it }
            override fun visitReturnType() = TypeReader(model, this@KaptExecutableElement) { returnType = it }
            override fun visitExceptionType() = TypeReader(model, this@KaptExecutableElement) { exceptions += it }
        }.also { SignatureReader(node.signature ?: node.desc).accept(it) }
    }

    private val thrownTypeMirrors: List<TypeMirror> by lazy {
        signature.exceptions.ifEmpty { node.exceptions.map(model::classType) }
    }

    private val parameterElements: List<KaptParameterElement> by lazy {
        val descriptorTypes = Type.getArgumentTypes(node.desc)
        // Constructor parameters the compiler adds: an enum's name and ordinal, or an inner class's enclosing instance.
        val implicit = when {
            kind != ElementKind.CONSTRUCTOR -> 0
            owner.kind == ElementKind.ENUM -> 2
            owner.isInner -> 1
            else -> 0
        }.coerceAtMost(descriptorTypes.size)
        val count = descriptorTypes.size - implicit
        // The generic signature may leave those added parameters out.
        val types =
            if (signature.parameters.size >= count) signature.parameters.takeLast(count)
            else descriptorTypes.takeLast(count).map { model.type(it.descriptor, scope = null) }
        List(count) { i ->
            val descriptorIndex = implicit + i
            val parameter = node.parameters?.takeIf { it.size == descriptorTypes.size }?.get(descriptorIndex)
            val slot = (if (node.access and ACC_STATIC != 0) 0 else 1) + descriptorTypes.take(descriptorIndex).sumOf { it.size }
            val name = parameter?.name ?: node.localVariables?.find { it.index == slot }?.name
            KaptParameterElement(
                model, this, name?.takeIf(SourceVersion::isIdentifier) ?: "arg$i", types[i], parameter?.access ?: 0,
                parameterAnnotations(node.visibleParameterAnnotations, node.visibleAnnotableParameterCount, i, count) +
                        parameterAnnotations(node.invisibleParameterAnnotations, node.invisibleAnnotableParameterCount, i, count),
            )
        }
    }

    private val type: ExecutableType by lazy {
        KaptExecutableType(
            typeParameterElements.map { it.asType() }, signature.returnType, parameterElements.map { it.asType() },
            receiverType, thrownTypeMirrors,
        )
    }

    /** Parameter annotations may leave out the parameters the compiler added; [annotable] is how many parameters they cover. */
    private fun parameterAnnotations(annotations: Array<List<AnnotationNode>?>?, annotable: Int, index: Int, count: Int) =
        annotations?.getOrNull(index + annotable - count).orEmpty()

    override val annotationNodes: List<AnnotationNode>
        get() = node.visibleAnnotations.orEmpty() + node.invisibleAnnotations.orEmpty()

    override val isDeprecated: Boolean
        get() = node.access and ACC_DEPRECATED != 0 || super.isDeprecated

    override fun getKind() = if (node.name == "<init>") ElementKind.CONSTRUCTOR else ElementKind.METHOD

    override fun getModifiers(): Set<Modifier> =
        modifiers(node.access, METHOD_MODIFIERS).apply { if (isDefault) add(Modifier.DEFAULT) }

    override fun getSimpleName(): Name = KaptName(node.name)
    override fun getEnclosingElement(): KaptTypeElement = owner
    override fun getTypeParameters(): List<KaptTypeParameterElement> = typeParameterElements
    override fun getReturnType(): TypeMirror = signature.returnType
    override fun getParameters(): List<VariableElement> = parameterElements

    override fun getReceiverType(): TypeMirror = when {
        node.access and ACC_STATIC != 0 -> KaptNoType.NONE
        kind == ElementKind.METHOD -> owner.asType()
        owner.isInner -> owner.asType().enclosingType
        else -> KaptNoType.NONE
    }

    override fun isVarArgs() = node.access and ACC_VARARGS != 0
    override fun isDefault() = owner.kind.isInterface && node.access and (ACC_ABSTRACT or ACC_STATIC or ACC_PRIVATE) == 0
    override fun getThrownTypes(): List<TypeMirror> = thrownTypeMirrors
    override fun getDefaultValue(): AnnotationValue? = node.annotationDefault?.let { KaptAnnotationValue(model, it) }
    override fun asType(): ExecutableType = type
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitExecutable(this, p)

    override fun toString() = buildString {
        append(if (kind == ElementKind.CONSTRUCTOR) owner.simpleName else simpleName)
        parameterElements.joinTo(this, ",", "(", ")") { it.asType().toString() }
    }
}

internal class KaptFieldElement(model: ClassfileModel, private val owner: KaptTypeElement, val node: FieldNode) :
    KaptElement(model), VariableElement {

    private val type: TypeMirror by lazy { model.type(node.signature ?: node.desc, owner) }

    override val annotationNodes: List<AnnotationNode>
        get() = node.visibleAnnotations.orEmpty() + node.invisibleAnnotations.orEmpty()

    override val isDeprecated: Boolean
        get() = node.access and ACC_DEPRECATED != 0 || super.isDeprecated

    override fun getKind() = if (node.access and ACC_ENUM != 0) ElementKind.ENUM_CONSTANT else ElementKind.FIELD
    override fun getModifiers(): Set<Modifier> = modifiers(node.access, FIELD_MODIFIERS)
    override fun getSimpleName(): Name = KaptName(node.name)
    override fun getEnclosingElement(): KaptTypeElement = owner
    override fun asType(): TypeMirror = type
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitVariable(this, p)

    /** Classfiles store boolean, char, byte and short constants as ints, so they are converted back here. */
    override fun getConstantValue(): Any? {
        val value = node.value ?: return null
        if (node.access and ACC_FINAL == 0) return null
        val intValue = value as? Int ?: return value
        return when (node.desc) {
            "Z" -> intValue != 0
            "C" -> intValue.toChar()
            "B" -> intValue.toByte()
            "S" -> intValue.toShort()
            else -> value
        }
    }
}

internal class KaptParameterElement(
    model: ClassfileModel,
    private val executable: KaptExecutableElement,
    private val name: String,
    private val type: TypeMirror,
    private val access: Int,
    override val annotationNodes: List<AnnotationNode>,
) : KaptElement(model), VariableElement {
    override fun getKind() = ElementKind.PARAMETER
    override fun getModifiers(): Set<Modifier> = modifiers(access, PARAMETER_MODIFIERS)
    override fun getSimpleName(): Name = KaptName(name)
    override fun getEnclosingElement(): KaptExecutableElement = executable
    override fun asType(): TypeMirror = type
    override fun getConstantValue(): Any? = null
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitVariable(this, p)
}

private fun typeParameters(model: ClassfileModel, generic: KaptElement, signature: String?): List<KaptTypeParameterElement> {
    if (signature == null) return emptyList()
    return buildList {
        SignatureReader(signature).accept(object : SignatureVisitor(API_VERSION) {
            override fun visitFormalTypeParameter(name: String) {
                add(KaptTypeParameterElement(model, generic, name, signature))
            }
        })
    }
}

internal class KaptTypeParameterElement(
    model: ClassfileModel,
    private val generic: KaptElement,
    private val name: String,
    private val signature: String,
) : KaptElement(model), TypeParameterElement {

    // Lazy: a bound may use any type parameter of `generic`, this one included, and those are not all created yet.
    private val boundTypes: List<TypeMirror> by lazy {
        buildList {
            SignatureReader(signature).accept(object : SignatureVisitor(API_VERSION) {
                private var isThis = false

                override fun visitFormalTypeParameter(name: String) {
                    isThis = name == this@KaptTypeParameterElement.name
                }

                override fun visitClassBound() = bound()
                override fun visitInterfaceBound() = bound()

                // The bounds of other type parameters go to this visitor, which ignores them.
                private fun bound(): SignatureVisitor = if (isThis) TypeReader(model, generic) { add(it) } else this
            })
        }.ifEmpty { listOf(model.objectType) }
    }

    private val type = KaptTypeVariable(
        this, { boundTypes.singleOrNull() ?: KaptIntersectionType(boundTypes) }, KaptNullType, isCaptured = false,
    )

    override val annotationNodes: List<AnnotationNode> get() = emptyList()

    override fun getKind() = ElementKind.TYPE_PARAMETER
    override fun getModifiers(): Set<Modifier> = emptySet()
    override fun getSimpleName(): Name = KaptName(name)
    override fun getGenericElement(): Element = generic
    override fun getEnclosingElement(): Element = generic
    override fun getBounds(): List<TypeMirror> = boundTypes
    override fun asType(): KaptTypeVariable = type
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitTypeParameter(this, p)
}

internal class KaptPackageElement(model: ClassfileModel, private val fqName: FqName) : KaptElement(model), PackageElement {
    private val classes: List<Element> by lazy {
        model.classesInPackage(fqName).sorted()
            .mapNotNull(model::findClass)
            .filter { it.isTopLevel() && !isSynthetic(it.access) && it.name != "module-info" }
            .mapNotNull { model.typeElement(it.name) }
    }

    override val annotationNodes: List<AnnotationNode>
        get() = model.findClass(ClassId(fqName, KotlinName.identifier("package-info")).asString())
            ?.let { it.visibleAnnotations.orEmpty() + it.invisibleAnnotations.orEmpty() }.orEmpty()

    override fun getKind() = ElementKind.PACKAGE
    override fun getModifiers(): Set<Modifier> = emptySet()
    override fun getSimpleName(): Name = KaptName(if (fqName.isRoot) "" else fqName.shortName().asString())
    override fun getQualifiedName(): Name = KaptName(fqName.asString())
    override fun isUnnamed() = fqName.isRoot

    // TODO(KT-92691): return the module once modules are modeled.
    override fun getEnclosingElement(): Element? = null
    override fun getEnclosedElements(): List<Element> = classes
    override fun asType(): TypeMirror = KaptNoType.PACKAGE
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitPackage(this, p)
    override fun toString() = fqName.asString()
}

private val TYPE_MODIFIERS = listOf(
    ACC_PUBLIC to Modifier.PUBLIC, ACC_PROTECTED to Modifier.PROTECTED, ACC_PRIVATE to Modifier.PRIVATE,
    ACC_ABSTRACT to Modifier.ABSTRACT, ACC_STATIC to Modifier.STATIC, ACC_FINAL to Modifier.FINAL,
)

private val METHOD_MODIFIERS = listOf(
    ACC_PUBLIC to Modifier.PUBLIC, ACC_PROTECTED to Modifier.PROTECTED, ACC_PRIVATE to Modifier.PRIVATE,
    ACC_ABSTRACT to Modifier.ABSTRACT, ACC_STATIC to Modifier.STATIC, ACC_FINAL to Modifier.FINAL,
    ACC_SYNCHRONIZED to Modifier.SYNCHRONIZED, ACC_NATIVE to Modifier.NATIVE, ACC_STRICT to Modifier.STRICTFP,
)

private val FIELD_MODIFIERS = listOf(
    ACC_PUBLIC to Modifier.PUBLIC, ACC_PROTECTED to Modifier.PROTECTED, ACC_PRIVATE to Modifier.PRIVATE,
    ACC_STATIC to Modifier.STATIC, ACC_FINAL to Modifier.FINAL, ACC_VOLATILE to Modifier.VOLATILE, ACC_TRANSIENT to Modifier.TRANSIENT,
)

private val PARAMETER_MODIFIERS = listOf(ACC_FINAL to Modifier.FINAL)

private fun modifiers(access: Int, table: List<Pair<Int, Modifier>>): MutableSet<Modifier> =
    EnumSet.noneOf(Modifier::class.java).apply { for ([flag, modifier] in table) if (access and flag != 0) add(modifier) }
