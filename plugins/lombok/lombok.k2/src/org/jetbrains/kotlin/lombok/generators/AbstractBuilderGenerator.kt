/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.generators

import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.descriptors.*
import org.jetbrains.kotlin.descriptors.java.JavaVisibilities
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.StandardTypes
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.hasExplicitReturnType
import org.jetbrains.kotlin.fir.analysis.checkers.typeParameterSymbols
import org.jetbrains.kotlin.fir.caches.FirCache
import org.jetbrains.kotlin.fir.caches.createCache
import org.jetbrains.kotlin.fir.caches.firCachesFactory
import org.jetbrains.kotlin.fir.caches.getValue
import org.jetbrains.kotlin.fir.declarations.*
import org.jetbrains.kotlin.fir.declarations.builder.FirRegularClassBuilder
import org.jetbrains.kotlin.fir.declarations.builder.buildOuterClassTypeParameterRef
import org.jetbrains.kotlin.fir.declarations.builder.buildTypeParameterCopy
import org.jetbrains.kotlin.fir.declarations.impl.FirResolvedCallableDeclarationStatusImpl
import org.jetbrains.kotlin.fir.declarations.impl.FirResolvedClassLikeDeclarationStatusImpl
import org.jetbrains.kotlin.fir.declarations.utils.*
import org.jetbrains.kotlin.fir.extensions.*
import org.jetbrains.kotlin.fir.java.JavaScopeProvider
import org.jetbrains.kotlin.fir.java.MutableJavaTypeParameterStack
import org.jetbrains.kotlin.fir.java.declarations.*
import org.jetbrains.kotlin.fir.plugin.createDefaultConstructor
import org.jetbrains.kotlin.fir.plugin.createMemberFunction
import org.jetbrains.kotlin.fir.plugin.createMemberProperty
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.defaultType
import org.jetbrains.kotlin.fir.resolve.diagnostics.ConeTypeMismatch
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.resolve.substitution.ConeSubstitutor
import org.jetbrains.kotlin.fir.resolve.substitution.substitutorByMap
import org.jetbrains.kotlin.fir.scopes.impl.toConeType
import org.jetbrains.kotlin.fir.scopes.kotlinScopeProvider
import org.jetbrains.kotlin.fir.scopes.processAllCallables
import org.jetbrains.kotlin.fir.scopes.processClassifiersByName
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.*
import org.jetbrains.kotlin.fir.toEffectiveVisibility
import org.jetbrains.kotlin.fir.toFirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.*
import org.jetbrains.kotlin.fir.types.jvm.FirJavaTypeRef
import org.jetbrains.kotlin.load.java.structure.JavaClass
import org.jetbrains.kotlin.load.java.structure.JavaClassifierType
import org.jetbrains.kotlin.load.java.structure.JavaPrimitiveType
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics.NotIncludedReason
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.lombok.LombokNames.TABLE_ID
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations.AbstractBuilder
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations.Singular
import org.jetbrains.kotlin.lombok.config.LombokService
import org.jetbrains.kotlin.lombok.config.lombokService
import org.jetbrains.kotlin.lombok.generators.kotlin.buildJvmStaticAnnotationCallOrError
import org.jetbrains.kotlin.lombok.generators.kotlin.findAnnotationOnPropertyOrField
import org.jetbrains.kotlin.lombok.generators.kotlin.isCompanionNeeded
import org.jetbrains.kotlin.lombok.generators.kotlin.promotedPropertiesByName
import org.jetbrains.kotlin.lombok.java.*
import org.jetbrains.kotlin.name.*
import org.jetbrains.kotlin.name.Name.identifier
import org.jetbrains.kotlin.utils.addIfNotNull
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

sealed class BuilderDeclarationType {
    sealed class Class : BuilderDeclarationType() {
        object Builder : Class()
        object BuilderImpl : Class()
    }

    object Field : BuilderDeclarationType()

    class DefaultFlagField(val fieldName: Name) : BuilderDeclarationType()

    /**
     * `protected constructor(b: EntityBuilder<*, *>)` of a Kotlin `@SuperBuilder` entity: Lombok's way to construct
     * an entity from its builder, which a Java subclass compiled by Lombok calls as `super(b)`.
     * [useGuavaForSingular] means the same as for [Function.Build].
     */
    class BuilderConstructor(val useGuavaForSingular: Boolean) : BuilderDeclarationType()

    sealed class Function : BuilderDeclarationType() {
        object Setter : Function()

        /**
         * [entitySymbol] links this generated `build()` to the declaration `@Builder` was placed on, so that
         * IR invokes exactly the entity constructor this `build()` belongs to. That is needed because a class
         * may carry several `@Builder`-annotated secondary constructors, whose fields the FIR side merges
         * into a single builder class.
         *
         * For a class-level `@Builder` this is the class's own symbol, which matches no constructor - and
         * rightly so, as the entity's primary/only constructor is unambiguous there.
         *
         * fir2ir records this very symbol on the declaration it produces, so the two sides are tied together
         * by identity rather than by declaration names or source offsets.
         *
         * [useGuavaForSingular] is `lombok.singular.useGuava`: whether `build()` produces a Guava immutable
         * collection for a `@Singular` field, whatever collection type the field is declared with.
         */
        class Build(val entitySymbol: FirBasedSymbol<*>, val useGuavaForSingular: Boolean) : Function()

        /** Used for `@SuperBuilder` */
        object Self : Function()
        object Builder : Function()
        object ToBuilder : Function()
    }

    sealed class SingularFunction(val fieldName: Name) : Function() {
        class AddSingle(fieldName: Name) : SingularFunction(fieldName)
        class AddAll(fieldName: Name) : SingularFunction(fieldName)
        class Clear(fieldName: Name) : SingularFunction(fieldName)
    }
}

class BuilderGeneratorKey(val type: BuilderDeclarationType) : LombokDeclarationKey()

