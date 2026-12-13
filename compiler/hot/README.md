# Hot compiler — a resident Kotlin compiler session

`compiler/hot` implements a **hot compiler**: a long-lived daemon that compiles a JVM module
once and then recompiles it on every source change, keeping the expensive compiler state
resident in memory between compiles. Green recompiles stream their artifact (e.g. a KIR dump
produced by an `IrGenerationExtension`) into a running [KoDeR](../../koder) application over
its REST API; red recompiles roll back to the previous green state and wait for the next edit.

## What is resident, what is per-transaction

Everything that is a **pure function of the classpath** lives for the whole daemon lifetime
(`HotDependencyState`):

- the project environment (classpath index, java module resolver, virtual file finders),
- the `FirJvmSessionFactory.Context` (package part providers, shared java components),
- the shared-library and library **Fir sessions** — stdlib and dependency jars are deserialized
  exactly once per dependency generation,
- the dependency-list skeleton the source session attaches to.

Everything that observes the **sources** is rebuilt per transaction:

- source collection (the CLI local VFS re-reads file contents from disk on every lookup),
- a fresh source FIR session + `ScopeSession`,
- whole-module FIR resolution and checking,
- FIR2IR + actualization — compiler plugins' `IrGenerationExtension`s run here,
- a fresh diagnostics collector.

A transaction is: `HotFrontendPipelinePhase` → `FrontendFilesForPluginsGenerationPipelinePhase`
→ `JvmFir2IrPipelinePhase`, each driven via `executePhaseIsolatedWithActions`. The stock
`CheckDiagnosticCollector` post-actions abort the chain on errors, so a red transaction never
reaches FIR2IR, never writes an artifact, and — because the resident state is only ever *read*
by a transaction — rollback is simply discarding the transaction. The previous green state was
never touched.

Classpath (dependency) changes are detected by fingerprint before every transaction and
rebuild the resident state in-process (the JIT stays warm). A broken dependency state keeps
the daemon alive and red until the user fixes it.

## Why whole-module granularity is the right v1

Gradle-style incremental compilation decides *which files* to recompile; it still parses,
resolves and compiles those files from scratch, and its caches live on disk. The hot compiler
keeps the dominant fixed costs (dependency deserialization, classpath indexing, plugin
loading, JVM startup) out of the loop entirely — the remaining per-transaction cost is
parsing + resolving the module's own sources, which is exactly "limited by the language
parsers and the compiler itself".

Whole-module re-resolution also means **every change class has cold-compile semantics by
construction**: signature changes, inline ripple, class shape changes, added/removed
declarations, expect/actual, coroutines — nothing incremental to get wrong. The IC corpus
(`jps/jps-plugin/testData/incremental/`) classifies *which dirty files a build must include*;
with whole-module re-resolution that set is trivially "all of them", which is a superset of
every correct answer. Granularity is a latency property, not a correctness one.

Per-file granularity (re-resolve only changed files + dependents) is the v2 optimization;
see "Roadmap" below.

## Multi-unit mode: one daemon, one project

`HotProjectMainKt` runs the hot compiler over a *project*: many compilation units in one
daemon, one shared project environment, libraries parsed once for everyone.

```
java -cp kotlin-compiler.jar:hot.jar org.jetbrains.kotlin.hot.HotProjectMainKt \
    --hot-project=descriptor.json
    [--hot-koder=http://localhost:8090] [--hot-status=<file>] [--hot-control=<file>]
    [--hot-work=<dir>] [--hot-host=<addr>] [--hot-debounce=<ms>] [--hot-poll=<ms>] [--hot-once]
```

The descriptor declares the library registry, one unit per compiler invocation (a full
`kotlinc` argument list — sources, external `-cp`, plugins, options) and the
inter-unit dependency edges. A unit's upstream units' *compiled outputs* are injected
into its compile classpath automatically; its `args` list only external libraries.

