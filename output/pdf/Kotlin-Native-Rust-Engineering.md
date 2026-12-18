# Rewriting the Kotlin/Native runtime in Rust

Architecture, safety and feasibility of an opt-in 64-bit implementation

18 December 2026  ·  Implementation c3a0a1205ef  ·  Measurements dd4f47ced1d

### Abstract

The experimental branch can run the same Kotlin library with either the default C++ runtime or an opt-in Rust implementation. It preserves the compiler’s object and calling conventions, keeps object addresses stable and replaces several high-frequency operations together. This makes the port useful for controlled comparison while leaving a substantial native integration layer in place.

The evidence supports keeping the port available as an option on the tested Apple targets. The branch improved allocation throughput and reduced the time Kotlin threads spent fully suspended. The measurements do not establish that an application will render more frames, consume less energy or experience fewer long stalls. Larger caches exposed a repeatable latency regression.

### Three results that constrain the design decision

| Experiment | Observed result | What the result establishes |
| --- | --- | --- |
| Allocation ring on M4 Max | 17.78 to 38.44 million updates/s for 1 KiB buffers. | The complete allocation and replacement loop improved. The test cannot isolate what Rust contributed. |
| Compose on iPhone 15 Pro | 1.8 to 2.0 ms less time stopped across 720 updates. | All 40 paired launch totals improved. The 120 Hz callback results remain inconclusive. |
| Five threads, 50 MiB of cached payload | Time stopped fell 91.9%. Page refresh p99 rose 51.0%. | The slowest page refreshes remain a separate engineering problem. |

Rust adds a way to express who owns a resource and when cleanup runs. The compiler cannot establish Kotlin graph reachability or the validity of foreign pointers. The feasibility question is whether the remaining unsafe contracts can be kept small enough to review and test.

### Reading the implementation

Sections 2–7 follow an allocation from the compiler boundary through marking, reclamation and scheduling. Sections 8–10 examine transfers of ownership, native exceptions and the limits of Rust’s safety guarantees. Sections 11–13 separate measured costs from plausible explanations. Sections 14–15 give an evaluation plan and reproduction instructions.

*Both runtimes came from the same revision of the experimental branch. This comparison does not measure a separately built upstream master or isolate a language-only effect.*

**Sources**   [Runtime overview](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/README.md)  ·  [Allocation study](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/kotlin-native/runtime/tests/rust/bench/ALLOCATION_RESULTS.md)  ·  [GC stress report](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress.pdf)  ·  [Raw observations and replay tools](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress-Evidence.zip)

## 2. A link-time choice preserves the Kotlin ABI

The migration boundary is the native link. The frontend produces Kotlin libraries with the existing object model. The backend selects a coherent set of runtime modules for each final binary. An application can switch back by relinking. Every participant in one process must agree on which implementation owns the heap, roots and thread registry.

**Figure 1   /   Selection and ownership at the native link**

The common Kotlin input goes to the linker. The default uses the C++ runtime, allocator, GC and scheduler. The Rust selection links the Rust module, exception IR, rust_support and adapters. Both use platform services.

### What the distribution ships

Gradle emits one optimized no_std Rust module and combines it with native adapters and handwritten LLVM exception IR. The final binary needs neither the Rust standard library nor its panic runtime. Linking LLVM bitcode lets the optimizer inline allocation paths into generated Kotlin code. This also couples the build to compatible Rust and Kotlin/Native LLVM versions.

The rust_support module recompiles selected shared sources with KONAN_RUST_RUNTIME enabled. It excludes displaced implementations such as Arrays.cpp and KString.cpp. The compiler separates automatic caches by runtime. Supply distinct explicit caches, and rebuild them after changing bitcode.

### Compatibility has a cost

The 64-bit implementation follows the existing metadata prefix, reference updates and shadow stack. A moving collector would require a plan for native aliases, pinning and relocation of every live slot. Preserving addresses avoids those changes and gives up compaction. No optimizer pass to remove Kotlin boxing is assumed in this study.

The Rust option requires the custom paged allocator, disabled mmap and no auxiliary GC threads. The default garbage collector (GC) uses concurrent mark-and-sweep (CMS) and adaptive scheduling. A restricted stop-the-world mode is also available with one marker and synchronous weak processing. This paper evaluates the default concurrent path.

*The distribution build opts in with kotlin.native.rustRuntimeTargets. An application linking a prepared distribution does not need rustc. An unsupported combination must fail at configuration time.*

**Sources**   [Distribution build](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/build.gradle.kts)  ·  [Module selection](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/backend.native/compiler/ir/backend.native/src/org/jetbrains/kotlin/backend/konan/CompilerOutput.kt)  ·  [Binary constraints](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/backend.native/compiler/ir/backend.native/src/org/jetbrains/kotlin/backend/konan/NativeSecondStageCompilationConfig.kt)  ·  [Cache configuration](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/backend.native/compiler/ir/backend.native/src/org/jetbrains/kotlin/backend/konan/SetupConfiguration.kt)  ·  [LLVM allocation inlining](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/backend.native/compiler/ir/backend.native/src/org/jetbrains/kotlin/backend/konan/llvm/runtime/RuntimeLinkage.kt)  ·  [ABI layouts](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/lib.rs)

