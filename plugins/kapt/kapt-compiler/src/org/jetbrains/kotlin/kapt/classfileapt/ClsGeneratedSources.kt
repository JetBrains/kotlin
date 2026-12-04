/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import com.sun.source.doctree.DocTree
import com.sun.source.tree.AnnotatedTypeTree
import com.sun.source.tree.AnnotationTree
import com.sun.source.tree.ArrayTypeTree
import com.sun.source.tree.AssignmentTree
import com.sun.source.tree.BinaryTree
import com.sun.source.tree.ClassTree
import com.sun.source.tree.CompilationUnitTree
import com.sun.source.tree.ConditionalExpressionTree
import com.sun.source.tree.ExpressionTree
import com.sun.source.tree.IdentifierTree
import com.sun.source.tree.LiteralTree
import com.sun.source.tree.MemberSelectTree
import com.sun.source.tree.MethodTree
import com.sun.source.tree.ModifiersTree
import com.sun.source.tree.NewArrayTree
import com.sun.source.tree.NewClassTree
import com.sun.source.tree.ParameterizedTypeTree
import com.sun.source.tree.ParenthesizedTree
import com.sun.source.tree.PrimitiveTypeTree
import com.sun.source.tree.Tree
import com.sun.source.tree.TypeCastTree
import com.sun.source.tree.TypeParameterTree
import com.sun.source.tree.UnaryTree
import com.sun.source.tree.VariableTree
import com.sun.source.tree.WildcardTree
import com.sun.source.util.DocTrees
import com.sun.source.util.TreePath
import com.sun.tools.javac.api.JavacTool
import com.sun.tools.javac.code.Flags
import com.sun.tools.javac.tree.JCTree
import org.jetbrains.kotlin.kapt.base.incremental.SourceFileStructure
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.TypeReference
import org.jetbrains.org.objectweb.asm.tree.AnnotationNode
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import org.jetbrains.org.objectweb.asm.tree.FieldNode
import org.jetbrains.org.objectweb.asm.tree.InnerClassNode
import org.jetbrains.org.objectweb.asm.tree.MethodNode
import org.jetbrains.org.objectweb.asm.tree.RecordComponentNode
import org.jetbrains.org.objectweb.asm.tree.TypeAnnotationNode
import java.io.File
import javax.annotation.processing.Messager
import javax.lang.model.element.Element
import javax.lang.model.element.ElementKind
import javax.lang.model.element.Modifier
import javax.lang.model.element.TypeElement
import javax.lang.model.element.VariableElement
import javax.lang.model.type.TypeKind
import javax.tools.Diagnostic
import javax.tools.DiagnosticListener
import javax.tools.JavaFileObject

/**
 * The sources and classes the processors generate, entered into the model for the next round as javac enters them
 * (`JavacProcessingEnvironment.Round`). Each class a source declares, top-level or member, becomes a source class of [ClsEnv]: a
 * [ClassNode] with its declarations as javac enters them (`TypeEnter`), without bodies, and a [ClsClassOrigin] with what javac reads from
 * the source. The supertypes, the types of fields, methods and parameters, and the class literals of annotations stay as written and
 * resolve when the model shows them ([ClsCorrectedTypeResolver]); the rest resolves when the sources are entered, and each round enters
 * all of them again, as javac does, so a name generated in a later round resolves then. A generated classfile is a library class, as
 * javac reads it. With [structures], the structure of each source is recorded when it is entered, as KAPT3's listener records it.
 */
