/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.test.dump

import com.sun.tools.javac.api.BasicJavacTask
import com.sun.tools.javac.api.JavacTool
import com.sun.tools.javac.tree.JCTree.JCCompilationUnit
import org.jetbrains.kotlin.kapt.test.handlers.KaptStubConverterHandler
import org.jetbrains.kotlin.kapt.test.handlers.removeMetadataAnnotationContents
import org.jetbrains.kotlin.kapt.test.handlers.renderMetadata
import org.jetbrains.kotlin.kapt.util.prettyPrint
import org.jetbrains.kotlin.test.util.trimTrailingWhitespacesAndAddNewlineAtEOF
import org.jetbrains.kotlin.utils.StringUtilsKt
import java.net.URI
import javax.annotation.processing.AbstractProcessor
import javax.annotation.processing.RoundEnvironment
import javax.lang.model.SourceVersion
import javax.lang.model.element.*
import javax.lang.model.type.*
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import kotlin.math.sign

/**
 * Dumps the root types of the first round as the kapt stub converter test does.
 * Each type is written as Java source from javax.lang.model, then parsed and printed by the test's own printer.
 */
class StubDumpProcessor(private val includeNonExistentClass: Boolean) : AbstractProcessor() {
    lateinit var dump: String
        private set

    // The writer names an annotation of the file's package by its simple name
    private var filePackage = ""

    // Names that are not Java identifiers, kept out of the parsed source and put back into the printed one
    private val opaqueNames = mutableListOf<String>()

    override fun getSupportedAnnotationTypes(): Set<String> = setOf("*")

    override fun getSupportedSourceVersion(): SourceVersion = SourceVersion.latest()

    override fun process(annotations: Set<TypeElement>, roundEnv: RoundEnvironment): Boolean {
        if (this::dump.isInitialized) return false
        // As KaptStubConverterHandler: the stub of error.NonExistentClass only on request, files sorted by name
        val sources = roundEnv.rootElements.filterIsInstance<TypeElement>()
            .filter { includeNonExistentClass || it.qualifiedName.toString() != "error.NonExistentClass" }
            .map { type ->
                filePackage = processingEnv.elementUtils.getPackageOf(type).qualifiedName.toString()
                val fileName = filePackage.replace('.', '/').let { if (it.isEmpty()) "" else "$it/" } + "${type.simpleName}.java"
                fileName to buildString {
                    if (filePackage.isNotEmpty()) append("package ").append(qualified(filePackage)).append(";\n\n")
                    appendClass(type)
                }
            }
            .sortedBy { it.first }
        dump = prettyPrint(sources.map { it.second })
        return false
    }

    private fun prettyPrint(sources: List<String>): String {
        val files = sources.mapIndexed { index, text ->
            object : SimpleJavaFileObject(URI.create("string:///Stub$index.java"), JavaFileObject.Kind.SOURCE) {
                override fun getCharContent(ignoreEncodingErrors: Boolean): CharSequence = text
            }
        }
        val raw = if (files.isEmpty()) "" else {
            val task = JavacTool.create().getTask(null, null, null, null, null, files) as BasicJavacTask
            task.parse().joinToString(KaptStubConverterHandler.FILE_SEPARATOR) {
                (it as JCCompilationUnit).prettyPrint(task.context, ::renderMetadata)
            }
        }
        val printed = raw.replace(Regex("__StubDump(\\d+)__")) { opaqueNames[it.groupValues[1].toInt()] }
        return StringUtilsKt.convertLineSeparators(printed.trim { it <= ' ' })
            .trimTrailingWhitespacesAndAddNewlineAtEOF()
            .let(::removeMetadataAnnotationContents)
    }

