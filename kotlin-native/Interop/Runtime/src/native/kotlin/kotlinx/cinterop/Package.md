# Package kotlinx.cinterop

Helpers for calling C and Objective-C from Kotlin/Native.

Most declarations in this package require an opt-in:

```kotlin
@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
```

Objective-C helpers such as [autoreleasepool][kotlinx.cinterop.autoreleasepool]
also require [BetaInteropApi][kotlinx.cinterop.BetaInteropApi].

## Allocate memory for a C call

[memScoped][kotlinx.cinterop.memScoped] runs a block and frees the C memory
allocated in that block when the block returns. Inside the scope,
[alloc][kotlinx.cinterop.alloc] creates one C variable.

## Pass strings

[String.cstr][kotlinx.cinterop.cstr] builds a zero-terminated UTF-8 C string.
[CPointer.toKString][kotlinx.cinterop.toKString] decodes a `const char*` back
to a Kotlin [String].

## Pass a Kotlin object to native code

[StableRef][kotlinx.cinterop.StableRef] creates a handle that keeps a Kotlin
object reachable while C or Objective-C holds the pointer returned by
[StableRef.asCPointer][kotlinx.cinterop.StableRef.asCPointer]. Dispose the
handle when native code no longer needs it.

## Pass a Kotlin function to C

[staticCFunction][kotlinx.cinterop.staticCFunction] converts a static Kotlin
function into a C function pointer. The function must not capture local state.

## Objective-C autorelease pools

[autoreleasepool][kotlinx.cinterop.autoreleasepool] runs a block inside an
Objective-C autorelease pool, matching `@autoreleasepool` in Objective-C.
