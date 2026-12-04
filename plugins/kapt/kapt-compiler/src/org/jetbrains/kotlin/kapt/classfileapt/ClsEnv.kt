/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import kotlinx.kapt.KaptIgnored
import org.jetbrains.kotlin.kapt.base.KaptOptions
import org.jetbrains.kotlin.kapt.base.stubs.KotlinPosition
import org.jetbrains.kotlin.kapt.stubs.MemberData
import org.jetbrains.kotlin.kapt.stubs.MembersPositionComparator
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.TypeReference
import org.jetbrains.org.objectweb.asm.tree.*
import java.io.Closeable
import java.io.File
import java.net.URI
import java.nio.file.FileSystem
import java.nio.file.FileSystems
import java.nio.file.Files
import java.util.IdentityHashMap
import java.util.zip.ZipFile
import javax.lang.model.element.Element
import javax.lang.model.element.ElementKind
import javax.lang.model.type.TypeMirror

/**
 * The classes of the model and how javac would show them. Module classes are the stub task's classfiles in the incremental data
 * directory ([KaptOptions.incrementalDataOutputDir]), shown as javac shows their stubs: the stub converter's rules, with what classfiles
 * lack read from the origin files the stub task wrote into the stubs directory ([ClsClassOrigin]). A classfile without an origin file is
 * not shown, as the converter writes no stub for a class without an `IrClass` origin. Library and JDK classes are read from the classpath
 * and the JDK image of [jdkHome] (the running JVM's if null), shown as javac's `ClassReader` shows them.
 */
internal class ClsEnv(val options: KaptOptions, jdkHome: File?) : Closeable {
    /** The module's classfiles, by internal name, sorted. */
    private val moduleNodes: Map<String, ClassNode> = run {
        val dir = options.incrementalDataOutputDir ?: error("Annotation processing over classfiles needs the incremental data directory")
        dir.walkTopDown().filter { it.isFile && it.name.endsWith(".class") }
            .associateBy { it.relativeTo(dir).invariantSeparatorsPath.removeSuffix(".class") }
            .filterKeys { !it.startsWith("META-INF/") }.toSortedMap()
            .mapValues { [_, file] ->
                ClassNode().also { ClassReader(file.readBytes()).accept(it, ClassReader.SKIP_CODE or ClassReader.SKIP_FRAMES) }
            }
    }