    private fun StringBuilder.appendClass(type: TypeElement) {
        val kind = type.kind
        val isRecord = kind.name == "RECORD"
        appendDocComment(type)
        // Java allows neither `final` nor `abstract` on an enum
        appendModifiers(type, type.modifiers.filter { kind != ElementKind.ENUM || (it != Modifier.FINAL && it != Modifier.ABSTRACT) })
        append(
            when {
                isRecord -> "record"
                kind == ElementKind.ENUM -> "enum"
                kind == ElementKind.ANNOTATION_TYPE -> "@interface"
                kind == ElementKind.INTERFACE -> "interface"
                else -> "class"
            }
        )
        append(' ').append(name(type.simpleName))
        appendTypeParameters(type.typeParameters)

        // Supertypes Java implies are not written; the writer keeps `Annotation` in a generic signature
        val interfaces = type.interfaces.filter {
            kind != ElementKind.ANNOTATION_TYPE || type.typeParameters.isNotEmpty() || qualifiedName(it) != "java.lang.annotation.Annotation"
        }
        when {
            isRecord -> {
                recordComponents(type).joinTo(this, ", ", "(", ")") { component ->
                    buildString {
                        appendAnnotations(component)
                        append(typeText(component.asType())).append(' ').append(name(component.simpleName))
                    }
                }
                appendTypes(" implements ", interfaces)
            }
            kind == ElementKind.INTERFACE || kind == ElementKind.ANNOTATION_TYPE -> appendTypes(" extends ", interfaces)
            else -> {
                val superclass = type.superclass
                val isImplied = superclass.kind == TypeKind.NONE ||
                        qualifiedName(superclass) == "java.lang.Object" && superclass.annotationMirrors.isEmpty()
                if (kind != ElementKind.ENUM && !isImplied) {
                    append(" extends ").append(typeText(superclass))
                }
                appendTypes(" implements ", interfaces)
            }
        }
        append(" {\n")

        val members = type.enclosedElements
        if (kind == ElementKind.ENUM) {
            val constructor = members.firstOrNull { it.kind == ElementKind.CONSTRUCTOR } as ExecutableElement?
            for (constant in members.filter { it.kind == ElementKind.ENUM_CONSTANT }) {
                appendAnnotations(constant)
                append(name(constant.simpleName))
                constructor?.parameters?.takeIf { it.isNotEmpty() }?.joinTo(this, ", ", "(", ")") { asmDefaultValue(it.asType()) }
                append(",\n")
            }
            append(";\n")
        }
        for (member in members) {
            when (member.kind) {
                ElementKind.ENUM_CONSTANT -> {}
                ElementKind.FIELD -> {
                    // A record's instance fields are its components
                    if (!isRecord || Modifier.STATIC in member.modifiers) appendField(member as VariableElement)
                }
                ElementKind.METHOD, ElementKind.CONSTRUCTOR -> {
                    if (!isImplicitEnumMethod(member as ExecutableElement, type)) appendMethod(member, type)
                }
                ElementKind.CLASS, ElementKind.INTERFACE, ElementKind.ENUM, ElementKind.ANNOTATION_TYPE -> appendClass(member as TypeElement)
                else -> if (member.kind.name == "RECORD") appendClass(member as TypeElement)
            }
            append('\n')
        }
        append("}\n")
    }

    /** `values()` and `valueOf(String)`, which Java declares implicitly in an enum. */
    private fun isImplicitEnumMethod(method: ExecutableElement, owner: TypeElement): Boolean {
        if (owner.kind != ElementKind.ENUM || method.kind != ElementKind.METHOD || Modifier.STATIC !in method.modifiers) return false
        val parameters = method.parameters
        return when (method.simpleName.toString()) {
            "values" -> parameters.isEmpty()
            "valueOf" -> parameters.size == 1 && qualifiedName(parameters.single().asType()) == "java.lang.String"
            else -> false
        }
    }

    private fun StringBuilder.appendField(field: VariableElement) {
        appendDocComment(field)
        appendModifiers(field, field.modifiers)
        append(typeText(field.asType())).append(' ').append(name(field.simpleName))
        val constant = field.constantValue
        when {
            constant != null -> append(" = ").append(literal(constant))
            Modifier.FINAL in field.modifiers -> append(" = ").append(asmDefaultValue(field.asType()))
        }
        append(";\n")
    }

