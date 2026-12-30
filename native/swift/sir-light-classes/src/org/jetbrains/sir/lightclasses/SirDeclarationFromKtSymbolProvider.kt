/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.sir.lightclasses

import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.sir.SirDeclaration
import org.jetbrains.kotlin.sir.SirEnum
import org.jetbrains.kotlin.sir.SirFunction
import org.jetbrains.kotlin.sir.SirProtocol
import org.jetbrains.kotlin.sir.SirVariable
import org.jetbrains.kotlin.sir.providers.SirDeclarationProvider
import org.jetbrains.kotlin.sir.providers.SirSession
import org.jetbrains.kotlin.sir.providers.SirTranslationResult
import org.jetbrains.kotlin.sir.providers.getSirParent
import org.jetbrains.kotlin.sir.providers.source.KotlinSource
import org.jetbrains.kotlin.sir.providers.utils.deprecatedAnnotation
import org.jetbrains.kotlin.sir.providers.withSessions
import org.jetbrains.kotlin.sir.util.isUnavailable
import org.jetbrains.kotlin.sir.util.swiftIdentifier
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.jetbrains.sir.lightclasses.nodes.*
import org.jetbrains.sir.lightclasses.utils.SirOperatorTranslationStrategy

public class SirDeclarationFromKtSymbolProvider(
    private val sirSession: SirSession,
) : SirDeclarationProvider {
    public override fun KaDeclarationSymbol.toSir(): SirTranslationResult =
        when (val ktSymbol = this@toSir) {
            is KaNamedClassSymbol -> {
                when (ktSymbol.classKind) {
                    KaClassKind.INTERFACE -> {
                        val protocol = when {
                            ktSymbol.classId in SirFlowFromKtSymbol.CLASS_IDS -> SirFlowFromKtSymbol(
                                ktSymbol = ktSymbol,
                                sirSession = sirSession,
                            )
                            else -> SirProtocolFromKtSymbol(
                                ktSymbol = ktSymbol,
                                sirSession = sirSession,
                            )
                        }
                        SirTranslationResult.RegularInterface(
                            declaration = protocol,
                            bridgedImplementation = SirBridgedProtocolImplementationFromKtSymbol(protocol),
                            markerDeclaration = protocol.existentialMarker,
                            implementationMarkerDeclaration = protocol.implementationMarker,
                            penBoxMarkerConformance = protocol.penBoxMarkerConformance,
                            existentialExtension = protocol.existentialExtension,
                            auxExtension = protocol.auxExtension,
                            samConverter = protocol.samConverter,
                            sealedType = protocol.sealedType,
                            typedListDeclarations = protocol.typedListDeclarations?.let {
                                if (it !is SirTypedListDeclarations.Generic) return@let null
                                Triple(it.typedListProtocol, it.typedListExtension, it.typedListStruct)
                            },
                        )
                    }
                    KaClassKind.ENUM_CLASS -> {
                        createSirEnumFromKtSymbol(ktSymbol, sirSession).let(SirTranslationResult::Enum)
                    }
                    else -> {
                        val declaration = createSirClassFromKtSymbol(
                            ktSymbol = ktSymbol,
                            sirSession = sirSession,
                        )
                        SirTranslationResult.RegularClass(
                            declaration = declaration,
                            sealedType = declaration.sealedType,
                            typedListDeclarations = declaration.typedListDeclarations?.let {
                                if (it !is SirTypedListDeclarations.Generic) return@let null
                                Triple(it.typedListProtocol, it.typedListExtension, it.typedListStruct)
                            }
                        )
                    }
                }
            }
            is KaConstructorSymbol -> {
                SirRegularInitFromKtSymbol(
                    ktSymbol = ktSymbol,
                    sirSession = sirSession,
                ).let(SirTranslationResult::Constructor)
            }
            is KaNamedFunctionSymbol -> {
                SirOperatorTranslationStrategy(ktSymbol)?.translate(sirSession)
                    ?: runIf(sirSession.withSessions { ktSymbol.getSirParent() is SirEnum }) {
                        if (ktSymbol.isStatic && ktSymbol.name == StandardNames.ENUM_VALUE_OF) {
                            SirTranslationResult.Untranslatable(KotlinSource(ktSymbol))
                        } else null
                    } ?: SirFunctionFromKtSymbol(
                        ktSymbol = ktSymbol,
                        sirSession = sirSession,
                    ).takeUnlessUnavailableInProtocol()?.takeUnlessNSObjectConflict()
                        ?.takeUnlessEnumSyntheticConflict()
                        ?.let(SirTranslationResult::RegularFunction)
                    ?: SirTranslationResult.Untranslatable(KotlinSource(ktSymbol))
            }
            is KaEnumEntrySymbol -> {
                SirTranslationResult.EnumCase(createSirEnumCaseFromKtSymbol(ktSymbol, sirSession))
            }
            is KaVariableSymbol -> {
                if (ktSymbol is KaPropertySymbol && (ktSymbol.isExtension || ktSymbol.contextParameters.isNotEmpty())) {
                    ktSymbol.getter?.let {
                        SirGetterFunctionFromKtSymbol(ktSymbol, it, sirSession)
                    }?.takeUnlessUnavailableInProtocol()?.takeUnlessNSObjectConflict()?.let { getter ->
                        val setter = ktSymbol.setter?.takeUnless { it.deprecatedAnnotation?.level == DeprecationLevel.HIDDEN }
                            ?.let { SirSetterFunctionFromKtSymbol(ktSymbol, it, sirSession, getter) }
                            ?.takeUnlessUnavailableInProtocol()?.takeUnlessNSObjectConflict()
                        getter.setter = setter
                        SirTranslationResult.ExtensionProperty(getter, setter)
                    } ?: SirTranslationResult.Untranslatable(KotlinSource(ktSymbol))
                } else {
                    ktSymbol.toSirVariable()?.takeUnlessUnavailableInProtocol()?.takeUnlessNSObjectConflict()
                        ?.takeUnlessEnumSyntheticConflict()
                        ?.let(SirTranslationResult::RegularProperty)
                        ?: SirTranslationResult.Untranslatable(KotlinSource(ktSymbol))
                }
            }
            is KaTypeAliasSymbol -> {
                SirTypealiasFromKtSymbol(
                    ktSymbol = ktSymbol,
                    sirSession = sirSession,
                ).let(SirTranslationResult::TypeAlias)
            }
            else -> TODO("encountered unknown symbol type - $ktSymbol. Error system should be reworked KT-65980")
        }

    private fun KaVariableSymbol.toSirVariable(): SirAbstractVariableFromKtSymbol? =
        if (this is KaPropertySymbol
            && isStatic
            && name == StandardNames.ENUM_ENTRIES
        ) {
            null
        } else {
            SirVariableFromKtSymbol(
                ktSymbol = this@toSirVariable,
                sirSession = sirSession,
            )
        }

    private fun <T : SirDeclaration> T.takeUnlessUnavailableInProtocol(): T? =
        takeUnless { it.parent is SirProtocol && it.isUnavailable }

    private val nsObjectReservedProperties = setOf(
        "debugDescription", "description", "hash", "hashValue", "superclass",
    )
    private val nsObjectReservedFunctions = setOf(
        "copy()", "doesNotRecognizeSelector(_:)", "finalize()", "forwardingTarget(for:)", "hash(into:)", "method(for:)", "mutableCopy()",
        "release()",
    )

    private fun <T : SirDeclaration> T.takeUnlessNSObjectConflict(): T? = when (this) {
        is SirFromKtSymbol<*> if ktSymbol.isTopLevel -> this
        is SirVariable -> this.takeUnless { name in nsObjectReservedProperties }
        is SirFunction -> {
            // Being lazy here, just checking the basic signature instead of the complete one
            val parameters = listOfNotNull(contextParameter, extensionReceiverParameter) + parameters
            val signature = parameters.joinToString(prefix = "${name.swiftIdentifier.trim('`')}(", postfix = ")", separator = "") {
                "${it.argumentName?.swiftIdentifier?.trim('`') ?: "_"}:"
            }
            this.takeUnless { signature in nsObjectReservedFunctions }
        }
        else -> this
    }

    /**
     * Every exported enum gets synthetic `rawValue` (`RawRepresentable`) and `description` (`LosslessStringConvertible`)
     * properties (see [SirEnumFromKtSymbol]), so a Kotlin member that would also be spelled that way in Swift is an invalid redeclaration.
     */
    private fun <T : SirDeclaration> T.takeUnlessEnumSyntheticConflict(): T? {
        if (parent !is SirEnum) return this
        val conflicts = when (this) {
            is SirVariable -> name in enumSyntheticProperties
            is SirFunction -> name in enumSyntheticProperties && parameters.isEmpty() && extensionReceiverParameter == null && contextParameter == null
            else -> false
        }
        return takeUnless { conflicts }
    }
}

private val enumSyntheticProperties = setOf("rawValue", "description")
