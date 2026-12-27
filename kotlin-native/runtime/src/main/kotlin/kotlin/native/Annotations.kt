/*
 * Copyright 2010-2022 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

package kotlin.native

import kotlin.experimental.ExperimentalNativeApi
import kotlin.experimental.ExperimentalObjCEnum
import kotlin.experimental.ExperimentalObjCName
import kotlin.experimental.ExperimentalObjCRefinement

/**
 * [SymbolName] is a dangerous deprecated and internal annotation. Please avoid using it.
 *
 * If you absolutely need to use the annotation, please comment at
 * [KT-46649](https://youtrack.jetbrains.com/issue/KT-46649).
 */
@RequiresOptIn(
        message = "@SymbolName is dangerous deprecated and internal annotation. " +
                "See https://youtrack.jetbrains.com/issue/KT-46649",
        level = RequiresOptIn.Level.ERROR
)
@Target(AnnotationTarget.ANNOTATION_CLASS)
@Retention(value = AnnotationRetention.BINARY)
internal annotation class SymbolNameIsInternal

/**
 * This is a dangerous deprecated and internal annotation. Please avoid using it.
 *
 * If you absolutely need to use the annotation, please comment at
 * [KT-46649](https://youtrack.jetbrains.com/issue/KT-46649).
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
@SymbolNameIsInternal
public annotation class SymbolName(val name: String)

/**
 * Marks an external top-level function that a custom Kotlin/Native SDK or the final application
 * implements. The linker resolves it by fully qualified name, parameter types and return type.
 *
 * @see ProvidesSdkFunction
 */
@ExperimentalNativeApi
@SinceKotlin("2.5")
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class DefinedInSdk

/**
 * Provides the body of a [DefinedInSdk] function with the fully qualified [name].
 * The implementation must be a top-level Kotlin function with matching parameter and return types.
 */
@ExperimentalNativeApi
@SinceKotlin("2.5")
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public annotation class ProvidesSdkFunction(val name: String)

/**
 * Forces a thread state switch from Runnable to Native around a direct call to the
 * annotated `@SymbolName external fun`.
 *
 * It also alters the exception handling: if a foreign exception is thrown from the annotated function,
 * it terminates the program (unless overridden by [kotlin.native.internal.FilterExceptions]).
 *
 * Intended for blocking native functions called via `@SymbolName` where leaving the thread
 * in the Runnable state would block GC progress.
 *
 * This is a dangerous internal annotation. Please avoid using it.
 * It may be replaced with something else in the future.
 *
 * If you absolutely need to use the annotation, please comment at
 * [KT-46649](https://youtrack.jetbrains.com/issue/KT-46649).
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
@SymbolNameIsInternal
@SinceKotlin("2.4")
public annotation class ForceNativeThreadState

/**
 * Preserve the function entry point during global optimizations.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
internal annotation class Retain

/**
 * Preserve the function entry point during global optimizations, only for the given target.
 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
internal annotation class RetainForTarget(val target: String)


/** @suppress */
@Deprecated("Use common kotlin.Throws annotation instead.", ReplaceWith("kotlin.Throws"), DeprecationLevel.ERROR)
public typealias Throws = kotlin.Throws

/** @suppress */
@Deprecated("Use kotlin.native.concurrent.ThreadLocal instead.", ReplaceWith("ThreadLocal", "kotlin.native.concurrent.ThreadLocal"))
@DeprecatedSinceKotlin(warningSince = "1.9", errorSince = "2.1")
public typealias ThreadLocal = kotlin.native.concurrent.ThreadLocal

/** @suppress */
@Suppress("DEPRECATION_ERROR")
@Deprecated("This annotation is redundant and has no effect")
@DeprecatedSinceKotlin(warningSince = "1.9", errorSince = "2.1")
public typealias SharedImmutable = kotlin.native.concurrent.SharedImmutable

/**
 * Forces a top-level property to be initialized eagerly, opposed to lazily on the first access to file and/or property.
 * This annotation can be used as temporal migration assistance during the transition from the previous Kotlin/Native initialization scheme "eager by default"
 * to the new one, "lazy by default".
 *
 * This annotation is intended to be used only as a temporal workaround and will be removed through the regular deprecation cycle as soon as the new initialization scheme will become the default one.
 * For the usages that cannot be emulated on the new initialization scheme without this annotation, it is strongly recommended to report them during the transition period, so the proper replacement can be introduced.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
@ExperimentalStdlibApi
@Deprecated("This annotation is a temporal migration assistance and may be removed in the future releases, please consider filing an issue about the case where it is needed")
public annotation class EagerInitialization

/**
 * Forbids inlining of this function/property with the dedicated K/N inliner.
 * Note: this has nothing to do with the inline keyword, it's a separate inlining phase
 * meant for optimizations. The function/property still could be inlined by LLVM though.
 */
@ExperimentalNativeApi
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
public annotation class NoInline

/**
 * Makes top level function available from C/C++ code with the given name.
 *
 * [externName] controls the name of top level function, [shortName] controls the short name.
 * If [externName] is empty, no top level declaration is being created.
 */
@ExperimentalNativeApi
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
public actual annotation class CName(actual val externName: String = "", actual val shortName: String = "")

