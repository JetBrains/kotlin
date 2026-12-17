/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.rendering

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.rendering.*
import org.jetbrains.kotlin.analysis.api.scopes.declaredMemberScope
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.classId
import org.jetbrains.kotlin.analysis.api.types.expandedSymbol
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.name.StandardClassIds

internal fun KaRendererBuilder.pushClassifierRenderers() {
    push(NamedClassRenderer)
    push(AnonymousObjectRenderer)
    push(TypeAliasRenderer)
    push(PrimaryConstructorRenderer)
    push(ClassAnnotationsRenderer)
    push(SupertypeListRenderer)
    push(SupertypeRenderer)
    push(ClassBodyRenderer)
    push(EnumEntryRenderer)
}

private object NamedClassRenderer : KaPieceRenderer<KaNamedClassSymbol>(KaPiece.NamedClass) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaNamedClassSymbol, next: () -> Unit): Boolean {
        render(value, KaPiece.ClassAnnotations)
        render(value, KaPiece.SymbolModifiers)

        val classKeyword = when (value.classKind) {
            KaClassKind.INTERFACE -> KtTokens.INTERFACE_KEYWORD
            KaClassKind.OBJECT, KaClassKind.COMPANION_OBJECT -> KtTokens.OBJECT_KEYWORD
            else -> KtTokens.CLASS_KEYWORD
        }
        output.keyword(classKeyword, trailingSpace = false)

        val isDefaultCompanion = value.classKind == KaClassKind.COMPANION_OBJECT &&
                value.name == SpecialNames.DEFAULT_NAME_FOR_COMPANION_OBJECT

        if (!isDefaultCompanion) {
            output.space()
            render(value, KaPiece.SymbolName)
        }

        if (value.typeParameters.isNotEmpty()) {
            render(value, KaPiece.TypeParameterList)
        }

        if (context.valueFor(KaRenderingOption.PrimaryConstructorInClassHeader)) {
            value.primaryConstructor?.let { render(it, KaPiece.PrimaryConstructor) }
        }

        render(value, KaPiece.WhereClause)
        render(value, KaPiece.SupertypeList)
        render(value, KaPiece.ClassBody)

        return true
    }
}

context(session: KaSession)
private val KaClassSymbol.primaryConstructor: KaConstructorSymbol?
    get() = declaredMemberScope.constructors.firstOrNull { it.isPrimary }

private object AnonymousObjectRenderer : KaPieceRenderer<KaAnonymousObjectSymbol>(KaPiece.AnonymousObject) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaAnonymousObjectSymbol, next: () -> Unit): Boolean {
        output.keyword(KtTokens.OBJECT_KEYWORD, trailingSpace = false)
        render(value, KaPiece.SupertypeList)
        render(value, KaPiece.ClassBody)
        return true
    }
}

private object TypeAliasRenderer : KaPieceRenderer<KaTypeAliasSymbol>(KaPiece.TypeAlias) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaTypeAliasSymbol, next: () -> Unit): Boolean {
        render(value to null, KaPiece.Annotations)
        render(value, KaPiece.SymbolModifiers)
        output.keyword(KtTokens.TYPE_ALIAS_KEYWORD)
        render(value, KaPiece.SymbolName)

        if (value.typeParameters.isNotEmpty()) {
            render(value, KaPiece.TypeParameterList)
        }

        output.space().punctuation("=").space()
        render(value.expandedType, KaPiece.Type)

        return true
    }
}

private object ClassAnnotationsRenderer : KaPieceRenderer<KaNamedClassSymbol>(KaPiece.ClassAnnotations) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaNamedClassSymbol, next: () -> Unit): Boolean {
        render(value to null, KaPiece.Annotations)
        return true
    }
}


private object SupertypeListRenderer : KaPieceRenderer<KaClassSymbol>(KaPiece.SupertypeList) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaClassSymbol, next: () -> Unit): Boolean {
        val superTypes = value.superTypes.filter { !it.isImplicitSupertypeOf(value) }
        if (superTypes.isNotEmpty()) {
            output.space().punctuation(":").space()
            superTypes.forEachIndexed { index, superType ->
                if (index > 0) output.punctuation(",").space()
                render(superType to value, KaPiece.Supertype)
            }
        }

