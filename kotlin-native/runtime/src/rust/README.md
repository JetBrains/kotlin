# Experimental Kotlin/Native runtime in Rust

The compiler selects one runtime at link time. C++ remains the default. Both implementations
use the same 64-bit object and calling conventions, so they can consume the same Kotlin
libraries. A process should use a single runtime.

## Build and switch

Build from the repository root with the usual Kotlin/Native prerequisites and a Rust
compiler whose LLVM bitcode is compatible with the Kotlin/Native toolchain. The tested
pair is rustc 1.93.1 and LLVM 21. Check `rustc -Vv` for the LLVM version.

```sh
./gradlew -Pkotlin.native.enabled=true -Pkotlin.native.rustRuntimeTargets=host \
    :kotlin-native:distCompiler :kotlin-native:distRuntime

kotlin-native/dist/bin/konanc hello.kt -opt -o hello-cpp
kotlin-native/dist/bin/konanc hello.kt -opt -Xbinary=rustRuntime=true -o hello-rust
```

Use `-Pkotlin.native.rustc=/absolute/path/to/rustc` if the Gradle process needs a
specific toolchain. Without `kotlin.native.rustRuntimeTargets`, a normal build
does not invoke rustc. An application using a distribution that contains the
Rust modules does not need a local Rust toolchain. Omit the binary option or
use `-Xbinary=rustRuntime=false` to switch back.

The build property accepts a comma-separated list such as `macos_arm64,ios_arm64`.
Install the Rust target libraries for each selected target and build the corresponding
Kotlin/Native target runtime. The build script maps macOS arm64 and x64, iOS arm64
and arm64 simulator, and Linux and Android arm64 and x64. These mappings are
experimental. End-to-end tests cover macOS arm64 and a physical arm64 iPhone.
See the [Compose benchmark](../../tests/rust/ios/README.md) to reproduce the
[original iPhone measurements](../../tests/rust/ios/RESULTS.md) and the
[three-way power and performance study](../../tests/rust/ios/ENERGY.md).

The compiler separates automatic caches by runtime. When supplying caches explicitly,
build a separate set for each runtime. Rebuild the relevant caches after modifying
runtime bitcode. The Rust runtime requires its own paged allocator with mmap
disabled. Leave the allocator settings at their defaults. Sanitizers and
auxiliary GC threads are unsupported.

## Concurrent collection

Both runtimes default to concurrent mark-and-sweep (`-Xbinary=gc=cms`).
The Rust collector has one marker and two pauses per epoch. Kotlin threads can
allocate and mutate the graph during marking and sweeping.

1. The first pause snapshots stacks and thread-local roots. The collector
   enables [snapshot-at-the-beginning barriers](gc/concurrent.rs) before
   resuming the threads. A reference update publishes an unvisited referent
   before overwriting it. Bulk updates batch up to 128 slots per publication.
   The marker publishes completion of a reference array scan in its old
   work-list link. Writers that observe completion can skip the bulk barrier.
   A queued array still needs the barrier. New allocations have no edges
   in the snapshot and stay live until at least the next collection.
2. The marker scans stable roots first, then ordinary globals. Runnable threads
   publish a final external release through the deletion barrier. Native threads,
   including unattached ones, synchronize only the last decrement with the
   stable root scan. The collector admits these releases again before scanning
   the published global blocks. Other decrements need no thread state lookup.
   The marker then traverses the graph and drains work published by mutators.
   A weak read can promote its referent while marking is open. An atomic phase
   and producer count prevent the marker from declaring completion while a
   mutator is publishing work. After marking closes, a weak read only returns a
   marked object. Weak processing is concurrent by default.
3. During the second pause the collector disables barriers, resets thread caches
   and detaches the pages to sweep. If concurrent termination exhausts
   `concurrentMarkMaxIterations`, the pause starts earlier to finish marking
   and process weak references. `-Xbinary=concurrentWeakSweep=false` also
   moves weak processing to this pause.
4. The collector resumes the mutators and sweeps the detached pages. Live slots
   stay in place. The allocator can hand out free runs as each page finishes
   sweeping, and keeps pages allocated during the sweep for the next epoch.
   [Object sweeping](heap/sweep.rs) builds separate regular and main-thread
   finalizer lists. An object needed by a pending finalizer retains its body.
   The collector sweeps extra metadata last, after all ordinary objects.
   This ordering lets the collector compute the lowest detached metadata
   page address before sweeping. An unmarked object's header below that
   bound cannot refer to metadata. All other candidates still get the
   full check. This shortcut depends on the address layout for speed only.

Use `-Xbinary=gc=stwms` for the alternative stop-the-world collector. It keeps
mutators suspended for the entire collection and skips the concurrent barriers.

