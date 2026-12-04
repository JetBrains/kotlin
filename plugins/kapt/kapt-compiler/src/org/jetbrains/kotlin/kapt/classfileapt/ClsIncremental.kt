/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.kapt.base.incremental.JavaClassCache
import org.jetbrains.kotlin.kapt.base.incremental.SourceFileStructure
import org.jetbrains.kotlin.kapt.base.incremental.SourcesStructureAnalysis
import java.io.File
import javax.lang.model.element.*
import javax.lang.model.type.*

/**
 * The key of a module class in KAPT's incremental cache: the path its stub would have (no file is written there). A top-level class and
 * the classes nested in it are one unit, as a stub is.
 */
internal fun ClsEnv.unitKey(topLevelInternalName: String): File =
    File(options.stubsOutputDir.absoluteFile.normalize(), "$topLevelInternalName.java")

/**
 * The classfile model's side of KAPT's incremental annotation processing (kapt-base's `incremental` package): the units of the changed
 * files, the root elements of an incremental run, and what javac's trees give the cache (`MentionedTypesTaskListener`): for a stub, read
 * from the model's elements of the class ([addSourceStructures]); for a generated source, from its trees when the model enters it
 * ([addGeneratedStructure]), as javac's listener records it when javac enters it.
 */
internal class ClsIncremental(private val env: ClsEnv, private val cache: JavaClassCache) : SourcesStructureAnalysis {
    private val options = env.options
    private val stubsDir = options.stubsOutputDir.absoluteFile.normalize()

    override var time: Long = 0
        private set
    override var failureReason: String? = null
        private set

    /** Whether [file] is the path of a stub, which a module class stands for ([unitKey]). */
    fun isStub(file: File): Boolean = internalNameOf(file) != null

    private fun internalNameOf(key: File): String? =
        key.absoluteFile.normalize().takeIf { it.extension == "java" && it.startsWith(stubsDir) }
            ?.relativeTo(stubsDir)?.invariantSeparatorsPath?.removeSuffix(".java")

    /**
     * The units of the changed files: a classfile of the stub task or an origin file, added, changed or removed, stands for its top-level
     * class. A removed class that was a unit stands for itself; a removed nested class is seen through its outer class's classfile,
     * whose InnerClasses changed; a class the model does not show has no unit. Java sources stay as they are.
     */
    fun changedUnits(changedFiles: List<File>): List<File> {
        val classesDir = options.incrementalDataOutputDir!!.absoluteFile.normalize()
        val result = LinkedHashSet<File>()
        for (changed in changedFiles) {
            val file = changed.absoluteFile.normalize()
            val dir = when {
                file.extension == "java" -> {
                    result += changed
                    continue
                }
                file.extension == "class" && file.startsWith(classesDir) -> classesDir
                file.extension == "kapt_origin" && file.startsWith(stubsDir) -> stubsDir
                else -> continue
            }
            val internalName = file.relativeTo(dir).invariantSeparatorsPath.substringBeforeLast('.')
            var element = env.typeElement(internalName)?.takeIf { it.isSource }
            while (element?.enclosingClass != null) element = element.enclosingClass
            when {
                element != null -> result += env.unitKey(element.node.name)
                cache.isAlreadyProcessed(env.unitKey(internalName).toURI()) -> result += env.unitKey(internalName)
            }
        }
        return result.toList()
    }

    /** The root elements of an incremental run: the shown top-level classes of [units], and NonExistentClass with them, as its stub. */
    fun rootsOf(units: Collection<File>): List<ClsTypeElement> {
        val names = units.mapNotNullTo(HashSet(), ::internalNameOf)
        val roots = env.sourceRoots.filter { it.node.name in names }
        return if (roots.isEmpty()) roots else env.sourceRoots.filter { it.node.name in names || it.node.name == ClsEnv.NON_EXISTENT_CLASS }
    }

