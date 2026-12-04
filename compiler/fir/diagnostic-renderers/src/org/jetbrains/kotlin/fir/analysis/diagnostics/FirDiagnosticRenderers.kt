/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.analysis.diagnostics

import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.diagnostics.DiagnosticContext
import org.jetbrains.kotlin.diagnostics.KtDiagnosticRenderers
import org.jetbrains.kotlin.diagnostics.WhenMissingCase
import org.jetbrains.kotlin.diagnostics.rendering.*
import org.jetbrains.kotlin.fir.FirModuleData
import org.jetbrains.kotlin.fir.SessionHolder
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirAdaptiveTypeRenderingKey.renderTypeParameterOrigin
import org.jetbrains.kotlin.fir.containingClassLookupTag
import org.jetbrains.kotlin.fir.declarations.FirAnonymousFunction
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirEnumEntry
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.FirPropertyAccessor
import org.jetbrains.kotlin.fir.declarations.isJavaOrEnhancement
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.UnsafeExpressionUtility
import org.jetbrains.kotlin.fir.expressions.toReferenceUnsafe
import org.jetbrains.kotlin.fir.expressions.unwrapSmartcastExpression
import org.jetbrains.kotlin.fir.packageFqName
import org.jetbrains.kotlin.fir.references.FirNamedReference
import org.jetbrains.kotlin.fir.references.FirSuperReference
import org.jetbrains.kotlin.fir.references.FirThisReference
import org.jetbrains.kotlin.fir.renderer.*
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeReceiverInfo
import org.jetbrains.kotlin.fir.types.ConeUnionType
import org.jetbrains.kotlin.fir.types.canBeNull
import org.jetbrains.kotlin.fir.types.hasError
import org.jetbrains.kotlin.metadata.deserialization.VersionRequirement
import org.jetbrains.kotlin.mpp.DeclarationSymbolMarker
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.render
import org.jetbrains.kotlin.resolve.ReturnValueStatus
import java.text.MessageFormat

@Suppress("NO_EXPLICIT_RETURN_TYPE_IN_API_MODE_WARNING")
object FirDiagnosticRenderers {
    object DiagnosticStaticPolicy : FirModifierRenderer.StaticPolicy {
        override fun renderStatic(memberDeclaration: FirDeclaration): String? {
            if (memberDeclaration is FirEnumEntry) return null
            return if (memberDeclaration.isJavaOrEnhancement) "static" else "companion"
        }
    }

    val SYMBOL: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = symbolRenderer(
        modifierRenderer = { FirPartialModifierRenderer(DiagnosticStaticPolicy) }
    )

    val OPTIONAL_SYMBOL_NAME_OF: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>?> = Renderer { symbol: FirBasedSymbol<*>? ->
        when (symbol) {
            is FirValueParameterSymbol -> " value parameter '${symbol.name}' of"
            else -> ""
        }
    }

    val SYMBOL_WITH_ALL_MODIFIERS: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = symbolRenderer()

    @OptIn(SymbolInternals::class)
    private fun symbolRenderer(
        modifierRenderer: () -> FirModifierRenderer? = { FirAllModifierRenderer(DiagnosticStaticPolicy) },
    ) = Renderer { symbol: FirBasedSymbol<*> ->
        when (symbol) {
            is FirClassLikeSymbol, is FirCallableSymbol -> FirRenderer(
                typeRenderer = ConeTypeRendererForReadability { ConeIdShortRenderer() },
                idRenderer = ConeIdShortRenderer(),
                classMemberRenderer = FirNoClassMemberRenderer(),
                bodyRenderer = null,
                propertyAccessorRenderer = null,
                callArgumentsRenderer = FirCallNoArgumentsRenderer(),
                modifierRenderer = modifierRenderer(),
                callableSignatureRenderer = FirCallableSignatureRendererForReadability(),
                declarationRenderer = FirDeclarationRenderer("local "),
                contractRenderer = null,
                annotationRenderer = null,
                lineBreakAfterContextParameters = false,
                renderFieldAnnotationSeparately = false,
            ).renderElementAsString(symbol.fir, trim = true)
            is FirTypeParameterSymbol -> symbol.name.asString()
            else -> "???"
        }
    }