```json
{
  "libraries": ["/repo/stdlib.jar"],
  "units": [
    {"name": "domain", "args": ["domain/src", "-module-name", "domain",
                                 "-cp", "/repo/stdlib.jar"], "dependsOn": []},
    {"name": "server", "args": ["server/src", "-module-name", "server",
                                 "-cp", "/repo/stdlib.jar:/repo/ktor.jar"],
                       "dependsOn": ["domain"]}
  ]
}
```

**Library tiers.** The dominant fixed cost of a cold compile is library parsing and
deserialization. Units whose external library set (and language settings, and compiler
plugins) are equal share ONE resident *library tier* — shared-library + library FIR
sessions with all their deserialization caches — keyed by that set. A unit's tier is read
by every one of its recompiles and by every other unit in the group; only the tier's
*fresh* source session is rebuilt per transaction. Units with different external sets
get their own tier, so N units never pay N× the cost of parsing the same stdlib.

**Upstream tiers.** Each unit additionally holds a (resident) library session over the
live output directories of the units it depends on — tiny compared to a library tier —
rebuilt exactly when those outputs change. A green transaction commits its classes to a
FRESH generation directory registered in the project environment (the REPL's
`updateClasspath` mechanism — a new classpath root is how the environment sees freshly
compiled classes), so a downstream tier rebuild reads a coherent new ABI; a byte-identical
commit keeps the previous generation and moves nothing.

**Waves.** All recompilation happens in waves: the set of dirty units (from watching or
the control API) expands to transitive dependents — but a dependent recompiles only when
an upstream unit *produced a different output* (output fingerprint: sorted `path:size`
of the committed generation), so a leaf edit does not cascade, while an ABI edit does.
Units compile and push in topological order (dependencies first), which is also the
order the KoDeR VM applies KIR modules in. An unchanged KIR artifact (byte-identical
dump) is not pushed at all.

**Control API extensions** (multi-unit mode adds to the single-module endpoints):

| method & path              | body / effect                                                            |
|---|---|
| `POST /hot/source`         | `{"path": "...", "content": "..."}` or `{"path": "...", "patch": "<unified diff>"}` — writes the file of the owning unit (or errors listing the owners) and recompiles it |
| `POST /hot/library/load`   | `{"path": "/abs/lib.jar"}` — registers + indexes a library               |
| `POST /hot/library/unload` | `{"path": "/abs/lib.jar"}` — drops it; affected units recompile against a tier without it (red until their descriptors stop referencing it) |
| `GET  /hot/units`          | the units, their dependencies, watch roots and output directories        |
| `POST /hot/units`          | `{"name": "...", "args": [...], "dependsOn": [...]}` replaces/creates a unit in place; `{"name": "...", "remove": true}` removes it |

`GET /hot/status` is a per-unit document: `{"generation", "state", "ms", "errors", "units":
[{"name", "state", "generation", "ms", "errors", "skipped", "artifact", "pushed", ...}]}` —
the aggregate state is GREEN only when every unit's last transaction was green.

Granularity note: recompiles are whole-unit (like the single-module daemon's whole-module
re-resolution — every change class has cold-compile semantics by construction); the
*inter-unit* granularity is what the fingerprint logic above buys: dependents of an
unchanged output skip entirely. Finer-grained intra-unit IC (Gradle's lookup-based
invalidation) is the v2 path described below.

## Rollback semantics

| situation | behavior |
|---|---|
| recompile green | transaction commits; artifact pushed to KoDeR |
| recompile red (diagnostics errors) | transaction discarded; daemon serves last green; KoDeR keeps running the previous artifact |
| machinery crash | transaction discarded (same as red); daemon keeps running |
| classpath changed | resident state rebuilt, then a full recompile runs (green/red rules as above) |

The KoDeR application is only ever touched on green — it cannot observe a failed compile.

## Usage