### Keeping the first pause short

[Cycle scheduling](gc/cycle.rs) coalesces requests in one atomic word. The
collector resets the adaptive timer before requesting suspension. Only after
all threads have stopped does it commit the epoch with a compare-and-exchange.
Requests ordered after this boundary schedule another collection. Waiting for
collection and waiting for finalizers use separate completion counters.

[Suspension](safepoint/suspension.rs) uses bounded spinning before parking.
The collector waits once for each thread to become native. On reentry a
mutator advertises runnable state and checks for a new request before it
accesses Kotlin roots. Sleepers register and recheck the request so the
collector can skip notification if no thread has parked. The spin budget
trades some CPU time for lower wakeup latency on short pauses. Separate
cache lines keep the activation count and the suspension flag independent.

[Thread registration](gc/roots/threads.rs) uses one pinned allocation. The
opaque `MemoryState` points at the C++ `ThreadData` shell at the start of
the block. Its size is a link-time constant. The Rust attachment follows
it and contains the two publication queues, thread ID and dense table index
in its first 64 bytes, then the mutator cache, TLS storage and shadow stack
top. Rust supplies storage for the C++ views, which use placement construction
and share the same root locations. Standalone C++ test threads have separate
attachments and never occupy the compiler TLS slot.

Rust waits for global publication, constructs the shell and registers the
thread in native state before installing the current-thread binding.
A 16-byte collector descriptor holds just the node and state addresses.
The scanner derives the attachment from the node and reloads the live
frame and TLS span at each pause. Detachment moves at most one descriptor
and repairs the moved thread's index without touching its private cache.
The registry lock covers page handoff and publication of pending roots.
Rust releases remaining TLS storage and destroys the shell outside the
lock before freeing the block. Detachment at thread exit needs no lookup
through compiler TLS.

The collector holds this same lock from the first suspension handshake
through root capture. In the usual concurrent path it also keeps the table
pinned from the second handshake through cache reset. Threads that have
acquired no pages since the previous reset skip clearing their page arrays.
The table grows only on registration.

[Root capture](gc/roots.rs) borrows frames and TLS only under the registry
lock. It copies at most 512 heap references onto the collector's stack and
claims them after resumption. It scans stack and permanent objects immediately.
Excess heap references go directly on the intrusive work list while the
collector still has exclusive access. This bounds scratch space without
allocating during suspension or dropping roots. Thread root statistics are
reported in aggregate after resumption.

[Global registration](gc/roots/globals.rs) fills private blocks of up to
64 slot addresses. Publication splices a whole chain onto the global list
with a release compare-and-exchange. The marker and memory dumper acquire a
head pointer and traverse immutable blocks. Slot contents can still change
while marking, so the marker loads them atomically. No published block is
freed before exclusive teardown.

### Thread lifetime and platform services

[Runtime startup](runtime.rs) installs one POSIX key with a destructor.
Winning the runtime initialization election permits the first thread to
start logging and crash handling. The [global initialization gate](runtime/globals.rs)
then publishes the heap, global blocks and external reference chain once
C++ finishes constructing the process-wide storage. Collectors and other
threads can arrive before construction starts. They share a condition
variable initialized only if needed. After publication one acquire load
suffices. Only the constructing thread can use the partially initialized
C++ singleton.

Each Kotlin runtime keeps its node and suspension state in the POSIX key
so teardown can proceed after compiler TLS disappears. The destructor
temporarily reinstalls a tagged pointer for reentry. Explicit shutdown
clears the key and cancels that callback. Shared code and Rust use one
compiler TLS slot for ordinary access. The inlined address adapter in
[cpp/Memory.cpp](cpp/Memory.cpp) lets the platform lower this access
without a POSIX key lookup for every frame or allocation.

[Shadow stack operations](memory.rs) save and restore the frame link in
the pinned attachment. Entry fills the previous link, parameter count and
slot count before publishing the frame. Checked builds verify runnable
state and the expected top on exit. The compiler ABI, unwind guards,
native stack iterators and collector share the same chain.

[Thread-local storage](tls.rs) assigns offsets during the compiler's first
initializer pass. One module needs no index allocation. A second distinct
key promotes both records into an open-addressed index. Commit allocates
one zeroed span of roots and caches the first module's base and bound.
A hit checks the key and unsigned index. Only a miss calls the hash probe.
Clear invalidates the cache and releases both allocations while runnable.
Direct registry clients that skip clear release them after removal.

[Platform services](platform.rs) provide thread IDs, POSIX key management,
logging output and clocks. Kotlin time marks, GC statistics and scheduler
deadlines share a monotonic time base. Darwin uses `CLOCK_MONOTONIC_RAW`
to match libc++ across sleep. Wall time uses `CLOCK_REALTIME`.