    private fun StringBuilder.appendMethod(method: ExecutableElement, owner: TypeElement) {
        val isConstructor = method.kind == ElementKind.CONSTRUCTOR
        val isRecord = owner.kind.name == "RECORD"
        appendDocComment(method)
        // Enum constructors are implicitly private
        appendModifiers(method, method.modifiers.filter { !isConstructor || owner.kind != ElementKind.ENUM || it != Modifier.PRIVATE })
        if (isConstructor) {
            append(name(owner.simpleName))
        } else {
            if (method.typeParameters.isNotEmpty()) appendTypeParameters(method.typeParameters)
            append(typeText(method.returnType)).append(' ').append(name(method.simpleName))
        }
        val parameters = method.parameters
        parameters.withIndex().joinTo(this, ", ", "(", ")") { [index, parameter] ->
            buildString {
                appendModifiers(parameter, parameter.modifiers)
                val type = parameter.asType()
                val isVararg = method.isVarArgs && index == parameters.lastIndex
                append(if (isVararg && type is ArrayType) arrayText(type, isVararg = true) else typeText(type))
                append(' ').append(name(parameter.simpleName))
            }
        }
        appendTypes(" throws ", method.thrownTypes)

        val defaultValue = method.defaultValue
        val components = if (isRecord) recordComponents(owner) else emptyList()
        val statements: List<String>? = when {
            defaultValue != null -> {
                append(" default ").append(annotationValue(defaultValue)).append(";")
                null
            }
            Modifier.ABSTRACT in method.modifiers -> {
                append(";")
                null
            }
            isConstructor && owner.kind == ElementKind.ENUM -> emptyList()
            isConstructor && isRecord && isCanonical(method, components) ->
                components.zip(parameters) { component, parameter -> "this.${name(component.simpleName)} = ${name(parameter.simpleName)};" }
            isConstructor && isRecord -> listOf(components.joinToString(", ", "this(", ");") { recordDelegationArgument(it.asType()) })
            isConstructor -> superConstructorCall(owner)
            method.returnType.kind == TypeKind.VOID -> emptyList()
            // Unlike `return null`, `throw null` compiles for any return type
            else -> listOf("throw null;")
        }
        if (statements != null) {
            append(" {\n")
            statements.joinTo(this, "\n")
            append("\n}")
        }
    }

    private fun isCanonical(constructor: ExecutableElement, components: List<Element>): Boolean {
        val types = processingEnv.typeUtils
        val parameters = constructor.parameters
        return parameters.size == components.size && parameters.zip(components).all { [parameter, component] ->
            types.isSameType(types.erasure(parameter.asType()), types.erasure(component.asType()))
        }
    }

    private fun recordDelegationArgument(type: TypeMirror): String = when (type.kind) {
        // Casts avoid ambiguity between constructors and narrow the int `0`
        TypeKind.BYTE, TypeKind.SHORT -> "(${type.kind.name.lowercase()}) 0"
        TypeKind.DECLARED, TypeKind.ARRAY, TypeKind.ERROR, TypeKind.TYPEVAR -> "(${typeText(type)}) null"
        else -> asmDefaultValue(type)
    }

    /** The writer calls the first public or protected constructor of the superclass, or that of `Any`. */
    private fun superConstructorCall(owner: TypeElement): List<String> {
        val superclass = owner.superclass
        val superElement = (superclass as? DeclaredType)?.takeIf { superclass.kind == TypeKind.DECLARED }?.asElement()
        if (superElement == null || superElement.kind != ElementKind.CLASS && superElement.kind != ElementKind.ENUM ||
            qualifiedName(superclass) == "java.lang.Object"
        ) {
            return listOf("super();")
        }
        val constructor = superElement.enclosedElements.firstOrNull {
            it.kind == ElementKind.CONSTRUCTOR && (Modifier.PUBLIC in it.modifiers || Modifier.PROTECTED in it.modifiers)
        } as ExecutableElement? ?: return emptyList()
        return listOf(constructor.parameters.joinToString(", ", "super(", ");") { irDefaultValue(it.asType()) })
    }

