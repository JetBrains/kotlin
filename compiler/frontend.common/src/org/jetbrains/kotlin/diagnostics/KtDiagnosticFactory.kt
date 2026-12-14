/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UNCHECKED_CAST")

package org.jetbrains.kotlin.diagnostics

import org.jetbrains.kotlin.AbstractKtSourceElement
import org.jetbrains.kotlin.KtMissingSourceElement
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.config.AnalysisFlags
import org.jetbrains.kotlin.config.LanguageFeature
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.WarningLevel
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory

@RequiresOptIn("Please use DiagnosticReporter.reportOn method if possible")
annotation class InternalDiagnosticFactoryMethod

sealed class AbstractKtDiagnosticFactory(
    val name: String,
    val severity: Severity,
    val rendererFactory: BaseDiagnosticRendererFactory
) {
    val ktRenderer: KtDiagnosticRenderer
        get() = rendererFactory.MAP[this]
            ?: error("Renderer is not found for factory $this inside ${rendererFactory.MAP.name} renderer map")

    fun getEffectiveSeverity(languageVersionSettings: LanguageVersionSettings): Severity? {
        // Changing the severity of errors is prohibited (`ERROR_SEVERITY_CHANGED` is reported in addition to the error itself),
        // so `-Xwarning-level` must neither downgrade nor disable them.
        if (severity == Severity.ERROR) return severity

        return when (languageVersionSettings.getFlag(AnalysisFlags.warningLevels)[name]) {
            WarningLevel.Error -> Severity.ERROR
            WarningLevel.Warning -> when (severity) {
                // Strong warnings must still be reported if there are compilation errors
                Severity.STRONG_WARNING, Severity.FIXED_STRONG_WARNING -> Severity.FIXED_STRONG_WARNING
                else -> Severity.FIXED_WARNING
            }
            WarningLevel.Disabled -> null
            null -> severity
        }
    }

    override fun toString(): String {
        return name
    }
}

class KtSourcelessDiagnosticFactory(
    name: String,
    severity: Severity,
    rendererFactory: BaseDiagnosticRendererFactory,
) : AbstractKtDiagnosticFactory(name, severity, rendererFactory) {
    fun create(message: String, location: CompilerMessageSourceLocation?, context: DiagnosticContext): KtDiagnosticWithoutSource? {
        val effectiveSeverity = getEffectiveSeverity(context.languageVersionSettings) ?: return null
        return KtDiagnosticWithoutSource(message, location, effectiveSeverity, this, context)
    }
}

sealed class KtDiagnosticFactoryN(
    name: String,
    severity: Severity,
    val defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory
) : AbstractKtDiagnosticFactory(name, severity, rendererFactory)

