/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.checkers

import com.intellij.util.applyIf
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirAnnotationChecker
import org.jetbrains.kotlin.fir.declarations.evaluateAs
import org.jetbrains.kotlin.fir.declarations.isArrayOfOrArrayDotOfCall
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassId
import org.jetbrains.kotlin.fir.declarations.unwrapArgumentsOfArrayOfCall
import org.jetbrains.kotlin.fir.declarations.utils.correspondingValueParameterFromPrimaryConstructor
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.expressions.FirAnnotationCall
import org.jetbrains.kotlin.fir.expressions.FirCollectionLiteral
import org.jetbrains.kotlin.fir.expressions.FirErrorExpression
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirVarargArgumentsExpression
import org.jetbrains.kotlin.fir.expressions.arguments
import org.jetbrains.kotlin.fir.expressions.impl.FirResolvedArgumentList
import org.jetbrains.kotlin.fir.expressions.unwrapArgument
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILD_METHOD_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILDER_CLASS_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.BUILDER_METHOD_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.PREFIX
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.SETTER_PREFIX
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.STATIC_CONSTRUCTOR
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.STATIC_NAME
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.TOPIC
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.VALUE
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.resolve.jvm.isValidJavaIdentifier

object FirLombokAnnotationStringArgumentChecker : FirAnnotationChecker(MppCheckerKind.Platform) {
    private data class StringArgumentInfo(
        val name: Name,
        val isArray: Boolean = false,
        val requiresJavaIdentifier: Boolean = true,
        val allowsEmptyString: Boolean = false,
        val trimSpaces: Boolean = true,
        val allowedNonIdentifierChars: Set<Char> = emptySet()
    )

    private val builderMethodName = StringArgumentInfo(BUILDER_METHOD_NAME, allowsEmptyString = true)
    private val topic = StringArgumentInfo(TOPIC, requiresJavaIdentifier = false)
    private val superBuilderArguments = listOf(
        StringArgumentInfo(BUILD_METHOD_NAME),
        builderMethodName,
        StringArgumentInfo(SETTER_PREFIX, allowsEmptyString = true),
    )

    private val stringArgumentInfos: Map<ClassId, List<StringArgumentInfo>> = mapOf(
        LombokNames.ACCESSORS_ID to listOf(StringArgumentInfo(PREFIX, isArray = true, allowedNonIdentifierChars = setOf('_'))),
        LombokNames.NO_ARGS_CONSTRUCTOR_ID to listOf(StringArgumentInfo(STATIC_NAME, allowsEmptyString = true)),
        LombokNames.ALL_ARGS_CONSTRUCTOR_ID to listOf(StringArgumentInfo(STATIC_NAME)),
        LombokNames.REQUIRED_ARGS_CONSTRUCTOR_ID to listOf(StringArgumentInfo(STATIC_NAME)),
        LombokNames.DATA_ID to listOf(StringArgumentInfo(STATIC_CONSTRUCTOR, allowsEmptyString = true)),
        LombokNames.VALUE_ID to listOf(StringArgumentInfo(STATIC_CONSTRUCTOR)),
        LombokNames.BUILDER_ID to listOf(
            StringArgumentInfo(BUILDER_CLASS_NAME, allowsEmptyString = true, allowedNonIdentifierChars = setOf('*')),
            StringArgumentInfo(BUILD_METHOD_NAME),
            builderMethodName,
            StringArgumentInfo(SETTER_PREFIX, allowsEmptyString = true),
        ),
        LombokNames.SUPER_BUILDER_ID to superBuilderArguments,
        LombokNames.EXPERIMENTAL_SUPER_BUILDER_ID to superBuilderArguments,
        LombokNames.SINGULAR_ID to listOf(StringArgumentInfo(VALUE)),
        LombokNames.LOG_ID to listOf(topic),
        LombokNames.SLF4J_ID to listOf(topic),
        LombokNames.LOG4J_ID to listOf(topic),
        LombokNames.COMMONS_LOG_ID to listOf(topic),
        LombokNames.JBOSS_LOG_ID to listOf(topic),
        LombokNames.LOG4J2_ID to listOf(topic),
        LombokNames.XSLF4J_ID to listOf(topic),
    )

    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(expression: FirAnnotation) {
        val annotationCall = expression as? FirAnnotationCall ?: return
        val argumentInfos = stringArgumentInfos[annotationCall.toAnnotationClassId(context.session)] ?: return
        val argumentList = annotationCall.argumentList as? FirResolvedArgumentList ?: return

        if (isAttachedToCorrespondingValueParameter(annotationCall)) return

        for (argumentInfo in argumentInfos) {
            val argument = argumentList.mapping.entries
                .firstOrNull { it.value.name == argumentInfo.name }
                ?.key
                ?.unwrapArgument()
                ?: continue

            if (argumentInfo.isArray) {
                argument.stringElements().forEach { checkStringArgument(it, argumentInfo) }
            } else {
                checkStringArgument(argument, argumentInfo)
            }
        }
    }