[Logging](logging.rs) checks the compiler's tag levels before evaluating
arguments or reading clocks. Enabled messages use a bounded stack buffer.
GC and scheduler messages format integer fields directly. For printf-style
calls C++ owns `va_start` and `va_end`. Rust borrows the list for one
synchronous libc conversion into the remaining buffer and tracks truncation
and the terminating NUL. Darwin arm64 and SysV x86-64 pass a pointer. On
Linux and Android arm64 a typed C++ shim passes the by-value list to libc.
Disabling logging globally skips argument evaluation in both languages.
When logging is enabled, C++ callers retain the legacy per-tag argument
evaluation rules.

### Heap access and collection statistics

[The collector lock](gc/lock.rs) excludes memory dumps from every phase of
collection through finalizer submission. A dump that cannot claim the lock
and suspension immediately enters native state before waiting. Once it
owns both, it restores runnable state and waits for every other thread.
A failed write still releases the suspension and lock.

[GC statistics](gc/stats.rs) track the active epoch and the last completed
epoch in atomic fields. Writers reserve an odd generation for updates to
multiple fields and publish an even generation afterward. Readers copy and
validate the generation before calling the Kotlin builder. The collector
knows which pause is active and publishes each timestamp directly with a
release store. Readers acquire timestamps in reverse order so that a later
event implies all its predecessors.
Stage timers run only when GC debug logging is enabled.

The collector publishes the finished record before waking collection
waiters. Finalizer completion can add a cleanup timestamp to the record.
A late completion for an evicted epoch cannot update a newer collection.

### Scheduling and finalization

The [adaptive scheduler](pacer/adaptive.rs) checks one atomic threshold
on the common allocation path. The slow path coalesces automatic requests
and raises the trigger to the heap target after a soft-limit request.
Generation checks reject reports overtaken by a heap target update.
An explicit request can reserve the next epoch while sweeping is in progress.

With the default autotuned adaptive CMS policy, the soft trigger stays at
90% of the target. If the remaining 10% gives the collector less than
2 MiB of headroom, the scheduler fills that gap by delaying the wait
threshold by at most one quarter of the target. For a 10 MiB target,
collection starts at 9 MiB and waits begin at 11 MiB. Targets of 20 MiB
or more need no extra space.
This threshold applies to the reported allocation counter. The heap resets
that counter before sweep and adds survivors back afterwards. Actual peak
memory and the next live-set estimate can therefore grow during a burst.

When a default adaptive CMS epoch observes allocation pressure, the next
target can use some of the capacity already reserved after sweeping. Let
`T` be twice the aligned live bytes and `R` the observed reservation. The
target becomes `max(5 MiB, T, min(R, burst_limit(T)))`. Here `burst_limit`
uses the same headroom calculation as the wait threshold. For example, with
3 MiB live and 7 MiB reserved, the next target is 7 MiB instead of 6 MiB.
The scheduler recomputes this floor from the live set each time. It can
increase the nominal target by at most 25%, and never when T is at least
20 MiB. The usual trigger and wait rules apply to the resulting target.

This can change `GC.targetHeapBytes`, collection frequency and peak memory.
The reservation includes pages the next size class may be unable to use.
A collection without pressure or a sweep that observes the background state
uses the ordinary target. Background detection depends on app state tracking.
Explicit assist overrides or nondefault heap constraints bypass the floor.

The opt-in Rust runtime changes the meaning of the default
`GC.pauseOnTargetHeapOverflow`. Its getter still returns true when waits
are enabled. Assigning true explicitly enforces the nominal target immediately,
even if the getter already returned true. Assigning false disables the waits.
Fixed or capped heaps, nondefault trigger, utilization or minimum settings,
and other policies keep their original behavior.
See the [iPhone investigation](../../tests/rust/ios/PROFILING.md)
for the distinction between these waits and collector pauses.

Under hard pressure, [mutator assists](pacer/assists.rs) park participating
threads in native state. The collector waits only for enrolled threads to
acknowledge completion. A waiter for a later epoch re-enrolls before unlocking.

The adaptive scheduler reads the shared configuration and app state directly.
The [Kotlin tuning API](pacer/config.rs) uses the same atomic fields in every
scheduler mode. Only the process-wide collector registers their address.
It issues tickets to the collector for allocation pressure, timer expiration,
`GC.schedule()` and `GC.collect()`. A synchronous request enters native state
while waiting for regular finalization, then polls on reentry. An inactive
safepoint checks one atomic word. Active polls run assists and suspension in
Rust unless instrumentation or a custom action needs the shared handler.