    @OptIn(SymbolInternals::class)
    val SYMBOL_WITH_LOCATION: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<DeclarationSymbolMarker> = Renderer { symbol: DeclarationSymbolMarker ->
        when (symbol) {
            is FirClassLikeSymbol<*>, is FirCallableSymbol<*> -> {
                val elementRender = FirRenderer(
                    typeRenderer = ConeTypeRendererForReadability { ConeIdShortRenderer() },
                    idRenderer = ConeIdShortRenderer(),
                    classMemberRenderer = FirNoClassMemberRenderer(),
                    bodyRenderer = null,
                    propertyAccessorRenderer = null,
                    callArgumentsRenderer = FirCallNoArgumentsRenderer(),
                    modifierRenderer = FirPartialModifierRenderer(DiagnosticStaticPolicy),
                    callableSignatureRenderer = FirCallableSignatureRendererForReadability(),
                    declarationRenderer = FirDeclarationRenderer("local ", renderVerboseAccessors = true),
                    contractRenderer = null,
                    annotationRenderer = null,
                    lineBreakAfterContextParameters = false,
                    renderFieldAnnotationSeparately = false,
                ).renderElementAsString(symbol.fir, trim = true)
                val packageName = if (symbol.packageFqName().isRoot) "root package" else symbol.packageFqName().render()
                val moduleName = symbol.moduleData.name

                "$elementRender defined in $packageName in module $moduleName"
            }
            is FirTypeParameterSymbol -> symbol.name.asString()
            else -> ""
        }
    }

    @OptIn(SymbolInternals::class)
    val TYPE_PARAMETER_OWNER_SYMBOL: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = Renderer { symbol: FirBasedSymbol<*> ->
        when (symbol) {
            is FirClassLikeSymbol, is FirCallableSymbol -> FirRenderer(
                typeRenderer = ConeTypeRendererForReadability { ConeIdShortRenderer() },
                idRenderer = ConeIdShortRenderer(),
                classMemberRenderer = FirNoClassMemberRenderer(),
                bodyRenderer = null,
                propertyAccessorRenderer = null,
                callArgumentsRenderer = FirCallNoArgumentsRenderer(),
                modifierRenderer = null,
                callableSignatureRenderer = null,
                declarationRenderer = FirDeclarationRenderer("local "),
                annotationRenderer = null,
                contractRenderer = null,
                supertypeRenderer = null,
                lineBreakAfterContextParameters = false,
                renderFieldAnnotationSeparately = false,
            ).renderElementAsString(symbol.fir, trim = true)
            is FirTypeParameterSymbol -> symbol.name.asString()
            else -> "???"
        }
    }

    /**
     * Adds a line break before the list, then prints one symbol per line.
     */
    val SYMBOLS_ON_NEXT_LINES: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<Collection<FirBasedSymbol<*>>> = CommonRenderers.onNextLines(SYMBOL)

    /**
     * Prepends [singular] or [plural] depending on the elements count.
     */
    fun <Q> prefix(
        singular: String,
        plural: String,
        renderer: ContextIndependentParameterRenderer<Collection<Q>>,
    ): ContextIndependentParameterRenderer<Collection<Q>> {
        return Renderer { elements ->
            val decoration = if (elements.size == 1) singular else plural
            decoration + renderer.render(elements)
        }
    }

    fun <Q> formatted(message: String, renderer: DiagnosticParameterRenderer<Q>): DiagnosticParameterRenderer<Q> =
        ContextDependentRenderer { value, context ->
            MessageFormat(message).format(arrayOf(renderer.render(value, context)))
        }

