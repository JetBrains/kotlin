/*
 * Copyright 2010-2016 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.kapt.javac

import com.intellij.openapi.Disposable
import com.sun.tools.javac.code.TypeTag
import com.sun.tools.javac.tree.JCTree
import com.sun.tools.javac.tree.TreeMaker
import com.sun.tools.javac.util.Context
import com.sun.tools.javac.util.Name
import com.sun.tools.javac.util.Names
import org.jetbrains.kotlin.codegen.AsmUtil
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.utils.isInner
import org.jetbrains.kotlin.fir.resolve.providers.getRegularClassSymbolByClassId
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.kapt.KaptContextForStubGeneration
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.org.objectweb.asm.Opcodes
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.Type.*
import org.jetbrains.org.objectweb.asm.tree.ClassNode

class KaptTreeMaker(context: Context, kaptContext: KaptContextForStubGeneration) : TreeMaker(context), Disposable {
    data class ClassInfo(val name: String, val isInner: Boolean)

    data class ResolvedQualifiedName(
        val packageName: String,
        /** Classes from the outermost to the innermost class. Literal '$' characters in names are preserved. */
        val classInfo: List<ClassInfo>,
    ) {
        val qualifiedName: String =
            (if (packageName.isEmpty()) "" else "$packageName.") + classInfo.joinToString(".") { it.name }
    }

    private var kaptContext = DisposableReference(kaptContext)

    val nameTable: Name.Table = Names.instance(context).table

    private val resolvedQualifiedNameCache = HashMap<String, ResolvedQualifiedName>()

    @Suppress("FunctionName")
    fun Type(type: Type): JCTree.JCExpression {
        convertBuiltinType(type)?.let { return it }
        if (type.sort == ARRAY) {
            return TypeArray(Type(AsmUtil.correctElementType(type)))
        }
        return FqName(type.internalName)
    }

    @Suppress("FunctionName")
    fun FqName(internalOrFqName: String): JCTree.JCExpression {
        val path = getQualifiedNameForTypeRendering(internalOrFqName).split('.')
        assert(path.isNotEmpty())
        return FqName(path)
    }

    @Suppress("FunctionName")
    fun FqName(fqName: FqName): JCTree.JCExpression =
        FqName(getQualifiedNameForTypeRendering(fqName.asString()).split('.'))

    @Suppress("FunctionName")
    private fun FqName(path: List<String>): JCTree.JCExpression {
        if (path.size == 1) return SimpleName(path.single())

        var expr = Select(SimpleName(path[0]), name(path[1]))
        for (index in 2..path.lastIndex) {
            expr = Select(expr, name(path[index]))
        }
        return expr
    }

    fun getQualifiedName(type: Type) = getQualifiedName(type.internalName)

    private class TypeScope(val ownSimpleName: String?, val shadowingTypeNames: Set<String>)

    private val typeScopes = ArrayDeque<TypeScope>()

    fun <T> withTypeScope(ownSimpleName: String?, shadowingTypeNames: Set<String>, block: () -> T): T {
        typeScopes.addLast(TypeScope(ownSimpleName, shadowingTypeNames))
        try {
            return block()
        } finally {
            typeScopes.removeLast()
        }
    }

    private fun isSimpleNameDeclaredInScope(simpleName: String): Boolean =
        typeScopes.any { simpleName == it.ownSimpleName || simpleName in it.shadowingTypeNames }

    private fun isTopLevelSimpleNameBoundToOtherTypeInScope(simpleName: String): Boolean {
        for (index in typeScopes.indices.reversed()) {
            val scope = typeScopes[index]
            if (simpleName in scope.shadowingTypeNames) return true
            // The outermost scope is the scope of the stub's own top-level class, which is the type itself
            if (simpleName == scope.ownSimpleName) return index > 0
        }
        return false
    }

    class FileRenderingContext(
        internal val packageName: String,
        internal val ownClassSimpleName: String,
        private val singleTypeImportBySimpleName: Map<String, String>,
    ) {
        private val synthesizedImportBySimpleName = LinkedHashMap<String, String>()

        val synthesizedImports: Collection<String>
            get() = synthesizedImportBySimpleName.values

        internal fun importedFqName(simpleName: String): String? =
            singleTypeImportBySimpleName[simpleName] ?: synthesizedImportBySimpleName[simpleName]

        internal fun synthesizeImport(simpleName: String, fqName: String) {
            synthesizedImportBySimpleName[simpleName] = fqName
        }
    }

    private var fileRenderingContext: FileRenderingContext? = null

    fun <T> withFileRenderingContext(fileContext: FileRenderingContext, block: () -> T): T {
        val previousContext = fileRenderingContext
        fileRenderingContext = fileContext
        try {
            return block()
        } finally {
            fileRenderingContext = previousContext
        }
    }

    private val topLevelClassNameCache = HashMap<String, String?>()

    private fun findTopLevelClassName(canonicalName: String): String? {
        if (topLevelClassNameCache.containsKey(canonicalName)) {
            return topLevelClassNameCache[canonicalName]
        }

        val topLevelClassName = computeTopLevelClassName(canonicalName)
        topLevelClassNameCache[canonicalName] = topLevelClassName
        return topLevelClassName
    }

    private fun computeTopLevelClassName(canonicalName: String): String? {
        val firSession = kaptContext.get().firSession ?: return null

        // The longest candidate is checked first, as a prefix of a package name can be a class name as well
        var candidate = canonicalName
        while (true) {
            if (isRegularTopLevelClassName(candidate, firSession)) return candidate
            val lastDotIndex = candidate.lastIndexOf('.')
            if (lastDotIndex < 0) return null
            candidate = candidate.substring(0, lastDotIndex)
        }
    }

    private fun isRegularTopLevelClassName(canonicalName: String, firSession: FirSession): Boolean {
        // compiledClassByName is keyed by internal names, which match the canonical names up to the separators for the top-level
        // classes without '$' in their names. FIR looks up the other names.
        return '$' !in canonicalName && canonicalName.replace('.', '/') in kaptContext.get().compiledClassByName ||
                firSession.getRegularClassSymbolByClassId(ClassId.topLevel(org.jetbrains.kotlin.name.FqName(canonicalName))) != null
    }

    private fun findPackageName(internalOrFqName: String, canonicalName: String): String? =
        if ('/' in internalOrFqName) {
            internalOrFqName.substringBeforeLast('/').replace('/', '.')
        } else {
            findTopLevelClassName(canonicalName)?.substringBeforeLast('.', "")
        }

    /**
     * Returns the name a type is rendered with in a stub: its canonical name, unless the first segment of the canonical name
     * is shadowed in the enclosing scopes by:
     * - an enclosing class;
     * - a nested class of an enclosing class;
     * - a member class an enclosing class inherits from a supertype compiled in this run;
     * - a type parameter of an enclosing class or method.
     *
     * A shadowed type is rendered by its name relative to its package, with an import synthesized for a type of another
     * package. The canonical name is kept when the relative name resolves to another type.
     */
    fun getQualifiedNameForTypeRendering(internalOrFqName: String): String {
        val canonicalName = getQualifiedName(internalOrFqName)
        if (typeScopes.isEmpty() || !isSimpleNameDeclaredInScope(canonicalName.substringBefore('.'))) return canonicalName

        val fileContext = fileRenderingContext ?: return canonicalName
        val typePackageName = findPackageName(internalOrFqName, canonicalName) ?: return canonicalName
        val relativeName = if (typePackageName.isEmpty()) canonicalName else canonicalName.removePrefix("$typePackageName.")
        val simpleName = relativeName.substringBefore('.')
        val topLevelClassName = if (typePackageName.isEmpty()) simpleName else "$typePackageName.$simpleName"

        if (typePackageName == fileContext.packageName) {
            // javac resolves the top-level classes of the stub's own package by their simple names, unless an enclosing scope
            // or a single-type import binds the simple name to another type. Only the first segment of a multi-segment name can
            // be bound to a wrong type: the later segments name nested types.
            val importedFqName = fileContext.importedFqName(simpleName)
            val isBoundToOtherType = isTopLevelSimpleNameBoundToOtherTypeInScope(simpleName) ||
                    importedFqName != null && importedFqName != topLevelClassName
            return if (isBoundToOtherType) canonicalName else relativeName
        }

        // A type of the unnamed package cannot be imported, and an import cannot bind a simple name that an enclosing scope,
        // including the scope of the stub's own class, binds
        if (typePackageName.isEmpty() || simpleName == fileContext.ownClassSimpleName || isSimpleNameDeclaredInScope(simpleName)) {
            return canonicalName
        }

        when (fileContext.importedFqName(simpleName)) {
            topLevelClassName -> return relativeName
            null -> if (isSamePackageClassName(simpleName, fileContext)) return canonicalName
            else -> return canonicalName // another type is imported with the simple name
        }

        fileContext.synthesizeImport(simpleName, topLevelClassName)
        return relativeName
    }

    private fun isSamePackageClassName(simpleName: String, fileContext: FileRenderingContext): Boolean {
        val firSession = kaptContext.get().firSession ?: return true
        val packageName = fileContext.packageName
        return isRegularTopLevelClassName(if (packageName.isEmpty()) simpleName else "$packageName.$simpleName", firSession)
    }

    fun convertAsmTypeToJavaText(type: Type): String = when (type.sort) {
        VOID -> "void"
        BOOLEAN -> "boolean"
        CHAR -> "char"
        BYTE -> "byte"
        SHORT -> "short"
        INT -> "int"
        FLOAT -> "float"
        LONG -> "long"
        DOUBLE -> "double"
        ARRAY -> convertAsmTypeToJavaText(type.elementType) + "[]".repeat(type.dimensions)
        OBJECT -> getQualifiedNameForTypeRendering(type.internalName)
        else -> kaptContext.get().textGenerationError("Unsupported ASM type: $type")
    }

    fun getSimpleName(clazz: ClassNode) = getQualifiedName(clazz.name).substringAfterLast('.')

    fun getQualifiedName(internalName: String): String = resolveQualifiedName(internalName).qualifiedName

    /**
     * Resolves a JVM internal name and identifies which '$' characters separate nested classes.
     * [ResolvedQualifiedName.classInfo] retains '$' characters that are part of a class name.
     */
    fun resolveQualifiedName(internalName: String): ResolvedQualifiedName =
        resolvedQualifiedNameCache.getOrPut(internalName) { computeQualifiedName(internalName) }

    private fun computeQualifiedName(internalName: String): ResolvedQualifiedName {
        val packageName = internalName.substringBeforeLast('/', missingDelimiterValue = "").replace('/', '.')
        fun topLevelName() = ResolvedQualifiedName(
            packageName,
            listOf(ClassInfo(internalName.substringAfterLast('/'), isInner = false)),
        )
        // No nested-class separators to resolve.
        if ('$' !in internalName) return topLevelName()

        val kaptContext = this.kaptContext.get()

        // Maybe it's in our sources?
        val classFromSources = kaptContext.compiledClassByName[internalName]
        if (classFromSources != null) {
            // Get inner class node pointing to the outer class
            val innerClassNode = classFromSources.innerClasses.firstOrNull { it.name == classFromSources.name }
            return innerClassNode?.let {
                val outerName = resolveQualifiedName(it.outerName)
                ResolvedQualifiedName(
                    outerName.packageName,
                    outerName.classInfo + ClassInfo(it.innerName, isInner = it.access and Opcodes.ACC_STATIC == 0),
                )
            } ?: topLevelName()
        }

        // Search in the classpath
        val firSession = kaptContext.firSession!!
        val nameWithDots = internalName.replace('/', '.')
        val topLevelClassId = ClassId.topLevel(org.jetbrains.kotlin.name.FqName(nameWithDots))
        if (firSession.getRegularClassSymbolByClassId(topLevelClassId) != null) {
            return topLevelName()
        }

        nameWithDots.iterateDollars { outerName, innerName ->
            if (innerName.isEmpty()) return@iterateDollars // We already checked an exact match

            val classId = ClassId.topLevel(org.jetbrains.kotlin.name.FqName(outerName))
            val outerClass = firSession.getRegularClassSymbolByClassId(classId) ?: return@iterateDollars
            with(firSession) {
                val nestedClasses = tryToFindNestedClass(outerClass, innerName) ?: return@iterateDollars
                return ResolvedQualifiedName(
                    outerClass.classId.packageFqName.asString(),
                    (listOf(outerClass) + nestedClasses).map { ClassInfo(it.classId.shortClassName.asString(), it.isInner) },
                )
            }
        }

        // If FIR lookups fail, preserve existing dot-separated components and leave '$' characters literal.
        return ResolvedQualifiedName(
            packageName,
            internalName.substringAfterLast('/').split('.').map { ClassInfo(it, isInner = false) },
        )
    }

    context(session: FirSession)
    private fun tryToFindNestedClass(outerClass: FirRegularClassSymbol, innerClassName: String): List<FirRegularClassSymbol>? {
        outerClass.findInnerClassByName(innerClassName)?.let { return listOf(it) }

        innerClassName.iterateDollars { name1, name2 ->
            if (name2.isEmpty()) return outerClass.findInnerClassByName(name1)?.let { listOf(it) }

            val nestedClass = outerClass.findInnerClassByName(name1)
            if (nestedClass != null) {
                tryToFindNestedClass(nestedClass, name2)?.let { return listOf(nestedClass) + it }
            }
        }

        return null
    }

    context(session: FirSession)
    private fun FirRegularClassSymbol.findInnerClassByName(name: String): FirRegularClassSymbol? =
        session.getRegularClassSymbolByClassId(classId.createNestedClassId(org.jetbrains.kotlin.name.Name.identifier(name)))

    private inline fun String.iterateDollars(variantHandler: (outerName: String, innerName: String) -> Unit) {
        var dollarIndex = this.indexOf('$', startIndex = 1)

        while (dollarIndex > 0) {
            val previousSymbol = this[dollarIndex - 1]
            val nextSymbol = this.getOrNull(dollarIndex + 1)

            if (previousSymbol != '.' && nextSymbol != '.') {
                val outerName = this.take(dollarIndex)
                val innerName = this.drop(dollarIndex + 1)

                if (outerName.isNotEmpty() && innerName.isNotEmpty()) {
                    variantHandler(outerName, innerName)
                }
            }

            dollarIndex = this.indexOf('$', startIndex = dollarIndex + 1)
        }
    }

    private fun convertBuiltinType(type: Type): JCTree.JCExpression? {
        val typeTag = when (type) {
            BYTE_TYPE -> TypeTag.BYTE
            BOOLEAN_TYPE -> TypeTag.BOOLEAN
            CHAR_TYPE -> TypeTag.CHAR
            SHORT_TYPE -> TypeTag.SHORT
            INT_TYPE -> TypeTag.INT
            LONG_TYPE -> TypeTag.LONG
            FLOAT_TYPE -> TypeTag.FLOAT
            DOUBLE_TYPE -> TypeTag.DOUBLE
            VOID_TYPE -> TypeTag.VOID
            else -> null
        } ?: return null
        return TypeIdent(typeTag)
    }

    @Suppress("FunctionName")
    fun SimpleName(name: String): JCTree.JCExpression = Ident(name(name))

    fun name(name: String): Name = nameTable.fromString(name)

    override fun dispose() {
        resolvedQualifiedNameCache.clear()
        topLevelClassNameCache.clear()
        kaptContext.dispose()
    }

    companion object {
        internal fun preRegister(context: Context, kaptContext: KaptContextForStubGeneration) {
            context.put(treeMakerKey) { KaptTreeMaker(it, kaptContext) }
        }
    }
}

private class DisposableReference<T : Any>(obj: T) : Disposable {
    private var obj: T? = obj
    fun get() = obj!!

    override fun dispose() {
        obj = null
    }
}
