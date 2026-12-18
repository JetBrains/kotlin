/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalWasmJsInterop::class)

package kotlin.uuid

internal actual fun secureRandomBytes(destination: ByteArray): Unit {
    val fill = SecureRandomSource.fill
        ?: throw UnsupportedOperationException(
            "No cryptographically secure random number generator is available: " +
                    "neither globalThis.crypto.getRandomValues() nor the Node.js crypto module could be found"
        )
    val randomValues = fillRandomUint8Array(fill, destination.size)
    for (index in destination.indices) {
        destination[index] = getUint8(randomValues, index).toByte()
    }
}

private object SecureRandomSource {
    /**
     * A function that fills a `Uint8Array` with cryptographically secure random values,
     * or `null` if the current environment (e.g., d8) provides none.
     *
     * See the Kotlin/JS counterpart for details about the lookup order.
     * Unlike Kotlin/JS, there is no `module.require` fallback: Kotlin/Wasm output is an ES module,
     * where neither `module` nor `require` is defined. Node.js versions able to run Kotlin/Wasm
     * expose `globalThis.crypto` anyway, so `process.getBuiltinModule` only covers environments
     * where the global was disabled or removed.
     */
    val fill: JsAny? = resolveSecureRandomFill()
}

private fun resolveSecureRandomFill(): JsAny? = js(
    """
    (() => {
        const webCrypto = typeof globalThis !== 'undefined' ? globalThis.crypto : undefined;
        if (webCrypto != null && typeof webCrypto.getRandomValues === 'function') {
            return (array) => { webCrypto.getRandomValues(array); };
        }
        if (typeof process !== 'undefined' && process != null && process.versions != null && process.versions.node != null
            && typeof process.getBuiltinModule === 'function') {
            const nodeCrypto = process.getBuiltinModule('crypto');
            if (nodeCrypto != null && typeof nodeCrypto.randomFillSync === 'function') {
                return (array) => { nodeCrypto.randomFillSync(array); };
            }
        }
        return null;
    })()
    """
)

private fun fillRandomUint8Array(fill: JsAny, size: Int): JsAny =
    js("{ const array = new Uint8Array(size); fill(array); return array; }")

private fun getUint8(array: JsAny, index: Int): Int =
    js("array[index]")
