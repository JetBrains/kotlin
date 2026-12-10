/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.sir.lightclasses.nodes

import com.intellij.util.containers.addIfNotNull
import org.jetbrains.kotlin.analysis.api.scopes.combinedDeclaredMemberScope
import org.jetbrains.kotlin.analysis.api.scopes.combinedMemberScope
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.types.KaClassType
import org.jetbrains.kotlin.analysis.api.types.KaStandardTypeClassIds
import org.jetbrains.kotlin.analysis.api.types.expandedSymbol
import org.jetbrains.kotlin.analysis.api.types.symbol
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.sir.*
import org.jetbrains.kotlin.sir.builder.buildInitCopy
import org.jetbrains.kotlin.sir.providers.*
import org.jetbrains.kotlin.sir.providers.source.KotlinSource
import org.jetbrains.kotlin.sir.providers.utils.KotlinRuntimeModule
import org.jetbrains.kotlin.sir.providers.utils.allRequiredOptIns
import org.jetbrains.kotlin.sir.providers.utils.containingModule
import org.jetbrains.kotlin.sir.providers.utils.throwsAnnotation
import org.jetbrains.kotlin.sir.providers.utils.updateImportFor
import org.jetbrains.kotlin.sir.util.SirSwiftModule
import org.jetbrains.kotlin.sir.util.isUnavailable
import org.jetbrains.kotlin.sir.util.replaceOrAddPropagatedUnavailability
import org.jetbrains.kotlin.sir.util.swiftFqName
import org.jetbrains.kotlin.sir.util.unavailableTypes
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull
import org.jetbrains.kotlin.utils.filterIsInstanceAnd
import org.jetbrains.sir.lightclasses.SirFromKtSymbol
import org.jetbrains.sir.lightclasses.extensions.lazyWithSessions
import org.jetbrains.sir.lightclasses.extensions.withSessions
import org.jetbrains.sir.lightclasses.utils.*

internal fun createSirClassFromKtSymbol(
    ktSymbol: KaNamedClassSymbol,
    sirSession: SirSession,
): SirAbstractClassFromKtSymbol = SirClassFromKtSymbol(
    ktSymbol,
    sirSession
)

private class SirClassFromKtSymbol(
    ktSymbol: KaNamedClassSymbol,
    sirSession: SirSession,
) : SirAbstractClassFromKtSymbol(
    ktSymbol,
    sirSession
)

internal class SirStubClassFromKtSymbol(
    ktSymbol: KaNamedClassSymbol,
    sirSession: SirSession,
) : SirAbstractClassFromKtSymbol(
    ktSymbol,
    sirSession
) {
    override val declarations: List<SirDeclaration> = emptyList()
}

