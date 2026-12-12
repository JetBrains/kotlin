/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.backend.jvm.ir.fileParent
import org.jetbrains.kotlin.cli.common.messages.OutputMessageUtil
import org.jetbrains.kotlin.cli.reportOutput
import org.jetbrains.kotlin.config.fileMappingTracker
import org.jetbrains.kotlin.config.reportOutputFiles
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.isInterface
import org.jetbrains.kotlin.kapt.KaptContextForStubGeneration
import org.jetbrains.kotlin.kapt.base.KaptFlag
import org.jetbrains.kotlin.kapt.stubs.KaptLineMappingCollector
import org.jetbrains.kotlin.kapt.stubs.KaptStubConverter.KaptStub
import org.jetbrains.kotlin.kapt.stubs.KaptStubDirectConverter
import org.jetbrains.kotlin.kapt.stubs.SignatureParser
import org.jetbrains.kotlin.kapt.stubs.containsErrorTypes
import org.jetbrains.kotlin.kapt.stubs.getParametersInfo
import org.jetbrains.kotlin.kapt.util.CompilerConfigurationBackedKaptLogger
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.tree.AnnotationNode
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import org.jetbrains.org.objectweb.asm.tree.FieldNode
import org.jetbrains.org.objectweb.asm.tree.MethodNode
import java.util.IdentityHashMap

/**
 * Writes, in the stub task, the origin file ([ClsClassOrigin]) of every compiled class with an `IrClass` origin into the stubs
 * directory, and reports it to the incremental compilation with the class's source files, as the stubs and their `.kapt_metadata` are.
 * The facts are computed by the rules the model applied to the origins in memory before the split.
 */