## 3. What a 512-byte array costs

Consider a ByteArray with 512 payload bytes on a 64-bit target. The object reference points at the type or metadata word. A collector word immediately before that address serves as both the mark and a link in the tracing work list. The array count and alignment complete a 16-byte array header.

**Figure 2   /   Array layout relative to the Kotlin reference**

Offsets in bytes. Widths are schematic. The aligned request occupies 8 + 16 + 512 = 536 bytes. A regular object without an array count has a different header.

### The common path

The allocator selects a size class, reads its page from the current thread’s cache and advances a cursor through a run of free slots. The mutator accumulates occupied capacity locally. Reporting in batches of at least 8 KiB amortizes shared counter updates, at the cost of temporarily understating pressure across threads.

The runtime initializes the zeroed object, writes the type and count, applies the allocation barrier and publishes the return root after a release fence. Finalizable objects acquire extra metadata before publication. While marking or processing weak references, a new object is born marked. It can survive to the next cycle even if the program drops it immediately.

### Size classes trade unused bytes for more page owners

Small slots use 16 KiB pages. Through 128 bytes, the allocator uses exact eight-byte increments. Above that, a lookup table maps requests through 2 KiB to a class and stride. Extra fits for 128, 256, 512 and 1,024 byte payloads account for header space. Without the 536-byte fit, the example would round to 640 bytes, wasting 104 bytes. The two strides fit 30 and 25 slots respectively.

Each additional class can strand a partially filled page on a thread. Larger requests through 65,560 bytes use 21 slab classes. Each slab holds at least four objects and rounds up to a 16 KiB multiple. Still larger objects receive dedicated allocations.

An exhausted run leads to another free run, a page handed off by a departing thread, a page published by the sweeper or fresh storage. A fast cursor advance and a refill therefore have different latency distributions. A throughput average combines them.

*The 640-byte example compares two Rust layout choices. C++ allocation sizes were outside this calculation. Slot capacity, reported live bytes and process footprint answer different questions.*

**Sources**   [Allocator and size lookup](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap.rs)  ·  [Object publication](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap/objects.rs)  ·  [C++ layout checks](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/cpp/Memory.cpp)  ·  [Compiler ABI types](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/lib.rs)  ·  [Ring benchmark](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/kotlin-native/runtime/tests/rust/bench/ALLOCATION_RESULTS.md)

## 4. The two suspension boundaries

The default collector performs whole-heap, concurrent mark-and-sweep with one collector thread. A collection, or epoch, includes two periods of full suspension. A mutator is a thread executing Kotlin code that can change the object graph. It may keep allocating and changing references while the collector traces or sweeps.

**Figure 3   /   One collection under the normal concurrent policy**

The two waits cover coordination before full suspension. The pause counter sums Pause 1 and Pause 2. Widths have no time scale. Termination work can move into the second pause.

### Registration and the first pause

A pinned allocation holds a shared C++ ThreadData view followed by a Rust attachment. The attachment stores allocation state, thread-local roots and the top of the shadow stack. Compiled functions link frames containing their reference slots. A dense registry lets the collector visit attached threads without following a chain of owning objects.

The collector enables polling, requests suspension and uses the registry lock to stabilize membership while it waits. A thread returning from native code must check for a new request before it can touch the Kotlin heap again. The scanner can now read the current frame and thread-local roots. Borrowed frame addresses cannot escape this interval.

### Move only work that can safely wait

The scanner traces stack and permanent objects immediately. Stack objects may disappear as soon as their owner resumes. It buffers up to 512 untagged heap references for later marking. Overflow goes directly on the mark stack during suspension. This bounds scratch space and prevents a large root set from losing entries.

The collector enables write barriers before resumption. It then queues buffered roots and scans stable roots before ordinary globals. Native threads must synchronize a final handle release with that stable scan. Otherwise a last release could remove a root between the snapshot and the scan.

Ordinary globals travel through a different path. Threads append slot addresses to private blocks of up to 64 entries. A release operation publishes a chain of blocks. The marker acquires the head and reads the slot values atomically because the list is stable but its referents can change.

**Sources**   [Epoch control](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/cycle.rs)  ·  [Suspension](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/safepoint/suspension.rs)  ·  [Thread registry](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/roots/threads.rs)  ·  [Root capture](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/roots.rs)  ·  [Shadow frames](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/memory.rs)  ·  [GC statistics](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/stats.rs)

## 5. Why an empty mark stack is insufficient

Snapshot-at-the-beginning marking preserves objects that were reachable at the start of the collection. A write can destroy the last path to an object before the marker arrives. The deletion barrier preserves the old target. This retains some newly dead objects for an extra cycle, but lets marking proceed while the graph changes.