abstract class AbstractBuilderGenerator<T : AbstractBuilder>(session: FirSession) :
    FirDeclarationGenerationExtension(session) {
    companion object {
        private val TO_BUILDER = identifier("toBuilder")

        // We use this function both for filtering properties in resolve (in this context only null/non-null is important),
        // and for reporting diagnostics in checkers.
        internal fun FirPropertySymbol.whyNotIncludedInBuilder(
            parameterNames: Set<Name>,
            resolveInProcess: Boolean,
        ): NotIncludedReason? = when {
            // Currently it's not important if property has backing field or not to include it in builder,
            // but even if it is included, we don't want to report anything as we consider the situation as questionable.
            // See also KT-90822.
            !resolveInProcess && !hasBackingField && hasExplicitReturnType-> NotIncludedReason.HAS_NO_BACKING_FIELD
            // If we have parameters, we never include any properties,
            // but we don't report ones that have matching names (as in fact they are INCLUDED as parameters).
            name in parameterNames -> NotIncludedReason.NOT_REPORTED
            // Don't report and don't include static properties or properties whose names start with a dollar sign,
            // independent of whether we have constructor parameters.
            isStatic || isExcludedByDollarPrefix -> NotIncludedReason.NOT_REPORTED
            // Here we may move @Builder to a constructor to avoid the diagnostics.
            parameterNames.isNotEmpty() -> NotIncludedReason.CLASS_PROPERTY_IN_PRESENCE_OF_PARAMETERS
            isVal -> NotIncludedReason.VAL_BODY_PROPERTY
            // Both next situations are errors (it's assumed that the type should be added and properties will be included),
            // but during resolve we may check only first one.
            @OptIn(SymbolInternals::class) fir.returnTypeRef is FirImplicitTypeRef -> NotIncludedReason.HAS_IMPLICIT_RETURN_TYPE
            !resolveInProcess && !hasExplicitReturnType -> NotIncludedReason.HAS_IMPLICIT_RETURN_TYPE
            else -> null
        }
    }

    protected val lombokService: LombokService
        get() = session.lombokService

    protected data class BuilderKey(val owner: FirClassSymbol<*>, val name: Name)

    protected val builderClassesCache: FirCache<BuilderKey, FirRegularClassSymbol?, NestedClassGenerationContext> =
        session.firCachesFactory.createCache(::createAndInitializeBuilder)

    protected val builderDescriptionsCache: FirCache<FirClassSymbol<*>, List<BuilderDescription<T>>?, Nothing?> =
        session.firCachesFactory.createCache(::extractBuilderDescriptions)

    protected class GeneratedCallables(
        val functions: Map<Name, List<FirNamedFunctionSymbol>>,
        val variables: Map<Name, List<FirVariableSymbol<*>>>,
    )

    // Lombok doesn't add a new function/field/property if a declaration with the same name already exists disregarding parameters.
    // It means the multimap with several declarations on the same name is unnecessary.
    // But we have to distinguish between functions and fields/properties because it's allowed to have a function and a field/property with the same name.
    private val callablesCache: FirCache<FirClassSymbol<*>, GeneratedCallables?, MemberGenerationContext> =
        session.firCachesFactory.createCache(::createCallables)

    /**
     * Modality of a builder class that should instantiate [owner]
     */
    protected abstract fun getBuilderModality(owner: FirClassSymbol<*>): Modality

    protected abstract fun getToBuilderModality(owner: FirClassSymbol<*>): Modality

    protected abstract fun getBuilder(symbol: FirBasedSymbol<*>): T?

    protected abstract fun getExtraTypeArguments(): List<ConeTypeProjection>

    protected abstract fun getBuilderType(builderSymbol: FirClassSymbol<*>): ConeKotlinType?

    protected abstract fun shouldSkipClass(classSymbol: FirClassSymbol<*>): Boolean

    /**
     * Returns (name to symbol) mapping for functions that are specific to a particular builder (`@Builder` or `@SuperBuilder`)
     */
    protected abstract fun MutableMap<Name, MutableList<FirNamedFunctionSymbol>>.addSpecialBuilderMethods(
        builder: T,
        builderSymbol: FirClassSymbol<*>,
        ownerDeclarationSymbol: FirBasedSymbol<*>,
        substitutor: ConeSubstitutor,
        existingFunctionNames: Set<Name>,
    )

    /**
     * Returns names that are specific to a particular builder (`@Builder` or `@SuperBuilder`)
     */
    protected abstract fun T.getSpecialBuilderMethodNames(): List<Name>

    /**
     * Modifies the builder class declaration specifically to a particular builder (`@Builder` or `@SuperBuilder`)
     */
    protected abstract fun FirRegularClassBuilder.completeBuilder(
        classSymbol: FirClassSymbol<*>,
        builderSymbol: FirClassSymbol<*>,
        builder: T,
        context: NestedClassGenerationContext,
        typeParametersMapping: Map<FirTypeParameterSymbol, FirTypeParameter>,
        isImplementation: Boolean,
    )

    /**
     * Called as early as STATUS, so only names are computed here, from raw declarations and compiler-required
     * annotations. The result may contain some extra names: [createCallables] decides what is actually generated.
     */
    override fun getCallableNamesForClass(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): Set<Name> {
        return buildSet {
            if (classSymbol.generatedBuilderClassKey != null) {
                add(SpecialNames.INIT)
            }

            val entitySymbol = classSymbol.entitySymbolForCallables() ?: return@buildSet

            if (!classSymbol.isCompanion) {
                for ([builder, _, items] in classSymbol.getDescriptionsOfBuilderClass()) {
                    addAll(builder.getSpecialBuilderMethodNames())
                    for (item in items) {
                        add(item.name)
                        if (item.hasDefaultField(classSymbol)) {
                            add(item.name.toDefaultFieldName())
                        }
                        add(item.name.toMethodName(builder))
                        val nameInSingularForm = item.singular?.getNameInSingularForm(item.name) ?: continue
                        add(nameInSingularForm.toMethodName(builder))
                        add(item.name.toClearMethodName())
                    }
                }
            }

            builderDescriptionsCache.getValue(entitySymbol)?.forEach { (builder, ownerDeclarationSymbol) ->
                builder.getBuilderFactoryName(ownerDeclarationSymbol, containingClassSymbol = classSymbol)?.let(::add)
                if (builder.generatesToBuilder(classSymbol)) {
                    add(TO_BUILDER)
                }
            }
        }
    }

    override fun getNestedClassifiersNames(classSymbol: FirClassSymbol<*>, context: NestedClassGenerationContext): Set<Name> {
        return getBuilderNames(classSymbol)
    }

    /**
     * The entity whose builder annotations define the `builder()`/`toBuilder()` functions of [this] class, or `null` if there is none.
     */
    private fun FirClassSymbol<*>.entitySymbolForCallables(): FirClassSymbol<*>? {
        return if (isCompanion) {
            // `@Builder` never applies to an object, so a companion is never an entity itself: it merely hosts
            // the `@JvmStatic` `builder()` functions of its containing entity, emulating Java's static factory
            // methods. Hence, the annotations are looked up on that entity — `extractBuilderDescriptions`
            // collects both the entity's own ones and any declared inside this very companion.
            getContainingClassSymbol() as? FirClassSymbol<*> // `null` for a malformed top-level `companion object` (KT-89378)
        } else {
            this
        }
    }

    private fun calculateBuilderVariables(entityClass: FirRegularClass, declaration: FirBasedSymbol<*>): List<FirVariableSymbol<*>> {
        return when (declaration) {
            is FirRegularClassSymbol -> {
                // Only a plain Java class builds from its fields, the way real Lombok does. A record has none
                // to speak of, and a Kotlin class is built from its primary constructor's value parameters:
                // `build()` has that constructor to call and nothing else (no body vals and vars).
                @OptIn(DirectDeclarationsAccess::class)
                val declarations = entityClass.declarations
                if (entityClass is FirJavaClass && !entityClass.isRecord) {
                    declarations.mapNotNull { declaration ->
                        (declaration as? FirJavaField)?.symbol?.takeIf {
                            // Lombok does not include static fields or those which begin with a dollar sign.
                            !(it.isStatic || it.isExcludedByDollarPrefix)
                        }
                    }
                } else {
                    // Looked up among the raw declarations, not via `primaryConstructorIfAny`: the latter builds the
                    // declared member scope, running every extension's constructor generation for the entity, which is
                    // not allowed while the builder class is still in SUPER_TYPES. No extension generates a primary one.
                    val primaryConstructor = declarations.firstNotNullOfOrNull { declaration ->
                        (declaration as? FirConstructor)?.takeIf { it.isPrimary }
                    }
                    val valueParameterSymbols = primaryConstructor?.symbol?.valueParameterSymbols.orEmpty()
                    val parameterNames = valueParameterSymbols.mapTo(mutableSetOf()) { it.name }

                    valueParameterSymbols + declarations.mapNotNull { declaration ->
                        (declaration as? FirProperty)?.takeIf {
                            it.symbol.whyNotIncludedInBuilder(parameterNames, resolveInProcess = true) == null
                        }?.symbol
                    }
                }
            }
            is FirConstructorSymbol -> declaration.valueParameterSymbols
            is FirNamedFunctionSymbol -> declaration.valueParameterSymbols
            else -> emptyList()
        }
    }

    protected fun calculateBuilderItems(
        entityClass: FirRegularClass,
        declaration: FirBasedSymbol<*>,
        promotedProperties: Map<Name, FirPropertySymbol>,
    ): List<BuilderItem> {
        return calculateBuilderVariables(entityClass, declaration).mapNotNull { variable ->
            // A declaration the parser could not read a name off - `val )` and the like - carries the special
            // name `<no name provided>`, and every name the builder derives from it (`name$set`, a prefixed
            // setter, `clearName`) asks that name for an identifier, which a special name refuses with an
            // `IllegalStateException`. Nothing sensible can be generated for such an item anyway: skip it,
            // the way `FirLombokBuilderChecker` skips it when reporting.
            if (variable.name.isSpecial) return@mapNotNull null

            val property = (variable as? FirPropertySymbol) ?: promotedProperties[variable.name]
            val singularAnnotation = variable.getCompilerRequiredAnnotationByClassId(LombokNames.SINGULAR_ID)
                ?: property?.findAnnotationOnPropertyOrField(LombokNames.SINGULAR_ID)
            BuilderItem(
                variable,
                singular = singularAnnotation?.let { Singular.extract(it, session) },
                // Kotlin default arguments are always recognized as builder defaults.
                // '@Builder.Default' is recognized as a default value when it is present on a property with an initializer.
                hasBuilderDefault = (variable as? FirValueParameterSymbol)?.hasDefaultValue == true ||
                        (property?.hasInitializer == true &&
                                property.findAnnotationOnPropertyOrField(LombokNames.BUILDER_DEFAULT_ID) != null),
            )
        }
    }

    override fun generateFunctions(callableId: CallableId, context: MemberGenerationContext?): List<FirNamedFunctionSymbol> {
        val classSymbol = context?.owner ?: return emptyList()
        return callablesCache.getValue(classSymbol, context)?.let {
            it.functions[callableId.callableName]
        } ?: emptyList()
    }

    @UnsafePluginApi
    override fun generateFields(callableId: CallableId, context: MemberGenerationContext?): List<FirFieldSymbol> {
        return generateVariables<FirFieldSymbol>(callableId, context)
    }

    override fun generateProperties(callableId: CallableId, context: MemberGenerationContext?): List<FirPropertySymbol> {
        return generateVariables<FirPropertySymbol>(callableId, context)
    }

    private inline fun <reified V : FirVariableSymbol<*>> generateVariables(
        callableId: CallableId,
        context: MemberGenerationContext?,
    ): List<V> {
        val classSymbol = context?.owner ?: return emptyList()
        return callablesCache.getValue(classSymbol, context)?.let {
            it.variables[callableId.callableName]?.filterIsInstance<V>()
        } ?: emptyList()
    }

    override fun generateNestedClassLikeDeclaration(
        owner: FirClassSymbol<*>,
        name: Name,
        context: NestedClassGenerationContext,
    ): FirClassLikeSymbol<*>? {
        return builderClassesCache.getValue(BuilderKey(owner, name), context)
    }

    override fun generateConstructors(context: MemberGenerationContext): List<FirConstructorSymbol> {
        val key = context.owner.generatedBuilderClassKey ?: return emptyList()
        val constructor = createDefaultConstructor(
            context.owner,
            key,
            visibility = if (context.owner.hasJavaOrigin) JavaVisibilities.PackageVisibility else builderConstructorVisibility,
            generateDelegatedNoArgConstructorCall = !context.owner.hasJavaOrigin
        )
        return listOf(constructor.symbol)
    }

    private val FirClassSymbol<*>.builderGeneratorKey: BuilderGeneratorKey?
        get() = when (val origin = origin) {
            is FirDeclarationOrigin.Plugin -> origin.key
            is FirDeclarationOrigin.Java.Plugin -> origin.key
            else -> null
        } as? BuilderGeneratorKey

    /**
     * The key of [this] if it is a builder class this generator produced, `null` otherwise.
     *
     * `createEmptyBuilderClass` builds the class alone; the constructor `builder()` and `toBuilder()` call has to
     * be generated separately, and only for the builder class.
     */
    private val FirClassSymbol<*>.generatedBuilderClassKey: BuilderGeneratorKey?
        get() {
            val key = builderGeneratorKey
            return key?.takeIf {
                it.type is BuilderDeclarationType.Class.Builder || it.type is BuilderDeclarationType.Class.BuilderImpl
            }
        }

    override fun needsCompanionObject(
        classSymbol: FirRegularClassSymbol,
        context: CompanionObjectGenerationContext,
    ): GeneratedDeclarationKey? {
        if (!isCompanionNeeded(classSymbol)) return null
        val builderDescriptions = builderDescriptionsCache.getValue(classSymbol) ?: return null
        return runIf(!builderDescriptions.all {
            // Regular (non-"static") builder owners requires factory in a class, not in its companion
            // null value of builderMethodName suppresses the factory creation at all
            it.ownerDeclarationSymbol.isNamedNeitherStaticNorCompanionFunction || it.builder.builderMethodName == null
        }) { LombokCompanionObjectKey }
    }

    /**
     * The same class can have both builder and entity methods in case of names clashing.
     * That's why we need to use both [addBuilderCallables] and [addEntityMethods].
     */
    private fun createCallables(classSymbol: FirClassSymbol<*>, context: MemberGenerationContext): GeneratedCallables? {
        val entitySymbol = classSymbol.entitySymbolForCallables() ?: return null
        if (shouldSkipClass(entitySymbol)) return null
        val existingFunctionNames = mutableSetOf<Name>()
        val existingVariableNames = mutableSetOf<Name>()

        context.declaredScope?.processAllCallables {
            when (it) {
                is FirNamedFunctionSymbol -> {
                    existingFunctionNames.add(it.name)
                }
                is FirFieldSymbol,
                is FirPropertySymbol,
                    -> {
                    existingVariableNames.add(it.name)
                }
            }
        }

        val generatedFunctions = mutableMapOf<Name, MutableList<FirNamedFunctionSymbol>>()
        val generatedVariables = mutableMapOf<Name, MutableList<FirVariableSymbol<*>>>()

        if (!classSymbol.isCompanion) {
            // Builder functions always belong to builder class in Java and Kotlin.
            context(generatedFunctions, generatedVariables) {
                addBuilderCallables(classSymbol, existingFunctionNames, existingVariableNames, context.typeResolver)
            }
        }

        builderDescriptionsCache.getValue(entitySymbol)?.let { builderDescriptions ->
            generatedFunctions.addEntityMethods(
                builderDescriptions,
                entitySymbol,
                existingFunctionNames,
                containingClassSymbol = classSymbol,
                typeResolver = context.typeResolver,
            )
        }

        return runIf(generatedFunctions.isNotEmpty() || generatedVariables.isNotEmpty()) {
            GeneratedCallables(generatedFunctions, generatedVariables)
        }
    }

    context(
        generatedFunctions: MutableMap<Name, MutableList<FirNamedFunctionSymbol>>,
        generatedVariables: MutableMap<Name, MutableList<FirVariableSymbol<*>>>
    )
    private fun addBuilderCallables(
        builderSymbol: FirClassSymbol<*>,
        existingFunctionNames: Set<Name>,
        existingVariableNames: Set<Name>,
        typeResolver: PluginTypeResolver?,
    ) {
        @OptIn(SymbolInternals::class)
        val builderFir = builderSymbol.fir as? FirRegularClass
        val isExplicitBuilder = builderSymbol.generatedBuilderClassKey == null
        val builderClassNames = hashSetOf<String>()
        val superClassSymbol = builderSymbol.superClassSymbolExcludingAny()

        for ((builder, ownerDeclarationSymbol, items) in builderSymbol.getDescriptionsOfBuilderClass()) {
            val builderClassName = builder.builderClassName ?: session.lombokService.config.builderClassName
            val allowSetterClashes = builderClassName !in builderClassNames
            builderClassNames += builderClassName

            val typeParametersMapping = ownerDeclarationSymbol.extractTypeParametersMapping(
                newContainingDeclarationSymbol = builderSymbol, typeResolver, existingDeclaration = true
            )
            val substitutor = substitutorByMap(typeParametersMapping.entries.associate { it.key to it.value.toConeType() }, session)

            if (isExplicitBuilder && builderFir is FirJavaClass) {
                // For already existing explicit builders, initialize and populate type parameters to link generated functions with them.
                // Unfortunately, we can't do it on the nested classes generation step because scope is being traversed recursively (that would lead to StackOverflow)
                // For Lombok-generated builders, createEmptyBuilderClass already sets up the correct mapping
                builderFir.classJavaTypeParameterStack.populateTypeParametersMapping(typeParametersMapping)
            }

            generatedFunctions.addSpecialBuilderMethods(builder, builderSymbol, ownerDeclarationSymbol, substitutor, existingFunctionNames)
            if (builderSymbol.builderGeneratorKey?.type is BuilderDeclarationType.Class.BuilderImpl) continue
            for (item in items) {
                if (builderSymbol.inheritsBuilderItem(item)) continue
                val itemName = item.name
                val itemSymbol = item.variable
                val singular = item.singular
                val newSource = item.variable.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default)

                generatedVariables.addVariableIfNonClashingWithSources(itemName, existingVariableNames) {
                    val key = BuilderGeneratorKey(BuilderDeclarationType.Field)
                    if (builderSymbol.hasJavaOrigin) {
                        buildJavaField {
                            origin = FirDeclarationOrigin.Java.Plugin(key)
                            lazyHasConstantInitializer = lazy { false }
                            lazyHasInitializer = lazy { false }
                            this@buildJavaField.containingClassSymbol = builderSymbol

                            moduleData = builderSymbol.moduleData
                            status = FirResolvedCallableDeclarationStatusImpl(
                                builderItemFieldVisibility, OPEN, Visibilities.Private.toEffectiveVisibility(builderSymbol)
                            )
                            isLocal = false
                            @OptIn(SymbolInternals::class)
                            returnTypeRef = item.variable.fir.returnTypeRef
                            name = it
                            isVar = false
                            symbol = FirFieldSymbol(CallableId(builderSymbol.classId, it))
                            dispatchReceiverType = builderSymbol.defaultType()
                            source = newSource
                        }.symbol
                    } else {
                        val substitutedType = substitutor.substituteOrSelf(itemSymbol.resolvedReturnType)
                        // A `@Singular` builder field always holds a nullable, mutable collection (`null` == "not yet
                        // created"), regardless of the entity property's own type/nullability — mirrors Lombok's
                        // Java codegen, which always backs a `@Singular` field with a lazily initialized mutable collection.
                        val fieldType = if (singular != null) {
                            substitutedType.toBackingMutableCollectionType()
                        } else {
                            substitutedType
                        }
                        createMemberProperty(
                            owner = builderSymbol,
                            key = key,
                            name = it,
                            returnType = fieldType,
                            isVal = false,
                        ) {
                            modality = builderItemFieldModality
                            visibility = builderItemFieldVisibility
                            status {
                                isOverride = superClassSymbol?.getDescriptionsOfBuilderClass()?.any { [_, _, items] ->
                                    items.any { superItem -> superItem.name == item.name }
                                } == true
                            }
                            source = newSource
                        }.also {
                            it.correspondingPropertyForBuilderSetter = itemSymbol
                        }.symbol
                    }
                }

                if (item.hasDefaultField(builderSymbol)) {
                    generatedVariables.addVariableIfNonClashingWithSources(itemName.toDefaultFieldName(), existingVariableNames) {
                        createMemberProperty(
                            owner = builderSymbol,
                            key = BuilderGeneratorKey(BuilderDeclarationType.DefaultFlagField(itemName)),
                            name = it,
                            returnType = StandardTypes.Boolean,
                            isVal = false,
                        ) {
                            modality = builderItemFieldModality
                            visibility = builderItemFieldVisibility
                            source = newSource
                        }.symbol
                    }
                }

                when (singular) {
                    null -> generatedFunctions.addSetterMethod(
                        builder,
                        itemSymbol,
                        substitutor,
                        builderSymbol,
                        existingFunctionNames,
                        allowSetterClashes,
                    )
                    else -> generatedFunctions.addMethodsForSingularFields(
                        builder,
                        singular,
                        itemSymbol,
                        substitutor,
                        builderSymbol,
                        existingFunctionNames,
                        allowSetterClashes,
                    )
                }
            }
        }
    }

    /**
     * Whether [item] is already provided by a superclass of this builder class, so this builder class declares
     * neither a field nor setters for it.
     */
    protected open fun FirClassSymbol<*>.inheritsBuilderItem(item: BuilderItem): Boolean = false

    /** The modality of a Kotlin `builder()` factory, which, for a companion one, its `@JvmStatic` proxy gets too. */
    protected open val builderFactoryModality: Modality
        get() = Modality.FINAL

    protected abstract val builderItemFieldVisibility: Visibility

    protected abstract val builderItemFieldModality: Modality

    protected abstract val builderConstructorVisibility: Visibility

    private fun MutableMap<Name, MutableList<FirNamedFunctionSymbol>>.addEntityMethods(
        builderDescriptions: List<BuilderDescription<T>>,
        entitySymbol: FirClassSymbol<*>,
        existingFunctionNames: Set<Name>,
        containingClassSymbol: FirClassSymbol<*>,
        typeResolver: PluginTypeResolver?,
    ) {
        for ((builder, ownerDeclarationSymbol) in builderDescriptions) {
            val visibility = builder.accessLevel.toVisibility(containingClassSymbol) ?: continue
            val entityClassId = entitySymbol.classId
            val builderClassName = identifier(builder.getBuilderClassShortName(ownerDeclarationSymbol) ?: continue)
            val builderClassId = entityClassId.createNestedClassId(builderClassName)

            val existingBuilder = entitySymbol.existingBuilder(builderClassName)

            fun createBuilderType(typeParameterSymbols: Collection<FirTypeParameter>): ConeClassLikeType {
                // A builder generated for a non-static/companion method is an inner class, so its type arguments are its
                // own followed by the entity class's (see `createEmptyBuilderClass`) — `Entity<E>.Builder<P>`.
                val outerTypeArguments = runIf(ownerDeclarationSymbol.isNamedNeitherStaticNorCompanionFunction) {
                    @OptIn(SymbolInternals::class)
                    entitySymbol.typeParameterSymbols.map { it.fir.toConeType() }
                }.orEmpty()
                val newTypeArguments = typeParameterSymbols.map { it.toConeType() } + outerTypeArguments + getExtraTypeArguments()
                val existingBuilderType = existingBuilder?.defaultType()
                val existingBuilderTypeArguments = existingBuilderType?.typeArguments
                val resultType = builderClassId.constructClassLikeType(newTypeArguments.toTypedArray())

                // Create an error type if the existing builder has a type that doesn't conform to the expected.
                // It satisfies compiler expectations and prevents crashing.
                return if (existingBuilderTypeArguments == null || existingBuilderTypeArguments.size == newTypeArguments.size) {
                    resultType
                } else {
                    ConeErrorType(ConeTypeMismatch(existingBuilderType, resultType))
                }
            }

            val isNonStaticBuilderFunction = ownerDeclarationSymbol.isNamedNeitherStaticNorCompanionFunction
            val builderFactoryName = builder.getBuilderFactoryName(ownerDeclarationSymbol, containingClassSymbol)
            if (builderFactoryName != null) {
                addFunctionIfNotClashingWithSources(builderFactoryName, existingFunctionNames, allowGeneratedClash = false) { name ->
                    val key = BuilderGeneratorKey(BuilderDeclarationType.Function.Builder)
                    if (containingClassSymbol.hasJavaOrigin) {
                        val methodSymbol = FirNamedFunctionSymbol(CallableId(entitySymbol.classId, name))
                        val methodTypeParameters =
                            ownerDeclarationSymbol.extractTypeParametersMapping(
                                methodSymbol,
                                typeResolver,
                                existingDeclaration = false
                            ).values

                        entitySymbol.createJavaMethod(
                            name,
                            valueParameters = emptyList(),
                            returnTypeRef = createBuilderType(methodTypeParameters).toFirResolvedTypeRef(),
                            visibility = visibility,
                            modality = Modality.OPEN,
                            key = key,
                            dispatchReceiverType = if (isNonStaticBuilderFunction) ownerDeclarationSymbol.dispatchReceiverType else null,
                            isStatic = !isNonStaticBuilderFunction,
                            methodSymbol = methodSymbol,
                            methodTypeParameters = methodTypeParameters,
                        ).symbol
                    } else {
                        val builderTypeParameters = when (ownerDeclarationSymbol) {
                            is FirClassSymbol -> ownerDeclarationSymbol.typeParameterSymbols
                            is FirConstructorSymbol -> ownerDeclarationSymbol.typeParameterSymbols
                            is FirNamedFunctionSymbol -> ownerDeclarationSymbol.typeParameterSymbols
                            else -> emptyList() // Use the fallback just in case, although it's normally unreachable
                        }

                        createMemberFunction(
                            owner = containingClassSymbol,
                            key = key,
                            name = name,
                            returnTypeProvider = {
                                createBuilderType(it)
                            },
                            config = {
                                this.visibility = visibility
                                this.modality = builderFactoryModality
                                builderTypeParameters.forEach { typeParameter ->
                                    typeParameter(typeParameter.name, typeParameter.variance) {
                                        typeParameter.resolvedBounds.forEach { bound(it.coneType) }
                                    }
                                }
                            }
                        ).apply {
                            remapTypeParameterBounds(typeParameters, builderTypeParameters, typeResolver, session)
                            if (!isNonStaticBuilderFunction) {
                                replaceAnnotations(listOf(symbol.buildJvmStaticAnnotationCallOrError(session)))
                            }
                        }.symbol
                    }
                }
            }

            if (builder.generatesToBuilder(containingClassSymbol)) {
                val superClassSymbol = entitySymbol.superClassSymbolExcludingAny()
                addFunctionIfNotClashingWithSources(TO_BUILDER, existingFunctionNames, allowGeneratedClash = false) { name ->
                    // toBuilder() is always an instance method, so the class type parameters are
                    // already provided by the dispatch receiver. The method must not introduce its
                    // own independent type parameters — otherwise call-site inference would fail.
                    containingClassSymbol.createJavaOrKotlinMemberFunction(
                        name = name,
                        valueParameters = emptyList(),
                        returnTypeRef = @OptIn(SymbolInternals::class) createBuilderType(entitySymbol.typeParameterSymbols.map { it.fir }).toFirResolvedTypeRef(),
                        visibility = visibility,
                        modality = getToBuilderModality(entitySymbol),
                        isOverride = superClassSymbol != null && session.lombokService.getSuperBuilder(superClassSymbol) != null,
                        key = BuilderGeneratorKey(BuilderDeclarationType.Function.ToBuilder),
                    )
                }
            }
        }
    }

    protected fun FirClassSymbol<*>.superClassSymbolExcludingAny(): FirRegularClassSymbol? =
        resolvedSuperTypeRefs.firstNotNullOfOrNull { superTypeRef ->
            superTypeRef.toRegularClassSymbol(session)?.takeIf { it.isClass && it.classId != StandardClassIds.Any }
        }

    protected fun FirClassSymbol<*>.existingBuilder(builderClassName: Name): FirClassSymbol<*>? {
        var existingBuilder: FirClassSymbol<*>? = null
        /**
         * Accessing `scopeProvider` on Kotlin classes here triggers infinite recursion, whereas it is safe for Java classes.
         * Conversely, Java FIR declarations do not include nested classes, while Kotlin FIR declarations do.
         * Thus, different strategies are required to check if a builder already exists.
         */
        @OptIn(SymbolInternals::class)
        val fir = fir
        if (fir is FirJavaClass) {
            val nestedClassifierScope = fir.scopeProvider.getNestedClassifierScope(fir, session, ScopeSession())
            nestedClassifierScope?.processClassifiersByName(builderClassName) {
                // The scope also contains the builder generated by this extension, which is not an existing one
                if (existingBuilder == null && it is FirClassSymbol<*> && it.generatedBuilderClassKey == null) {
                    existingBuilder = it
                }
            }
        } else {
            // Matched by name rather than "first nested class" because the entity may also have an
            // unrelated nested class declared first — e.g. an explicit companion object hosting the
            // `@Builder`-annotated factory function itself.
            @OptIn(DirectDeclarationsAccess::class)
            existingBuilder = fir.declarations.firstNotNullOfOrNull {
                runIf(it is FirRegularClass && it.name == builderClassName) {
                    it.symbol
                }
            }
        }
        return existingBuilder
    }

    /**
     * The name of the `builder()` factory generated into [containingClassSymbol] for this builder annotation on
     * [ownerDeclarationSymbol], or `null` if it gets none.
     */
    private fun T.getBuilderFactoryName(ownerDeclarationSymbol: FirBasedSymbol<*>, containingClassSymbol: FirClassSymbol<*>): Name? {
        val shouldAddBuilderFactory = when {
            // For abstract builder class, we don't generate builder factory
            getBuilderModality(containingClassSymbol.entitySymbolForCallables() ?: containingClassSymbol) == Modality.ABSTRACT -> false
            // inside Java, we always generate the factory in a containing Java class
            containingClassSymbol.hasJavaOrigin -> true
            // classes without a primary constructor cannot have a builder factory
            ownerDeclarationSymbol is FirRegularClassSymbol && !ownerDeclarationSymbol.containsExplicitPrimaryConstructor() && ownerDeclarationSymbol.containsExplicitConstructor() -> false
            // if a regular named function is annotated, we generate the factory outside the companion (non-"static" case)
            ownerDeclarationSymbol.isNamedNeitherStaticNorCompanionFunction -> !containingClassSymbol.isCompanion
            // if a class or a static / companion function is annotated, we generate the factory inside the companion ("static" case)
            else -> containingClassSymbol.isCompanion
        }

        // A `null` name is `builderMethodName = ""`, which Lombok documents as suppressing the factory:
        // the builder is then reachable through `toBuilder()` alone, and nothing else generated here changes.
        return runIf(shouldAddBuilderFactory) { builderMethodName }?.let(Name::identifier)
    }

    private fun T.generatesToBuilder(containingClassSymbol: FirClassSymbol<*>): Boolean =
        requiresToBuilder && !containingClassSymbol.isCompanion

    protected fun getBuilderNames(classSymbol: FirClassSymbol<*>): Set<Name> = buildSet {
        val builderDescriptions = builderDescriptionsCache.getValue(classSymbol)

        if (builderDescriptions != null) {
            for ((builder, ownerDeclarationSymbol) in builderDescriptions) {
                if (builder.accessLevel.toVisibility(classSymbol) == null) continue
                val builderClassShortName = builder.getBuilderClassShortName(ownerDeclarationSymbol) ?: continue
                add(identifier(builderClassShortName))
                addIfNotNull(classSymbol.separateBuilderImplClassName(builderClassShortName)?.let { identifier(it) })
            }
        }
    }

    /**
     * This function should return null if a separate builder implementation class is not needed at all;
     * otherwise, it should return its name.
     */
    protected abstract fun FirClassSymbol<*>.separateBuilderImplClassName(builderClassName: String): String?

    protected fun FirClassSymbol<*>.existingNestedClassifierNames(): Collection<Name> {
        /**
         * Existing classifier names are extracted differently for Java and Kotlin:
         *  - For Java: Names are not present in FIR declarations but can be safely retrieved
         *    via `existingNestedClassifierNames`.
         *  - For Kotlin: Names exist in FIR declarations, but calling scope functions here
         *    triggers infinite recursion.
         *
         * `context.declaredScope?.getClassifierNames()` cannot be used because:
         *  - [getBuilderNames] can be called on a supertype where `context.owner`
         *    is bound to its subclass, leading to incorrect scope resolution.
         *  - It does not account for declarations already explicitly defined in source.
         */
        @OptIn(SymbolInternals::class)
        val classFir = fir
        return if (classFir is FirJavaClass) {
            classFir.existingNestedClassifierNames
        } else {
            buildSet {
                @OptIn(DirectDeclarationsAccess::class)
                classFir.declarations.mapNotNullTo(this) { (it as? FirClassLikeDeclaration)?.nameOrSpecialName }
            }
        }
    }

    private fun createAndInitializeBuilder(key: BuilderKey, context: NestedClassGenerationContext): FirRegularClassSymbol? {
        val (owner, name) = key
        if (name in owner.existingNestedClassifierNames()) return null
        if (shouldSkipClass(owner)) return null
        val builderDescriptions = builderDescriptionsCache.getValue(owner) ?: return null

        for ((builder, ownerDeclarationSymbol) in builderDescriptions) {
            val visibility = builder.accessLevel.toVisibility(owner) ?: continue
            val builderNameString = builder.getBuilderClassShortName(ownerDeclarationSymbol) ?: continue
            val builderName = identifier(builderNameString)
            if (builderName == name) {
                return owner.createEmptyBuilderClass(
                    session,
                    builderName,
                    visibility,
                    ownerDeclarationSymbol,
                    builder,
                    context,
                    isImplementation = false,
                ).symbol
            }

            val builderNameImpl = identifier(owner.separateBuilderImplClassName(builderNameString) ?: continue)
            if (builderNameImpl == name) {
                return owner.createEmptyBuilderClass(
                    session,
                    builderNameImpl,
                    Visibilities.Private,
                    ownerDeclarationSymbol,
                    builder,
                    context,
                    isImplementation = true,
                ).symbol
            }
        }

        return null
    }

    /**
     * Check if a builder annotation (`@Builder`, `@SuperBuilder`) is applicable for the current class.
     *
     * Consider [builderModality] because it should be allowed to call an abstract constructor in the case of
     * `@SuperBuilder` stuff generation (not yet implemented).
     *
     * Read off the raw status rather than the resolved one: this runs inside a generation callback, where
     * asking for a resolved status would violate FIR's lazy-resolve contract.
     */
    private val FirClassSymbol<*>.canHostClassLevelBuilder: Boolean
        get() = isPlainClass && canBeInstantiatedByBuilder

    /**
     * Whether a generated `build()` can instantiate [this] class by calling a constructor of it, which is what
     * both a class-level annotation and one written on a constructor come down to. See
     * [canHostClassLevelBuilder] for the two shapes that fail and why.
     */
    protected val FirClassSymbol<*>.canBeInstantiatedByBuilder: Boolean
        get() = classKind != ClassKind.ENUM_CLASS && !isInner &&
                (getBuilderModality(this) == Modality.ABSTRACT || instantiatable)

    protected val FirClassSymbol<*>.instantiatable: Boolean
        get() = rawStatus.modality.let { it != Modality.ABSTRACT && (hasJavaOrigin || it != Modality.SEALED) }

    /**
     * All `@Builder` parts relevant to [classSymbol] as an entity:
     * its own class/constructor/member-function annotations,
     * plus — since a function declared directly inside its companion object is the Kotlin analogue of a Java static factory method —
     * any `@Builder`-annotated function declared in that companion.
     *
     * Lightweight enough to be called as early as SUPER_TYPES.
     */
    private fun extractBuilderDescriptions(classSymbol: FirClassSymbol<*>): List<BuilderDescription<T>>? {
        // A companion object is never an entity in its own right: the Builder class always nests under the
        // containing entity class, never under its companion, so the companion's own `@Builder`-annotated
        // functions are only ever collected as part of the containing class's view (below).
        if (classSymbol.isCompanion) return null

        // A local class hosts no builder of any kind - class-level, constructor or function alike. It can hold
        // no companion object for `builder()` to live in (`companion object` inside one is
        // `WRONG_MODIFIER_CONTAINING_DECLARATION`), and the builder class nested in it is not itself local, which
        // failed with "You should use ConeClassLikeLookupTagWithFixedSymbol for local <local>/..." as soon as
        // its callables were generated (KT-88848). Java has no
        // `@Builder` on a local class either, a builder requiring a static class.
        if (classSymbol.isLocal) return null
        if (classSymbol !is FirRegularClassSymbol) return null

        @OptIn(SymbolInternals::class)
        val entityClass = classSymbol.fir

        return buildList {
            if (classSymbol.canHostClassLevelBuilder) {
                getBuilder(classSymbol)?.let { builder ->
                    add(
                        BuilderDescription(
                            builder,
                            classSymbol,
                            calculateBuilderItems(entityClass, classSymbol, classSymbol.promotedPropertiesByName())
                        )
                    )
                }
            }

            addAnnotatedCallables(classSymbol)

            // The raw (non-lazy-resolving) symbol, not `resolvedCompanionObjectSymbol`: this runs as part of a
            // `FirDeclarationGenerationExtension` callback, and `resolvedCompanionObjectSymbol` would try to
            // `lazyResolveToPhase(COMPANION_GENERATION)` — a phase this callback is itself running under, which
            // FIR's lazy-resolve contract forbids (`FirLazyResolveContractViolationException`). An explicitly
            // source-declared companion (the only kind relevant here — we never generate one) already has its
            // raw symbol populated well before this phase, so the fast path suffices.
            @OptIn(SymbolInternals::class)
            classSymbol.companionObjectSymbol?.let { addAnnotatedCallables(it) }
        }.takeIf { it.isNotEmpty() }
    }

    protected abstract fun MutableList<BuilderDescription<T>>.addAnnotatedCallables(owner: FirRegularClassSymbol)

    /**
     * The [BuilderDescription]s of the entity containing [this] class, whose builder class [this] is.
     * The list is empty if [this] is not a builder class.
     */
    protected abstract fun FirClassSymbol<*>.getDescriptionsOfBuilderClass(): List<BuilderDescription<T>>

    /**
     * A builder annotation together with its [ownerDeclarationSymbol] and the [items] the builder is built from.
     *
     * There is one description per annotated declaration, so several of them may populate the same builder class,
     * e.g. for `@Builder` on several constructors of a class.
     */
    protected data class BuilderDescription<T : AbstractBuilder>(
        val builder: T,
        // Either FirFunctionSymbol or FirClassSymbol
        val ownerDeclarationSymbol: FirBasedSymbol<*>,
        val items: List<BuilderItem>,
    )

    /**
     * Just a description of an item (parameter/property/field) that a builder can set
     */
    protected class BuilderItem(val variable: FirVariableSymbol<*>, val singular: Singular?, val hasBuilderDefault: Boolean) {
        val name: Name get() = variable.name

        fun hasDefaultField(builderSymbol: FirClassSymbol<*>): Boolean =
            !builderSymbol.hasJavaOrigin && hasBuilderDefault && singular == null
    }

    private fun MutableMap<Name, MutableList<FirNamedFunctionSymbol>>.addSetterMethod(
        builder: AbstractBuilder,
        item: FirVariableSymbol<*>,
        substitutor: ConeSubstitutor,
        builderSymbol: FirClassSymbol<*>,
        existingFunctionNames: Set<Name>,
        allowSetterClashes: Boolean,
    ) {
        val fieldName = item.name
        val setterName = fieldName.toMethodName(builder)
        val builderType = getBuilderType(builderSymbol) ?: return
        val visibility = builder.builderFunctionsVisibility(builderSymbol) ?: return

        addFunctionIfNotClashingWithSources(setterName, existingFunctionNames, allowGeneratedClash = allowSetterClashes) {
            builderSymbol.createJavaOrKotlinMemberFunction(
                name = it,
                valueParameters = listOf(
                    ConeLombokValueParameter(
                        name = fieldName,
                        // For Kotlin, `item.returnTypeRef` is already resolved, and its type directly references the
                        // entity class's type-parameter symbols, which differ from the builder's own copied symbols
                        // (see `extractTypeParametersMapping`), so we must substitute them explicitly.
                        // For Java, `item.returnTypeRef` is an `FirJavaTypeRef` that resolves type variables
                        // by name via the owning declaration's `javaTypeParameterStack`, which is populated with the
                        // builder's copied type parameters (see `populateTypeParametersMapping`), so no substitution is needed.
                        typeRef = if (builderSymbol.hasJavaOrigin)
                            @OptIn(SymbolInternals::class) item.fir.returnTypeRef
                        else
                            substitutor.substituteOrSelf(item.resolvedReturnType).toFirResolvedTypeRef()
                    )
                ),
                returnTypeRef = builderType.toFirResolvedTypeRef(),
                visibility = visibility,
                modality = Modality.OPEN,
                isOverride = builderSymbol.superClassSymbolExcludingAny()?.getDescriptionsOfBuilderClass()?.any { [_, _, items] ->
                    items.any { superItem -> superItem.name == item.name }
                } == true,
                key = BuilderGeneratorKey(BuilderDeclarationType.Function.Setter),
                source = item.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default),
            ).apply {
                @OptIn(SymbolInternals::class)
                fir.correspondingPropertyForBuilderSetter = item
            }
        }
    }

    /**
     * Type kind used in AddAll method signature for a field with `@Singular` annotation.
     */
    private enum class SingularAddAllParameterType {
        Iterable,
        Collection,
        Map,
        Table,
    }

    /**
     * Returns a type of mutable collection a `@Singular` builder field is backed by, for Kotlin-origin builders.
     *
     * A sorted `java.util` collection is backed by a `TreeSet`/`TreeMap`, as in Lombok, so that `build()` can hand
     * out a sorted result.
     */
    private fun ConeKotlinType.toBackingMutableCollectionType(): ConeKotlinType {
        val mutableCollectionClassId =
            when (classId) {
                StandardClassIds.List, StandardClassIds.MutableList,
                StandardClassIds.Collection, StandardClassIds.MutableCollection,
                StandardClassIds.Iterable, StandardClassIds.MutableIterable,
                LombokNames.JAVA_LIST_ID, LombokNames.JAVA_COLLECTION_ID, LombokNames.JAVA_ITERABLE_ID,
                LombokNames.IMMUTABLE_LIST_ID, LombokNames.IMMUTABLE_COLLECTION_ID,
                    -> StandardClassIds.MutableList
                StandardClassIds.Set, StandardClassIds.MutableSet,
                LombokNames.JAVA_SET_ID,
                LombokNames.IMMUTABLE_SET_ID, LombokNames.IMMUTABLE_SORTED_SET_ID,
                    -> StandardClassIds.MutableSet
                LombokNames.JAVA_SORTED_SET_ID, LombokNames.JAVA_NAVIGABLE_SET_ID -> LombokNames.JAVA_TREE_SET_ID
                StandardClassIds.Map, StandardClassIds.MutableMap,
                LombokNames.JAVA_MAP_ID,
                LombokNames.IMMUTABLE_MAP_ID, LombokNames.IMMUTABLE_BI_MAP_ID, LombokNames.IMMUTABLE_SORTED_MAP_ID,
                    -> StandardClassIds.MutableMap
                LombokNames.JAVA_SORTED_MAP_ID, LombokNames.JAVA_NAVIGABLE_MAP_ID -> LombokNames.JAVA_TREE_MAP_ID
                LombokNames.IMMUTABLE_TABLE_ID -> TABLE_ID
                else -> null
            }
        return mutableCollectionClassId?.constructClassLikeType(
            (this as ConeClassLikeType).typeArguments,
            isMarkedNullable = true,
        ) ?: this
    }

    private fun MutableMap<Name, MutableList<FirNamedFunctionSymbol>>.addMethodsForSingularFields(
        builder: AbstractBuilder,
        singular: Singular,
        item: FirVariableSymbol<*>,
        substitutor: ConeSubstitutor,
        builderSymbol: FirClassSymbol<*>,
        existingFunctionNames: Set<Name>,
        allowSetterClashes: Boolean,
    ) {
        val typeRef = item.implicitResolvedOrJavaTypeRef()

        val typeId = when (typeRef) {
            is FirJavaTypeRef -> ((typeRef.type as? JavaClassifierType)?.classifier as? JavaClass)?.fqName?.let(ClassId::topLevel)
            is FirResolvedTypeRef -> typeRef.coneType.classId
            else -> return // possible e.g. with implicit type
        }

        // Early return and report `CANNOT_SINGULARIZE_NAME` if explicit name isn't specified and singularization fails
        val nameInSingularForm = singular.getNameInSingularForm(item.name) ?: return

        val valueParameters: List<ConeLombokValueParameter>
        val collectionType: SingularAddAllParameterType
        val typeArgumentRefs: List<FirTypeRef>

        when (typeId) {
            in LombokNames.SUPPORTED_COLLECTION_IDS -> {
                val parameterTypeRef = typeRef.parameterType(0, substitutor) ?: return
                valueParameters = listOf(
                    ConeLombokValueParameter(nameInSingularForm, parameterTypeRef)
                )

                collectionType = when {
                    typeId in LombokNames.SUPPORTED_GUAVA_COLLECTION_IDS -> SingularAddAllParameterType.Iterable
                    // Lombok's Guava singularizer (when lombok.singular.useGuava=true) also takes an `Iterable`
                    session.lombokService.config.singularUseGuava -> SingularAddAllParameterType.Iterable
                    else -> SingularAddAllParameterType.Collection
                }
                typeArgumentRefs = listOf(parameterTypeRef)
            }

            in LombokNames.SUPPORTED_MAP_IDS -> {
                val keyTypeRef = typeRef.parameterType(0, substitutor) ?: return
                val valueTypeRef = typeRef.parameterType(1, substitutor) ?: return
                valueParameters = listOf(
                    ConeLombokValueParameter(identifier("key"), keyTypeRef),
                    ConeLombokValueParameter(identifier("value"), valueTypeRef),
                )

                collectionType = SingularAddAllParameterType.Map
                typeArgumentRefs = listOf(keyTypeRef, valueTypeRef)
            }

            in LombokNames.SUPPORTED_TABLE_IDS -> {
                val rowKeyTypeRef = typeRef.parameterType(0, substitutor) ?: return
                val columnKeyTypeRef = typeRef.parameterType(1, substitutor) ?: return
                val valueType = typeRef.parameterType(2, substitutor) ?: return

                valueParameters = listOf(
                    ConeLombokValueParameter(identifier("rowKey"), rowKeyTypeRef),
                    ConeLombokValueParameter(identifier("columnKey"), columnKeyTypeRef),
                    ConeLombokValueParameter(identifier("value"), valueType),
                )

                collectionType = SingularAddAllParameterType.Table
                typeArgumentRefs = listOf(rowKeyTypeRef, columnKeyTypeRef, valueType)
            }

            else -> return // Early return and report `UNSUPPORTED_SINGULAR_TYPE`
        }

        val builderType = getBuilderType(builderSymbol)?.toFirResolvedTypeRef() ?: return

        // Early return in case of `AccessLevel.NONE` is used (it means not generating anything at all)
        val visibility = builder.builderFunctionsVisibility(builderSymbol) ?: return

        val isOverride = builderSymbol.superClassSymbolExcludingAny()?.getDescriptionsOfBuilderClass()?.any { [_, _, items] ->
            items.any { superItem -> superItem.name == item.name }
        } == true

        val singularSetterName = nameInSingularForm.toMethodName(builder)
        addFunctionIfNotClashingWithSources(singularSetterName, existingFunctionNames, allowGeneratedClash = allowSetterClashes) {
            builderSymbol.createJavaOrKotlinMemberFunction(
                name = it,
                valueParameters = valueParameters,
                returnTypeRef = builderType,
                visibility = visibility,
                modality = Modality.OPEN,
                isOverride = isOverride,
                key = BuilderGeneratorKey(BuilderDeclarationType.SingularFunction.AddSingle(item.name)),
                source = item.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default),
            )
        }

        val pluralSetterName = item.name.toMethodName(builder)
        addFunctionIfNotClashingWithSources(pluralSetterName, existingFunctionNames, allowGeneratedClash = allowSetterClashes) { name ->
            val addMultipleParameterTypeRef: FirTypeRef = if (builderSymbol.hasJavaOrigin) {
                // Lombok uses runtime checks instead of @Nullable/@NotNull annotations.
                // We include these annotations to enable static analysis and improve the developer experience.
                val annotations = listOf(
                    if (singular.allowNull) NullabilityJavaAnnotation.Nullable else NullabilityJavaAnnotation.NotNull
                )
                val baseType = when (collectionType) {
                    SingularAddAllParameterType.Iterable -> JavaClasses.Iterable
                    SingularAddAllParameterType.Collection -> JavaClasses.Collection
                    SingularAddAllParameterType.Map -> JavaClasses.Map
                    SingularAddAllParameterType.Table -> JavaClasses.Table
                }
                // `? extends T` for every argument, mirroring the `Collection<? extends T>` Lombok itself
                // generates: an invariant argument rejects a collection of a subtype with `JAVA_TYPE_MISMATCH`.
                val wildcardArguments = typeArgumentRefs.map { DummyJavaExtendsWildcardType((it as FirJavaTypeRef).type) }
                DummyJavaClassType(baseType, wildcardArguments, annotations).toRef(source = null)
            } else {
                val baseType = when (collectionType) {
                    SingularAddAllParameterType.Iterable -> StandardClassIds.Iterable
                    SingularAddAllParameterType.Collection -> StandardClassIds.Collection
                    SingularAddAllParameterType.Map -> StandardClassIds.Map
                    SingularAddAllParameterType.Table -> TABLE_ID
                }
                baseType.constructClassLikeType(
                    typeArgumentRefs.map { (it as FirResolvedTypeRef).coneType }.toTypedArray(),
                    isMarkedNullable = singular.allowNull,
                ).toFirResolvedTypeRef()
            }

            builderSymbol.createJavaOrKotlinMemberFunction(
                name = name,
                valueParameters = listOf(ConeLombokValueParameter(item.name, addMultipleParameterTypeRef)),
                returnTypeRef = builderType,
                visibility = visibility,
                modality = Modality.OPEN,
                isOverride = isOverride,
                key = BuilderGeneratorKey(BuilderDeclarationType.SingularFunction.AddAll(item.name)),
                source = item.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default),
            )
        }

        val clearMethodName = item.name.toClearMethodName()
        addFunctionIfNotClashingWithSources(clearMethodName, existingFunctionNames, allowGeneratedClash = false) {
            builderSymbol.createJavaOrKotlinMemberFunction(
                name = it,
                valueParameters = emptyList(),
                returnTypeRef = builderType,
                visibility = visibility,
                modality = Modality.OPEN,
                isOverride = isOverride,
                key = BuilderGeneratorKey(BuilderDeclarationType.SingularFunction.Clear(item.name)),
                source = item.source?.fakeElement(KtFakeSourceElementKind.PluginGenerated.Default),
            )
        }
    }

    protected fun FirCallableSymbol<*>.implicitResolvedOrJavaTypeRef(): FirTypeRef =
        when (val returnTypeRef = @OptIn(SymbolInternals::class) fir.returnTypeRef) {
            is FirImplicitTypeRef -> returnTypeRef
            else -> if (hasJavaOrigin) returnTypeRef else resolvedReturnTypeRef
        }

    /**
     * Add new Lombok-generated function, if it doesn't clash with existing source functions by name,
     * or with existing Lombok-generated functions by parameter list.
     *
     * Lombok doesn't add a generated function if a class already has a declaration with the same name,
     * [existingSourceNames] is used to check this.
     * The number and types of parameters don't matter, see https://projectlombok.org/features/Builder#overview
     * "Each listed generated element will be silently skipped if that element already exists
     * (disregarding parameter counts and looking only at names)"
     *
     * However, Lombok is allowed to add more than one generated functions with the same names
     * if their signatures differ, e.g. different setters in singular case (see KT-91440).
     * In case signatures clash, we either generate both to report conflict later (e.g. setters),
     * or generate only first function ignoring all next (e.g. builder), depending on [allowGeneratedClash] flag.
     */
    @JvmName("addIfNonClashingList")
    protected inline fun MutableMap<Name, MutableList<FirNamedFunctionSymbol>>.addFunctionIfNotClashingWithSources(
        name: Name,
        existingSourceNames: Set<Name>,
        allowGeneratedClash: Boolean,
        createCallable: (name: Name) -> FirNamedFunctionSymbol
    ) {
        if (name !in existingSourceNames) {
            getOrPut(name) { mutableListOf() }.apply {
                val functionSymbol = createCallable(name)
                if (allowGeneratedClash || none {
                        it.clashesByParametersWith(session, functionSymbol)
                    }
                ) {
                    add(functionSymbol)
                }
            }
        }
    }

    /**
     * Add new Lombok-generated field/property, if it doesn't clash with existing fields/properties by name,
     * no matter if they are from source or also Lombok-generated.
     *
     * Lombok doesn't add a generated field/property if a class already has a declaration with the same name,
     * [existingSourceNames] is used to check this.
     *
     * For generated properties the situation is a little bit different.
     * If Lombok wishes to generate e.g. two state-storage fields with same names but different types,
     * conflict should be reported. If types are also the same, the second one is just skipped.
     *
     * Note: this logic is currently different from [addFunctionIfNotClashingWithSources],
     * but things seem working so in Lombok...
     */
    protected inline fun MutableMap<Name, MutableList<FirVariableSymbol<*>>>.addVariableIfNonClashingWithSources(
        name: Name,
        existingSourceNames: Set<Name>,
        createCallable: (name: Name) -> FirVariableSymbol<*>
    ) {
        if (name !in existingSourceNames) {
            getOrPut(name) { mutableListOf() }.apply {
                val variableSymbol = createCallable(name)
                if (none {
                        @OptIn(SymbolInternals::class)
                        it.fir.returnTypeRef.equalWhenResolved(session, variableSymbol.fir.returnTypeRef)
                    }
                ) {
                    add(variableSymbol)
                }
            }
        }
    }

    private fun FirClassSymbol<*>.createEmptyBuilderClass(
        session: FirSession,
        name: Name,
        visibility: Visibility,
        ownerDeclarationSymbol: FirBasedSymbol<*>,
        builder: T,
        context: NestedClassGenerationContext,
        isImplementation: Boolean,
    ): FirRegularClass {
        val containingClass = this
        val classId = classId.createNestedClassId(name)
        val builderSymbol = FirRegularClassSymbol(classId)
        val effectiveVisibility: EffectiveVisibility

        val typeParametersMapping = ownerDeclarationSymbol.extractTypeParametersMapping(
            builderSymbol, context.typeResolver, existingDeclaration = false
        )
        val key = BuilderGeneratorKey(
            if (isImplementation) BuilderDeclarationType.Class.BuilderImpl else BuilderDeclarationType.Class.Builder
        )

        val builderBuilder = if (hasJavaOrigin) {
            effectiveVisibility = containingClass.effectiveVisibility.lowerBound(
                visibility.toEffectiveVisibility(this@createEmptyBuilderClass, forClass = true),
                session.typeContext
            )

            FirJavaClassBuilder().apply {
                containingClassSymbol = containingClass
                javaOrigin = FirDeclarationOrigin.Java.Plugin(key)

                // Remap Java type parameters from the containing declaration to the newly created type parameters to make the Java resolve work.
                // Don't care about outer type parameters because builder classes are always static (nested).
                javaTypeParameterStack = MutableJavaTypeParameterStack().apply {
                    populateTypeParametersMapping(typeParametersMapping)
                }

                scopeProvider = JavaScopeProvider
            }
        } else {
            effectiveVisibility = visibility.toEffectiveVisibility(this)

            FirRegularClassBuilder().apply {
                origin = FirDeclarationOrigin.Plugin(key)
                resolvePhase = FirResolvePhase.BODY_RESOLVE
                scopeProvider = session.kotlinScopeProvider
            }
        }

        return builderBuilder.apply {
            moduleData = containingClass.moduleData
            symbol = builderSymbol
            this.name = name

            classKind = ClassKind.CLASS

            this.superTypeRefs += superTypeRefs

            status = FirResolvedClassLikeDeclarationStatusImpl(
                visibility,
                modality = if (isImplementation) Modality.FINAL else builderBaseClassModality,
                effectiveVisibility
            ).apply {
                // A builder for a non-static method is an inner class, mirroring Lombok: `build()` has to
                // invoke the method on the very instance `builder()` was called on, and the method's
                // parameters may refer to the entity class's own type parameters.
                // Every other builder is a plain nested class.
                this.isInner = ownerDeclarationSymbol.isNamedNeitherStaticNorCompanionFunction
                isCompanion = false
                isData = false
                isInline = false
                isFun = classKind == ClassKind.INTERFACE
            }

            typeParametersMapping.mapTo(typeParameters) { it.value }

            // An inner class also lists the outer class's type parameters, after its own — that's what makes
            // them usable in the builder's members, and cone types of the builder index their arguments in
            // that same order (see `createBuilderType`).
            if (status.isInner) {
                containingClass.typeParameterSymbols.mapTo(typeParameters) { buildOuterClassTypeParameterRef { symbol = it } }
            }

            completeBuilder(this@createEmptyBuilderClass, builderSymbol, builder, context, typeParametersMapping, isImplementation)
        }.build()
    }

    protected abstract val builderBaseClassModality: Modality

    private fun MutableJavaTypeParameterStack.populateTypeParametersMapping(
        extractedTypeParameters: Map<FirTypeParameterSymbol, FirTypeParameter>
    ) {
        for ([oldTypeParameter, newTypeParameter] in extractedTypeParameters) {
            @OptIn(SymbolInternals::class)
            addParameter((oldTypeParameter.fir as FirJavaTypeParameter).javaTypeParameter, newTypeParameter.symbol)
        }
    }

    /**
     * Given the following generic class with `@Builder`:
     *
     * ```java
     * @lombok.Builder
     * public class C<T> {
     *     private final T value;
     * }
     * ```
     *
     * That has the following generated builder:
     *
     * ```java
     * import lombok.Generated;
     *
     * public class C<T> {
     *     private final T value;
     *
     *     @Generated
     *     C(T value) {
     *         this.value = value;
     *     }
     *
     *     @Generated
     *     public static <T> CBuilder<T> builder() {
     *         return new CBuilder<T>();
     *     }
     *
     *     @Generated
     *     public static class CBuilder<T> {
     *         @Generated
     *         private T value;
     *
     *         @Generated
     *         CBuilder() {
     *         }
     *
     *         @Generated
     *         public CBuilder<T> value(T value) {
     *             this.value = value;
     *             return this;
     *         }
     *
     *         @Generated
     *         public C<T> build() {
     *             return new C<T>(this.value);
     *         }
     *
     *         @Generated
     *         public String toString() {
     *             return "C.CBuilder(value=" + String.valueOf(this.value) + ")";
     *         }
     *     }
     * }
     * ```
     *
     * We have to initialize the new type parameters for static `builder` (T -> T2) to make Java/Kotlin resolve robust:
     *
     * ```java
     * public static <T2> CBuilder<T2> builder() {
     *     return new CBuilder<T2>();
     * }
     * ```
     *
     * And new type parameters for `CBuilder<T>` with its `build` method (T -> T3);
     *
     * ```java
     * public static class CBuilder<T3> {
     *     ...
     *     @Generated
     *     public CBuilder<T3> value(T3 value) {
     *         this.value = value;
     *         return this;
     *     }
     *     @Generated
     *     public C<T3> build() {
     *         return new C<T3>(this.value);
     *     }
     *     ...
     * }
     * ```
     *
     * The function also handles type parameters on explicitly declared declarations.
     *
     * @return a map used for remapping type parameters on a Java stack/substitutors
     */
    private fun FirBasedSymbol<*>.extractTypeParametersMapping(
        newContainingDeclarationSymbol: FirBasedSymbol<*>,
        typeResolver: PluginTypeResolver?,
        existingDeclaration: Boolean,
    ): Map<FirTypeParameterSymbol, FirTypeParameter> {
        val typeParameters: List<FirTypeParameterSymbol> = when (this) {
            is FirClassSymbol -> typeParameterSymbols
            is FirConstructorSymbol -> typeParameterSymbols
            is FirNamedFunctionSymbol -> typeParameterSymbols
            else -> emptyList() // Use the fallback just in case, although it's normally unreachable
        }
        return buildMap {
            typeParameters.forEachIndexed { index, typeParameter ->
                @OptIn(SymbolInternals::class)
                this[typeParameter] = runIf(existingDeclaration) {
                    newContainingDeclarationSymbol.typeParameterSymbols?.getOrNull(index)?.fir
                } ?: buildTypeParameterCopy(typeParameter.fir) {
                    symbol = FirTypeParameterSymbol()
                    containingDeclarationSymbol = newContainingDeclarationSymbol
                }
            }

            // An existing declaration's type parameters keep the bounds the user wrote: only fresh copies are remapped.
            if (!existingDeclaration) {
                remapTypeParameterBounds(values, keys, typeResolver, session)
            }
        }
    }

    /**
     * The short name of the builder class to generate for [ownerDeclarationSymbol], or `null` if it cannot be
     * inferred at all — in which case no builder is generated.
     */
    protected fun T.getBuilderClassShortName(ownerDeclarationSymbol: FirBasedSymbol<*>): String? {
        val refinedBuilderClassName = builderClassName ?: session.lombokService.config.builderClassName

        if (hasSpecifiedBuilderClassName) {
            return refinedBuilderClassName
        }

        val builderClassNamePart: String = when (ownerDeclarationSymbol) {
            is FirRegularClassSymbol -> ownerDeclarationSymbol.name.asString()
            is FirConstructorSymbol -> ownerDeclarationSymbol.name.asString()
            is FirNamedFunctionSymbol -> {
                // If the builder class name is not specified explicitly, infer the name from the method's return type
                // according to Lombok rules.
                //
                // A branch per type-ref kind is needed because this runs twice over the same declaration, at
                // different resolution stages: first from `getNestedClassifiersNames`/`generateNestedClassLikeDeclaration`,
                // as early as SUPERTYPES, where a Kotlin return type is still an unresolved `FirUserTypeRef`, and later
                // from `generateFunctions`, where it has been replaced by a `FirResolvedTypeRef`. Both runs must yield
                // the same name — otherwise `builder()` would reference a builder class that was never generated under
                // that name.
                when (@OptIn(SymbolInternals::class) val returnTypeRef = ownerDeclarationSymbol.fir.returnTypeRef) {
                    is FirJavaTypeRef -> when (val returnType = returnTypeRef.type) {
                        is JavaPrimitiveType -> returnType.type?.typeName?.identifier ?: "Void"
                        is JavaClassifierType -> returnType.classifier?.name?.asString() ?: returnType.presentableText
                        else -> null // Skip generation for unsupported types
                    }
                    is FirUserTypeRef -> returnTypeRef.qualifier.lastOrNull()?.name?.asString()
                    is FirResolvedTypeRef -> {
                        // A bare type parameter (e.g. `fun <M> method(m: M): M`) has no `classId`
                        val coneType = returnTypeRef.coneType
                        coneType.classId?.shortClassName?.asString()
                            ?: (coneType as? ConeTypeParameterType)?.lookupTag?.name?.asString()
                    }
                    // An implicit return type: there is nothing to infer the name from, so no builder is
                    // generated at all. `FirLombokBuilderChecker` reports it as
                    // `BUILDER_REQUIRES_EXPLICIT_RETURN_TYPE`.
                    else -> null
                }
            }
            else -> null // Normally unreachable, but skip generation just in case
        } ?: return null

        return refinedBuilderClassName.replace("*", builderClassNamePart)
    }

    private fun Singular.getNameInSingularForm(itemName: Name): Name? {
        return (singularName ?: runIf(session.lombokService.config.singularAuto) {
            Singulars.autoSingularize(itemName.identifier)
        })?.let(Name::identifier)
    }

    private fun Name.toClearMethodName(): Name = identifier("clear${identifier.capitalize()}")

    private fun Name.toDefaultFieldName(): Name = identifier($$"$$identifier$set")

    private fun Name.toMethodName(builder: AbstractBuilder): Name {
        val prefix = builder.setterPrefix
        return if (prefix.isNullOrBlank()) {
            this
        } else {
            identifier("$prefix${identifier.capitalize()}")
        }
    }

    private fun FirTypeRef.parameterType(index: Int, substitutor: ConeSubstitutor): FirTypeRef? {
        return when (this) {
            is FirJavaTypeRef -> {
                // Java type variables are resolved by name via the owning declaration's `javaTypeParameterStack`,
                // which is already populated with the builder's copied type parameters (see
                // `populateTypeParametersMapping`), so no substitution is needed here.
                val javaClassifierType = type as? JavaClassifierType
                if (javaClassifierType != null) {
                    val type = javaClassifierType.typeArguments.getOrNull(index) ?: runIf(javaClassifierType.isRaw) {
                        DummyJavaClassType.ObjectType
                    }
                    type?.toRef(source = null)
                } else {
                    null
                }
            }
            // For Kotlin, the type argument directly references the entity class's type-parameter symbols,
            // which differ from the builder's own copied symbols (see `extractTypeParametersMapping`),
            // so we must substitute them explicitly, exactly like `addSetterMethod` does for regular fields.
            is FirResolvedTypeRef -> coneType.typeArguments.getOrNull(index)?.type?.let(substitutor::substituteOrSelf)
                ?.toFirResolvedTypeRef()
            else -> null
        }
    }

    /**
     * Being called on a builder owner declaration symbol, returns true if it's a named function that's neither static nor a companion member.
     *
     * The receiver of this function is always [BuilderDescription.ownerDeclarationSymbol], so a class/constructor/named function symbol.
     * The function returns always false for classes and constructors; for named functions, it still returns false for companion members
     * and static functions, and true otherwise. A typical use case is to determine if a corresponding builder factory method should be
     * static or not; a similar case is about a corresponding builder class being inner or regular nested.
     */
    @OptIn(ExperimentalContracts::class)
    private val FirBasedSymbol<*>.isNamedNeitherStaticNorCompanionFunction: Boolean
        get() {
            contract {
                returns(true) implies (this@isNamedNeitherStaticNorCompanionFunction is FirNamedFunctionSymbol)
            }
            return this is FirNamedFunctionSymbol && !isStatic && getContainingClassSymbol()?.isCompanion == false
        }
}

private object CorrespondingPropertyForBuilderSetterKey : FirDeclarationDataKey()
internal var FirCallableDeclaration.correspondingPropertyForBuilderSetter: FirVariableSymbol<*>? by FirDeclarationDataRegistry.data(CorrespondingPropertyForBuilderSetterKey)