    fun <Q : Any> emptyStringIfNullOr(renderer: DiagnosticParameterRenderer<Q>): DiagnosticParameterRenderer<Q?> =
        ContextDependentRenderer { value, context ->
            value?.let { renderer.render(it, context) } ?: ""
        }

    /**
     * Formats the formatted [message] if the value is not `null`.
     * Returns an empty string otherwise.
     */
    fun <Q : Any> suggestIfNotNull(message: String, renderer: DiagnosticParameterRenderer<Q>): DiagnosticParameterRenderer<Q?> =
        emptyStringIfNullOr(formatted(message, renderer))

    val SYMBOLS_ON_NEWLINE_WITH_INDENT = object : ContextIndependentParameterRenderer<Collection<FirCallableSymbol<*>>> {
        private val mode = MultiplatformDiagnosticRenderingMode()

        override fun render(obj: Collection<FirCallableSymbol<*>>): String {
            return buildString {
                for (symbol in obj) {
                    mode.newLine(this)
                    mode.renderSymbol(this, symbol, "")
                }
            }
        }
    }

    val CALLABLE_FQ_NAME: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol<*>> = Renderer { symbol: FirCallableSymbol<*> ->
        val origin = symbol.containingClassLookupTag()?.classId?.asFqNameString()
        SYMBOL.render(symbol) + origin?.let { ", defined in $it" }.orEmpty()
    }

    val CALLABLES_FQ_NAMES = object : ContextIndependentParameterRenderer<Collection<FirCallableSymbol<*>>> {
        override fun render(obj: Collection<FirCallableSymbol<*>>) = "\n" + obj.joinToString("\n") { symbol ->
            INDENTATION_UNIT + CALLABLE_FQ_NAME.render(symbol)
        } + "\n"
    }

    val RENDER_COLLECTION_OF_TYPES: org.jetbrains.kotlin.diagnostics.rendering.DiagnosticParameterRenderer<Collection<ConeKotlinType>> = ContextDependentRenderer { types: Collection<ConeKotlinType>, ctx ->
        types.joinToString(separator = ", ") { type ->
            RENDER_TYPE.render(type, ctx)
        }
    }

    val CALLEE_NAME: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirExpression> = Renderer { element: FirExpression ->
        @OptIn(UnsafeExpressionUtility::class)
        when (val reference = element.unwrapSmartcastExpression().toReferenceUnsafe()) {
            is FirNamedReference -> reference.name.asString()
            is FirThisReference -> "this"
            is FirSuperReference -> "super"
            else -> "???"
        }
    }

    val VARIABLE_NAME: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirVariableSymbol<*>> = Renderer { symbol: FirVariableSymbol<*> ->
        symbol.name.asString()
    }

    val DECLARATION_NAME: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = Renderer { symbol: FirBasedSymbol<*> ->
        when (symbol) {
            is FirCallableSymbol<*> -> symbol.name.asString()
            is FirClassLikeSymbol<*> -> symbol.classId.shortClassName.asString()
            is FirTypeParameterSymbol -> symbol.name.asString()
            else -> return@Renderer "???"
        }
    }

    val IN_FUNCTION: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirFunction> = Renderer { declaration: FirFunction ->
        when (declaration) {
            is FirAnonymousFunction -> when {
                declaration.isLambda -> " in lambda"
                else -> " in anonymous function"
            }
            is FirPropertyAccessor -> (if (declaration.isGetter) " in the getter" else " in the setter") +
                    " of property '" + DECLARATION_NAME.render(declaration.propertySymbol) + "'"
            else -> " in function '" + DECLARATION_NAME.render(declaration.symbol) + "'"
        }
    }

    val OPTIONAL_CONSTRUCTOR_SUGGESTION: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol?> = Renderer { symbol: FirConstructorSymbol? ->
        if (symbol == null) return@Renderer ""

        buildString {
            append(" Did you intend to call the constructor '")
            append(symbol.name.asString())
            append("(")
            if (symbol.valueParameterSymbols.isNotEmpty()) {
                append("...")
            }
            append(")'?")
        }
    }