### A deletion that the collector would otherwise miss

| Step | Collector | Mutator and invariant |
| --- | --- | --- |
| 1   Snapshot | A root reaches array A. A points to B, which points to C. A is queued. | The array has a non-null mark link. Its elements have yet to be visited. |
| 2   Overwrite | The marker has not reached B. | Before clearing the slot in A, the writer claims B and publishes it as marking work. |
| 3   Scan | The scan sees the cleared slot. Draining the published work visits B and C. | An array may skip the bulk barrier after scan completion. Merely queuing it is insufficient. |

Each object’s preceding word starts null. An atomic claim installs a non-null link and prevents duplicate traversal. Popping leaves the object marked. Bulk copies examine overwritten destination slots in batches of up to 128, including overlapping copies. The marker can follow simple single-successor chains without another stack entry.

### Close admission before testing for quiescence

A writer can claim an object and stall before it links the object into the published list. To distinguish an idle graph from an incomplete publication, one atomic word encodes the phase and number of admitted producers. A scoped producer guard releases its admission after publishing.

```
drain local and published work
if compare_exchange(MARK with zero producers, CLOSING) succeeds
    if published is empty      enter WEAK
    otherwise                  reopen MARK and drain again
otherwise                      retry or suspend and finish draining
```

The compare-and-exchange closes admission and acquires prior producer releases. A weak read admitted during marking may promote its target. After closure it can return only a marked object. If attempts run out, the collector suspends mutators to finish the drain. The retry bound limits attempts, while the amount of outstanding work determines how long that pause lasts.

*The pseudocode describes phase transitions. The implementation uses one phase word, an intrusive stack and explicit acquire and release operations. Two independent flags for admission and producer count would require a separate argument excluding races between them.*

**Sources**   [Mark stack and scanning](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc.rs)  ·  [Cycle, Producer and weak reads](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/concurrent.rs)  ·  [Fallback suspension](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/cycle.rs)  ·  [Executable reachability model](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/properties.rs)

## 6. Returning pages without racing the sweeper

The second suspension gives the collector exclusive access to mutator caches. It closes the barriers, invalidates the caches and detaches the ordinary and metadata page lists. The collector can now resume application threads without scanning every slot under suspension. The cost of the remaining parallelism is a strict page ownership protocol.

### Who may change a page?

| State | Owner and permitted access | Transition |
| --- | --- | --- |
| Active | One mutator advances the cursor and fills free slots. | A departing mutator may offer unused space through a separate handoff slot. |
| Detached | Only the collector walks the page, clears marks and merges adjacent holes. | During sweep, new allocations use other pages until this page is published. |
| Published | A mutator may claim the ready page. The sweeper can still maintain an independent list link. | No further sweeper writes to the cursor, free runs or object slots are allowed. |
| Idle slab | The allocator can retain a bounded set of empty large slabs for reuse. | An untouched spare expires at the next sweep. A survivor can still pin an entire slab. |

Only the collector pushes onto the ready stack, and it publishes a page at most once between final suspensions. A popped page cannot reappear while a stale pop is pending in that interval. Thread exit uses a separate path so it cannot silently invalidate that argument.

### An unreachable object can still need its storage

The sweeper visits ordinary bodies before metadata. An unmarked object whose header value is below the lowest detached metadata page cannot refer to a cell on those pages. This lets the common case skip a descriptor lookup. Other candidates require the full synchronized check. An association installed after detachment can target only a live or new object.

The sweeper queues required cleanup once and preserves a body until finalizer completion becomes visible. A held body does not keep every referent alive. The finalizer must restrict its reads accordingly. Regular batches complete in epoch order. Apple main-thread work can follow a separate queue so a synchronous caller on that thread need not wait for itself.

For example, consider an unreachable cleaner with a pending callback. The first sweep transfers its cleanup record to the queue. A second epoch can arrive before the callback runs. It must preserve the pending body without scheduling the same action again. Only publication of completion permits reuse.

*Up to 16 MiB of newly empty large slabs can be retained per sweep. Previously full slabs in the first 6 MiB of that budget may be cleared early. Partly occupied slabs fall outside the cap, so it cannot bound resident memory.*

**Sources**   [Page and run ownership](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap.rs)  ·  [Sweep and metadata](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap/sweep.rs)  ·  [Finalizer queues](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap/finalizers.rs)  ·  [Apple disposal](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap/finalizers/apple.rs)  ·  [Cleanup hooks](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap/hooks.rs)

## 7. Collection frequency and allocation stalls

The allocator reports occupied capacity to the pacer. The adaptive policy compares reported pressure with a threshold. A soft crossing schedules concurrent work. Above the wait threshold, participating mutators can park in native state until collection progresses. A parked worker may miss an application deadline even when both measured collector pauses are short.

### An example under the default adaptive policy

