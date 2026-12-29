/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package kotlin.js

import kotlin.internal.UsedFromCompilerGeneratedCode

@RequiresOptIn(message = "JsDynamicSuperclass is dangerous and may not work in the general case!")
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS)
internal annotation class JsDynamicSuperclassIntrinsic

/**
 * A magic class used for dynamically subclassing another class whose constructor we only know at runtime.
 *
 * During codegen, direct subclasses of [JsDynamicSuperclass] are generated to extend from [ctor]. If the subclass is a local class,
 * it is not lifted to the top level, unlike normal classes, and kept inside its original scope.
 *
 * For example:
 * ```kotlin
 * fun <T : Any, S> foo(ctor: JsClass<T>, arg: S): T {
 *   class C(private val s: S) : JsDynamicSuperclass(ctor)
 *
 *   return C(arg).unsafeCast<T>()
 * }
 * ```
 *
 * The code above is (roughly) translated to:
 * ```javascript
 * function foo(ctor, arg) {
 *   class C extends ctor {
 *     constructor(s) {
 *       super();
 *       this.s = s;
 *     }
 *   }
 *   return new C(arg);
 * }
 * ```
 */
@JsDynamicSuperclassIntrinsic
@UsedFromCompilerGeneratedCode
internal abstract external class JsDynamicSuperclass(ctor: JsClass<*>?)
