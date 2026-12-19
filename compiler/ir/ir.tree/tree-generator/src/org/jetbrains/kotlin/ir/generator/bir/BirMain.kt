/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.generator.bir

import org.jetbrains.kotlin.generators.tree.AbstractField
import org.jetbrains.kotlin.generators.tree.ClassRef
import org.jetbrains.kotlin.generators.tree.ElementOrRef
import org.jetbrains.kotlin.generators.tree.InterfaceAndAbstractClassConfigurator
import org.jetbrains.kotlin.generators.tree.Model
import org.jetbrains.kotlin.generators.tree.NamedTypeParameterRef
import org.jetbrains.kotlin.generators.tree.TypeKind
import org.jetbrains.kotlin.generators.tree.TypeRef
import org.jetbrains.kotlin.generators.tree.TypeRefWithNullability
import org.jetbrains.kotlin.generators.tree.TypeRefWithVariance
import org.jetbrains.kotlin.generators.tree.printer.TreeGenerator
import org.jetbrains.kotlin.generators.tree.printer.printGeneratedType
import org.jetbrains.kotlin.ir.generator.ImplementationConfigurator
import org.jetbrains.kotlin.ir.generator.IrTree
import org.jetbrains.kotlin.ir.generator.elementBaseType
import org.jetbrains.kotlin.ir.generator.model.Element
import org.jetbrains.kotlin.ir.generator.model.Field
import org.jetbrains.kotlin.ir.generator.model.Implementation
import org.jetbrains.kotlin.ir.generator.model.ListField
import org.jetbrains.kotlin.ir.generator.model.MapField
import org.jetbrains.kotlin.ir.generator.model.SimpleField
import org.jetbrains.kotlin.ir.generator.model.symbol.Symbol
import java.io.File

private const val BIR_PACKAGE = "org.jetbrains.kotlin.bir"

/**
 * Generates the BIR tree (a second backend IR tree with parent links, an element index and back references),
 * and the converters between IR and BIR, from the same model the IR tree is generated from.
 */
fun main(args: Array<String>) {
    val generationPath = args.firstOrNull()?.let { File(it) }
        ?: File("compiler/ir/bir/gen").canonicalFile

    val model = IrTree.build()
    // `IrFunction.parameters` is written manually in IrFunction, so the model does not have it.
    IrTree.function.fields.add(ListField("parameters", IrTree.valueParameter, false, ListField.Mutability.Var, isChild = true))
    model.inheritFields()
    ImplementationConfigurator.configureImplementations(model)
    val allImplementations = model.elements.flatMap { it.implementations }
    InterfaceAndAbstractClassConfigurator(model.elements + allImplementations).configureInterfacesAndAbstractClasses()
    model.addPureAbstractElement(elementBaseType)

    val generator = BirGenerator(model)
    TreeGenerator(generationPath, "compiler/ir/ir.tree/tree-generator/ReadMe.md").run {
        fun file(name: String, suppressions: List<String>, text: String) {
            generatedFiles += printGeneratedType(generationPath, treeGeneratorReadme, BIR_PACKAGE, name, suppressions) {
                print(text)
            }
        }

        val suppressions = listOf("UNCHECKED_CAST", "DuplicatedCode", "unused", "RedundantNullableReturnType")
        file("BirElements", suppressions, generator.elements())
        file("BirImplementations", suppressions, generator.implementations())
        file("Ir2BirConverter", suppressions, generator.ir2Bir())
        file("Bir2IrFiller", suppressions, generator.bir2Ir())
        file("BirDeepCopier", suppressions, generator.deepCopier())
    }
}

private enum class FieldKind {
    Skip, Offset, DeclaredSymbol, Child, ChildList, Reference, ReferenceList, ElementReference, Scalar, ScalarVarList, ScalarMutableList
}

private class BirGenerator(private val model: Model<Element>) {
    private val excludedElements = with(IrTree) {
        setOf(moduleFragment, script, replSnippet, functionWithLateBinding, constructorWithLateBinding, propertyWithLateBinding)
    }
    private val skippedFields = setOf("attributeOwnerId", "factory", "descriptor", "module", "argumentMapping")

    private val elements = model.elements.filter { it !in excludedElements }
    private val implementations = elements.flatMap { it.implementations }

    private fun Field.isSkipped(owner: Element): Boolean =
        name in skippedFields || this is MapField || (owner == IrTree.annotation && name == "classSymbol")