The collector's idle wait doubles as the adaptive timer. The single global
scheduler installs its timer before the collector starts polling and lives
for the lifetime of the runtime. A long collection skips elapsed ticks.
Background apps defer timer requests, with a 1 ms retry for a zero interval.

The compiler selects the Rust policy with the same `gcSchedulerType`
option as the default runtime. Manual scheduling accepts explicit requests
without starting a timer or activating assists. [Aggressive scheduling](pacer/aggressive.rs)
also skips the timer. It combines allocation pressure with requests on the
first visit to a call stack at an allocation or safepoint. The tracker captures
up to 16 return addresses before locking and compares complete traces on
hash matches. It reuses its table when clearing 100,000 distinct sites.
The C++ [scheduler adapter](../gcScheduler/rust/cpp/GCSchedulerImpl.cpp)
selects the policy and serves shared callers. Allocation, polling and
collection call the Rust policy directly.

[Thread and wait primitives](sync.rs) use pthreads, with relative timed
waits on Apple platforms and monotonic deadlines on Linux and Android.

[Finalization](heap/finalizers.rs) transfers intrusive lists with head, tail
and count from the sweeper to a worker in constant time. The worker drains
older batches first. An empty epoch completes on the collector if no regular
work is queued or in flight. Otherwise completion waits for the earlier
batch, including its completion callback. Main-thread disposal uses the
regular worker until the main run loop is available. After that, main work
has its own budget, batch size and cooldown. A synchronous GC on the main
thread never waits for its own run loop. A cleaner or Objective-C destructor
running on the regular finalizer worker can call `GC.collect()`. That worker
waits for sweep completion only, since it must finish the current batch before
it can complete the new epoch. Other callers still wait for regular finalization.
The worker's POSIX binding records its role before Kotlin initialization.

On Apple platforms [run-loop callbacks](heap/finalizers/apple.rs) use Core
Foundation directly. The first main source callback announces availability.
A reusable timer enforces the cooldown between tasks. Nested callbacks enter
native state before taking locks. Each batch runs in an autorelease pool
that drains in native state. A worker whose loop is stopped by a destructor
continues servicing requests until the scheduler commits to shutdown.

### Object lifetimes and external handles

[Object allocation](heap/objects.rs) takes a zeroed slot from the mutator,
reserving one word before the object for the collector. The common path
writes the type pointer and optional array count, runs the allocation
barrier, then publishes the return root after a release fence. Finalizable
objects get separate metadata before publication. Shared C++ callers see
layout-checked views of the same words.

Weak references and Objective-C associations can install metadata later.
A compare-and-exchange publishes the winning cell. Only a losing candidate
can immediately become sweepable. A new weak wrapper is rooted in the
caller's return slot before publication. There is no safepoint between
the constructor's return and replacing that root with the winner.
[Finalizer hooks](heap/hooks.rs) read only the raw external handle in a
cleaner or weak reference. A finalized object can outlive its referents.

[External handles](external/handles.rs) serve the stable pointer, Kotlin
external reference and exception holder APIs. A permanent object uses its
tagged address. A runnable thread reads its queue directly from compiler
TLS and initializes a 32-byte entry for each heap handle. Independent
registries need one additional owner pointer.
Native code passes opaque handles. The collector walks the links directly.
A new strong root initializes its private link with a store before publishing
at the list head. A re-retain still synchronizes with concurrent unlinking.
Kotlin's `@GCUnsafeCall` release runs in runnable state, so it can decrement
directly when marking is inactive. A new mark phase requires a safepoint.
Weak promotion runs the concurrent read barrier before updating the return
slot. An exception retained in a `std::exception_ptr` can outlive its thread.
The last release uses the live POSIX binding or the native scan ticket, even
in a late destructor after compiler TLS has disappeared.

### Exception unwinding

[Exceptions](exceptions.rs) use a single stable handle as the payload of
`__cxa_throw`. The platform unwinder owns the allocation and calls the Rust
destructor after the last catch or saved exception pointer releases it.
[unwind.ll](unwind.ll) supplies the strong Itanium RTTI used by generated
code and dynamic caches. A trivial C++ class would give this symbol hidden
visibility on Apple arm64. This layout assumes a 64-bit Itanium ABI with
absolute vtable pointers and a class without bases.

A typed landing pad returns an active catch to Rust. Its guard ends the
catch even if translating an initializer failure or reporting a worker
failure throws. LLVM can inline this landing pad into a caller with
cleanup code, including the guard that restores thread state after a
worker callback. Check the exception selector before beginning a catch.
A foreign exception must continue unwinding through that cleanup.
A second landing pad enforces non-throwing callbacks such as cleaner
execution. It enters the catch before calling `std::terminate` so the handler can
inspect the exception. Failure while printing a fatal exception aborts
without recursively invoking the handler.