    @Suppress("UNCHECKED_CAST")
    private fun recordComponents(record: TypeElement): List<Element> =
        TypeElement::class.java.getMethod("getRecordComponents").invoke(record) as List<Element>

    private fun StringBuilder.appendDocComment(element: Element) {
        val text = processingEnv.elementUtils.getDocComment(element) ?: return
        append("/**\n")
        for (line in text.lines()) {
            append(" *")
            if (line.firstOrNull()?.let { it > ' ' } == true) append(' ')
            append(line).append('\n')
        }
        append(" */\n")
    }

    private fun StringBuilder.appendModifiers(element: Element, modifiers: Collection<Modifier>) {
        appendAnnotations(element)
        for (modifier in modifiers) append(modifier).append(' ')
    }

    private fun StringBuilder.appendAnnotations(element: Element) {
        for (annotation in element.annotationMirrors) append(annotationText(annotation, isArgument = false)).append('\n')
    }

    private fun StringBuilder.appendTypeParameters(parameters: List<TypeParameterElement>) {
        if (parameters.isEmpty()) return
        parameters.joinTo(this, ", ", "<", ">") { parameter ->
            buildString {
                for (annotation in parameter.annotationMirrors) append(annotationText(annotation, isArgument = false)).append(' ')
                append(name(parameter.simpleName))
                parameter.bounds.joinTo(this, " & ", " extends ") { typeText(it) }
            }
        }
    }

    private fun StringBuilder.appendTypes(prefix: String, types: List<TypeMirror>) {
        if (types.isNotEmpty()) types.joinTo(this, ", ", prefix) { typeText(it) }
    }

    private fun annotationText(annotation: AnnotationMirror, isArgument: Boolean): String = buildString {
        val element: Element? = annotation.annotationType.asElement()
        val owner = element?.enclosingElement
        val isOfFilePackage = !isArgument && filePackage.isNotEmpty() &&
                owner is PackageElement && owner.qualifiedName.contentEquals(filePackage)
        append('@').append(if (element != null && isOfFilePackage) name(element.simpleName) else typeText(annotation.annotationType))
        annotation.elementValues.entries.joinTo(this, ", ", "(", ")") { [method, value] ->
            "${name(method.simpleName)} = ${annotationValue(value)}"
        }
    }

    private fun annotationValue(value: AnnotationValue): String = when (val v = value.value) {
        is TypeMirror -> typeText(v) + ".class"
        is VariableElement -> "${qualified((v.enclosingElement as TypeElement).qualifiedName)}.${name(v.simpleName)}"
        is AnnotationMirror -> annotationText(v, isArgument = true)
        is List<*> -> v.joinToString(", ", "{", "}") { annotationValue(it as AnnotationValue) }
        else -> literal(v)
    }

    private fun arrayText(type: ArrayType, isVararg: Boolean): String {
        // From the outermost dimension in; the outermost one is the `...` of a vararg
        val dimensions = mutableListOf<String>()
        var element: TypeMirror = type
        while (element is ArrayType) {
            dimensions += element.annotationMirrors.joinToString("") { " " + annotationText(it, isArgument = false) + " " }
            element = element.componentType
        }
        return buildString {
            append(typeText(element))
            for (dimension in if (isVararg) dimensions.drop(1) else dimensions) append(dimension).append("[]")
            if (isVararg) append(dimensions.first()).append("...")
        }
    }

