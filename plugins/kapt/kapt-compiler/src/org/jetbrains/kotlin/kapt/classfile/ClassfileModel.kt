/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfile

import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCliJavaFileManagerImpl
import org.jetbrains.kotlin.kapt.util.isSynthetic
import org.jetbrains.kotlin.kapt.util.isTopLevel
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinder
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.resolve.jvm.JvmClassName
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.signature.SignatureReader
import org.jetbrains.org.objectweb.asm.signature.SignatureVisitor
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import javax.lang.model.element.Element
import javax.lang.model.element.TypeElement
import javax.lang.model.type.TypeKind
import javax.lang.model.util.Types

/**
 * The `javax.lang.model` that processors see, built from classfiles: the module's [moduleClasses], then the JDK and classpath classes
 * that the compiler finds with [classFiles] and [javaFiles]. It has what the classfiles hold, so no doc comments and no source
 * positions; the module's classes keep their source-retained annotations. Synthetic members are hidden, except the
 * `getX$annotations()` methods where kotlinc puts property annotations.
 */
internal class ClassfileModel(
    private val moduleClasses: Map<String, ClassNode>,
    private val classFiles: VirtualFileFinder,
    private val javaFiles: KotlinCliJavaFileManagerImpl,
) {
    private val modulePackages = moduleClasses.keys.mapTo(mutableSetOf()) { JvmClassName.byInternalName(it).packageFqName }
    private val loaded = mutableMapOf<String, ClassNode?>()

    private val typeElements = mutableMapOf<String, KaptTypeElement>()
    private val missingTypeElements = mutableMapOf<String, KaptTypeElement>()
    private val packageElements = mutableMapOf<FqName, KaptPackageElement>()

    internal val elements = ClassfileElements(this)
    val types: Types = ClassfileTypes(this)

    /** The module's top-level classes. */
    val rootElements = mutableSetOf<TypeElement>()

    init {
        for (node in moduleClasses.values) {
            if (isSynthetic(node.access) || !node.isTopLevel()) continue
            rootElements.add(typeElement(node.name) ?: continue)
        }
    }

    internal val objectType: KaptDeclaredType by lazy { classType("java/lang/Object") }

    internal fun typeElement(internalName: String): KaptTypeElement? {
        val node = findClass(internalName) ?: return null
        return typeElements.getOrPut(internalName) { KaptTypeElement(this, node, isMissing = false) }
    }

    /** A placeholder for a class that is not found. */
    internal fun missingTypeElement(name: String): KaptTypeElement = missingTypeElements.getOrPut(name) {
        val node = ClassNode().apply {
            this.name = name
            access = Opcodes.ACC_PUBLIC
        }
        KaptTypeElement(this, node, isMissing = true)
    }

    internal fun packageElement(fqName: FqName): KaptPackageElement? {
        val exists = fqName.isRoot || fqName in modulePackages || javaFiles.findPackage(fqName.asString()) != null
        return if (exists) getOrCreateKaptPackageElement(fqName) else null
    }

    internal fun getOrCreateKaptPackageElement(fqName: FqName): KaptPackageElement =
        packageElements.getOrPut(fqName) { KaptPackageElement(this, fqName) }

    internal fun classType(internalName: String): KaptDeclaredType =
        (typeElement(internalName) ?: missingTypeElement(internalName)).erasedType

    /** The type in a field signature or a descriptor. Type variables are looked up in [scope]. */
    internal fun type(signature: String, scope: KaptElement?): KaptType {
        lateinit var type: KaptType
        SignatureReader(signature).acceptType(TypeReader(this, scope) { type = it })
        return type
    }

    internal fun findClass(internalName: String): ClassNode? {
        moduleClasses[internalName]?.let { return it }
        if (internalName in loaded) return loaded[internalName]
        // The compiler looks a class up by its file name, so a nested class keeps its `$` name, such as `Map$Entry`.
        val classId = ClassId.fromString(internalName)
        val node = classFiles.findBinaryClassBytes(classId)?.let(::readClass)
        loaded[internalName] = node
        return node
    }

    /** The JVM names of all classes in a package, nested classes included. */
    internal fun classesInPackage(fqName: FqName): Set<String> = buildSet {
        moduleClasses.keys.filterTo(this) { JvmClassName.byInternalName(it).packageFqName == fqName }
        javaFiles.knownClassNamesInPackage(fqName).mapTo(this) { ClassId(fqName, Name.identifier(it)).asString() }
    }

    private fun readClass(bytes: ByteArray): ClassNode = ClassNode().apply {
        ClassReader(bytes).accept(this, ClassReader.SKIP_FRAMES)
    }
}

/** Builds the type that ASM's [SignatureReader] visits and passes it to [done]. Type variables are looked up in [scope]. */
internal class TypeReader(
    private val model: ClassfileModel,
    private val scope: KaptElement?,
    private val done: (KaptType) -> Unit,
) : SignatureVisitor(Opcodes.API_VERSION) {
    private var name = ""
    private var arguments = mutableListOf<KaptType>()
    private var outer: KaptDeclaredType? = null

    override fun visitBaseType(descriptor: Char) = done(
        when (descriptor) {
            'V' -> KaptNoType.VOID
            'Z' -> KaptPrimitiveType(TypeKind.BOOLEAN)
            'B' -> KaptPrimitiveType(TypeKind.BYTE)
            'C' -> KaptPrimitiveType(TypeKind.CHAR)
            'S' -> KaptPrimitiveType(TypeKind.SHORT)
            'I' -> KaptPrimitiveType(TypeKind.INT)
            'J' -> KaptPrimitiveType(TypeKind.LONG)
            'F' -> KaptPrimitiveType(TypeKind.FLOAT)
            'D' -> KaptPrimitiveType(TypeKind.DOUBLE)
            else -> error("Bad descriptor: $descriptor")
        }
    )

    override fun visitTypeVariable(name: String) = done(typeVariable(name) ?: model.missingTypeElement(name).asType())
    override fun visitArrayType() = TypeReader(model, scope) { done(KaptArrayType(it)) }

    override fun visitClassType(name: String) {
        this.name = name
    }

    // For `Outer<A>.Inner<B>`, ASM visits `Outer` and its arguments, then `Inner` by its own name and its arguments.
    override fun visitInnerClassType(name: String) {
        outer = declaredType()
        this.name += "\$$name"
        arguments = mutableListOf()
    }

    override fun visitTypeArgument() {
        arguments.add(KaptWildcardType(null, null))
    }

    override fun visitTypeArgument(wildcard: Char) = TypeReader(model, scope) {
        arguments.add(
            when (wildcard) {
                SignatureVisitor.EXTENDS -> KaptWildcardType(it, null)
                SignatureVisitor.SUPER -> KaptWildcardType(null, it)
                else -> it
            }
        )
    }

    override fun visitEnd() = done(declaredType())

    private fun declaredType(): KaptDeclaredType {
        val element = model.typeElement(name) ?: return model.missingTypeElement(name).asType()
        if (arguments.isEmpty() && outer == null) return element.erasedType
        val enclosing = outer?.takeIf { element.isInner } ?: element.erasedType.enclosingType
        return KaptDeclaredType(element, arguments, enclosing)
    }

    private fun typeVariable(name: String): KaptTypeVariable? {
        var element: Element? = scope
        while (element != null) {
            val parameters = when (element) {
                is KaptTypeElement -> element.typeParameters
                is KaptExecutableElement -> element.typeParameters
                else -> emptyList()
            }
            parameters.find { it.simpleName.contentEquals(name) }?.let { return it.asType() }
            element = element.enclosingElement
        }
        return null
    }
}