Let T be a heap target in MiB. The soft trigger is 0.90 T. Small heaps can leave too few bytes between this trigger and the point where mutators wait. Under the default, uncapped and autotuned configuration, the policy makes up the gap to 2 MiB of headroom, subject to a limit of one quarter of T.

```
extra(T) = min(0.25 × T, max(0, 2 MiB − 0.10 × T))
wait(T)  = T + extra(T)
```

| Target | Soft trigger | Extra space | Wait threshold | Trigger to wait |
| --- | --- | --- | --- | --- |
| 5 MiB | 4.5 MiB | 1.25 MiB | 6.25 MiB | 1.75 MiB |
| 10 MiB | 9 MiB | 1 MiB | 11 MiB | 2 MiB |
| 20 MiB | 18 MiB | 0 MiB | 20 MiB | 2 MiB |

A pressure-driven foreground sweep can also credit existing reservations. For aligned live bytes L and reserved bytes R, start with B = 2L. The next eligible target is the maximum of 5 MiB, B and min(R, wait(B)). For 3 MiB live and 7 MiB reserved, the resulting target is 7 MiB. Reserved space in the wrong size class may still be unusable.

### The scheduler changes observable behavior

An allocation report carries a generation number. Comparing that number with the current generation prevents a report from starting a collection against a superseded target. Requests can coalesce before a snapshot. A later explicit request needs a new epoch. The adaptive scheduler uses a timer, while manual policy waits for explicit requests. Aggressive policy adds requests at newly observed call stacks.

GC.pauseOnTargetHeapOverflow can read true with the default headroom policy active. Explicitly assigning true enforces the nominal target immediately. Assigning false disables these waits. Fixed targets, caps and nondefault controls can bypass the adaptive adjustment. A configuration round trip may therefore change behavior.

*These thresholds apply to accounting counters. Pressure resets before sweep and adds survivors back afterwards. Resident memory also includes native stacks, metadata, unused capacity and non-Kotlin allocations.*

**Sources**   [Adaptive policy](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/pacer/adaptive.rs)  ·  [Pressure and reset](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/pacer.rs)  ·  [Mutator waits](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/pacer/assists.rs)  ·  [Tuning API](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/pacer/config.rs)  ·  [Aggressive policy](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/pacer/aggressive.rs)

## 8. Following a job across two workers

A worker transfer crosses two ownership systems. The runtime has to keep the Kotlin argument reachable while native threads wait. It must also decide which thread owns the job record, retained result and responsibility for cleanup. The implementation passes an opaque handle to the same heap object. It does not copy the payload bytes.

### The dispatch protocol

| Step | Ownership and synchronization | Failure condition to test |
| --- | --- | --- |
| Submit | The caller retains the argument. C++ holds the registry lock while Rust creates a future and enqueues the job. | If the worker has exited, unlock and return to runnable state before releasing the handle and throwing. |
| Dequeue | The owner takes a ready job under the inbox lock. Timed jobs live in a stable min-heap. | A timer with an earlier deadline must wake the owner. A notification must not extend a finite park deadline. |
| Run | The dispatcher releases the queue lock before calling Kotlin. A frame guard restores the previous shadow stack. | An exception or a nested callback can terminate the worker while the outer job is still running. |
| Complete | One claimant takes the retained result. A blocked consumer looks up its ID again after every wakeup. | Table growth or deletion can move entries. A cached ready state cannot grant ownership. |

### When avoiding a queue round trip is safe

On Apple platforms, an idle worker in an untimed wait with no pending timers may accept a direct handoff. Delivery under the lock counts as dequeue. A subsequent immediate stop cannot cancel a job already delivered. Each reservation consumes exactly one semaphore signal even if delivery precedes the wait.

Futures use 16 separately locked tables. A table can transfer an outcome directly to one waiting claimant. Other waiters use its condition variable. The 32-bit ID API skips zero and live IDs at wraparound, but a very old consumed ID can eventually be reused.

The dedicated dispatcher stays in native state across waits, queue operations and result publication. It reenters runnable state for Kotlin callbacks. Blocking while runnable could hold up a global suspension. Returning while holding a queue lock could instead stall a callback that needs the same lock.

### What the program must still synchronize

The job protocol protects the handoff and result. If the sending thread also keeps an alias to mutable data, the application remains responsible for coordinating access. A retained handle keeps the object alive. It does not make concurrent writes safe.

**Sources**   [Submission](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/worker/submission.rs)  ·  [Dispatch](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/worker/dispatch.rs)  ·  [Future tables](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/worker/futures.rs)  ·  [Direct delivery](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/worker/handoff.rs)  ·  [C++ registry](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/main/cpp/Worker.cpp)

## 9. A Kotlin exception can outlive its thread

The collector sees Kotlin references through roots it knows how to scan. A foreign stack frame may hold a Kotlin value across a collection, an exception or even the exit of the originating thread. The runtime represents that lifetime explicitly with a stable handle. Keeping addresses fixed helps native identity, but an address alone is insufficient to keep an object live.