    val DECLARATION_FQ_NAME: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = Renderer { symbol: FirBasedSymbol<*> ->
        when (symbol) {
            is FirCallableSymbol<*> -> symbol.name.asString()
            is FirClassLikeSymbol<*> -> symbol.classId.asFqNameString()
            else -> return@Renderer "???"
        }
    }

    val RENDER_CLASS_OR_OBJECT_QUOTED: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol<*>> = Renderer { classSymbol: FirClassSymbol<*> ->
        val name = classSymbol.classId.relativeClassName.asString()
        val classOrObject = when (classSymbol.classKind) {
            ClassKind.OBJECT -> "Object"
            ClassKind.INTERFACE -> "Interface"
            else -> "Class"
        }
        "$classOrObject '$name'"
    }

    val TYPE_PARAMETER_NAME: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirTypeParameterSymbol> = Renderer { symbol: FirTypeParameterSymbol ->
        buildString {
            append("'")
            append(symbol.name.asString())
            append("'")
            renderTypeParameterOrigin(symbol)
        }
    }

    val RENDER_ENUM_ENTRY_QUOTED: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirEnumEntrySymbol> = Renderer { enumEntry: FirEnumEntrySymbol ->
        var name = enumEntry.callableId.callableName.asString()
        enumEntry.callableId.classId?.let {
            name = "${it.shortClassName.asString()}.$name"
        }
        "Enum entry '$name'"
    }

    fun RENDER_CLASS_OR_OBJECT(quoted: Boolean, name: (ClassId) -> String): org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol<*>> = Renderer { firClassLike: FirClassLikeSymbol<*> ->
        val name = name(firClassLike.classId)
        val prefix = when (firClassLike) {
            is FirTypeAliasSymbol -> "typealias"
            is FirRegularClassSymbol -> {
                when {
                    firClassLike.isCompanion -> "companion object"
                    firClassLike.isInterface -> "interface"
                    firClassLike.isEnumClass -> "enum class"
                    firClassLike.isFromEnumClass -> "enum entry"
                    firClassLike.isLocal -> "object"
                    else -> "class"
                }
            }
            else -> AssertionError("Unexpected class: $firClassLike")
        }
        if (quoted) "$prefix '$name'" else "$prefix $name"
    }

    val RENDER_CLASS_OR_OBJECT_NAME_QUOTED: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol<*>> =
        RENDER_CLASS_OR_OBJECT(quoted = true) { classId -> classId.relativeClassName.shortName().asString() }

    val STAR_PROJECTED_CLASS: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<org.jetbrains.kotlin.fir.symbols.impl.FirClassLikeSymbol<*>> = Renderer { symbol: FirClassLikeSymbol<*> ->
        val list = buildList {
            var current: FirClassLikeSymbol<*>? = symbol
            var requiresParameters = true
            while (current != null) {
                add(buildString {
                    append(current.classId.shortClassName)

                    val parameterCount = current.ownTypeParameterSymbols.size
                    if (requiresParameters && parameterCount > 0) {
                        append("<")
                        Array(parameterCount) { "*" }.joinTo(this, ", ")
                        append(">")
                    }
                })

                requiresParameters = current.isInner
                current = current.getContainingClassSymbol()
            }
        }
        list.reversed().joinToString(".")
    }

    val RENDER_TYPE: org.jetbrains.kotlin.diagnostics.rendering.DiagnosticParameterRenderer<ConeKotlinType> = ContextDependentRenderer { t: ConeKotlinType, ctx ->
        // TODO, KT-59811: need a way to tune granuality, e.g., without parameter names in functional types.
        ctx[FirAdaptiveTypeRenderingKey].getValue(t)
    }

    val OPTIONAL_OF_TYPE: org.jetbrains.kotlin.diagnostics.rendering.DiagnosticParameterRenderer<ConeKotlinType?> = ContextDependentRenderer { t: ConeKotlinType?, ctx ->
        when (t) {
            null -> ""
            else -> " of type '" + RENDER_TYPE.render(t, ctx) + "'"
        }
    }