Rust validates throws in checked builds and keeps a stack of foreign
terminate handlers. Attaching a thread checks the current process slot
and skips locking and allocation if Kotlin owns it.
When another handler has taken over, the exchange records its actual
predecessor. Dispatch releases the lock before invoking a handler so it
can delegate back to Kotlin. One reporting thread may reenter. A competing
termination waits up to five seconds in native state before forcing exit.
C++ still accesses the process terminate slot and rethrows the current
`std::exception_ptr`. Rust attaches foreign reporting threads before
reading the handle. Initializer guards restore the shadow stack on normal
return and unwind. The failed state is published while the catch still
roots the original throwable.

### Objective-C interop

[Apple interop](interop/apple.rs) handles nulls, associated objects,
converter caching, ownership of retained and autoreleased results, wrapper
allocation and the message send back to Kotlin. An Objective-C++ resolver
handles class and protocol lookup on a cache miss. Rust guards restore
the caller's thread state and poll for suspension on reentry, including
when a foreign call unwinds. Exclusive disposal keeps the association
visible through the callback. Competing detach operations transfer
ownership once.

## Design

Gradle compiles [lib.rs](lib.rs) and its modules as a single `no_std` LLVM bitcode
unit. The compiler links it with the Kotlin program, allowing specialization and
inlining of the allocation path. No Cargo dependencies or Rust panic runtime are
linked. Preserve `extern "C-unwind"` at boundaries that propagate Kotlin exceptions.
Gradle checks the optimized Rust IR for non-unwinding violations and catch
clauses before substituting the platform C++ personality for Rust cleanup
pads. Keep all typed catches in the LLVM module. Verify the linked bitcode
after changing compiler versions or adding destructors.

* [heap.rs](heap.rs) uses per-thread bump allocation in 16 KiB pages for
  slots up to 2 KiB. Slots through 128 bytes use exact eight-byte classes.
  The four rounded classes per doubling have four additional exact fits
  for 128, 256, 512 and 1,024 byte array payloads with 24 bytes of overhead.
  This costs 32 bytes per mutator and 64 bytes per heap for page pointers.
  Using all four new classes can leave four more partially filled pages
  per thread. See the [allocation benchmarks](../../tests/rust/bench/ALLOCATION.md).
  Sweeping visits contiguous occupied slots up to the next hole and
  coalesces adjacent free space. A mutator clears a recycled run on refill.
  String creation uses the same array allocation and publication path as
  generated code, inlining it once the length has been checked.
* Larger requests through 65,560 bytes use 21 separate classes. The
  thresholds allow for the eight-byte GC link and 16-byte array header
  so a power-of-two payload fits without rounding up to the next bin.
  Each slab fits at least four objects and rounds up to a 16 KiB multiple.
  Larger objects still use dedicated allocations. The pacer charges slot
  capacity. GC statistics report the actual aligned size of survivors.
* A fresh or partially occupied slab is cleared one allocation at a time,
  including the GC word. Concurrent sweep offers up to 16 MiB of empty
  slabs per epoch for reuse. Within the first 6 MiB, it clears previously
  full slabs before publication. This avoids touching an unused tail.
  A spare left untouched at the next sweep goes back to libc. The cap
  excludes partially occupied slabs. A surviving object pins its slab.
  The collector publishes each reusable page once per epoch. A departing
  thread can pass its unused space through a separate single-slot handoff
  without putting a page back on the collector's stack.
* [gc.rs](gc.rs) traces the graph iteratively. A link immediately before each
  heap object doubles as its mark.
  During marking the collector finishes leaves and follows single-reference
  chains directly. Objects with extra metadata still go through the work
  list because a weak wrapper can add an edge.
  [pacer.rs](pacer.rs) coalesces requests when several threads cross a threshold.
  Object addresses remain stable for native pointers, identity checks and interop.
* [external.rs](external.rs) owns the external reference registry. Each entry
  has independent links for storage and stable roots. Threads publish nonempty
  storage lists in one atomic splice. Weak processing walks a detached batch,
  clears dead referents and reclaims disposed entries only after unlinking.
* [memory.rs](memory.rs), [safepoint.rs](safepoint.rs), [runtime.rs](runtime.rs)
  and [tls.rs](tls.rs) implement reference updates, thread state transitions,
  safepoint polling, initialization and TLS indexing.
  Bulk reference copies check whether marking is active once per operation.
