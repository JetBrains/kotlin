/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// ExplicitTypes.kt: writes explicit types into Kotlin sources.
//
// args: <edits.tsv>   rows: file \t container (Outer$Inner, or "" for top level) \t kind (property|function)
//                     \t name \t value-parameter count (functions; -1 = any) \t type (Kotlin source text)
// For each row, the declaration with that name and kind, directly in that container, without a
// written type and with an initializer / expression body, gets ": <type>" after its name
// (properties) or its parameter list (functions). Prints one status line per row:
// OK|NOT_FOUND|AMBIGUOUS|HAS_TYPE|NO_BODY \t row. Line structure never changes.
import com.intellij.openapi.util.Disposer
import java.io.File
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.*

fun declarationsOf(file: KtFile, container: String): List<KtDeclaration>? {
    if (container.isEmpty()) return file.declarations
    var decls: List<KtDeclaration> = file.declarations
    for (part in container.split('$')) {
        val next = decls.filterIsInstance<KtClassOrObject>().firstOrNull {
            it.name == part || (part == "Companion" && it is KtObjectDeclaration && it.isCompanion() && it.name == null)
        } ?: decls.filterIsInstance<KtObjectDeclaration>().firstOrNull { it.isCompanion() && it.name == part }
        ?: return null
        decls = next.declarations
    }
    return decls
}

fun main(args: Array<String>) {
    val config = CompilerConfiguration().apply {
        put(CommonConfigurationKeys.MODULE_NAME, "explicit-types")
        extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
    }
    val env = KotlinCoreEnvironment.createForProduction(Disposer.newDisposable(), config, EnvironmentConfigFiles.JVM_CONFIG_FILES)
    val factory = KtPsiFactory(env.project, markGenerated = false)
    val rows = File(args[0]).readLines().filter { it.isNotBlank() }.map { it.split('\t') }
    for ((path, fileRows) in rows.groupBy { it[0] }) {
        val f = File(path)
        val text = f.readText()
        val kt = factory.createFile(f.name, text)
        val inserts = sortedMapOf<Int, String>()
        for (r in fileRows) {
            val container = r[1]; val kind = r[2]; val name = r[3]; val params = r[4]; val type = r[5]
            val decls = declarationsOf(kt, container)
            val status: String
            if (decls == null) status = "NOT_FOUND" else {
                val cands: List<KtDeclaration> = when (kind) {
                    "property" -> decls.filterIsInstance<KtProperty>().filter { it.name == name }
                    else -> decls.filterIsInstance<KtNamedFunction>().filter {
                        it.name == name && (params.toInt() < 0 || it.valueParameters.size == params.toInt())
                    }
                }
                val open = cands.filter {
                    when (it) {
                        is KtProperty -> it.typeReference == null && (it.initializer != null || it.delegate != null || it.getter?.hasBody() == true)
                        is KtNamedFunction -> it.typeReference == null && it.bodyExpression != null && !it.hasBlockBody()
                        else -> false
                    }
                }
                status = when {
                    cands.isEmpty() -> "NOT_FOUND"
                    open.isEmpty() -> if (cands.all { (it as? KtCallableDeclaration)?.typeReference != null }) "HAS_TYPE" else "NO_BODY"
                    open.size > 1 -> "AMBIGUOUS"
                    else -> {
                        val d = open.single()
                        val at = when (d) {
                            is KtProperty -> d.nameIdentifier!!.textRange.endOffset
                            is KtNamedFunction -> d.valueParameterList!!.textRange.endOffset
                            else -> error("unreachable")
                        }
                        inserts[at] = ": $type"
                        "OK"
                    }
                }
            }
            println(status + "\t" + r.joinToString("\t"))
        }
        if (inserts.isNotEmpty()) {
            val sb = StringBuilder(text)
            for ((at, s) in inserts.entries.reversed()) sb.insert(at, s)
            f.writeText(sb.toString())
        }
    }
}