### The exception path

| Boundary | Action | Obligation |
| --- | --- | --- |
| Throw | Rust places one stable Kotlin handle in a platform exception payload and calls __cxa_throw. | The platform owns the exception allocation. A saved exception pointer can extend its lifetime. |
| Unwind | A C-unwind boundary permits cleanup. Typed LLVM landing pads select Kotlin’s exception type. | A foreign exception must pass through. Generated Kotlin catches need compatible type information. |
| Catch | An active Kotlin catch is represented by a Rust guard. Its destructor calls __cxa_end_catch. | End the catch even when translation or reporting raises another exception. |
| Last release | The platform invokes the payload destructor, which drops the external handle. | A late destructor may have no compiler thread-local state. The final decrement must still respect root scanning. |

### Why typed catches still need LLVM IR

The branch supplies strong Itanium type information and typed catches in unwind.ll. The build checks optimized Rust IR before redirecting cleanup pads to the platform C++ personality. A compiler upgrade can change emitted IR. Review the linked result when changing toolchains or adding destructors. C++ still provides exception-pointer rethrow and terminate-handler access.

### Objective-C is another lifetime boundary

On Apple targets, Rust handles converter caching, association state and retain or release operations. An Objective-C++ resolver handles class and protocol lookup on a cache miss. Calls out may reenter Kotlin. A scoped guard restores the previous thread state, including on unwind, and the transition back to runnable observes suspension requests.

An autorelease pool can run destructors while it drains. The worker releases its queue lock before invoking Kotlin and drains the pool in native state. The ordering matters whenever a destructor spins a nested event loop or submits another job.

*Remaining dependencies include NSString conversion, Swift subclass integration, stack capture and platform terminate handling. Their removal would require tests of observable ABI behavior across mixed-language binaries, including dynamic caches and callbacks on foreign threads.*

**Sources**   [External handles](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/external/handles.rs)  ·  [Exceptions](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/exceptions.rs)  ·  [Typed landing pads](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/unwind.ll)  ·  [Apple guards](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/interop/apple.rs)  ·  [Objective-C++ resolver](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/main/cpp/ObjCExport.mm)  ·  [IR checks](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/build.gradle.kts)

## 10. What Rust can enforce

The clearest potential safety benefit is local. A value can represent a temporary right to publish work or an obligation to restore state. The compiler tracks the lifetime of that value and emits cleanup along supported exit paths. The implementation still needs a correct definition of the right, a sound way to acquire it and a correct destructor.

### Producer admission in pseudocode

```
struct Producer<'a>(&'a Cycle)
enter()  →  Option<Producer<'_>>
drop     →  release this producer’s admission
```

The guard borrows the cycle, so ordinary safe code cannot use that borrow after the cycle’s lifetime. Moving the guard transfers the cleanup obligation. The atomic admission protocol must still prevent a premature close. The compiler cannot infer the set of live Kotlin objects, validate a raw address from foreign code or ensure every generated store runs the deletion barrier.

| Risk | Current check | Remaining uncertainty |
| --- | --- | --- |
| Layout and aliases | C++ layout assertions, aligned fixtures and UTF-16 slice comparisons. | Matching offsets cannot establish pointer lifetime or exclusive access across the ABI. |
| Reclamation | An independent heap model checks zeroing, accounting and finalization over two simulated mutators. | A serial model cannot enumerate native thread schedules or every allocator failure. |
| Mark termination | An eight-vertex model compares marks with reachability under deletions and weak promotion. | Short input enumeration covers a bounded encoding. It cannot prove a memory-ordering protocol. |
| Worker transfer | A Kotlin model checks overlapping moves, payload and weak identity across worker changes. | A matching checksum can miss unobserved timing, resource or lifetime differences. |

### Checks run on the verification revision

Both checked and optimized arm64 host builds passed 188 tests. A separate optimized test enumerated 16,777,216 three-byte GC traces. The heap, GC and string monitors each completed 10,000 host libFuzzer executions under AddressSanitizer. Both CMS runtimes produced the same worker-test digest across 256 seeds.

A useful review unit is each unsafe boundary. Record the owner, the interval for which storage is valid, the permitted aliases, the publication order and the exits that release it. A safe wrapper is valuable only if its callers cannot violate those preconditions.

*These results support specific invariants. They give no estimate of the reduction in memory errors relative to C++. The host sanitizer configuration does not imply support for sanitized Kotlin applications.*

**Sources**   [Test and replay guide](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/tests/rust/VERIFICATION.md)  ·  [Producer guard](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/concurrent.rs)  ·  [Heap model](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap/properties.rs)  ·  [Marking model](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/gc/properties.rs)  ·  [Strings](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/strings/properties.rs)  ·  [Kotlin worker test](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/tests/rust/RuntimeProperties.kt)

