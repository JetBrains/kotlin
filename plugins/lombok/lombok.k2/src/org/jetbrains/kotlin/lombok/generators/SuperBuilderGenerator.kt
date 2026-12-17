/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.generators

import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.descriptors.Visibility
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.caches.FirCache
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.caches.getValue
import org.jetbrains.kotlin.fir.correspondingProperty
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirDeclarationOrigin
import org.jetbrains.kotlin.fir.declarations.FirResolvePhase
import org.jetbrains.kotlin.fir.declarations.FirTypeParameter
import org.jetbrains.kotlin.fir.declarations.builder.FirRegularClassBuilder
import org.jetbrains.kotlin.fir.declarations.builder.buildTypeParameter
import org.jetbrains.kotlin.fir.declarations.toPluginKey
import org.jetbrains.kotlin.fir.declarations.utils.isClass
import org.jetbrains.kotlin.fir.declarations.utils.modality
import org.jetbrains.kotlin.fir.diagnostics.ConeSimpleDiagnostic
import org.jetbrains.kotlin.fir.diagnostics.DiagnosticKind
import org.jetbrains.kotlin.fir.extensions.FirDeclarationPredicateRegistrar
import org.jetbrains.kotlin.fir.extensions.MemberGenerationContext
import org.jetbrains.kotlin.fir.extensions.NestedClassGenerationContext
import org.jetbrains.kotlin.fir.extensions.predicate.DeclarationPredicate
import org.jetbrains.kotlin.fir.moduleData
import org.jetbrains.kotlin.fir.plugin.createConstructor
import org.jetbrains.kotlin.fir.resolve.defaultType
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.scopes.impl.declaredMemberScope
import org.jetbrains.kotlin.fir.scopes.impl.toConeType
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeParameterSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirValueParameterSymbol
import org.jetbrains.kotlin.fir.toFirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.builder.buildErrorTypeRef
import org.jetbrains.kotlin.fir.types.builder.buildResolvedTypeRef
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.lombok.checkers.isSuperBuilderCapableClass
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations.SuperBuilder
import org.jetbrains.kotlin.lombok.config.lombokService
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.SpecialNames
import org.jetbrains.kotlin.types.Variance

class SuperBuilderGenerator(session: FirSession) : AbstractBuilderGenerator<SuperBuilder>(session) {
    companion object {
        const val CLASS_TYPE_PARAMETER_INDEX_FROM_END = 2
        const val BUILDER_TYPE_PARAMETER_INDEX_FROM_END = 1
        private val startProjectionsList = listOf(ConeStarProjection, ConeStarProjection)
        private val SELF = Name.identifier("self")
        private val BUILDER_PARAMETER = Name.identifier("b")
        private const val IMPL_SUFFIX = "Impl"

        private val PREDICATE = DeclarationPredicate.create {
            annotated(
                listOf(
                    LombokNames.SUPER_BUILDER,
                    LombokNames.EXPERIMENTAL_SUPER_BUILDER,
                )
            )
        }
    }

    override fun FirDeclarationPredicateRegistrar.registerPredicates() {
        register(PREDICATE)
    }

    override fun FirClassSymbol<*>.getDescriptionsOfBuilderClass(): List<BuilderDescription<SuperBuilder>> {
        // The containing class is always the entity, never its companion — `createEmptyBuilderClass` always
        // nests the builder under the entity — so this covers companion-declared `@Builder` functions too.
        val entitySymbol = getContainingClassSymbol() as? FirClassSymbol<*> ?: return emptyList()
        val builderClassName = name.asString()
        return builderDescriptionsCache.getValue(entitySymbol).orEmpty().filter { (builder, ownerDeclarationSymbol) ->
            val shortName = builder.getBuilderClassShortName(ownerDeclarationSymbol) ?: return@filter false
            val implName = entitySymbol.separateBuilderImplClassName(shortName)
            shortName == builderClassName || implName == builderClassName
        }
    }

    private val processedSymbolsForClassesWithBuilders: FirCache<FirClassSymbol<*>, Boolean, Nothing?> =
        session.firCachesFactory.createCache { true }

    /**
     * Builder class for @SuperBuilder is abstract for abstract/sealed class to instantiate,
     * or open for open/final class to instantiate
     */
    override fun getBuilderModality(owner: FirClassSymbol<*>): Modality {
        return when (val modality = owner.rawStatus.modality) {
            null, Modality.FINAL -> Modality.OPEN
            Modality.SEALED -> if (owner.hasJavaOrigin) Modality.OPEN else Modality.ABSTRACT
            else -> modality
        }
    }