internal abstract class SirAbstractClassFromKtSymbol(
    override val ktSymbol: KaNamedClassSymbol,
    override val sirSession: SirSession,
) : SirClass(), SirFromKtSymbol<KaNamedClassSymbol> {

    override val origin: KotlinSource by lazy {
        KotlinSource(ktSymbol)
    }
    override val visibility: SirVisibility by lazy {
        SirVisibility.PUBLIC
    }
    override val modality: SirModality by lazy {
        when (ktSymbol.modality) {
            KaSymbolModality.OPEN -> SirModality.OPEN
            KaSymbolModality.FINAL -> SirModality.FINAL
            // In Swift, superclass of open class must be open.
            // Since Kotlin abstract or sealed class can be a superclass of Kotlin open class,
            // `open` modality should be used in Swift.
            KaSymbolModality.SEALED, KaSymbolModality.ABSTRACT -> SirModality.OPEN
        }
    }

    val kdocElements: KDocElements? by lazyWithSessions {
        KDocElements(this)
    }

    override val documentation: String? by lazyWithSessions {
        translateDocumentation(kdocElements)
    }

    override val name: String by lazyWithSessions {
        (this@SirAbstractClassFromKtSymbol.relocatedDeclarationNamePrefix() ?: "") + ktSymbol.sirDeclarationName()
    }

    override var parent: SirDeclarationParent
        get() = withSessions {
            ktSymbol.getSirParent()
        }
        set(_) = Unit

    override val superClass: SirNominalType? by lazyWithSessions {
        ktSymbol.superTypes.filterIsInstanceAnd<KaClassType> {
            it.isRegularClass && it.classId != KaStandardTypeClassIds.ANY
        }.firstOrNull()?.let {
            it.symbol.toSir().allDeclarations.firstIsInstanceOrNull<SirClass>()
                ?.also { ktSymbol.containingModule.sirModule().updateImportFor(it) }
                ?.let { SirNominalType(it) }
        } ?: let {
            SirNominalType(KotlinRuntimeModule.kotlinBase)
        }
    }

    override val declarations: List<SirDeclaration> by lazyWithSessions {
        buildList {
            addAll(childDeclarations)
            addAll(inheritedInterfaceMethodDeclarations)
            addAll(syntheticDeclarations())
            addAll(sealedTypeFunctions)
            addIfNotNull((typedListDeclarations as? SirTypedListDeclarations.Concrete)?.elementTypeAlias)
        }
    }

    override val attributes: List<SirAttribute> by lazy {
        buildList {
            addAll(this@SirAbstractClassFromKtSymbol.translatedAttributes)
            addDocumentationVisibility(kdocElements)
            replaceOrAddPropagatedUnavailability {
                superClass?.unavailableTypes ?: emptyList()
            }
        }
    }

    protected val childDeclarations: List<SirDeclaration> by lazyWithSessions {
        ktSymbol.combinedDeclaredMemberScope
            .extractDeclarations()
            .toList()
    }

    internal val intersectionOverrideExtensions: List<SirExtension> by lazyWithSessions {
        if (ktSymbol.superTypes.none { (it.symbol as? KaClassSymbol)?.classKind == KaClassKind.INTERFACE })
            return@lazyWithSessions emptyList()
        ktSymbol.combinedMemberScope.declarations
            .filterIsInstance<KaCallableSymbol>()
            .mapNotNull { symbol ->
                val overriddenSymbol = symbol.allOverriddenSymbols.filter {
                    // TODO: We can't call the bridges from other modules
                    if (it.containingModule != ktSymbol.containingModule) return@filter false
                    (it.containingDeclaration as? KaClassSymbol)?.classKind == KaClassKind.INTERFACE
                }.drop(1).firstOrNull() ?: return@mapNotNull null
                IntersectionOverrideExtension(overriddenSymbol, sirSession, this)
            }
            .toList()
    }

    private val inheritedInterfaceMethodDeclarations: List<SirDeclaration> by lazyWithSessions {
        if (ktSymbol.classKind != KaClassKind.CLASS) return@lazyWithSessions emptyList()
        if (ktSymbol.modality != KaSymbolModality.OPEN && ktSymbol.modality != KaSymbolModality.ABSTRACT) {
            return@lazyWithSessions emptyList()
        }
        val superClassSymbol = ktSymbol.superTypes
            .filterIsInstanceAnd<KaClassType> { it.isRegularClass && it.classId != KaStandardTypeClassIds.ANY }
            .firstOrNull()?.expandedSymbol
        ktSymbol.combinedMemberScope.callables
            .filterIsInstance<KaNamedFunctionSymbol>()
            .filter { it.origin != KaSymbolOrigin.INTERSECTION_OVERRIDE && it.origin != KaSymbolOrigin.SUBSTITUTION_OVERRIDE }
            .filter { function ->
                val declaringInterface = function.containingSymbol as? KaClassSymbol ?: return@filter false
                declaringInterface.classKind == KaClassKind.INTERFACE &&
                        superClassSymbol?.isSubClassOf(declaringInterface) != true
            }
            .filter { it.toSir().allDeclarations.firstIsInstanceOrNull<SirFunctionFromKtSymbol>() != null }
            .map { SirInheritedFunctionFromKtSymbol(it, sirSession, this@SirAbstractClassFromKtSymbol) }
            .toList()
    }

    private fun kotlinBaseInitDeclaration(): SirDeclaration = buildInitCopy(KotlinRuntimeModule.kotlinBaseDesignatedInit) {
        origin = SirOrigin.KotlinBaseInitOverride(`for` = KotlinSource(ktSymbol))
        visibility = SirVisibility.PACKAGE // Hide from users, but not from other Swift Export modules.
        isOverride = true
        body = SirFunctionBody(listOf(
                "super.init(__externalRCRefUnsafe: __externalRCRefUnsafe, options: options);"
            ))
    }.also { it.parent = this }

    private fun syntheticDeclarations(): List<SirDeclaration> = when (ktSymbol.classKind) {
        KaClassKind.OBJECT, KaClassKind.COMPANION_OBJECT -> listOf(
            kotlinBaseInitDeclaration(),
            SirObjectSyntheticInit(ktSymbol, sirSession),
            SirObjectAccessorVariableFromKtSymbol(ktSymbol, sirSession)
        ).onEach { it.parent = this }

        else -> listOf(
            kotlinBaseInitDeclaration()
        )
    }

    override val protocols: List<SirProtocol> by lazyWithSessions {
        buildList {
            if (ktSymbol.classId == StandardClassIds.Throwable) {
                add(SirSwiftModule.error)
            }
            for (translatedProtocol in translatedProtocols) {
                add(translatedProtocol)
                add(translatedProtocol.implementationMarker)
            }
            val typedListDeclarations = typedListDeclarations
            if (typedListDeclarations is SirTypedListDeclarations.Concrete) {
                addAll(typedListDeclarations.typedListProtocols)
            }
        }
    }

    internal val translatedProtocols: List<SirProtocolFromKtSymbol> by lazyWithSessions {
        val isUnavailable = this.isUnavailable
        ktSymbol.superTypes
            .asSequence()
            .filterIsInstance<KaClassType>()
            .mapNotNull { it.expandedSymbol }
            .filter { it.classKind == KaClassKind.INTERFACE }
            .filter { it.typeParameters.isEmpty() } //Exclude generics
            .filter {
                it.sirAvailability().let {
                    it is SirAvailability.Available && it.visibility > SirVisibility.INTERNAL
                }
            }
            .mapNotNull { it.toSir().primaryDeclaration as SirProtocolFromKtSymbol? }
            .filter { isUnavailable || !it.isUnavailable }
            .filter { superClassDeclaration?.declaresConformance(it) != true }
            .toList()
            .also { protocols -> protocols.forEach { ktSymbol.containingModule.sirModule().updateImportFor(it) } }
    }

    internal val sealedType: SirScopeDefiningDeclaration? by lazyWithSessions {
        createSirSealedType(this)
    }

    private val sealedTypeFunctions: List<SirDeclaration> by lazyWithSessions {
        createSirSealedTypeFunctions(this).onEach { it.parent = this }
    }

    internal val typedListDeclarations: SirTypedListDeclarations? by lazyWithSessions {
        createSirTypedListDeclarations(this)
    }

    override val bridges: List<SirBridge> by lazyWithSessions {
        listOfNotNull(
            sirSession.generateTypeBridge(
                ktSymbol.classId?.asSingleFqName(),
                kotlinOptIns = ktSymbol.allRequiredOptIns,
                swiftFqName = swiftFqName,
                swiftSymbolName = objcClassSymbolName,
            )
        )
    }
}