## 11. Which operations became cheaper?

The allocation benchmark repeatedly replaces one entry in a 4,096-slot ring and reads the object after a full turn. It measures initialization, storage, consumption and automatic GC together. Optimized arm64 executables consumed the same workload library on an Apple M4 Max. These tests deliberately amplify runtime costs.

**Table 1   /   Ring updates per second, in millions**

| Workload | C++ | Rust | Rate change | CPU time | GC count |
| --- | --- | --- | --- | --- | --- |
| 32 B buffer | 110.33 | 117.96 | +7.3% | −11.7% | +1.0% |
| 512 B buffer | 34.22 | 56.81 | +65.9% | −24.9% | +8.9% |
| 1 KiB buffer | 17.78 | 38.44 | +115.6% | −47.4% | +14.1% |
| Linked cells | 226.17 | 353.33 | +55.6% | −31.9% | +0.0% |
| Mixed records | 26.59 | 33.99 | +27.2% | −13.9% | +25.8% |

*Each row uses 24 matched input seeds. Each rate is the median for that runtime. Changes are medians of within-pair differences divided by the C++ value. Process CPU includes all threads, startup and shutdown.*

### Frequency and cost can move in opposite directions

For 1 KiB buffers, the Rust runtime completed more collections while using 47.4% less process CPU. The observed change is compatible with several mechanisms, including cheaper allocation, less work during sweep and different scheduling. These runs cannot assign the gain to one mechanism. They also show why GC count alone is a poor proxy for cost.

A separate 36-pair test allocated 512 MiB of 512-byte buffers while retaining 16 MiB. Throughput rose 41.6%, yet the median 256 KiB batch took 12.35 µs with Rust versus 6.79 µs with C++. The p99 fell from 945.92 to 33.60 µs. A shift in the expensive tail can outweigh a slower typical batch.

### An algorithmic example from string processing

Kotlin’s polynomial hash consumes UTF-16 code units with wrapping 32-bit arithmetic. For a suffix of length k, the combined hash is the prefix hash times 31 raised to k, plus the suffix hash. That identity lets ARM64 vector code process short tails using overlapping reads and zero weights for duplicated lanes. Latin-1 padding contributes nothing.

The catalog workload decodes UTF-8, removes duplicate IDs and checks saved paths. Median active time fell from 56.04 to 18.40 ms. That loop exercises strings and allocation together. A hash-only conclusion would require a controlled comparison of the two hash paths.

*The revised size classes help particular payload sizes. A workload dominated by fixed scalars, native framework calls or external I/O may see little change. Allocation rate is a workload characteristic to measure before applying these results.*

**Sources**   [Workload and host results](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/kotlin-native/runtime/tests/rust/bench/ALLOCATION_RESULTS.md)  ·  [Raw allocation data](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/kotlin-native/runtime/tests/rust/bench/allocation.zip)  ·  [Hash implementation](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/strings/polyhash.rs)  ·  [String operations](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/strings.rs)  ·  [UTF-16 reference checks](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/strings/properties.rs)

## 12. How much time did the app recover?

A Compose 1.13.0 LazyColumn displayed a scripted feed of 3,072 travel guides on one iPhone 15 Pro running iOS 27.2.1. After 60 warmup callbacks, the app spent 240 updates each browsing, searching and merging worker-decoded pages. The indexing variant added two workers that copied about 225 MiB of synthetic thumbnail bytes and retained about 15 MiB per run.

**Figure 4   /   Reduction in cumulative time stopped for each matched pair**

Feed at 60 Hz • individual paired reductions (%)  82.7, 88.0, 88.9, 90.0, 91.0, 91.3, 92.2, 92.6

Feed at 120 Hz • individual paired reductions (%)  72.9, 80.5, 82.0, 83.6, 84.3, 85.8, 86.1, 88.7, 88.8, 89.0, 90.2, 90.4, 90.4, 91.1, 91.4, 91.9

Indexing at 120 Hz • individual paired reductions (%)  32.1, 54.7, 64.1, 79.2, 79.5, 81.3, 85.6, 86.3, 86.7, 86.9, 89.6, 89.9, 90.6, 90.9, 90.9, 91.1

Each point represents 720 updates per runtime. Horizontal position gives the reduction. Vertical offsets separate nearby points. The weakest indexing pair saved 32.1%.

| Scenario | C++, ms | Rust, ms | Saved, ms | 95% interval¹ |
| --- | --- | --- | --- | --- |
| Feed at 60 Hz | 2.139 | 0.212 | 1.949 | 88.0 to 92.2% |
| Feed at 120 Hz | 1.979 | 0.220 | 1.785 | 84.3 to 90.4% |
| Indexing at 120 Hz | 2.307 | 0.313 | 1.960 | 79.5 to 89.9% |

*¹ Interval for the median paired percentage reduction. The saved milliseconds are also paired medians. Cycle start times determine inclusion. Both fully suspended intervals count toward each total.*