/**
 * Instructs the Kotlin compiler to use a custom Objective-C and/or Swift name for this class, property, parameter or function.
 * @param exact specifies if the name of a class should be interpreted as the exact name.
 * E.g. the compiler won't add a top level prefix or the outer class names to exact names.
 */
@Target(
        AnnotationTarget.CLASS,
        AnnotationTarget.PROPERTY,
        AnnotationTarget.VALUE_PARAMETER,
        AnnotationTarget.FUNCTION
)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
@ExperimentalObjCName
@SinceKotlin("1.8")
public actual annotation class ObjCName(actual val name: String = "", actual val swiftName: String = "", actual val exact: Boolean = false)

/**
 * Instructs the Kotlin compiler to generate a NS_CLOSED_ENUM typedef for the annotated enum class. The name of the generated type will
 * be the name of the enum type with "NSEnum" appended. This name can be overridden with the "name" parameter, which is treated
 * as an exact name. Additionally, a separate name for Swift can be specified using the swiftName parameter.
 * For Objective-C, the enum literals will always be prefixed with the type name, always capitalizing the first character of the entry
 * name, regardless whether they are implied or set explicitly via ObjCName or EntryName, as they live in a global namespace.
 * For Swift, no such disambiguation prefixes will be added. The NSEnum values are accessible via the "nsEnum" property.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
@ExperimentalObjCEnum
@SinceKotlin("2.3")
public actual annotation class ObjCEnum(actual val name: String = "", actual val swiftName: String = "") {
    /**
     * This annotation affects the names of the generated NS_CLOSED_ENUM enumerators. It overrides the implied enum entry name and an enum
     * entry name set via @ObjCName. A separate name for Swift can be specified via the swiftName parameter. An EntryName annotation will
     * always override the Swift name implied or set by other means, even if swiftName is not set explicitly. This annotation does
     * not override the prefix implied or set by ObjCEnum.
     */
    @Target(AnnotationTarget.PROPERTY)
    @Retention(AnnotationRetention.BINARY)
    public actual annotation class EntryName(actual val name: String, actual val swiftName: String = "")
}

/**
 * Instructs the Kotlin compiler to suppress name collision errors when generating Objective-C headers
 * with the `-Xbinary=objcExportErrorOnNameCollisions=true` compiler option.
 *
 * This annotation is intended for standard library functions and constructors with inherent overloads
 * (e.g., Appendable, StringBuilder) where name mangling is unavoidable but should not prevent users
 * from using these types in their public APIs.
 */
@Target(
        AnnotationTarget.FUNCTION,
        AnnotationTarget.CONSTRUCTOR
)
@Retention(AnnotationRetention.BINARY)
internal actual annotation class ObjCExportIgnoreNameCollision

/**
 * Meta-annotation that instructs the Kotlin compiler to remove the annotated class, function or property from the public Objective-C API.
 *
 * Annotation processors that refine the public Objective-C API can annotate their annotations with this meta-annotation
 * to have the original declarations automatically removed from the public API.
 *
 * Note: only annotations with [AnnotationTarget.CLASS], [AnnotationTarget.FUNCTION] and/or [AnnotationTarget.PROPERTY] are supported.
 */
@Target(AnnotationTarget.ANNOTATION_CLASS)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
@ExperimentalObjCRefinement
@SinceKotlin("1.8")
public actual annotation class HidesFromObjC

/**
 * Instructs the Kotlin compiler to remove this class, function or property from the public Objective-C API.
 */
@HidesFromObjC
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
@ExperimentalObjCRefinement
@SinceKotlin("1.8")
public actual annotation class HiddenFromObjC

/**
 * Meta-annotation that instructs the Kotlin compiler to mark the annotated function or property as
 * `swift_private` in the generated Objective-C API.
 *
 * Annotation processors that refine the public API in Swift can annotate their annotations with this meta-annotation
 * to automatically hide the annotated declarations from Swift.
 *
 * See Apple's documentation of the [`NS_REFINED_FOR_SWIFT`](https://developer.apple.com/documentation/swift/objective-c_and_c_code_customization/improving_objective-c_api_declarations_for_swift)
 * macro for more information on refining Objective-C declarations in Swift.
 *
 * Note: only annotations with [AnnotationTarget.FUNCTION] and/or [AnnotationTarget.PROPERTY] are supported.
 */
@Target(AnnotationTarget.ANNOTATION_CLASS)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
@ExperimentalObjCRefinement
@SinceKotlin("1.8")
public actual annotation class RefinesInSwift

/**
 * Instructs the Kotlin compiler to mark this function or property as `swift_private` in the generated Objective-C API.
 *
 * See Apple's documentation of the [`NS_REFINED_FOR_SWIFT`](https://developer.apple.com/documentation/swift/objective-c_and_c_code_customization/improving_objective-c_api_declarations_for_swift)
 * macro for more information on refining Objective-C declarations in Swift.
 */
@RefinesInSwift
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.BINARY)
@MustBeDocumented
@ExperimentalObjCRefinement
@SinceKotlin("1.8")
public actual annotation class ShouldRefineInSwift