    private fun Field.kind(owner: Element): FieldKind = when {
        isSkipped(owner) -> FieldKind.Skip
        name == "startOffset" || name == "endOffset" -> FieldKind.Offset
        symbolFieldRole == AbstractField.SymbolFieldRole.DECLARED -> FieldKind.DeclaredSymbol
        this is SimpleField -> {
            val type = typeRef
            when {
                type is ElementOrRef<*> && type.element is Symbol -> FieldKind.Reference
                type is ElementOrRef<*> && type.element is Element -> if (isChild) FieldKind.Child else FieldKind.ElementReference
                else -> FieldKind.Scalar
            }
        }
        this is ListField -> {
            val base = baseType
            when {
                base is ElementOrRef<*> && base.element is Symbol -> FieldKind.ReferenceList
                base is ElementOrRef<*> && base.element is Element && isChild -> FieldKind.ChildList
                mutability == ListField.Mutability.MutableList -> FieldKind.ScalarMutableList
                else -> FieldKind.ScalarVarList
            }
        }
        else -> FieldKind.Skip
    }

    private fun args(args: Map<*, TypeRef>, render: (TypeRef) -> String): String =
        if (args.isEmpty()) "" else args.values.joinToString(prefix = "<", postfix = ">") { render(it) }

    private fun nullability(type: TypeRef): String = if ((type as? TypeRefWithNullability)?.nullable == true) "?" else ""

    private fun bir(type: TypeRef): String = when (type) {
        is ElementOrRef<*> -> "Bir" + type.element.name + args(type.args, ::bir) + nullability(type)
        is ClassRef<*> -> when (type.canonicalName) {
            "org.jetbrains.kotlin.ir.IrElementBase" -> "BirElementBase"
            else -> type.canonicalName + args(type.args, ::bir) + nullability(type)
        }
        is NamedTypeParameterRef -> type.name + nullability(type)
        is TypeRefWithVariance<*> -> (if (type.variance == org.jetbrains.kotlin.types.Variance.INVARIANT) "" else type.variance.label + " ") + bir(type.typeRef)
        else -> type.toString()
    }

    private fun ir(type: TypeRef): String = when (type) {
        is ElementOrRef<*> -> type.element.packageName + "." + type.element.typeName + args(type.args, ::ir) + nullability(type)
        is ClassRef<*> -> type.canonicalName + args(type.args, ::ir) + nullability(type)
        is NamedTypeParameterRef -> type.name + nullability(type)
        is TypeRefWithVariance<*> -> (if (type.variance == org.jetbrains.kotlin.types.Variance.INVARIANT) "" else type.variance.label + " ") + ir(type.typeRef)
        else -> type.toString()
    }

    private fun Field.isIrElementList(): Boolean =
        this is ListField && !isChild && (baseType as? ElementOrRef<*>)?.element is Element

    private fun Field.birElementType(): String = when (this) {
        is ListField -> if (isIrElementList()) ir(baseType) else bir(baseType)
        else -> bir(typeRef)
    }

    private fun Field.birType(): String = when (this) {
        is ListField -> {
            val list = if (mutability == ListField.Mutability.MutableList) "MutableList" else "List"
            "$list<${birElementType()}>" + nullability(typeRef)
        }
        else -> bir(typeRef)
    }

    private fun Field.birIsVar(): Boolean = if (this is ListField) mutability == ListField.Mutability.Var else isMutable

    private val Element.birName: String get() = "Bir$name"

    private val Element.isClass: Boolean get() = kind!!.typeKind == TypeKind.Class

    private fun Field.declaredSymbolOrNull(): Symbol? =
        ((typeRef as? ElementOrRef<*>)?.element as? Symbol)?.takeIf { symbolFieldRole == AbstractField.SymbolFieldRole.DECLARED }