    /** Records the structure of the generated [source] unless the cache has it, as javac's listener does when javac enters it. */
    fun addGeneratedStructure(source: File, structure: () -> SourceFileStructure) {
        val uri = source.toURI()
        if (failureReason != null || cache.isAlreadyProcessed(uri)) return
        val start = System.currentTimeMillis()
        try {
            cache.addSourceStructure(structure())
        } catch (_: Throwable) {
            failureReason = "Running non-incrementally because analyzing $uri failed."
        }
        time += System.currentTimeMillis() - start
    }

    /** Records the structure of each root not in the cache, as javac's trees of its stub give it. */
    fun addSourceStructures(roots: List<ClsTypeElement>) {
        val start = System.currentTimeMillis()
        for (root in roots) {
            if (failureReason != null) break
            val key = env.unitKey(root.node.name)
            if (cache.isAlreadyProcessed(key.toURI())) continue
            try {
                cache.addSourceStructure(SourceFileStructure(key.toURI()).also { StructureOfElements(it).visitClass(root) })
            } catch (_: Throwable) {
                failureReason = "Running non-incrementally because analyzing ${key.toURI()} failed."
            }
        }
        time += System.currentTimeMillis() - start
    }
}

/**
 * javacVisitors.kt's `TypeTreeVisitor` and `ConstantTreeVisitor` over the model: a type records its class and its type arguments, not its
 * enclosing type; a member's own `private` makes its types private ones; annotation arguments give constants only, annotation defaults
 * give types and constants; bodies and field initializers give nothing (the stubs' initializers are literals).
 */
private class StructureOfElements(private val structure: SourceFileStructure) {
    fun visitClass(element: TypeElement) {
        val name = element.qualifiedName.toString()
        structure.addDeclaredType(name)
        structure.addMentionedType(name)
        val owner = element as ClsTypeElement
        annotations(element.annotationMirrors, abi = true, isClass = true)
        correctedAnnotations(owner, owner.origin?.annotationTypes, abi = true, isClass = true)
        typeParameters(element.typeParameters, abi = true)
        // The stub of an enum or a record has no `extends`, that of an annotation class no `implements`.
        if (element.kind != ElementKind.ENUM && !owner.isRecord) type(element.superclass, abi = true)
        if (element.kind != ElementKind.ANNOTATION_TYPE) element.interfaces.forEach { type(it, abi = true) }
        for (member in element.enclosedElements) {
            when (member) {
                is TypeElement -> visitClass(member)
                is ExecutableElement -> {
                    val abi = Modifier.PRIVATE !in member.modifiers
                    val origin = (member as ClsExecutableElement).origin
                    annotations(member.annotationMirrors, abi, isClass = false)
                    correctedAnnotations(owner, origin?.annotationTypes, abi, isClass = false)
                    type(member.returnType, abi)
                    for ([index, parameter] in member.parameters.withIndex()) {
                        type(parameter.asType(), abi)
                        annotations(parameter.annotationMirrors, abi, isClass = false)
                        correctedAnnotations(owner, origin?.parameterAnnotationTypes?.getOrNull(index), abi, isClass = false)
                    }
                    member.defaultValue?.let { default ->
                        defaultTypes(default.value, abi)
                        constants(default)
                    }
                    member.thrownTypes.forEach { type(it, abi) }
                    typeParameters(member.typeParameters, abi)
                }
                is VariableElement -> {
                    val abi = member.kind != ElementKind.FIELD || Modifier.PRIVATE !in member.modifiers
                    type(member.asType(), abi)
                    annotations(member.annotationMirrors, abi, isClass = false)
                    val field = (member as ClsVariableElement).field
                    correctedAnnotations(owner, field?.let { owner.origin?.fields[it.name]?.annotationTypes }, abi, isClass = false)
                }
            }
        }
    }

    private fun typeParameters(parameters: List<TypeParameterElement>, abi: Boolean) {
        for (parameter in parameters) {
            annotations(parameter.annotationMirrors, abi, isClass = false)
            parameter.bounds.forEach { type(it, abi) }
        }
    }

    private fun mention(name: String, abi: Boolean) {
        if (abi) structure.addMentionedType(name) else structure.addPrivateType(name)
    }

