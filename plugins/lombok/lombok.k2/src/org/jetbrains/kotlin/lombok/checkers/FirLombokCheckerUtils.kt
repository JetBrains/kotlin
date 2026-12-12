/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.checkers

import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.annotations.KotlinTarget
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.getActualTargetList
import org.jetbrains.kotlin.fir.analysis.checkers.getAllowedAnnotationTargets
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassId
import org.jetbrains.kotlin.fir.declarations.utils.isAbstract
import org.jetbrains.kotlin.fir.declarations.utils.isFinal
import org.jetbrains.kotlin.fir.declarations.utils.isInner
import org.jetbrains.kotlin.fir.declarations.utils.isSealed
import org.jetbrains.kotlin.fir.declarations.utils.isValue
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.resolve.getSuperTypes
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.scopes.FirContainingNamesAwareScope
import org.jetbrains.kotlin.fir.scopes.impl.declaredMemberScope
import org.jetbrains.kotlin.fir.scopes.processAllProperties
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertySymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.lookupTagIfAny
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics
import org.jetbrains.kotlin.lombok.LombokNames
import org.jetbrains.kotlin.resolve.AnnotationTargetList
import org.jetbrains.kotlin.lombok.config.AccessLevel
import org.jetbrains.kotlin.lombok.config.CallSuperMode
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ACCESS
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.CACHE_STRATEGY
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.DO_NOT_USE_GETTERS
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.EXCLUDE
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.INCLUDE_RANK
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.OF
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ON_CONSTRUCTOR
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.ON_PARAM
import org.jetbrains.kotlin.lombok.config.LombokConfigNames.REPLACES
import org.jetbrains.kotlin.lombok.config.getAccessLevel
import org.jetbrains.kotlin.lombok.generators.hasNonTrivialSuperclass
import org.jetbrains.kotlin.lombok.generators.isExcludedByDollarPrefix
import org.jetbrains.kotlin.lombok.generators.kotlin.findAnnotationOnPropertyOrField
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import java.util.EnumSet
import kotlin.collections.buildMap

/**
 * A modifier that narrows what a class is beyond its [KotlinTarget], which knows every one of these as a plain
 * `CLASS` alone. An annotation the plugin cannot act upon such a class with therefore has to name the modifier
 * separately, in [ImplementedAnnotationsInfo.unsupportedClassModifiers], rather than leave it out of a target
 * list that has no way to express it.
 *
 * [presentation] is the modifier as it is written in the source, which is what the diagnostic names.
 */
enum class ClassModifier(val presentation: String) {
    VALUE("value"),
    INNER("inner"),
    ABSTRACT("abstract"),
    SEALED("sealed"),
}

private class ImplementedAnnotationsInfo(
    val allowedTargetsMap: Set<KotlinTarget>,
    val unsupportedArguments: Set<Name> = emptySet(),
    val unsupportedClassModifiers: EnumSet<ClassModifier> = EnumSet.noneOf(ClassModifier::class.java),
)

private fun FirRegularClass.classModifiers(): Set<ClassModifier> = buildSet {
    if (isValue) add(ClassModifier.VALUE)
    if (isInner) add(ClassModifier.INNER)
    // Only where these are modifiers the source actually carries. An interface and an annotation class are
    // abstract by their very kind, and the kind - not a modifier - is what has to be spoken about there, which
    // is `ANNOTATION_HAS_NO_EFFECT`'s job. The two are mutually exclusive: a sealed class carries
    // `Modality.SEALED`, never `ABSTRACT`.
    if (classKind == ClassKind.CLASS) {
        if (isAbstract) add(ClassModifier.ABSTRACT)
        if (isSealed) add(ClassModifier.SEALED)
    }
}

/**
 * Whether an annotation written on an element of [this] shape lands on one of [targets].
 *
 * [AnnotationTargetList.canBeSubstituted] counts alongside the default targets, the way the platform's own
 * `FirAnnotationChecker.checkAnnotationTarget` counts it when deciding whether an annotation is applicable at
 * all: a Java `@Target(FIELD)` annotation such as `@ToString.Include` reaches a Kotlin property through the
 * substituted `FIELD` target rather than through a default one. Reading the default targets alone left
 * `ANNOTATION_HAS_NO_EFFECT` unreachable for every property-targeted Lombok annotation - the plugin found no
 * supported target, and then suppressed itself because it could not see the target the platform had accepted.
 */