### The tail depends on which clock we use

Indexing produced 272 C++ and 306 Rust collections. Pooled p95 stopped time per collection fell from 306.5 to 40.7 µs. P99 rose from 487.5 to 513.1 µs. Omitting one launch pair at a time moved the p99 difference between −261 and +210 µs. This tail estimate is sensitive to a few observations.

Including the wait for suspension reduced the indexing advantage from 86.5% to 73.0%. The median paired change in p99 callback gap was −0.15 ms, with a 95% interval from −0.77 to +0.62 ms. Peak sampled footprint fell by 4.2 MiB. Process CPU was inconclusive. The display link records callbacks. It cannot confirm presentation on the display.

*At 120 Hz a nominal period is 8.33 ms. The roughly 2 ms saved here accumulated over about six seconds of activity. A sum across the entire run cannot be assigned to any individual frame budget.*

**Sources**   [Compose application](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/tests/rust/ios/ComposeFeed.kt)  ·  [Device protocol](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/tests/rust/ios/README.md)  ·  [Launch traces and paired analysis](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress-Evidence.zip)  ·  [Device results and interval definitions](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress.pdf)

## 13. When shorter pauses accompany slower work

The three original automatic Mac workloads ran with 200 new input seeds each. Cumulative stopped time fell in 599 of 600 pairs. The median reductions were 96.5% for catalog sync, 90.9% for tile handoff and 90.8% for buffers. In the exception, a 495 µs first pause brought the Rust total to 510.5 µs versus 337.3 µs for C++. The original 108 pairs are excluded.

### A more demanding live set

Each page refresh decoded and deduplicated 160 IDs, built 128 cards, scanned cached titles and ranked hits. Ten caches were partitioned among two or five threads. Threads synchronized after 80 pages. Larger caches increased both live memory and query work. Each timer measured a refresh and excluded waiting at the group barrier.

**Table 2   /   Median paired changes relative to C++**

| Threads and payload | Pairs | Time stopped | Wall time | Page p99 | p99, no poll |
| --- | --- | --- | --- | --- | --- |
| 2 threads, 12.5 MiB | 120 | −92.2% | −6.9% | −52.0% | −52.4% |
| 5 threads, 12.5 MiB | 120 | −90.3% | −20.3% | −47.6% | −49.2% |
| 5 threads, 50 MiB | 120 | −91.9% | −2.5% | +51.0% | +52.0% |
| 5 threads, 200 MiB | 60 | −96.3% | −8.3% | +19.0% | +19.6% |

*The first three rows used 9,600 pages per launch. The 200 MiB follow-up used 19,200. The last column repeats every fifth seed without in-loop GC polling. Retained payload excludes object headers and indexing structures.*

### The 50 MiB regression survived the control

The median launch p99 moved from 307 to 466 µs, with Rust slower in every measured pair. Of 1,152,000 pages per runtime, 720 C++ pages and 5,176 Rust pages took at least 1 ms. The shift persisted in 23 of 24 control pairs. At 200 MiB, total wall time was 8.3% lower while p99 rose 19.0% and median maximum resident size grew from 552 to 578 MiB.

A shorter cumulative pause total cannot tell us whether a particular page overlapped a suspension, waited for memory, refilled a page or lost CPU time to another thread. The capture kept sorted latency summaries without per-page timestamps. Assigning a cause requires a different trace.

### Why the 12.5 MiB result needs context

The five-thread case started from a high C++ p99 of 1,741 µs and fell to 919 µs with Rust. Both values exceed the corresponding 50 MiB timings. The reversal in the relative change therefore does not imply a simple monotonic relationship between cache size and latency. Each workload needs its own paired baseline.

**Sources**   [Matched captures, models and sensitivity controls](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress-Evidence.zip)  ·  [Stress results](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress.pdf)  ·  [Allocation pressure](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/pacer/assists.rs)  ·  [Refill path](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/heap.rs)

## 14. Conditions for widening the rollout

The branch demonstrates that a substantial part of Kotlin/Native can be replaced while preserving the Kotlin library boundary. Keeping C++ as the default gives adopters a reversible choice at build time. The evidence supports a larger opt-in evaluation on Apple arm64. The current measurements are insufficient for a general default change.

### The remaining work is concentrated at the boundaries

| Boundary | Current division of responsibility | Evidence needed before wider use |
| --- | --- | --- |
| Process and threads | Rust sequences startup, roots and state. Shared C++ constructs globals and thread views, exposes compiler TLS and starts workers. | Exercise concurrent attach, explicit shutdown and late thread-local destructors with suspended workers. |
| Platform ABI | Rust owns hot interop paths. C++ and Objective-C++ retain class lookup, stack tracing, Swift glue and parts of exception handling. | Cover mixed-language frameworks, nested callbacks, retained exceptions and main-thread disposal across supported toolchains. |
| Toolchain | The compiler selects compatible modules and caches. A compatible LLVM is required to build the distribution. | Validate cached and uncached links, static and dynamic artifacts and the supported target matrix on toolchain changes. |
| Performance | The new allocator, collector and policy ship together. Memory retention and tail latency can move against throughput. | Repeat cold, sustained and memory-constrained workloads across devices. Define acceptance limits from application budgets. |

