/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi.stubs.impl

import com.intellij.openapi.diagnostic.Logger
import com.intellij.psi.stubs.NamedStub
import com.intellij.psi.stubs.StubBase
import com.intellij.psi.stubs.StubElement
import com.intellij.psi.tree.IElementType
import org.jetbrains.kotlin.psi.KtElement
import org.jetbrains.kotlin.psi.KtImplementationDetail
import org.jetbrains.kotlin.psi.stubs.*
import java.lang.reflect.Method

@KtImplementationDetail
val STUB_TO_STRING_PREFIX = "KotlinStub$"

private val IGNORED_NULL_VALUES: Map<Class<out StubElement<*>>, Set<String>> = buildMap {
    put(KotlinFunctionStub::class.java, setOf(KotlinCallableStubBase<*>::kdocText.name))
    put(KotlinPropertyStub::class.java, setOf(KotlinCallableStubBase<*>::kdocText.name))
    put(KotlinConstructorStub::class.java, setOf(KotlinCallableStubBase<*>::kdocText.name))
    put(KotlinClassStub::class.java, setOf(KotlinClassOrObjectStub<*>::kdocText.name))
    put(KotlinObjectStub::class.java, setOf(KotlinClassOrObjectStub<*>::kdocText.name))
    put(KotlinTypeAliasStub::class.java, setOf(KotlinTypeAliasStub::kdocText.name))
    put(KotlinPropertyAccessorStub::class.java, setOf(KotlinPropertyAccessorStub::kdocText.name))
}

/**
 * Interface members that [KotlinStubBaseImpl.toString] doesn't render, as the implementation renders them in another form.
 */
private val IGNORED_PROPERTIES: Map<Class<out StubElement<*>>, Set<String>> = buildMap {
    // 'KotlinModifierListStubImpl.toString()' renders the modifiers themselves, e.g., 'MODIFIER_LIST[enum]'
    put(KotlinModifierListStub::class.java, setOf(KotlinModifierListStub::hasAnyModifier.name))
}

@KtImplementationDetail
abstract class KotlinStubBaseImpl<T : KtElement>(parent: StubElement<*>?, elementType: IElementType) :
    StubBase<T>(parent, elementType), KotlinStubElement<T> {

    @KtImplementationDetail
    abstract override fun copyInto(newParent: StubElement<*>?): KotlinStubBaseImpl<T>

    override fun toString(): String {
        val stubInterface = this::class.java.interfaces.single { it.name.contains("Stub") }
        val propertiesValues = renderPropertyValues(stubInterface)
        if (propertiesValues.isEmpty()) {
            return "$STUB_TO_STRING_PREFIX$elementType"
        }

        val properties = propertiesValues.joinToString(separator = ", ", prefix = "[", postfix = "]")
        return "$STUB_TO_STRING_PREFIX$elementType$properties"
    }

    private fun renderPropertyValues(stubInterface: Class<out Any?>): List<String> {
        val ignoredProperties = IGNORED_PROPERTIES[stubInterface].orEmpty()
        return collectProperties(stubInterface)
            .filter { it.name !in ignoredProperties }
            .mapNotNull { property -> renderProperty(stubInterface, property) }
            .sorted()
    }

    private fun collectProperties(stubInterface: Class<*>): Collection<Method> = buildList {
        stubInterface.declaredMethods.filterTo(this) { it.parameterTypes.isEmpty() && !it.name.endsWith($$"$annotations") }
        for (baseInterface in stubInterface.interfaces) {
            if (baseInterface in BASE_STUB_INTERFACES) {
                this += collectProperties(baseInterface)
            }
        }
    }

    private fun renderProperty(stubInterface: Class<*>, property: Method): String? {
        return try {
            val value = property.invoke(this)
            val name = getPropertyName(property)

            if (value == null) {
                val ignoredNamesForClass = IGNORED_NULL_VALUES[stubInterface].orEmpty()
                if (name in ignoredNamesForClass) {
                    return null
                }
            }

            "$name=$value"
        } catch (e: Exception) {
            LOGGER.error(e)
            null
        }
    }

    private fun getPropertyName(method: Method): String {
        val methodName = method.name
        if (methodName.startsWith("get")) {
            return methodName.substring(3).replaceFirstChar(Char::lowercaseChar)
        }
        return methodName
    }

    companion object {
        private val LOGGER: Logger = Logger.getInstance(KotlinStubBaseImpl::class.java)

        private val BASE_STUB_INTERFACES = listOf(
            KotlinStubWithFqName::class.java,
            KotlinClassifierStub::class.java,
            KotlinClassOrObjectStub::class.java,
            NamedStub::class.java,
            KotlinCallableStubBase::class.java,
            KotlinPlaceHolderWithTextStub::class.java,
            KotlinDeclarationWithBodyStub::class.java,
        )
    }
}