private fun AnnotationTargetList.isActedUponBy(targets: Set<KotlinTarget>): Boolean =
    defaultTargets.any { it in targets } || canBeSubstituted.any { it in targets }

private val implementedAnnotationInfos: Map<ClassId, ImplementedAnnotationsInfo> = buildMap {
    val logInfo = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.CLASS_ONLY,
            // `STANDALONE_OBJECT` rather than the umbrella `OBJECT`, which also covers a companion object:
            // `lombok.log.fieldIsStatic` alone decides whether the logger is static, so putting the annotation on
            // the companion object rather than on its class buys nothing - and with `fieldIsStatic=false` it did
            // nothing at all, neither generating nor reporting (KT-88288).
            KotlinTarget.STANDALONE_OBJECT,
            KotlinTarget.ENUM_CLASS,
        )
    )
    this[LombokNames.LOG_ID] = logInfo
    this[LombokNames.SLF4J_ID] = logInfo
    this[LombokNames.LOG4J_ID] = logInfo
    this[LombokNames.COMMONS_LOG_ID] = logInfo
    this[LombokNames.FLOGGER_ID] = logInfo
    this[LombokNames.JBOSS_LOG_ID] = logInfo
    this[LombokNames.LOG4J2_ID] = logInfo
    this[LombokNames.XSLF4J_ID] = logInfo
    this[LombokNames.TO_STRING_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.CLASS_ONLY,
            KotlinTarget.OBJECT,
            KotlinTarget.ENUM_CLASS,
            KotlinTarget.LOCAL_CLASS,
        ),
        unsupportedArguments = setOf(
            EXCLUDE, // Don't support because it will soon be marked as deprecated.
            OF, // Don't support because it will soon be marked as deprecated.
            DO_NOT_USE_GETTERS, // Irrelevant in Kotlin
        )
    )
    this[LombokNames.TO_STRING_INCLUDE_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.MEMBER_PROPERTY,
            KotlinTarget.COMPANION_MEMBER_PROPERTY,
            //KotlinTarget.MEMBER_FUNCTION, TODO: support later because Lombok also allows it on functions, KT-86021
        )
    )
    this[LombokNames.TO_STRING_EXCLUDE_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.MEMBER_PROPERTY,
            KotlinTarget.COMPANION_MEMBER_PROPERTY,
        )
    )
    this[LombokNames.NO_ARGS_CONSTRUCTOR_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.CLASS_ONLY, // Objects have empty constructor by default, so doesn't make sense to support the annotation on them.
        ),
        unsupportedArguments = setOf(
            ON_CONSTRUCTOR, // Not yet supported
        ),
        // A value class *is* its underlying value: it has no instance to initialize field by field, and its
        // constructors compile to static `constructor-impl` functions that must return that value. A generated
        // constructor that only calls the superclass one leaves nothing to return, and the JVM backend used to
        // fail outright on its instance initializer with "Unexpected IR element found during code generation"
        // (KT-88705).
        //
        // An inner class's generated constructor has to keep its delegating call in FIR - `InnerClassesLowering`
        // takes a super-delegating constructor without an `IrInstanceInitializerCall` for a `this(...)` delegation
        // - and that call is what makes fir2ir inline the class's property initializers into it. An initializer
        // referencing a primary constructor parameter then crashed the JVM backend with "No mapping for symbol"
        // (KT-88659). The noarg plugin doesn't support an inner class either, for the same reason.
        unsupportedClassModifiers = EnumSet.of(ClassModifier.VALUE, ClassModifier.INNER),
    )
    this[LombokNames.EQUALS_AND_HASH_CODE_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.CLASS_ONLY,
            KotlinTarget.LOCAL_CLASS,
        ),
        unsupportedArguments = setOf(
            EXCLUDE, // Don't support because it will soon be marked as deprecated.
            OF, // Don't support because it will soon be marked as deprecated.
            DO_NOT_USE_GETTERS, // Irrelevant in Kotlin
            CACHE_STRATEGY, // Not yet supported
            ON_PARAM, // Not yet supported
        ),
        unsupportedClassModifiers = EnumSet.of(ClassModifier.INNER, ClassModifier.VALUE),
    )
    this[LombokNames.EQUALS_AND_HASH_CODE_INCLUDE_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.MEMBER_PROPERTY,
            //KotlinTarget.MEMBER_FUNCTION, TODO: support later because Lombok also allows it on functions, KT-86021
        ),
        unsupportedArguments = setOf(
            REPLACES, // Not yet supported
            INCLUDE_RANK, // Not yet supported
        )
    )
    this[LombokNames.EQUALS_AND_HASH_CODE_EXCLUDE_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.MEMBER_PROPERTY,
        )
    )
    this[LombokNames.DATA_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.CLASS_ONLY,
            KotlinTarget.OBJECT,
            KotlinTarget.LOCAL_CLASS,
        ),
        unsupportedClassModifiers = EnumSet.of(ClassModifier.INNER),
    )
    this[LombokNames.BUILDER_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.CLASS_ONLY,
            KotlinTarget.CONSTRUCTOR,
            KotlinTarget.MEMBER_FUNCTION,
            KotlinTarget.COMPANION_MEMBER_FUNCTION,
        ),
        // An inner class's constructor takes the outer instance as its dispatch receiver, and the generated
        // `build()` - a member of the builder class, which holds no such instance - has no way to pass one: the
        // JVM backend failed outright with "Null argument in ExpressionCodegen for parameter VALUE_PARAMETER
        // kind:DispatchReceiver" (KT-88852). Lombok refuses the shape as well, with "@Builder is not supported
        // on non-static nested classes"; a nested class is what works, in Kotlin as in Java.
        //
        // An abstract or sealed class cannot be instantiated at all, so the `build()` that calls its constructor
        // failed with `InstantiationError` at run time (KT-88814). Lombok is an error here too: "BuilderExample
        // is abstract; cannot be instantiated". `@SuperBuilder` is what builds such a hierarchy, and it is not
        // supported on a Kotlin class at all - `ANNOTATION_IS_NOT_SUPPORTED` covers that.
        unsupportedClassModifiers = EnumSet.of(ClassModifier.INNER, ClassModifier.ABSTRACT, ClassModifier.SEALED),
    )
    this[LombokNames.BUILDER_DEFAULT_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.MEMBER_PROPERTY,
        )
    )
    this[LombokNames.SUPER_BUILDER_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.CLASS_ONLY,
        ),
        // About inner classes: @SuperBuilder generates a public static builder() method inside the annotated class.
        // Java does not allow static methods or static nested builder classes inside non-static inner classes,
        // and that's the reason why we prohibit it in this case.
        unsupportedClassModifiers = EnumSet.of(ClassModifier.INNER),
    )
    this[LombokNames.EXPERIMENTAL_SUPER_BUILDER_ID] = this[LombokNames.SUPER_BUILDER_ID]!!
    this[LombokNames.SINGULAR_ID] = ImplementedAnnotationsInfo(
        allowedTargetsMap = setOf(
            KotlinTarget.MEMBER_PROPERTY,
            KotlinTarget.VALUE_PARAMETER,
        )
    )
}