    /**
     * ```
     * class Some(@Ann val x: Int)
     * ```
     * If annotation written on a primary-constructor property parameter is attached both to
     * that parameter and to the property's backing field. To avoid duplicated error reporting,
     * we skip annotation on the property and check only the one on the parameter.
     */
    @OptIn(SymbolInternals::class)
    context(context: CheckerContext)
    private fun isAttachedToCorrespondingValueParameter(annotation: FirAnnotationCall): Boolean {
        val propertySymbol = context.containingDeclarations.lastOrNull() as? FirPropertySymbol ?: return false
        val parameter = propertySymbol.correspondingValueParameterFromPrimaryConstructor?.fir ?: return false
        return parameter.annotations.any { it.hasSameSourceAs(annotation) }
    }

    private fun FirAnnotation.hasSameSourceAs(other: FirAnnotation): Boolean {
        val source = source ?: return false
        val otherSource = other.source ?: return false
        return source.startOffset == otherSource.startOffset && source.endOffset == otherSource.endOffset
    }

    private fun FirExpression.stringElements(): List<FirExpression> = when (this) {
        is FirCollectionLiteral -> arguments
        is FirVarargArgumentsExpression -> arguments
        is FirFunctionCall -> if (isArrayOfOrArrayDotOfCall()) unwrapArgumentsOfArrayOfCall() else listOf(this)
        else -> listOf(this)
    }

    context(context: CheckerContext, reporter: DiagnosticReporter)
    private fun checkStringArgument(argument: FirExpression, argumentInfo: StringArgumentInfo) {
        when (argument) {
            is FirErrorExpression -> return
            is FirLiteralExpression -> {
                val value = argument.value as? String ?: return
                if (!argumentInfo.requiresJavaIdentifier) return
                val updatedValue = value.removeAll(argumentInfo.allowedNonIdentifierChars).applyIf(argumentInfo.trimSpaces) { trim() }
                if (
                    !(argumentInfo.allowsEmptyString && updatedValue.isEmpty()) &&
                    !isValidJavaIdentifier(updatedValue)
                ) {
                    reporter.reportOn(
                        argument.source,
                        LombokFirDiagnostics.LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_JAVA_IDENTIFIER,
                        value,
                    )
                }
            }
            else -> {
                val value = argument.evaluateAs<FirLiteralExpression>(context.session)?.value as? String ?: return
                reporter.reportOn(
                    argument.source,
                    LombokFirDiagnostics.LOMBOK_ANNOTATION_ARGUMENT_IS_NOT_STRING_LITERAL,
                    value.renderAsKotlinStringLiteral(),
                )
            }
        }
    }

    private fun String.renderAsKotlinStringLiteral(): String = buildString {
        append('"')
        for (ch in this@renderAsKotlinStringLiteral) {
            when (ch) {
                '\\' -> append("""\\""")
                '"' -> append("""\"""")
                '\n' -> append("""\n""")
                '\r' -> append("""\r""")
                '\t' -> append("""\t""")
                '$' -> append("""$""")
                else -> append(ch)
            }
        }
        append('"')
    }

    private fun String.removeAll(chars: Collection<Char>): String {
        if (chars.isEmpty()) return this
        return this.filter { it !in chars }
    }
}
