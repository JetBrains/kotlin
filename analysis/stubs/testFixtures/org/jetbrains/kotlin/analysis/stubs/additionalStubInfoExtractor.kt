/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(KtImplementationDetail::class)

package org.jetbrains.kotlin.analysis.stubs

import com.intellij.psi.stubs.StubElement
import org.jetbrains.kotlin.analysis.internal.utils.IndentedTextBuilder
import org.jetbrains.kotlin.analysis.internal.utils.buildIndentedText
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.constant.ConstantValue
import org.jetbrains.kotlin.contracts.description.*
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.KtProjectionKind
import org.jetbrains.kotlin.psi.stubs.impl.*
import java.lang.reflect.Modifier

/**
 * Members that [extractAdditionInfo] must not render, keyed by the class declaring them.
 *
 * The key is the concrete stub class and not just the member name, so an unrelated stub
 * with a same-named member is still rendered.
 */
private val IGNORED_ADDITIONAL_PROPERTIES: Map<Class<out StubElement<*>>, Set<String>> = mapOf(
    // 'KotlinModifierListStubImpl.toString()' already renders the mask symbolically, e.g., 'MODIFIER_LIST[enum]'
    KotlinModifierListStubImpl::class.java to setOf("hasAnyModifier"),
)

/**
 * Class files compiled with the default JVM target have this version.
 * It is rendered as [DEFAULT_CLASS_FILE_MAJOR_VERSION_PLACEHOLDER], so changing the default target does not change the test data.
 */
private val DEFAULT_CLASS_FILE_MAJOR_VERSION: Int = JvmTarget.DEFAULT.majorVersion

private const val DEFAULT_CLASS_FILE_MAJOR_VERSION_PLACEHOLDER = "<current_major_version>"

private const val CLASS_FILE_MAJOR_VERSION_PROPERTY = KotlinClassStubImpl::classFileMajorVersion.name

internal fun extractAdditionalStubInfo(stub: KotlinFileStubImpl): String {
    return buildIndentedText(indentation = IndentedTextBuilder.TWO_SPACES) {
        extractAdditionInfo(stub)
    }
}

private fun IndentedTextBuilder.extractAdditionInfo(stub: StubElement<*>) {
    // Nodes are stored in the form "NodeType:Node" and have too much repeating information for Kotlin stubs
    // Remove all repeating information (See KotlinStubBaseImpl.toString())
    val adjustedStubText = stub.toString().substringAfter(STUB_TO_STRING_PREFIX).replace(", [", "[")
    appendLine(adjustedStubText)

    withIndent {
        val ignoredProperties = IGNORED_ADDITIONAL_PROPERTIES[stub::class.java].orEmpty()
        val additionalProperties = stub::class.java
            .declaredMethods
            .filter { method ->
                // All "public" information from stub interfaces is already rendered via regular toString().
                // A Kotlin implementation leaves such an override non-final, so 'final' selects what the class declares itself
                method.parameterTypes.isEmpty() &&
                        Modifier.isFinal(method.modifiers) &&
                        // An 'internal' member is mangled into "name$moduleName" and is plumbing rather than stub content
                        '$' !in method.name &&
                        method.name !in ignoredProperties
            }
            .sortedBy { it.name }

        for (method in additionalProperties) {
            val value = method(stub) ?: continue

            // 'false' says as little as a missing value
            if (value == false) continue

            val methodName = method.name
            val name = if (methodName.startsWith("get")) {
                methodName.substring(3).replaceFirstChar(Char::lowercaseChar)
            } else {
                methodName
            }

            append(name).append(": ")
            if (name == CLASS_FILE_MAJOR_VERSION_PROPERTY && value == DEFAULT_CLASS_FILE_MAJOR_VERSION) {
                append(DEFAULT_CLASS_FILE_MAJOR_VERSION_PLACEHOLDER)
            } else {
                appendValue(value)
            }
            appendLine()
        }

        for (child in stub.childrenStubs) {
            extractAdditionInfo(child)
        }
    }
}

