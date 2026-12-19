/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.classfileapt

import org.jetbrains.kotlin.kapt.base.stubs.KotlinPosition
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import java.io.File
import javax.lang.model.element.*
import javax.lang.model.type.DeclaredType
import javax.lang.model.type.TypeKind
import javax.lang.model.type.TypeMirror

/**
 * The types the stub converter corrects with `correctErrorTypes` ([ClsFieldOrigin.type], [ClsMethodOrigin.returnType],
 * [ClsMethodOrigin.parameterTypes], [ClsClassOrigin.superclass], [ClsClassOrigin.interfaces]): Java type text as the stub has it, resolved
 * as javac resolves it there (`Resolve.findType`). A name javac does not find gives an error type: as `Attr` makes it for a member, and as
 * `TypeEnter.modelMissingTypes` shows it for a supertype.
 */
internal class ClsCorrectedTypeResolver(private val env: ClsEnv) {
    /** javac's `Symtab.rootPackage`, the owner of [errorClassOfAny]. */
    private val rootPackage = ClsPackageElement(env, "", isRoot = true)

    /** javac's `Symtab.noSymbol`, the owner of the error class of a simple name. */
    private val noSymbol = ClsNoSymbol(env, rootPackage)

    /** javac's `Symtab.errSymbol`: the class of `<any>`, the error type of an erroneous parameterized type. */
    private val errorClassOfAny: ClsTypeElement by lazy {
        errorClass("<any>", rootPackage, ATTR_ERROR_FLAGS, emptyList(), isAttributed = true)
    }

    /** `<any>`, the type javac gives an erroneous parameterized type, for the type [written] in the stub. */
    private fun errorTypeOfAny(written: TypeMirror?): ClsErrorType = ClsErrorType("<any>", errorClassOfAny, emptyList(), written)

    /**
     * The type [text] of a field of the class [scope], or of a return or parameter type of the method [scope]; [isStatic] for a static
     * field or method, or a field of an interface (`MemberEnter`).
     */
    fun memberType(text: String, scope: ClsElement, isStatic: Boolean): TypeMirror {
        val owner = scope as? ClsTypeElement ?: (scope as ClsExecutableElement).owner
        val scope = Scope(owner, scope as? ClsExecutableElement, isStatic, baseClause = false, reportsMissing = false)
        return attribute(TypeParser(text).parse(), scope)
    }

    /**
     * The type of a type variable [name] a signature names out of its scope, as of a member a Kotlin class inherits from a Java interface
     * (`abstract V get(...)` of `MutableMap`): javac resolves the stub's name like any other; a classfile's is an error type.
     */
    fun unresolvedTypeVariable(name: String, scope: Element?): TypeMirror {
        val declaration = (scope as? ClsTypeParameterElement)?.genericElement ?: scope
        val owner = declaration as? ClsTypeElement ?: (declaration as? ClsExecutableElement)?.owner
        if (owner == null || !owner.isSource) return attributeError(name, noSymbol)
        val isStatic = (declaration as? ClsExecutableElement)?.let { it.flags and Opcodes.ACC_STATIC != 0 } ?: false
        return memberType(name, declaration as ClsElement, isStatic)
    }

    /** The supertype [text] of [owner] as the model shows it; [isInterface] for one of its interfaces. */
    fun supertype(text: String, owner: ClsTypeElement, isInterface: Boolean): TypeMirror {
        val tree = TypeParser(text).parse()
        val type = attribute(tree, headerScope(owner, reportsMissing = true))
        return if (type is ClsErrorType) Synthesizer(isInterface).visit(tree) else type
    }

    /**
     * The annotation of type [text] on a declaration of [owner], [isClass] for an annotation of [owner] itself, as javac shows it
     * (`Annotate.annotateNow`): an annotation class it does not find with no values from javac 18 on, earlier none; none for a class that
     * is not an annotation class.
     */
    fun annotationMirror(text: String, owner: ClsTypeElement, isClass: Boolean): ClsAnnotationMirror? {
        val type = annotationType(text, owner, isClass)
        return when {
            type is ClsErrorType -> if (keepsErrorAnnotations) ClsAnnotationMirror(type, emptyMap(), emptyList()) else null
            type is ClsDeclaredType && type.element.kind == ElementKind.ANNOTATION_TYPE ->
                ClsAnnotationMirror(type, emptyMap(), emptyList())
            else -> null
        }
    }

    /**
     * The annotation class [text] of an annotation on a declaration of [owner], [isClass] for an annotation of [owner] itself: javac
     * attributes those in the environment of the class's header (`TypeEnter.HeaderPhase`).
     */
    fun annotationType(text: String, owner: ClsTypeElement, isClass: Boolean): TypeMirror {
        val scope = if (isClass) headerScope(owner, reportsMissing = true)
        else Scope(owner, null, false, baseClause = false, reportsMissing = false)
        return attribute(TypeParser(text).parse(), scope)
    }