* [worker.rs](worker.rs) owns a mutex and condition variable in each worker,
  a ready ring and a stable min-heap of delayed jobs. The owner releases
  the lock before reentering Kotlin. A finite park preserves its deadline
  across notifications, and an earlier timer wakes a waiting owner.
  Graceful termination requests wait outside the ready ring until the last
  timer becomes ready. Otherwise multiple requests can prevent the loop from
  reaching the timer check. Immediate termination drains pending requests
  for cancellation. C++ retains thread startup and the worker registry.
* [Submission](worker/submission.rs) carries a retained handle in a
  stack request. The caller enters native state and C++ looks up the
  destination under the registry lock. Rust creates the future and
  enqueues the job before the lock can be released. A rejected request
  releases its handle after unlocking and returning to runnable state,
  then throws the Kotlin exception. No payload bytes move during this
  handoff. The inbox, dispatch and future provide successive owners.
* [Dispatch](worker/dispatch.rs) shares one loop body across dedicated
  workers, `processQueue` and `park(process = true)`. Jobs are 24-byte
  Rust values. The dedicated loop stays native across dequeue, result
  publication and waiting. It enters runnable state for the Kotlin
  launchpads and error reporting. A frame guard restores the caller's
  shadow stack if a generated job unwinds. On Apple each job drains its
  autorelease pool in native state before reporting an exception.
  A nested callback can terminate its own worker. The outer job still
  publishes its result before the loop exits. Teardown releases unrun
  jobs' external references and cancels their futures without dispatching
  more Kotlin code.
* [Worker futures](worker/futures.rs) use the existing Kotlin integer IDs
  in the job queue. Sixteen separately locked tables hold 16-byte entries
  and share one condition variable per table. A waiting consumer claims
  its ID before parking. Condition waiters look it up again on every
  wakeup because table growth and deletion can move entries.
  Only one consumer can take a retained result, even if a second consumer
  races the first during a wait. Failure and cancellation also remove the
  entry before throwing. ID allocation skips zero and live IDs on
  wraparound. The 32-bit API cannot distinguish a stale consumed handle
  from a later reuse of the same ID.
  Each table caches eight recent states with the complete ID in one atomic
  word. Polls that hit this cache need no lock. A ready result still needs
  a locked ownership check. An uncontended read can stay runnable when
  removal cannot free storage. All blocking paths run in native state and
  drop their locks before reentering Kotlin.
* On Apple a [direct handoff](worker/handoff.rs) lets an idle worker
  accept a job without relocking the queue. The worker must be consuming
  with no timeout and no pending timers. The first timer wakes it to
  reconsider the deadline. Delivering a job under the queue lock counts
  as dequeuing it, so a later immediate stop cannot overtake that job.
  One waiting consumer per future table can also take a result directly.
  The producer then retires the ID and transfers the outcome to the
  claimant. Other IDs sharing a busy handoff use the condition variable.
  Both paths use a lazily created semaphore. Each reservation consumes
  exactly one signal, even if delivery precedes the wait. The inbox
  releases its semaphore at destruction. The sixteen future tables keep
  theirs for the process lifetime. Other platforms use condition variables.
* [Group waits](worker/notifications.rs) use a wrapping version and waiter
  count in the same atomic word. Completion increments the version after
  publishing the result. It takes the group lock only when a waiter has
  registered. A waiter racing this increment either sees a stale version
  and retries the scan or receives a broadcast.
* [monitor.rs](monitor.rs) uses an atomic state word so that uncontended
  locks avoid switching to native state.
* [String hashing](strings/polyhash.rs) evaluates the Kotlin polynomial on
  zero-extended code units, with wrapping 32-bit arithmetic. It uses NEON on
  little-endian ARM64 and selects SSE4.1 or AVX2 on capable x64 hosts. Other
  targets use a scalar loop. Only the logical length participates, including
  for odd-length Latin-1 strings. The cached hash and zero flag are unchanged.
  On little-endian ARM64 the last 4 to 15 units use overlapping groups
  from the two ends of the remaining slice. Sliding the polynomial weights
  over a zero-padded table gives repeated lanes zero weight. The prefix
  contributes its hash times 31 raised to the suffix length.
* The ARM64 NEON forward character search checks 16 UTF-16 units at a
  time and locates the first match using a four-bit mask per unit.
  For copies and same-encoding equality checks between 8 and 32 bytes,
  four unaligned words cover the payload. Overlapping stores copy the same
  bytes into a fresh substring. No access extends into Latin-1 padding.
* For patterns of 2–8 code units, [substring search](strings.rs) compares
  both endpoints together on little-endian ARM64 with NEON. Each iteration
  checks 16 Latin-1 or eight UTF-16 candidate positions, followed by a scalar
  tail. Both loads stay inside the string. Two-unit hits are complete matches.
  Longer candidates require checking the interior in ascending position
  order. Limiting verification to six interior units bounds the cost of
  repeated false matches. Longer patterns and other targets use the general
  search.