/**
 * Reports the Lombok annotations among [annotations] that the plugin can't act upon, and validates the arguments
 * of the ones it can. Shared by [FirLombokDeclarationAnnotationChecker] and [FirLombokExpressionAnnotationChecker].
 *
 * [actualTargets] is what the annotated element is, expressed in the terms an annotation's `@Target` speaks:
 * [getActualTargetList] for a declaration, plain [KotlinTarget.EXPRESSION] for an expression.
 *
 * [annotatedClass] is the annotated declaration where it is a class, which [actualTargets] cannot say enough
 * about on its own: every [ClassModifier] is a plain `CLASS` as far as [KotlinTarget] is concerned.
 */
context(context: CheckerContext, reporter: DiagnosticReporter)
fun checkLombokAnnotations(
    annotations: List<FirAnnotation>,
    actualTargets: AnnotationTargetList,
    annotatedClass: FirRegularClass? = null,
) {
    val classModifiers = annotatedClass?.classModifiers().orEmpty()

    for (annotation in annotations) {
        val classId = annotation.toAnnotationClassId(context.session) ?: continue
        val implementedAnnotationInfo = implementedAnnotationInfos[classId]

        if (implementedAnnotationInfo != null) {
            val (narrowedAllowedTargets = allowedTargetsMap, unsupportedArguments, unsupportedClassModifiers) =
                implementedAnnotationInfo

            // A modifier the annotation cannot act upon is reported ahead of the target, being the more specific
            // of the two: the target is a plain `CLASS` and perfectly allowed, the modifier alone is the problem.
            val unsupportedModifier = unsupportedClassModifiers.firstOrNull { it in classModifiers }
            if (unsupportedModifier != null) {
                reporter.reportOn(
                    annotation.source,
                    LombokFirDiagnostics.ANNOTATION_IS_NOT_SUPPORTED_ON_CLASS,
                    classId.shortClassName,
                    unsupportedModifier.presentation,
                )
            } else if (!actualTargets.isActedUponBy(narrowedAllowedTargets)) {
                // Only warn where the platform itself accepts the annotation, otherwise `WRONG_ANNOTATION_TARGET`
                // says it already.
                val allowedAnnotationTargets = annotation.getAllowedAnnotationTargets(context.session)
                if (actualTargets.isActedUponBy(allowedAnnotationTargets)) {
                    reporter.reportOn(
                        annotation.source,
                        LombokFirDiagnostics.ANNOTATION_HAS_NO_EFFECT,
                        actualTargets.defaultTargets.firstOrNull()?.description ?: "unidentified target",
                        narrowedAllowedTargets,
                    )
                }
            }

            for ([argumentName, argumentExpression] in annotation.argumentMapping.mapping) {
                when (argumentName) {
                    DO_NOT_USE_GETTERS -> {
                        reporter.reportOn(
                            argumentExpression.source,
                            LombokFirDiagnostics.DO_NOT_USE_GETTERS_IRRELEVANT,
                            context
                        )
                    }
                    ACCESS -> {
                        @OptIn(DirectDeclarationsAccess::class)
                        val accessLevel = annotation.getAccessLevel(ACCESS)
                        if (accessLevel == AccessLevel.PACKAGE || accessLevel == AccessLevel.MODULE) {
                            reporter.reportOn(
                                argumentExpression.source,
                                LombokFirDiagnostics.UNSUPPORTED_ACCESS_LEVEL,
                                Name.identifier(accessLevel.name),
                            )
                        }
                    }
                    in unsupportedArguments -> {
                        reporter.reportOn(
                            argumentExpression.source,
                            LombokFirDiagnostics.ANNOTATION_ARGUMENT_IS_NOT_SUPPORTED,
                            argumentName,
                        )
                    }
                }
            }
        } else if (classId.packageFqName.startsWith(LombokNames.LOMBOK)) {
            reporter.reportOn(
                annotation.source,
                LombokFirDiagnostics.ANNOTATION_IS_NOT_SUPPORTED,
                classId.shortClassName,
                context,
            )
        }
    }
}

