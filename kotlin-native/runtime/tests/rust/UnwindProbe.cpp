/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// Exercise the runtime's Itanium exception boundary without Kotlin, Rust or target headers.
extern "C" int printf(const char*, ...);
extern "C" void* Kotlin_Rust_catchKotlin(void (*callback)(void*), void* argument);
extern "C" void __cxa_end_catch() noexcept;

struct ExceptionObjHolder { void* handle; };
struct Foreign {};
enum Outcome { kNormal, kKotlin, kForeign };

static int cleanups;

struct Guard {
    ~Guard() { ++cleanups; }
};

__attribute__((noinline)) static void job(void* argument) {
    switch (*static_cast<Outcome*>(argument)) {
        case kNormal: return;
        case kKotlin: throw ExceptionObjHolder{argument};
        case kForeign: throw Foreign{};
    }
}

// Inlining the runtime helper here adds the Guard cleanup to its landing pad.
// Propagation must continue past that cleanup to a separate caller's catch.
__attribute__((noinline)) static Outcome dispatch(Outcome input) {
    Guard guard;
    if (!Kotlin_Rust_catchKotlin(job, &input)) return kNormal;
    __cxa_end_catch();
    return kKotlin;
}

static Outcome run(Outcome input) {
    try {
        return dispatch(input);
    } catch (const Foreign&) {
        return kForeign;
    }
}

int main() {
    const Outcome cases[] = {kNormal, kKotlin, kForeign};
    for (Outcome expected : cases) {
        cleanups = 0;
        Outcome observed = run(expected);
        if (observed != expected || cleanups != 1) {
            printf("expected %d, observed %d, cleanups %d\n", expected, observed, cleanups);
            return 1;
        }
    }
    return 0;
}