    /**
     * The class literal `text.class` in an annotation of a declaration of [owner], [isClass] for an annotation of [owner] itself
     * (`Annotate.getAnnotationClassValue`): javac's `<error>` for a type it does not find.
     */
    fun classLiteral(text: String, owner: ClsTypeElement, isClass: Boolean): ClsAnnotationValue {
        val scope = if (isClass) headerScope(owner, reportsMissing = true)
        else Scope(owner, null, false, baseClause = false, reportsMissing = false)
        val type = attribute(TypeParser(text).parse(), scope)
        val component = generateSequence(type) { (it as? ClsArrayType)?.componentType }.last()
        if (component !is ClsErrorType) return ClsAnnotationValue(type)
        return ClsAnnotationValue(ClsErrorValue(listOf((if (type is ClsArrayType) "Array" else component.name) to "class")))
    }

    /**
     * The value javac gives the stub's annotation argument [text], which the classfile lacks, for an element of type [expected]
     * (`Annotate.attributeAnnotationValue`): an `Attribute.Error`, a list of them for an array. Where an enum is expected, javac
     * reports it.
     */
    fun errorArgument(text: String, owner: ClsTypeElement, isClass: Boolean, expected: TypeMirror): ClsAnnotationValue {
        val elements = if (text.startsWith("{")) splitArray(text.removePrefix("{").removeSuffix("}")) else listOf(text)
        val component = (expected as? ClsArrayType)?.componentType ?: expected
        val isEnum = component is ClsDeclaredType && component.element.kind == ElementKind.ENUM
        val values = elements.map { element ->
            // An enum javac finds now, e.g. generated in an earlier round, gives its constant.
            (if (isEnum) ClsTypeAnnotations.value(env, element, component, owner) else null) ?: run {
                if (isEnum) report("an enum annotation value must be an enum constant")
                ClsAnnotationValue(ClsErrorValue(listOfNotNull(selectedConstant(element, owner, isClass))))
            }
        }
        if (expected is ClsArrayType) return ClsAnnotationValue(values)
        return values.singleOrNull() ?: ClsAnnotationValue(ClsErrorValue(values.flatMap { it.errorValue?.constants.orEmpty() }))
    }

    /** Whether javac's `Type.isErroneous` holds for [type]: it contains a type javac does not find. */
    fun isErroneous(type: TypeMirror): Boolean = when (type) {
        is ClsErrorType -> true
        is ClsArrayType -> isErroneous(type.componentType)
        is ClsDeclaredType -> type.typeArguments.any { isErroneous(it) }
        is ClsWildcardType -> (type.extendsBound ?: type.superBound)?.let { isErroneous(it) } == true
        else -> false
    }

    /** The name `a.b.C.NAME` selects, by the class javac resolves `a.b.C` to; a simple name has no owner. */
    private fun selectedConstant(text: String, owner: ClsTypeElement, isClass: Boolean): Pair<String, String>? {
        val name = text.trim()
        if (name.isEmpty() || !name.all { it == '.' || Character.isJavaIdentifierPart(it) }) return null
        val qualifier = name.substringBeforeLast('.', "")
        if (qualifier.isEmpty()) return "" to name
        // javac takes a qualifier it does not find for a package, without an error.
        val scope = if (isClass) headerScope(owner, reportsMissing = false)
        else Scope(owner, null, false, baseClause = false, reportsMissing = false)
        val type = attribute(TypeParser(qualifier).parse(), scope)
        return (if (type is ClsErrorType) type.name else (type as? DeclaredType)?.asElement()?.toString() ?: qualifier) to
                name.substringAfterLast('.')
    }

    private fun splitArray(text: String): List<String> {
        val result = ArrayList<String>()
        var depth = 0
        var start = 0
        for ([index, c] in text.withIndex()) {
            when (c) {
                '(', '{', '<' -> depth++
                ')', '}', '>' -> depth--
                ',' -> if (depth == 0) {
                    result += text.substring(start, index)
                    start = index + 1
                }
            }
        }
        if (text.isNotBlank()) result += text.substring(start)
        return result.map { it.trim() }
    }

    /** The supertype [text] of [owner] as javac's `Types` sees it ([ClsTypeElement.typesSuperclass]). */
    fun attributedSupertype(text: String, owner: ClsTypeElement): TypeMirror =
        attribute(TypeParser(text).parse(), headerScope(owner, reportsMissing = false))