```
java -cp kotlin-compiler.jar:hot.jar org.jetbrains.kotlin.hot.HotCompilerMainKt \
    <sources> -cp <classpath> -module-name <name> \
    -Xplugin=<plugin.jar> -P plugin:<id>:<option>=<value> \
    [--hot-koder=http://localhost:8090]   # push target (KoDeR REST API)
    [--hot-status=<file>]                 # JSON status per transaction, for tooling
    [--hot-control=<file>]                # HTTP control API; the daemon writes its port here
    [--hot-debounce=<ms>] [--hot-poll=<ms>] [--hot-once]
```

With `--hot-control=<file>` the daemon additionally runs a small HTTP control surface
(loopback only) and writes its port into `<file>` as `{"port":<n>}`. This is how a build
tool keeps one daemon alive across many CLI invocations (the compiler session stays hot)
and adapts it to each fresh application process:

| method & path       | body / effect                                                     |
|---|---|
| `GET /hot/status`   | the last transaction result (same document as `--hot-status`)      |
| `POST /hot/compile` | run one transaction now, synchronously; returns the result JSON  |
| `POST /hot/target`  | `{"url":"http://localhost:8090"}` — retarget green-artifact pushes |
| `POST /hot/exit`    | stop the daemon cleanly                                            |

The watch loop and `/hot/compile` share one lock, so transactions never interleave.

All non-`--hot-*` arguments are plain `kotlinc` arguments, parsed by the same parser and run
through the same configuration phase (plugin loading, compiler flags, language settings).

## Measurements

Single-file demo module (Swing app, coroutines), JDK 21, best-of-N on a warm daemon:

| compilation | time | note |
|---|---|---|
| cold `kotlinc` (dist, JVM start + full pipeline) | ~2.8 s wall | the "old way" baseline |
| cold compile inside the daemon | ~1.9 s | same pipeline, no JVM start |
| warm transaction: string-constant change | 188 ms | parse → resolve → FIR2IR → KIR dump |
| warm transaction: function body / literal change | 148 ms | |
| warm transaction: data change (list literal) | 132 ms | |
| warm transaction: class shape change | 120 ms | whole-module re-resolve — change class does not matter |
| red transaction (diagnostics error) | 167 ms | aborted before FIR2IR |
| dependency change (jar touched + edit) | 431 ms | resident state rebuilt in-process; still ~4x faster than a new JVM |

The warm transaction cost is dominated by whole-module FIR resolution + FIR2IR; it is
independent of the change class (which is the point: no invalidation analysis on the
critical path) and scales with module size, not classpath size. Watch latency adds
~100 ms poll + 250 ms debounce before the transaction starts; every green artifact is
pushed to the running KoDeR application within one tick of saving.

## Roadmap (v2): per-file granularity

The repo already contains the two substrates a finer-grained hot frontend can be built on:

- **Change taxonomy + use-site instrumentation** (from Gradle IC): `ChangeInfo` /
  `ChangesCollector` / proto diffing in `build-common`, the `LookupTracker` /
  `ExpectActualTracker` / `EnumWhenTracker` / `InlineConstTracker` components the compiler
  already wires into FIR resolution (`IncrementalPassThroughLookupTrackerComponent`), and the
  multi-round dirty-set expansion + transaction/rollback control flow of
  `IncrementalCompilerRunner.doCompile`. The IC corpus at `jps/jps-plugin/testData/incremental/`
  is the acceptance suite for any invalidation rule set.
- **Per-declaration re-resolution** (from the Analysis API): the LL FIR engine
  (`analysis/low-level-api-fir`) resolves lazily per declaration and already implements
  in-block modification (only the edited declaration's body is dropped) with module-granular
  invalidation for out-of-block changes; it runs headless
  (`analysis-api-standalone/analysis-api-standalone-fir`). Its granularity gap — no
  declaration-level reverse-dependency index — is exactly what IC's lookup maps provide,
  suggesting a combination: LL-FIR's lazy resident frontend + IC's lookup-derived dirty sets.

None of that is needed for correctness; it is the path from "instant for module-sized apps"
to "instant for very large modules".