private fun IndentedTextBuilder.appendValue(value: Any?) {
    when (value) {
        is Map<*, *> -> appendValue(value.entries)
        is Collection<*> -> when (value.size) {
            0 -> append("[ ]")
            1 -> {
                append("[ ")
                withIndent {
                    appendValue(value.single())
                }
                append(" ]")
            }

            else -> appendCollection(value, separator = "\n", prefix = "[\n", postfix = "\n]") {
                withIndent {
                    appendValue(it)
                }
            }
        }

        is Map.Entry<*, *> -> {
            appendValue(value.key)
            append(" -> ")
            appendValue(value.value)
        }

        is KotlinTypeBean -> appendTypeInfo(value)
        is KotlinValueClassRepresentation -> appendValueClassRepresentation(value)
        is Name -> append(value.asString())
        is Boolean, is Int -> append(value.toString())
        is Enum<*> -> append(value.name)
        is String -> append("\"").append(value).append("\"")
        is FqName -> append(value.asString())
        is KtContractDescriptionElement<*, *> -> {
            append("effect:")
            @Suppress("UNCHECKED_CAST")
            (value as KtContractDescriptionElement<KotlinTypeBean, Nothing?>).accept(KotlinContractRenderer(this), null)
        }

        null -> append("null")
        is ConstantValue<*> -> append(value.toString())
        is KotlinStubOrigin -> append(
            value.toString().replace(
                "$CLASS_FILE_MAJOR_VERSION_PROPERTY=$DEFAULT_CLASS_FILE_MAJOR_VERSION)",
                "$CLASS_FILE_MAJOR_VERSION_PROPERTY=$DEFAULT_CLASS_FILE_MAJOR_VERSION_PLACEHOLDER)",
            )
        )
        else -> error("Unsupported type: ${value::class}")
    }
}

private fun IndentedTextBuilder.appendValueClassRepresentation(representation: KotlinValueClassRepresentation) {
    val kind = when (representation) {
        is KotlinInlineClassRepresentation -> "inline"
        is KotlinFullValueClassRepresentation -> "full"
    }

    append(kind).append(" ")
    appendValue(representation.underlyingPropertyNamesToTypes?.toMap())
}

private fun IndentedTextBuilder.appendTypeInfo(typeBean: KotlinTypeBean) {
    if (typeBean is KotlinRigidTypeBean) {
        for (annotation in typeBean.annotations) {
            append("@").append(annotation.classId.asFqNameString())
            if (annotation.arguments.isNotEmpty()) {
                appendCollection(annotation.arguments.entries, prefix = "(", postfix = ")") { [name, value] ->
                    append(name.asString()).append(" = ").append(value.toString())
                }
            }
            append(" ")
        }
    }

    when (typeBean) {
        is KotlinClassTypeBean -> {
            append(typeBean.classId.asFqNameString())
            val arguments = typeBean.arguments
            if (arguments.isNotEmpty()) {
                append("<")
                arguments.forEachIndexed { index, arg ->
                    if (index > 0) append(", ")
                    if (arg.projectionKind != KtProjectionKind.NONE) {
                        append(arg.projectionKind.name)
                    }
                    if (arg.projectionKind != KtProjectionKind.STAR) {
                        appendTypeInfo(arg.type!!)
                    }
                }
                append(">")
            }
            if (typeBean.nullable) {
                append("?")
            }

            val abbreviatedType = typeBean.abbreviatedType
            if (abbreviatedType != null) {
                append(" (abbreviatedType: ")
                appendTypeInfo(abbreviatedType)
                append(")")
            }
        }
        is KotlinTypeParameterTypeBean -> {
            append(typeBean.typeParameterName)
            if (typeBean.nullable) {
                append("?")
            }
            if (typeBean.definitelyNotNull) {
                append(" & Any")
            }
        }

        is KotlinFlexibleTypeBean -> {
            appendTypeInfo(typeBean.lowerBound)
            append(" .. ")
            appendTypeInfo(typeBean.upperBound)
        }

        is KotlinUnionTypeBean -> {
            append("(")
            appendTypeInfo(typeBean.primaryType)
            for (errorType in typeBean.errorTypes) {
                append(" | ")
                appendTypeInfo(errorType)
            }
            append(")")

            val abbreviatedType = typeBean.abbreviatedType
            if (abbreviatedType != null) {
                append(" (abbreviatedType: ")
                appendTypeInfo(abbreviatedType)
                append(")")
            }
        }
    }
}

