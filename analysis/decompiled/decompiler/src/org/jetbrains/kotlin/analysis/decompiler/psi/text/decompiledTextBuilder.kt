/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.decompiler.psi.text

import com.intellij.psi.PsiElement
import com.intellij.psi.StubBasedPsiElement
import org.jetbrains.kotlin.analysis.decompiler.stub.COMPILED_DEFAULT_INITIALIZER
import org.jetbrains.kotlin.analysis.internal.utils.buildIndentedText
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.render
import org.jetbrains.kotlin.psi.*
import org.jetbrains.kotlin.psi.psiUtil.quoteIfNeeded
import org.jetbrains.kotlin.psi.renderer.KtStubPsiRenderer
import org.jetbrains.kotlin.psi.renderer.KtStubPsiRenderer.TypeReferencePosition
import org.jetbrains.kotlin.psi.stubs.KotlinFileStubKind
import org.jetbrains.kotlin.psi.stubs.impl.*

private const val DECOMPILED_CODE_COMMENT = "/* compiled code */"
private const val FLEXIBLE_TYPE_COMMENT = "/* platform type */"
private const val DECOMPILED_CONTRACT_STUB = "contract { /* compiled contract */ }"

internal fun buildDecompiledText(fileStub: KotlinFileStubImpl): String = buildIndentedText {
    (fileStub.kind as? KotlinFileStubKind.Invalid)?.errorMessage?.let {
        return it
    }

    appendLine("// IntelliJ API Decompiler stub source generated from a class file")
    appendLine("// Implementation of methods is not available")
    appendLine()

    val packageFqName = fileStub.getPackageFqName()
    if (!packageFqName.isRoot) {
        append("package ")
        appendLine(packageFqName.render())
        appendLine()
    }

    val renderer = KtStubPsiRenderer(
        nameStyle = KtStubPsiRenderer.NameStyle.QUALIFIED,
        renderTypeAnnotations = true,
        decorator = DecompiledTypeDecorator,
    )

    // The visitor is declared as local to capture the pretty printer as a context
    val visitor = object : KtVisitorVoid() {
        private fun process(element: PsiElement?) {
            element?.accept(this)
        }

        override fun visitClassOrObject(classOrObject: KtClassOrObject) {
            printDeclarationModifierList(classOrObject.modifierList)
            when (classOrObject) {
                is KtObjectDeclaration -> append("object")
                is KtClass -> when {
                    classOrObject.isInterface() -> append("interface")
                    else -> append("class")
                }
            }

            withPrefix(" ") {
                val name = classOrObject.name?.quoteIfNeeded()
                if (classOrObject !is KtObjectDeclaration || !classOrObject.isCompanion() || name != "Companion") {
                    append(name)
                }
            }

            classOrObject.typeParameterList?.accept(this)
            withPrefix(" ") { process(classOrObject.primaryConstructor) }
            withPrefix(" : ") {
                process(classOrObject.getSuperTypeList())
            }

            withPrefix(" ") { process(classOrObject.typeConstraintList) }
            appendLine(" {")
            withIndent {
                val isEnumClass = classOrObject is KtClass && classOrObject.isEnum()
                val declarationsAndCompanionBlocks = classOrObject.body?.declarationsAndCompanionBlocks.orEmpty()
                val [enumEntries, members] = if (isEnumClass) {
                    declarationsAndCompanionBlocks.partition { it is KtEnumEntry }
                } else {
                    emptyList<KtDeclaration>() to declarationsAndCompanionBlocks
                }

                withSuffix("\n") {
                    appendBlocks(
                        "\n\n",
                        {
                            if (isEnumClass) {
                                appendCollection(enumEntries, separator = ",\n\n", postfix = ";") { process(it) }
                            }
                        },
                        {
                            appendCollection(members, separator = "\n\n", skipIfEmpty = true) { process(it) }
                        }
                    )
                }
            }
            append('}')
        }

        override fun visitCompanionBlock(companionBlock: KtCompanionBlock) {
            appendLine("companion {")
            withIndent {
                withSuffix("\n") {
                    appendCollection(companionBlock.declarations, separator = "\n\n", skipIfEmpty = true) { process(it) }
                }
            }

            append("}")
        }

        override fun visitEnumEntry(enumEntry: KtEnumEntry) {
            printDeclarationModifierList(enumEntry.modifierList)
            append(enumEntry.name?.quoteIfNeeded())
        }

        override fun visitNamedFunction(function: KtNamedFunction) {
            printDeclarationModifierList(function.modifierList)
            append("fun ")
            withSuffix(" ") { process(function.typeParameterList) }
            withSuffix(".") {
                function.receiverTypeReference?.let {
                    printTypeReference(it, position = TypeReferencePosition.DECLARATION_RECEIVER)
                }
            }

            append(function.name?.quoteIfNeeded())
            function.valueParameterList?.accept(this)
            withPrefix(": ") { process(function.typeReference) }

            withPrefix(" ") { process(function.typeConstraintList) }

            printBody(function)
        }

        fun printBody(declaration: KtDeclarationWithBody) {
            if (!declaration.hasBody()) {
                return
            }

            append(" { ")
            if (declaration.mayHaveContract()) {
                append(DECOMPILED_CONTRACT_STUB)
                append("; ")
            }

            append(DECOMPILED_CODE_COMMENT)
            append(" }")
        }

        override fun visitTypeAlias(typeAlias: KtTypeAlias) {
            printDeclarationModifierList(typeAlias.modifierList)
            append("typealias ")
            append(typeAlias.name?.quoteIfNeeded())
            typeAlias.typeParameterList?.accept(this)
            withPrefix(" ") { process(typeAlias.typeConstraintList) }
            withPrefix(" = ") { process(typeAlias.getTypeReference()) }
        }

        override fun visitConstructor(constructor: KtConstructor<*>) {
            if (constructor is KtSecondaryConstructor) {
                printDeclarationModifierList(constructor.modifierList)
            } else {
                // A primary constructor is printed on the same line as its class
                withSuffix(" ") { process(constructor.modifierList) }
            }

            append("constructor")
            constructor.valueParameterList?.accept(this)
            if (constructor is KtSecondaryConstructor) {
                append(" { ")
                append(DECOMPILED_CODE_COMMENT)
                append(" }")
            }
        }

        override fun visitTypeParameter(parameter: KtTypeParameter) {
            withSuffix(" ") { process(parameter.modifierList) }
            append(parameter.name?.quoteIfNeeded())
            withPrefix(" : ") { process(parameter.extendsBound) }
        }

        override fun visitTypeReference(typeReference: KtTypeReference) {
            printTypeReference(typeReference, position = TypeReferencePosition.REGULAR)
        }

        fun printTypeReference(typeReference: KtTypeReference, position: TypeReferencePosition) {
            append(renderer.renderTypeReference(typeReference, position))
        }

        override fun visitProperty(property: KtProperty) {
            printDeclarationModifierList(property.modifierList)

            if (property.isVar) {
                append("var ")
            } else {
                append("val ")
            }

            withSuffix(" ") { process(property.typeParameterList) }
            withSuffix(".") {
                property.receiverTypeReference?.let {
                    printTypeReference(it, position = TypeReferencePosition.DECLARATION_RECEIVER)
                }
            }

            append(property.name?.quoteIfNeeded())
            withPrefix(": ") { process(property.typeReference) }
            withPrefix(" ") { process(property.typeConstraintList) }

            val hasInitializerOrDelegate = hasPrinted {
                when {
                    property.hasDelegate() -> append(" by ")
                    property.hasInitializer() -> append(" = ")
                }
            }

            if (hasInitializerOrDelegate) {
                // A delegate has no stub to print from, unlike an initializer, whose value the metadata holds
                if (property.hasDelegate()) {
                    append(COMPILED_DEFAULT_INITIALIZER)
                } else {
                    property.initializer?.let { append(renderer.renderExpression(it)) }
                }
            } else if (!property.hasModifier(KtTokens.ABSTRACT_KEYWORD)) {
                append(" $DECOMPILED_CODE_COMMENT")
            }

            withIndent {
                appendCollection(property.accessors, prefix = "\n", separator = "\n", skipIfEmpty = true) {
                    process(it)
                }
            }
        }

        override fun visitPropertyAccessor(accessor: KtPropertyAccessor) {
            printDeclarationModifierList(accessor.modifierList)
            if (accessor.isGetter) {
                append("get")
            } else {
                append("set")
            }

            accessor.parameterList?.accept(this)
            withPrefix(": ") { process(accessor.typeReference) }
            printBody(accessor)
        }

        override fun visitParameterList(list: KtParameterList) {
            val parameters = list.parameters

            // A folded parameter also carries the modifiers, annotations and initializer of the property it declares,
            // so it is laid out the way that property would have been laid out in the class body
            if (parameters.none(KtParameter::hasValOrVar)) {
                appendCollection(parameters, prefix = "(", postfix = ")") { process(it) }
                return
            }

            appendLine("(")
            withIndent {
                appendCollection(parameters, separator = "\n") {
                    process(it)
                    appendLine(",")
                }
            }

            append(")")
        }

        override fun visitParameter(parameter: KtParameter) {
            if (parameter.hasValOrVar()) {
                printDeclarationModifierList(parameter.modifierList)
                append(if (parameter.isMutable) "var " else "val ")
            } else {
                withSuffix(" ") { process(parameter.modifierList) }
            }

            val name = parameter.name
            if (name != null) {
                append(name.quoteIfNeeded())
                append(": ")
                parameter.typeReference?.accept(this)
            } else {
                // A context parameter without a name is printed as its type
                parameter.typeReference?.let {
                    printTypeReference(it, position = TypeReferencePosition.CONTEXT_PARAMETER_WITHOUT_NAME)
                }
            }

            if (parameter.hasDefaultValue()) {
                withPrefix(" = ") { parameter.defaultValue?.let { append(renderer.renderExpression(it)) } }
            }
        }

        override fun visitTypeParameterList(list: KtTypeParameterList) {
            appendCollection(list.parameters, prefix = "<", postfix = ">") {
                process(it)
            }
        }

        override fun visitTypeConstraintList(list: KtTypeConstraintList) {
            append("where ")
            appendCollection(list.constraints, separator = ", ") {
                process(it)
            }
        }

        override fun visitTypeConstraint(constraint: KtTypeConstraint) {
            // There is no need to print annotations as they are prohibited in type constraints

            constraint.subjectTypeParameterName?.let { append(renderer.renderExpression(it)) }
            append(" : ")
            constraint.boundTypeReference?.accept(this)
        }

        override fun visitModifierList(list: KtModifierList) {
            appendBlocks(
                separator = " ",
                { printAnnotations(list) },
                { process(list.contextParameterList) },
                { printModifiers(list) },
            )
        }

        /**
         * Prints the modifier list of a declaration, unlike [visitModifierList] which is also used for types.
         *
         * Annotations are printed one per line: a compiled declaration may have a lot of them, and their arguments
         * are rendered with fully qualified names, so keeping everything on a single line makes the declaration
         * itself hard to spot.
         */
        fun printDeclarationModifierList(list: KtModifierList?) {
            if (list == null) return

            withSuffix("\n") {
                appendBlocks(
                    separator = "\n",
                    { printAnnotations(list, separator = "\n") },
                    { process(list.contextParameterList) },
                )
            }

            withSuffix(" ") { printModifiers(list) }
        }

        override fun visitContextParameterList(contextParameterList: KtContextParameterList) {
            appendCollection(contextParameterList.contextParameters, prefix = "context(", postfix = ")") {
                process(it)
            }
        }

        fun printAnnotations(container: KtAnnotationsContainer, separator: String = " ") {
            appendCollection(container.annotationEntries, separator = separator, skipIfEmpty = true) {
                process(it)
            }
        }

        override fun visitSuperTypeList(list: KtSuperTypeList) {
            appendCollection(list.entries) {
                process(it)
            }
        }

        override fun visitSuperTypeListEntry(specifier: KtSuperTypeListEntry) {
            specifier.typeReference?.accept(this)
        }

        override fun visitAnnotationEntry(annotationEntry: KtAnnotationEntry) {
            append(renderer.renderAnnotationEntry(annotationEntry))
        }

        override fun visitElement(element: PsiElement) {
            append("/* !${element::class.simpleName}! */")
            super.visitElement(element)
        }

        fun printModifiers(list: KtModifierList) {
            append(renderer.renderModifiers(list))
        }
    }

    // Psi for files is not guaranteed to present as it has to be set explicitly (see PsiFileStubImpl)
    // On the other side, declarations build psi on demand, so they can be used directly to simplify the logic
    val declarations = fileStub.getChildrenByType(KtFile.FILE_DECLARATION_TYPES, KtDeclaration.ARRAY_FACTORY).asList()
    appendCollection(declarations, separator = "\n\n", postfix = "\n", skipIfEmpty = true) {
        it.accept(visitor)
    }
}