internal class SirObjectSyntheticInit(
    override val ktSymbol: KaNamedClassSymbol,
    override val sirSession: SirSession,
) : SirInit(), SirFromKtSymbol<KaNamedClassSymbol> {
    override val origin: SirOrigin = SirOrigin.PrivateObjectInit(`for` = KotlinSource(ktSymbol))
    override val visibility: SirVisibility = SirVisibility.PRIVATE
    override val isFailable: Boolean = false
    override val parameters: List<SirParameter> = emptyList()
    override val documentation: String? = null
    override val isRequired: Boolean = false
    override val isConvenience: Boolean = false
    override val isOverride: Boolean get() = overrideStatus is OverrideStatus.Overrides
    private val overrideStatus: OverrideStatus<SirInit>? by lazy { computeIsOverride() }
    override lateinit var parent: SirDeclarationParent
    override val attributes: List<SirAttribute> by lazy {
        listOfNotNull(
            SirAttribute.NonOverride.takeIf { overrideStatus is OverrideStatus.Conflicts }
        )
    }
    override val errorType: SirType get() = SirType.never
    override val isAsync: Boolean get() = false
    override val bridges: List<SirBridge> get() = emptyList()
    override var body: SirFunctionBody?
        get() = null
        set(_) = Unit
}

internal class SirObjectAccessorVariableFromKtSymbol(
    override val ktSymbol: KaNamedClassSymbol,
    override val sirSession: SirSession,
) : SirVariable(), SirFromKtSymbol<KaNamedClassSymbol> {
    private class SirObjectAccessorGetterFromKtSymbol(
        override val ktSymbol: KaNamedClassSymbol,
        sirSession: SirSession,
    ) : SirAbstractGetter(sirSession), SirFromKtSymbol<KaNamedClassSymbol> {
        override val origin: SirOrigin by lazy { KotlinSource(ktSymbol) }
        override val documentation: String? get() = null
        override val attributes: List<SirAttribute> by lazy { this.translatedAttributes }
        override val errorType: SirType get() = if (ktSymbol.throwsAnnotation != null) SirType.any else SirType.never
        override val isAsync: Boolean get() = false
        override val fqName: FqName? by lazyWithSessions {
            ktSymbol.classId?.asSingleFqName()
                ?: return@lazyWithSessions null
        }
    }

    override lateinit var parent: SirDeclarationParent

    override val name: String get() = "shared"

    override val origin: SirOrigin = SirOrigin.ObjectAccessor(KotlinSource(ktSymbol))

    override val isInstance: Boolean get() = false
    override val isConstant: Boolean get() = false

    override val visibility: SirVisibility get() = SirVisibility.PUBLIC

    override val type: SirType by lazyWithSessions {
        ktSymbol.toSir().primaryDeclaration?.let { it as? SirScopeDefiningDeclaration }?.let { SirNominalType(it) }
            ?: error("Failed to translate object accessor base type $ktSymbol")
    }

    override val getter: SirGetter by lazy {
        SirObjectAccessorGetterFromKtSymbol(ktSymbol, sirSession).also {
            it.parent = this@SirObjectAccessorVariableFromKtSymbol
        }
    }
    override val setter: SirSetter? get() = null

    override val documentation: String? get() = null

    override val attributes: List<SirAttribute> by lazy {
        this.translatedAttributes + listOfNotNull(SirAttribute.NonOverride.takeIf { overrideStatus is OverrideStatus.Conflicts })
    }

    override val isOverride: Boolean
        get() = overrideStatus is OverrideStatus.Overrides

    private val overrideStatus: OverrideStatus<SirVariable>? by lazy { computeIsOverride() }

    override val modality: SirModality = SirModality.FINAL

    override val bridges: List<SirBridge> = emptyList()
}