    fun elements(): String = buildString {
        for (element in elements) {
            val isClass = element.isClass
            val params = if (element.params.isEmpty()) "" else element.params.joinToString(prefix = "<", postfix = ">") { param ->
                param.name + if (param.bounds.isEmpty()) "" else " : " + bir(param.bounds.single())
            }
            val parents = mutableListOf<String>()
            if (isClass) {
                val classParent = element.elementParents.singleOrNull { it.element.isClass }
                parents += when {
                    classParent != null -> bir(classParent) + "()"
                    element == IrTree.declarationBase -> "BirDeclarationSupport()"
                    else -> "BirElementBase()"
                }
            }
            for (parent in element.elementParents) {
                if (isClass && parent.element.isClass) continue
                parents += bir(parent)
            }
            for (parent in element.otherParents) {
                when (parent.canonicalName) {
                    "org.jetbrains.kotlin.ir.declarations.IrAnnotationContainer" -> parents += parent.canonicalName
                }
            }
            if (element.isRootElement && element == model.rootElement) parents += "BirNode"
            val declaredSymbol = element.fields.firstNotNullOfOrNull { it.declaredSymbolOrNull() }
            if (declaredSymbol != null) parents += "Bir${declaredSymbol.name}"

            append(if (isClass) "abstract class " else "interface ")
            append(element.birName).append(params)
            if (parents.isNotEmpty()) append(" : ").append(parents.joinToString())
            appendLine(" {")
            val abstract = if (isClass) "abstract " else ""
            for (field in element.fields) {
                when (field.kind(element)) {
                    FieldKind.Skip -> continue
                    FieldKind.DeclaredSymbol -> {
                        val symbol = field.declaredSymbolOrNull()
                        if (symbol == null) {
                            appendLine("    $abstract${if (field.isOverride) "override " else ""}val symbol: ${bir(field.typeRef)}")
                        } else {
                            appendLine("    ${if (field.isOverride) "override " else ""}val symbol: Bir${symbol.name} get() = this")
                            appendLine("    override val owner: ${element.birName} get() = this")
                        }
                    }
                    else -> {
                        val override = if (field.isOverride) "override " else ""
                        val keyword = if (field.birIsVar()) "var" else "val"
                        appendLine("    $abstract$override$keyword ${field.name}: ${field.birType()}")
                    }
                }
            }
            if (element == IrTree.declaration) {
                appendLine("    var parent: BirDeclarationParent")
            }
            appendLine("}")
            appendLine()
        }
    }

    private val Implementation.birName: String get() = "Bir" + typeName.removePrefix("Ir")

    private fun Implementation.birFields(): List<Field> {
        val fields = allFields.filter { it.kind(element) != FieldKind.Skip }
        // The body goes last, so that parameters are converted before the references to them.
        return fields.filter { it.name != "body" } + fields.filter { it.name == "body" }
    }

    private val primitiveDefaults = mapOf("kotlin.Int" to "0", "kotlin.Boolean" to "false", "kotlin.Long" to "0L")

    private fun Field.primitiveDefault(): String? =
        ((this as? SimpleField)?.typeRef as? ClassRef<*>)?.takeIf { !it.nullable }?.let { primitiveDefaults[it.canonicalName] }