/**
 * Validates the `@Include`/`@Exclude` pair of [annotationClassId] - `@ToString` or `@EqualsAndHashCode` - on every
 * property of [declaredMemberScope]. Both ids are derived from the outer one exactly as [LombokNames] derives
 * them, so the pair can never be mismatched at a call site.
 *
 * [onlyExplicitlyIncluded] is the feature's resolved `onlyExplicitlyIncluded` - the annotation argument, or the
 * `lombok.<feature>.onlyExplicitlyIncluded` setting where the argument is absent - as the generator resolves it,
 * since that is what decides whether an `@Exclude` had anything left to exclude.
 */
context(context: CheckerContext, reporter: DiagnosticReporter)
fun checkIncludeAndExcludeAnnotations(
    declaredMemberScope: FirContainingNamesAwareScope,
    annotationClassId: ClassId,
    onlyExplicitlyIncluded: Boolean,
) {
    val includeClassId = annotationClassId.createNestedClassId(LombokNames.INCLUDE_NAME)
    val excludeClassId = annotationClassId.createNestedClassId(LombokNames.EXCLUDE_NAME)
    val annotationName = annotationClassId.shortClassName

    declaredMemberScope.processAllProperties { variableSymbol ->
        val property = variableSymbol as? FirPropertySymbol ?: return@processAllProperties
        val includeAnnotation = property.findAnnotationOnPropertyOrField(includeClassId)
        val excludeAnnotation = property.findAnnotationOnPropertyOrField(excludeClassId)

        // Mirrors Lombok Java behaviour: "Having both @Exclude and @Include on a member generates a warning;
        // the member will be excluded in this case."
        if (includeAnnotation != null && excludeAnnotation != null) {
            includeAnnotation.source?.let {
                reporter.reportOn(it, LombokFirDiagnostics.EXCLUDE_AND_INCLUDE_MUTUALLY_EXCLUSIVE, annotationName)
            }
        }

        // Both of Lombok's "The @Exclude annotation is not needed" warnings, reported independently of the clash
        // above, exactly as Lombok does - but only one of them per property: `InclusionExclusionUtils` chains
        // them with `else if` and puts `onlyExplicitlyIncluded` first, nothing being left for `$` to explain
        // once the whole class is opt-in (KT-88655).
        //
        // Lombok has a third one for a static field, which has no counterpart here: only a Kotlin declaration
        // reaches this checker, and none of those is static in the sense `@Exclude` would be redundant for.
        if (excludeAnnotation != null) {
            val redundancy = when {
                onlyExplicitlyIncluded -> LombokFirDiagnostics.EXCLUDE_IS_REDUNDANT_FOR_ONLY_EXPLICITLY_INCLUDED
                property.isExcludedByDollarPrefix -> LombokFirDiagnostics.EXCLUDE_IS_REDUNDANT_FOR_DOLLAR_PREFIXED_PROPERTY
                else -> null
            }

            if (redundancy != null) {
                excludeAnnotation.source?.let { reporter.reportOn(it, redundancy, annotationName) }
            }
        }
    }
}