    override fun getToBuilderModality(owner: FirClassSymbol<*>): Modality {
        val ownerModality = owner.rawStatus.modality
        return if (!owner.hasJavaOrigin && (ownerModality == Modality.ABSTRACT || ownerModality == Modality.SEALED)) {
            // An abstract class has no builder implementation to return,
            // so its `toBuilder()` is left for the subclasses to implement.
            Modality.ABSTRACT
        } else {
            Modality.OPEN
        }
    }

    override fun getBuilder(symbol: FirBasedSymbol<*>): SuperBuilder? {
        return lombokService.getSuperBuilder(symbol)
    }

    override fun getExtraTypeArguments(): List<ConeTypeProjection> {
        return startProjectionsList
    }

    override fun getBuilderType(builderSymbol: FirClassSymbol<*>): ConeKotlinType? {
        return if (builderSymbol.origin.toPluginKey<BuilderGeneratorKey>()?.type is BuilderDeclarationType.Class.BuilderImpl) {
            builderSymbol.resolvedSuperTypeRefs[0].coneType.typeArguments.lastOrNull() as? ConeKotlinType
        } else {
            builderSymbol.typeParameterSymbols.elementAtOrNull(builderSymbol.typeParameterSymbols.size - BUILDER_TYPE_PARAMETER_INDEX_FROM_END)?.defaultType
        }
    }

    override fun shouldSkipClass(classSymbol: FirClassSymbol<*>): Boolean {
        return false
    }

    /**
     * A primary constructor parameter declared without `val` is usually passed up to the superclass constructor,
     * as `make` in `class Car(make: String, val doors: Int) : Vehicle(make)`: when a superclass builder already
     * has a field of that name, `build()` takes the value from there, and the builder of the subclass doesn't
     * declare one of its own. Otherwise, it is a builder field like any other, as for `@Builder`.
     */
    override fun FirClassSymbol<*>.inheritsBuilderItem(item: BuilderItem): Boolean {
        val parameter = item.variable as? FirValueParameterSymbol ?: return false
        if (parameter.correspondingProperty != null) return false
        var superBuilder = superClassSymbolExcludingAny()
        while (superBuilder != null) {
            var found = false
            session.declaredMemberScope(superBuilder, memberRequiredPhase = null).processPropertiesByName(item.name) {
                found = true
            }
            if (found) return true
            superBuilder = superBuilder.superClassSymbolExcludingAny()
        }
        return false
    }

    override fun FirClassSymbol<*>.separateBuilderImplClassName(builderClassName: String): String? {
        if (!hasJavaOrigin && instantiatable) return builderClassName + IMPL_SUFFIX
        return null
    }

    // A Java subclass compiled by Lombok declares a static `builder()` of its own, which can't hide a final one.
    override val builderFactoryModality: Modality
        get() = Modality.OPEN

    override val builderItemFieldVisibility: Visibility
        get() = Visibilities.Protected

    override val builderItemFieldModality: Modality
        get() = Modality.OPEN

    override val builderConstructorVisibility: Visibility
        get() = Visibilities.Public

    override val builderBaseClassModality: Modality
        get() = Modality.ABSTRACT

    override fun MutableMap<Name, MutableList<FirNamedFunctionSymbol>>.addSpecialBuilderMethods(
        builder: SuperBuilder,
        builderSymbol: FirClassSymbol<*>,
        ownerDeclarationSymbol: FirBasedSymbol<*>,
        substitutor: ConeSubstitutor,
        existingFunctionNames: Set<Name>,
    ) {
        // Don't care about manually written builder classes without specified type parameters
        // Because they are anyway incorrect, Lombok reports Java errors on them and doesn't generate corresponding code
        val builderType = getBuilderType(builderSymbol) ?: return
        val classType = (if (builderSymbol.origin.toPluginKey<BuilderGeneratorKey>()?.type is BuilderDeclarationType.Class.BuilderImpl) {
            builderSymbol.resolvedSuperTypeRefs[0].coneType.typeArguments.let { it.getOrNull(it.size - 2) } as? ConeKotlinType
        } else {
            builderSymbol.typeParameterSymbols.elementAtOrNull(builderSymbol.typeParameterSymbols.size - CLASS_TYPE_PARAMETER_INDEX_FROM_END)?.defaultType
        }) ?: return

        val superClassSymbol = (ownerDeclarationSymbol as? FirClassSymbol)?.superClassSymbolExcludingAny()
        val isOverride = builderSymbol.modality != Modality.ABSTRACT ||
                superClassSymbol != null && session.lombokService.getSuperBuilder(superClassSymbol) != null
        addFunctionIfNotClashingWithSources(SELF, existingFunctionNames, allowGeneratedClash = false) {
            builderSymbol.createJavaOrKotlinMemberFunction(
                it,
                valueParameters = emptyList(),
                returnTypeRef = builderType.toFirResolvedTypeRef(),
                visibility = Visibilities.Protected,
                modality = builderSymbol.modality,
                isOverride = isOverride,
                key = BuilderGeneratorKey(BuilderDeclarationType.Function.Self)
            )
        }
        val buildMethodName = Name.identifier(builder.buildMethodName)
        addFunctionIfNotClashingWithSources(buildMethodName, existingFunctionNames, allowGeneratedClash = false) {
            builderSymbol.createJavaOrKotlinMemberFunction(
                it,
                valueParameters = emptyList(),
                returnTypeRef = classType.toFirResolvedTypeRef(),
                visibility = Visibilities.Public,
                modality = builderSymbol.modality,
                isOverride = isOverride,
                key = BuilderGeneratorKey(
                    BuilderDeclarationType.Function.Build(
                        ownerDeclarationSymbol, lombokService.config.singularUseGuava
                    )
                )
            )
        }
    }