    fun implementations(): String = buildString {
        for ([kindId, implementation] in implementations.withIndex()) {
            val element = implementation.element
            val superType = if (element.isClass) "${element.birName}()" else "BirElementBase(), ${element.birName}"
            appendLine("class ${implementation.birName} : $superType {")
            appendLine("    override val kindId: Int get() = $kindId")
            val fields = implementation.birFields()
            for (field in fields) {
                val name = field.name
                val type = field.birType()
                val nullable = field.nullable
                when (field.kind(element)) {
                    FieldKind.Skip, FieldKind.Offset, FieldKind.DeclaredSymbol -> {}
                    FieldKind.Child -> {
                        val bare = bir((field.typeRef).copy(nullable = false))
                        appendLine("    @JvmField var _$name: $bare? = null")
                        appendLine("    override var $name: $type")
                        appendLine("        get() = _$name${if (nullable) "" else "!!"}")
                        appendLine("        set(value) { val old = _$name; _$name = value; childReplaced(old, value) }")
                    }
                    FieldKind.ChildList -> {
                        appendLine("    @JvmField val _$name: BirChildList<${field.birElementType()}> = BirChildList(this)")
                        if (field.birIsVar()) {
                            appendLine("    override var $name: $type")
                            appendLine("        get() = _$name")
                            appendLine("        set(value) { _$name.assign(value) }")
                        } else {
                            appendLine("    override val $name: $type get() = _$name")
                        }
                    }
                    FieldKind.Reference -> {
                        val bare = bir((field.typeRef).copy(nullable = false))
                        appendLine("    @JvmField var _$name: $bare? = null")
                        appendLine("    override var $name: $type")
                        appendLine("        get() = _$name${if (nullable) "" else "!!"}")
                        appendLine("        set(value) { val old = _$name; _$name = value; referenceChanged(old, value) }")
                    }
                    FieldKind.ReferenceList, FieldKind.ScalarVarList -> {
                        appendLine("    override var $name: $type = ${if (nullable) "null" else "emptyList()"}")
                        appendLine("        set(value) { field = value; changed() }")
                    }
                    FieldKind.ScalarMutableList -> {
                        val elementType = field.birElementType()
                        appendLine("    @JvmField var _$name: BirDataList<$elementType>? = null")
                        appendLine("    override val $name: $type get() = _$name ?: BirDataList<$elementType>(this).also { _$name = it }")
                    }
                    FieldKind.ElementReference, FieldKind.Scalar -> {
                        val default = field.primitiveDefault()
                        when {
                            default != null -> {
                                appendLine("    override var $name: $type = $default")
                                appendLine("        set(value) { field = value; changed() }")
                            }
                            nullable -> {
                                appendLine("    override var $name: $type = null")
                                appendLine("        set(value) { field = value; changed() }")
                            }
                            else -> {
                                appendLine("    private var _$name: $type? = null")
                                appendLine("    override var $name: $type")
                                appendLine("        get() = _$name!!")
                                appendLine("        set(value) { _$name = value; changed() }")
                            }
                        }
                    }
                }
            }
            val children = fields.filter { it.kind(element) == FieldKind.Child || it.kind(element) == FieldKind.ChildList }
            if (children.isNotEmpty()) {
                // The children are visited in the order of the IR element, which is not the order of the fields for every element.
                // The IR function visits its children in an order of its own, which is the order of the fields here.
                val visitOrder = element.walkableChildren.map { it.name }
                val visited = if (element.isFunction()) children else children.sortedBy { visitOrder.indexOf(it.name) }
                appendLine("    override fun acceptChildren(visitor: BirVisitor) {")
                for (field in visited) {
                    if (field.kind(element) == FieldKind.Child) {
                        appendLine("        _${field.name}?.let { visitor.visitElement(it as BirElementBase) }")
                    } else {
                        appendLine("        _${field.name}.acceptEach(visitor)")
                    }
                }
                appendLine("    }")
                appendLine("    override fun replaceChild(old: BirElementBase, new: BirElementBase?): Boolean {")
                for (field in children) {
                    if (field.kind(element) == FieldKind.Child) {
                        appendLine("        if (_${field.name} === old) { ${field.name} = new as ${field.birType()}; return true }")
                    } else {
                        appendLine("        if (_${field.name}.replace(old, new)) return true")
                    }
                }
                appendLine("        return false")
                appendLine("    }")
            }
            val references = fields.filter { it.kind(element) == FieldKind.Reference }
            if (references.isNotEmpty()) {
                appendLine("    override fun acceptReferences(visitor: BirReferenceVisitor) {")
                for (field in references) {
                    appendLine("        _${field.name}?.let { visitor.visitReference(this, it) }")
                }
                appendLine("    }")
            }
            appendLine("}")
            appendLine()
        }
        appendLine("val birKindClasses: Array<Class<*>> = arrayOf(")
        for (implementation in implementations) {
            appendLine("    ${implementation.birName}::class.java,")
        }
        appendLine(")")
    }

    private fun Element.isDeclarationLike(): Boolean =
        allFields.any { it.symbolFieldRole == AbstractField.SymbolFieldRole.DECLARED } || this == IrTree.whileLoop || this == IrTree.doWhileLoop

    private fun Element.isFunction(): Boolean = this == IrTree.simpleFunction || this == IrTree.constructor

