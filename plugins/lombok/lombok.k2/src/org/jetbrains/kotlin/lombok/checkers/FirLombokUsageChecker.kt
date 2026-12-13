/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.lombok.checkers

import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirRegularClassChecker
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.getCompilerRequiredAnnotationByClassId
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassId
import org.jetbrains.kotlin.lombok.LombokFirDiagnostics
import org.jetbrains.kotlin.lombok.config.ConeAnnotationCompanion
import org.jetbrains.kotlin.lombok.config.ConeLombokAnnotations
import org.jetbrains.kotlin.lombok.config.FlagUsageValue
import org.jetbrains.kotlin.lombok.config.lombokService

object FirLombokUsageChecker : FirRegularClassChecker(MppCheckerKind.Platform) {
    context(context: CheckerContext, reporter: DiagnosticReporter)
    override fun check(declaration: FirRegularClass) {
        val lombokService = context.session.lombokService

        val lombokAnnotationsWithFlagUsages = buildList {
            lombokService.getLogs(declaration.symbol).forEach { log ->
                val specificFlagUsage = when (log) {
                    is ConeLombokAnnotations.Log -> lombokService.config.javaUtilLogFlagUsage
                    is ConeLombokAnnotations.Slf4jLog -> lombokService.config.slf4jLogFlagUsage
                    is ConeLombokAnnotations.Log4jLog -> lombokService.config.log4jLogFlagUsage
                    is ConeLombokAnnotations.CommonsLog -> lombokService.config.commonsLogFlagUsage
                    is ConeLombokAnnotations.FloggerLog -> lombokService.config.floggerLogFlagUsage
                    is ConeLombokAnnotations.JBossLog -> lombokService.config.jbossLogFlagUsage
                    is ConeLombokAnnotations.Log4j2Log -> lombokService.config.log4j2LogFlagUsage
                    is ConeLombokAnnotations.XSlf4jLog -> lombokService.config.xslf4jLogFlagUsage
                }
                maxOfFlagUsage(specificFlagUsage, lombokService.config.logFlagUsage)?.let { add(log to it) }
            }
            lombokService.config.toStringFlagUsage?.let { toStringFlagUsage ->
                lombokService.getToString(declaration.symbol)?.let { toString ->
                    add(toString to toStringFlagUsage)
                }
            }
            lombokService.config.equalsAndHashCodeFlagUsage?.let { equalsAndHashCodeFlagUsage ->
                lombokService.getEqualsAndHashCode(declaration.symbol)?.let { equalsAndHashCode ->
                    add(equalsAndHashCode to equalsAndHashCodeFlagUsage)
                }
            }
            lombokService.config.builderFlagUsage?.let { builderFlagUsage ->
                lombokService.getBuilder(declaration.symbol)?.let { builder ->
                    add(builder to builderFlagUsage)
                }
            }
            lombokService.config.superBuilderFlagUsage?.let { superBuilderFlagUsage ->
                // TODO KT-86149: after implementation of @SuperBuilder in Kotlin, replace with lombokService.getSuperBuilder
                // At the moment it does not work because @SuperBuilder is not resolved during compiler-required stage
                ConeLombokAnnotations.SuperBuilder.getOrNull(declaration.symbol, context.session)?.let { superBuilder ->
                    add(superBuilder to superBuilderFlagUsage)
                }
            }

            // `lombok.anyConstructor.flagUsage` covers all three at once, exactly as `lombok.log.flagUsage` covers
            // every log annotation above.
            val anyConstructorFlagUsage = lombokService.config.anyConstructorFlagUsage

            fun addConstructorFlagUsageIfNeeded(constructorCompanion: ConeAnnotationCompanion<*>, constructorFlagUsage: FlagUsageValue?) {
                val flagUsage = maxOfFlagUsage(constructorFlagUsage, anyConstructorFlagUsage) ?: return
                declaration.symbol.getCompilerRequiredAnnotationByClassId(constructorCompanion.classId)?.let { rawAnnotation ->
                    add(constructorCompanion.extract(rawAnnotation, context.session) to flagUsage)
                }
            }

            addConstructorFlagUsageIfNeeded(ConeLombokAnnotations.NoArgsConstructor, lombokService.config.noArgsConstructorFlagUsage)
            addConstructorFlagUsageIfNeeded(ConeLombokAnnotations.AllArgsConstructor, lombokService.config.allArgsConstructorFlagUsage)
            addConstructorFlagUsageIfNeeded(ConeLombokAnnotations.RequiredArgsConstructor, lombokService.config.requiredArgsConstructorFlagUsage)

            lombokService.config.utilityClassFlagUsage?.let { utilityClassFlagUsage ->
                lombokService.getUtilityClass(declaration.symbol)?.let { utilityClass ->
                    add(utilityClass to utilityClassFlagUsage)
                }
            }
        }

        for ([actualLombokAnnotation, flagUsage] in lombokAnnotationsWithFlagUsages) {
            val source = actualLombokAnnotation.annotation.source ?: declaration.source ?: continue
            val factory = when (flagUsage) {
                FlagUsageValue.Warning -> LombokFirDiagnostics.FLAG_USAGE_WARNING
                FlagUsageValue.Error -> LombokFirDiagnostics.FLAG_USAGE_ERROR
            }
            reporter.reportOn(
                source,
                factory,
                actualLombokAnnotation.annotation.toAnnotationClassId(context.session)!!.shortClassName,
                context
            )
        }
    }

    /**
     * Mirrors Lombok's `HandlerUtil.handleFlagUsage`, which reads both keys and takes `error` from either before
     * `warning` from either. It prefers the specific key only between equals, and only to pick the name it prints;
     * that choice is invisible here, the diagnostic naming the annotation rather than the key that flagged it.
     */
    private fun maxOfFlagUsage(specific: FlagUsageValue?, umbrella: FlagUsageValue?): FlagUsageValue? =
        when {
            specific == null -> umbrella
            umbrella == null -> specific
            else -> maxOf(umbrella, specific)
        }
}