    /**
     * The errors javac reports for [classes] and their nested classes after the last round, of those KAPT3's `KaptJavaLog` does not
     * ignore: a simple name not found in the header of a top-level class (`cant.resolve`; elsewhere javac gives a location, which the
     * log ignores), an ambiguous name, a private class from outside, and a type variable of a class from a static context. The classes
     * resolve their declarations again ([ClsTypeElement.reset]), as javac attributes the stubs again in the last round. Each message starts
     * with the Kotlin position of the declaration, as `KaptJavaLog` maps a stub's position to it ([ClsPositions]).
     */
    fun javacErrors(classes: Collection<ClsTypeElement>): List<String> {
        val collected = ArrayList<String>()
        errors = collected
        try {
            // javac completes the headers of all classes, those nested in a class after it, then their members (`TypeEnter`).
            val all = ArrayList<ClsTypeElement>()
            var level = classes.toList()
            while (level.isNotEmpty()) {
                level.forEach { it.reset() }
                all += level
                level = level.flatMap { it.enclosedElements.filterIsInstance<ClsTypeElement>() }
            }
            val positions = all.associateWith { ClsPositions.read(ClsPositions.fileOf(env.options.stubsOutputDir, it.node.name)) }
            for (element in all) {
                position = positions[element]?.classPosition?.let(::format)
                element.annotationMirrors
                element.superclass
                element.interfaces
                element.typeParameters.forEach { it.bounds; it.annotationMirrors }
            }
            for (element in all) attributeMembers(element, positions[element])
        } finally {
            errors = null
            position = null
        }
        return collected
    }

    private fun attributeMembers(element: ClsTypeElement, positions: ClsPositions?) {
        val classPosition = positions?.classPosition?.let(::format)
        for (member in element.enclosedElements) {
            if (member is ClsTypeElement) continue
            val memberPosition = when (member) {
                is ClsVariableElement -> member.field?.let { positions?.fields[it.name] }
                is ClsExecutableElement -> positions?.methods[member.method.name + member.method.desc]
                else -> null
            }
            position = memberPosition?.let(::format) ?: classPosition
            member.annotationMirrors
            when (member) {
                is ExecutableElement -> {
                    member.typeParameters.forEach { it.bounds; it.annotationMirrors }
                    member.returnType
                    member.parameters.forEach { it.asType(); it.annotationMirrors }
                    member.thrownTypes
                }
                is VariableElement -> member.asType()
            }
        }
    }

    /** Collects the errors javac reports, while [javacErrors] runs. */
    private var errors: MutableList<String>? = null

    /** The Kotlin position of the declaration [javacErrors] attributes, as `path:line:column`. */
    private var position: String? = null

    private fun report(message: String) {
        errors?.add(position?.let { "$it: $message" } ?: message)
    }

    private val sourceTexts = HashMap<File, String?>()

    /** `path:line:column` of [position]; null for a declaration without one (a negative or `Int.MAX_VALUE` offset, as in KAPT3). */
    private fun format(position: KotlinPosition): String? {
        if (position.pos < 0 || position.pos == Int.MAX_VALUE) return null
        val file = if (position.isRelativePath) File(env.options.projectBaseDir, position.path) else File(position.path)
        val text = sourceTexts.getOrPut(file) { file.takeIf { it.isFile }?.readText() } ?: return file.path
        val before = text.substring(0, minOf(position.pos, text.length))
        val line = before.count { it == '\n' } + 1
        val column = before.length - (before.lastIndexOf('\n') + 1) + 1
        return "${file.path}:$line:$column"
    }

    /**
     * The error type javac gives [element], a class the stub of [from] names but cannot access (`Resolve.AccessError`); null if it can.
     * javac reports a private one; the log ignores the others.
     */
    fun inaccessibleType(element: ClsTypeElement, from: ClsTypeElement): ClsErrorType? {
        // javac resolves the stub's qualified name from the outermost class in: the first it cannot access is an error, and so is
        // all below.
        val chain = generateSequence(element) { it.enclosingClass }.toList().asReversed()
        val first = chain.indexOfFirst { !isAccessibleHere(it, from) }
        if (first < 0) return null
        reportInaccessible(chain[first])
        var type = attributeError(chain[first].simpleName.toString(), chain[first].enclosingElement)
        for (nested in chain.drop(first + 1)) type = attributeError(nested.simpleName.toString(), type.asElement() as ClsTypeElement)
        return type
    }

    private fun reportInaccessible(element: ClsTypeElement) {
        // javac's diagnostics name classes by their simple names where that is unambiguous (`RichDiagnosticFormatter`).
        if (Modifier.PRIVATE in element.modifiers) {
            report("${element.simpleName} has private access in ${element.enclosingElement.simpleName}")
        }
    }

