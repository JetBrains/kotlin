# Kotlin/Native runtime Porting API

The required `porting.bc` module supplies platform services to the rest of the runtime.
The main module owns the [C++ contracts](../main/cpp/porting). Each production source in
[cpp](cpp) implements one service in `kotlin::porting`. The same sources are used in
stock builds and as defaults for a [custom SDK](../../../custom-sdk/README.md#port-the-runtime).
This interface can change in any Kotlin revision.

## Services

To replace a service in an SDK, copy its source to `port/` next to `target.json` and edit the copy.
For example, `port/Clock.cpp` replaces the clock. The header documents the contract.

| Header | Source | Responsibility |
| --- | --- | --- |
| [Clock.hpp](../main/cpp/porting/Clock.hpp) | [Clock.cpp](cpp/Clock.cpp) | Shares a monotonic time base across workers, GC and Kotlin timers. Also supplies Unix wall time in nanoseconds. |
| [Console.hpp](../main/cpp/porting/Console.hpp) | [Console.cpp](cpp/Console.cpp) | Initializes the console and implements UTF-8 output, flushing, chunk input and byte input. |
| [CpuFeatures.hpp](../main/cpp/porting/CpuFeatures.hpp) | [CpuFeatures.cpp](cpp/CpuFeatures.cpp) | Reports optional SSE4.1, AVX2 and NEON support for string hashing and rounding. |
| [MemoryDump.hpp](../main/cpp/porting/MemoryDump.hpp) | [MemoryDump.cpp](cpp/MemoryDump.cpp) | Opens a binary stream without taking ownership of the caller's file descriptor. |
| [MemoryUsage.hpp](../main/cpp/porting/MemoryUsage.hpp) | [MemoryUsage.cpp](cpp/MemoryUsage.cpp) | Estimates peak process memory in bytes or zero if unavailable. |
| [Random.hpp](../main/cpp/porting/Random.hpp) | [Random.cpp](cpp/Random.cpp) | Fills a complete UUID buffer from the operating system's random source or returns an error. |
| [StackFrame.hpp](../main/cpp/porting/StackFrame.hpp) | [StackFrame.cpp](cpp/StackFrame.cpp) | Adjusts a return address to locate the call site for source information. |
| [Symbols.hpp](../main/cpp/porting/Symbols.hpp) | [Symbols.cpp](cpp/Symbols.cpp) | Looks up image names and symbols and preserves the fallback for unknown addresses. |
| [ThreadExit.hpp](../main/cpp/porting/ThreadExit.hpp) | [ThreadExit.cpp](cpp/ThreadExit.cpp) | Runs thread-exit callbacks in reverse order and tracks when the thread has cleared its key. |
| [ThreadId.hpp](../main/cpp/porting/ThreadId.hpp) | [ThreadId.cpp](cpp/ThreadId.cpp) | Supplies a numeric ID for diagnostics, unique among currently running threads. |
| [Threading.hpp](../main/cpp/porting/Threading.hpp) | [Threading.cpp](cpp/Threading.cpp) | Exposes consistent native handles for Worker and sets the current thread's name. |
| [Unwind.hpp](../main/cpp/porting/Unwind.hpp) | [Unwind.cpp](cpp/Unwind.cpp) | Captures return addresses with or without allocation, honoring the requested frame skip. |
| [VirtualMemory.hpp](../main/cpp/porting/VirtualMemory.hpp) | [VirtualMemory.cpp](cpp/VirtualMemory.cpp) | Maps zero-filled writable memory for the allocator and releases each mapping. |

## Implement the contract

* Include the header of the service and implement all of its functions. Building an SDK fails if some are missing.
* Functions declared with [`KONAN_PORTING_SAFE_CALL`](../main/cpp/porting/Calls.hpp)
  can run in Kotlin's runnable state or during early startup. They must be safe in
  each documented context. Keep OS calls in the small annotated boundary. The calls
  checker still instruments helpers and callback bodies.
* The runtime registers thread-exit callbacks in native state so registration can
  wait for OS locks without delaying GC. The thread-exit check runs before the
  calls checker can safely access its own thread-local
  state. Preserve its behavior before the first registration and during teardown.
  Workers, detached Kotlin threads and the finalizer thread call
  `OnRuntimeThreadFinishing()` in native state before returning to the OS.
  A port can drain the registered callbacks here if the OS would invoke them
  under a lock. Clear the thread's key before calling them and prevent double
  execution. Keep the OS callback for threads that enter Kotlin from native code.
  On POSIX the hook can be empty.
* A worker's platform handle is independent of the diagnostic thread ID.
* Use the error convention in the individual header. Preserve the caller's ownership
  of buffers and file descriptors. Stack capture and error printing may run while
  reporting an earlier failure.
* The runtime assumes a C++17 library with threads, mutexes and condition variables.
  Porting the services alone cannot supply an LLVM backend, change object layouts or
  implement a different C++ exception ABI.

## Test a service

[PortingTest.cpp](cpp/PortingTest.cpp) checks the default implementations.

```sh
./gradlew :kotlin-native:runtime:linux_x64RuntimeTest -Pgtest_filter='PortingTest.*:PolyHashTest.*'
```

To check another implementation, build an SDK and [run the tests](../../../custom-sdk/README.md#test-an-sdk) with it.

## Add a service

Add a header to [the contracts](../main/cpp/porting), an implementation with the same name to [cpp](cpp) and
a test to [PortingTest.cpp](cpp/PortingTest.cpp).