internal class ClsOriginWriter(
    private val kaptContext: KaptContextForStubGeneration,
    private val logger: CompilerConfigurationBackedKaptLogger,
) {
    private val lineMappings = KaptLineMappingCollector(kaptContext)
    private val firInitializers = ClsFirInitializers(kaptContext)

    /** Returns the number of files written. */
    fun write(): Int {
        val dir = kaptContext.options.stubsOutputDir
        val configuration = kaptContext.configuration
        val outputs = kaptContext.classFileFactory.asList().associateBy { it.relativePath.removeSuffix(".class") }
        val correctedTypes = ClsCorrectedTypes(kaptContext).apply { convert() }
        var count = 0
        for (node in kaptContext.compiledClasses) {
            val irClass = kaptContext.origins[node]?.declaration as? IrClass ?: continue
            // Without an output there is no classfile, so the processing would never read the origin.
            val output = outputs[node.name] ?: continue
            val file = ClsClassOrigin.fileOf(dir, node.name)
            val positionsFile = ClsPositions.fileOf(dir, node.name)
            // Reported before they are written, as the IC transaction stashes away a file that exists when it is registered.
            for (written in listOf(file, positionsFile)) {
                configuration.fileMappingTracker?.let { tracker ->
                    if (output.generatedForCompilerPlugin) tracker.recordOutputFileGeneratedForPlugin(written)
                    else tracker.recordSourceFilesToOutputFileMapping(output.sourceFiles, written)
                }
                if (configuration.reportOutputFiles) {
                    logger.configuration.reportOutput(OutputMessageUtil.formatOutputMessage(output.sourceFiles, written))
                }
            }
            originOf(node, irClass, correctedTypes).write(file)
            ClsPositions(
                lineMappings.getPosition(node),
                node.fields.mapNotNull { field -> lineMappings.getPosition(node, field)?.let { field.name to it } }.toMap(),
                node.methods.mapNotNull { method -> lineMappings.getPosition(node, method)?.let { (method.name + method.desc) to it } }
                    .toMap(),
            ).write(positionsFile)
            count++
        }
        return count
    }

    private fun originOf(node: ClassNode, irClass: IrClass, correctedTypes: ClsCorrectedTypes): ClsClassOrigin {
        registerPositions(node)
        val classPosition = lineMappings.getPosition(node)
        fun offsetOf(position: org.jetbrains.kotlin.kapt.base.stubs.KotlinPosition?): Int =
            if (classPosition != null && position != null && position.path == classPosition.path) position.pos else ClsClassOrigin.NO_OFFSET

        val nestedNodes = node.innerClasses.filter { it.outerName == node.name && it.name != node.name }
            .mapNotNull { inner -> kaptContext.compiledClassByName[inner.name] }
        nestedNodes.forEach { registerPositions(it) }
        val nestedOffsets = nestedNodes.associate { it.name to offsetOf(lineMappings.getPosition(it)) }
        val fieldOffsets = node.fields.associate { it.name to offsetOf(lineMappings.getPosition(node, it)) }
        val methodOffsets = node.methods.associate { (it.name + it.desc) to offsetOf(lineMappings.getPosition(node, it)) }
        // Members are only ordered against each other, so the file keeps the rank of each offset among the class's members: an edit that
        // only shifts declarations leaves the file unchanged, as it leaves the stub unchanged.
        val ranks = (nestedOffsets.values + fieldOffsets.values + methodOffsets.values).filter { it != ClsClassOrigin.NO_OFFSET }
            .distinct().sorted().withIndex().associate { it.value to it.index }
        fun rankOf(offset: Int?): Int = offset?.let { ranks[it] } ?: ClsClassOrigin.NO_OFFSET

        val fields = node.fields.associate { field ->
            val origin = kaptContext.origins[field]?.declaration
            field.name to ClsFieldOrigin(
                rankOf(fieldOffsets[field.name]),
                origin?.let { firInitializers.docComment(it) },
                firInitializers.stubConstant(field, origin),
                correctedTypes.fieldTypes[field],
                correctedTypes.annotationTypes(field.visibleAnnotations, field.invisibleAnnotations),
                correctedTypes.classLiterals(field.visibleAnnotations, field.invisibleAnnotations),
                correctedTypes.errorArguments(field.visibleAnnotations, field.invisibleAnnotations),
            )
        }

        val methods = LinkedHashMap<String, ClsMethodOrigin>()
        for (method in node.methods) {
            val declaration = kaptContext.origins[method]?.declaration as? IrFunction ?: continue
            val parameters = method.getParametersInfo(node, irClass.isInner, declaration)
            val parameterNames = parameters.map { it.name }
            val stubTypes = correctedTypes.methods[method]
            check(stubTypes == null || stubTypes.parameterTypes.size == parameterNames.size) { "Unaligned parameters of ${method.name}" }
            methods[method.name + method.desc] = ClsMethodOrigin(
                declaration is IrSimpleFunction && isJvmOverride(declaration),
                rankOf(methodOffsets[method.name + method.desc]),
                firInitializers.docComment(declaration),
                parameterNames,
                stubTypes?.returnType,
                stubTypes?.parameterTypes ?: List(parameterNames.size) { null },
                correctedTypes.annotationTypes(method.visibleAnnotations, method.invisibleAnnotations),
                parameters.map { correctedTypes.annotationTypes(it.visibleAnnotations, it.invisibleAnnotations) },
                correctedTypes.classLiterals(method.visibleAnnotations, method.invisibleAnnotations),
                parameters.map { correctedTypes.classLiterals(it.visibleAnnotations, it.invisibleAnnotations) },
                correctedTypes.errorArguments(method.visibleAnnotations, method.invisibleAnnotations),
                parameters.map { correctedTypes.errorArguments(it.visibleAnnotations, it.invisibleAnnotations) },
            )
        }

        val parent = irClass.parent as? IrClass
        val supertypes = correctedTypes.supertypes[node]
        return ClsClassOrigin(
            isInner = irClass.isInner,
            parentKind = when {
                parent == null -> ClsClassOrigin.PARENT_NOT_A_CLASS
                parent.isInterface -> ClsClassOrigin.PARENT_INTERFACE
                else -> ClsClassOrigin.PARENT_CLASS
            },
            stripMetadata = kaptContext.options[KaptFlag.STRIP_METADATA],
            correctErrorTypes = kaptContext.options[KaptFlag.CORRECT_ERROR_TYPES],
            hasPosition = classPosition != null,
            kdoc = firInitializers.docComment(irClass),
            nestedOffsets = nestedOffsets.mapValues { rankOf(it.value) },
            fields = fields,
            methods = methods,
            imports = correctedTypes.imports[node].orEmpty(),
            superclass = supertypes?.superclass,
            interfaces = supertypes?.interfaces,
            annotationTypes = correctedTypes.annotationTypes(node.visibleAnnotations, node.invisibleAnnotations),
            annotationClassLiterals = correctedTypes.classLiterals(node.visibleAnnotations, node.invisibleAnnotations),
            annotationErrorArguments = correctedTypes.errorArguments(node.visibleAnnotations, node.invisibleAnnotations),
        )
    }

    private fun ClsCorrectedTypes.annotationTypes(visible: List<AnnotationNode>?, invisible: List<AnnotationNode>?): List<String?> {
        if (!kaptContext.options[KaptFlag.CORRECT_ERROR_TYPES]) return emptyList()
        return (visible.orEmpty() + invisible.orEmpty()).filter { it.desc == NON_EXISTENT_CLASS_DESC }
            .map { annotation -> annotationTypes[annotation]?.takeIf { it != "java.lang.Object" } }
    }

    private fun ClsCorrectedTypes.classLiterals(
        visible: List<AnnotationNode>?,
        invisible: List<AnnotationNode>?,
    ): List<Map<String, List<String>>?> = (visible.orEmpty() + invisible.orEmpty()).map { classLiterals[it] }

    private fun ClsCorrectedTypes.errorArguments(
        visible: List<AnnotationNode>?,
        invisible: List<AnnotationNode>?,
    ): List<Map<String, String>?> = (visible.orEmpty() + invisible.orEmpty()).map { errorArguments[it] }

    private fun registerPositions(node: ClassNode) {
        lineMappings.registerClass(node)
        node.fields.forEach { lineMappings.registerField(node, it) }
        node.methods.forEach { lineMappings.registerMethod(node, it) }
    }

    private fun isJvmOverride(function: IrSimpleFunction): Boolean = when {
        function.overriddenSymbols.isEmpty() -> false
        function.annotations.none { it.type.classFqName?.asString() == "kotlin.jvm.JvmExposeBoxed" } -> true
        else -> function.overriddenSymbols.any { it.owner.name == function.name }
    }
}