    fun ir2Bir(): String = buildString {
        appendLine("@OptIn(org.jetbrains.kotlin.DeprecatedCompilerApi::class)")
        appendLine("class Ir2BirConverter(session: BirSession) : Ir2BirConverterBase(session) {")
        for (implementation in implementations) {
            val element = implementation.element
            if (!element.hasAcceptMethod) continue
            val parameter = element.visitorParameterName
            val impl = implementation.birName
            appendLine("    override fun ${element.visitFunctionName}($parameter: ${ir(element)}, data: Nothing?): BirElementBase {")
            appendLine("        val ir = $parameter")
            if (element.isDeclarationLike()) {
                appendLine("        val existing = twinOf(ir)")
                appendLine("        if (existing != null && existing.isFilled) return existing")
                appendLine("        val b = if (existing != null) existing as $impl else $impl().also { link(ir, it) }")
                appendLine("        if (shellOnly) return b")
                appendLine("        b.markFilled()")
            } else {
                appendLine("        val b = $impl()")
                appendLine("        b.sourceIr = ir")
            }
            appendLine("        b.initOffsets(ir.startOffset, ir.endOffset)")
            for (field in implementation.birFields()) {
                val name = field.name
                val nullable = field.nullable
                when (field.kind(element)) {
                    FieldKind.Skip, FieldKind.Offset, FieldKind.DeclaredSymbol -> {}
                    FieldKind.Child -> {
                        val bare = bir((field.typeRef).copy(nullable = false))
                        val convert = if (nullable) {
                            "ir.$name?.let { b.adopt(it.accept(this, null)) } as $bare?"
                        } else {
                            "b.adopt(ir.$name.accept(this, null)) as $bare"
                        }
                        val isSkippedInStub = (name == "body" && element.isFunction()) ||
                                (name == "initializer" && element == IrTree.field) ||
                                (name == "initializerExpression" && element == IrTree.enumEntry)
                        when {
                            name == "body" && element.isFunction() ->
                                appendLine("        if (!stubMode && !signatureOnly) b._$name = $convert")
                            name == "defaultValue" && element == IrTree.valueParameter ->
                                appendLine("        if (!signatureOnly) b._$name = $convert")
                            isSkippedInStub -> appendLine("        if (!stubMode) b._$name = $convert")
                            name == "body" && element == IrTree.anonymousInitializer ->
                                appendLine("        b._$name = if (stubMode) b.adopt(BirBlockBodyImpl()) as $bare else $convert")
                            else -> appendLine("        b._$name = $convert")
                        }
                    }
                    FieldKind.ChildList -> {
                        val type = field.birElementType()
                        val elementNullable = type.endsWith("?")
                        val loop = "for (c in ir.$name) b._$name.addRaw(c${if (elementNullable) "?" else ""}.accept(this, null))"
                        if (name == "declarations") {
                            appendLine("        if (stubMode) lazyDeclarations(b._$name, ir) else $loop")
                        } else {
                            appendLine("        if (ir.$name.isNotEmpty()) { b._$name.reserve(ir.$name.size); $loop }")
                        }
                    }
                    FieldKind.Reference -> {
                        val type = bir(field.typeRef)
                        appendLine("        b.$name = ${if (nullable) "ir.$name?.let { ref(it) } as $type" else "ref(ir.$name) as $type"}")
                    }
                    FieldKind.ReferenceList -> {
                        appendLine("        b.$name = refList(ir.$name) as ${field.birType()}")
                    }
                    FieldKind.ElementReference -> {
                        appendLine("        b.$name = elementRef(ir.$name) as ${bir(field.typeRef)}")
                    }
                    FieldKind.Scalar, FieldKind.ScalarVarList -> appendLine("        b.$name = ir.$name")
                    FieldKind.ScalarMutableList -> appendLine("        if (ir.$name.isNotEmpty()) b.$name.addAll(ir.$name)")
                }
            }
            appendLine("        finish(b)")
            appendLine("        return b")
            appendLine("    }")
            appendLine()
        }
        appendLine("}")
    }