    override fun SuperBuilder.getSpecialBuilderMethodNames(): List<Name> = listOf(SELF, Name.identifier(buildMethodName))

    override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> {
        val names = super.getCallableNamesForClass(classSymbol, context)
        return if (classSymbol.builderConstructorParameterType() != null) names + SpecialNames.INIT else names
    }

    override fun generateConstructors(context: MemberGenerationContext): List<FirConstructorSymbol> {
        val builderType = context.owner.builderConstructorParameterType() ?: return super.generateConstructors(context)
        val key = BuilderGeneratorKey(BuilderDeclarationType.BuilderConstructor(lombokService.config.singularUseGuava))
        val constructor = createConstructor(context.owner, key) {
            visibility = Visibilities.Protected
            valueParameter(BUILDER_PARAMETER, builderType)
        }
        return listOf(constructor.symbol)
    }

    /**
     * The type of the builder a Kotlin entity is constructed from, `EntityBuilder<*, *>`, if the entity gets a
     * constructor taking it (see [BuilderDeclarationType.BuilderConstructor]). The constructor delegates to the
     * primary one, so an entity without it gets none.
     */
    private fun FirClassSymbol<*>.builderConstructorParameterType(): ConeKotlinType? {
        if (hasJavaOrigin || this !is FirRegularClassSymbol || !isSuperBuilderCapableClass) return null
        @OptIn(DirectDeclarationsAccess::class)
        if (declarationSymbols.none { it is FirConstructorSymbol && it.isPrimary }) return null
        val [builder, ownerDeclarationSymbol] = builderDescriptionsCache.getValue(this)?.singleOrNull() ?: return null
        val builderClassName = builder.getBuilderClassShortName(ownerDeclarationSymbol) ?: return null
        return classId.createNestedClassId(Name.identifier(builderClassName)).constructClassLikeType(
            (typeParameterSymbols.map { it.toConeType() } + startProjectionsList).toTypedArray()
        )
    }