    private val nonExistentClass: ClassNode = ClassNode().apply {
        version = Opcodes.V1_8
        access = Opcodes.ACC_PUBLIC or Opcodes.ACC_FINAL or Opcodes.ACC_SUPER
        name = NON_EXISTENT_CLASS
        superName = "java/lang/Object"
        // javac adds the default constructor of the stub `public final class NonExistentClass {}`.
        methods.add(MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null))
    }

    private val classpath = ClasspathIndex(options.compileClasspath)

    /** What an incremental run adds to the classpath ([addClasspath]). */
    private var addedClasspath: ClasspathIndex? = null
    private val jdk: JdkImage? = JdkImage.open(jdkHome)

    /** The types the stub converter corrects with `correctErrorTypes`, as javac resolves them in the stubs. */
    val correctedTypes = ClsCorrectedTypeResolver(this)

    /** The classes of the sources generated in earlier rounds, by internal name, shown as module classes ([enterGenerated]). */
    private val generated = LinkedHashMap<String, Pair<ClassNode, ClsClassOrigin>>()

    /** The classfiles generated in earlier rounds, by internal name, shown as library classes ([enterGeneratedClassfiles]). */
    private val generatedClassfiles = HashMap<String, ByteArray>()

    private val typeElements = HashMap<String, ClsTypeElement?>()
    private val packages = HashMap<String, ClsPackageElement>()
    private val missingClasses = HashMap<String, ClsTypeElement>()
    private val rawTypes = HashMap<ClsTypeElement, ClsDeclaredType>()

    /**
     * The module's classes in the order KAPT3 gives javac their stubs (`collectJavaSourceFiles`): the stubs directory as `File.walk` lists
     * it. The model walks the origin files there instead, written in the order of the stubs, so the order is KAPT3's where the file system
     * lists files by creation and as arbitrary as KAPT3's where it does not; NonExistentClass, written last, comes first.
     */
    private val moduleOrder: List<String> by lazy {
        val dir = options.stubsOutputDir
        val fromOrigins = dir.walk().filter { it.isFile && it.name.endsWith(ORIGIN_EXTENSION) }
            .map { it.relativeTo(dir).invariantSeparatorsPath.removeSuffix(ORIGIN_EXTENSION) }.filter { it in moduleNodes }.toList()
        listOf(NON_EXISTENT_CLASS) + fromOrigins + moduleNodes.keys.filter { it !in fromOrigins.toSet() }
    }

    /** The root elements of the first round: the module's top-level classes, as javac gets them from the stubs. */
    val sourceRoots: List<ClsTypeElement> by lazy {
        moduleOrder.mapNotNull { name -> typeElement(name)?.takeIf { it.isSource && it.innerEntry == null } }
    }

    fun typeElement(internalName: String): ClsTypeElement? {
        if (internalName in typeElements) return typeElements[internalName]
        val element = loadTypeElement(internalName)
        typeElements[internalName] = element
        return element
    }

    /**
     * Makes [classes] of the sources generated in a round, by internal name, the classes of those names: javac finds a source class before
     * one on the classpath.
     */
    fun enterGenerated(classes: Map<String, Pair<ClassNode, ClsClassOrigin>>) {
        generated += classes
        for ([name, entry] in classes) {
            // javac's `Enter` keeps the class symbol of a source entered again.
            val cached = typeElements[name]
            if (cached != null && cached.isSource) cached.reenter(entry.first, entry.second) else typeElements -= name
        }
    }

    /** Makes [classes], the classfiles generated in a round by internal name, library classes: javac enters them in the next round. */
    fun enterGeneratedClassfiles(classes: Map<String, ByteArray>) {
        generatedClassfiles += classes
        classes.keys.forEach { typeElements -= it }
    }

    /**
     * Adds [roots] to the classpath, after the compile classpath, as an incremental KAPT3 run gives javac the classes compiled from the
     * generated sources and the module's classes (`KaptContext`). As `KaptJavaFileManager` does, a class file in a directory whose
     * package [filteredRoots] has is hidden if its name is in [hiddenTypes], the types of the sources to process again.
     */
    fun addClasspath(roots: List<File>, filteredRoots: List<File>, hiddenTypes: Set<String>) {
        val hidden = { internalName: String ->
            val packagePath = internalName.substringBeforeLast('/', "")
            hiddenTypes.isNotEmpty() && filteredRoots.any { File(it, packagePath).isDirectory } &&
                    packagePath.replace('/', '.') + "." + internalName.substringAfterLast('/') in hiddenTypes
        }
        classpath.hiddenInDirectories = hidden
        addedClasspath = ClasspathIndex(roots).also { it.hiddenInDirectories = hidden }
        typeElements.values.removeIf { it == null || !it.isSource }
    }

    /**
     * Starts a round as javac does (`JavacProcessingEnvironment.Round.newRound`): a class not found before may be found now, and the source
     * classes resolve their declarations again ([ClsTypeElement.reset]). Once a class a classfile names was not found (javac's `ERR` class
     * symbol), javac resets the classes it read from classfiles too.
     */
    fun newRound() {
        typeElements.values.removeIf { it == null }
        val foundError = missingClasses.isNotEmpty()
        typeElements.values.forEach { if (it != null && (it.isSource || foundError)) it.reset() }
        missingClasses.clear()
    }

    /** A class of a generated source: shown as written, without the stub converter's rules. */
    fun isGenerated(element: ClsTypeElement): Boolean = element.isSource && generated[element.node.name]?.first === element.node

    private fun loadTypeElement(internalName: String): ClsTypeElement? {
        moduleNodes[internalName]?.let { node ->
            val origin = ClsClassOrigin.fileOf(options.stubsOutputDir, internalName).takeIf { it.isFile }?.let { ClsClassOrigin.read(it) }
                ?: return null
            if (!isVisibleSourceClass(node)) return null
            return ClsTypeElement(this, node, isSource = true, origin = origin, bytes = null, error = null)
        }
        generated[internalName]?.let { [node, origin] ->
            return ClsTypeElement(this, node, isSource = true, origin = origin, bytes = null, error = null)
        }
        if (internalName == NON_EXISTENT_CLASS) {
            return ClsTypeElement(this, nonExistentClass, isSource = true, origin = null, bytes = null, error = null)
        }
        val bytes = generatedClassfiles[internalName] ?: jdk?.read(internalName) ?: classpath.read(internalName)
            ?: addedClasspath?.read(internalName) ?: return null
        val node = ClassNode()
        ClassReader(bytes).accept(node, ClassReader.SKIP_CODE or ClassReader.SKIP_FRAMES)
        if (node.access and Opcodes.ACC_SYNTHETIC != 0) return null
        return ClsTypeElement(this, node, isSource = false, origin = null, bytes = bytes, error = null)
    }

    /** The converter writes no stub for synthetic, local and anonymous classes, nor for the classes of enum entries. */
    private fun isVisibleSourceClass(node: ClassNode): Boolean {
        if (node.access and Opcodes.ACC_SYNTHETIC != 0) return false
        val entry = node.innerClasses.firstOrNull { it.name == node.name } ?: return true
        val outerName = entry.outerName ?: return false
        val outer = moduleNodes[outerName] ?: return true
        return !(outer.access and Opcodes.ACC_ENUM != 0 && node.superName == outerName && outer.fields.any { it.name == entry.innerName })
    }

    /** An element for a class that is not found, for the error types that name it. */
    private fun missingClass(internalName: String): ClsTypeElement = missingClasses.getOrPut(internalName) {
        val node = ClassNode().apply {
            access = Opcodes.ACC_PUBLIC
            name = internalName
            superName = "java/lang/Object"
        }
        ClsTypeElement(this, node, isSource = false, origin = null, bytes = null, error = null)
    }

    /** A class by its canonical name, resolved as javac resolves a qualified name: the first prefix that is a class, then members. */
    fun typeElementByCanonicalName(name: String): ClsTypeElement? {
        val segments = name.split('.')
        for (k in segments.indices) {
            val top = (segments.subList(0, k) + segments[k]).joinToString("/")
            if (segments[k] == PACKAGE_INFO) return null
            var element = typeElement(top) ?: continue
            for (member in segments.subList(k + 1, segments.size)) {
                element = typeElement(element.node.name + "$" + member)
                    ?.takeIf { it.enclosingClass === element } ?: return null
            }
            return element
        }
        return null
    }

    fun packageElement(name: String): ClsPackageElement = packages.getOrPut(name) { ClsPackageElement(this, name, isRoot = false) }

    fun packageExists(name: String): Boolean {
        val path = name.replace('.', '/')
        return (moduleNodes.keys + generated.keys + generatedClassfiles.keys).any { it.substringBeforeLast('/', "") == path } ||
                classpath.hasPackage(path) || addedClasspath?.hasPackage(path) == true || jdk?.hasPackage(path) == true
    }

    fun packageMembers(name: String): List<Element> {
        val path = name.replace('.', '/')
        // javac lists the classfiles of a package first, as its file manager lists them, then enters the sources: the stubs
        // ([moduleOrder]), then the sources generated, in the order they were.
        val names = LinkedHashSet<String>()
        jdk?.classesIn(path)?.let { names += it }
        names += classpath.classesIn(path)
        addedClasspath?.classesIn(path)?.let { names += it }
        moduleOrder.filterTo(names) { it.substringBeforeLast('/', "") == path }
        generated.keys.filterTo(names) { it.substringBeforeLast('/', "") == path }
        generatedClassfiles.keys.filterTo(names) { it.substringBeforeLast('/', "") == path }
        return names.filter { it.substringAfterLast('/') != PACKAGE_INFO }.mapNotNull { typeElement(it) }.filter { it.innerEntry == null }
    }

    fun objectType(): ClsDeclaredType = declaredTypeOf("java/lang/Object") ?: error("No java.lang.Object")

    fun declaredTypeOf(internalName: String): ClsDeclaredType? = typeElement(internalName)?.let { rawType(it) }

    fun rawType(element: ClsTypeElement): ClsDeclaredType = rawTypes.getOrPut(element) {
        val outer = element.enclosingClass?.takeIf { element.isInner }?.let { rawType(it) } ?: ClsNoType.NONE
        ClsDeclaredType(element, emptyList(), outer)
    }

    fun typeOfInternalName(internalName: String): TypeMirror =
        typeElement(internalName)?.let { rawType(it) } ?: errorType(internalName)

    private fun errorType(internalName: String): ClsErrorType =
        ClsErrorType(internalName.replace('/', '.').replace('$', '.'), missingClass(internalName), emptyList(), null)

    fun typeOfDescriptor(descriptor: String, scope: Element?): TypeMirror = typeOf(SignatureReader.descriptorType(descriptor), scope)

    fun typeOf(sig: Sig, scope: Element?): TypeMirror = when (sig) {
        is Sig.Primitive -> ClsPrimitiveType.ofDescriptor(sig.descriptor)
        is Sig.Array -> ClsArrayType(typeOf(sig.component, scope))
        is Sig.TypeVar -> typeVariable(sig.name, scope)?.asType() ?: correctedTypes.unresolvedTypeVariable(sig.name, scope)
        is Sig.ClassRef -> classType(sig, scope)
    }

    private fun typeVariable(name: String, scope: Element?): ClsTypeParameterElement? = when (scope) {
        is ClsExecutableElement -> scope.typeVariable(name)
        is ClsTypeElement -> scope.typeVariable(name)
        is ClsTypeParameterElement -> typeVariable(name, scope.genericElement)
        else -> null
    }

    private fun classType(sig: Sig.ClassRef, scope: Element?): TypeMirror {
        // javac attributes a stub's types where the class can access them; a classfile it reads names classes without checking.
        val from = scopeClass(scope)?.takeIf { it.isSource }
        var result: ClsDeclaredType? = null
        for (segment in sig.segments) {
            val element = typeElement(segment.internalName) ?: return errorType(segment.internalName)
            if (from != null) correctedTypes.inaccessibleType(element, from)?.let { return it }
            val arguments = segment.arguments.map { argument ->
                when (argument) {
                    is Argument.Star -> ClsWildcardType(null, null)
                    is Argument.Wildcard -> {
                        val bound = typeOf(argument.bound, scope)
                        if (argument.isExtends) ClsWildcardType(bound, null) else ClsWildcardType(null, bound)
                    }
                    is Argument.Exact -> typeOf(argument.type, scope)
                }
            }
            val outer: TypeMirror = when {
                !element.isInner -> ClsNoType.NONE
                result != null -> result
                else -> element.enclosingClass?.let { rawType(it) } ?: ClsNoType.NONE
            }
            result = if (arguments.isEmpty() && outer === ClsNoType.NONE) rawType(element) else ClsDeclaredType(element, arguments, outer)
        }
        return result!!
    }

    private fun fieldTypeAnnotations(type: TypeMirror, field: FieldNode, owner: ClsTypeElement): TypeMirror =
        ClsTypeAnnotations.apply(
            this, type, field.visibleTypeAnnotations.orEmpty() + field.invisibleTypeAnnotations.orEmpty(),
            TypeReference.newTypeReference(TypeReference.FIELD).value, owner,
        )

    /** [type] with the type annotations of [method] at [typeRef] ([ClsTypeAnnotations]). */
    fun methodTypeAnnotations(type: TypeMirror, method: MethodNode, typeRef: Int, owner: ClsTypeElement): TypeMirror =
        ClsTypeAnnotations.apply(
            this, type, method.visibleTypeAnnotations.orEmpty() + method.invisibleTypeAnnotations.orEmpty(), typeRef, owner,
        )

    /** [type] with the type annotations of the class [owner] at [typeRef] ([ClsTypeAnnotations]). */
    fun classTypeAnnotations(type: TypeMirror, owner: ClsTypeElement, typeRef: Int): TypeMirror =
        ClsTypeAnnotations.apply(
            this, type, owner.node.visibleTypeAnnotations.orEmpty() + owner.node.invisibleTypeAnnotations.orEmpty(), typeRef, owner,
        )

    /**
     * A classfile's type annotation on a type of a declaration of [owner], by the stub converter's rules for a module class
     * (`collectTypeAnnotations`); null where javac shows none.
     */
    fun typeAnnotationMirror(node: AnnotationNode, owner: ClsTypeElement): ClsAnnotationMirror? {
        if (!owner.isSource) return annotationMirror(node)
        if (node.desc == "L$NON_EXISTENT_CLASS;" && owner.origin?.correctErrorTypes == true) return null
        val fqName = Type.getType(node.desc).className
        if (!isGenerated(owner) && BLACKLISTED_ANNOTATIONS.any { fqName.startsWith(it) }) return null
        val mirror = annotationMirror(node)
        return if (mirror.annotationType is ClsErrorType && JAVAC_VERSION < 18) null else mirror
    }

    private fun scopeClass(scope: Element?): ClsTypeElement? = when (scope) {
        is ClsTypeElement -> scope
        is ClsExecutableElement -> scope.owner
        is ClsTypeParameterElement -> scopeClass(scope.genericElement)
        else -> null
    }

    fun classFlags(element: ClsTypeElement): Int {
        val node = element.node
        if (element.error != null) return node.access and CLASS_MASK
        // The flags of a generated class are javac's already.
        if (isGenerated(element)) return node.access and (CLASS_MASK or ClsElement.SEALED_FLAG or ClsElement.NON_SEALED_FLAG)
        val nested = element.innerEntry?.outerName != null
        if (!element.isSource) {
            val access = element.innerEntry?.access ?: node.access
            var flags = access and CLASS_MASK
            if (node.access and Opcodes.ACC_INTERFACE != 0) flags = flags or Opcodes.ACC_ABSTRACT
            return flags
        }
        // The converter's flags (`getClassAccessFlags`, `convertModifiers`).
        var access = node.access
        val isEnum = node.access and Opcodes.ACC_ENUM != 0
        if (isEnum) access = access and Opcodes.ACC_FINAL.inv()
        val outer = element.enclosingClass
        val outerIsInterface = when (element.origin?.parentKind) {
            ClsClassOrigin.PARENT_INTERFACE -> true
            ClsClassOrigin.PARENT_CLASS -> false
            else -> outer != null && outer.node.access and Opcodes.ACC_INTERFACE != 0
        }
        if (nested && outerIsInterface) {
            access = (access or Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC) and Opcodes.ACC_PRIVATE.inv() and Opcodes.ACC_PROTECTED.inv()
        } else if (nested && !element.isInner) {
            access = access or Opcodes.ACC_STATIC
        }
        var flags = access and CLASS_MASK
        if (isEnum) flags = flags and Opcodes.ACC_ABSTRACT.inv()
        // javac's implicit flags of a source class.
        if (node.access and Opcodes.ACC_INTERFACE != 0) {
            flags = flags or Opcodes.ACC_ABSTRACT
            if (nested) flags = flags or Opcodes.ACC_STATIC
        }
        if (isEnum) {
            if (nested) flags = flags or Opcodes.ACC_STATIC
            // The stub writes no constant bodies: javac makes the enum final (`Check.implicitEnumFlags`).
            flags = flags or Opcodes.ACC_FINAL
        }
        return flags
    }

    fun members(element: ClsTypeElement): List<ClsElement> =
        if (element.isSource) sourceMembers(element) else libraryMembers(element)

    private fun libraryMembers(element: ClsTypeElement): List<ClsElement> {
        val node = element.node
        val result = ArrayList<ClsElement>()
        for (inner in node.innerClasses) {
            if (inner.outerName != node.name || inner.name == node.name) continue
            if (inner.access and Opcodes.ACC_SYNTHETIC != 0) continue
            typeElement(inner.name)?.let { result += it }
        }
        for (field in node.fields) {
            if (field.access and Opcodes.ACC_SYNTHETIC != 0) continue
            result += libraryField(element, field)
        }
        for (method in node.methods) {
            if (method.access and Opcodes.ACC_SYNTHETIC != 0 || method.name == "<clinit>") continue
            result += libraryMethod(element, method)
        }
        return result
    }

    private fun libraryField(owner: ClsTypeElement, field: FieldNode): ClsVariableElement {
        val isEnumConstant = field.access and Opcodes.ACC_ENUM != 0
        val constant = if (field.access and Opcodes.ACC_FINAL != 0) field.value?.let { coerceConstant(it, field.desc) } else null
        return ClsVariableElement(
            this, owner, field.name, if (isEnumConstant) ElementKind.ENUM_CONSTANT else ElementKind.FIELD, field.access and FIELD_MASK,
            rawAnnotations(field.visibleAnnotations, field.invisibleAnnotations),
            { fieldTypeAnnotations(typeOfDescriptor(field.signature ?: field.desc, owner), field, owner) }, constant, field,
        )
    }

    private fun libraryMethod(owner: ClsTypeElement, method: MethodNode): ClsExecutableElement {
        var flags = method.access and METHOD_MASK
        if (isDefaultInterfaceMethod(owner.node, method.access)) flags = flags or ClsElement.DEFAULT_FLAG
        val signature = method.signature?.let { SignatureReader(it).methodSignature() }
        val descriptorParameters = Type.getArgumentTypes(method.desc)
        // javac drops the outer instance of an inner class's constructor.
        val dropOuter = method.name == "<init>" && owner.isInner && signature == null
        return ClsExecutableElement(
            this, owner, method, flags, rawAnnotations(method.visibleAnnotations, method.invisibleAnnotations), signature,
            parametersProvider = { executable ->
                val types: List<TypeMirror> = signature?.parameters?.map { typeOf(it, executable) }
                    ?: descriptorParameters.drop(if (dropOuter) 1 else 0).map { typeOfDescriptor(it.descriptor, executable) }
                val offset = descriptorParameters.size - types.size
                val names = libraryParameterNames(owner, method, types.size, offset)
                types.mapIndexed { index, unannotated ->
                    val type = methodTypeAnnotations(unannotated, method, TypeReference.newFormalParameterReference(index).value, owner)
                    val annotations = rawAnnotations(
                        method.visibleParameterAnnotations?.getOrNull(index), method.invisibleParameterAnnotations?.getOrNull(index)
                    )
                    parameter(executable, names[index], type, annotations)
                }
            },
            isVarargs = method.access and Opcodes.ACC_VARARGS != 0, origin = null,
        )
    }

    /** javac's `ClassReader` with `saveParameterNames`: MethodParameters, then the local variable table, then `argN`. */
    private fun libraryParameterNames(owner: ClsTypeElement, method: MethodNode, count: Int, offset: Int): List<String> {
        method.parameters?.takeIf { it.size >= count }?.let { parameters ->
            val names = parameters.takeLast(count).map { it.name }
            if (names.all { it != null }) return names
        }
        val withCode = methodWithCode(owner, method)
        val variables = withCode?.localVariables.orEmpty()
            .filter { it.start == withCode!!.instructions.first || isFirstLabel(withCode, it) }
        val descriptorParameters = Type.getArgumentTypes(method.desc)
        var slot = if (method.access and Opcodes.ACC_STATIC != 0) 0 else 1
        val result = ArrayList<String>(count)
        val used = HashSet<String>()
        for ([index, type] in descriptorParameters.withIndex()) {
            if (index >= offset) {
                var name = variables.firstOrNull { it.index == slot }?.name
                if (name == null) {
                    var prefix = "arg"
                    while (true) {
                        name = prefix + used.size
                        if (name !in used) break
                        prefix += "$"
                    }
                }
                used += name
                result += name
            }
            slot += type.size
        }
        return result
    }

    private fun isFirstLabel(method: MethodNode, variable: LocalVariableNode): Boolean {
        var insn = method.instructions.first
        while (insn != null && insn !is LabelNode) insn = insn.next
        return insn === variable.start
    }

    private val methodsWithCode = IdentityHashMap<ClsTypeElement, Map<String, MethodNode>>()

    private fun methodWithCode(owner: ClsTypeElement, method: MethodNode): MethodNode? {
        val bytes = owner.bytes ?: return method
        val methods = methodsWithCode.getOrPut(owner) {
            val node = ClassNode()
            ClassReader(bytes).accept(node, ClassReader.SKIP_FRAMES)
            node.methods.associateBy { it.name + it.desc }
        }
        return methods[method.name + method.desc]
    }

    private fun sourceMembers(element: ClsTypeElement): List<ClsElement> {
        val node = element.node
        val isEnum = element.kind == ElementKind.ENUM
        val isAnnotation = node.access and Opcodes.ACC_ANNOTATION != 0
        val origin = element.origin
        // The origin file keeps offsets in the class's source file only: one path stands for that file.
        val classPosition = if (origin?.hasPosition == true) KotlinPosition("", false, 0) else null
        fun position(offset: Int?) = offset?.takeIf { it != ClsClassOrigin.NO_OFFSET }?.let { KotlinPosition("", false, it) }

        // A generated enum declares its constants among its members; the stub converter writes them first.
        val isGenerated = isGenerated(element)
        val enumConstants = if (isGenerated) emptyList()
        else node.fields.filter { it.access and Opcodes.ACC_ENUM != 0 }.mapNotNull { sourceField(element, it) }

        val members = ArrayList<ClsElement>()
        val data = IdentityHashMap<ClsElement, MemberData>()
        for (field in node.fields) {
            if (field.access and Opcodes.ACC_ENUM != 0 && !isGenerated) continue
            val converted = sourceField(element, field) ?: continue
            members += converted
            data[converted] = MemberData(field.name, field.desc, position(origin?.fields[field.name]?.offset))
        }
        for (method in node.methods) {
            if (isEnum && isImplicitEnumMethod(node, method)) continue
            if (isAnnotation && method.access and Opcodes.ACC_STATIC != 0) continue
            val converted = sourceMethod(element, method) ?: continue
            members += converted
            data[converted] = MemberData(method.name, method.desc, position(origin?.methods[method.name + method.desc]?.offset))
        }
        val implicitEnumMethods = node.methods.filter { isEnum && isImplicitEnumMethod(node, it) }.map { implicitEnumMethod(element, it) }
        for (inner in node.innerClasses) {
            if (inner.outerName != node.name || inner.name == node.name) continue
            val nested = typeElement(inner.name) ?: continue
            if (!nested.isSource) continue
            members += nested
            data[nested] = MemberData(inner.name, Type.getObjectType(inner.name).descriptor, position(origin?.nestedOffsets[inner.name]))
        }
        // A record stub declares its components' fields in its header: javac enters them, then the constructors, before the stub's other
        // declarations (`TypeEnter.RecordPhase`).
        val componentFields = if (!element.isRecord) emptyList() else node.recordComponents.orEmpty().mapNotNull { component ->
            members.firstOrNull {
                it is ClsVariableElement && it.simpleName.contentEquals(component.name) && Opcodes.ACC_STATIC and it.flags == 0
            }
        }
        val sorted = members.filter { it !in componentFields }.sortedWith(MembersPositionComparator(classPosition, data))
        // javac adds a default constructor to a class whose stub declares none, such as a file facade (`TypeEnter.DefaultConstructor`).
        val hasConstructor = members.any { it.kind == ElementKind.CONSTRUCTOR }
        val isInterface = node.access and Opcodes.ACC_INTERFACE != 0
        val defaultConstructor = if (isInterface || hasConstructor) emptyList() else listOf(defaultConstructor(element))
        // javac enters member classes first, then the implicit enum methods, the default constructor, then the stub's declarations
        // in order.
        val declarations = sorted.filter { it !is ClsTypeElement }
        val recordConstructors = if (element.isRecord) declarations.filter { it.kind == ElementKind.CONSTRUCTOR } else emptyList()
        return sorted.filter { it is ClsTypeElement } + implicitEnumMethods + defaultConstructor + enumConstants + componentFields +
                recordConstructors + declarations.filter { it !in recordConstructors }
    }

    /** javac's default constructor (`TypeEnter.BasicConstructorHelper`): the class's access, private for an enum. */
    private fun defaultConstructor(owner: ClsTypeElement): ClsExecutableElement {
        val flags = if (owner.kind == ElementKind.ENUM) Opcodes.ACC_PRIVATE else owner.flags and VISIBILITY_MASK
        return ClsExecutableElement(
            this, owner, MethodNode(flags, "<init>", "()V", null, null), flags, emptyList(), null,
            parametersProvider = { emptyList() }, isVarargs = false, origin = null,
        )
    }

    private fun isImplicitEnumMethod(node: ClassNode, method: MethodNode): Boolean =
        method.name == "values" && method.desc == "()[L${node.name};" ||
                method.name == "valueOf" && method.desc == "(Ljava/lang/String;)L${node.name};"

    private fun implicitEnumMethod(owner: ClsTypeElement, method: MethodNode): ClsExecutableElement =
        ClsExecutableElement(
            this, owner, method, Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC, emptyList(), null,
            parametersProvider = { executable ->
                Type.getArgumentTypes(method.desc).map {
                    parameter(executable, "name", typeOfDescriptor(it.descriptor, executable), emptyList())
                }
            },
            isVarargs = false, origin = null,
        )

    private fun sourceField(owner: ClsTypeElement, field: FieldNode): ClsVariableElement? {
        if (field.access and Opcodes.ACC_SYNTHETIC != 0 || isIgnored(field.invisibleAnnotations)) return null
        val isEnumConstant = field.access and Opcodes.ACC_ENUM != 0
        var flags = field.access and FIELD_MASK
        if (owner.node.access and Opcodes.ACC_INTERFACE != 0 || isEnumConstant) {
            flags = flags or Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL
        }
        val isStatic = flags and Opcodes.ACC_STATIC != 0
        return ClsVariableElement(
            this, owner, field.name, if (isEnumConstant) ElementKind.ENUM_CONSTANT else ElementKind.FIELD, flags,
            sourceAnnotations(
                owner, field.access, field.visibleAnnotations, field.invisibleAnnotations, override = false,
                owner.origin?.fields[field.name]?.annotationTypes.orEmpty(),
                owner.origin?.fields[field.name]?.annotationClassLiterals.orEmpty(),
                owner.origin?.fields[field.name]?.annotationErrorArguments.orEmpty(), isClass = false,
            ),
            {
                owner.origin?.fields[field.name]?.type?.let { correctedTypes.memberType(it, owner, isStatic) }
                    ?: fieldTypeAnnotations(typeOfDescriptor(field.signature ?: field.desc, owner), field, owner)
            },
            // A record stub declares its components' fields in its header, with no initializer.
            if (isEnumConstant || isRecordComponentField(owner, field)) null else owner.origin?.fields[field.name]?.stubConstant,
            field,
        )
    }

    private fun isRecordComponentField(owner: ClsTypeElement, field: FieldNode): Boolean =
        field.access and Opcodes.ACC_STATIC == 0 && owner.isRecord && owner.node.recordComponents.orEmpty().any { it.name == field.name }

    private fun sourceMethod(owner: ClsTypeElement, method: MethodNode): ClsExecutableElement? {
        val node = owner.node
        if (isIgnored(method.invisibleAnnotations)) return null
        val declaration = owner.origin?.methods[method.name + method.desc]
        if (owner.origin != null && declaration == null) return null
        val isAnnotationHolderForProperty = method.access and Opcodes.ACC_SYNTHETIC != 0 && method.access and Opcodes.ACC_STATIC != 0 &&
                method.name.endsWith(JvmAbi.ANNOTATED_PROPERTY_METHOD_NAME_SUFFIX)
        if (method.access and Opcodes.ACC_SYNTHETIC != 0 && !isAnnotationHolderForProperty) return null
        val isConstructor = method.name == "<init>"
        // The converter writes no stub for a method whose name is not a Java name, such as `<clinit>`.
        if (!isConstructor && !isValidIdentifier(method.name)) return null

        val isOverride = declaration?.isOverride == true
        val isEnum = node.access and Opcodes.ACC_ENUM != 0
        val access = if (isEnum && isConstructor) method.access and VISIBILITY_MASK.inv() else method.access
        var flags = access and METHOD_MASK
        if (isDefaultInterfaceMethod(node, access)) flags = flags or ClsElement.DEFAULT_FLAG
        // javac's implicit flags.
        val isInterface = node.access and Opcodes.ACC_INTERFACE != 0
        if (isInterface && flags and Opcodes.ACC_PRIVATE == 0) flags = flags or Opcodes.ACC_PUBLIC
        if (isEnum && isConstructor) flags = flags or Opcodes.ACC_PRIVATE

        val signature = method.signature?.let { SignatureReader(it).methodSignature() }
        // The stub's parameters: the last ones of the descriptor (`getParametersInfo` drops an enum constructor's name and ordinal and
        // an inner class constructor's outer instance), named as the origin file says.
        val descriptorTypes = Type.getArgumentTypes(method.desc)
        val rawNames = declaration?.parameterNames ?: descriptorTypes.indices.map { "p$it" }
        val rawTypes = descriptorTypes.takeLast(rawNames.size)
        val varargIndex =
            rawTypes.lastIndex.takeIf { it >= 0 && method.access and Opcodes.ACC_VARARGS != 0 && rawTypes[it].sort == Type.ARRAY }

        return ClsExecutableElement(
            this, owner, method, flags,
            sourceAnnotations(
                owner, method.access, method.visibleAnnotations, method.invisibleAnnotations, isOverride,
                declaration?.annotationTypes.orEmpty(), declaration?.annotationClassLiterals.orEmpty(),
                declaration?.annotationErrorArguments.orEmpty(), isClass = false,
            ),
            signature,
            parametersProvider = { executable ->
                val sigParameters = signature?.parameters?.takeIf { it.size >= rawNames.size }?.takeLast(rawNames.size)
                // The stub's canonical constructor of a record takes its components' types (`convertRecord`).
                val canonicalParameterTypes = if (isConstructor && owner.isRecord && method.desc == ClsRecords.canonicalDescriptor(owner)) {
                    owner.node.recordComponents.orEmpty().map { component ->
                        val field = owner.node.fields.first { it.name == component.name && it.access and Opcodes.ACC_STATIC == 0 }
                        owner.origin?.fields[field.name]?.type?.let { correctedTypes.memberType(it, owner, false) }
                            ?: fieldTypeAnnotations(typeOfDescriptor(field.signature ?: field.desc, owner), field, owner)
                    }
                } else null
                rawNames.mapIndexed { index, rawName ->
                    val name = when {
                        rawName == "_" -> "p$index"
                        isValidIdentifier(rawName) -> rawName
                        else -> "p" + index + "_" + rawName.hashCode().ushr(1)
                    }
                    val isStatic = executable.flags and Opcodes.ACC_STATIC != 0
                    val type = declaration?.parameterTypes?.getOrNull(index)?.let { correctedTypes.memberType(it, executable, isStatic) }
                        ?: canonicalParameterTypes?.getOrNull(index)
                        ?: methodTypeAnnotations(
                            sigParameters?.get(index)?.let { typeOf(it, executable) }
                                ?: typeOfDescriptor(rawTypes[index].descriptor, executable),
                            method, TypeReference.newFormalParameterReference(index).value, owner,
                        )
                    val visible = method.visibleParameterAnnotations?.getOrNull(index)
                    val invisible = method.invisibleParameterAnnotations?.getOrNull(index)
                    val errorAnnotationTypes = declaration?.parameterAnnotationTypes?.getOrNull(index).orEmpty()
                    val classLiterals = declaration?.parameterAnnotationClassLiterals?.getOrNull(index).orEmpty()
                    val errorArguments = declaration?.parameterAnnotationErrorArguments?.getOrNull(index).orEmpty()
                    val annotations = sourceAnnotations(
                        owner, 0, visible, invisible, override = false, errorAnnotationTypes, classLiterals, errorArguments,
                        isClass = false,
                    )
                    parameter(executable, name, type, annotations)
                }
            },
            isVarargs = varargIndex != null, origin = declaration,
        )
    }

    private fun parameter(executable: ClsExecutableElement, name: String, type: TypeMirror, annotations: List<ClsAnnotationMirror>) =
        ClsVariableElement(this, executable, name, ElementKind.PARAMETER, 0, annotations, { type }, null, null)

    private fun isDefaultInterfaceMethod(containingClass: ClassNode, methodAccess: Int): Boolean =
        containingClass.access and Opcodes.ACC_INTERFACE != 0 &&
                methodAccess and (Opcodes.ACC_ABSTRACT or Opcodes.ACC_STATIC or Opcodes.ACC_PRIVATE) == 0

    private fun isIgnored(annotations: List<AnnotationNode>?): Boolean =
        annotations?.any { Type.getType(it.desc).className == KaptIgnored::class.java.name } ?: false

    private fun isValidIdentifier(name: String): Boolean =
        name.isNotEmpty() && Character.isJavaIdentifierStart(name[0]) && name.all { Character.isJavaIdentifierPart(it) } &&
                name !in JAVA_KEYWORDS

    /**
     * The converter's annotation rules (`convertModifiers`, `filterAndConvertAnnotation`) for a declaration of [owner], [isClass] for
     * [owner] itself. With correctErrorTypes, [errorAnnotationTypes] are the stub's types of its `@error.NonExistentClass` annotations, in
     * order; [classLiterals] and [errorArguments] are the class literals and the arguments the classfile drops, for each of its annotations
     * in order.
     */
    fun sourceAnnotations(
        owner: ClsTypeElement, access: Int, visible: List<AnnotationNode>?, invisible: List<AnnotationNode>?, override: Boolean,
        errorAnnotationTypes: List<String?>, classLiterals: List<Map<String, List<String>>?>, errorArguments: List<Map<String, String>?>,
        isClass: Boolean,
    ): List<ClsAnnotationMirror> {
        val stripMetadata = owner.origin?.stripMetadata == true
        val correctErrorTypes = owner.origin?.correctErrorTypes == true
        // A generated source has its annotations as written.
        val asWritten = isGenerated(owner)
        var errorAnnotationIndex = 0
        var annotationIndex = 0
        val result = ArrayList<ClsAnnotationMirror>()
        var seenOverride = false
        fun add(annotation: AnnotationNode, literals: Map<String, List<String>>?, arguments: Map<String, String>?) {
            if (correctErrorTypes && annotation.desc == "L$NON_EXISTENT_CLASS;") {
                // The stub names the annotation class as written, or writes `java.lang.Object` (null) for it.
                val text = errorAnnotationTypes.getOrNull(errorAnnotationIndex++) ?: return
                correctedTypes.annotationMirror(text, owner, isClass)?.let { result += it }
                return
            }
            if (annotation.desc == "Ljava/lang/Override;") {
                if (seenOverride) return
                seenOverride = true
            }
            val fqName = Type.getType(annotation.desc).className
            if (!asWritten && (BLACKLISTED_ANNOTATIONS.any { fqName.startsWith(it) } || stripMetadata && fqName == "kotlin.Metadata")) {
                return
            }
            val mirror = withStubArguments(annotationMirror(annotation), literals, arguments, owner, isClass)
            // javac 18 and later keep an annotation whose class is not found, with no values (`Annotate.annotateNow`); earlier ones
            // drop it.
            if (mirror.annotationType is ClsErrorType && JAVAC_VERSION < 18) return
            result += mirror
        }
        fun addNode(annotation: AnnotationNode) {
            add(annotation, classLiterals.getOrNull(annotationIndex), errorArguments.getOrNull(annotationIndex))
            annotationIndex++
        }
        visible?.forEach(::addNode)
        if (override) add(AnnotationNode("Ljava/lang/Override;"), null, null)
        invisible?.forEach(::addNode)
        if (!asWritten && access and Opcodes.ACC_DEPRECATED != 0) result += annotationMirror(AnnotationNode("Ljava/lang/Deprecated;"))
        return result
    }

    /**
     * [mirror] with the arguments the classfile drops and the stub has, by element name: the class literals of [literals] and the
     * arguments of [arguments], which javac cannot attribute.
     */
    private fun withStubArguments(
        mirror: ClsAnnotationMirror, literals: Map<String, List<String>>?, arguments: Map<String, String>?, owner: ClsTypeElement,
        isClass: Boolean,
    ): ClsAnnotationMirror {
        val element = (mirror.annotationType as? ClsDeclaredType)?.element ?: return mirror
        @Suppress("UNCHECKED_CAST")
        val values = LinkedHashMap(mirror.elementValues as Map<ClsExecutableElement, ClsAnnotationValue>)
        fun method(name: String) =
            element.members.filterIsInstance<ClsExecutableElement>().firstOrNull { it.simpleName.contentEquals(name) }
        // A key `a.b` is the element `b` of the annotation in `a`, `a.1.b` that of the second annotation of the array in `a`.
        fun <V> under(map: Map<String, V>?, prefix: String): Map<String, V> =
            map.orEmpty().filterKeys { it.startsWith("$prefix.") }.mapKeys { it.key.removePrefix("$prefix.") }
        val nestedNames =
            (literals.orEmpty().keys + arguments.orEmpty().keys).filter { '.' in it }.map { it.substringBefore('.') }.distinct()
        for (name in nestedNames) {
            val method = method(name) ?: continue
            val value = values[method] ?: continue
            values[method] = when (val nested = value.value) {
                is ClsAnnotationMirror ->
                    ClsAnnotationValue(withStubArguments(nested, under(literals, name), under(arguments, name), owner, isClass))
                is List<*> -> ClsAnnotationValue(nested.mapIndexed { index, item ->
                    val mirror = (item as ClsAnnotationValue).value as? ClsAnnotationMirror ?: return@mapIndexed item
                    val nestedLiterals = under(literals, "$name.$index")
                    val nestedArguments = under(arguments, "$name.$index")
                    if (nestedLiterals.isEmpty() && nestedArguments.isEmpty()) item
                    else ClsAnnotationValue(withStubArguments(mirror, nestedLiterals, nestedArguments, owner, isClass))
                })
                else -> value
            }
        }
        for ([name, texts] in literals.orEmpty().filterKeys { '.' !in it }) {
            val method = method(name) ?: continue
            val items = texts.map { correctedTypes.classLiteral(it, owner, isClass) }
            values[method] = if (method.returnType is ClsArrayType) ClsAnnotationValue(items) else items.firstOrNull() ?: continue
        }
        for ([name, text] in arguments.orEmpty().filterKeys { '.' !in it }) {
            val method = method(name) ?: continue
            values[method] = correctedTypes.errorArgument(text, owner, isClass, method.returnType)
        }
        // javac drops the value of an element whose type it does not find (`Annotate.attributeAnnotationValues`).
        val dropped = values.keys.filter { correctedTypes.isErroneous(it.returnType) }
        if (literals.isNullOrEmpty() && arguments.isNullOrEmpty() && dropped.isEmpty()) return mirror
        return ClsAnnotationMirror(mirror.annotationType, values - dropped.toSet(), dropped.mapNotNull { values[it] })
    }

    /**
     * The annotations of [parameter], those of the type annotations of its class or method at its index (`TypeVariableSymbol
     * .getAnnotationMirrors`). The placeholders of a source's come in the declaration's [ClsClassOrigin.annotationTypes] after its own.
     */
    fun typeParameterAnnotations(parameter: ClsTypeParameterElement): List<ClsAnnotationMirror> {
        val generic = parameter.genericElement
        val [owner, sort] = when (generic) {
            is ClsTypeElement -> generic to TypeReference.CLASS_TYPE_PARAMETER
            is ClsExecutableElement -> generic.owner to TypeReference.METHOD_TYPE_PARAMETER
            else -> return emptyList()
        }
        val [visible, invisible, declaration] = when (generic) {
            is ClsTypeElement -> Triple(generic.node.visibleTypeAnnotations, generic.node.invisibleTypeAnnotations, generic.node.let {
                it.visibleAnnotations.orEmpty() + it.invisibleAnnotations.orEmpty()
            })
            else -> (generic as ClsExecutableElement).method.let {
                Triple(
                    it.visibleTypeAnnotations, it.invisibleTypeAnnotations,
                    it.visibleAnnotations.orEmpty() + it.invisibleAnnotations.orEmpty(),
                )
            }
        }
        val index = generic.typeParameters.indexOf(parameter)
        fun TypeAnnotationNode.isAt(at: Int) = TypeReference(typeRef).let { it.sort == sort && it.typeParameterIndex == at }
        fun ofParameter(at: Int) = visible.orEmpty().filter { it.isAt(at) } to invisible.orEmpty().filter { it.isAt(at) }
        val [ownVisible, ownInvisible] = ofParameter(index)
        if (!owner.isSource) return rawAnnotations(ownVisible, ownInvisible)
        val placeholder = "L$NON_EXISTENT_CLASS;"
        val errorTypes = when (generic) {
            is ClsTypeElement -> generic.origin?.annotationTypes
            else -> (generic as ClsExecutableElement).origin?.annotationTypes
        }.orEmpty()
        val before = declaration.count { it.desc == placeholder } +
                (0 until index).sumOf { at -> ofParameter(at).let { [v, i] -> (v + i).count { it.desc == placeholder } } }
        return sourceAnnotations(
            owner, 0, ownVisible, ownInvisible, override = false, errorTypes.drop(before), emptyList(), emptyList(), isClass = false,
        )
    }

    fun rawAnnotations(visible: List<AnnotationNode>?, invisible: List<AnnotationNode>?): List<ClsAnnotationMirror> {
        if (visible.isNullOrEmpty() && invisible.isNullOrEmpty()) return emptyList()
        return (visible.orEmpty() + invisible.orEmpty()).map { annotationMirror(it) }
    }

    fun annotationMirror(node: AnnotationNode): ClsAnnotationMirror {
        val type = typeOfDescriptor(node.desc, null)
        val element = (type as? ClsDeclaredType)?.element
        val values = LinkedHashMap<ClsExecutableElement, ClsAnnotationValue>()
        val pairs = node.values.orEmpty()
        for (i in 0 until pairs.size / 2) {
            val name = pairs[2 * i] as String
            val method = element?.members
                ?.firstOrNull { it is ClsExecutableElement && it.simpleName.contentEquals(name) } as? ClsExecutableElement ?: continue
            values[method] = annotationValue(pairs[2 * i + 1], method.returnType)
        }
        return ClsAnnotationMirror(type, values, emptyList())
    }

    fun annotationValue(value: Any, expected: TypeMirror?): ClsAnnotationValue = ClsAnnotationValue(
        when (value) {
            is Type -> typeOfDescriptor(value.descriptor, null)
            is Array<*> -> enumConstant(value[0] as String, value[1] as String)
            is AnnotationNode -> annotationMirror(value)
            is List<*> -> {
                val component = (expected as? ClsArrayType)?.componentType
                value.map { annotationValue(it!!, component) }
            }
            is BooleanArray -> value.map { ClsAnnotationValue(it) }
            is ByteArray -> value.map { ClsAnnotationValue(it) }
            is CharArray -> value.map { ClsAnnotationValue(it) }
            is ShortArray -> value.map { ClsAnnotationValue(it) }
            is IntArray -> value.map { ClsAnnotationValue(it) }
            is LongArray -> value.map { ClsAnnotationValue(it) }
            is FloatArray -> value.map { ClsAnnotationValue(it) }
            is DoubleArray -> value.map { ClsAnnotationValue(it) }
            else -> if (expected == null || !expected.kind.isPrimitive) value
                else coerceConstant(value, ClsPrimitive.valueOf(expected.kind.name).desc) ?: value
        }
    )

    private fun enumConstant(descriptor: String, name: String): Element {
        val element = typeElement(Type.getType(descriptor).internalName)
        return element?.members?.firstOrNull { it.kind == ElementKind.ENUM_CONSTANT && it.simpleName.contentEquals(name) }
            ?: ClsVariableElement(this, element ?: missingClass(Type.getType(descriptor).internalName), name, ElementKind.ENUM_CONSTANT,
                                  Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL, emptyList(),
                                  { typeOfDescriptor(descriptor, null) }, null, null)
    }

    /**
     * The annotations of the package [name], those of its `package-info` class: a generated `package-info.java`'s by the source rules, a
     * classfile's as javac's `ClassReader` reads them.
     */
    fun packageAnnotations(name: String): List<ClsAnnotationMirror> {
        val internalName = (if (name.isEmpty()) "" else name.replace('.', '/') + "/") + PACKAGE_INFO
        generated[internalName]?.let { return typeElement(internalName)?.annotations.orEmpty() }
        val bytes = jdk?.read(internalName) ?: classpath.read(internalName) ?: addedClasspath?.read(internalName) ?: return emptyList()
        val node = ClassNode().also { ClassReader(bytes).accept(it, ClassReader.SKIP_CODE or ClassReader.SKIP_FRAMES) }
        return rawAnnotations(node.visibleAnnotations, node.invisibleAnnotations)
    }

    fun docComment(element: Element): String? = when (element) {
        is ClsPackageElement -> element.name.let { name ->
            generated[(if (name.isEmpty()) "" else name.replace('.', '/') + "/") + PACKAGE_INFO]?.second?.kdoc
        }
        is ClsTypeElement -> element.origin?.kdoc
        is ClsExecutableElement -> element.origin?.kdoc
        is ClsVariableElement -> element.field?.takeIf { element.kind == ElementKind.FIELD }?.let { field ->
            (element.enclosingElement as? ClsTypeElement)?.origin?.fields[field.name]?.kdoc
        }
        else -> null
    }

    override fun close() {
        classpath.close()
        addedClasspath?.close()
        jdk?.close()
    }

    companion object {
        const val NON_EXISTENT_CLASS = "error/NonExistentClass"

        private const val ORIGIN_EXTENSION = ".kapt_origin"

        /** The class of a package's annotations: `package-info`, which is no class of the package to processors. */
        private const val PACKAGE_INFO = "package-info"

        /** The version of the running javac, which KAPT3 would run: javac's model differs between versions. */
        val JAVAC_VERSION: Int =
            System.getProperty("java.specification.version")?.removePrefix("1.")?.substringBefore('.')?.toIntOrNull() ?: 0

        private const val VISIBILITY_MASK = Opcodes.ACC_PUBLIC or Opcodes.ACC_PRIVATE or Opcodes.ACC_PROTECTED
        private const val CLASS_MASK = VISIBILITY_MASK or Opcodes.ACC_FINAL or Opcodes.ACC_ABSTRACT or Opcodes.ACC_STATIC
        private const val METHOD_MASK = VISIBILITY_MASK or Opcodes.ACC_FINAL or Opcodes.ACC_ABSTRACT or Opcodes.ACC_STATIC or
                Opcodes.ACC_SYNCHRONIZED or Opcodes.ACC_NATIVE or Opcodes.ACC_STRICT
        private const val FIELD_MASK = VISIBILITY_MASK or Opcodes.ACC_FINAL or Opcodes.ACC_STATIC or Opcodes.ACC_VOLATILE or
                Opcodes.ACC_TRANSIENT

        private val BLACKLISTED_ANNOTATIONS = listOf(
            "java.lang.Deprecated", "kotlin.Deprecated", "java.lang.Synthetic", "synthetic.kotlin.jvm.GeneratedByJvmOverloads",
        )

        private val JAVA_KEYWORDS = setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue", "default", "do",
            "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if", "implements", "import", "instanceof",
            "int", "interface", "long", "native", "new", "package", "private", "protected", "public", "return", "short", "static",
            "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void", "volatile", "while",
            "true", "false", "null", "_",
        )

        /** A constant as javac's `VarSymbol.getConstantValue` gives it for a field of type [descriptor]. */
        fun coerceConstant(value: Any, descriptor: String): Any? = when (descriptor) {
            "Z" -> when (value) { is Boolean -> value; is Number -> value.toInt() != 0; else -> null }
            "B" -> (value as? Number)?.toByte() ?: (value as? Char)?.code?.toByte()
            "S" -> (value as? Number)?.toShort() ?: (value as? Char)?.code?.toShort()
            "C" -> (value as? Char) ?: (value as? Number)?.toInt()?.toChar()
            "I" -> (value as? Number)?.toInt() ?: (value as? Char)?.code
            "J" -> (value as? Number)?.toLong() ?: (value as? Char)?.code?.toLong()
            "F" -> (value as? Number)?.toFloat() ?: (value as? Char)?.code?.toFloat()
            "D" -> (value as? Number)?.toDouble() ?: (value as? Char)?.code?.toDouble()
            "Ljava/lang/String;" -> value as? String
            else -> null
        }
    }
}