internal class ClsGeneratedSources(
    private val env: ClsEnv,
    private val elements: ClsElementUtils,
    private val structures: ClsIncremental?,
) {
    private val sources = ArrayList<Source>()

    /** The top-level classes of the sources entered so far. */
    val topLevelClasses: List<ClsTypeElement>
        get() = sources.flatMap { it.topLevel }.mapNotNull { name -> env.typeElement(name)?.takeIf { env.isGenerated(it) } }

    /**
     * Parses [sources], enters them and the classfiles [classes], and starts the next round ([ClsEnv.newRound]). Returns that round's root
     * elements: the top-level classes of [sources], the classes of [classes], then the packages of their `package-info` files. A source
     * that does not parse is reported to [messager], and nothing is entered, as javac does.
     */
    fun enter(sources: List<File>, classes: List<File>, messager: Messager): List<Element> {
        if (sources.isEmpty() && classes.isEmpty()) return emptyList()
        val parsed = parse(sources, messager) ?: return emptyList()
        this.sources += parsed
        val entry = Entry()
        this.sources.forEach(entry::collect)
        val entered = LinkedHashMap<String, Pair<ClassNode, ClsClassOrigin>>()
        for (decl in entry.decls.values) entered[decl.internalName] = entry.build(decl)
        for (source in this.sources) entry.packageInfo(source)?.let { entered[packagePrefix(source.packageName) + "package-info"] = it }
        env.enterGenerated(entered)
        val classfiles = classes.filter { it.isFile }.map { it.readBytes() }.associateBy { ClassReader(it).className }
        env.enterGeneratedClassfiles(classfiles)
        env.newRound()
        if (structures != null) for (source in parsed) structures.addGeneratedStructure(source.file) { entry.structure(source) }

        val roots = ArrayList<Element>()
        parsed.flatMap { it.topLevel }.mapNotNullTo(roots) { name -> env.typeElement(name)?.takeIf { env.isGenerated(it) } }
        classfiles.keys.filter { !it.endsWith("/package-info") }.mapNotNullTo(roots) { env.typeElement(it) }
        parsed.filter { it.isPackageInfo }.mapTo(roots) { env.packageElement(it.packageName) }
        for (name in classfiles.keys.filter { it.endsWith("/package-info") }) {
            roots += env.packageElement(name.substringBeforeLast('/').replace('/', '.'))
        }
        return roots
    }

    private fun parse(files: List<File>, messager: Messager): List<Source>? {
        if (files.isEmpty()) return emptyList()
        val javac = JavacTool.create()
        val errors = ArrayList<Diagnostic<out JavaFileObject>>()
        val listener = DiagnosticListener<JavaFileObject> { if (it.kind == Diagnostic.Kind.ERROR) errors += it }
        javac.getStandardFileManager(null, null, Charsets.UTF_8).use { fileManager ->
            val task = javac.getTask(null, fileManager, listener, null, null, fileManager.getJavaFileObjectsFromFiles(files))
            val units = task.parse().toList()
            for (error in errors) {
                messager.printMessage(Diagnostic.Kind.ERROR, "${error.source?.name}:${error.lineNumber}: ${error.getMessage(null)}")
            }
            if (errors.isNotEmpty()) return null
            val docTrees = DocTrees.instance(task)
            return units.map { Source(File(it.sourceFile.toUri()), it, docTrees) }
        }
    }

    /** A generated source: its file, its tree and the doc comments javac's parser kept. */
    private class Source(val file: File, val tree: CompilationUnitTree, val docTrees: DocTrees) {
        val packageName = tree.packageName?.toString().orEmpty()
        val imports = tree.imports.filter { !it.isStatic }.map { it.qualifiedIdentifier.toString() }
        val staticImports = tree.imports.filter { it.isStatic }.map { it.qualifiedIdentifier.toString() }
        val isPackageInfo = tree.sourceFile.isNameCompatible("package-info", JavaFileObject.Kind.SOURCE)
        val topLevel = tree.typeDecls.filterIsInstance<ClassTree>().map { packagePrefix(packageName) + it.simpleName }
    }

    /** A class declared in a generated source. */
    private class Decl(val source: Source, val tree: ClassTree, val path: TreePath, val internalName: String, val outer: Decl?) {
        val members = LinkedHashMap<String, Decl>()
        val isInterface: Boolean get() = tree.kind == Tree.Kind.INTERFACE || tree.kind == Tree.Kind.ANNOTATION_TYPE
        val isRecord: Boolean get() = tree.kind.name == "RECORD"

        /** A record's components: its instance fields, which only its header declares. */
        val components: List<VariableTree>
            get() = if (!isRecord) emptyList()
            else tree.members.filterIsInstance<VariableTree>().filter { Modifier.STATIC !in it.modifiers.flags }
    }

    /**
     * Where a name is written: in [source], in the class [decl] or, if [baseClause], in its supertypes, with the type parameters of a
     * method if it is in one; outside a class in a package declaration.
     */
    private class Scope(val source: Source, val decl: Decl?, val methodTypeParameters: List<TypeParameterTree>, val baseClause: Boolean)

    private sealed class Ref
    private class ClassRef(val internalName: String) : Ref()
    private class TypeVarRef(val parameter: TypeParameterTree, val scope: Scope) : Ref()

    /**
     * The annotations of a declaration ([ClsEnv.sourceAnnotations]): [errorTypes] for those whose class is not found, [classLiterals] by
     * annotation for its class literals, which resolve each time the model shows them as the types do; [deprecated] if one is
     * `@Deprecated`.
     */
    private class Annotations(
        val nodes: List<AnnotationNode>,
        val errorTypes: List<String?>,
        val classLiterals: List<Map<String, List<String>>?>,
        val deprecated: Boolean,
        /** Those that apply to types, which javac moves from the declaration to its type (`TypeAnnotations`). */
        val typeUse: List<AnnotationTree>,
    ) {
        /** The text of [type] with [typeUse] before it. */
        fun typed(type: Tree): String = (typeUse.map { it.toString() } + type.toString()).joinToString(" ")

        /** Other values resolve when the source is entered, so none is kept as text ([ClsClassOrigin.annotationErrorArguments]). */
        val errorArguments: List<Map<String, String>?> get() = nodes.map { null }

        /** These with those of [typeParameters] after them, as the origin keeps the texts of both. */
        fun withTypeParameters(typeParameters: List<Annotations>): Annotations = Annotations(
            nodes, errorTypes + typeParameters.flatMap { it.errorTypes }, classLiterals + typeParameters.flatMap { it.classLiterals },
            deprecated, typeUse,
        )

        val allErrorArguments: List<Map<String, String>?> get() = classLiterals.map { null }
    }

    /** The classes of the generated sources, entered for one round: resolved as javac resolves them, also against each other. */
    private inner class Entry {
        val decls = LinkedHashMap<String, Decl>()
        private val supertypes = HashMap<Decl, List<String>>()
        private val erasing = HashSet<TypeParameterTree>()
        private val evaluating = HashSet<VariableTree>()
        private val targets = HashMap<String, Set<String>?>()

        fun collect(source: Source) {
            val unitPath = TreePath(source.tree)
            for (type in source.tree.typeDecls.filterIsInstance<ClassTree>()) {
                collect(source, type, TreePath(unitPath, type), packagePrefix(source.packageName) + type.simpleName, null)
            }
        }

        private fun collect(source: Source, tree: ClassTree, path: TreePath, internalName: String, outer: Decl?) {
            val decl = Decl(source, tree, path, internalName, outer)
            outer?.members?.put(tree.simpleName.toString(), decl)
            decls[internalName] = decl
            for (member in tree.members) {
                if (member is ClassTree) collect(source, member, TreePath(path, member), internalName + "$" + member.simpleName, decl)
            }
        }

        /** javac's `package-info` class of a `package-info` source: the package's annotations and doc comment. */
        fun packageInfo(source: Source): Pair<ClassNode, ClsClassOrigin>? {
            if (!source.isPackageInfo) return null
            val scope = Scope(source, null, emptyList(), baseClause = false)
            val annotations = annotations(source.tree.packageAnnotations, scope, "PACKAGE", propagated = false)
            // `CompilationUnitTree.getPackage` is JDK 9 API; its doc comment is that of the package.
            val packageTree = source.tree.javaClass.methods.firstOrNull { it.name == "getPackage" && it.parameterCount == 0 }
                ?.invoke(source.tree) as? Tree
            val doc = packageTree?.let { source.docTrees.getDocComment(TreePath(TreePath(source.tree), it)) }
            val node = ClassNode()
            node.version = Opcodes.V1_8
            node.name = packagePrefix(source.packageName) + "package-info"
            node.access = Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT or Opcodes.ACC_SYNTHETIC
            node.superName = "java/lang/Object"
            node.visibleAnnotations = annotations.nodes
            val origin = ClsClassOrigin(
                false, ClsClassOrigin.PARENT_NOT_A_CLASS, stripMetadata = false, correctErrorTypes = true, hasPosition = true, doc,
                emptyMap(), emptyMap(), emptyMap(), source.imports, superclass = null, interfaces = emptyList(), annotations.errorTypes,
                annotations.classLiterals, annotations.errorArguments,
            )
            return node to origin
        }

        fun build(decl: Decl): Pair<ClassNode, ClsClassOrigin> {
            val tree = decl.tree
            val isEnum = tree.kind == Tree.Kind.ENUM
            val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
            val baseScope = Scope(decl.source, decl, emptyList(), baseClause = true)
            val kind = if (tree.kind == Tree.Kind.ANNOTATION_TYPE) "ANNOTATION_TYPE" else "TYPE"
            val ownAnnotations = annotations(tree.modifiers.annotations, scope, kind, propagated = false)
            val typeParameterAnnotations = tree.typeParameters.map { annotations(it.annotations, baseScope, "TYPE_PARAMETER", false) }
            val annotations = ownAnnotations.withTypeParameters(typeParameterAnnotations)
            val node = ClassNode()
            node.version = Opcodes.V1_8
            node.name = decl.internalName
            node.access = classAccess(decl) or deprecation(ownAnnotations, decl.source, decl.path)
            node.visibleAnnotations = ownAnnotations.nodes
            node.visibleTypeAnnotations = typeParameterNodes(typeParameterAnnotations, TypeReference.CLASS_TYPE_PARAMETER)
            val supertypes = supertypeNames(decl)
            node.superName = supertypes.first()
            node.interfaces = supertypes.drop(1)
            if (tree.typeParameters.isNotEmpty() || isEnum) {
                val superclass = when {
                    isEnum -> "Ljava/lang/Enum<L${decl.internalName};>;"
                    tree.kind == Tree.Kind.CLASS && tree.extendsClause != null -> signature(tree.extendsClause, baseScope, erased = false)
                    else -> "L${node.superName};"
                }
                node.signature = typeParametersSignature(tree.typeParameters, baseScope) + superclass +
                        node.interfaces.joinToString("") { "L$it;" }
            }
            decl.outer?.let { node.innerClasses.add(innerClass(decl, it)) }

            val nestedOffsets = LinkedHashMap<String, Int>()
            val fields = LinkedHashMap<String, ClsFieldOrigin>()
            val methods = LinkedHashMap<String, ClsMethodOrigin>()
            val components = decl.components
            val constructors = tree.members.filter { it is MethodTree && it.name.contentEquals("<init>") }
            // javac's order of entering the members (`TypeEnter`): a record's fields and constructors first. Offsets are doubled, so that
            // the implicit members fit between.
            val ordered = if (!decl.isRecord) tree.members
            else components + constructors + (tree.members - components.toSet() - constructors.toSet())
            for (member in tree.members) {
                val offset = 2 * ordered.indexOf(member)
                val path = TreePath(decl.path, member)
                when (member) {
                    is ClassTree -> {
                        val nested = decl.members.getValue(member.simpleName.toString())
                        node.innerClasses.add(innerClass(nested, decl))
                        nestedOffsets[nested.internalName] = offset
                    }
                    is VariableTree -> {
                        val [field, origin] = field(decl, member, offset, path)
                        node.fields.add(field)
                        fields[field.name] = origin
                    }
                    is MethodTree -> {
                        val [method, origin] = method(decl, member, offset, path)
                        node.methods.add(method)
                        methods[method.name + method.desc] = origin
                    }
                }
            }
            if (decl.isRecord) {
                addRecordMembers(decl, node, methods, components, 2 * (components.size + constructors.size) - 1, 2 * ordered.size)
            } else if (constructors.isEmpty() && (tree.kind == Tree.Kind.CLASS || isEnum)) {
                // javac's default constructor (`TypeEnter.DefaultConstructorHelper`), before the declarations.
                val access = if (isEnum) Opcodes.ACC_PRIVATE else node.access and VISIBILITY_MASK
                addImplicitMethod(node, methods, access, "<init>", "()V", -1, emptyList(), emptyList(), null, emptyList(), NO_ANNOTATIONS)
            }
            if (isEnum) {
                // javac's `values` and `valueOf` (`TypeEnter.addEnumMembers`), which the model shows first.
                val type = "L${decl.internalName};"
                node.methods.add(MethodNode(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC, "values", "()[$type", null, null))
                node.methods.add(MethodNode(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC, "valueOf", "(Ljava/lang/String;)$type", null, null))
            }

            val outerKind = when {
                decl.outer == null -> ClsClassOrigin.PARENT_NOT_A_CLASS
                decl.outer.isInterface -> ClsClassOrigin.PARENT_INTERFACE
                else -> ClsClassOrigin.PARENT_CLASS
            }
            val isInner =
                outerKind == ClsClassOrigin.PARENT_CLASS && tree.kind == Tree.Kind.CLASS && Modifier.STATIC !in tree.modifiers.flags
            val origin = ClsClassOrigin(
                isInner, outerKind, stripMetadata = false, correctErrorTypes = true, hasPosition = true,
                decl.source.docTrees.getDocComment(decl.path), nestedOffsets, fields, methods, decl.source.imports,
                superclass = tree.extendsClause?.takeIf { tree.kind == Tree.Kind.CLASS }?.toString(),
                interfaces = when (tree.kind) {
                    Tree.Kind.ANNOTATION_TYPE -> listOf("java.lang.annotation.Annotation")
                    // An interface's `extends` clause is its implements clause in the trees.
                    else -> tree.implementsClause.map { it.toString() }
                },
                annotationTypes = annotations.errorTypes,
                annotationClassLiterals = annotations.classLiterals,
                annotationErrorArguments = annotations.allErrorArguments,
            )
            return node to origin
        }

        /**
         * javac's flags of a class (`Check.checkFlags`): an interface is abstract; a member interface, enum, record or annotation class is
         * static, a member of an interface public and static; an enum is final, or sealed from javac 17 if a constant has a body
         * (`implicitEnumFinalFlag`); a record is final.
         */
        private fun classAccess(decl: Decl): Int {
            val tree = decl.tree
            var access = modifierAccess(tree.modifiers) or when {
                tree.kind == Tree.Kind.INTERFACE -> Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT
                tree.kind == Tree.Kind.ANNOTATION_TYPE -> Opcodes.ACC_ANNOTATION or Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT
                tree.kind == Tree.Kind.ENUM -> Opcodes.ACC_ENUM
                decl.isRecord -> Opcodes.ACC_RECORD or Opcodes.ACC_FINAL
                else -> 0
            }
            if (decl.outer != null && tree.kind != Tree.Kind.CLASS) access = access or Opcodes.ACC_STATIC
            if (decl.outer?.isInterface == true) access = access or Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC
            if (tree.kind == Tree.Kind.ENUM) {
                val hasBodies = tree.members.any { it is VariableTree && (it.initializer as? NewClassTree)?.classBody != null }
                access = access or if (!hasBodies) Opcodes.ACC_FINAL else if (ClsEnv.JAVAC_VERSION >= 17) ClsElement.SEALED_FLAG else 0
            }
            return access
        }

        private fun innerClass(decl: Decl, outer: Decl): InnerClassNode =
            InnerClassNode(decl.internalName, outer.internalName, decl.tree.simpleName.toString(), classAccess(decl))

        /** Whether [decl] is a record that declares its canonical constructor, whose parameters erase to its components' types. */
        private fun hasCanonicalConstructor(decl: Decl): Boolean {
            val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
            val canonical = decl.components.map { signature(it.type, scope, erased = true) }
            return decl.tree.members.any { member ->
                val constructorScope = (member as? MethodTree)?.let { Scope(decl.source, decl, it.typeParameters, baseClause = false) }
                member is MethodTree && member.name.contentEquals("<init>") &&
                        member.parameters.map { signature(it.type, constructorScope!!, erased = true) } == canonical
            }
        }

        /** Whether [tree] is a record's compact constructor, to which the parser gives the header as parameters. */
        private fun isCompactConstructor(decl: Decl, tree: MethodTree): Boolean {
            val components = decl.components
            val parameters = tree.parameters
            return components.isNotEmpty() && tree.name.contentEquals("<init>") && parameters.size == components.size &&
                    parameters.zip(components).all { [parameter, component] -> parameter.type === component.type }
        }

        /** javac's `DEPRECATED` flag: from `@Deprecated` or from a `@deprecated` tag of the doc comment, as the parser sets it. */
        private fun deprecation(annotations: Annotations, source: Source, path: TreePath): Int {
            val tagged = source.docTrees.getDocCommentTree(path)?.blockTags?.any { it.kind == DocTree.Kind.DEPRECATED } == true
            return if (annotations.deprecated || tagged) Opcodes.ACC_DEPRECATED else 0
        }

        private fun field(decl: Decl, tree: VariableTree, offset: Int, path: TreePath): Pair<FieldNode, ClsFieldOrigin> {
            val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
            // A record's header gives its annotations to the field only where they apply (`TypeEnter.RecordPhase`).
            val isComponent = decl.isRecord && Modifier.STATIC !in tree.modifiers.flags
            val annotations = annotations(tree.modifiers.annotations, scope, "FIELD", propagated = isComponent)
            val isEnumConstant = hasFlag(tree, Flags.ENUM.toLong())
            var access = if (isEnumConstant) ENUM_CONSTANT_ACCESS else modifierAccess(tree.modifiers)
            if (decl.isInterface) access = access or Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL
            val desc = if (isEnumConstant) "L${decl.internalName};" else signature(tree.type, scope, erased = true)
            val constant = if (isEnumConstant || access and Opcodes.ACC_FINAL == 0) null else fieldConstant(decl, tree, desc)
            val field = FieldNode(access or deprecation(annotations, decl.source, path), tree.name.toString(), desc, null, null)
            field.visibleAnnotations = annotations.nodes
            val type = if (isEnumConstant) null else annotations.typed(tree.type)
            val origin = ClsFieldOrigin(
                offset, decl.source.docTrees.getDocComment(path), constant, type, annotations.errorTypes, annotations.classLiterals,
                annotations.errorArguments,
            )
            return field to origin
        }

        private fun method(decl: Decl, tree: MethodTree, offset: Int, path: TreePath): Pair<MethodNode, ClsMethodOrigin> {
            val scope = Scope(decl.source, decl, tree.typeParameters, baseClause = false)
            val isConstructor = tree.name.contentEquals("<init>")
            val ownAnnotations = annotations(tree.modifiers.annotations, scope, if (isConstructor) "CONSTRUCTOR" else "METHOD", false)
            val typeParameterAnnotations = tree.typeParameters.map { annotations(it.annotations, scope, "TYPE_PARAMETER", false) }
            val annotations = ownAnnotations.withTypeParameters(typeParameterAnnotations)
            val parameters = tree.parameters
            var access = modifierAccess(tree.modifiers) or deprecation(ownAnnotations, decl.source, path)
            if (parameters.lastOrNull()?.let { hasFlag(it, Flags.VARARGS) } == true) access = access or Opcodes.ACC_VARARGS
            val hasImplicitBody = tree.modifiers.flags.any { it == Modifier.STATIC || it == Modifier.DEFAULT || it == Modifier.PRIVATE }
            if (decl.isInterface && tree.body == null && !hasImplicitBody) access = access or Opcodes.ACC_ABSTRACT
            val returnType = if (isConstructor) "V" else signature(tree.returnType, scope, erased = true)
            val desc = parameters.joinToString("", "(", ")") { signature(it.type, scope, erased = true) } + returnType
            val thrown = tree.throws
            val signature = if (tree.typeParameters.isEmpty() && thrown.isEmpty()) null else {
                typeParametersSignature(tree.typeParameters, scope) +
                        parameters.joinToString("", "(", ")") { signature(it.type, scope, erased = false) } +
                        (if (isConstructor) "V" else signature(tree.returnType, scope, erased = false)) +
                        thrown.joinToString("") { "^" + signature(it, scope, erased = false) }
            }
            val exceptions = thrown.map { Type.getType(signature(it, scope, erased = true)).internalName }
            val method = MethodNode(access, tree.name.toString(), desc, signature, exceptions.toTypedArray())
            method.visibleAnnotations = ownAnnotations.nodes
            method.visibleTypeAnnotations = typeParameterNodes(typeParameterAnnotations, TypeReference.METHOD_TYPE_PARAMETER)
            // The parser gives a compact constructor the record's header as parameters, with their annotations where they apply.
            val isCompact = isCompactConstructor(decl, tree)
            val parameterAnnotations = parameters.map { annotations(it.modifiers.annotations, scope, "PARAMETER", propagated = isCompact) }
            method.visibleAnnotableParameterCount = parameters.size
            method.visibleParameterAnnotations = Array(parameters.size) { parameterAnnotations[it].nodes }
            method.annotationDefault = (tree.defaultValue as? ExpressionTree)?.let { annotationValue(it, returnType, scope) }
            val parameterTypes = parameters.indices.map { parameterAnnotations[it].typed(parameters[it].type) }
            val origin = ClsMethodOrigin(
                isOverride = false, offset, decl.source.docTrees.getDocComment(path), parameters.map { it.name.toString() },
                if (isConstructor) null else ownAnnotations.typed(tree.returnType), parameterTypes, annotations.errorTypes,
                parameterAnnotations.map { it.errorTypes }, annotations.classLiterals, parameterAnnotations.map { it.classLiterals },
                annotations.allErrorArguments, parameterAnnotations.map { it.errorArguments },
            )
            return method to origin
        }

        /**
         * javac's implicit members of a record (`TypeEnter`): the canonical constructor at [constructorOffset], if none is declared, with
         * the class's visibility; then, from [offset], `toString`, `hashCode` and `equals` and an accessor per component, if not declared.
         * The header's annotations go where they apply.
         */
        private fun addRecordMembers(
            decl: Decl, node: ClassNode, methods: MutableMap<String, ClsMethodOrigin>, components: List<VariableTree>,
            constructorOffset: Int, offset: Int,
        ) {
            val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
            val descriptors = components.map { signature(it.type, scope, erased = true) }
            node.recordComponents = components.mapIndexed { index, component ->
                RecordComponentNode(component.name.toString(), descriptors[index], null).apply {
                    visibleAnnotations = annotations(component.modifiers.annotations, scope, "RECORD_COMPONENT", propagated = true).nodes
                        .filter { it.desc != "L${ClsEnv.NON_EXISTENT_CLASS};" }
                }
            }
            fun declared(name: String, desc: String) = node.methods.find { it.name == name && it.desc == desc }
            val canonical = descriptors.joinToString("", "(", ")V")
            // javac flags the canonical constructor `RECORD` (`TypeEnter`), and a compact one `COMPACT_RECORD_CONSTRUCTOR`.
            val declaredCanonical = declared("<init>", canonical)
            if (declaredCanonical != null) {
                declaredCanonical.access = declaredCanonical.access or RECORD_MARK
                val tree = decl.tree.members.firstOrNull { it is MethodTree && isCompactConstructor(decl, it) }
                if (tree != null) declaredCanonical.access = declaredCanonical.access or COMPACT_MARK
            } else {
                // The implicit one is not compact from javac 20 on, whose `Elements` tells (`RecordConstructorHelper`).
                var access = node.access and VISIBILITY_MASK or RECORD_MARK
                if (components.lastOrNull()?.let { hasFlag(it, Flags.VARARGS) } == true) access = access or Opcodes.ACC_VARARGS
                val parameters = components.map { annotations(it.modifiers.annotations, scope, "PARAMETER", propagated = true) }
                val method = addImplicitMethod(
                    node, methods, access, "<init>", canonical, constructorOffset, components.map { it.name.toString() },
                    components.indices.map { parameters[it].typed(components[it].type) }, null, parameters, NO_ANNOTATIONS,
                )
                method.visibleAnnotableParameterCount = components.size
                method.visibleParameterAnnotations = Array(components.size) { parameters[it].nodes }
            }
            var next = offset
            fun addObjectMethod(name: String, desc: String, parameterNames: List<String>, parameterTypes: List<String>, type: String) {
                if (declared(name, desc) != null) return
                val access = Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL or RECORD_MARK
                val none = parameterNames.map { NO_ANNOTATIONS }
                addImplicitMethod(node, methods, access, name, desc, next++, parameterNames, parameterTypes, type, none, NO_ANNOTATIONS)
            }
            addObjectMethod("toString", "()Ljava/lang/String;", emptyList(), emptyList(), "java.lang.String")
            addObjectMethod("hashCode", "()I", emptyList(), emptyList(), "int")
            addObjectMethod("equals", "(Ljava/lang/Object;)Z", listOf("o"), listOf("java.lang.Object"), "boolean")
            for ([index, component] in components.withIndex()) {
                val name = component.name.toString()
                // No accessor for a component named after a method of Object without parameters (`addRecordMembersIfNeeded`).
                if (name in OBJECT_METHODS || node.methods.any { it.name == name && it.desc.startsWith("()") }) continue
                val annotations = annotations(component.modifiers.annotations, scope, "METHOD", propagated = true)
                val method = addImplicitMethod(
                    node, methods, Opcodes.ACC_PUBLIC, name, "()" + descriptors[index], next++, emptyList(), emptyList(),
                    annotations.typed(component.type), emptyList(), annotations,
                )
                method.visibleAnnotations = annotations.nodes
            }
        }

        private fun addImplicitMethod(
            node: ClassNode, methods: MutableMap<String, ClsMethodOrigin>, access: Int, name: String, desc: String, offset: Int,
            parameterNames: List<String>, parameterTypes: List<String>, returnType: String?, parameters: List<Annotations>,
            annotations: Annotations,
        ): MethodNode {
            val method = MethodNode(access, name, desc, null, null)
            node.methods.add(method)
            methods[name + desc] = ClsMethodOrigin(
                false, offset, null, parameterNames, returnType, parameterTypes, annotations.errorTypes, parameters.map { it.errorTypes },
                annotations.classLiterals, parameters.map { it.classLiterals }, annotations.errorArguments,
                parameters.map { it.errorArguments },
            )
            return method
        }

        private fun typeParameterNodes(annotations: List<Annotations>, sort: Int): List<TypeAnnotationNode> =
            annotations.flatMapIndexed { index, parameter ->
                val typeRef = TypeReference.newTypeParameterReference(sort, index).value
                parameter.nodes.map { annotation ->
                    TypeAnnotationNode(typeRef, null, annotation.desc).apply { values = annotation.values }
                }
            }

        /** The superclass, `java.lang.Object` for an interface, then the interfaces of [decl], erased. */
        private fun supertypeNames(decl: Decl): List<String> = supertypes[decl] ?: run {
            supertypes[decl] = listOf("java/lang/Object") // A cycle.
            val tree = decl.tree
            val scope = Scope(decl.source, decl, emptyList(), baseClause = true)
            val superclass = when {
                tree.kind == Tree.Kind.ENUM -> "java/lang/Enum"
                decl.isRecord -> "java/lang/Record"
                tree.kind == Tree.Kind.CLASS -> tree.extendsClause?.let { erasedClass(it, scope) } ?: "java/lang/Object"
                else -> "java/lang/Object"
            }
            val interfaces = if (tree.kind == Tree.Kind.ANNOTATION_TYPE) listOf("java/lang/annotation/Annotation")
            else tree.implementsClause.mapNotNull { erasedClass(it, scope) }
            (listOf(superclass) + interfaces).also { supertypes[decl] = it }
        }

        private fun erasedClass(tree: Tree, scope: Scope): String? =
            signature(tree, scope, erased = true).takeIf { it.startsWith("L") }?.let { it.substring(1, it.length - 1) }

        private fun exists(internalName: String): Boolean = internalName in decls || env.typeElement(internalName) != null

        /** `Resolve.findMemberType`: the member class [name] of [owner], declared or inherited. */
        private fun memberClass(owner: String, name: String, visited: MutableSet<String>): String? {
            if (!visited.add(owner)) return null
            val decl = decls[owner]
            if (decl != null) {
                decl.members[name]?.let { return it.internalName }
                return supertypeNames(decl).firstNotNullOfOrNull { memberClass(it, name, visited) }
            }
            val node = env.typeElement(owner)?.node ?: return null
            node.innerClasses.firstOrNull { it.outerName == owner && it.innerName == name && it.access and Opcodes.ACC_SYNTHETIC == 0 }
                ?.let { return it.name }
            return (listOfNotNull(node.superName) + node.interfaces).firstNotNullOfOrNull { memberClass(it, name, visited) }
        }

        private fun packageClass(packageName: String, name: String): String? = (packagePrefix(packageName) + name).takeIf(::exists)

        /** A class by its canonical name: the first prefix that is a class, then its member classes. */
        private fun canonicalClass(name: String): String? {
            val segments = name.split('.')
            for (k in segments.indices) {
                var current = segments.subList(0, k + 1).joinToString("/")
                if (!exists(current)) continue
                for (member in segments.subList(k + 1, segments.size)) current = memberClass(current, member, HashSet()) ?: return null
                return current
            }
            return null
        }

        /** `Resolve.findType`: type variables and member classes from the innermost scope out, the imports, the package, `java.lang`. */
        private fun findType(name: String, scope: Scope): Ref? {
            scope.methodTypeParameters.firstOrNull { it.name.contentEquals(name) }?.let { return TypeVarRef(it, scope) }
            var level: Decl? = scope.decl
            var baseClause = scope.baseClause
            while (level != null) {
                level.tree.typeParameters.firstOrNull { it.name.contentEquals(name) }
                    ?.let { return TypeVarRef(it, Scope(level.source, level, emptyList(), baseClause = true)) }
                // The supertypes see the class's type parameters, not its members.
                if (!baseClause) memberClass(level.internalName, name, HashSet())?.let { return ClassRef(it) }
                baseClause = false
                level = level.outer
            }
            val source = scope.source
            for (import in source.imports) {
                if (import.endsWith(".*") || import.substringAfterLast('.') != name) continue
                canonicalClass(import)?.let { return ClassRef(it) }
            }
            packageClass(source.packageName, name)?.let { return ClassRef(it) }
            for (import in source.imports + "java.lang.*") {
                val qualifier = import.takeIf { it.endsWith(".*") }?.removeSuffix(".*") ?: continue
                val found = packageClass(qualifier, name) ?: canonicalClass(qualifier)?.let { memberClass(it, name, HashSet()) }
                found?.let { return ClassRef(it) }
            }
            return null
        }

        /** The type or class named [names] in [scope]: the first name as [findType] finds it, else a package. */
        private fun resolve(names: List<String>, scope: Scope): Ref? {
            val first = findType(names[0], scope) ?: return canonicalClass(names.joinToString("."))?.let(::ClassRef)
            if (names.size == 1) return first
            var current = (first as? ClassRef)?.internalName ?: return null
            for (name in names.drop(1)) current = memberClass(current, name, HashSet()) ?: return null
            return ClassRef(current)
        }

        /** The class [tree] names in [scope], if it names one. */
        private fun resolveClass(tree: Tree, scope: Scope): String? {
            val names = ArrayList<String>()
            if (!flatten(tree, names, ArrayList())) return null
            return (resolve(names, scope) as? ClassRef)?.internalName
        }

        /**
         * The JVM signature of the type [tree] in [scope], or its descriptor if [erased]. A class not found is named as written, as javac
         * names its error type.
         */
        private fun signature(tree: Tree, scope: Scope, erased: Boolean): String = when (tree) {
            is PrimitiveTypeTree -> primitiveDescriptor(tree.primitiveTypeKind)
            is ArrayTypeTree -> "[" + signature(tree.type, scope, erased)
            is AnnotatedTypeTree -> signature(tree.underlyingType, scope, erased)
            else -> {
                val names = ArrayList<String>()
                val arguments = ArrayList<List<Tree>?>()
                if (!flatten(tree, names, arguments)) "Ljava/lang/Object;"
                else when (val ref = resolve(names, scope)) {
                    is TypeVarRef -> if (erased) erasedTypeVariable(ref) else "T${ref.parameter.name};"
                    is ClassRef -> classSignature(ref.internalName, names, arguments, scope, erased)
                    null -> "L${names.joinToString("/")};"
                }
            }
        }

        private fun erasedTypeVariable(ref: TypeVarRef): String {
            if (!erasing.add(ref.parameter)) return "Ljava/lang/Object;"
            try {
                return ref.parameter.bounds.firstOrNull()?.let { signature(it, ref.scope, erased = true) } ?: "Ljava/lang/Object;"
            } finally {
                erasing -= ref.parameter
            }
        }

        /** `Lp/Outer<TT;>.Inner;`: the type arguments of each written name on the class it names. */
        private fun classSignature(
            internalName: String, names: List<String>, arguments: List<List<Tree>?>, scope: Scope, erased: Boolean,
        ): String {
            if (erased || arguments.all { it == null }) return "L$internalName;"
            var outermost = internalName
            var first = names.lastIndex
            while (first > 0 && outermost.endsWith("$" + names[first])) {
                val outer = outermost.dropLast(names[first].length + 1)
                if (!exists(outer)) break
                outermost = outer
                first--
            }
            fun argumentsOf(index: Int): String = arguments[index]?.joinToString("", "<", ">") { typeArgument(it, scope) }.orEmpty()
            val members = (first + 1..names.lastIndex).joinToString("") { "." + names[it] + argumentsOf(it) }
            return "L" + outermost + argumentsOf(first) + members + ";"
        }

        private fun typeArgument(tree: Tree, scope: Scope): String = when {
            tree !is WildcardTree -> signature(tree, scope, erased = false)
            tree.bound == null -> "*"
            tree.kind == Tree.Kind.SUPER_WILDCARD -> "-" + signature(tree.bound, scope, erased = false)
            else -> "+" + signature(tree.bound, scope, erased = false)
        }

        private fun typeParametersSignature(parameters: List<TypeParameterTree>, scope: Scope): String =
            if (parameters.isEmpty()) "" else parameters.joinToString("", "<", ">") { parameter ->
                parameter.name.toString() +
                        if (parameter.bounds.isEmpty()) ":Ljava/lang/Object;"
                        else parameter.bounds.joinToString("") { ":" + signature(it, scope, erased = false) }
            }

        /**
         * The annotations [trees] of a declaration of [kind] (an `ElementType` name); one whose class is not found is
         * `error.NonExistentClass`, with its type as written. One that applies only to types is a type annotation (JLS 9.7.4), not
         * the declaration's; one [propagated] from a record's header stays only where it applies (`Check.validateAnnotation`).
         */
        private fun annotations(trees: List<AnnotationTree>, scope: Scope, kind: String, propagated: Boolean): Annotations {
            val nodes = ArrayList<AnnotationNode>()
            val errorTypes = ArrayList<String?>()
            val classLiterals = ArrayList<Map<String, List<String>>?>()
            val typeUse = ArrayList<AnnotationTree>()
            var deprecated = false
            for (tree in trees) {
                val node = annotation(tree, scope)
                if (node == null) {
                    nodes += AnnotationNode("L${ClsEnv.NON_EXISTENT_CLASS};")
                    errorTypes += tree.annotationType.toString()
                    classLiterals += null
                    continue
                }
                val targets = targetsOf(Type.getType(node.desc).internalName)
                if (kind in TYPED_KINDS && targets?.contains("TYPE_USE") == true) typeUse += tree
                if (!appliesTo(targets, kind) && (propagated || targets?.contains("TYPE_USE") == true)) continue
                nodes += node
                classLiterals += classLiterals(tree, node)
                if (node.desc == "Ljava/lang/Deprecated;") deprecated = true
            }
            return Annotations(nodes, errorTypes, classLiterals, deprecated, typeUse)
        }

        /** The `@Target` of the annotation class [internalName] by element type name, or null without one. */
        private fun targetsOf(internalName: String): Set<String>? = targets.getOrPut(internalName) {
            val decl = decls[internalName]
            if (decl != null) {
                val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
                val target = decl.tree.modifiers.annotations.firstOrNull { resolveClass(it.annotationType, scope) == TARGET }
                    ?: return@getOrPut null
                val value = target.arguments.firstOrNull()?.let { argument(it).second }
                val elements = if (value is NewArrayTree) value.initializers.orEmpty() else listOfNotNull(value)
                return@getOrPut elements.mapNotNullTo(HashSet()) {
                    (it as? IdentifierTree)?.name?.toString() ?: (it as? MemberSelectTree)?.identifier?.toString()
                }
            }
            val node = env.typeElement(internalName)?.node ?: return@getOrPut null
            val target = (node.visibleAnnotations.orEmpty() + node.invisibleAnnotations.orEmpty()).firstOrNull { it.desc == "L$TARGET;" }
                ?: return@getOrPut null
            val values = target.values?.chunked(2)?.firstOrNull { it[0] == "value" }?.get(1) as? List<*>
            values.orEmpty().mapNotNullTo(HashSet()) { (it as? Array<*>)?.get(1) as? String }
        }

        /** The class literals of the arguments of [tree] of a `Class` member, as written without `.class`. */
        private fun classLiterals(tree: AnnotationTree, node: AnnotationNode): Map<String, List<String>>? {
            val internalName = Type.getType(node.desc).internalName
            val result = LinkedHashMap<String, List<String>>()
            for (argument in tree.arguments) {
                val [name, expression] = argument(argument)
                if (name == null || annotationMemberType(internalName, name)?.removePrefix("[") != "Ljava/lang/Class;") continue
                val elements = if (expression is NewArrayTree) expression.initializers.orEmpty() else listOf(expression)
                result[name] = elements.mapNotNull { element ->
                    (element as? MemberSelectTree)?.takeIf { it.identifier.contentEquals("class") }?.expression?.toString()
                }
            }
            return result.ifEmpty { null }
        }

        /** [tree] with the values it gives the members of its annotation class; null if that class is not found. */
        private fun annotation(tree: AnnotationTree, scope: Scope): AnnotationNode? {
            val internalName = resolveClass(tree.annotationType, scope) ?: return null
            val node = AnnotationNode("L$internalName;")
            for (argument in tree.arguments) {
                val [name, expression] = argument(argument)
                val returnType = name?.let { annotationMemberType(internalName, it) } ?: continue
                val value = annotationValue(expression, returnType, scope) ?: continue
                if (node.values == null) node.values = ArrayList()
                node.values.add(name)
                node.values.add(value)
            }
            return node
        }

        /** The member an annotation argument sets, and its value. */
        private fun argument(tree: ExpressionTree): Pair<String?, ExpressionTree> = when (tree) {
            is AssignmentTree -> (tree.variable as? IdentifierTree)?.name?.toString() to tree.expression
            else -> "value" to tree
        }

        /** The return type descriptor of the member [name] of the annotation class [internalName]. */
        private fun annotationMemberType(internalName: String, name: String): String? {
            val decl = decls[internalName]
            if (decl != null) {
                val method = decl.tree.members.firstOrNull { it is MethodTree && it.name.contentEquals(name) } as? MethodTree ?: return null
                return signature(method.returnType ?: return null, Scope(decl.source, decl, emptyList(), baseClause = false), erased = true)
            }
            val node = env.typeElement(internalName)?.node ?: return null
            return node.methods.firstOrNull { it.name == name && it.desc.startsWith("()") }?.desc?.substring(2)
        }

        /** An annotation value as ASM keeps it in an [AnnotationNode], for a member of type [descriptor]. */
        private fun annotationValue(tree: ExpressionTree, descriptor: String, scope: Scope): Any? = when {
            descriptor.startsWith("[") -> {
                val elements = if (tree is NewArrayTree) tree.initializers.orEmpty() else listOf(tree)
                elements.mapNotNullTo(ArrayList()) { annotationValue(it, descriptor.substring(1), scope) }
            }
            // Resolved here for the nested annotations; [classLiterals] has those of a declaration's annotation.
            descriptor == "Ljava/lang/Class;" -> (tree as? MemberSelectTree)?.takeIf { it.identifier.contentEquals("class") }
                ?.let { Type.getType(signature(it.expression, scope, erased = true)) }
            descriptor.length == 1 || descriptor == "Ljava/lang/String;" ->
                constant(tree, scope)?.let { ClsEnv.coerceConstant(it, descriptor) }
            tree is AnnotationTree -> annotation(tree, scope)
            tree is IdentifierTree -> arrayOf(descriptor, tree.name.toString())
            tree is MemberSelectTree -> arrayOf(descriptor, tree.identifier.toString())
            else -> null
        }

        /** javac's constant value of the final field [tree] of [decl] with the descriptor [descriptor], if its initializer is constant. */
        private fun fieldConstant(decl: Decl, tree: VariableTree, descriptor: String): Any? {
            val initializer = tree.initializer ?: return null
            if (!evaluating.add(tree)) return null
            try {
                val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
                return constant(initializer, scope)?.let { ClsEnv.coerceConstant(it, descriptor) }
            } finally {
                evaluating -= tree
            }
        }

        /** The constant field [name] of the class [internalName]. */
        private fun classConstant(internalName: String, name: String): Any? {
            val decl = decls[internalName]
            if (decl != null) {
                val field = decl.tree.members.filterIsInstance<VariableTree>().firstOrNull { it.name.contentEquals(name) } ?: return null
                if (Modifier.FINAL !in field.modifiers.flags && !decl.isInterface) return null
                val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
                return fieldConstant(decl, field, signature(field.type, scope, erased = true))
            }
            val element = env.typeElement(internalName) ?: return null
            val field = element.enclosedElements.firstOrNull { it.kind == ElementKind.FIELD && it.simpleName.contentEquals(name) }
            return (field as? VariableElement)?.constantValue
        }

        /** The class of the field that the simple name [name] refers to in [scope]: one of the classes around, or a static import. */
        private fun fieldOwner(name: String, scope: Scope): String? {
            for (level in generateSequence(scope.decl) { it.outer }) {
                if (level.tree.members.any { it is VariableTree && it.name.contentEquals(name) }) return level.internalName
            }
            val imports = scope.source.staticImports
            imports.firstOrNull { it.substringAfterLast('.') == name }?.let { return canonicalClass(it.substringBeforeLast('.')) }
            return imports.filter { it.endsWith(".*") }.firstNotNullOfOrNull { import ->
                canonicalClass(import.removeSuffix(".*"))?.takeIf { owner -> hasField(owner, name) }
            }
        }

        private fun hasField(internalName: String, name: String): Boolean {
            val decl = decls[internalName]
            if (decl != null) return decl.tree.members.any { it is VariableTree && it.name.contentEquals(name) }
            return env.typeElement(internalName)?.node?.fields?.any { it.name == name } == true
        }

        /** javac's constant folding (`ConstFold`) of [tree]: literals, operators, casts and constant fields; null if not constant. */
        private fun constant(tree: ExpressionTree, scope: Scope): Any? {
            return when (tree) {
                is LiteralTree -> tree.value
                is ParenthesizedTree -> constant(tree.expression, scope)
                is TypeCastTree ->
                    constant(tree.expression, scope)?.let { ClsEnv.coerceConstant(it, signature(tree.type, scope, erased = true)) }
                is UnaryTree -> constant(tree.expression, scope)?.let { unary(tree.kind, it) }
                is BinaryTree -> {
                    val left = constant(tree.leftOperand, scope) ?: return null
                    binary(tree.kind, left, constant(tree.rightOperand, scope) ?: return null)
                }
                is ConditionalExpressionTree -> {
                    val condition = constant(tree.condition, scope) as? Boolean ?: return null
                    constant(if (condition) tree.trueExpression else tree.falseExpression, scope)
                }
                is IdentifierTree -> fieldOwner(tree.name.toString(), scope)?.let { classConstant(it, tree.name.toString()) }
                is MemberSelectTree -> resolveClass(tree.expression, scope)?.let { classConstant(it, tree.identifier.toString()) }
                else -> null
            }
        }

        private fun qualifiedName(internalName: String): String =
            env.typeElement(internalName)?.qualifiedName?.toString() ?: internalName.replace('/', '.').replace('$', '.')

        /**
         * The structure KAPT3's `MentionedTypesTaskListener` records of [source] when javac enters it (`TypeTreeVisitor` and
         * `ConstantTreeVisitor`): the declarations' types and annotations as written, the constants that annotation arguments, annotation
         * defaults and constant field initializers refer to; bodies give nothing.
         */
        fun structure(source: Source): SourceFileStructure {
            val structure = SourceFileStructure(source.file.toURI())
            val visitor = StructureVisitor(structure)
            for (name in source.topLevel) decls[name]?.let { visitor.visitClass(it, abi = true) }
            return structure
        }

        private inner class StructureVisitor(private val structure: SourceFileStructure) {
            fun visitClass(decl: Decl, abi: Boolean) {
                val tree = decl.tree
                val name = qualifiedName(decl.internalName)
                structure.addDeclaredType(name)
                structure.addMentionedType(name)
                // The annotations of the class, `@Inherited` ones too, which the trees do not show.
                val element = env.typeElement(decl.internalName)
                for (mirror in element?.let { elements.getAllAnnotationMirrors(it) }.orEmpty()) {
                    val annotation = mirror.annotationType.asElement() as? TypeElement ?: continue
                    structure.addMentionedAnnotations(annotation.qualifiedName.toString())
                }
                val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
                tree.modifiers.annotations.forEach { visitAnnotation(it, scope, abi) }
                for (parameter in tree.typeParameters) visitTypeParameter(parameter, Scope(decl.source, decl, emptyList(), true), abi)
                tree.extendsClause?.let { visitType(it, Scope(decl.source, decl, emptyList(), baseClause = true), abi) }
                tree.implementsClause.forEach { visitType(it, Scope(decl.source, decl, emptyList(), baseClause = true), abi) }
                for (member in tree.members) {
                    when (member) {
                        is ClassTree -> visitClass(decl.members.getValue(member.simpleName.toString()), abi)
                        is MethodTree -> visitMethod(decl, member, Scope(decl.source, decl, member.typeParameters, baseClause = false))
                        is VariableTree -> visitField(decl, member, scope, abi)
                    }
                }
                // javac's trees have a record's implicit canonical constructor by then (`TypeEnter.MembersPhase`), with the header's
                // annotations that apply to a parameter.
                if (decl.isRecord && !hasCanonicalConstructor(decl)) {
                    val constructorAbi = Modifier.PRIVATE !in tree.modifiers.flags
                    for (component in decl.components) {
                        visitType(component.type, scope, constructorAbi)
                        applying(component.modifiers.annotations, scope, "PARAMETER").forEach { visitAnnotation(it, scope, constructorAbi) }
                    }
                }
            }

            private fun visitMethod(decl: Decl, tree: MethodTree, scope: Scope) {
                val abi = Modifier.PRIVATE !in tree.modifiers.flags
                tree.modifiers.annotations.forEach { visitAnnotation(it, scope, abi) }
                tree.returnType?.let { visitType(it, scope, abi) }
                val isCompact = isCompactConstructor(decl, tree)
                for (parameter in tree.parameters) {
                    visitType(parameter.type, scope, abi)
                    val annotations = parameter.modifiers.annotations
                    (if (isCompact) applying(annotations, scope, "PARAMETER") else annotations).forEach { visitAnnotation(it, scope, abi) }
                }
                (tree.defaultValue as? ExpressionTree)?.let { default ->
                    visitExpression(default, scope, abi)
                    constants(default, scope)
                }
                tree.throws.forEach { visitType(it, scope, abi) }
                tree.typeParameters.forEach { visitTypeParameter(it, scope, abi) }
            }

            private fun visitField(decl: Decl, tree: VariableTree, scope: Scope, classAbi: Boolean) {
                val isEnumConstant = hasFlag(tree, Flags.ENUM.toLong())
                val abi = if (isEnumConstant) classAbi else Modifier.PRIVATE !in tree.modifiers.flags
                // A constant's initializer, unless a literal.
                val initializer = tree.initializer
                if (!isEnumConstant && initializer != null && initializer !is LiteralTree && isConstant(decl, tree)) {
                    constants(initializer, scope)
                }
                visitType(tree.type, scope, abi)
                val annotations = tree.modifiers.annotations
                val isComponent = decl.isRecord && Modifier.STATIC !in tree.modifiers.flags
                (if (isComponent) applying(annotations, scope, "FIELD") else annotations).forEach { visitAnnotation(it, scope, abi) }
            }

            /** The annotations of a record's header that javac leaves on a member of [kind] (`Check.validateAnnotation`). */
            private fun applying(trees: List<AnnotationTree>, scope: Scope, kind: String): List<AnnotationTree> = trees.filter { tree ->
                val internalName = resolveClass(tree.annotationType, scope)
                internalName == null || appliesTo(targetsOf(internalName), kind)
            }

            private fun isConstant(decl: Decl, tree: VariableTree): Boolean {
                if (Modifier.FINAL !in tree.modifiers.flags && !decl.isInterface) return false
                val scope = Scope(decl.source, decl, emptyList(), baseClause = false)
                return fieldConstant(decl, tree, signature(tree.type, scope, erased = true)) != null
            }

            private fun visitTypeParameter(tree: TypeParameterTree, scope: Scope, abi: Boolean) {
                tree.annotations.forEach { visitAnnotation(it, scope, abi) }
                tree.bounds.forEach { visitType(it, scope, abi) }
            }

            private fun visitAnnotation(tree: AnnotationTree, scope: Scope, abi: Boolean) {
                visitType(tree.annotationType, scope, abi)
                // javac has written every argument as `name = value` by then (`Annotate`), which `TypeTreeVisitor` does not visit.
                tree.arguments.forEach { constants(it, scope) }
            }

            /** `TypeTreeVisitor` over a type as written; a class not found is mentioned as written, as javac's error class is. */
            private fun visitType(tree: Tree, scope: Scope, abi: Boolean) {
                when (tree) {
                    is ParameterizedTypeTree -> {
                        visitType(tree.type, scope, abi)
                        tree.typeArguments.forEach { visitType(it, scope, abi) }
                    }
                    is ArrayTypeTree -> visitType(tree.type, scope, abi)
                    is WildcardTree -> tree.bound?.let { visitType(it, scope, abi) }
                    is AnnotatedTypeTree -> {
                        tree.annotations.forEach { visitAnnotation(it, scope, abi) }
                        visitType(tree.underlyingType, scope, abi)
                    }
                    is IdentifierTree, is MemberSelectTree -> {
                        val names = ArrayList<String>()
                        if (!flatten(tree, names, ArrayList())) return
                        when (val ref = resolve(names, scope)) {
                            is ClassRef -> mention(ref.internalName, abi)
                            is TypeVarRef -> {}
                            null -> mentionWritten(names.joinToString("."), abi)
                        }
                    }
                }
            }

            /** `TypeTreeVisitor` over an expression: the classes it names, an annotation's, the elements of an array. */
            private fun visitExpression(tree: ExpressionTree, scope: Scope, abi: Boolean) {
                when (tree) {
                    is AnnotationTree -> visitAnnotation(tree, scope, abi)
                    is NewArrayTree -> tree.initializers.orEmpty().forEach { visitExpression(it, scope, abi) }
                    is IdentifierTree -> resolveClass(tree, scope)?.let { mention(it, abi) }
                    is MemberSelectTree -> {
                        val named = resolveClass(tree, scope)
                        if (named != null) mention(named, abi) else visitExpression(tree.expression, scope, abi)
                    }
                }
            }

            /** A class of [internalName]; [mentionWritten] for a name not found. */
            private fun mention(internalName: String, abi: Boolean) {
                val qualified = qualifiedName(internalName)
                if (env.typeElement(internalName)?.kind == ElementKind.ANNOTATION_TYPE) structure.addMentionedAnnotations(qualified)
                mentionWritten(qualified, abi)
            }

            private fun mentionWritten(name: String, abi: Boolean) {
                if (abi) structure.addMentionedType(name) else structure.addPrivateType(name)
            }

            /** `ConstantTreeVisitor`: each name that [tree] selects or refers to, by the class or package that owns it. */
            private fun constants(tree: Tree, scope: Scope) {
                when (tree) {
                    is AssignmentTree -> constants(tree.expression, scope)
                    is ParenthesizedTree -> constants(tree.expression, scope)
                    is UnaryTree -> constants(tree.expression, scope)
                    is BinaryTree -> {
                        constants(tree.leftOperand, scope)
                        constants(tree.rightOperand, scope)
                    }
                    is ConditionalExpressionTree -> {
                        constants(tree.condition, scope)
                        constants(tree.trueExpression, scope)
                        constants(tree.falseExpression, scope)
                    }
                    is TypeCastTree -> {
                        constants(tree.type, scope)
                        constants(tree.expression, scope)
                    }
                    is NewArrayTree -> tree.initializers.orEmpty().forEach { constants(it, scope) }
                    is AnnotationTree -> {
                        constants(tree.annotationType, scope)
                        tree.arguments.forEach { constants(it, scope) }
                    }
                    is MemberSelectTree -> {
                        val name = tree.identifier.toString()
                        val owner = when {
                            name == "class" -> classLiteralOwner(tree.expression, scope)
                            else -> resolveClass(tree, scope)?.let(::ownerOfClass)
                                ?: resolveClass(tree.expression, scope)?.let(::qualifiedName)
                        }
                        owner?.let { structure.addMentionedConstant(it, name) }
                    }
                    is IdentifierTree -> {
                        val name = tree.name.toString()
                        val owner = resolveClass(tree, scope)?.let(::ownerOfClass) ?: fieldOwner(name, scope)?.let(::qualifiedName)
                        owner?.let { structure.addMentionedConstant(it, name) }
                    }
                }
            }

            /** javac's owner of a class's symbol: its outer class or its package. */
            private fun ownerOfClass(internalName: String): String {
                val element = env.typeElement(internalName) ?: return internalName.substringBeforeLast('/', "").replace('/', '.')
                val enclosing = element.enclosingElement
                return (enclosing as? TypeElement)?.qualifiedName?.toString() ?: element.packageName
            }

            /** javac's owner of `X.class`: the class, the primitive type, or its `Array` class for an array. */
            private fun classLiteralOwner(tree: Tree, scope: Scope): String? = when (tree) {
                is PrimitiveTypeTree -> tree.primitiveTypeKind.name.lowercase()
                is ArrayTypeTree -> "Array"
                else -> {
                    val names = ArrayList<String>()
                    if (!flatten(tree, names, ArrayList())) null
                    else (resolve(names, scope) as? ClassRef)?.internalName?.let(::qualifiedName) ?: names.joinToString(".")
                }
            }
        }
    }

    private companion object {
        const val VISIBILITY_MASK = Opcodes.ACC_PUBLIC or Opcodes.ACC_PROTECTED or Opcodes.ACC_PRIVATE
        const val ENUM_CONSTANT_ACCESS = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL or Opcodes.ACC_ENUM
        const val TARGET = "java/lang/annotation/Target"

        /** javac's `RECORD` flag of a method, which `Elements.isCanonicalConstructor` reads; the classfile flag is unused on methods. */
        const val RECORD_MARK = Opcodes.ACC_RECORD

        /** javac's `COMPACT_RECORD_CONSTRUCTOR` flag, which `Elements.isCompactConstructor` reads; `ACC_MANDATED` is unused on methods. */
        const val COMPACT_MARK = Opcodes.ACC_MANDATED

        /** Methods of `java.lang.Object` without parameters, after which javac names no record accessor. */
        val OBJECT_METHODS = setOf("clone", "finalize", "getClass", "hashCode", "notify", "notifyAll", "toString", "wait")

        /** javac's declaration targets of an annotation class without `@Target` (`Check.defaultTargetMetaInfo`). */
        val DEFAULT_TARGETS = setOf(
            "PACKAGE", "TYPE", "FIELD", "METHOD", "CONSTRUCTOR", "ANNOTATION_TYPE", "LOCAL_VARIABLE", "PARAMETER", "RECORD_COMPONENT",
            "MODULE",
        )

        val NO_ANNOTATIONS = Annotations(emptyList(), emptyList(), emptyList(), deprecated = false, emptyList())

        /** The declarations whose type a type annotation among their modifiers goes to. */
        val TYPED_KINDS = setOf("FIELD", "METHOD", "PARAMETER", "RECORD_COMPONENT")

        /** Whether an annotation with [targets] applies to a declaration of [kind] (`Check.annotationApplicable`). */
        fun appliesTo(targets: Set<String>?, kind: String): Boolean = when {
            targets == null -> kind in DEFAULT_TARGETS
            kind in targets -> true
            kind == "ANNOTATION_TYPE" && "TYPE" in targets -> true
            // A type annotation also applies to a class and a type parameter.
            else -> "TYPE_USE" in targets && (kind == "TYPE" || kind == "ANNOTATION_TYPE" || kind == "TYPE_PARAMETER")
        }

        /** A flag of javac's tree that the tree API does not show: an enum constant, a variable arity parameter. */
        fun hasFlag(tree: VariableTree, flag: Long): Boolean = (tree as JCTree.JCVariableDecl).mods.flags and flag != 0L

        fun packagePrefix(packageName: String): String = if (packageName.isEmpty()) "" else packageName.replace('.', '/') + "/"

        fun modifierAccess(modifiers: ModifiersTree): Int = modifiers.flags.fold(0) { access, modifier ->
            access or when (modifier.name) {
                "PUBLIC" -> Opcodes.ACC_PUBLIC
                "PROTECTED" -> Opcodes.ACC_PROTECTED
                "PRIVATE" -> Opcodes.ACC_PRIVATE
                "ABSTRACT" -> Opcodes.ACC_ABSTRACT
                "STATIC" -> Opcodes.ACC_STATIC
                "FINAL" -> Opcodes.ACC_FINAL
                "TRANSIENT" -> Opcodes.ACC_TRANSIENT
                "VOLATILE" -> Opcodes.ACC_VOLATILE
                "SYNCHRONIZED" -> Opcodes.ACC_SYNCHRONIZED
                "NATIVE" -> Opcodes.ACC_NATIVE
                "STRICTFP" -> Opcodes.ACC_STRICT
                // Java 17 modifiers, by name: the model is compiled against an older API.
                "SEALED" -> ClsElement.SEALED_FLAG
                "NON_SEALED" -> ClsElement.NON_SEALED_FLAG
                else -> 0
            }
        }

        fun primitiveDescriptor(kind: TypeKind): String = when (kind) {
            TypeKind.BOOLEAN -> "Z"
            TypeKind.BYTE -> "B"
            TypeKind.SHORT -> "S"
            TypeKind.INT -> "I"
            TypeKind.LONG -> "J"
            TypeKind.CHAR -> "C"
            TypeKind.FLOAT -> "F"
            TypeKind.DOUBLE -> "D"
            else -> "V"
        }

        /** The names of `a.b.C<X>.D` and the type arguments after each; false for a tree that is no such name. */
        fun flatten(tree: Tree, names: MutableList<String>, arguments: MutableList<List<Tree>?>): Boolean = when (tree) {
            is IdentifierTree -> {
                names += tree.name.toString()
                arguments += null
                true
            }
            is MemberSelectTree -> flatten(tree.expression, names, arguments).also {
                names += tree.identifier.toString()
                arguments += null
            }
            is ParameterizedTypeTree ->
                flatten(tree.type, names, arguments).also { if (it) arguments[arguments.lastIndex] = tree.typeArguments }
            is AnnotatedTypeTree -> flatten(tree.underlyingType, names, arguments)
            else -> false
        }

        fun promote(value: Any): Any? = when (value) {
            is Char -> value.code
            is Byte -> value.toInt()
            is Short -> value.toInt()
            is Int, is Long, is Float, is Double -> value
            else -> null
        }

        fun unary(kind: Tree.Kind, value: Any): Any? = when (kind) {
            Tree.Kind.UNARY_PLUS -> promote(value)
            Tree.Kind.UNARY_MINUS -> when (val v = promote(value)) {
                is Int -> -v
                is Long -> -v
                is Float -> -v
                is Double -> -v
                else -> null
            }
            Tree.Kind.BITWISE_COMPLEMENT -> when (val v = promote(value)) {
                is Int -> v.inv()
                is Long -> v.inv()
                else -> null
            }
            Tree.Kind.LOGICAL_COMPLEMENT -> (value as? Boolean)?.not()
            else -> null
        }

        fun binary(kind: Tree.Kind, left: Any, right: Any): Any? {
            if (kind == Tree.Kind.PLUS && (left is String || right is String)) return left.toString() + right.toString()
            if (left is Boolean && right is Boolean) return when (kind) {
                Tree.Kind.CONDITIONAL_AND, Tree.Kind.AND -> left && right
                Tree.Kind.CONDITIONAL_OR, Tree.Kind.OR -> left || right
                Tree.Kind.XOR, Tree.Kind.NOT_EQUAL_TO -> left != right
                Tree.Kind.EQUAL_TO -> left == right
                else -> null
            }
            val a = promote(left) as? Number ?: return null
            val b = promote(right) as? Number ?: return null
            if (kind == Tree.Kind.LEFT_SHIFT || kind == Tree.Kind.RIGHT_SHIFT || kind == Tree.Kind.UNSIGNED_RIGHT_SHIFT) {
                if (a !is Int && a !is Long || b !is Int && b !is Long) return null
                val distance = b.toInt()
                return when {
                    a is Long && kind == Tree.Kind.LEFT_SHIFT -> a shl distance
                    a is Long && kind == Tree.Kind.RIGHT_SHIFT -> a shr distance
                    a is Long -> a ushr distance
                    kind == Tree.Kind.LEFT_SHIFT -> a.toInt() shl distance
                    kind == Tree.Kind.RIGHT_SHIFT -> a.toInt() shr distance
                    else -> a.toInt() ushr distance
                }
            }
            if (a is Double || b is Double || a is Float || b is Float) {
                val x = a.toDouble()
                val y = b.toDouble()
                val result: Double = when (kind) {
                    Tree.Kind.MULTIPLY -> x * y
                    Tree.Kind.DIVIDE -> x / y
                    Tree.Kind.REMAINDER -> x % y
                    Tree.Kind.PLUS -> x + y
                    Tree.Kind.MINUS -> x - y
                    else -> return comparison(kind, (x < y), (x > y), x == y)
                }
                // A float operation is exact in double before the rounding to float.
                return if (a is Double || b is Double) result else result.toFloat()
            }
            val x = a.toLong()
            val y = b.toLong()
            val result: Long = when (kind) {
                Tree.Kind.MULTIPLY -> x * y
                Tree.Kind.DIVIDE -> if (y == 0L) return null else x / y
                Tree.Kind.REMAINDER -> if (y == 0L) return null else x % y
                Tree.Kind.PLUS -> x + y
                Tree.Kind.MINUS -> x - y
                Tree.Kind.AND -> x and y
                Tree.Kind.OR -> x or y
                Tree.Kind.XOR -> x xor y
                else -> return comparison(kind, (x < y), (x > y), x == y)
            }
            return if (a is Long || b is Long) result else result.toInt()
        }

        fun comparison(kind: Tree.Kind, less: Boolean, greater: Boolean, equal: Boolean): Boolean? = when (kind) {
            Tree.Kind.LESS_THAN -> less
            Tree.Kind.GREATER_THAN -> greater
            Tree.Kind.LESS_THAN_EQUAL -> less || equal
            Tree.Kind.GREATER_THAN_EQUAL -> greater || equal
            Tree.Kind.EQUAL_TO -> equal
            Tree.Kind.NOT_EQUAL_TO -> !equal
            else -> null
        }
    }
}