    /**
     * Where a type is written: in [method]'s signature or a member of [owner], [isStatic] for a static one, or in [owner]'s header if
     * [baseClause]. [reportsMissing] where javac reports a simple name it does not find.
     */
    private class Scope(
        val owner: ClsTypeElement,
        val method: ClsExecutableElement?,
        val isStatic: Boolean,
        val baseClause: Boolean,
        val reportsMissing: Boolean,
    )

    /** The header of [owner]: its supertypes and its own annotations (`TypeEnter.baseEnv`); javac reports there for a top-level class. */
    private fun headerScope(owner: ClsTypeElement, reportsMissing: Boolean): Scope =
        Scope(owner, null, isStatic = false, baseClause = true, reportsMissing = reportsMissing && owner.enclosingClass == null)

    /** javac's resolution errors: one class from two places, or one [from] cannot access. */
    /** Two classes of one name from two on-demand imports or two supertypes. */
    private class Ambiguous(val first: ClsTypeElement, val second: ClsTypeElement)
    private class Inaccessible(val element: ClsTypeElement)

    /** A qualifier that names no class: javac takes it for a package. */
    private class Package(val name: String)

    private fun attribute(tree: TypeTree, scope: Scope): TypeMirror = attributeTree(tree, scope).also { tree.attributed = it }

    private fun attributeTree(tree: TypeTree, scope: Scope): TypeMirror = when (tree) {
        is PrimitiveTree -> tree.type
        is ArrayTree -> ClsArrayType(attribute(tree.component, scope)).annotated(typeAnnotations(tree.annotations, scope.owner))
        is WildcardTree -> {
            val bound = tree.bound?.let { attribute(it, scope) }
            if (tree.isExtends) ClsWildcardType(bound, null) else ClsWildcardType(null, bound)
        }
        is AnnotatedTree -> (attribute(tree.underlying, scope) as ClsTypeMirror).annotated(typeAnnotations(tree.annotations, scope.owner))
        is ClassTree -> attributeClass(tree, scope)
    }

    /** `Attr.visitIdent`, `visitSelect` and `visitTypeApply` over the names of [tree], keeping each node's type for [Synthesizer]. */
    private fun attributeClass(tree: ClassTree, scope: Scope): TypeMirror {
        var site: Any? = null
        for ([index, name] in tree.names.withIndex()) {
            val isLast = index == tree.names.lastIndex
            var bare: Any = when (site) {
                null -> findType(name, scope) ?: if (isLast) missing(name, scope) else Package(name)
                is Package -> packageClass(site.name, name, scope.owner)?.let { env.rawType(it) }
                    ?: if (isLast) attributeError(name, env.packageElement(site.name)) else Package("${site.name}.$name")
                is ClsDeclaredType -> when (val found = findMemberClass(site.element, name, scope.owner)) {
                    is ClsTypeElement -> selectedClass(found, site)
                    else -> {
                        reportLookupError(found, name)
                        attributeError(name, site.element)
                    }
                }
                is ClsErrorType -> attributeError(name, site.asElement() as ClsTypeElement)
                else -> attributeError(name, noSymbol)
            }
            val annotations = tree.annotations[index]
            if (annotations.isNotEmpty() && bare is ClsTypeMirror) bare = bare.annotated(typeAnnotations(annotations, scope.owner))
            tree.bare[index] = bare
            val arguments = tree.arguments[index]
            site = if (arguments == null) bare else applyArguments(bare, arguments.map { attribute(it, scope) })
            tree.applied[index] = site
        }
        return site as TypeMirror
    }

    /** The type annotations [texts], as written in a type of a declaration of [owner] ([ClsTypeAnnotations]). */
    private fun typeAnnotations(texts: List<String>, owner: ClsTypeElement): List<ClsAnnotationMirror> =
        if (texts.isEmpty()) emptyList() else texts.mapNotNull { ClsTypeAnnotations.parse(env, it, owner) }

    /** The error type of the simple name [name] that [findType] does not find, as javac reports it ([lookupError]). */
    private fun missing(name: String, scope: Scope): ClsErrorType {
        val error = lookupError
        if (error != null) reportLookupError(error, name) else if (scope.reportsMissing) report("cannot find symbol\n  symbol: class $name")
        return attributeError(name, noSymbol)
    }

    private fun reportLookupError(error: Any?, name: String) {
        when (error) {
            is Ambiguous -> report(
                "reference to $name is ambiguous\n  both class ${error.first} in ${error.first.enclosingElement} and " +
                        "class ${error.second} in ${error.second.enclosingElement} match"
            )
            is Inaccessible -> reportInaccessible(error.element)
        }
    }