/**
 * Classes of the compile classpath, from jars and directories in classpath order: first found wins, and a package lists its classes root by
 * root, a jar's in the order of its entries and a directory's as the file system lists it, as javac's file manager does.
 */
private class ClasspathIndex(roots: List<File>) : Closeable {
    /** A jar's classes by internal name, in the order of its entries. */
    private class Jar(val file: ZipFile) {
        val classes: Set<String> by lazy {
            file.entries().asSequence().map { it.name }.filter { it.endsWith(".class") && !it.startsWith("META-INF/") }
                .mapTo(LinkedHashSet()) { it.removeSuffix(".class") }
        }
        val packages: Map<String, List<String>> by lazy { classes.groupBy { it.substringBeforeLast('/', "") } }
    }

    /** The roots in classpath order: a [File] directory or a [Jar]. */
    private val roots: List<Any> = roots.mapNotNull { root ->
        when {
            root.isDirectory -> root
            root.isFile -> try {
                Jar(ZipFile(root))
            } catch (_: Exception) {
                null
            }
            else -> null
        }
    }

    /** Class files in directories that javac does not list, by internal name ([ClsEnv.addClasspath]). */
    var hiddenInDirectories: (String) -> Boolean = { false }

    fun read(internalName: String): ByteArray? {
        for (root in roots) {
            if (root is Jar) {
                if (internalName !in root.classes) continue
                return root.file.getInputStream(root.file.getEntry("$internalName.class")).use { it.readBytes() }
            }
            if (hiddenInDirectories(internalName)) continue
            val file = File(root as File, "$internalName.class")
            if (file.isFile) return file.readBytes()
        }
        return null
    }

