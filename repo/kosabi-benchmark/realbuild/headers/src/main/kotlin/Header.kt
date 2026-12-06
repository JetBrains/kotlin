/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// Header.kt: writes a declarations-only copy of Kotlin sources, for stand-in sources of flat
// Kosabi ABIs (consumers resolve and inline them; their classes are never emitted).
//
// args: <src-root> <out-root> <src-file>...   (each written to <out-root>/<path relative to src-root>)
// Kept: package, imports, every declaration and its signature, annotations, supertypes, type
// parameters, constructors (bodies emptied), enum entries, const initializers, inline function
// bodies and their default values, annotation-class defaults, and the initializers or expression
// bodies that carry an otherwise implicit type. Emptied: non-inline function, constructor and
// accessor bodies, default values of non-inline functions, initializers and delegates of explicitly
// typed properties, init blocks. Line numbers are preserved (replaced text keeps its line breaks).
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.TextRange
import java.io.File
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.containingClassOrObject

class Edits(val text: String) {
    private val edits = ArrayList<Triple<Int, Int, String>>()
    // Keeps the replaced text's line breaks: inline bodies of stand-ins are inlined (into kept bodies
    // too), so their line numbers end up in SMAPs and line tables.
    fun replace(r: TextRange, s: String) {
        val nl = text.subSequence(r.startOffset, r.endOffset).count { it == '\n' } - s.count { it == '\n' }
        edits.add(Triple(r.startOffset, r.endOffset, if (nl > 0) s + "\n".repeat(nl) else s))
    }
    fun delete(r: TextRange) = replace(r, "")
    fun apply(): String {
        val sorted = edits.sortedWith(compareBy({ it.first }, { -it.second }))
        val kept = ArrayList<Triple<Int, Int, String>>()
        var end = -1
        for (e in sorted) if (e.first >= end) { kept.add(e); end = e.second }
        val sb = StringBuilder(text)
        for (e in kept.asReversed()) sb.replace(e.first, e.second, e.third)
        return sb.toString()
    }
}

fun isInline(f: KtNamedFunction) = f.hasModifier(KtTokens.INLINE_KEYWORD)

fun inAnnotationClass(p: KtParameter): Boolean =
    (p.ownerFunction as? KtPrimaryConstructor)?.containingClassOrObject?.let { it is KtClass && it.isAnnotation() } == true

fun strip(file: KtFile): String {
    val ed = Edits(file.text)
    fun defaults(ps: List<KtParameter>) = ps.forEach { p ->
        if (!inAnnotationClass(p)) p.defaultValue?.let { ed.replace(it.textRange, "TODO()") }
    }
    file.accept(object : KtTreeVisitorVoid() {
        override fun visitDeclaration(d: KtDeclaration) {
            when (d) {
                is KtAnonymousInitializer -> ed.delete(d.textRange)
                is KtNamedFunction -> {
                    if (d.isLocal) return
                    if (!isInline(d)) {
                        val body = d.bodyExpression
                        if (body != null) {
                            if (d.hasBlockBody()) ed.replace(body.textRange, if (d.typeReference == null) "{}" else "{ TODO() }")
                            else if (d.typeReference != null) ed.replace(body.textRange, "TODO()")
                        }
                        defaults(d.valueParameters)
                    }
                }
                is KtSecondaryConstructor -> {
                    d.bodyExpression?.let { ed.replace(it.textRange, "{}") }
                    defaults(d.valueParameters)
                }
                is KtPrimaryConstructor -> defaults(d.valueParameters)
                is KtProperty -> {
                    if (d.isLocal) return
                    val type = d.typeReference ?: return // implicit type: the initializer carries it
                    if (d.hasModifier(KtTokens.CONST_KEYWORD) || d.hasModifier(KtTokens.INLINE_KEYWORD)) return
                    if (d.accessors.any { it.hasModifier(KtTokens.INLINE_KEYWORD) }) return
                    val init = d.initializer
                    val dlg = d.delegate
                    when {
                        init != null -> ed.replace(init.textRange, "TODO()")
                        dlg != null -> ed.replace(dlg.textRange, "= TODO()")
                        else -> {
                            val needsInit = d.receiverTypeReference == null && d.getter == null &&
                                !d.hasModifier(KtTokens.ABSTRACT_KEYWORD) && !d.hasModifier(KtTokens.LATEINIT_KEYWORD) &&
                                !d.hasModifier(KtTokens.EXPECT_KEYWORD) && !d.hasModifier(KtTokens.EXTERNAL_KEYWORD) &&
                                d.containingClassOrObject.let { it != null && !(it is KtClass && it.isInterface()) }
                            if (needsInit) ed.replace(TextRange(type.textRange.endOffset, type.textRange.endOffset), " = TODO()")
                        }
                    }
                    for (a in d.accessors) a.bodyExpression?.let { b -> ed.replace(b.textRange, if (a.hasBlockBody()) "{ TODO() }" else "TODO()") }
                }
                else -> super.visitDeclaration(d)
            }
        }
    })
    return ed.apply()
}

fun main(args: Array<String>) {
    val config = CompilerConfiguration().apply {
        put(CommonConfigurationKeys.MODULE_NAME, "header")
        extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
    }
    val env = KotlinCoreEnvironment.createForProduction(Disposer.newDisposable(), config, EnvironmentConfigFiles.JVM_CONFIG_FILES)
    val factory = KtPsiFactory(env.project, markGenerated = false)
    val srcRoot = File(args[0]).canonicalFile
    val out = File(args[1])
    for (path in args.drop(2)) {
        val f = File(path).canonicalFile
        val kt = factory.createFile(f.name, f.readText())
        val dest = File(out, f.relativeTo(srcRoot).path)
        dest.parentFile.mkdirs()
        dest.writeText(strip(kt))
    }
}