/**
 * What the stubs have and the classfiles lack: the class literals of unresolved types in annotation arguments and, with
 * `correctErrorTypes`, the types the converter corrects and the imports. Runs the direct converter and, instead of stubs, keeps the
 * imports, the types of `error.NonExistentClass` annotations, those class literals and, for every member whose conversion corrected a
 * type, its stub types. Only the classes and members that can have any of these are converted.
 */
private class ClsCorrectedTypes(kaptContext: KaptContextForStubGeneration) : KaptStubDirectConverter(kaptContext, false) {
    class Method(val returnType: String?, val parameterTypes: List<String>)
    class Supertypes(val superclass: String?, val interfaces: List<String>)

    private val correctErrorTypes = kaptContext.options[KaptFlag.CORRECT_ERROR_TYPES]

    val imports = IdentityHashMap<ClassNode, List<String>>()
    val supertypes = IdentityHashMap<ClassNode, Supertypes>()
    val fieldTypes = IdentityHashMap<FieldNode, String>()
    val methods = IdentityHashMap<MethodNode, Method>()
    val annotationTypes = IdentityHashMap<AnnotationNode, String>()
    val classLiterals = IdentityHashMap<AnnotationNode, Map<String, List<String>>>()
    val errorArguments = IdentityHashMap<AnnotationNode, Map<String, String>>()