class KotlinContractRenderer(
    private val printer: IndentedTextBuilder,
) : KtContractDescriptionVisitor<Unit, Nothing?, KotlinTypeBean, Nothing?>() {
    override fun visitConditionalEffectDeclaration(
        conditionalEffect: KtConditionalEffectDeclaration<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        conditionalEffect.effect.accept(this, data)
        printer.append(" -> ")
        conditionalEffect.condition.accept(this, data)
    }

    override fun visitConditionalReturnsDeclaration(
        conditionalEffect: KtConditionalReturnsDeclaration<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        conditionalEffect.argumentsCondition.accept(this, data)
        printer.append(" -> ")
        conditionalEffect.returnsEffect.accept(this, data)
    }

    override fun visitHoldsInEffectDeclaration(
        holdsInEffect: KtHoldsInEffectDeclaration<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        holdsInEffect.argumentsCondition.accept(this, data)
        printer.append(" HoldsIn(")
        holdsInEffect.valueParameterReference.accept(this, data)
        printer.append(")")
    }

    override fun visitReturnsEffectDeclaration(returnsEffect: KtReturnsEffectDeclaration<KotlinTypeBean, Nothing?>, data: Nothing?) {
        printer.append("Returns(")
        returnsEffect.value.accept(this, data)
        printer.append(")")
    }

    override fun visitCallsEffectDeclaration(callsEffect: KtCallsEffectDeclaration<KotlinTypeBean, Nothing?>, data: Nothing?) {
        printer.append("CallsInPlace(")
        callsEffect.valueParameterReference.accept(this, data)
        printer.append(", ${callsEffect.kind})")
    }

    override fun visitLogicalBinaryOperationContractExpression(
        binaryLogicExpression: KtBinaryLogicExpression<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        appendLogicOperand(binaryLogicExpression.left)
        printer.append(" ${binaryLogicExpression.kind.token} ")
        appendLogicOperand(binaryLogicExpression.right)
    }

    override fun visitLogicalNot(logicalNot: KtLogicalNot<KotlinTypeBean, Nothing?>, data: Nothing?) {
        printer.append("!")
        when (val arg = logicalNot.arg) {
            is KtValueParameterReference<*, *>, is KtConstantReference<*, *> -> arg.accept(this, data)
            else -> appendInParentheses(arg)
        }
    }

    /** Nested logical operations are parenthesized, so the dump shows how they are grouped. */
    private fun appendLogicOperand(operand: KtBooleanExpression<KotlinTypeBean, Nothing?>) {
        if (operand is KtBinaryLogicExpression) {
            appendInParentheses(operand)
        } else {
            operand.accept(this, null)
        }
    }

    private fun appendInParentheses(element: KtContractDescriptionElement<KotlinTypeBean, Nothing?>) {
        printer.append("(")
        element.accept(this, null)
        printer.append(")")
    }

    override fun visitIsInstancePredicate(isInstancePredicate: KtIsInstancePredicate<KotlinTypeBean, Nothing?>, data: Nothing?) {
        isInstancePredicate.arg.accept(this, data)
        // Beans are rendered as data classes, without the empty annotation lists that say nothing
        val type = isInstancePredicate.type.toString().replace(", annotations=[]", "")
        printer.append(" ${if (isInstancePredicate.isNegated) "!" else ""}is $type")
    }

    override fun visitIsNullPredicate(isNullPredicate: KtIsNullPredicate<KotlinTypeBean, Nothing?>, data: Nothing?) {
        isNullPredicate.arg.accept(this, data)
        printer.append(" ${if (isNullPredicate.isNegated) "!=" else "=="} null")
    }

    override fun visitConstantDescriptor(constantReference: KtConstantReference<KotlinTypeBean, Nothing?>, data: Nothing?) {
        printer.append(constantReference.name)
    }

    override fun visitValueParameterReference(
        valueParameterReference: KtValueParameterReference<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        printer.append("param(").append(valueParameterReference.parameterIndex.toString()).append(")")
    }

    override fun visitBooleanValueParameterReference(
        booleanValueParameterReference: KtBooleanValueParameterReference<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        printer.append("bparam(").append(booleanValueParameterReference.parameterIndex.toString()).append(")")
    }


    override fun visitReturnsResultOfEffectDeclaration(
        returnsResultOfEffect: KtReturnsResultOfDeclaration<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        printer.append("ReturnsResultOf(")
        returnsResultOfEffect.valueParameterReference.accept(this, data)
        printer.append(")")
    }

    override fun visitReturnsParameterEffectDeclaration(
        returnsParameterEffect: KtReturnsParameterDeclaration<KotlinTypeBean, Nothing?>,
        data: Nothing?,
    ) {
        printer.append("ReturnsParameter(")
        returnsParameterEffect.valueParameterReference.accept(this, data)
        printer.append(")")
    }
}
