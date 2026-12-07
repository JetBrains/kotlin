// IGNORE_FIR
// KT-49225
// ES_MODULES
// SPLIT_PER_MODULE

// MODULE: lib
// FILE: koo.kt
inline value class Koo(val koo: String = "OK")

// FILE: bar.kt
@file:JsExport

class Bar(val koo: Koo = Koo())

// MODULE: main(lib)
// FILE: entry.mjs
// ENTRY_ES_MODULE

import { Bar } from "./kotlin_lib.mjs";

export function box() {
    return new Bar().koo;
}