    private fun selectedClass(element: ClsTypeElement, site: ClsDeclaredType): ClsDeclaredType =
        if (element.isInner && site.typeArguments.isNotEmpty()) ClsDeclaredType(element, emptyList(), site) else env.rawType(element)

    private fun applyArguments(bare: Any, arguments: List<TypeMirror>): TypeMirror {
        val applied = when (bare) {
            is ClsDeclaredType -> ClsDeclaredType(bare.element, arguments, bare.enclosingType)
            is ClsErrorType -> ClsErrorType(bare.name, bare.asElement() as ClsTypeElement, arguments, null)
            else -> null
        }
        return when {
            bare is ClsDeclaredType && bare.element.typeParameters.size == arguments.size -> applied!!.annotated(bare.typeAnnotations)
            bare is ClsErrorType && keepsErrorTypeArguments -> applied!!.annotated(bare.typeAnnotations)
            else -> errorTypeOfAny(applied)
        }
    }

    /**
     * `Resolve.findType`: type variables and member classes from the innermost scope out, then the imports, the file, the package. A
     * type variable of a class seen from a static context is javac's `StaticError`, an error type.
     */
    private fun findType(name: String, scope: Scope): TypeMirror? {
        lookupError = null
        scope.method?.typeParameters?.firstOrNull { it.simpleName.contentEquals(name) }?.let { return it.asType() }
        var staticOnly = scope.isStatic
        var level: ClsTypeElement? = scope.owner
        if (scope.baseClause) {
            // The supertypes see the class's type parameters, not its members.
            typeVariable(scope.owner, name)?.let { return it }
            if (Modifier.STATIC in scope.owner.modifiers) staticOnly = true
            level = scope.owner.enclosingClass
        }
        while (level != null) {
            val variable = typeVariable(level, name)
            val member = immediateMemberClass(level, name)
            if (variable != null && (member == null || scope.baseClause)) {
                if (!staticOnly) return variable
                report("non-static type variable $name cannot be referenced from a static context")
                return attributeError(name, noSymbol)
            }
            // An ambiguous or inaccessible member class is javac's resolution error: the lookup goes on.
            val found = member ?: inheritedMemberClass(level, name, scope.owner)
            if (found is ClsTypeElement) {
                val isGenericInner =
                    found.isInner && level.typeParameters.isNotEmpty() && found.enclosingClass?.typeParameters?.isNotEmpty() == true
                if (!staticOnly || !isGenericInner) return env.rawType(found)
                report("non-static class $name cannot be referenced from a static context")
                return attributeError(name, noSymbol)
            }
            if (found != null && lookupError !is Ambiguous) lookupError = found
            if (Modifier.STATIC in level.modifiers) staticOnly = true
            level = level.enclosingClass
        }

        val topLevel = outermost(scope.owner)
        val imports = scope.owner.origin?.imports.orEmpty()
        for (import in imports) {
            if (import.endsWith(".*") || import.substringAfterLast('.') != name) continue
            // A single-type import of a class javac does not find or cannot access imports nothing (`TypeEnter.importNamed`).
            env.typeElementByCanonicalName(import)?.takeIf { isAccessible(it, scope.owner) }?.let { return env.rawType(it) }
        }
        if (topLevel.simpleName.contentEquals(name)) return env.rawType(topLevel)
        packageClass(topLevel.packageName, name, scope.owner)?.let { return env.rawType(it) }
        // Two classes of one name from the on-demand imports are ambiguous: javac's `AmbiguityError`, an error type.
        val onDemand = (imports + "java.lang.*").mapNotNullTo(LinkedHashSet()) { import ->
            val qualifier = import.takeIf { it.endsWith(".*") }?.removeSuffix(".*") ?: return@mapNotNullTo null
            packageClass(qualifier, name, scope.owner)
                ?: env.typeElementByCanonicalName(qualifier)?.let { immediateMemberClass(it, name) }
                    ?.takeIf { isAccessible(it, scope.owner) }
        }
        if (onDemand.size > 1) lookupError = Ambiguous(onDemand.first(), onDemand.elementAt(1))
        return onDemand.singleOrNull()?.let { env.rawType(it) }
    }

    /** Why the last [findType] found nothing: [Ambiguous], [Inaccessible], or null for no class of that name. */
    private var lookupError: Any? = null

    private fun typeVariable(element: ClsTypeElement, name: String): TypeMirror? =
        element.typeParameters.firstOrNull { it.name == name }?.asType()

    /** A top-level class of a package that [from] can access (`Resolve.loadClass`). */
    private fun packageClass(packageName: String, name: String, from: ClsTypeElement): ClsTypeElement? {
        val prefix = if (packageName.isEmpty()) "" else packageName.replace('.', '/') + "/"
        return env.typeElement(prefix + name)?.takeIf { it.innerEntry == null && isAccessible(it, from) }
    }