        return true
    }

    context(session: KaSession)
    private fun KaType.isImplicitSupertypeOf(classSymbol: KaClassSymbol): Boolean {
        return when (classId) {
            StandardClassIds.Any, StandardClassIds.Enum, StandardClassIds.Annotation -> true
            StandardClassIds.RichError -> classSymbol is KaNamedClassSymbol && classSymbol.isRichError
            else -> false
        }
    }
}

private object SupertypeRenderer : KaPieceRenderer<Pair<KaType, KaClassSymbol>>(KaPiece.Supertype) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: Pair<KaType, KaClassSymbol>, next: () -> Unit): Boolean {
        val [type, classSymbol] = value
        render(type, KaPiece.Type)

        // A class supertype is rendered with constructor-call syntax, e.g. `Base()`; interfaces are not.
        if (type.expandedSymbol?.classKind?.isClass == true && isSuperclassConstructorCalledInHeader(classSymbol)) {
            output.punctuation("(")
            output.punctuation(")")
        }
        return true
    }

    /**
     * Whether [classSymbol] calls the superclass constructor in its header, as in `class Foo : Base()`. Otherwise, the constructor is
     * called by the secondary constructors, or not at all.
     */
    context(session: KaSession, context: KaRenderingContext)
    private fun isSuperclassConstructorCalledInHeader(classSymbol: KaClassSymbol): Boolean {
        // Neither an `expect` class nor an external one can call a constructor.
        if (classSymbol.isExpect || classSymbol.isExternal) return false

        // An object cannot declare a constructor, so its header is the only place for the call.
        if (classSymbol.classKind.isObject) return true

        val primaryConstructor = classSymbol.primaryConstructor ?: return false

        // A primary constructor which is rendered as a class body member takes the call with it, unlike an implicit one, which is not
        // rendered at all.
        return context.valueFor(KaRenderingOption.PrimaryConstructorInClassHeader) ||
                primaryConstructor !in context.valueFor(KaRenderingOption.ClassMembers)(classSymbol)
    }
}

private object ClassBodyRenderer : KaPieceRenderer<KaClassSymbol>(KaPiece.ClassBody) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaClassSymbol, next: () -> Unit): Boolean {
        val ordering = context.valueFor(KaRenderingOption.ClassMemberOrdering)

        val members = context.valueFor(KaRenderingOption.ClassMembers)(value)
            .sortedWith { first, second -> ordering(first, second) }

        if (members.isEmpty()) {
            return true
        }

        output.space()

        output.group(KaPiece.Symbol) {
            output.punctuation("{")

            output.withIndent {
                val enumEntries = members.filterIsInstance<KaEnumEntrySymbol>()
                val otherMembers = members.filter { it !is KaEnumEntrySymbol }

                enumEntries.forEachIndexed { index, entry ->
                    output.newLine()
                    render(entry, KaPiece.Symbol)
                    when {
                        index < enumEntries.lastIndex -> output.punctuation(",")
                        otherMembers.isNotEmpty() -> output.punctuation(";")
                    }
                }

                var afterOtherContent = enumEntries.isNotEmpty()
                for (run in otherMembers.splitIntoRuns { it.isCompanionBlockMember }) {
                    if (run.first().isCompanionBlockMember) {
                        renderLineBreak(afterOtherContent)
                        output.keyword(KtTokens.COMPANION_KEYWORD)
                        output.punctuation("{")
                        output.withIndent {
                            renderMembers(run, afterOtherContent = false)
                        }
                        output.newLine()
                        output.punctuation("}")
                    } else {
                        renderMembers(run, afterOtherContent)
                    }
                    afterOtherContent = true
                }
            }

            output.newLine()
            output.punctuation("}")
        }