    fun bir2Ir(): String = buildString {
        appendLine("@OptIn(org.jetbrains.kotlin.DeprecatedCompilerApi::class)")
        appendLine("class Bir2IrFiller(session: BirSession) : Bir2IrConverterBase(session) {")
        appendLine("    override fun fill(b: BirElementBase, ir: org.jetbrains.kotlin.ir.IrElement) {")
        appendLine("        when (b.kindId) {")
        for ([kindId, implementation] in implementations.withIndex()) {
            appendLine("            $kindId -> fill${implementation.birName}(b as ${implementation.birName}, ir as ${ir(implementation.element)})")
        }
        appendLine("        }")
        appendLine("    }")
        appendLine()
        for (implementation in implementations) {
            val element = implementation.element
            appendLine("    private fun fill${implementation.birName}(b: ${implementation.birName}, ir: ${ir(element)}) {")
            val isPackageFragment = element == IrTree.file || element == IrTree.externalPackageFragment
            if (!isPackageFragment) {
                appendLine("        ir.startOffset = b.startOffset")
                appendLine("        ir.endOffset = b.endOffset")
            }
            for (field in implementation.birFields()) {
                val name = field.name
                val nullable = field.nullable
                when (field.kind(element)) {
                    FieldKind.Skip, FieldKind.Offset, FieldKind.DeclaredSymbol -> {}
                    FieldKind.Child -> if (field.isMutable) {
                        val type = ir((field.typeRef).copy(nullable = false))
                        val childElement = (field.typeRef as ElementOrRef<*>).element
                        // The signature of a declaration consists of its own properties and its parameters.
                        val write = if (element == IrTree.property) "writeHeld" else "write"
                        val isInHeader = childElement == IrTree.valueParameter || childElement == IrTree.typeParameter || element == IrTree.property
                        val guard = if (isInHeader) "" else "if (!headerOnly) "
                        if (nullable) {
                            appendLine("        ${guard}ir.$name = $write(b, b._$name) as $type?")
                        } else {
                            appendLine("        ${guard}$write(b, b._$name)?.let { ir.$name = it as $type }")
                        }
                    }
                    FieldKind.ChildList -> {
                        field as ListField
                        if (field.mutability == ListField.Mutability.Var) {
                            appendLine("        ir.$name = writeNewList(b, b._$name) as List<${ir(field.baseType)}>")
                        } else {
                            appendLine("        writeList(b, b._$name, ir.$name as MutableList<org.jetbrains.kotlin.ir.IrElement?>)")
                        }
                    }
                    FieldKind.Reference -> if (field.isMutable) {
                        val type = ir(field.typeRef)
                        appendLine("        ir.$name = ${if (nullable) "b.$name?.let { symbol(it) } as $type" else "symbol(b.$name) as $type"}")
                    }
                    FieldKind.ReferenceList -> if (field.isMutable) {
                        field as ListField
                        appendLine("        ir.$name = symbolList(b.$name) as List<${ir(field.baseType)}>")
                    }
                    FieldKind.ElementReference -> if (field.isMutable) {
                        appendLine("        ir.$name = irFor(b.$name as BirElementBase) as ${ir(field.typeRef)}")
                    }
                    FieldKind.Scalar, FieldKind.ScalarVarList -> if (field.isMutable) appendLine("        ir.$name = b.$name")
                    FieldKind.ScalarMutableList -> {
                        appendLine("        ir.$name.clear()")
                        appendLine("        b._$name?.let { ir.$name.addAll(it) }")
                    }
                }
            }
            appendLine("    }")
            appendLine()
        }
        appendLine("    override fun syncExternal(b: BirElementBase, ir: org.jetbrains.kotlin.ir.IrElement) {")
        appendLine("        when (b.kindId) {")
        for ([kindId, implementation] in implementations.withIndex()) {
            if (!implementation.element.isExternalViewKind()) continue
            appendLine("            $kindId -> syncExternal${implementation.birName}(b as ${implementation.birName}, ir as ${ir(implementation.element)})")
        }
        appendLine("            else -> error(\"Not a declaration outside the file\")")
        appendLine("        }")
        appendLine("    }")
        appendLine()
        for (implementation in implementations) {
            val element = implementation.element
            if (!element.isExternalViewKind()) continue
            appendLine("    private fun syncExternal${implementation.birName}(b: ${implementation.birName}, ir: ${ir(element)}) {")
            for (field in implementation.birFields()) {
                val name = field.name
                val nullable = field.nullable
                when (field.kind(element)) {
                    FieldKind.Skip, FieldKind.Offset, FieldKind.DeclaredSymbol, FieldKind.ScalarMutableList, FieldKind.ElementReference -> {}
                    FieldKind.Child -> if (field.isMutable) {
                        val type = ir((field.typeRef).copy(nullable = false))
                        val childElement = (field.typeRef as ElementOrRef<*>).element
                        val isParameter = childElement == IrTree.valueParameter || childElement == IrTree.typeParameter
                        if (isParameter) {
                            appendLine("        write(b, b._$name).let { if (it != null && ir.$name !== it) ir.$name = it as $type }")
                        }
                    }
                    FieldKind.ChildList -> {
                        field as ListField
                        if (field.mutability == ListField.Mutability.Var) {
                            appendLine("        (writeNewList(b, b._$name) as List<${ir(field.baseType)}>).let { if (ir.$name != it) ir.$name = it }")
                        } else {
                            appendLine("        writeList(b, b._$name, ir.$name as MutableList<org.jetbrains.kotlin.ir.IrElement?>)")
                        }
                    }
                    FieldKind.Reference -> if (field.isMutable) {
                        val type = ir(field.typeRef)
                        val value = if (nullable) "b.$name?.let { symbol(it) } as $type" else "symbol(b.$name) as $type"
                        appendLine("        ($value).let { if (ir.$name != it) ir.$name = it }")
                    }
                    FieldKind.ReferenceList -> if (field.isMutable) {
                        field as ListField
                        appendLine("        (symbolList(b.$name) as List<${ir(field.baseType)}>).let { if (ir.$name != it) ir.$name = it }")
                    }
                    FieldKind.Scalar, FieldKind.ScalarVarList -> if (field.isMutable) {
                        appendLine("        if (ir.$name != b.$name) ir.$name = b.$name")
                    }
                }
            }
            appendLine("    }")
            appendLine()
        }
        appendLine("}")
    }

