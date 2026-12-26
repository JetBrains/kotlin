/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.lower

import org.jetbrains.kotlin.backend.common.lower.InventNamesForLocalClasses
import org.jetbrains.kotlin.backend.common.phaser.PhasePrerequisites
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.backend.jvm.localClassType
import org.jetbrains.kotlin.codegen.sanitizeNameIfNeeded
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationContainer
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.MetadataSource
import org.jetbrains.kotlin.ir.util.file
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.resolve.jvm.JvmClassName
import org.jetbrains.org.objectweb.asm.Type

@PhasePrerequisites(
    // MainMethodGeneration introduces lambdas, needing names for their local classes.
    MainMethodGenerationLowering::class,
    // This pass introduces new functions, which may be suspend, which requires the new functions to have localClassName attribute.
    JvmUnionTypeLowering::class,
)
internal class JvmInventNamesForLocalClasses(private val context: JvmBackendContext) : InventNamesForLocalClasses() {
    private val localClassNames = mutableSetOf<String>()
    private val memberClassNames = mutableMapOf<IrDeclarationContainer, Set<String>>()

    override fun disambiguateLocalClassName(clazz: IrClass, data: NameBuilder, localClassName: String): NameBuilder {
        if (clazz.name.isSpecial || localClassNames.add(localClassName)) return data

        // The naming path skips anonymous objects in their super constructor arguments, unlike the IR parent chain.
        val enclosingClass = generateSequence(data.parent) { it.parent }.firstNotNullOf { it.classDeclaration }
        val fileClassNames = collectMemberClassNames(clazz.file)
        val nestedClassNames = collectMemberClassNames(enclosingClass)
        // Java 8 derives the simple name from the binary name, removing digits immediately after the enclosing class name.
        // Keep that convention, so Kotlin reflection can still remove the enclosing function name and recover the source name.
        var newData: NameBuilder
        var newName: String
        var index = 0
        do {
            newData = data.withClassNameIndex(++index)
            newName = sanitizeNameIfNeeded(newData.build())
        } while (newName in fileClassNames || newName in nestedClassNames || !localClassNames.add(newName))
        return newData
    }

    private fun collectMemberClassNames(container: IrDeclarationContainer): Set<String> = memberClassNames.getOrPut(container) {
        buildSet {
            fun collect(container: IrDeclarationContainer) {
                for (declaration in container.declarations) {
                    if (declaration is IrClass) {
                        add(context.defaultTypeMapper.classLikeDeclarationInternalName(declaration))
                        collect(declaration)
                    }
                }
            }
            collect(container)
        }
    }

    private fun NameBuilder.withClassNameIndex(index: Int): NameBuilder {
        val parent = checkNotNull(parent)
        return if (parent.classDeclaration != null) {
            copy(currentName = "$index$currentName")
        } else {
            copy(parent = parent.withClassNameIndex(index))
        }
    }

    override fun computeTopLevelClassName(clazz: IrClass): String {
        val file = clazz.parent as? IrFile
            ?: throw AssertionError("Top-level class expected: ${clazz.render()}")
        val classFqn =
            if (clazz.origin == IrDeclarationOrigin.FILE_CLASS ||
                clazz.origin == IrDeclarationOrigin.SYNTHETIC_FILE_CLASS
            ) {
                file.getFileClassInfo().fileClassFqName
            } else {
                file.packageFqName.child(clazz.name)
            }
        return JvmClassName.byFqNameWithoutInnerClasses(classFqn).internalName
    }

    override fun sanitizeNameIfNeeded(name: String): String {
        return sanitizeNameIfNeeded(name, context.config.languageVersionSettings)
    }

    override fun putLocalClassName(declaration: IrElement, localClassName: String) {
        // We can visit the same class twice: before IR inlining and after. The name that was before is more preferable.
        if (declaration.localClassType != null) return
        val localClassType = Type.getObjectType(localClassName)
        declaration.localClassType = localClassType
        if (declaration is IrClass) {
            val localTypeFqName = FqName(localClassType.internalName.replace('/', '.'))
            (declaration.metadata as? MetadataSource.Class)?.recordLocalClassType(localTypeFqName)
        }
    }
}