    override fun FirRegularClassBuilder.completeBuilder(
        classSymbol: FirClassSymbol<*>,
        builderSymbol: FirClassSymbol<*>,
        builder: SuperBuilder,
        context: NestedClassGenerationContext,
        typeParametersMapping: Map<FirTypeParameterSymbol, FirTypeParameter>,
        isImplementation: Boolean,
    ) {
        val builderTypeArguments = typeParameters.map { it.toConeType() as ConeTypeProjection }.toTypedArray()
        if (isImplementation) {
            // `ThisClassBuilderImpl` always extends `ThisClassBuilder` of the same entity
            val builderName = Name.identifier(builderSymbol.name.asString().removeSuffix(IMPL_SUFFIX))
            val builderClassSymbol = classSymbol.existingBuilder(builderName)
                ?: builderClassesCache.getValue(BuilderKey(classSymbol, builderName), context)
            superTypeRefs += builderClassSymbol?.constructType(
                typeArguments = arrayOf(
                    *builderTypeArguments,
                    classSymbol.constructType(builderTypeArguments),
                    builderSymbol.constructType(builderTypeArguments),
                )
            )?.toFirResolvedTypeRef() ?: session.builtinTypes.anyType
            return
        }

        // C & B type parameters are for API builder class only
        val classTypeParameterSymbol = FirTypeParameterSymbol()
        val builderTypeParameterSymbol = FirTypeParameterSymbol()
        val key = BuilderGeneratorKey(BuilderDeclarationType.Class.Builder)
        typeParameters += buildTypeParameter {
            moduleData = session.moduleData
            origin = FirDeclarationOrigin.Java.Plugin(key)
            resolvePhase = FirResolvePhase.ANALYZED_DEPENDENCIES
            this.name = Name.identifier("C")
            symbol = classTypeParameterSymbol
            containingDeclarationSymbol = builderSymbol
            variance = Variance.INVARIANT
            isReified = false
            bounds += buildResolvedTypeRef {
                coneType = classSymbol.constructType(builderTypeArguments)
            }
        }
        typeParameters += buildTypeParameter {
            moduleData = session.moduleData
            origin = FirDeclarationOrigin.Java.Plugin(key)
            resolvePhase = FirResolvePhase.ANALYZED_DEPENDENCIES
            this.name = Name.identifier("B")
            symbol = builderTypeParameterSymbol
            containingDeclarationSymbol = builderSymbol
            variance = Variance.INVARIANT
            isReified = false
            bounds += buildResolvedTypeRef {
                coneType = builderSymbol.constructType(
                    typeArguments = arrayOf(
                        *builderTypeArguments,
                        classTypeParameterSymbol.defaultType,
                        builderTypeParameterSymbol.defaultType,
                    )
                )
            }
        }

        val substitutor = substitutorByMap(typeParametersMapping.entries.associate { it.key to it.value.toConeType() }, session)
        val superTypeRef = classSymbol.resolvedSuperTypeRefs.firstNotNullOfOrNull { superTypeRef ->
            val superTypeSymbol = superTypeRef.toRegularClassSymbol(session) ?: return@firstNotNullOfOrNull null

            if (!superTypeSymbol.isClass) return@firstNotNullOfOrNull null

            // The builder name derived from '@SuperBuilder' cannot be configured via the annotation and is always based on configuration.
            // Compilation also does not always have access to a super type's source-retained '@SuperBuilder' annotation,
            // in particular when the super type is from a dependency.
            // Therefore, compute the builder name directly instead of using 'getBuilderClassShortName()'.
            // If a symbol for that name does not exist in the super type, then a builder cannot be generated.
            val builderName = session.lombokService.config.builderClassName
                // For implementation, we should get ThisClassBuilderImpl : ThisClassBuilder, for API, ThisClassBuilder : BaseClassBuilder
                .replace("*", superTypeSymbol.name.asString())
                .let { Name.identifier(it) }

            if (processedSymbolsForClassesWithBuilders.getValueIfComputed(classSymbol) != null) {
                return@firstNotNullOfOrNull buildErrorTypeRef {
                    diagnostic = ConeSimpleDiagnostic(
                        "Loop in supertypes involving ${superTypeSymbol.classId}",
                        DiagnosticKind.LoopInSupertype,
                    )
                }
            } else {
                // Use the mutating `getValue` because the `FirCache` doesn't provide API for elements putting
                require(processedSymbolsForClassesWithBuilders.getValue(classSymbol))
            }

            val builderKey = BuilderKey(superTypeSymbol, builderName)
            val existingBuilder = superTypeSymbol.existingBuilder(builderName)
            val typeArguments = superTypeRef.coneType.typeArguments.mapIndexed { index, projection ->
                substitutor.substituteArgument(projection, index) ?: projection
            }.toTypedArray()
            if (existingBuilder != null) {
                existingBuilder.constructType(
                    typeArguments = arrayOf(
                        *typeArguments,
                        classTypeParameterSymbol.defaultType,
                        builderTypeParameterSymbol.defaultType,
                    )
                ).toFirResolvedTypeRef()
            } else {
                val superBuilder = builderClassesCache.getValue(builderKey, context) ?: return@firstNotNullOfOrNull null

                superBuilder.constructType(
                    typeArguments = arrayOf(
                        *typeArguments,
                        classTypeParameterSymbol.defaultType,
                        builderTypeParameterSymbol.defaultType,
                    )
                ).toFirResolvedTypeRef()
            }
        }

        superTypeRefs += superTypeRef ?: session.builtinTypes.anyType
    }

    override fun MutableList<BuilderDescription<SuperBuilder>>.addAnnotatedCallables(
        owner: FirRegularClassSymbol,
    ) {
        // do nothing. @SuperBuilder does not support callables
    }
}