    fun hasPackage(path: String): Boolean = roots.any { if (it is Jar) path in it.packages else File(it as File, path).isDirectory }

    fun classesIn(path: String): List<String> {
        val result = ArrayList<String>()
        for (root in roots) {
            if (root is Jar) {
                result += root.packages[path].orEmpty()
                continue
            }
            File(root as File, path).listFiles()?.filter { it.isFile && it.name.endsWith(".class") }
                ?.map { (if (path.isEmpty()) "" else "$path/") + it.name.removeSuffix(".class") }
                ?.filterNotTo(result, hiddenInDirectories)
        }
        return result
    }

    override fun close() {
        roots.forEach { (it as? Jar)?.file?.close() }
    }
}

/** The classes of a JDK's runtime image (`jrt:/`), by package. */
private class JdkImage(private val fileSystem: FileSystem, private val ownsFileSystem: Boolean) : Closeable {
    private val moduleByPackage: Map<String, String> by lazy {
        val result = HashMap<String, String>()
        Files.newDirectoryStream(fileSystem.getPath("/packages")).use { packages ->
            for (pkg in packages) {
                val name = pkg.fileName.toString().removeSuffix("/").replace('.', '/')
                Files.newDirectoryStream(pkg).use { modules ->
                    modules.firstOrNull()?.let { result[name] = it.fileName.toString().removeSuffix("/") }
                }
            }
        }
        result
    }