/**
 * Adds the platform type and type alias comments from the stubs of compiled types: the PSI of the types doesn't hold them.
 */
private object DecompiledTypeDecorator : KtStubPsiRenderer.TypeDecorator {
    override fun requiresParentheses(unionType: KtUnionType): Boolean {
        val unionTypeStub = unionType.unionTypeStub ?: return false
        return unionTypeStub.upperBound != null || unionTypeStub.abbreviatedType != null
    }

    override fun appendSuffix(builder: StringBuilder, typeElement: KtTypeElement) {
        val isFlexible = when (typeElement) {
            is KtUserType -> (typeElement.stub as? KotlinUserTypeStubImpl)?.upperBound != null
            is KtUnionType -> typeElement.unionTypeStub?.upperBound != null
            else -> false
        }

        if (isFlexible) {
            builder.append(' ')
            builder.append(FLEXIBLE_TYPE_COMMENT)
        }
    }

    override fun appendTrailer(builder: StringBuilder, typeElement: KtTypeElement) {
        val abbreviatedType = when (typeElement) {
            is KtUserType -> (typeElement.stub as? KotlinUserTypeStubImpl)?.abbreviatedType
            is KtFunctionType -> (typeElement.stub as? KotlinFunctionTypeStubImpl)?.abbreviatedType
            is KtUnionType -> typeElement.unionTypeStub?.abbreviatedType
            else -> null
        }

        abbreviatedType?.let { builder.appendAbbreviatedType(it) }
    }