/**
 * The closest superclass that declares a `final` function named by [functionNames] and accepted by [isCandidate],
 * or `null` when nothing the generator produces would have to override a final member. Interfaces are skipped:
 * they cannot declare one.
 *
 * A generated member overriding a final one is not caught by the platform - the plugin adds it after those checks
 * have run - and the JVM then refuses to load the class with "overrides final method" (KT-88420, KT-88511), so
 * `@ToString` and `@EqualsAndHashCode` have to look for one themselves.
 */
context(context: CheckerContext)
fun FirRegularClass.findSuperclassWithFinalFunction(
    functionNames: Set<Name>,
    isCandidate: (FirNamedFunctionSymbol) -> Boolean,
): FirRegularClassSymbol? {
    return symbol.getSuperTypes(context.session, lookupInterfaces = false)
        .firstNotNullOfOrNull { superType ->
            superType.toRegularClassSymbol(context.session)?.let { superClassSymbol ->
                val declaredMemberScope = context.session.declaredMemberScope(superClassSymbol, memberRequiredPhase = null)
                var isFinal = false
                for (functionName in functionNames) {
                    declaredMemberScope.processFunctionsByName(functionName) {
                        isFinal = isFinal || it.isFinal && isCandidate(it)
                    }
                }
                superClassSymbol.takeIf { isFinal }
            }
        }
}

/**
 * Mirrors Lombok behavior: when `*.callSuper=warn` is configured and the
 * annotated class has a non-trivial superclass, warn that the generated function (`toString` or `equals`/`hashCode`) will
 * not chain to it.
 */
context(context: CheckerContext, reporter: DiagnosticReporter)
fun checkCallSuper(
    callSuperMode: CallSuperMode,
    annotationInfo: ConeLombokAnnotations.ConeLombokAnnotation,
    declaration: FirRegularClass,
    functionNames: Set<Name>,
    appliedAnnotationName: Name,
) {
    if (callSuperMode == CallSuperMode.Warn && declaration.symbol.hasNonTrivialSuperclass(context.session)) {
        val annotationName = annotationInfo.annotation.resolvedType.lookupTagIfAny?.name!!.takeIf {
            it != LombokNames.DATA.shortName()
        } ?: appliedAnnotationName

        reporter.reportOn(
            annotationInfo.annotation.source,
            LombokFirDiagnostics.CALL_SUPER_NOT_CALLED,
            functionNames.joinToString("/"),
            annotationName,
            context,
        )
    }
}