    fun read(internalName: String): ByteArray? {
        val module = moduleByPackage[internalName.substringBeforeLast('/', "")] ?: return null
        val path = fileSystem.getPath("/modules/$module/$internalName.class")
        return if (Files.isRegularFile(path)) Files.readAllBytes(path) else null
    }

    fun hasPackage(path: String): Boolean = path in moduleByPackage

    fun classesIn(path: String): List<String> {
        val module = moduleByPackage[path] ?: return emptyList()
        val dir = fileSystem.getPath("/modules/$module/$path")
        if (!Files.isDirectory(dir)) return emptyList()
        return Files.newDirectoryStream(dir).use { stream ->
            stream.map { it.fileName.toString() }.filter { it.endsWith(".class") && it != "module-info.class" }
                .map { "$path/" + it.removeSuffix(".class") }
        }
    }

    override fun close() {
        if (ownsFileSystem) fileSystem.close()
    }

    companion object {
        fun open(jdkHome: File?): JdkImage? = try {
            val runningHome = File(System.getProperty("java.home")).canonicalFile
            if (jdkHome == null || jdkHome.canonicalFile == runningHome) {
                JdkImage(FileSystems.getFileSystem(URI.create("jrt:/")), ownsFileSystem = false)
            } else {
                JdkImage(FileSystems.newFileSystem(URI.create("jrt:/"), mapOf("java.home" to jdkHome.absolutePath)), ownsFileSystem = true)
            }
        } catch (_: Exception) {
            null
        }
    }
}