        return true
    }

    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    private fun renderMembers(members: List<KaSymbol>, afterOtherContent: Boolean) {
        members.forEachIndexed { index, member ->
            renderLineBreak(afterOtherContent = afterOtherContent || index > 0)
            render(member, KaPiece.Symbol)
        }
    }

    /**
     * Starts a new line for the next member, after an empty line if [afterOtherContent] and the
     * [ExtraLineBetweenMembers][KaRenderingOption.ExtraLineBetweenMembers] option is enabled.
     */
    context(context: KaRenderingContext, output: KaRenderingOutput)
    private fun renderLineBreak(afterOtherContent: Boolean) {
        if (afterOtherContent && context.valueFor(KaRenderingOption.ExtraLineBetweenMembers)) {
            output.newLine()
        }
        output.newLine()
    }
}

/** Whether the member is rendered in a `companion { }` block of its class. Enum entries are filtered out before the check. */
private val KaSymbol.isCompanionBlockMember: Boolean
    get() = this is KaCallableSymbol && isCompanion

/**
 * Splits the list into runs of consecutive elements with the same [key], e.g., the members of each `companion { }` block and the members
 * between them.
 */
private inline fun <T> List<T>.splitIntoRuns(key: (T) -> Boolean): List<List<T>> = buildList<MutableList<T>> {
    for (element in this@splitIntoRuns) {
        val previousRun = lastOrNull()
        if (previousRun == null || key(previousRun.last()) != key(element)) {
            add(mutableListOf())
        }
        last().add(element)
    }
}

private object PrimaryConstructorRenderer : KaPieceRenderer<KaConstructorSymbol>(KaPiece.PrimaryConstructor) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaConstructorSymbol, next: () -> Unit): Boolean {
        val separatedOutput = SpaceSeparatedOutput(output)
        context.render(value to null, KaPiece.Annotations, separatedOutput)
        context.render(value, KaPiece.SymbolModifiers, separatedOutput)

        val hasConstructorKeyword = separatedOutput.hasText
        if (hasConstructorKeyword) {
            output.keyword(KtTokens.CONSTRUCTOR_KEYWORD, trailingSpace = false)
        }

        if (hasConstructorKeyword || value.valueParameters.isNotEmpty() || requiresValueParameterList(value)) {
            render(value, KaPiece.ValueParameterList)
        }

        return true
    }

    context(session: KaSession)
    private fun requiresValueParameterList(constructor: KaConstructorSymbol): Boolean {
        val containingClass = constructor.containingDeclaration as? KaClassSymbol ?: return false
        return containingClass.isExpect || containingClass.declaredMemberScope.constructors.any { !it.isPrimary }
    }

    private class SpaceSeparatedOutput(delegate: KaRenderingOutput) : DelegatingRenderingOutput(delegate) {
        var hasText: Boolean = false
            private set

        private fun beforeText() {
            if (!hasText) {
                hasText = true
                delegate.space()
            }
        }

        override fun append(text: String, attributes: Set<KaTextAttribute>): KaRenderingOutput {
            if (text.isNotEmpty()) beforeText()
            return super.append(text, attributes)
        }

        override fun space(): KaRenderingOutput {
            // A space before the first text is redundant with the separating one.
            return if (hasText) super.space() else this
        }

        override fun newLine(): KaRenderingOutput {
            // A line break separates on its own.
            hasText = true
            return super.newLine()
        }
    }
}

private object EnumEntryRenderer : KaPieceRenderer<KaEnumEntrySymbol>(KaPiece.EnumEntry) {
    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
    override fun render(value: KaEnumEntrySymbol, next: () -> Unit): Boolean {
        render(value to null, KaPiece.Annotations)
        render(value, KaPiece.SymbolModifiers)
        render(value, KaPiece.SymbolName)

        // Render the anonymous object body of the entry, e.g. `ENTRY { override fun foo() }`.
        value.initializer?.let { initializer ->
            render(initializer, KaPiece.ClassBody)
        }

        return true
    }
}