    /** The declarations that get a view when they are outside the converted file. */
    private fun Element.isExternalViewKind(): Boolean = with(IrTree) {
        this@isExternalViewKind in setOf(
            valueParameter, `class`, typeParameter, constructor, simpleFunction, field, property, enumEntry, anonymousInitializer, typeAlias,
        )
    }

    private val irTypeName = "org.jetbrains.kotlin.ir.types.IrType"

    fun deepCopier(): String = buildString {
        appendLine("class BirDeepCopier(session: BirSession) : BirDeepCopierBase(session) {")
        appendLine("    override fun newInstance(element: BirElementBase): BirElementBase = when (element.kindId) {")
        for ([kindId, implementation] in implementations.withIndex()) {
            appendLine("        $kindId -> ${implementation.birName}()")
        }
        appendLine("        else -> error(\"Unknown element kind\")")
        appendLine("    }")
        appendLine()
        appendLine("    override fun copyFields(from: BirElementBase, to: BirElementBase) {")
        appendLine("        when (from.kindId) {")
        for ([kindId, implementation] in implementations.withIndex()) {
            appendLine("            $kindId -> copy${implementation.birName}(from as ${implementation.birName}, to as ${implementation.birName})")
        }
        appendLine("        }")
        appendLine("    }")
        appendLine()
        for (implementation in implementations) {
            val element = implementation.element
            val impl = implementation.birName
            appendLine("    private fun copy$impl(from: $impl, to: $impl) {")
            appendLine("        to.initOffsets(from.startOffset, from.endOffset)")
            for (field in implementation.birFields()) {
                val name = field.name
                val nullable = field.nullable
                when (field.kind(element)) {
                    FieldKind.Skip, FieldKind.Offset, FieldKind.DeclaredSymbol -> {}
                    FieldKind.Child -> {
                        val bare = bir((field.typeRef).copy(nullable = false))
                        appendLine("        from._$name?.let { to.$name = copyChild(it as BirElementBase) as $bare }")
                    }
                    FieldKind.ChildList -> {
                        val type = field.birElementType()
                        appendLine("        for (i in 0 until from._$name.rawSize) to._$name.add(copyChild(from._$name.rawAt(i)) as $type)")
                    }
                    FieldKind.Reference -> appendLine("        from._$name?.let { to.$name = ref(it) }")
                    FieldKind.ReferenceList -> appendLine("        to.$name = refList(from.$name)")
                    FieldKind.ElementReference -> appendLine("        to.$name = ref(from.$name)")
                    FieldKind.Scalar -> when {
                        field.birType() == irTypeName -> appendLine("        to.$name = remapType(from.$name)")
                        field.birType() == "$irTypeName?" -> appendLine("        to.$name = from.$name?.let { remapType(it) }")
                        else -> appendLine("        to.$name = from.$name")
                    }
                    FieldKind.ScalarVarList -> when {
                        field.birElementType() == irTypeName && !nullable -> appendLine("        to.$name = remapTypes(from.$name)")
                        name == "annotations" -> appendLine("        to.$name = copyAnnotations(from.$name)")
                        else -> appendLine("        to.$name = from.$name")
                    }
                    FieldKind.ScalarMutableList -> when (field.birElementType()) {
                        irTypeName -> appendLine("        from._$name?.let { for (value in it) to.$name.add(remapType(value)) }")
                        "$irTypeName?" -> appendLine("        from._$name?.let { for (value in it) to.$name.add(value?.let { type -> remapType(type) }) }")
                        else -> appendLine("        from._$name?.let { to.$name.addAll(it) }")
                    }
                }
            }
            appendLine("    }")
            appendLine()
        }
        appendLine("}")
    }
}