    fun renderOptionalSource(s: KtSourceElement?): String? {
        val text = s?.text?.toString() ?: return null
        val lines = text.lines()
        val summary = when {
            lines.size == 1 -> text
            else -> lines.first() + " ... " + lines.last().replace(INDENT_WHITESPACE, "")
        }
        return when {
            summary.length < EXPRESSION_RENDERING_LIMIT -> "'$summary'"
            else -> null
        }
    }

    val OPTIONAL_FOR_EXPRESSION: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<KtSourceElement?> = Renderer { s: KtSourceElement? ->
        renderOptionalSource(s)?.let { " for expression $it" } ?: ""
    }

    val RENDER_OPTIONAL_EXPRESSION: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirExpression?> = Renderer { e: FirExpression? ->
        e?.source?.takeIf { it.kind == KtRealSourceElementKind }
            ?.let(::renderOptionalSource)
            ?.let { " $it" }
            ?: ""
    }

    private val INDENT_WHITESPACE = """^\s+""".toRegex()
    private const val EXPRESSION_RENDERING_LIMIT = 50

    val RENDER_FQ_NAME_WITH_PREFIX: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = Renderer { symbol: FirBasedSymbol<*> ->
        when (symbol) {
            is FirCallableSymbol<*> -> CALLABLE_FQ_NAME.render(symbol)
            is FirClassLikeSymbol<*> -> RENDER_CLASS_OR_OBJECT(quoted = false) { classId -> classId.asFqNameString() }.render(symbol)
            else -> return@Renderer "???"
        }
    }

    // TODO: properly implement
    val RENDER_TYPE_WITH_ANNOTATIONS: org.jetbrains.kotlin.diagnostics.rendering.DiagnosticParameterRenderer<ConeKotlinType> = RENDER_TYPE

    private const val WHEN_MISSING_LIMIT = 7

    val WHEN_MISSING_CASES: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<List<WhenMissingCase>> = Renderer { missingCases: List<WhenMissingCase> ->
        if (missingCases.singleOrNull() == WhenMissingCase.Unknown) {
            "an 'else' branch"
        } else {
            val list = missingCases.joinToString(", ", limit = WHEN_MISSING_LIMIT) { "'$it'" }
            val branches = if (missingCases.size > 1) "branches" else "branch"
            "the $list $branches or an 'else' branch"
        }
    }

    val MODULE_DATA: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirModuleData> = Renderer<FirModuleData> {
        "module ${it.name}"
    }

    val NAME_OF_CONTAINING_DECLARATION_OR_FILE: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<CallableId> = Renderer { symbol: CallableId ->
        NAME_OF_DECLARATION_OR_FILE.render(symbol.classId)
    }

    val NAME_OF_DECLARATION_OR_FILE: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<ClassId?> = Renderer { classId: ClassId? ->
        if (classId == null) {
            "file"
        } else {
            "'${classId.asFqNameString()}'"
        }
    }

    val FUNCTIONAL_TYPE_KIND: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FunctionTypeKind> = Renderer { kind: FunctionTypeKind ->
        kind.prefixForTypeRender ?: kind.classNamePrefix
    }

    val FUNCTIONAL_TYPE_KINDS: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<Collection<FunctionTypeKind>> = KtDiagnosticRenderers.COLLECTION(FUNCTIONAL_TYPE_KIND)

    val REQUIRE_KOTLIN_VERSION: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<VersionRequirement.Version> = Renderer { version: VersionRequirement.Version ->
        if (version == VersionRequirement.Version.INFINITY) "" else " is only available since Kotlin ${version.asString()} and"
    }

    val OPTIONAL_SENTENCE: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<String?> = Renderer { it: String? ->
        if (!it.isNullOrBlank()) {
            buildString {
                append(" ")
                append(it.trim())
                if (!endsWith(".")) {
                    append(".")
                }
            }
        } else {
            ""
        }
    }

