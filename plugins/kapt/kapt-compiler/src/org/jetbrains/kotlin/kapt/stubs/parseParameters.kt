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

package org.jetbrains.kotlin.kapt.stubs

import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.kapt.util.isAbstract
import org.jetbrains.kotlin.kapt.util.isEnum
import org.jetbrains.kotlin.kapt.util.isJvmOverloadsGenerated
import org.jetbrains.kotlin.kapt.util.isStatic
import org.jetbrains.kotlin.load.java.ValueClassParameterNames
import org.jetbrains.org.objectweb.asm.Type
import org.jetbrains.org.objectweb.asm.tree.AnnotationNode
import org.jetbrains.org.objectweb.asm.tree.ClassNode
import org.jetbrains.org.objectweb.asm.tree.MethodNode

internal class ParameterInfo(
    val flags: Long,
    val name: String,
    val type: Type,
    val visibleAnnotations: List<AnnotationNode>?,
    val invisibleAnnotations: List<AnnotationNode>?,
    val irAnnotations: List<IrAnnotation>,
)

internal fun MethodNode.getParametersInfo(
    containingClass: ClassNode,
    isInnerClassMember: Boolean,
    originalDeclaration: IrFunction,
): List<ParameterInfo> {
    val localVariables = this.localVariables ?: emptyList()
    val parameters = this.parameters ?: emptyList()
    val isStatic = isStatic(access)
    val isJvmOverloads = this.isJvmOverloadsGenerated()
    val irValueParameters = originalDeclaration.parameters.filterNot { it.kind == IrParameterKind.DispatchReceiver }

    // First and second parameters in enum constructors are synthetic, we should ignore them
    val isEnumConstructor = (name == "<init>") && containingClass.isEnum()
    val startParameterIndex =
        if (isEnumConstructor) 2 else
            if (isInnerClassMember && name == "<init>") 1 else 0

    val parameterTypes = Type.getArgumentTypes(desc)

    val parameterInfos = ArrayList<ParameterInfo>(parameterTypes.size - startParameterIndex)
    for (index in startParameterIndex..parameterTypes.lastIndex) {
        val type = parameterTypes[index]

        // Use parameters only in case of the abstract methods (it hasn't local variables table)
        var name: String? = if (isAbstract(this.access) && this.name != "<init>")
            parameters.getOrNull(index - startParameterIndex)?.name
        else
            null

        val localVariableIndexOffset = when {
            isStatic -> 0
            isJvmOverloads -> 0
            else -> 1
        }

        // @JvmOverloads constructors and ordinary methods don't have "this" local variable
        // Every source can have the encoded name: the parameters of an abstract method, the local variables, and the IR parameters
        name = (name ?: localVariables.getOrNull(index + localVariableIndexOffset)?.name
                ?: irValueParameters.getOrNull(index)?.name?.identifierOrNullIfSpecial)?.withoutValueClassEncoding()
        if (name == null || name.startsWith("<") && name.endsWith(">")) {
            name = "p${index - startParameterIndex}"
        }

        val indexForAnnotation = index - startParameterIndex
        val visibleAnnotations = visibleParameterAnnotations?.get(indexForAnnotation)
        val invisibleAnnotations = invisibleParameterAnnotations?.get(indexForAnnotation)
        val irAnnotations = irValueParameters.getOrNull(index)?.annotations.orEmpty()
        parameterInfos += ParameterInfo(0, name, type, visibleAnnotations, invisibleAnnotations, irAnnotations)
    }
    return parameterInfos
}

// A parameter holding the underlying value of an inline class is named `$v$c$...$$<name>` in the bytecode.
// The stubs should show the name the user wrote, so it is decoded back here.
private fun String.withoutValueClassEncoding(): String = ValueClassParameterNames.originalParameterName(this)