* The other Rust modules implement arrays, encodings, integer formatting,
  boxing, math, Unicode regex lookups, type checks, interface dispatch and
  native memory operations.

This is a partial port. The C++ adapters in [cpp](cpp), [alloc/rust](../alloc/rust)
and [gc/rust](../gc/rust) connect Rust to the shared runtime. Shared modules
still supply the compiler TLS slot and the pinned views described above.
The collector borrows the heap and root registries once at startup and runs
marking, weak processing, sweeping and queue submission directly in Rust.
Other shared services include crash handling, global object construction,
instrumented safepoints, the dump writer, GC statistics compatibility handles,
worker registration and thread startup, stack traces, Objective-C class
adapters and Swift integration.
Keep the ABI assertions in [cpp/Memory.cpp](cpp/Memory.cpp) in sync with the Rust
layouts and compiler-generated metadata.

## Test and measure

The [verification guide](../../tests/rust/VERIFICATION.md) describes the
seeded properties, bounded enumeration, AddressSanitizer fuzz targets and
worker tests. The Rust host tests include a short deterministic run. The
longer fuzzing campaigns are opt-in and need a host libFuzzer installation.

The [fast host benchmarks](../../tests/rust/bench/README.md) exercise feed
search, substring scans and allocation bursts. Keep a previous executable
to compare two Rust builds against C++ on the same inputs.
The [type-ahead results](../../tests/rust/bench/RESULTS.md) cover the
adaptive scheduler and two-unit search changes, including the remaining
memory spikes under sustained 8 KiB allocations on macOS.
[LargeTransferSmoke.kt](../../tests/rust/LargeTransferSmoke.kt) checks
rejected jobs, retained results after worker exit, reclamation and zeroed
byte and reference arrays across size classes. The [transfer results](../../tests/rust/bench/TRANSFERS.md)
compare continuous streams and bursts with idle gaps, including local
allocation controls, sustained 8 KiB allocations and mixed tile sizes.

With the host modules enabled, `:kotlin-native:runtime:hostRuntimeTests` also runs the
Rust tests. For a focused run on Apple silicon, use the following commands after
building the distribution.

```sh
./gradlew -Pkotlin.native.enabled=true -Pkotlin.native.rustRuntimeTargets=host \
    :kotlin-native:runtime:rustRuntimeUnitTests \
    :kotlin-native:runtime:macos_arm64RustRuntimeTest \
    :kotlin-native:runtime:macos_arm64RustCmsGcTest \
    :kotlin-native:runtime:macos_arm64RustGcTest \
    :kotlin-native:runtime:macos_arm64RustAdaptiveGcSchedulerTest \\
    :kotlin-native:runtime:macos_arm64RustAggressiveGcSchedulerTest

bash kotlin-native/runtime/tests/rust/check.sh
bash kotlin-native/runtime/tests/rust/check.sh --benchmark-cms
bash kotlin-native/runtime/tests/rust/check.sh --benchmark
bash kotlin-native/runtime/tests/rust/check-dump.sh
bash kotlin-native/runtime/tests/rust/check-finalizers.sh
```

The [comparison script](../../tests/rust/check.sh) compiles both variants with
`-opt`. It checks incompatible options, delayed jobs, worker roots, weak and stable references,
cycles, atomics, exception propagation and library operations. The default run
also forces the retry limit and synchronous weak processing in separate Rust
binaries and checks the manual and aggressive policies with assertions,
thread state checks and scheduler startup logs. Set `KONANC` to choose a different compiler.

The [unwind test](../../tests/rust/check-unwind.sh) links the typed
catch helper to a C++ caller with a destructor. It verifies normal return,
a Kotlin catch and a foreign exception both before and after LLVM inlining.
Set `LLVM_BIN` to the host LLVM 21 toolchain's bin directory and run
`bash kotlin-native/runtime/tests/rust/check-unwind.sh` from the root.