    val FOR_OPTIONAL_OPERATOR: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<String?> = Renderer { it: String? ->
        if (!it.isNullOrBlank()) " for operator '$it'" else ""
    }

    val FOR_OPTIONAL_RECEIVER: org.jetbrains.kotlin.diagnostics.rendering.DiagnosticParameterRenderer<ConeReceiverInfo?> = ContextDependentRenderer { receiverInfo: ConeReceiverInfo?, ctx ->
        if (receiverInfo == null || receiverInfo.type.hasError()) return@ContextDependentRenderer ""
        buildString {
            if (receiverInfo.couldBePositionalDestructuring) {
                append(" for name-based destructuring")
            }
            append(" on receiver of type '")
            append(RENDER_TYPE.render(receiverInfo.type, ctx))
            append("'")

            if (receiverInfo.couldBePositionalDestructuring) {
                append(". To use positional destructuring, use the 'val [...] = ...' syntax")
            }
        }
    }

    val OF_OPTIONAL_NAME: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<Name?> = Renderer { name: Name? ->
        name?.asString()?.takeIf { it.isNotBlank() }?.let { " of '$it'" } ?: ""
    }

    val IGNORABILITY_STATUS: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<ReturnValueStatus> = Renderer { status: ReturnValueStatus ->
        when (status) {
            ReturnValueStatus.MustUse -> "must-use"
            ReturnValueStatus.ExplicitlyIgnorable -> "ignorable"
            ReturnValueStatus.Unspecified -> "unspecified (implicitly ignorable)"
        }
    }

    val SYMBOL_WITH_CONTAINING_DECLARATION: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = Renderer { symbol: FirBasedSymbol<*> ->
        val containingClassId = when (symbol) {
            is FirCallableSymbol<*> -> symbol.callableId?.classId
            is FirTypeParameterSymbol -> (symbol.containingDeclarationSymbol as? FirClassLikeSymbol<*>)?.classId
            else -> null
        } ?: return@Renderer "'${SYMBOL.render(symbol)}'"
        "'${SYMBOL.render(symbol)}' defined in ${NAME_OF_DECLARATION_OR_FILE.render(containingClassId)}"
    }

    val SYMBOL_KIND: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<FirBasedSymbol<*>> = Renderer { symbol: FirBasedSymbol<*> ->
        when (symbol) {
            is FirPropertyAccessorSymbol -> "property accessor"
            is FirConstructorSymbol -> "constructor"
            is FirFunctionSymbol -> "function"
            is FirPropertySymbol -> "property"
            is FirBackingFieldSymbol -> "backing field"
            is FirDelegateFieldSymbol -> "delegate field"
            is FirEnumEntrySymbol -> "enum entry"
            is FirFieldSymbol -> "field"
            is FirValueParameterSymbol -> "value parameter"
            is FirFileSymbol -> "file"
            is FirAnonymousInitializerSymbol -> "initializer"
            is FirTypeParameterSymbol -> "type parameter"
            is FirRegularClassSymbol -> when (symbol.classKind) {
                ClassKind.CLASS -> "class"
                ClassKind.INTERFACE -> "interface"
                ClassKind.ENUM_CLASS -> "enum class"
                ClassKind.ENUM_ENTRY -> "enum entry"
                ClassKind.ANNOTATION_CLASS -> "annotation class"
                ClassKind.OBJECT -> "object"
            }
            is FirAnonymousObjectSymbol -> "anonymous object"
            is FirTypeAliasSymbol -> "type alias"
            else -> "declaration"
        }
    }

    val KOTLIN_TARGETS: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<Collection<KotlinTarget>> = Renderer { targets: Collection<KotlinTarget> ->
        targets.joinToString { it.description }
    }

