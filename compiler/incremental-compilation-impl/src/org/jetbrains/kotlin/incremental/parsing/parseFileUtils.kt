/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.incremental.parsing

import com.intellij.lang.LighterASTNode
import com.intellij.openapi.util.Disposer
import com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.cli.common.disposeRootInWriteAction
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreApplicationEnvironment
import org.jetbrains.kotlin.cli.jvm.compiler.setupIdeaStandaloneExecution
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.parsing.KotlinLightParser
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.readSourceFileWithMapping
import org.jetbrains.kotlin.syntax.KotlinSyntaxNodeTypeIds
import org.jetbrains.kotlin.syntax.KotlinSyntaxTokenIds
import org.jetbrains.kotlin.syntax.SyntaxId
import org.jetbrains.kotlin.syntax.syntaxId
import org.jetbrains.kotlin.util.getChildren
import java.io.File

fun classesFqNames(files: Set<File>): Set<String> {
    val existingKotlinFiles = files.filter { it.name.endsWith(".kt", ignoreCase = true) && it.isFile }
    if (existingKotlinFiles.isEmpty()) return emptySet()

    val disposable = Disposer.newDisposable("Disposable for org.jetbrains.kotlin.incremental.parsing.classesFqNames")

    return try {
        // The light tree parser needs an application, but no project
        setupIdeaStandaloneExecution()
        @OptIn(CoreEnvironmentDeprecation::class)
        KotlinCoreApplicationEnvironment.getOrCreateApplicationEnvironment(disposable)

        existingKotlinFiles.flatMapTo(HashSet(), ::classesFqNames)
    } finally {
        disposeRootInWriteAction(disposable)
    }
}

private fun classesFqNames(kotlinFile: File): Set<String> {
    val [text, _] = kotlinFile.reader().use { it.readSourceFileWithMapping() }
    val tree = KotlinLightParser.buildLightTree(text.removePrefix("\uFEFF"), isScript = false, errorListener = null)
    return ClassNamesCollector(tree).collect()
}

private class ClassNamesCollector(private val tree: FlyweightCapableTreeStructure<LighterASTNode>) {
    private val result = HashSet<String>()

    fun collect(): Set<String> {
        val declarations = tree.root.children()
        val packageDirective = declarations.find { it.id == KotlinSyntaxNodeTypeIds.PACKAGE_DIRECTIVE }
        collectClasses(declarations, packageDirective?.packageFqName() ?: FqName.ROOT)
        return result
    }

    private fun collectClasses(declarations: List<LighterASTNode>, containerFqName: FqName) {
        for (declaration in declarations) {
            val id = declaration.id
            if (id != KotlinSyntaxNodeTypeIds.CLASS &&
                id != KotlinSyntaxNodeTypeIds.OBJECT_DECLARATION &&
                id != KotlinSyntaxNodeTypeIds.ENUM_ENTRY
            ) continue

            val children = declaration.children()
            val fqName = containerFqName.child(className(children))
            result.add(fqName.asString())

            // The classes in the bodies of enum entries have no fully qualified names
            if (id == KotlinSyntaxNodeTypeIds.ENUM_ENTRY) continue
            children.find { it.id == KotlinSyntaxNodeTypeIds.CLASS_BODY }?.let { collectClasses(it.children(), fqName) }
        }
    }

    private fun className(classChildren: List<LighterASTNode>): Name {
        classChildren.find { it.id == KotlinSyntaxTokenIds.IDENTIFIER }?.let { return it.identifierName() }
        val isCompanion = classChildren.any { child ->
            child.id == KotlinSyntaxNodeTypeIds.MODIFIER_LIST &&
                    child.children().any { it.toString() == "companion" }
        }
        return if (isCompanion) SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT else SpecialNames.NO_NAME_PROVIDED
    }

    private fun LighterASTNode.packageFqName(): FqName {
        var fqName = FqName.ROOT
        fun visit(node: LighterASTNode) {
            when (node.id) {
                KotlinSyntaxTokenIds.IDENTIFIER -> fqName = fqName.child(node.identifierName())
                KotlinSyntaxNodeTypeIds.MODIFIER_LIST -> {}
                else -> node.children().forEach(::visit)
            }
        }
        visit(this)
        return fqName
    }

    private fun LighterASTNode.identifierName(): Name = Name.identifier(toString().removeSurrounding("`"))

    private fun LighterASTNode.children(): List<LighterASTNode> = getChildren(tree)

    @OptIn(KtImplementationDetail::class)
    private val LighterASTNode.id: SyntaxId
        get() = tokenType.syntaxId()
}