    private val stubClasses = ArrayList<ClassNode>()
    private val parameterTypes = ArrayList<String>()

    // The converter makes a member right after converting its types, so the corrections since the last member are its own. A correction
    // for no member, e.g. one the converter then skips, counts for the next one, which only keeps the stub types it has anyway.
    private var seenCorrections = 0

    private fun corrected(): Boolean = (correctedTypeCount != seenCorrections).also { seenCorrections = correctedTypeCount }

    override fun makeStubForTopLevelClass(
        declaration: IrDeclaration,
        lineMappings: KaptLineMappingCollector,
        packageName: String,
        clazz: ClassNode,
    ): KaptStub? {
        stubClasses.clear()
        if (convertedTopLevelClasses.none { it == clazz.name || it.startsWith(clazz.name + "$") }) return null
        val simpleName = convertClass(clazz, lineMappings, packageName)?.first ?: return null
        val stubImports = convertImports(findFirFile(declaration), simpleName)
        stubClasses.forEach { imports[it] = stubImports }
        return null
    }

    override fun annotationConverted(annotation: AnnotationNode, type: String, arguments: List<String>) {
        if (annotation.desc == NON_EXISTENT_CLASS_DESC) annotationTypes[annotation] = type
        val classfileValues = annotation.values.orEmpty().chunked(2).associate { it[0] as String to it[1] }
        val literalsByArgument = LinkedHashMap<String, List<String>>()
        val errorsByArgument = LinkedHashMap<String, String>()
        for (argument in arguments) {
            // `name = value`, as `makeAssignExpression` writes it.
            val name = argument.substringBefore(" = ")
            val value = argument.substringAfter(" = ")
            val literals = classLiterals(value)
            if (literals == null) {
                if (name !in classfileValues) errorsByArgument[name] = value
                continue
            }
            val classfileLiterals = when (val classfileValue = classfileValues[name]) {
                is Type -> 1
                is List<*> -> classfileValue.count { it is Type }
                else -> 0
            }
            if (literals.size > classfileLiterals) literalsByArgument[name] = literals
        }
        // The annotations in the arguments were converted before this one: their entries move here, by the path to their argument.
        for ([name, value] in classfileValues) {
            val nested = when (value) {
                is AnnotationNode -> listOf("$name." to value)
                is List<*> -> value.withIndex().mapNotNull { [index, element] ->
                    (element as? AnnotationNode)?.let { "$name.$index." to it }
                }
                else -> emptyList()
            }
            for ([prefix, node] in nested) {
                classLiterals.remove(node)?.forEach { [path, literals] -> literalsByArgument[prefix + path] = literals }
                errorArguments.remove(node)?.forEach { [path, text] -> errorsByArgument[prefix + path] = text }
            }
        }
        if (literalsByArgument.isNotEmpty()) classLiterals[annotation] = literalsByArgument
        if (errorsByArgument.isNotEmpty()) errorArguments[annotation] = errorsByArgument
    }

    // The types of a class literal or an array of them, as `makeSelect` and `makeArray` write them; `null` for another value.
    private fun classLiterals(value: String): List<String>? {
        val elements =
            if (value.startsWith("{")) value.removeSurrounding("{", "}").split(", ").filter { it.isNotEmpty() } else listOf(value)
        return elements.map { if (it.endsWith(".class")) it.removeSuffix(".class") else return null }
    }

    // The top-level classes whose stub classes (by name: nested ones, enum entry bodies and, to be safe, local ones) can have anything to
    // keep; the others are not converted.
    private val convertedTopLevelClasses: List<String> by lazy {
        kaptContext.compiledClasses.filter { node -> mayKeep(node) || node.fields.any { mayKeep(it) } || node.methods.any { mayKeep(it) } }
            .map { it.name }
    }