class KtDiagnosticFactory0(
    name: String,
    severity: Severity,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryN(name, severity, defaultPositioningStrategyKind, rendererFactory) {
    @InternalDiagnosticFactoryMethod
    fun on(
        element: AbstractKtSourceElement,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtSimpleDiagnostic? {
        val effectiveSeverity = getEffectiveSeverity(context.languageVersionSettings) ?: return null
        return KtSimpleDiagnostic(
            element,
            effectiveSeverity,
            this,
            positioningStrategyKind ?: defaultPositioningStrategyKind,
            context,
        )
    }

    @InternalDiagnosticFactoryMethod
    fun onOrFallback(
        element: AbstractKtSourceElement?,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnostic? {
        return on(
            element ?: return createFallbackDiagnostic(
                KtSimpleDiagnostic(
                    KtMissingSourceElement,
                    severity,
                    this,
                    defaultPositioningStrategyKind,
                    context
                )
            ),
            positioningStrategyKind,
            context,
        )
    }
}

class KtDiagnosticFactory1<A>(
    name: String,
    severity: Severity,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryN(name, severity, defaultPositioningStrategyKind, rendererFactory) {
    @InternalDiagnosticFactoryMethod
    fun on(
        element: AbstractKtSourceElement,
        a: A,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnosticWithParameters1<A>? {
        val effectiveSeverity = getEffectiveSeverity(context.languageVersionSettings) ?: return null
        return KtDiagnosticWithParameters1(
            element,
            a,
            effectiveSeverity,
            this,
            positioningStrategyKind ?: defaultPositioningStrategyKind,
            context,
        )
    }

    @InternalDiagnosticFactoryMethod
    fun onOrFallback(
        element: AbstractKtSourceElement?,
        a: A,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnostic? {
        return on(
            element ?: return createFallbackDiagnostic(
                KtDiagnosticWithParameters1(
                    KtMissingSourceElement,
                    a,
                    severity,
                    this,
                    defaultPositioningStrategyKind,
                    context
                )
            ),
            a,
            positioningStrategyKind,
            context,
        )
    }
}

class KtDiagnosticFactory2<A, B>(
    name: String,
    severity: Severity,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryN(name, severity, defaultPositioningStrategyKind, rendererFactory) {
    @InternalDiagnosticFactoryMethod
    fun on(
        element: AbstractKtSourceElement,
        a: A,
        b: B,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnosticWithParameters2<A, B>? {
        val effectiveSeverity = getEffectiveSeverity(context.languageVersionSettings) ?: return null
        return KtDiagnosticWithParameters2(
            element,
            a,
            b,
            effectiveSeverity,
            this,
            positioningStrategyKind ?: defaultPositioningStrategyKind,
            context,
        )
    }

    @InternalDiagnosticFactoryMethod
    fun onOrFallback(
        element: AbstractKtSourceElement?,
        a: A,
        b: B,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnostic? {
        return on(
            element ?: return createFallbackDiagnostic(
                KtDiagnosticWithParameters2(
                    KtMissingSourceElement,
                    a,
                    b,
                    severity,
                    this,
                    defaultPositioningStrategyKind,
                    context
                )
            ),
            a,
            b,
            positioningStrategyKind,
            context,
        )
    }
}

class KtDiagnosticFactory3<A, B, C>(
    name: String,
    severity: Severity,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryN(name, severity, defaultPositioningStrategyKind, rendererFactory) {
    @InternalDiagnosticFactoryMethod
    fun on(
        element: AbstractKtSourceElement,
        a: A,
        b: B,
        c: C,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnosticWithParameters3<A, B, C>? {
        val effectiveSeverity = getEffectiveSeverity(context.languageVersionSettings) ?: return null
        return KtDiagnosticWithParameters3(
            element,
            a,
            b,
            c,
            effectiveSeverity,
            this,
            positioningStrategyKind ?: defaultPositioningStrategyKind,
            context,
        )
    }

    @InternalDiagnosticFactoryMethod
    fun onOrFallback(
        element: AbstractKtSourceElement?,
        a: A,
        b: B,
        c: C,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnostic? {
        return on(
            element ?: return createFallbackDiagnostic(
                KtDiagnosticWithParameters3(
                    KtMissingSourceElement,
                    a,
                    b,
                    c,
                    severity,
                    this,
                    defaultPositioningStrategyKind,
                    context
                )
            ),
            a,
            b,
            c,
            positioningStrategyKind,
            context,
        )
    }
}

class KtDiagnosticFactory4<A, B, C, D>(
    name: String,
    severity: Severity,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryN(name, severity, defaultPositioningStrategyKind, rendererFactory) {
    @InternalDiagnosticFactoryMethod
    fun on(
        element: AbstractKtSourceElement,
        a: A,
        b: B,
        c: C,
        d: D,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnosticWithParameters4<A, B, C, D>? {
        val effectiveSeverity = getEffectiveSeverity(context.languageVersionSettings) ?: return null
        return KtDiagnosticWithParameters4(
            element,
            a,
            b,
            c,
            d,
            effectiveSeverity,
            this,
            positioningStrategyKind ?: defaultPositioningStrategyKind,
            context,
        )
    }


    @InternalDiagnosticFactoryMethod
    fun onOrFallback(
        element: AbstractKtSourceElement?,
        a: A,
        b: B,
        c: C,
        d: D,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnostic? {
        return on(
            element ?: return createFallbackDiagnostic(
                KtDiagnosticWithParameters4(
                    KtMissingSourceElement,
                    a,
                    b,
                    c,
                    d,
                    severity,
                    this,
                    defaultPositioningStrategyKind,
                    context
                )
            ),
            a,
            b,
            c,
            d,
            positioningStrategyKind,
            context,
        )
    }
}

class KtDiagnosticFactory5<A, B, C, D, E>(
    name: String,
    severity: Severity,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryN(name, severity, defaultPositioningStrategyKind, rendererFactory) {
    @InternalDiagnosticFactoryMethod
    fun on(
        element: AbstractKtSourceElement,
        a: A,
        b: B,
        c: C,
        d: D,
        e: E,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnosticWithParameters5<A, B, C, D, E>? {
        val effectiveSeverity = getEffectiveSeverity(context.languageVersionSettings) ?: return null
        return KtDiagnosticWithParameters5(
            element,
            a,
            b,
            c,
            d,
            e,
            effectiveSeverity,
            this,
            positioningStrategyKind ?: defaultPositioningStrategyKind,
            context,
        )
    }


    @InternalDiagnosticFactoryMethod
    fun onOrFallback(
        element: AbstractKtSourceElement?,
        a: A,
        b: B,
        c: C,
        d: D,
        e: E,
        positioningStrategyKind: PositioningStrategyKind?,
        context: DiagnosticContext,
    ): KtDiagnostic? {
        return on(
            element ?: return createFallbackDiagnostic(
                KtDiagnosticWithParameters5(
                    KtMissingSourceElement,
                    a,
                    b,
                    c,
                    d,
                    e,
                    severity,
                    this,
                    defaultPositioningStrategyKind,
                    context
                )
            ),
            a,
            b,
            c,
            d,
            e,
            positioningStrategyKind,
            context,
        )
    }
}

// ------------------------------ factories for deprecation ------------------------------

sealed class KtDiagnosticFactoryForDeprecation<F : KtDiagnosticFactoryN>(
    val name: String,
    val deprecatingFeature: LanguageFeature,
    val warningFactory: F,
    val errorFactory: F
)

private const val WARNING = "_WARNING"
private const val ERROR = "_ERROR"

class KtDiagnosticFactoryForDeprecation0(
    name: String,
    featureForError: LanguageFeature,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryForDeprecation<KtDiagnosticFactory0>(
    name,
    featureForError,
    KtDiagnosticFactory0("$name$WARNING", Severity.WARNING, defaultPositioningStrategyKind, rendererFactory),
    KtDiagnosticFactory0("$name$ERROR", Severity.ERROR, defaultPositioningStrategyKind, rendererFactory)
)

class KtDiagnosticFactoryForDeprecation1<A>(
    name: String,
    featureForError: LanguageFeature,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryForDeprecation<KtDiagnosticFactory1<A>>(
    name,
    featureForError,
    KtDiagnosticFactory1("$name$WARNING", Severity.WARNING, defaultPositioningStrategyKind,rendererFactory),
    KtDiagnosticFactory1("$name$ERROR", Severity.ERROR, defaultPositioningStrategyKind,rendererFactory)
)

class KtDiagnosticFactoryForDeprecation2<A, B>(
    name: String,
    featureForError: LanguageFeature,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryForDeprecation<KtDiagnosticFactory2<A, B>>(
    name,
    featureForError,
    KtDiagnosticFactory2("$name$WARNING", Severity.WARNING, defaultPositioningStrategyKind,rendererFactory),
    KtDiagnosticFactory2("$name$ERROR", Severity.ERROR, defaultPositioningStrategyKind,rendererFactory)
)

class KtDiagnosticFactoryForDeprecation3<A, B, C>(
    name: String,
    featureForError: LanguageFeature,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryForDeprecation<KtDiagnosticFactory3<A, B, C>>(
    name,
    featureForError,
    KtDiagnosticFactory3("$name$WARNING", Severity.WARNING, defaultPositioningStrategyKind,rendererFactory),
    KtDiagnosticFactory3("$name$ERROR", Severity.ERROR, defaultPositioningStrategyKind,rendererFactory)
)

class KtDiagnosticFactoryForDeprecation4<A, B, C, D>(
    name: String,
    featureForError: LanguageFeature,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryForDeprecation<KtDiagnosticFactory4<A, B, C, D>>(
    name,
    featureForError,
    KtDiagnosticFactory4("$name$WARNING", Severity.WARNING, defaultPositioningStrategyKind,rendererFactory),
    KtDiagnosticFactory4("$name$ERROR", Severity.ERROR, defaultPositioningStrategyKind,rendererFactory)
)

class KtDiagnosticFactoryForDeprecation5<A, B, C, D, E>(
    name: String,
    featureForError: LanguageFeature,
    defaultPositioningStrategyKind: PositioningStrategyKind,
    rendererFactory: BaseDiagnosticRendererFactory,
) : KtDiagnosticFactoryForDeprecation<KtDiagnosticFactory5<A, B, C, D, E>>(
    name,
    featureForError,
    KtDiagnosticFactory5("$name$WARNING", Severity.WARNING, defaultPositioningStrategyKind,rendererFactory),
    KtDiagnosticFactory5("$name$ERROR", Severity.ERROR, defaultPositioningStrategyKind,rendererFactory)
)