private val KaClassType.isRegularClass: Boolean
    get() = (symbol as? KaClassSymbol)?.let { it.classKind == KaClassKind.CLASS } ?: false

private class IntersectionOverrideExtension(
    override val ktSymbol: KaCallableSymbol,
    override val sirSession: SirSession,
    private val sirClass: SirAbstractClassFromKtSymbol,
) : SirExtension(), SirFromKtSymbol<KaCallableSymbol> {

    private val classType = SirNominalType(sirClass)

    override val origin: SirOrigin = KotlinSource(ktSymbol)
    override val visibility: SirVisibility get() = SirVisibility.PUBLIC
    override val documentation: String? get() = null
    override var parent: SirDeclarationParent
        get() = sirClass.containingModule()
        set(_) = Unit
    override val attributes: List<SirAttribute> by lazy {
        buildList {
            addAll(this@IntersectionOverrideExtension.translatedOptInAttributes)
            addAll(sirClass.translatedOptInAttributes)
            replaceOrAddPropagatedUnavailability { extendedType.unavailableTypes }
            replaceOrAddPropagatedUnavailability { classType.unavailableTypes }
            add(SirAttribute.Documentation(SirVisibility.INTERNAL))
        }
    }
    override val declarations: MutableList<SirDeclaration> by lazyWithSessions {
        ktSymbol.toSir().allDeclarations.mapNotNull {
            SirRelocatedDeclaration(it, withoutBridges = true)
        }.toMutableList().onEach { it.parent = this }
    }
    override val constraints: List<SirTypeConstraint>
        get() = listOf(SirTypeConstraint.Conformance(classType))
    override val protocols: List<SirProtocol> get() = emptyList()
    override val extendedType: SirType by lazyWithSessions {
        SirNominalType(ktSymbol.getSirParent() as SirScopeDefiningDeclaration)
    }
}
