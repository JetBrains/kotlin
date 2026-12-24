/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api

/**
 * Marks an API as an implementation detail of the Analysis API. Such APIs are not intended to be used outside the implementation of the
 * Analysis API and have no compatibility guarantees.
 *
 * While the Analysis API generally strives to hide implementation details from users, due to architectural reasons, some implementation
 * details cannot be moved out of the API surface for now.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS,
)
@RequiresOptIn("Internal API which should not be used outside the Analysis API implementation modules as it does not have any compatibility guarantees")
public annotation class KaImplementationDetail

/**
 * Marks an API as internal to projects developed by JetBrains. Such APIs are not intended for public user consumption and have less strict
 * compatibility guarantees. For example, a change to the API might be implemented without a deprecation cycle.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS,
)
@RequiresOptIn("Internal API which is used in projects developed by JetBrains")
public annotation class KaNonPublicApi

/**
 * Marks an API as designed for and internal to the Kotlin IntelliJ plugin. The API is not intended for public user consumption and does not
 * have any compatibility guarantees.
 *
 * The motivation behind [KaIdeApi] is the following: in a few cases, implementing functionality in the Analysis API is more efficient or
 * more straightforward than implementing it in the Kotlin IntelliJ plugin. The resulting API is normally too specific to be considered a
 * general, public part of the Analysis API.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS,
)
@RequiresOptIn("Internal API which is used only from the IntelliJ Kotlin plugin. Such an API should not be used in other places since it has no compatibility guarantees")
public annotation class KaIdeApi

/**
 * Marks an API as experimental. The API is intended for user consumption, but it's not stable and might change at any moment, or even be
 * removed, without a deprecation cycle.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS,
)
@RequiresOptIn("Experimental API with no compatibility guarantees")
public annotation class KaExperimentalApi

/**
 * Marks an API intended for Analysis API implementations and platforms. The API is neither stable nor intended for user consumption.
 *
 * @since Kotlin 2.0.20 and IntelliJ IDEA 2024.2
 */
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS,
)
@RequiresOptIn("An API intended for Analysis API implementations and platforms. The API is neither stable nor intended for user consumption.")
public annotation class KaPlatformInterface

/**
 * Marks an API that uses context parameters, an experimental language feature.
 * The API is intended for user consumption, but it's based on a non-stable language feature that may change or be removed in the future.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Target(
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FUNCTION,
)
@RequiresOptIn("An API using the experimental 'context parameters' language feature.")
public annotation class KaContextParameterApi

/**
 * Marks an API as only available in the K2 implementation of the Analysis API.
 * In the K1 implementation, the behavior is undefined.
 *
 * @since Kotlin 2.3 and IntelliJ IDEA 2025.3
 */
@Deprecated("The annotation is obsolete since K1 doesn't provide any implementations anymore", level = DeprecationLevel.HIDDEN)
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.TYPEALIAS,
)
public annotation class KaK1Unsupported

/**
 * Marks an API not supposed to provide a context parameter bridge.
 *
 * @see KaContextParameterApi
 */
@Target(
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FUNCTION,
)
internal annotation class KaNoContextParameterBridgeRequired

/**
 * Marks a class designed as a service provider interface.
 *
 * Apply this to classes that are intended to be subclassed or implemented by external clients.
 *
 * The class members that are intended to be implemented by clients and are not directly accessible should be marked with [KaSpiExtensionPoint].
 *
 * @see KaSpiExtensionPoint
 *
 * @since Kotlin 2.5.20 and IntelliJ IDEA 2027.1
 */
@Target(AnnotationTarget.CLASS)
public annotation class KaSpi

/**
 * Marks an API as a service provider interface extension point. Such APIs are designed to be implemented, not called directly. There are no
 * compatibility guarantees for usage of these APIs, only for their implementation.
 *
 * @see KaSpi
 *
 * @since Kotlin 2.3.20 and IntelliJ IDEA 2026.1
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
@RequiresOptIn("An API designed for implementation only. Direct usage has no compatibility guarantees.")
public annotation class KaSpiExtensionPoint

/**
 * Marks a component-based API as obsolete. Such APIs are already migrated to the new context-parameter-based API but preserved for comparability.
 *
 * The old API could be marked as obsolete even if the new one is still experimental.
 *
 * @see org.jetbrains.kotlin.analysis.api.session.analyze
 */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
internal annotation class KaObsoleteComponentApi