    /** The member class [name] declared in [element] (`Resolve.findImmediateMemberType`). */
    private fun immediateMemberClass(element: ClsTypeElement, name: String): ClsTypeElement? {
        val node = element.node
        val entry = node.innerClasses.firstOrNull {
            it.outerName == node.name && it.innerName == name && it.access and Opcodes.ACC_SYNTHETIC == 0
        }
        return entry?.let { env.typeElement(it.name) }
    }

    /**
     * `Resolve.findMemberType` of [name] in [element], as [from] sees it: the class, [Ambiguous] or [Inaccessible] (javac's resolution
     * errors), or null.
     */
    private fun findMemberClass(element: ClsTypeElement, name: String, from: ClsTypeElement): Any? {
        immediateMemberClass(element, name)?.let { return if (isAccessible(it, from)) it else Inaccessible(it) }
        return inheritedMemberClass(element, name, from)
    }

    /**
     * `Resolve.findInheritedMemberType`: [name] in the superclass, then in the interfaces; one class from two supertypes is [Ambiguous].
     * The classfile's supertypes: a corrected one that javac does not find has no members anyway.
     */
    private fun inheritedMemberClass(element: ClsTypeElement, name: String, from: ClsTypeElement): Any? {
        var best: Any? = null
        for (superName in listOfNotNull(element.node.superName) + element.node.interfaces) {
            val supertype = env.typeElement(superName) ?: continue
            val found = findMemberClass(supertype, name, from)
            best = when {
                best is ClsTypeElement && found is ClsTypeElement && found !== best -> return Ambiguous(best, found)
                best is ClsTypeElement -> best
                found is ClsTypeElement || found is Ambiguous -> found
                else -> best ?: found
            }
        }
        return best
    }

    /** `Resolve.isAccessible` of a class from the stub of [from]. */
    private fun isAccessible(element: ClsTypeElement, from: ClsTypeElement): Boolean =
        isAccessibleHere(element, from) && element.enclosingClass.let { it == null || isAccessible(it, from) }

    /** Whether [from] can access [element] by its own modifiers, its enclosing classes aside. */
    private fun isAccessibleHere(element: ClsTypeElement, from: ClsTypeElement): Boolean {
        val modifiers = element.modifiers
        return when {
            Modifier.PRIVATE in modifiers -> outermost(element) === outermost(from)
            Modifier.PUBLIC in modifiers || Modifier.PROTECTED in modifiers -> true
            else -> element.packageName == from.packageName
        }
    }

    private fun outermost(element: ClsTypeElement): ClsTypeElement = generateSequence(element) { it.enclosingClass }.last()

    /** `Resolve.ResolveError.access`: the error type of a name not found in [owner]; its class is new each time, as javac's. */
    private fun attributeError(name: String, owner: Element): ClsErrorType =
        errorClass(name, owner, ATTR_ERROR_FLAGS, emptyList(), isAttributed = true).asType() as ClsErrorType

    /**
     * javac's class symbol of an error type: `formFullName` and `formFlatName` of [name] in [owner]. [isAttributed] for one `Attr` makes,
     * of javac's kind `ERR`, whose members' flat names are their simple names; a synthesized one is a `TYP`, whose members' take a '$'.
     */
    private fun errorClass(
        name: String, owner: Element, access: Int, typeParameterNames: List<String>, isAttributed: Boolean,
    ): ClsTypeElement {
        val [qualifiedPrefix, flatPrefix] = when (owner) {
            is ClsTypeElement -> owner.qualifiedName.toString() to if (owner.error?.isAttributed == true) "" else owner.node.name + "$"
            is ClsPackageElement -> owner.name to if (owner.name.isEmpty()) "" else owner.name.replace('.', '/') + "/"
            else -> "" to ""
        }
        val node = ClassNode().apply {
            this.access = access
            this.name = flatPrefix + name
        }
        val qualified = if (qualifiedPrefix.isEmpty()) name else "$qualifiedPrefix.$name"
        val error = ClsErrorClass(name, qualified, owner, typeParameterNames, isAttributed)
        return ClsTypeElement(env, node, isSource = false, origin = null, bytes = null, error)
    }