    private fun typeText(type: TypeMirror): String {
        val annotations = type.annotationMirrors.joinToString("") { annotationText(it, isArgument = false) + " " }
        return when (type.kind) {
            TypeKind.ARRAY -> arrayText(type as ArrayType, isVararg = false)
            TypeKind.DECLARED, TypeKind.ERROR -> {
                val declared = type as DeclaredType
                val outer = declared.enclosingType
                val name = if (outer.kind == TypeKind.DECLARED) {
                    "${typeText(outer)}.$annotations${name(declared.asElement().simpleName)}"
                } else {
                    val qualifiedName = qualifiedName(declared).ifEmpty { declared.toString().substringBefore('<') }
                    val dot = qualifiedName.lastIndexOf('.')
                    qualified(qualifiedName.substring(0, dot + 1)) + annotations + name(qualifiedName.substring(dot + 1))
                }
                val arguments = declared.typeArguments
                if (arguments.isEmpty()) name else arguments.joinToString(", ", "$name<", ">") { typeText(it) }
            }
            TypeKind.WILDCARD -> {
                val wildcard = type as WildcardType
                annotations + when {
                    wildcard.extendsBound != null -> "? extends " + typeText(wildcard.extendsBound)
                    wildcard.superBound != null -> "? super " + typeText(wildcard.superBound)
                    else -> "?"
                }
            }
            TypeKind.TYPEVAR -> annotations + name((type as TypeVariable).asElement().simpleName)
            else -> annotations + if (type.kind.isPrimitive || type.kind == TypeKind.VOID) type.kind.name.lowercase() else type.toString()
        }
    }

    private fun name(text: CharSequence): String {
        val string = text.toString()
        if (SourceVersion.isIdentifier(string) && !SourceVersion.isKeyword(string)) return string
        val index = opaqueNames.indexOf(string).takeIf { it >= 0 } ?: opaqueNames.size.also { opaqueNames += string }
        return "__StubDump${index}__"
    }

    /** A qualified name, or a package prefix ending with a dot. */
    private fun qualified(text: CharSequence): String = text.split('.').joinToString(".") { if (it.isEmpty()) it else name(it) }

    private fun qualifiedName(type: TypeMirror): String =
        ((type as? DeclaredType)?.asElement() as? TypeElement)?.qualifiedName?.toString().orEmpty()

    /** The writer's constant, as `makeValueOfPrimitiveTypeOrString` writes it. */
    private fun literal(value: Any?): String = when (value) {
        null -> "null"
        is String -> buildString {
            append('"')
            StringUtilsKt.escapeStringCharacters(value.length, value, "\"", this)
            append('"')
        }
        is Char -> buildString {
            append('\'')
            StringUtilsKt.escapeStringCharacters(1, value.toString(), "'", this)
            append('\'')
        }
        is Byte -> "(byte)${value.toInt()}"
        is Short -> "(short)${value.toInt()}"
        is Long -> "${value}L"
        is Float -> if (value.isFinite()) "${value}F" else "${specialFpNumerator(value.toDouble())}F / 0.0F"
        is Double -> if (value.isFinite()) "$value" else "${specialFpNumerator(value)} / 0.0"
        else -> value.toString()
    }

    private fun specialFpNumerator(value: Double): Double = if (value.isNaN()) 0.0 else 1.0 * value.sign

    /** `getDefaultValue` of the writer, for enum constant arguments and final fields. */
    private fun asmDefaultValue(type: TypeMirror): String = when (type.kind) {
        TypeKind.BYTE, TypeKind.SHORT -> "0"
        else -> irDefaultValue(type)
    }

    /** `IrConstImpl.defaultValueForType`, for superclass constructor arguments. */
    private fun irDefaultValue(type: TypeMirror): String = literal(
        when (type.kind) {
            TypeKind.BOOLEAN -> false
            TypeKind.CHAR -> '\u0000'
            TypeKind.BYTE -> 0.toByte()
            TypeKind.SHORT -> 0.toShort()
            TypeKind.INT -> 0
            TypeKind.LONG -> 0L
            TypeKind.FLOAT -> 0.0F
            TypeKind.DOUBLE -> 0.0
            else -> null
        }
    )
}