    private fun type(type: TypeMirror, abi: Boolean) {
        when (type) {
            // javac's trees name the class as written and its type arguments, also where it shows `<any>`.
            is ClsErrorType -> {
                val written = type.written
                if (written != null) {
                    type(written, abi)
                } else {
                    mention(type.name, abi)
                    type.typeArguments.forEach { type(it, abi) }
                }
            }
            is DeclaredType -> {
                mention((type.asElement() as TypeElement).qualifiedName.toString(), abi)
                type.typeArguments.forEach { type(it, abi) }
            }
            is ArrayType -> type(type.componentType, abi)
            is WildcardType -> {
                type.extendsBound?.let { type(it, abi) }
                type.superBound?.let { type(it, abi) }
            }
        }
    }

    /**
     * An annotation class javac does not find is a class, not an annotation, in the trees; only `getAllAnnotationMirrors` of a class
     * ([isClass]) gives it as an annotation, from javac 18, which keeps it.
     */
    private fun annotations(mirrors: List<AnnotationMirror>, abi: Boolean, isClass: Boolean) {
        for (mirror in mirrors) {
            val name = (mirror.annotationType.asElement() as TypeElement).qualifiedName.toString()
            if (mirror.annotationType !is ClsErrorType || isClass) structure.addMentionedAnnotations(name)
            mention(name, abi)
            mirror.elementValues.values.forEach { constants(it) }
            (mirror as? ClsAnnotationMirror)?.droppedValues?.forEach { constants(it) }
        }
    }

    /**
     * The unresolved annotation classes the stub names with correctErrorTypes ([ClsClassOrigin.annotationTypes]): the trees have them
     * whether or not javac keeps the annotations. A `java.lang.Object` (null) fails javac.
     */
    private fun correctedAnnotations(owner: ClsTypeElement, types: List<String?>?, abi: Boolean, isClass: Boolean) {
        types?.forEach { text -> text?.let { type(owner.env.correctedTypes.annotationType(it, owner, isClass), abi) } }
    }

    /** What `TypeTreeVisitor` records of an annotation default: the class of a class literal, the enum of a constant, annotations. */
    private fun defaultTypes(value: Any, abi: Boolean) {
        when (value) {
            is TypeMirror -> type(value, abi)
            is VariableElement -> mention((value.enclosingElement as TypeElement).qualifiedName.toString(), abi)
            is AnnotationMirror -> annotations(listOf(value), abi, isClass = false)
            is List<*> -> value.forEach { defaultTypes((it as AnnotationValue).value, abi) }
        }
    }

    /**
     * `ConstantTreeVisitor`: each name an annotation value selects, by the class (or package) that owns it; a class literal javac does not
     * find (`<error>`) by the class as written.
     */
    private fun constants(annotationValue: AnnotationValue) {
        (annotationValue as? ClsAnnotationValue)?.errorValue?.let { error ->
            error.constants.forEach { [owner, name] -> structure.addMentionedConstant(owner, name) }
            return
        }
        when (val value = annotationValue.value) {
            is TypeMirror -> structure.addMentionedConstant(classLiteralOwner(value), "class")
            is VariableElement -> structure.addMentionedConstant(qualifiedName(value.enclosingElement), value.simpleName.toString())
            is AnnotationMirror -> {
                val type = value.annotationType.asElement()
                structure.addMentionedConstant(qualifiedName(type.enclosingElement), type.simpleName.toString())
                value.elementValues.values.forEach { constants(it) }
            }
            is List<*> -> value.forEach { constants(it as AnnotationValue) }
        }
    }

    /** javac's owner of `X.class`: the class, the primitive type, or its `Array` class for an array. */
    private fun classLiteralOwner(type: TypeMirror): String = when (type) {
        is ClsErrorType -> type.name
        is DeclaredType -> (type.asElement() as TypeElement).qualifiedName.toString()
        is ArrayType -> "Array"
        else -> type.toString()
    }

    private fun qualifiedName(element: Element): String = when (element) {
        is TypeElement -> element.qualifiedName.toString()
        is PackageElement -> element.qualifiedName.toString()
        else -> element.simpleName.toString()
    }
}