The [dispatch test](../../tests/rust/WorkerDispatch.kt) covers nested
jobs, manual parking and polling, timer promotion, error reporting,
shutdown from a callback and GC of a cancelled capture. Twenty producers
also share one worker across 20,480 requests, 320 timers and 24 forced
collections. The test runs in both optimized runtimes and checked Rust.
The [handoff benchmarks](../../tests/rust/bench/README.md#worker-handoffs-on-macos)
measure same-thread execution, cross-thread latency in each direction
and a batch of thumbnail contrast calculations.

The [worker future test](../../tests/rust/WorkerFutures.kt) checks group
wakeups, timeout, cancellation, nullable results and the lifetime of
unconsumed results across collections. Checked and optimized Rust runs
also race two consumers and verify that failed jobs become invalid after
consumption. The [benchmarks](../../tests/rust/bench/README.md#worker-futures-on-macos)
measure blocking, polling, ready results and multi-worker waits separately.

The [GC services test](../../tests/rust/GCServices.kt) exercises periodic
collections, worker attachment and exit, roots held by parked workers and
exactly-once execution of 1,024 cleaner actions. The default script also
runs it with debug assertions and external-call state checking. Separate
optimized and checked Rust runs request a collection from a cleaner. With
`--benchmark` it measures 100 explicit collections after three warmups
at each of 1, 8 and 32 parked workers. `collect_p50_ns` measures wall time
inside `GC.collect()`, including the wait for regular finalization.

The [thread state test](../../tests/rust/ThreadStateSmoke.kt) collects
during TLS initialization, unwinds nested roots and checks separate frame
and TLS reclamation across worker generations. The [thread benchmarks](../../tests/rust/bench/THREADS.md)
measure hot TLS, recursive frames, allocation and worker startup alongside
the parked-worker first pause and application workloads.

The [thread lifecycle test](../../tests/rust/ThreadLifecycle.kt) parks
successive groups of workers with independent `@ThreadLocal` roots. Weak
references verify survival across collections while parked and reclamation
after termination. It runs in both optimized runtimes and checked Rust.
With `--benchmark`, it also measures the time to start a worker, execute
one job accessing a thread-local root and await the termination future.
Each process discards 16 warmups and records 128 samples. The interval
includes OS scheduling and can end before POSIX thread destruction.

The [exception and interop test](../../tests/rust/ExceptionInterop.kt)
passes a stable pointer from a departing worker, collects during rethrow
and hook processing, then checks that disposal permits reclamation. It
also verifies failed futures, ignored and reported worker exceptions and
subsequent worker progress. Its benchmark measures stable pointer round
trips and throwing and catching a reused exception. Each process reports
per-operation nanoseconds from 31 batches after five warmups.

The [statistics test](../../tests/rust/GCStatistics.kt) runs four readers
of `GC.lastGCInfo` during 64 collections. It checks epoch ordering, pause
timestamps, mark and sweep counts, stable roots and cleanup. The default
script includes checked and stop-the-world Rust builds. The checked run
forces a mutator assist with debug logging enabled and checks the resulting
GC log. With `--benchmark`, the test reports the cost of reading a complete
Kotlin snapshot over 15 batches of 1,000 reads after three warmup batches.

The [heap dump test](../../tests/rust/check-dump.sh) races dumps with
collection and worker turnover in checked and optimized builds. It uses
Python 3 to enforce a timeout and count 32 dump headers in a temporary file.

The [Apple finalizer probe](../../tests/rust/check-finalizers.sh) uses
Xcode command line tools and cinterop on macOS. It checks null and string
conversion and Kotlin wrapper identity across collections. It checks
Objective-C destruction before and after the main loop starts with both settings of
`objcDisposeWithRunLoop`, worker-only disposal and a checked debug build.
A probe stops the worker loop during destruction to exercise recovery.
The test also sets a zero time budget to check bounded progress and pumps
the main loop until all objects are released.

The [concurrent GC test](../../tests/rust/ConcurrentGC.kt) rotates cyclic
objects through overlapping array copies and fields while three workers race
on atomic references, allocate, promote weak references and create stable references.
With `--benchmark` it records 30 collections after three warmups and reports
pause durations and worker progress between pauses. Worker throughput counts
completed batches of 64 iterations across all workers, divided by the combined
collection time and scaled to iterations per second. `first_pause_ns` starts
when all threads are suspended. `first_request_to_resume_ns` also includes
waiting for threads to reach safepoints. The corresponding totals over both
pauses are `total_paused_ns` and `total_request_to_resume_ns`. Collection
duration includes concurrent marking and sweeping.

Use `--benchmark-cms` to run only this benchmark. The script compiles both
binaries before measuring, alternates their order over ten pairs of processes
and reports the median of each per-process statistic. Each pair compares
whole runtimes, so allocation, barriers and other differences all affect the
results.

The allocation benchmark discards three warmups and measures seven samples.
`build_us` times construction of a chain of 500,000 live nodes. `collect_us`
times the following explicit collection. `total_us` covers both phases. Automatic
scheduling can include additional collections during construction. The stop-the-world
run selects single-threaded marking and synchronous weak processing in both runtimes.
The manual run disables automatic collections
to separate allocation from GC work. An explicit collection can overlap with
automatically scheduled work, so its duration alone cannot measure total GC cost or pause time.
The other workloads print median nanoseconds per operation and compare checksums.