    private fun StringBuilder.appendAbbreviatedType(type: KotlinTypeBean) {
        append(" /* from: ")
        appendKotlinTypeBean(type)
        append(" */")
    }

    private fun StringBuilder.appendFqName(fqName: FqName) {
        if (fqName.isRoot) return

        if (!fqName.parent().isRoot) {
            appendFqName(fqName.parent())
            append('.')
        }

        append(fqName.shortName().asString().quoteIfNeeded())
    }

    private fun StringBuilder.appendClassId(classId: ClassId) {
        if (!classId.packageFqName.isRoot) {
            appendFqName(classId.packageFqName)
            append('.')
        }

        appendFqName(classId.relativeClassName)
    }

    private fun StringBuilder.appendKotlinTypeBean(bean: KotlinTypeBean) {
        when (bean) {
            is KotlinClassTypeBean -> {
                appendClassId(bean.classId)

                val arguments = bean.arguments
                if (arguments.isNotEmpty()) {
                    append('<')
                    for ([index, argument] in arguments.withIndex()) {
                        if (index > 0) {
                            append(", ")
                        }

                        val projection = argument.projectionKind.token?.value
                        if (projection != null) {
                            append(projection)
                        }

                        argument.type?.let {
                            if (projection != null) {
                                append(' ')
                            }

                            appendKotlinTypeBean(it)
                        }
                    }

                    append('>')
                }

                if (bean.nullable) {
                    append('?')
                }

                bean.abbreviatedType?.let { appendAbbreviatedType(it) }
            }

            is KotlinTypeParameterTypeBean -> {
                append(bean.typeParameterName.quoteIfNeeded())
                if (bean.nullable) {
                    append('?')
                }

                if (bean.definitelyNotNull) {
                    append(" & Any")
                }
            }

            is KotlinFlexibleTypeBean -> {
                appendKotlinTypeBean(bean.lowerBound)
                append(" .. ")
                appendKotlinTypeBean(bean.upperBound)
            }

            is KotlinUnionTypeBean -> {
                val abbreviatedType = bean.abbreviatedType
                if (abbreviatedType != null) {
                    append('(')
                }

                appendKotlinTypeBean(bean.primaryType)
                for (errorType in bean.errorTypes) {
                    append(" | ")
                    appendKotlinTypeBean(errorType)
                }

                if (abbreviatedType != null) {
                    append(')')
                    appendAbbreviatedType(abbreviatedType)
                }
            }
        }
    }
}

private val KtUnionType.unionTypeStub: KotlinUnionTypeStubImpl?
    get() = (this as StubBasedPsiElement<*>).stub as? KotlinUnionTypeStubImpl