### How to attribute a slow page

In a diagnostic build, sample a fixed fraction of updates by seed. Record thread, begin and end time, page class, refill duration, bytes cleared and time waiting for the pacer. Put these records and GC phase boundaries on one monotonic clock. Use preallocated per-thread buffers and measure the overhead against a disabled build.

Hold the query scan length constant while varying retention. Then hold retention constant while varying query work. Compare paired latency distributions with default and fixed heap policies. A concentration of excess time on refills would direct work to the allocator. Excess time on parked threads would direct it to pacing. Report unattributed stalls separately.

A useful control would port one improvement, such as the array size classes, back to C++ under the same scheduler. If it captures most of the benefit, the case for maintaining two implementations rests more heavily on safer interfaces and the long-term cost of modifying them.

*A change of default should also require evidence from representative applications on additional devices, a maintained ABI test matrix and an explicit fallback procedure. A successful build for a mapped target is only an initial check.*

**Sources**   [Thread views](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/main/cpp/mm/ThreadRegistry.cpp)  ·  [Global storage](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/main/cpp/mm/GlobalData.cpp)  ·  [Native monitors](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/cpp/Monitor.cpp)  ·  [Swift integration](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/main/cpp/swiftExportRuntime/SwiftExport.mm)  ·  [Build options](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/backend.native/compiler/ir/backend.native/src/org/jetbrains/kotlin/backend/konan/NativeSecondStageCompilationConfig.kt)

## 15. Reproducing the comparison

This paper uses two commits on sellmair/native-runtime/rust. The hashes below identify the source snapshots. Links at the bottom of each page point to the corresponding GitHub files. The performance data predate the addition of the property and fuzzing tests.

| Revision | Role | Contents |
| --- | --- | --- |
| dd4f47ced1d | Measured build | Both runtime variants, allocation study, physical-device traces and stress analysis. |
| c3a0a1205ef | Verification revision | Test-only fixtures, seeded monitors, worker checks and the guide to replaying them. |

### Replay the reported measurements

From the repository root at dd4f47ced1d, extract the stress archive into an empty directory. Use Python 3.12 with assertions enabled. Verification checks the file hashes and regenerates the summary, tail, launch and sensitivity tables directly from the captured traces.

```
git rev-parse --verify 'dd4f47ced1d^{commit}'
study=$(mktemp -d)
unzip -q output/pdf/Kotlin-Native-GC-Stress-Evidence.zip -d "$study"
(cd "$study" && python3 -B verify.py)
```

For the host allocation results use kotlin-native/runtime/tests/rust/bench/allocation.zip and the instructions in ALLOCATION_RESULTS.md. Compare only the default C++ and measured Rust variants. Use a separate clean checkout at c3a0a1205ef to run the test commands in tests/rust/VERIFICATION.md under kotlin-native/runtime.

### Design and uncertainty

GC validation used 600 replication pairs, 420 concurrent cache pairs and 40 device pairs. The 79,610 recorded collections had consecutive IDs within runs. A further 84 pairs repeated the cache tests without in-loop probes. The Mac counted completed collections between snapshots. Device runs assigned collections by start time. A host storage interruption led to repeating two incomplete pairs in full. All complete scheduled pairs were retained.

Each pair used the same input in fresh processes. Launch order was balanced and results were checked for equal work. Changes are medians of paired ratios or differences. The phone intervals in section 12 use the 2.5th and 97.5th percentiles of the paired-median bootstrap distribution. Events within a process are dependent. Shared devices, repeated seeds and testing many outcomes limit generalization.

*The test systems were an Apple M4 Max with 64 GiB running macOS 26.6.2 and an iPhone 15 Pro running iOS 27.2.1. The iOS build used Xcode 27.2. No low-power or elevated thermal state was observed in the device sample. The Mac also drove part of the phone campaign.*

**Sources**   [Build instructions](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/src/rust/README.md)  ·  [Verification guide](https://github.com/JetBrains/kotlin/blob/c3a0a1205eff987c8bc0615f6a306179503c9c42/kotlin-native/runtime/tests/rust/VERIFICATION.md)  ·  [Allocation results](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/kotlin-native/runtime/tests/rust/bench/ALLOCATION_RESULTS.md)  ·  [Host archive](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/kotlin-native/runtime/tests/rust/bench/allocation.zip)  ·  [GC study](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress.pdf)  ·  [Stress archive](https://github.com/JetBrains/kotlin/blob/dd4f47ced1da6fe245f2905c0f4acd73bf1dfee6/output/pdf/Kotlin-Native-GC-Stress-Evidence.zip)