    val STRING_TARGETS: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<Collection<String>> = Renderer { targets: Collection<String> ->
        val quotedTargets = targets.joinToString { "'$it'" }
        when (targets.size) {
            0 -> "no targets"
            1 -> "target $quotedTargets"
            else -> "targets $quotedTargets"
        }
    }

    val CANDIDATES_WITH_DIAGNOSTIC_MESSAGES: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<Collection<Pair<FirBasedSymbol<*>, List<String>>>> = Renderer { list: Collection<Pair<FirBasedSymbol<*>, List<String>>> ->
        buildString {
            for ([symbol, diagnostics] in list) {
                append(SYMBOL.render(symbol))

                if (diagnostics.isNotEmpty()) {
                    appendLine(":")

                    diagnostics.forEach {
                        append("  ")
                        appendLine(it)
                    }
                }

                appendLine()
            }
        }.trim()
    }

    val DEPRECATING_FEATURE: org.jetbrains.kotlin.diagnostics.rendering.ContextIndependentParameterRenderer<LanguageFeature> = Renderer { feature: LanguageFeature ->
        buildString {
            appendDeprecationWarningSuffix(feature)
        }
    }

    private enum class UnsafeKind {
        Nullable, Union, NullableUnion,
    }

    private object FirUnsafeKindKey : RenderingContext.Key<Map<ConeKotlinType, UnsafeKind>>("UNSAFE_KIND") {
        override fun compute(
            objectsToRender: Collection<Any?>,
            diagnosticContext: DiagnosticContext,
        ): Map<ConeKotlinType, UnsafeKind> = context(diagnosticContext as SessionHolder) {
            objectsToRender
                .filterIsInstance<ConeKotlinType>()
                .associateWith {
                    val canBeNull = it.canBeNull()
                    val isUnion = it is ConeUnionType
                    when {
                        canBeNull && isUnion -> UnsafeKind.NullableUnion
                        canBeNull -> UnsafeKind.Nullable
                        else -> UnsafeKind.Union
                    }
                }
        }
    }

    private fun unsafeCallRenderer(suffix: (UnsafeKind, String) -> String): DiagnosticParameterRenderer<ConeKotlinType> {
        return ContextDependentRenderer { type: ConeKotlinType, context ->
            val kind = context[FirUnsafeKindKey].getValue(type)
            val renderedType = RENDER_TYPE.render(type, context)
            "on receiver of " + suffix(kind, renderedType)
        }
    }

    val UNSAFE_CALL_RECEIVER = unsafeCallRenderer { kind, renderedType ->
        when (kind) {
            Nullable -> "nullable type '$renderedType'"
            Union -> "union type '$renderedType'"
            NullableUnion -> "nullable union type '$renderedType'"
        }
    }

    val UNSAFE_CALL_RECEIVER_WITH_HINT = unsafeCallRenderer { kind, renderedType ->
        when (kind) {
            Nullable -> "nullable type '$renderedType'. Consider using a safe call '?.' or non-null asserted call '!!.'"
            Union -> "union type '$renderedType'. Consider using an error-safe call '|.'"
            NullableUnion -> "nullable union type '$renderedType'"
        }
    }

    val UNSAFE_INVOKE_CALL_RECEIVER_WITH_HINT = unsafeCallRenderer { kind, renderedType ->
        when (kind) {
            Nullable -> "nullable type '$renderedType'. Consider using a safe call '?.invoke' or non-null asserted call '!!()'"
            Union -> "union type '$renderedType'. Consider using an error-safe call '|.invoke'"
            NullableUnion -> "nullable union type '$renderedType'"
        }
    }
}

fun <T> DiagnosticParameterRenderer<T>.joinToString(
    separator: CharSequence = ", ",
    prefix: CharSequence = "",
    postfix: CharSequence = "",
    limit: Int = -1,
    truncated: CharSequence = "...",
): DiagnosticParameterRenderer<Iterable<T>> = ContextDependentRenderer { types: Iterable<T>, ctx ->
    types.joinToString(separator, prefix, postfix, limit, truncated) { render(it, ctx) }
}