    override fun skipsMember(member: Any): Boolean = !mayKeep(member)

    // A superset of what the converter keeps for a class or member: a corrected type needs an error type in the IR or the classfile, an
    // annotation type needs an `error.NonExistentClass` annotation, and a class literal an unresolved reference. Supertypes are checked
    // as the converter decides.
    private fun mayKeep(node: Any): Boolean {
        val declaration = kaptContext.origins[node]?.declaration
        if (declaration != null && hasUnresolvedReference(declaration.annotations)) return true
        if (declaration is IrFunction && declaration.parameters.any { hasUnresolvedReference(it.annotations) }) return true
        if (!correctErrorTypes) return false
        return when (node) {
            is ClassNode -> hasErrorAnnotation(node.visibleAnnotations, node.invisibleAnnotations) ||
                    declaration != null && correctsSuperTypes(node, declaration, declaration.fileParent.packageFqName.asString())
            is FieldNode -> hasErrorAnnotation(node.visibleAnnotations, node.invisibleAnnotations) ||
                    ERROR_CLASS in node.desc || node.signature?.contains(ERROR_CLASS) == true ||
                    (declaration as? IrField)?.type?.containsErrorTypes() == true
            is MethodNode -> hasErrorAnnotation(node.visibleAnnotations, node.invisibleAnnotations) ||
                    node.visibleParameterAnnotations?.any { hasErrorAnnotation(it, null) } == true ||
                    node.invisibleParameterAnnotations?.any { hasErrorAnnotation(it, null) } == true ||
                    ERROR_CLASS in node.desc || node.signature?.contains(ERROR_CLASS) == true ||
                    declaration is IrFunction &&
                    (declaration.returnType.containsErrorTypes() || declaration.parameters.any { it.type.containsErrorTypes() })
            else -> true
        }
    }

    private fun hasErrorAnnotation(visible: List<AnnotationNode>?, invisible: List<AnnotationNode>?): Boolean =
        visible?.any { it.desc == NON_EXISTENT_CLASS_DESC } == true || invisible?.any { it.desc == NON_EXISTENT_CLASS_DESC } == true

    override fun makeSingleImport(fqName: FqName): String = fqName.asString()

    override fun makeStarImport(fqName: FqName): String = fqName.asString() + ".*"

    override fun makeClassDecl(
        clazz: ClassNode,
        simpleName: String,
        modifiers: String,
        genericType: SignatureParser.ClassGenericSignature<String, String>,
        superTypes: ClassSupertypes<String>,
        enumValues: List<String>,
        members: List<ClassMember<String>>,
        recordComponents: List<String>?,
    ): String {
        if (corrected()) supertypes[clazz] = Supertypes(superTypes.superClass, superTypes.interfaces)
        stubClasses += clazz
        return ""
    }

    override fun makeField(field: FieldNode, modifiers: String, initializer: String?, convertedType: String): String {
        if (corrected()) fieldTypes[field] = convertedType
        return ""
    }

    override fun makeRecordComponent(field: FieldNode, modifiers: String, convertedType: String): String =
        makeField(field, modifiers, null, convertedType)

    override fun makeParameter(name: String, type: String, modifiers: String): String {
        parameterTypes += type
        return ""
    }

    override fun makeMethod(
        method: MethodNode,
        irClass: IrClass,
        modifiers: String,
        genericSignature: SignatureParser.MethodGenericSignature<String, String>,
        parameters: List<String>,
        exceptionTypes: List<String>,
        body: String?,
        defaultValue: String?,
    ): String {
        if (corrected()) methods[method] = Method(genericSignature.returnType, parameterTypes.toList())
        parameterTypes.clear()
        return ""
    }
}

private const val ERROR_CLASS = "error/NonExistentClass"
private const val NON_EXISTENT_CLASS_DESC = "L$ERROR_CLASS;"