    /**
     * javac's `TypeEnter.Synthesizer`, the model type of a supertype javac does not find: a class in the unnamed package for each name not
     * found, an interface where one is expected, with type parameters `T` or `T1`..`Tn` where it has type arguments.
     */
    private inner class Synthesizer(private var interfaceExpected: Boolean) {
        fun visit(tree: TypeTree): TypeMirror =
            if (tree is ClassTree) visitNode(tree, tree.names.lastIndex, applied = true, typeParameterCount = 0) as TypeMirror
            else errorTypeOfAny(tree.attributed)

        /** The node of [tree] for its names up to [index], with the type arguments there if [applied]. */
        private fun visitNode(tree: ClassTree, index: Int, applied: Boolean, typeParameterCount: Int): Any {
            val arguments = tree.arguments[index]
            if (applied && arguments != null) {
                val type = tree.applied[index]!!
                if (type !is ClsErrorType) return type
                val element = (visitNode(tree, index, applied = false, arguments.size) as? DeclaredType)?.asElement() as? ClsTypeElement
                    ?: return errorTypeOfAny(type)
                return ClsErrorType(element.qualifiedName.toString(), element, arguments.map { visit(it) }, null)
            }
            val type = tree.bare[index]!!
            if (type !is ClsErrorType) return type
            val name = tree.names[index]
            if (index == 0) return synthesizeClass(name, env.packageElement(""), typeParameterCount)
            val wasInterfaceExpected = interfaceExpected
            interfaceExpected = false
            val selected = try {
                visitNode(tree, index - 1, applied = true, typeParameterCount = 0)
            } finally {
                interfaceExpected = wasInterfaceExpected
            }
            val owner = when (selected) {
                is Package -> env.packageElement(selected.name)
                is DeclaredType -> selected.asElement()
                is ClsTypeVariable -> selected.asElement()
                else -> errorClassOfAny
            }
            return synthesizeClass(name, owner, typeParameterCount)
        }

        private fun synthesizeClass(name: String, owner: Element, typeParameterCount: Int): TypeMirror {
            val typeParameterNames = if (typeParameterCount == 1) listOf("T") else (1..typeParameterCount).map { "T$it" }
            val access = if (interfaceExpected) Opcodes.ACC_INTERFACE else 0
            return errorClass(name, owner, access, typeParameterNames, isAttributed = false).asType()
        }
    }

    companion object {
        /** The flags of javac's class of an error type: `PUBLIC | STATIC | ACYCLIC`. */
        private const val ATTR_ERROR_FLAGS = Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC

        /** javac 24 and later keep the type arguments of an error type (`Attr.visitTypeApply`); earlier ones make it `<any>`. */
        private val keepsErrorTypeArguments: Boolean = ClsEnv.JAVAC_VERSION >= 24

        /** javac 18 and later keep an annotation whose class is not found (`Annotate.annotateNow`); earlier ones drop it. */
        private val keepsErrorAnnotations: Boolean = ClsEnv.JAVAC_VERSION >= 18
    }
}

/**
 * What javac's class of an error type has instead of a classfile: its names, its owner and the type parameters javac gives it.
 * [isAttributed] for one `Attr` makes, not `TypeEnter.Synthesizer`.
 */
internal class ClsErrorClass(
    val simpleName: String,
    val qualifiedName: String,
    val owner: Element,
    val typeParameterNames: List<String>,
    val isAttributed: Boolean,
)

/** javac's `Symtab.noSymbol`, the owner of an error class of a simple name: an element of kind `OTHER` in [rootPackage]. */
internal class ClsNoSymbol(env: ClsEnv, private val rootPackage: ClsPackageElement) : ClsElement(env) {
    override val annotations: List<ClsAnnotationMirror> get() = emptyList()
    override val flags: Int get() = 0
    override fun asType(): TypeMirror = ClsNoType.NONE
    override fun getKind(): ElementKind = ElementKind.OTHER
    override fun getSimpleName(): Name = ClsName("")
    override fun getEnclosingElement(): Element = rootPackage
    override fun getEnclosedElements(): List<Element> = ClsList(emptyList())
    override fun <R, P> accept(v: ElementVisitor<R, P>, p: P): R = v.visitUnknown(this, p)
    override fun toString(): String = ""
}

/** A Java type as the stub writes it, with the type javac gives it; a [ClassTree] keeps the type of each of its nodes. */
private sealed class TypeTree {
    var attributed: TypeMirror? = null
}

private class PrimitiveTree(val type: TypeMirror) : TypeTree()
/** An array of [component]; [annotations] are the type annotations written before its `[]`. */
private class ArrayTree(val component: TypeTree, val annotations: List<String>) : TypeTree()
private class WildcardTree(val isExtends: Boolean, val bound: TypeTree?) : TypeTree()

/** [underlying] with the type annotations [annotations] (`@a.B(...)`, as written) before it. */
private class AnnotatedTree(val annotations: List<String>, val underlying: TypeTree) : TypeTree()

