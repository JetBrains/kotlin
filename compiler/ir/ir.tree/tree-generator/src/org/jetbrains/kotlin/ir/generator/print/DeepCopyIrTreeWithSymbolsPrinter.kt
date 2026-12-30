/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.generator.print

import org.jetbrains.kotlin.generators.tree.*
import org.jetbrains.kotlin.generators.tree.imports.ArbitraryImportable
import org.jetbrains.kotlin.generators.tree.printer.*
import org.jetbrains.kotlin.generators.util.printBlock
import org.jetbrains.kotlin.ir.generator.*
import org.jetbrains.kotlin.ir.generator.model.Element
import org.jetbrains.kotlin.ir.generator.model.Field
import org.jetbrains.kotlin.ir.generator.model.ListField
import org.jetbrains.kotlin.ir.generator.model.MapField
import org.jetbrains.kotlin.ir.generator.model.symbol.symbolRemapperMethodName
import org.jetbrains.kotlin.utils.withIndent

internal class DeepCopyIrTreeWithSymbolsPrinter(
    printer: ImportCollectingPrinter,
    override val visitorType: ClassRef<*>,
) : AbstractVisitorPrinter<Element, Field>(printer) {
    override val visitorTypeParameters: List<TypeVariable>
        get() = emptyList()

    override val visitorDataType: TypeRef
        get() = StandardTypes.nothing.copy(nullable = true)

    override fun visitMethodReturnType(element: Element): TypeRef = element

    override val visitorSuperTypes: List<ClassRef<PositionTypeParameterRef>>
        get() = listOf(irDeepCopyBaseType)

    override val optIns: List<PrintableAnnotation> = listOf(irImplementationDetailType, deprecatedCompilerApi)

    override val implementationKind: ImplementationKind
        get() = ImplementationKind.OpenClass

    private val symbolRemapperParameter = PrimaryConstructorParameter(
        FunctionParameter("symbolRemapper", symbolRemapperType),
        VariableKind.VAL,
        Visibility.PRIVATE
    )

    private val typeRemapperParameter = PrimaryConstructorParameter(
        FunctionParameter("typeRemapper", typeRemapperType.copy(nullable = true), "null"),
        VariableKind.PARAMETER
    )

    override val constructorParameters: List<PrimaryConstructorParameter> = listOf(symbolRemapperParameter, typeRemapperParameter)

    override fun ImportCollectingPrinter.printAdditionalMethods() {
        addImport(ArbitraryImportable("org.jetbrains.kotlin.utils", "memoryOptimizedMap"))

        printPropertyDeclaration(
            name = "transformedModule",
            type = IrTree.moduleFragment.copy(nullable = true),
            kind = VariableKind.VAR,
            visibility = Visibility.PRIVATE,
            initializer = "null",
        )
        println()
        printPropertyDeclaration(
            name = "typeRemapper",
            type = typeRemapperType,
            kind = VariableKind.VAL,
            visibility = Visibility.PRIVATE,
            initializer = "${typeRemapperParameter.name} ?: ${deepCopyTypeRemapperType.render()}(${symbolRemapperParameter.name})",
        )
        println()
        printPropertyDeclaration(
            name = "transformedLoops",
            type = StandardTypes.hashMap.withArgs(IrTree.loop, IrTree.loop),
            kind = VariableKind.VAL,
            visibility = Visibility.PRIVATE,
            initializer = "${StandardTypes.hashMap.render()}()",
        )
        println()
        println()
        printInitBlock()
        println()
        println("// You can't call super from extension version, so we must create non-extension to make it easily overridable")
        println("protected open fun remapTypeImpl(type: ${irTypeType.render()}) = typeRemapper.remapType(type)")
        println("final override fun ${irTypeType.render()}.remapType() = remapTypeImpl(this)")
    }

    private fun ImportCollectingPrinter.printInitBlock() {
        print("init")
        printBlock {
            println("// TODO refactor")
            println("// After removing usages of ${deepCopyTypeRemapperType.simpleName} constructor from compose, the lateinit property `${deepCopyTypeRemapperType.simpleName}.deepCopy`")
            println("// can be refactored to a constructor parameter.")
            print("(this.${typeRemapperParameter.name} as? ${deepCopyTypeRemapperType.render()})?.let")
            printBlock {
                println("it.deepCopy = this")
            }
        }
    }

    override fun printMethodsForElement(element: Element) {
        if (!element.generateVisitorMethod) return

        printer.run {
            if (element.isRootElement) {
                println()
                printVisitMethodDeclaration(element, hasDataParameter = false, override = true)
                println(" =")
                withIndent {
                    println("throw IllegalArgumentException(\"Unsupported element type: $${element.visitorParameterName}\")")
                }
                return
            }

            if (element.implementations.isEmpty()) return

            println()
            printVisitMethodDeclaration(element, hasDataParameter = false, override = true)

            println(" =")
            withIndent {
                val implementation = element.implementations.singleOrNull() ?: error("Ambiguous implementation")
                print(implementation.render())
                val constructorArguments: List<Field> = implementation.fieldsInConstructor.filter { !it.deepCopyExcludeFromConstructor }
                println("(")
                withIndent {
                    if (implementation.hasConstructorIndicator) {
                        println("constructorIndicator = null,")
                    }
                    for (field in constructorArguments) {
                        print(field.name, " = ")
                        copyField(element, field)
                        println(",")
                    }
                    if (element.isSubclassOf(IrTree.packageFragment)) {
                        println("module = transformedModule ?: ${element.visitorParameterName}.module,")
                    }
                }
                val fieldsInApply = implementation.fieldsInBody.filter { !it.deepCopyExcludeFromApply && it !in constructorArguments }
                printApply(element, fieldsInApply)
            }
        }
    }

    private fun ImportCollectingPrinter.copyField(element: Element, field: Field) {
        when (field) {
            is ListField -> {
                print(element.visitorParameterName, ".", field.name, field.call(), "memoryOptimizedMap")
                print(" { ")
                copyValue(field, field.baseType,"it")
                print(" }")
            }
            is MapField -> {
                print(element.visitorParameterName, ".", field.name, field.call(), "map")
                print(" { ")
                copyValue(field, field.keyType,"it.key")
                print(" to ")
                copyValue(field, field.valueType,"it.value")
                print(" }.toMap()")
            }
            else -> {
                copyValue(field, field.typeRef, element.visitorParameterName, ".", field.name)
            }
        }
    }

    private fun ImportCollectingPrinter.copyValue(field: Field, typeRef: TypeRef, vararg valueArgs: Any?) {
        val symbolFieldClass = field.symbolClass
        val safeCall = if (typeRef.nullable) "?." else "."
        when {
            typeRef !is ClassOrElementRef -> {
                print(*valueArgs)
            }
            symbolFieldClass != null -> {
                val symbolRemapperFunction =
                    symbolRemapperMethodName(symbolFieldClass, field.symbolFieldRole ?: AbstractField.SymbolFieldRole.REFERENCED)
                if (typeRef.nullable) {
                    print(*valueArgs, "?.let(", symbolRemapperParameter.name, "::", symbolRemapperFunction, ")")
                } else {
                    print(symbolRemapperParameter.name, ".", symbolRemapperFunction, "(", *valueArgs, ")")
                }
            }
            typeRef.isSameClassAs(IrTree.loop) -> {
                print("transformedLoops.getOrDefault(", *valueArgs, ", ", *valueArgs, ")")
            }
            typeRef is ElementOrRef<*> -> {
                print(*valueArgs, safeCall, "transform()")
            }
            typeRef.isSameClassAs(irTypeType) -> {
                print(*valueArgs, safeCall, "remapType()")
            }
            typeRef.isSameClassAs(irValueClassKindType) -> {
                addImport(irSimpleTypeType)
                addImport(ArbitraryImportable(Packages.declarations, "mapUnderlyingType"))
                print(*valueArgs, safeCall, "mapUnderlyingType { it.remapType() as IrSimpleType }")
            }
            typeRef is ClassRef<*> -> {
                print(*valueArgs)
            }
        }
    }

    private fun ImportCollectingPrinter.printApply(element: Element, applyFields: List<Field>) {
        print(").apply")
        printBlock {
            if (element.isSubclassOf(IrTree.declaration) && !element.isSubclassOf(IrTree.variable)) {
                println("with(factory) { declarationCreated() }")
            }
            if (element.isSubclassOf(IrTree.loop)) {
                println("transformedLoops[", element.visitorParameterName, "] = this")
            }
            if (element.isSubclassOf(IrTree.moduleFragment)) {
                println("this@DeepCopyIrTreeWithSymbols.transformedModule = this")
            }
            for (field in applyFields) {
                when {
                    field.isMutable -> {
                        print(field.name, " = ")
                        copyField(element, field)
                        println()
                    }
                    field is ListField && field.mutability == ListField.Mutability.MutableList -> {
                        addImport(ArbitraryImportable("org.jetbrains.kotlin.utils.addToStdlib", "assignFrom"))
                        print("${field.name}.assignFrom(${element.visitorParameterName}.${field.name}) { it")
                        copyValue(field, field.baseType)
                        println(" }")
                    }
                }
            }
            if (element.isSubclassOf(IrTree.function)) {
                println("parameters = ${element.visitorParameterName}.parameters.memoryOptimizedMap { it.transform() }")
            }
            if (element.isSubclassOf(IrTree.moduleFragment)) {
                println("this@DeepCopyIrTreeWithSymbols.transformedModule = null")
            }

            println("processAttributes(", element.visitorParameterName, ")")
        }
    }
}