/**
 * `a.b.C<X>.@A D`: an identifier and its selects ([names]), each with its type annotations ([annotations]) and type arguments, if any.
 * [bare] holds the type of the node of the names up to an index, [applied] that of the same node with its type arguments.
 */
private class ClassTree(val names: List<String>, val annotations: List<List<String>>, val arguments: List<List<TypeTree>?>) : TypeTree() {
    val bare = arrayOfNulls<Any>(names.size)
    val applied = arrayOfNulls<Any>(names.size)
}

/** The Java type syntax the direct stub converter writes, type annotations as written. */
private class TypeParser(private val text: String) {
    private var pos = 0

    fun parse(): TypeTree {
        val result = type()
        skipSpaces()
        check(pos == text.length) { "Unexpected '${text.substring(pos)}' in type $text" }
        return result
    }

    private fun type(): TypeTree {
        val leading = annotations()
        var result: TypeTree = if (text.startsWith("?", pos)) {
            pos++
            skipSpaces()
            when {
                keyword("extends") -> WildcardTree(isExtends = true, type())
                keyword("super") -> WildcardTree(isExtends = false, type())
                else -> WildcardTree(isExtends = true, null)
            }
        } else {
            val name = identifier()
            PRIMITIVES[name]?.let { PrimitiveTree(it) } ?: classType(name)
        }
        if (leading.isNotEmpty()) result = AnnotatedTree(leading, result)
        // `X @A [] @B []`: @A is on the outer array, @B on its component.
        val dimensions = ArrayList<List<String>>()
        while (true) {
            val annotations = annotations()
            when {
                text.startsWith("[]", pos) -> pos += 2
                text.startsWith("...", pos) -> pos += 3
                else -> {
                    check(annotations.isEmpty()) { "Expected a dimension at $pos in type $text" }
                    return dimensions.asReversed().fold(result) { component, dimension -> ArrayTree(component, dimension) }
                }
            }
            dimensions += annotations
        }
    }

    private fun classType(first: String): TypeTree {
        val names = arrayListOf(first)
        val annotations = arrayListOf<List<String>>(emptyList())
        val arguments = arrayListOf(typeArguments())
        while (true) {
            skipSpaces()
            if (!text.startsWith(".", pos) || text.startsWith("...", pos)) break
            pos++
            annotations += annotations()
            names += identifier()
            arguments += typeArguments()
        }
        return ClassTree(names, annotations, arguments)
    }

    private fun typeArguments(): List<TypeTree>? {
        skipSpaces()
        if (!text.startsWith("<", pos)) return null
        pos++
        val result = ArrayList<TypeTree>()
        while (true) {
            result += type()
            skipSpaces()
            when (text.getOrNull(pos++)) {
                ',' -> continue
                '>' -> return result
                else -> error("Expected ',' or '>' at ${pos - 1} in type $text")
            }
        }
    }

    /** Type annotations: `@a.B`, `@B(...)`, as written. */
    private fun annotations(): List<String> {
        val found = ArrayList<String>()
        while (true) {
            skipSpaces()
            if (!text.startsWith("@", pos)) return found
            val start = pos
            pos++
            identifier()
            while (true) {
                skipSpaces()
                if (!text.startsWith(".", pos)) break
                pos++
                identifier()
            }
            skipSpaces()
            if (text.startsWith("(", pos)) skipParenthesized()
            found += text.substring(start, pos).trim()
        }
    }

    private fun skipParenthesized() {
        var depth = 0
        while (pos < text.length) {
            when (val c = text[pos++]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return
                '"', '\'' -> {
                    while (pos < text.length && text[pos] != c) {
                        if (text[pos] == '\\') pos++
                        pos++
                    }
                    pos++
                }
            }
        }
        error("Unbalanced parentheses in type $text")
    }

    private fun keyword(word: String): Boolean {
        if (!text.startsWith(word, pos)) return false
        val end = pos + word.length
        if (end < text.length && Character.isJavaIdentifierPart(text[end])) return false
        pos = end
        skipSpaces()
        return true
    }

    private fun identifier(): String {
        skipSpaces()
        val start = pos
        if (pos < text.length && Character.isJavaIdentifierStart(text[pos])) {
            pos++
            while (pos < text.length && Character.isJavaIdentifierPart(text[pos])) pos++
        }
        check(pos > start) { "Expected a name at $start in type $text" }
        return text.substring(start, pos)
    }

    private fun skipSpaces() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    companion object {
        private val PRIMITIVES: Map<String, TypeMirror> =
            TypeKind.values().filter { it.isPrimitive }.associate { it.name.lowercase() to ClsPrimitiveType.of(it) } +
                    ("void" to ClsNoType.VOID)
    }
}
